import initPlayer from './player'
import initPlayStatus from './playStatus'
import initPlayerEvent from './playerEvent'
import initWatchList from './watchList'
import initPlayProgress from './playProgress'
import initPreloadNextMusic from './preloadNextMusic'
import initLyric from './lyric'

export default async(setting: LX.AppSetting) => {
  await initPlayer(setting)
  await initLyric(setting)
  // 恢复上次播放（initPlayInfo）统一由 init/index.ts 在 warmupPlayer 完成后调用一次，
  // 避免这里与车机预热流程重复调用导致两次恢复、两次自动播放竞态。
  initPlayStatus()
  initPlayerEvent()
  initWatchList()
  initPlayProgress()
  initPreloadNextMusic()
}
