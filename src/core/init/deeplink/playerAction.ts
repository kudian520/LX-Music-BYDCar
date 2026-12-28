import { collectMusic, dislikeMusic, pause, play, playNext, playPrev, togglePlay, uncollectMusic } from '@/core/player/player'
import { allowSkipAction } from '@/core/player/skipGuard'
import { getPosition, setCurrentTime } from '@/plugins/player'
import { updateSetting } from '@/core/common'
import settingState from '@/store/setting/state'

export type PlayerAction =
  | 'play'
  | 'pause'
  | 'skipNext'
  | 'skipPrev'
  | 'togglePlay'
  | 'collect'
  | 'uncollect'
  | 'dislike'
  // 车机语音：快进 / 快退（对应车机协议的 MEDIA_FORWARD / MEDIA_REWIND）
  | 'forward'
  | 'backward'
  // 车机语音：切换播放模式（列表循环 / 单曲循环 / 随机）
  | 'togglePlayMode'

const SEEK_STEP = 15

export const handlePlayerAction = async(action: PlayerAction) => {
  switch (action) {
    case 'play':
      play()
      break
    case 'pause':
      void pause()
      break
    case 'skipNext':
      if (!allowSkipAction('next')) break
      void playNext()
      break
    case 'skipPrev':
      if (!allowSkipAction('prev')) break
      void playPrev()
      break
    case 'togglePlay':
      togglePlay()
      break
    case 'collect':
      collectMusic()
      break
    case 'uncollect':
      uncollectMusic()
      break
    case 'dislike':
      void dislikeMusic()
      break
    case 'forward': {
      try {
        const position = await getPosition()
        await setCurrentTime(position + SEEK_STEP)
      } catch (err) {
        console.log('voice forward failed:', err)
      }
      break
    }
    case 'backward': {
      try {
        const position = await getPosition()
        await setCurrentTime(Math.max(0, position - SEEK_STEP))
      } catch (err) {
        console.log('voice backward failed:', err)
      }
      break
    }
    case 'togglePlayMode': {
      try {
        const current = settingState.setting['player.togglePlayMethod']
        const next = current == 'random' ? 'listLoop' : 'random'
        updateSetting({ 'player.togglePlayMethod': next })
      } catch (err) {
        console.log('voice toggle play mode failed:', err)
      }
      break
    }
    // default: throw new Error('Unknown action: ' + (action as any ?? ''))
  }
}
