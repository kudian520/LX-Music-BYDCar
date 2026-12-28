import RNFS from 'react-native-fs'
import { getData, saveData } from '@/plugins/storage'
import { getCachedCoverUrl, getPicUrl as getOnlinePicUrl } from '@/core/music/online'
import { temporaryDirectoryPath } from '@/utils/fs'
import { readPic } from '@/utils/localMediaMetadata'

// 列表封面缩略图：延迟请求、快速滚动时取消，限制并发，只持久化封面地址（不落原图文件）。
// 这样车机长列表滚动时不会因同时拉取大量封面而卡顿，滚动停止后再补图。
const LOAD_DELAY = 300
const MAX_CONCURRENT = 4
const PIC_CACHE_KEY = '@song_pic_cache'
const MAX_PICS = 3000
const FAILED_COOLDOWN = 60_000

interface Task {
  musicInfo: LX.Music.MusicInfo
  callback: (url: string) => void
  cancelled: boolean
}

const queue: Task[] = []
const failedIds = new Map<string, ReturnType<typeof setTimeout>>()
const scrollingKeys = new Set<unknown>()
let running = 0

let pics = new Map<string, string>()
void getData<Array<[string, string]>>(PIC_CACHE_KEY).then(list => {
  if (list) pics = new Map([...list, ...pics])
}).catch(() => {})

// 本地内嵌封面：缓存地址是临时目录里的文件路径，App 重启后可能被清掉，所以只做内存缓存，不持久化
const localPics = new Map<string, string>()

let saveTimeout: ReturnType<typeof setTimeout> | null = null
const savePic = (id: string, url: string) => {
  if (pics.get(id) == url) return
  pics.delete(id)
  pics.set(id, url)
  if (pics.size > MAX_PICS) pics.delete(pics.keys().next().value!)
  if (saveTimeout) return
  saveTimeout = setTimeout(() => {
    saveTimeout = null
    void saveData(PIC_CACHE_KEY, [...pics]).catch(() => {})
  }, 3000)
}

const markFailed = (id: string) => {
  const prev = failedIds.get(id)
  if (prev) clearTimeout(prev)
  const timer = setTimeout(() => { failedIds.delete(id) }, FAILED_COOLDOWN)
  failedIds.set(id, timer)
}

const runQueue = () => {
  if (scrollingKeys.size) return
  while (running < MAX_CONCURRENT && queue.length) {
    const task = queue.shift()!
    if (task.cancelled) continue
    running++
    const isLocal = task.musicInfo.source == 'local'
    const load: Promise<string> = isLocal
      ? readPic((task.musicInfo as LX.Music.MusicInfoLocal).meta.filePath).then((p) => {
        if (!p) return ''
        return p.startsWith('/') ? `file://${p}` : p
      })
      : getOnlinePicUrl({
        musicInfo: task.musicInfo as LX.Music.MusicInfoOnline,
        isRefresh: false,
        allowToggleSource: false,
      })
    load.then((url) => {
      if (!url) throw new Error('no pic')
      task.musicInfo.meta.picUrl = url
      if (isLocal) localPics.set(task.musicInfo.id, url)
      else savePic(task.musicInfo.id, url)
      if (!task.cancelled) task.callback(url)
    }).catch(() => {
      markFailed(task.musicInfo.id)
    }).finally(() => {
      running--
      runQueue()
    })
  }
}

export const setListScrolling = (key: unknown, isScrolling: boolean) => {
  if (isScrolling) scrollingKeys.add(key)
  else scrollingKeys.delete(key)
  if (!isScrolling && !scrollingKeys.size) runQueue()
}

export const getListMusicPic = (
  musicInfo: LX.Music.MusicInfo,
  callback: (url: string) => void,
): () => void => {
  const picUrl = musicInfo.meta.picUrl ?? null
  if (picUrl) {
    callback(picUrl)
    return () => {}
  }
  if (musicInfo.source == 'local') {
    const cachedUrl = localPics.get(musicInfo.id)
    if (cachedUrl) {
      musicInfo.meta.picUrl = cachedUrl
      callback(cachedUrl)
      return () => {}
    }
  } else {
    const cachedUrl = getCachedCoverUrl(musicInfo) || pics.get(musicInfo.id)
    if (cachedUrl) {
      musicInfo.meta.picUrl = cachedUrl
      callback(cachedUrl)
      return () => {}
    }
  }
  if (failedIds.has(musicInfo.id)) return () => {}

  const task: Task = { musicInfo, callback, cancelled: false }
  const timeout = setTimeout(() => {
    queue.push(task)
    runQueue()
  }, LOAD_DELAY)
  return () => {
    task.cancelled = true
    clearTimeout(timeout)
  }
}

const KW_PIC_RXP = /^(https?:\/\/img\d*\.(?:kwcdn\.)?kuwo\.cn\/star\/albumcover\/)\d+\//
const TX_PIC_RXP = /^(https?:\/\/y\.(?:gtimg|qq)\.cn\/music\/photo_new\/T\d{3}R)\d+x\d+M/
const KG_PIC_RXP = /^(https?:\/\/[^/]*kugou\.com\/stdmusic\/)\d+\//

// 把封面地址改成 150px 缩略图，减少下载量和车机内存占用
export const getThumbnailUrl = (url: string | null | undefined, size = 150): string | null => {
  if (!url) return null
  if (/^https?:\/\/p\d+\.music\.126\.net\//.test(url) && !url.includes('param=')) {
    return `${url}${url.includes('?') ? '&' : '?'}param=${size}y${size}`
  }
  if (KW_PIC_RXP.test(url)) return url.replace(KW_PIC_RXP, `$1${size}/`)
  if (TX_PIC_RXP.test(url)) return url.replace(TX_PIC_RXP, `$1${size}x${size}M`)
  if (KG_PIC_RXP.test(url)) return url.replace(KG_PIC_RXP, `$1${size}/`)
  return url
}

// 清理旧版本按原图落盘的封面文件，释放历史占用
export const clearLegacyCoverFileCache = async() => {
  const dir = `${temporaryDirectoryPath}/music-covers`
  if (!dir.endsWith('/music-covers')) return
  await RNFS.unlink(dir).catch(() => {})
}
