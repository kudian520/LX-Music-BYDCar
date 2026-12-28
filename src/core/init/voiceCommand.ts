import { AppState, DeviceEventEmitter, ToastAndroid } from 'react-native'
import TrackPlayer from 'react-native-track-player'
import { initial } from '@/plugins/player'
import { playList } from '@/core/player/player'
import { getList } from '@/core/player/playInfo'
import { LIST_IDS } from '@/config/constant'
import { handleMusicAction } from './deeplink/musicAction'
import { handlePlayerAction, type PlayerAction } from './deeplink/playerAction'
import { consumePendingCommand, clearPendingCommand, setVoiceTipEnabled, reregisterVoice, reportVoiceDebug, type VoiceCommandParams } from '@/utils/nativeModules/voice'
import settingState from '@/store/setting/state'
import { applyAudioEffect, setLoudnessNormalize } from '@/utils/nativeModules/audioEffect'

const EVENT_NAME = 'voice-command'
const DUPLICATE_WINDOW = 2000

let lastSearchKey = ''
let lastSearchTime = 0

const isDuplicateSearch = (key: string) => {
  const now = Date.now()
  if (key === lastSearchKey && now - lastSearchTime < DUPLICATE_WINDOW) return true
  lastSearchKey = key
  lastSearchTime = now
  return false
}

const isTipEnabled = () => !!settingState.setting['player.isShowVoiceTip']

const mediaActionMap: Record<string, PlayerAction> = {
  MEDIA_NEXT: 'skipNext',
  MEDIA_PRE: 'skipPrev',
  MEDIA_PLAY: 'play',
  MEDIA_PAUSE: 'pause',
  MEDIA_PLAY_PAUSE: 'togglePlay',
  // 车机语音媒体控制
  MEDIA_FORWARD: 'forward',
  MEDIA_REWIND: 'backward',
  PLAY_MODE: 'togglePlayMode',
}

// 车机/方向盘下发的控制指令写法不统一：有的发 MEDIA_NEXT，有的发 next / NEXT /
// skipNext / MEDIA_NEXT_TRACK 等。仅靠上面的精确匹配会漏掉，导致「下一首没反应」。
// 这里做一次归一化：去空格/连字符/下划线、转大写，再按语义别名兜底。
const resolvePlayerAction = (raw?: string): PlayerAction | undefined => {
  if (!raw) return undefined
  const key = raw.trim().toUpperCase().replace(/[\s_\-]/g, '')
  const aliases: Record<string, PlayerAction> = {
    // 下一首
    MEDIANEXT: 'skipNext', NEXT: 'skipNext', NEXTTRACK: 'skipNext', SKIPNEXT: 'skipNext',
    SKIPTONEXT: 'skipNext', GONEXT: 'skipNext', PLAYNEXT: 'skipNext', FORWARDTRACK: 'skipNext',
    // 上一首
    MEDIAPRE: 'skipPrev', MEDIAPREV: 'skipPrev', MEDIAPREVIOUS: 'skipPrev',
    PRE: 'skipPrev', PREV: 'skipPrev', PREVIOUS: 'skipPrev', PREVTRACK: 'skipPrev',
    SKIPPREV: 'skipPrev', SKIPTOPREV: 'skipPrev', LAST: 'skipPrev', BACKTRACK: 'skipPrev',
    // 播放 / 暂停 / 切换
    MEDIAPLAY: 'play', PLAY: 'play', RESUME: 'play', START: 'play',
    MEDIAPAUSE: 'pause', PAUSE: 'pause',
    MEDIAPLAYPAUSE: 'togglePlay', PLAYPAUSE: 'togglePlay', TOGGLE: 'togglePlay', TOGGLEPLAY: 'togglePlay',
    // 快进 / 快退
    MEDIAFORWARD: 'forward', FORWARD: 'forward', FF: 'forward', SEEKFORWARD: 'forward',
    MEDIAREWIND: 'backward', REWIND: 'backward', MEDIABACKWARD: 'backward', BACKWARD: 'backward', FB: 'backward', SEEKBACKWARD: 'backward',
    // 播放模式
    PLAYMODE: 'togglePlayMode', MODE: 'togglePlayMode', CYCLEMODE: 'togglePlayMode', LOOPMODE: 'togglePlayMode',
  }
  return mediaActionMap[raw.trim()] ?? aliases[key]
}

