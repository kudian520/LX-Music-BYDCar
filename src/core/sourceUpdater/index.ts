import BackgroundTimer from 'react-native-background-timer'
import { httpFetch } from '@/utils/request'
import { getData, saveData } from '@/plugins/storage'
import { importUserApi, removeUserApi } from '@/core/userApi'
import { setApiSource } from '@/core/apiSource'
import { state } from '@/store/userApi'
import settingState from '@/store/setting/state'
import { parseZip, bytesToString, isJsEntry, isPremiumEntry } from './zip'

// gh-proxy 中转，绕开车机直连 GitHub 失败的问题
// 用法：https://gh-proxy.com/ + 原始 github/api 链接
// 代理失败时兜底直连原始链接，避免单一代理失效导致整个更新功能不可用
const PROXY_PREFIX = 'https://gh-proxy.com/'
const RELEASE_API = 'https://api.github.com/repos/guoyue2010/lxmusic-/releases/latest'
const PROXY_API_TIMEOUT = 10000
const DIRECT_API_TIMEOUT = 20000
const PROXY_DOWNLOAD_TIMEOUT = 20000
const DIRECT_DOWNLOAD_TIMEOUT = 60000
// 本地记录已应用的 release tag
const VERSION_KEY = '@lx_source_updater_tag'
// 默认源名（与 builtInApis/index.ts 一致），当前源被删时回落
const DEFAULT_API_NAME = '安妮独家音源 v7 洛雪版（QQ 修复）'
const MAX_API_COUNT = 20

export interface ReleaseInfo {
  tag: string
  body: string
  downloadUrl: string
  assetName: string
}

interface GithubAsset {
  name: string
  browser_download_url: string
  content_type: string
}

interface GithubRelease {
  tag_name: string
  body: string
  assets: GithubAsset[]
}

export interface CheckResult {
  hasUpdate: boolean
  currentTag: string
  latest: ReleaseInfo
}

const fetchReleaseJson = async(url: string, timeout: number): Promise<GithubRelease> => {
  const resp = await httpFetch(url, { method: 'get', timeout }).promise
  if (!resp.ok || !resp.body || typeof resp.body !== 'object') {
    throw new Error(`查询失败 (${resp.statusCode})`)
  }
  const release = resp.body as GithubRelease
  if (!release.tag_name) throw new Error('返回数据异常')
  return release
}

/** 查询最新 release：先经 gh-proxy，失败则兜底直连 GitHub API */
export const checkLatestRelease = async(): Promise<CheckResult> => {
  let release: GithubRelease
  try {
    release = await fetchReleaseJson(`${PROXY_PREFIX}${RELEASE_API}`, PROXY_API_TIMEOUT)
  } catch (err) {
    console.warn('[sourceUpdater] proxy api failed, fallback to direct:', err)
    release = await fetchReleaseJson(RELEASE_API, DIRECT_API_TIMEOUT)
  }

  const zipAsset = (release.assets ?? []).find(asset => /\.zip$/i.test(asset.name))
  if (!zipAsset) throw new Error('未找到音源压缩包')

  const latest: ReleaseInfo = {
    tag: release.tag_name,
    body: release.body ?? '',
    downloadUrl: zipAsset.browser_download_url,
    assetName: zipAsset.name,
  }
  const currentTag = (await getData<string>(VERSION_KEY)) ?? ''
  return { hasUpdate: currentTag !== latest.tag, currentTag, latest }
}

/** 从脚本头部注释里解析 @name（兼容 BOM、前导空白、// 注释） */
const parseScriptName = (script: string): string => {
  const header = /^\s*(?:\/\*[\s\S]*?\*\/|\/\/[^\n]*(?:\n\/\/[^\n]*)*)/.exec(script)
  const source = header ? header[0] : script.slice(0, 2000)
  const match = /@name\s+(.+)$/m.exec(source)
  return match ? match[1].trim() : ''
}

export interface ApplyResult {
  imported: number
  removed: number
  names: string[]
}

