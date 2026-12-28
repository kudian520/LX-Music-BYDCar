import {
  hideDesktopLyricView,
  showDesktopLyricView,
  setSendLyricTextEvent,
  setLyric,
  setLyricAndPlay,
  play,
  pause,
  setPlaybackRate,
  toggleTranslation,
  toggleRoma,
  toggleLock,
  setTransparentBackground,
  setBackgroundColor,
  setClusterBackgroundColor,
  showClusterLyricView,
  hideClusterLyricView,
  setClusterColor,
  setClusterAlpha,
  setClusterTextSize,
  setClusterTransparentBackground,
  setClusterMaxLineNum,
  setClusterWidth,
  setClusterLyricTextPosition,
  setClusterPosition,
  onClusterPositionChange,
  setColor,
  setAlpha,
  setTextSize,
  setShowToggleAnima,
  setSingleLine,
  setPosition,
  setMaxLineNum,
  setWidth,
  setLyricTextPosition,
  checkOverlayPermission,
  openOverlayPermissionActivity,
  onPositionChange,
} from '@/utils/nativeModules/lyricDesktop'
import settingState from '@/store/setting/state'
import playerState from '@/store/player/state'
import { tranditionalize } from '@/utils/simplify-chinese-main'
import { getPosition } from '@/plugins/player'
export {
  onLyricLinePlay,
} from '@/utils/nativeModules/lyricDesktop'

export const showDesktopLyric = async() => {
  const setting = settingState.setting
  // 原生层会用自己缓存的 maxLineNum 覆盖 JS 传入的值（保证窗口关闭时调整的滑块值也生效），
  // 而那份缓存只有拖动滑块时才会更新。所以开窗前必须先把设置里的最大行数同步给原生，
  // 否则 App 重启后原生仍是初始值 5，表现为「设置里是 2 行、实际显示 5 行」。
  await setMaxLineNum(setting['desktopLyric.maxLineNum'])
  await showDesktopLyricView({
    isShowToggleAnima: setting['desktopLyric.showToggleAnima'],
    isSingleLine: setting['desktopLyric.isSingleLine'],
    isTransparentBackground: setting['desktopLyric.isTransparentBackground'],
    backgroundColor: setting['desktopLyric.style.backgroundColor'],
    isLock: setting['desktopLyric.isLock'],
    unplayColor: setting['desktopLyric.style.lyricUnplayColor'],
    playedColor: setting['desktopLyric.style.lyricPlayedColor'],
    shadowColor: setting['desktopLyric.style.lyricShadowColor'],
    opacity: setting['desktopLyric.style.opacity'],
    textSize: setting['desktopLyric.style.fontSize'],
    width: setting['desktopLyric.width'],
    maxLineNum: setting['desktopLyric.maxLineNum'],
    positionX: setting['desktopLyric.position.x'],
    positionY: setting['desktopLyric.position.y'],
    textPositionX: setting['desktopLyric.textPosition.x'],
    textPositionY: setting['desktopLyric.textPosition.y'],
  })
  await fillDesktopLyric()
}

/**
 * 仪表盘歌词：独立窗口、独立样式开关，不干涉主屏桌面歌词
 */
export const showClusterLyric = async() => {
  const setting = settingState.setting
  await setClusterMaxLineNum(setting['desktopLyric.cluster.maxLineNum'])
  await showClusterLyricView({
    isTransparentBackground: setting['desktopLyric.cluster.isTransparentBackground'],
    backgroundColor: setting['desktopLyric.cluster.style.backgroundColor'],
    unplayColor: setting['desktopLyric.cluster.style.lyricUnplayColor'],
    playedColor: setting['desktopLyric.cluster.style.lyricPlayedColor'],
    shadowColor: setting['desktopLyric.cluster.style.lyricShadowColor'],
    opacity: setting['desktopLyric.cluster.style.opacity'],
    textSize: setting['desktopLyric.cluster.style.fontSize'],
    width: setting['desktopLyric.cluster.width'],
    maxLineNum: setting['desktopLyric.cluster.maxLineNum'],
    positionX: setting['desktopLyric.cluster.position.x'],
    positionY: setting['desktopLyric.cluster.position.y'],
    textPositionX: setting['desktopLyric.cluster.textPosition.x'],
    textPositionY: setting['desktopLyric.cluster.textPosition.y'],
  })
  await fillDesktopLyric()
}

