import { httpFetch } from '@/utils/request'
import {
  appPackageName,
  downloadFile,
  existsFile,
  stopDownload,
  temporaryDirectoryPath,
  unlink,
} from '@/utils/fs'
import { installApk } from '@/utils/nativeModules/utils'
import { getData, saveData } from '@/plugins/storage'

export const REPO_URL = 'https://github.com/kudian520/LX-Music-BYDCar'

const PROXY_PREFIX = 'https://gh-proxy.com/'
const RELEASE_API = `https://api.github.com/repos/kudian520/LX-Music-BYDCar/releases/latest`
const APK_SAVE_PATH = `${temporaryDirectoryPath}/lx-music-update.apk`
const APPLIED_TAG_KEY = '@app_update_applied_tag'
const UPDATE_NOTICE_KEY = '@app_update_notice'

export interface AppRelease {
  tag: string
  body: string
  downloadUrl: string
  assetName: string
  size: number
}

/** 红点提示缓存完整的 release 信息，保证取消弹窗后关于页可直接展示更新内容与下载按钮 */
export type AppUpdateNotice = AppRelease

type UpdateNoticeListener = (notice: AppUpdateNotice | null) => void

let currentNotice: AppUpdateNotice | null = null
const noticeListeners = new Set<UpdateNoticeListener>()

export const getAppUpdateNotice = (): AppUpdateNotice | null => currentNotice

/** 订阅更新红点状态：注册后立即回调当前值 */
export const subscribeAppUpdateNotice = (listener: UpdateNoticeListener): (() => void) => {
  noticeListeners.add(listener)
  listener(currentNotice)
  return () => {
    noticeListeners.delete(listener)
  }
}

const setAppUpdateNotice = (notice: AppUpdateNotice | null): void => {
  currentNotice = notice
  noticeListeners.forEach(listener => listener(notice))
  void saveData(UPDATE_NOTICE_KEY, notice ? JSON.stringify(notice) : '').catch(() => {})
}

interface GithubRelease {
  tag_name?: string
  body?: string
  assets?: Array<{
    name?: string
    browser_download_url?: string
    size?: number
  }>
}

const fetchReleaseJson = async(url: string, timeout: number): Promise<GithubRelease> => {
  const resp = await httpFetch(url, { method: 'get', timeout }).promise
  if (!resp.ok || !resp.body || typeof resp.body !== 'object') {
    throw new Error(`查询失败 (${resp.statusCode})`)
  }
  return resp.body as GithubRelease
}

const parseVersion = (v: string): number[] | null => {
  const match = /(\d+(?:\.\d+)+)/.exec(v)
  return match ? match[1].split('.').map(Number) : null
}

const compareVersion = (a: number[], b: number[]): number => {
  const len = Math.max(a.length, b.length)
  for (let i = 0; i < len; i++) {
    const diff = (a[i] ?? 0) - (b[i] ?? 0)
    if (diff) return diff > 0 ? 1 : -1
  }
  return 0
}

/** 查询仓库最新 release：先经 gh-proxy，失败则兜底直连原始 GitHub API */
export const checkAppUpdate = async(
  currentVersion: string,
  options: { respectIgnored?: boolean } = {},
): Promise<{
  hasUpdate: boolean
  release: AppRelease
}> => {
  let info: GithubRelease
  try {
    info = await fetchReleaseJson(`${PROXY_PREFIX}${RELEASE_API}`, 10000)
  } catch (err) {
    console.warn('[appUpdater] proxy api failed, fallback to direct:', err)
    info = await fetchReleaseJson(RELEASE_API, 20000)
  }

  const tag = info.tag_name?.trim() ?? ''
  if (!tag) throw new Error('返回数据异常')

  const apks = (info.assets ?? []).filter(asset => /\.apk$/i.test(asset.name ?? '') && asset.browser_download_url)
  const asset = apks.find(item => /arm64/i.test(item.name ?? '')) ?? apks[0]
  if (!asset?.browser_download_url) throw new Error('最新版本未提供 APK 安装包')

  const currentParsed = parseVersion(currentVersion)
  const tagParsed = parseVersion(tag)
  // 语义版本按数值比较；非语义 tag（如日期版本号）按本地已应用/已忽略的 tag 判断
  let hasUpdate: boolean
  if (tagParsed && currentParsed) {
    hasUpdate = compareVersion(tagParsed, currentParsed) > 0
  } else {
    const applied = await getData<string>(APPLIED_TAG_KEY)
    hasUpdate = applied !== tag
  }
  // 冷启动自动检查要尊重「忽略此版本」；关于页手动检查仍可看到新版本
  if (hasUpdate && options.respectIgnored) {
    const ignored = await getData<string>(APPLIED_TAG_KEY)
    if (ignored === tag) hasUpdate = false
  }

  const release: AppRelease = {
    tag,
    body: info.body ?? '',
    downloadUrl: asset.browser_download_url,
    assetName: asset.name ?? 'update.apk',
    size: asset.size ?? 0,
  }
  // 同步更新红点提示与最新版本号缓存
  setAppUpdateNotice(hasUpdate ? release : null)

  return { hasUpdate, release }
}

