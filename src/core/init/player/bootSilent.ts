import { AppState } from 'react-native'
import settingState from '@/store/setting/state'
import { play } from '@/core/player/player'
import { consumeBootLaunch, setBootSilentMute, scheduleBootSilentPause, requestBootBackground, markBootProbe } from '@/utils/nativeModules/utils'

// 静音试播的错误守卫窗口：占位/取链引发的报错在这段时间内一律屏蔽，
// 防止刷新 URL / 换源 / 切歌重试链把声音放出来。
const BOOT_SILENT_GUARD_MS = 15000
// 真播放等待「出声」的最长时间：超时后即使没收到 playerPlaying 也让界面退后台，
// 避免取链失败 / 无网络时界面一直停在车机桌面。原生侧另有 30s 兜底。
const BOOT_NORMAL_PLAY_WAIT_MS = 15000

let bootChecked = false
let isBootSession = false
let silentStartAt = 0
let resumeChecked = false
let normalPlayBgRequested = false

/**
 * 本次进程是否由开机广播拉起（进程级只读一次，读后即清）。
 * 必须在 initPlayerInfo 决策前调用，否则标记会被别的读取消费掉。
 */
export const checkBootLaunch = (): boolean => {
  if (bootChecked) return isBootSession
  bootChecked = true
  try {
    isBootSession = consumeBootLaunch()
  } catch {
    isBootSession = false
  }
  return isBootSession
}

/** 静音试播期间（含暂停后的一小段窗口）屏蔽播放错误链 */
export const isInBootSilentPlay = () => silentStartAt > 0
  && Date.now() - silentStartAt < BOOT_SILENT_GUARD_MS

/**
 * 开机自启后用户点图标回到前台时，按设置里的 startupAutoPlay 判断是否播放。
 * 只针对 boot 会话、只判断一次。注意 AppState 事件在回前台时 JS 已恢复，
 * 此时可以安全执行 JS 逻辑（与静音期的原生暂停互不冲突）。
 */
const setupResumeHandler = () => {
  AppState.addEventListener('change', (state) => {
    if (state !== 'active' || resumeChecked || !isBootSession) return
    resumeChecked = true
    // 让原生暂停先执行完，再按用户设置决定是否真正播放
    setTimeout(() => {
      if (settingState.setting['player.startupAutoPlay']) play()
    }, 500)
  })
}

/**
 * 开机自启 + 未开「启动自动播放」：静音试播约 1 秒后暂停。
 *
 * 关键：必须真正加载并播放上次歌曲（play() → setMusicUrl → RNTP Playing），
 * 车机才会据此认到活跃媒体应用、显示状态栏 ♪ / 通知并放进「音乐」列表。
 * 此前用无 URL 的占位静音曲（setPlay()），RNTP 根本进不了 Playing 状态，
 * 结果车机侧「什么都没有」。
 *
 * 音量控制与暂停全走原生：
 *   1) 先 setBootSilentMute(true) 把 RNTP 音量置 0 → 全程无声
 *   2) play() 触发真实播放，等 playerPlaying（真正出声状态）后才退后台，
 *      避免过早冻结 JS 导致取链 / 装载回调积压
 *   3) 同时排程原生 Handler：1 秒后 pause() + 恢复原音量，不依赖 JS 定时器
 */
export const bootSilentPlay = () => {
  if (silentStartAt > 0) return
  silentStartAt = Date.now()
  const restoreVolume = typeof settingState.setting['player.volume'] === 'number'
    ? settingState.setting['player.volume']
    : 1

  markBootProbe('进入静音试播：先置音量0，再真实播放上次曲目')
  let finished = false
  const finish = () => {
    if (finished) return
    finished = true
    markBootProbe('静音试播 playerPlaying，排程原生1秒后暂停并恢复音量')
    global.app_event.off('playerPlaying', onPlaying)
    void scheduleBootSilentPause(restoreVolume).catch((err) => {
      console.log('boot silent native pause error:', err)
    })
    requestBootBackground()
  }
  const onPlaying = () => finish()
  global.app_event.on('playerPlaying', onPlaying)
  setTimeout(finish, BOOT_NORMAL_PLAY_WAIT_MS)

  void setBootSilentMute(true).catch(() => {}).then(() => play())

  setupResumeHandler()
}

/**
 * 开机自启 + 已开启「启动自动播放」：真正播放上次曲目。
 *
 * 与静音试播不同，真播放需要 JS 活跃去解析音频 URL、装载真实曲目，
 * 过早 moveTaskToBack 会冻结 JS 线程导致取链回调积压、歌曲起不来。
 * 因此等 playerPlaying（RNTP 真正进入 Playing 状态才触发）后再通知原生退后台；
 * 同时设超时兜底，取链失败时也不会让界面停在车机桌面。
 *
 * 走这里时无需 setupResumeHandler：恢复播放本身已在推进，
 * 用户手动回前台不会重复触发播放。
 */
export const bootNormalPlay = () => {
  if (normalPlayBgRequested) return

  markBootProbe('开机自启 + 启动自动播放：进入真播放')
  const onPlaying = () => {
    markBootProbe('开机真播放 playerPlaying，已出声')
    done()
  }
  const done = () => {
    if (normalPlayBgRequested) return
    normalPlayBgRequested = true
    global.app_event.off('playerPlaying', onPlaying)
    requestBootBackground()
  }

  global.app_event.on('playerPlaying', onPlaying)
  setTimeout(done, BOOT_NORMAL_PLAY_WAIT_MS)

  // 触发真实播放：play() 在 isEmpty 时会走 setMusicUrl 解析 URL 并装载真实曲目
  play()
}
