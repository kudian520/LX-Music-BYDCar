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

export const REPO_URL = 'https://github.com/playboy518/LX-Music-BYDCar'

const PROXY_PREFIX = 'https://gh-proxy.com/'
const RELEASE_API = `https://api.github.com/repos/playboy518/LX-Music-BYDCar/releases/latest`
const APK_SAVE_PATH = `${temporaryDirectoryPath}/lx-music-update.apk`
const APPLIED_TAG_KEY = '@app_update_applied_tag'

export interface AppRelease {
  tag: string
  body: string
  downloadUrl: string
  assetName: string
  size: number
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
export const checkAppUpdate = async(currentVersion: string): Promise<{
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

  return {
    hasUpdate,
    release: {
      tag,
      body: info.body ?? '',
      downloadUrl: asset.browser_download_url,
      assetName: asset.name ?? 'update.apk',
      size: asset.size ?? 0,
    },
  }
}

export const markAppUpdateHandled = async(tag: string): Promise<void> => {
  await saveData(APPLIED_TAG_KEY, tag)
}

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