const fillDesktopLyric = async() => {
  const setting = settingState.setting
  let lrc = playerState.musicInfo.lrc ?? ''
  let tlrc = playerState.musicInfo.tlrc ?? ''
  let rlrc = playerState.musicInfo.rlrc ?? ''
  if (setting['player.isS2t']) {
    lrc = tranditionalize(lrc)
    tlrc = tranditionalize(tlrc)
  }
  // 用同步读取的播放进度，一次性完成「灌歌词 + 画当前行」。
  // 之前依赖 getPosition().then(play()) 的异步链在设置页路径上不生效，
  // 导致悬浮窗建好却始终空白，必须去详情页切一次 LRC 才显示。
  const curTimeMs = (playerState.progress?.nowPlayTime ?? 0) * 1000
  await setLyricAndPlay(lrc, tlrc, rlrc, curTimeMs)
  // 保留异步驱动作为兜底：同步进度可能因播放器刚启动而偏差，待真实进度就绪后校正
  const drivePlay = () => {
    void getPosition().then(position => {
      void play(position * 1000)
    })
  }
  drivePlay()

  // 歌词是异步加载的（getLyricInfo().then -> setMusicInfo + lyricUpdated）。
  // 若在歌词到货前打开桌面歌词，此时 lrc 为空串：原生层解析出 0 行，
  // play() 会因 lines.size()==0 直接 return，悬浮窗永远空白。
  // 订阅一次 lyricUpdated，等歌词就绪后补灌数据并补一次驱动。
  if (!lrc) {
    const handleLyricUpdated = () => {
      global.app_event.off('lyricUpdated', handleLyricUpdated)
      const updatedLrc = playerState.musicInfo.lrc ?? ''
      if (!updatedLrc) return
      const updatedTlrc = playerState.musicInfo.tlrc ?? ''
      const updatedRlrc = playerState.musicInfo.rlrc ?? ''
      void setLyric(updatedLrc, updatedTlrc, updatedRlrc).then(() => {
        drivePlay()
      })
    }
    global.app_event.on('lyricUpdated', handleLyricUpdated)
  }
}

export const hideDesktopLyric = async() => {
  return hideDesktopLyricView()
}

export const hideClusterLyric = async() => {
  return hideClusterLyricView()
}

export const playDesktopLyric = play
export const pauseDesktopLyric = pause
export const setDesktopLyric = setLyric
export const setDesktopLyricPlaybackRate = setPlaybackRate
export const toggleDesktopLyricTranslation = toggleTranslation
export const toggleDesktopLyricRoma = toggleRoma
export const toggleDesktopLyricLock = toggleLock
export const setDesktopLyricTransparentBackground = setTransparentBackground
export const setDesktopLyricBackgroundColor = setBackgroundColor
export const setDesktopLyricClusterBackgroundColor = setClusterBackgroundColor
export const setDesktopLyricColor = async(unplayColor: string | null, playedColor: string | null, shadowColor: string | null) => {
  return setColor(unplayColor ?? settingState.setting['desktopLyric.style.lyricUnplayColor'],
    playedColor ?? settingState.setting['desktopLyric.style.lyricPlayedColor'],
    shadowColor ?? settingState.setting['desktopLyric.style.lyricShadowColor'],
  )
}
export const setDesktopLyricClusterColor = async(unplayColor: string | null, playedColor: string | null, shadowColor: string | null) => {
  return setClusterColor(unplayColor ?? settingState.setting['desktopLyric.cluster.style.lyricUnplayColor'],
    playedColor ?? settingState.setting['desktopLyric.cluster.style.lyricPlayedColor'],
    shadowColor ?? settingState.setting['desktopLyric.cluster.style.lyricShadowColor'],
  )
}
export const setDesktopLyricClusterTextSize = setClusterTextSize
export const setDesktopLyricClusterTransparentBackground = setClusterTransparentBackground
export const setDesktopLyricClusterAlpha = setClusterAlpha
export const setDesktopLyricClusterWidth = setClusterWidth
export const setDesktopLyricClusterMaxLineNum = setClusterMaxLineNum
export const setDesktopLyricClusterTextPosition = async(x: LX.AppSetting['desktopLyric.cluster.textPosition.x'] | null, y: LX.AppSetting['desktopLyric.cluster.textPosition.y'] | null) => {
  return setClusterLyricTextPosition(x ?? settingState.setting['desktopLyric.cluster.textPosition.x'], y ?? settingState.setting['desktopLyric.cluster.textPosition.y'])
}
export const setDesktopLyricAlpha = setAlpha
export const setDesktopLyricTextSize = setTextSize
export const setShowDesktopLyricToggleAnima = setShowToggleAnima
export const setDesktopLyricSingleLine = setSingleLine
export const setDesktopLyricPosition = setPosition
export const setDesktopLyricMaxLineNum = setMaxLineNum
export const setDesktopLyricWidth = setWidth
export const setDesktopLyricTextPosition = async(x: LX.AppSetting['desktopLyric.textPosition.x'] | null, y: LX.AppSetting['desktopLyric.textPosition.y'] | null) => {
  return setLyricTextPosition(x ?? settingState.setting['desktopLyric.textPosition.x'], y ?? settingState.setting['desktopLyric.textPosition.y'])
}
export const checkDesktopLyricOverlayPermission = checkOverlayPermission
export const openDesktopLyricOverlayPermissionActivity = openOverlayPermissionActivity
export const onDesktopLyricPositionChange = onPositionChange
export const onDesktopLyricClusterPositionChange = onClusterPositionChange
export const setDesktopLyricClusterPosition = setClusterPosition


export const showRemoteLyric = async(isSend: boolean) => {
  await setSendLyricTextEvent(isSend)
  if (isSend) {
    let lrc = playerState.musicInfo.lrc ?? ''
    let tlrc = playerState.musicInfo.tlrc ?? ''
    let rlrc = playerState.musicInfo.rlrc ?? ''
    if (settingState.setting['player.isS2t']) {
      lrc = tranditionalize(lrc)
      tlrc = tranditionalize(tlrc)
    }
    await setLyric(lrc, tlrc, rlrc)
    if (playerState.isPlay && !global.lx.gettingUrlId) {
      void getPosition().then(position => {
        void play(position * 1000)
      })
    }
  }
}
