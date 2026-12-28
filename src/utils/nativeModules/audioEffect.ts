import { NativeModules } from 'react-native'

import { getAudioEffectPreset } from '@/config/audioEffect'

const { AudioEffectModule } = NativeModules

export interface AudioEffectInfo {
  /** 当前生效的每段增益（dB） */
  gains: number[]
  /** 频段中心频率（Hz） */
  bandFrequencies: number[]
  /** 当前是否为非直通状态 */
  active: boolean
  /** 统一音量（响度归一化）是否开启 */
  loudnessNormalize: boolean
}

/**
 * 下发音效增益曲线。传入预设 id，内部取出对应曲线下发到原生层。
 * 原生层为全局单例，播放中也可立即生效。
 */
export const applyAudioEffect = async(presetId: string): Promise<boolean> => {
  try {
    if (!AudioEffectModule) return false
    const preset = getAudioEffectPreset(presetId)
    await AudioEffectModule.setGains(preset.gains)
    return true
  } catch (err) {
    console.log('[audio effect] apply failed:', err)
    return false
  }
}

/**
 * 开关「统一音量」（响度归一化）。原生处理器是常驻单例，播放中切换立即生效。
 * 关闭后音频保持原歌曲音量，所选音效（EQ）仍照常生效，两者互不干扰。
 */
export const setLoudnessNormalize = async(enabled: boolean): Promise<boolean> => {
  try {
    if (!AudioEffectModule) return false
    await AudioEffectModule.setLoudnessNormalize(enabled)
    return true
  } catch (err) {
    console.log('[audio effect] set loudness normalize failed:', err)
    return false
  }
}

/**
 * 获取当前生效的音效信息（用于调试面板）
 */
export const getAudioEffectInfo = async(): Promise<AudioEffectInfo | null> => {
  try {
    if (!AudioEffectModule) return null
    return await AudioEffectModule.getInfo() as AudioEffectInfo
  } catch (err) {
    console.log('[audio effect] get info failed:', err)
    return null
  }
}

/**
 * 关闭音效（恢复直通）
 */
export const resetAudioEffect = async(): Promise<boolean> => {
  try {
    if (!AudioEffectModule) return false
    await AudioEffectModule.reset()
    return true
  } catch (err) {
    console.log('[audio effect] reset failed:', err)
    return false
  }
}