/** 用 RN 原生 fetch + arrayBuffer 下载二进制，绕开 blob/FileReader 兼容问题 */
const downloadBinary = (url: string, timeout: number): Promise<Uint8Array> => {
  const controller = new global.AbortController()
  const timer = BackgroundTimer.setTimeout(() => controller.abort(), timeout)
  return global.fetch(url, {
    method: 'get',
    headers: { 'User-Agent': 'Mozilla/5.0' },
    signal: controller.signal,
  }).then(resp => {
    if (!resp.ok) throw new Error(`下载失败 (${resp.status})`)
    return resp.arrayBuffer().then(buf => new Uint8Array(buf))
  }).finally(() => {
    BackgroundTimer.clearTimeout(timer)
  })
}

/** 下载 zip：先经 gh-proxy，失败则兜底直连原始 release 地址 */
const downloadWithFallback = async(url: string): Promise<Uint8Array> => {
  try {
    return await downloadBinary(`${PROXY_PREFIX}${url}`, PROXY_DOWNLOAD_TIMEOUT)
  } catch (err) {
    console.warn('[sourceUpdater] proxy download failed, fallback to direct:', err)
    return downloadBinary(url, DIRECT_DOWNLOAD_TIMEOUT)
  }
}

/**
 * 下载最新音源 zip、解压、只导入「优质」目录的 js，并替换同名旧源。
 * 全程手动触发，不写开机/后台逻辑。
 */
export const applyLatestRelease = async(latest: ReleaseInfo): Promise<ApplyResult> => {
  // 1. 下载 zip（二进制）
  const buffer = await downloadWithFallback(latest.downloadUrl)

  // 2. 解压并筛选「优质」目录下的 js。
  //    目录名是 GBK 编码，Hermes 下解码器可能不可用，因此直接按原始字节判断。
  const entries = parseZip(buffer)
  const allJs: Array<{ name: string, script: string, premium: boolean }> = []
  for (const entry of entries) {
    if (!isJsEntry(entry)) continue
    const script = bytesToString(entry.data)
    const name = parseScriptName(script)
    if (!name) continue
    allJs.push({ name, script, premium: isPremiumEntry(entry) })
  }
  const seen = new Set<string>()
  const unique = allJs.filter(item => {
    if (seen.has(item.name)) return false
    seen.add(item.name)
    return true
  })
  let scripts = unique.filter(item => item.premium)
  // 兜底：若将来压缩包目录结构变化，至少导入前 12 个有名字的 js，避免整包更新失败
  if (!scripts.length && unique.length) {
    console.warn('[sourceUpdater] premium dir not found, fallback to first js files')
    scripts = unique.slice(0, 12)
  }
  if (!scripts.length) {
    throw new Error(`压缩包内未找到有效音源（条目 ${entries.length} / js ${allJs.length}）`)
  }

  // 3. 计算要删除的同名旧源（限制总量，避免超过上限）
  const incomingNames = new Set(scripts.map(s => s.name))
  const existing = state.list
  const sameNameIds = existing.filter(api => incomingNames.has(api.name)).map(api => api.id)
  const otherCount = existing.length - sameNameIds.length
  if (otherCount + scripts.length > MAX_API_COUNT) {
    throw new Error(`音源数量将超过 ${MAX_API_COUNT} 个，请先移除部分自定义源`)
  }

  const wasActiveId = settingState.setting['common.apiSource']
  const activeRemoved = sameNameIds.includes(wasActiveId)

  // 4. 删除同名旧源
  if (sameNameIds.length) await removeUserApi(sameNameIds)

  // 5. 导入新源
  let imported = 0
  const importedNames: string[] = []
  for (const item of scripts) {
    try {
      await importUserApi(item.script)
      imported++
      importedNames.push(item.name)
    } catch (err) {
      console.warn('[sourceUpdater] import failed:', item.name, err)
    }
  }
  if (!imported) throw new Error('音源全部导入失败')

  // 6. 记录已应用的 tag
  await saveData(VERSION_KEY, latest.tag)

  // 7. 若当前选中的源被删除，真正切换（重新加载脚本）到新导入的同名源或默认源
  if (activeRemoved) {
    const activeName = existing.find(api => api.id === wasActiveId)?.name
    const sameNameNew = activeName ? state.list.find(api => api.name === activeName) : undefined
    const fallback = sameNameNew
      ?? state.list.find(api => api.name === DEFAULT_API_NAME)
      ?? state.list[0]
    if (fallback) setApiSource(fallback.id)
  }

  return { imported, removed: sameNameIds.length, names: importedNames }
}