const recoverPlayer = async() => {
  try {
    try {
      await TrackPlayer.destroy()
    } catch (err: any) {
      console.log('TrackPlayer.destroy error:', err?.message)
    }
    global.lx.playerStatus.isInitialized = false
    global.lx.playerStatus.isIniting = false
    await initial({
      volume: settingState.setting['player.volume'],
      playRate: settingState.setting['player.playbackRate'],
      cacheSize: settingState.setting['player.cacheSize'] ? parseInt(settingState.setting['player.cacheSize']) : 0,
      isHandleAudioFocus: settingState.setting['player.isHandleAudioFocus'],
      // 响度归一化走软件处理链，offload 会绕过它，车机版强制关闭
      isEnableAudioOffload: false,
    })
    // destroy() 会重建 ExoPlayer 实例，原生音效/归一化单例可能随之重建。
    // 重新下发一遍已保存的音效曲线与统一音量开关，保证恢复后状态与设置页一致。
    void applyAudioEffect(settingState.setting['player.audioEffectPreset'] ?? 'off')
    void setLoudnessNormalize(settingState.setting['player.isLoudnessNormalize'] ?? true)
  } catch (err: any) {
    console.log('recoverPlayer error:', err?.message)
  }
}

const handleVoiceCommand = async(params: VoiceCommandParams, isRetry = false) => {
  // 无论后续是否提前 return（去重 / 空关键词 / 未识别指令），都第一时间清掉 pending，
  // 避免残留到下次开机被 consume 重放（表现为「重启后又播一次以前搜的歌」）。
  clearPendingCommand()
  if (!isRetry && params.type === 'searchPlay') {
    const name = (params.keyword ?? '').trim() || (params.artist ?? '').trim()
    if (name && isDuplicateSearch(`searchPlay|${name}`)) {
      console.log('voice-command duplicate skipped:', name)
      return
    }
  }
  if (!isRetry) console.log('voice-command', params)
  reportVoiceDebug('JS收到', `type=${params.type}${params.keyword ? ` 关键词=${params.keyword}` : ''}${params.artist ? ` 歌手=${params.artist}` : ''}`)
  try {
    switch (params.type) {
      case 'searchPlay': {
        const keyword = params.keyword?.trim() ?? ''
        const artist = params.artist?.trim() ?? ''
        const name = keyword || artist
        if (!name) return
        if (isTipEnabled()) ToastAndroid.show(`正在搜索: ${name}`, ToastAndroid.SHORT)
        const handled = await handleMusicAction('searchPlay', {
          paths: [],
          data: {
            name,
            singer: keyword ? artist : '',
          },
        })
        // false 表示没匹配到（或检索期间用户切了列表），这时候不能再报「成功」
        if (handled === false) {
          reportVoiceDebug('未找到', `type=searchPlay 未匹配到：${name}${artist ? ' / ' + artist : ''}`)
          return
        }
        break
      }
      case 'player': {
        const action = resolvePlayerAction(params.playerAction)
        if (action == null) {
          // 记下无法识别的原始指令，便于用调试面板定位新车型/版本的写法
          reportVoiceDebug('未识别控制', `playerAction=${params.playerAction ?? '(空)'}`)
          return
        }
        await handlePlayerAction(action)
        break
      }
      case 'playFavorite': {
        const loveList = getList(LIST_IDS.LOVE)
        if (!loveList.length) {
          if (isTipEnabled()) ToastAndroid.show('我喜欢列表为空', ToastAndroid.LONG)
          return
        }
        await playList(LIST_IDS.LOVE, 0)
        break
      }
      case 'continuePlay':
        await handlePlayerAction('play')
        break
      case 'openApp':
      default:
        break
    }
    reportVoiceDebug('执行完成', `type=${params.type} 成功`)
  } catch (err: any) {
    console.log('voice command error:', err?.message)
    reportVoiceDebug('执行失败', String(err?.message ?? err))
    if (!isRetry) {
      reportVoiceDebug('重试', '正在重建播放器后重试一次')
      await recoverPlayer()
      return handleVoiceCommand(params, true)
    }
    if (isTipEnabled()) ToastAndroid.show('语音指令执行失败', ToastAndroid.LONG)
  }
}

export const initVoiceCommand = async() => {
  setVoiceTipEnabled(isTipEnabled())
  const subscription = DeviceEventEmitter.addListener(EVENT_NAME, handleVoiceCommand)
  AppState.addEventListener('change', state => {
    if (state === 'active') reregisterVoice()
  })
  const pending = await consumePendingCommand()
  if (pending) void handleVoiceCommand(pending)
  return () => {
    subscription.remove()
  }
}
