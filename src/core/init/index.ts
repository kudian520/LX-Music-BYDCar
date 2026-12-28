import { initSetting, updateSetting } from '@/core/common'
import registerPlaybackService from '@/plugins/player/service'
import initTheme from './theme'
import initI18n from './i18n'
import initUserApi from './userApi'
import initPlayer from './player'
import initPlayerInfo from './player/playInfo'
import { warmupPlayer } from '@/core/player/player'
import dataInit from './dataInit'
import initSync from './sync'
import initCommonState from './common'
import { initDeeplink } from './deeplink'
import { initVoiceCommand } from './voiceCommand'
import { setApiSource } from '@/core/apiSource'
import commonActions from '@/store/common/action'
import settingState from '@/store/setting/state'
import { bootLog } from '@/utils/bootLog'
import { setAutoStartEnabled, markBootProbe } from '@/utils/nativeModules/utils'
import { cheatTip } from '@/utils/tools'
import { initWyUserWithRefresh } from '@/store/user/service'
import { clearLegacyCoverFileCache } from '@/utils/listMusicPic'

let isFirstPush = true
const handlePushedHomeScreen = async() => {
  await cheatTip()
  if (!settingState.setting['common.isAgreePact']) {
    // 魔改版：自动同意许可协议，不再弹出首次协议窗
    updateSetting({ 'common.isAgreePact': true })
  }
  if (isFirstPush) {
    isFirstPush = false
    void initDeeplink()
  }
}

let isInited = false
export default async() => {
  // 并发防护：appLaunched 可能并发触发两次，init 必须只跑一次。
  // （此前在函数末尾才置位，两次并发调用都会完整执行，导致恢复播放跑两次、
  // 队列里出现两个占位曲，进而触发「队列结束 → 自动切歌」的启动自动播放。）
  if (isInited) return handlePushedHomeScreen
  isInited = true
  bootLog('Initing...')
  commonActions.setFontSize(global.lx.fontSize)
  bootLog('Font size changed.')
  const setting = await initSetting()
  bootLog('Setting inited.')
  // console.log(setting)

  // 车机开机自启状态兜底同步：设置页的 useEffect 只在用户进入设置页时才跑，
  // 全新安装 / 原生存储与 JS 设置可能不一致。每次 App 启动都按 JS setting 同步一次；
  // 原生侧已串行化写入、且只写 sp 开关并始终保持 BootReceiver 组件 ENABLED，
  // 绝不会因同步 false 而禁用组件（否则覆盖旧包后广播永远送不到）。
  void setAutoStartEnabled(setting['common.autoStart'])

  await initTheme(setting)
  bootLog('Theme inited.')
  await initI18n(setting)
  bootLog('I18n inited.')

  const apiSourceId = await initUserApi(setting)
  bootLog('User Api inited.')

  setApiSource(apiSourceId)
  bootLog('Api inited.')

  registerPlaybackService()
  bootLog('Playback Service Registered.')
  await initPlayer(setting)
  bootLog('Player inited.')

  // 车机：提前建立播放器会话（MediaSession），让车机的「音乐应用」列表与
  // 方向盘快捷键随时能识别到本应用；失败不影响正常使用。
  const warmupPromise = warmupPlayer()

  // 车机语音指令监听（比亚迪小迪 / 酷我协议）在播放器就绪后立即挂载。
  // 不能等到用户进首页：车机冷启动可能有提示弹窗未关，而语音指令必须是"一说话就生效"。
  void initVoiceCommand()
  bootLog('Voice command inited.')
  await dataInit(setting)
  bootLog('Data inited.')
  void clearLegacyCoverFileCache()

  // 车机：恢复上次播放（暂停状态，不自动出声）。
  // 这样车机媒体卡片能显示真实的歌名 / 歌手 / 封面，本应用也始终是活跃的媒体应用。
  // 恢复逻辑见 init/player/playInfo.ts（原先被注释掉，等于启动完全不恢复）。
  // 先等会话建好，避免与预热并发导致播放器尚未初始化就恢复。
  await warmupPromise
  markBootProbe('MediaSession 预热完成')
  void initPlayerInfo(setting).then(() => {
    markBootProbe('恢复上次播放决策执行完毕')
  }).catch(err => {
    markBootProbe(`恢复上次播放失败: ${String(err)}`)
    console.log('恢复上次播放失败:', err)
  })

  await initCommonState(setting)
  bootLog('Common State inited.')

  void initSync(setting)
  bootLog('Sync inited.')

  // 初始化网易云登录态：启动探活 + 必要时续期，随后拉取 UID/喜欢列表/歌单等
  void initWyUserWithRefresh()
  bootLog('Wy user inited.')

  // syncSetting()

  return handlePushedHomeScreen
}
