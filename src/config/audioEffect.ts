/**
 * 自研音效预设表（纯软件 EQ，不依赖车机系统均衡器预设）。
 *
 * 车机版精简为：关闭 + 6 个「蝰蛇（蟒蛇 / ViPER4）风格」预设。
 * 蝰蛇曲线按其听感风格（强劲低频 / 清晰人声 / 宽阔声场）仿制，非官方原值。
 *
 * 每条预设给出 5 段增益（dB），依次对应中心频率：
 * 60 Hz（超低频） / 230 Hz（低频） / 910 Hz（中频·人声） / 3600 Hz（中高频·咬字） / 14000 Hz（高频·空气感）
 *
 * 正值提升、负值衰减；实际生效时由原生层按设备实际频段插值到 5 段 peaking EQ 上。
 * 另外：原生 DSP 会在 EQ 之后叠加「响度归一化」，把不同歌曲的响度对齐并整体提升，
 * 解决切歌忽大忽小的问题（与所选音效无关，任何音效下都生效）。
 */

export const AUDIO_EFFECT_BAND_COUNT = 5

/** 默认音效：蝰蛇·流行（均衡讨喜，适合车机长时间听） */
export const DEFAULT_AUDIO_EFFECT_ID = 'viper_pop'

export type AudioEffectNameKey =
  | 'setting_play_audio_effect_off'
  | 'setting_play_audio_effect_viper_superbass'
  | 'setting_play_audio_effect_viper_vocal'
  | 'setting_play_audio_effect_viper_pop'
  | 'setting_play_audio_effect_viper_rock'
  | 'setting_play_audio_effect_viper_3d'
  | 'setting_play_audio_effect_viper_cinema'

export interface AudioEffectPreset {
  /** 预设 id，保存到设置项里 */
  id: string
  /** 多语言 key */
  nameKey: AudioEffectNameKey
  /** 5 段增益（dB） */
  gains: number[]
}

export const AUDIO_EFFECT_PRESETS: AudioEffectPreset[] = [
  { id: 'off', nameKey: 'setting_play_audio_effect_off', gains: [0, 0, 0, 0, 0] },
  { id: 'viper_superbass', nameKey: 'setting_play_audio_effect_viper_superbass', gains: [9, 5, -2, 0, 0] },
  { id: 'viper_vocal', nameKey: 'setting_play_audio_effect_viper_vocal', gains: [-2, -1, 5, 4, 1] },
  { id: 'viper_pop', nameKey: 'setting_play_audio_effect_viper_pop', gains: [3, 2, 0, 2, 3] },
  { id: 'viper_rock', nameKey: 'setting_play_audio_effect_viper_rock', gains: [5, 3, -2, 3, 4] },
  { id: 'viper_3d', nameKey: 'setting_play_audio_effect_viper_3d', gains: [3, 0, -1, 2, 7] },
  { id: 'viper_cinema', nameKey: 'setting_play_audio_effect_viper_cinema', gains: [6, 3, -1, 2, 3] },
]

/**
 * 取预设。找不到（如旧存档里还存着已删除的 rock/jazz 等 id）时回落到默认蝰蛇音效，
 * 保证老用户升级后自动用上蟒蛇音效，而不是静默变成关闭。
 */
export const getAudioEffectPreset = (id?: string): AudioEffectPreset => {
  return AUDIO_EFFECT_PRESETS.find(item => item.id === id)
    ?? AUDIO_EFFECT_PRESETS.find(item => item.id === DEFAULT_AUDIO_EFFECT_ID)
    ?? AUDIO_EFFECT_PRESETS[0]
}