export const markAppUpdateHandled = async(tag: string): Promise<void> => {
  await saveData(APPLIED_TAG_KEY, tag)
  setAppUpdateNotice(null)
}

/** 启动时恢复上次检测到的更新提示（若已升到该版本或缓存不完整则不再提示） */
void (async() => {
  try {
    const raw = await getData<string>(UPDATE_NOTICE_KEY)
    if (!raw) return
    const saved = JSON.parse(raw) as AppUpdateNotice
    const savedParsed = parseVersion(saved?.tag ?? '')
    const currentParsed = parseVersion(process.versions.app ?? '1.9.67')
    if (!saved?.tag || !saved?.downloadUrl ||
      (savedParsed && currentParsed && compareVersion(savedParsed, currentParsed) <= 0)) {
      setAppUpdateNotice(null)
    } else {
      setAppUpdateNotice(saved)
    }
  } catch {
    // 缓存损坏时忽略，等待下次检查覆盖
  }
})()

let downloadJobId: number | null = null

export const cancelAppUpdateDownload = (): void => {
  if (downloadJobId != null) {
    stopDownload(downloadJobId)
    downloadJobId = null
  }
}

const runDownload = (url: string, onProgress: (current: number, total: number) => void): Promise<void> => {
  return new Promise<void>((resolve, reject) => {
    const { jobId, promise } = downloadFile(url, APK_SAVE_PATH, {
      progressInterval: 300,
      connectionTimeout: 20000,
      readTimeout: 30000,
      begin({ contentLength }) {
        onProgress(0, contentLength || 0)
      },
      progress({ contentLength, bytesWritten }) {
        onProgress(bytesWritten, contentLength || 0)
      },
    })
    downloadJobId = jobId
    const clearJob = () => {
      if (downloadJobId === jobId) downloadJobId = null
    }
    promise.then(res => {
      clearJob()
      if (res.statusCode == 200 || res.statusCode == 206) resolve()
      else reject(new Error(`下载失败 (${res.statusCode})`))
    }).catch(err => {
      clearJob()
      reject(err)
    })
  })
}

/** 下载安装包：先经 gh-proxy，失败则兜底直连原始 release 地址 */
export const downloadAppUpdate = async(
  release: AppRelease,
  onProgress: (current: number, total: number) => void,
): Promise<string> => {
  cancelAppUpdateDownload()
  if (await existsFile(APK_SAVE_PATH)) await unlink(APK_SAVE_PATH)
  try {
    await runDownload(`${PROXY_PREFIX}${release.downloadUrl}`, onProgress)
  } catch (err) {
    console.warn('[appUpdater] proxy download failed, fallback to direct:', err)
    if (await existsFile(APK_SAVE_PATH)) await unlink(APK_SAVE_PATH)
    await runDownload(release.downloadUrl, onProgress)
  }
  return APK_SAVE_PATH
}

export const installAppUpdate = async(path: string): Promise<void> => {
  const authority = `${appPackageName || 'com.luna.music'}.provider`
  await installApk(path, authority)
}

// 仅在用户手动点击图标启动（pushHome）时调用；开机自启的无界面初始化不走这里。
// 整个进程生命周期只检查一次，检查失败静默忽略，不打扰正常使用。
let coldStartUpdateChecked = false
export const checkAppUpdateOnColdStart = (): void => {
  if (coldStartUpdateChecked) return
  coldStartUpdateChecked = true
  setTimeout(() => {
    void (async() => {
      try {
        const result = await checkAppUpdate(process.versions.app ?? '1.9.67', { respectIgnored: true })
        if (!result.hasUpdate) return
        const { showAppUpdateModal } = await import('@/navigation/utils')
        showAppUpdateModal(result.release)
      } catch (err) {
        console.warn('[appUpdater] cold start check skipped:', err)
      }
    })()
  }, 2500)
}
