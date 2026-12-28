import { memo, useState } from 'react'
import { TouchableOpacity, View } from 'react-native'

import { AUDIO_EFFECT_PRESETS, getAudioEffectPreset } from '@/config/audioEffect'
import CheckBox from '@/components/common/CheckBox'
import Text from '@/components/common/Text'
import { updateSetting } from '@/core/common'
import { useI18n } from '@/lang'
import { useSettingValue } from '@/store/setting/hook'
import { createStyle, toast } from '@/utils/tools'
import { applyAudioEffect } from '@/utils/nativeModules/audioEffect'

export default memo(() => {
  const t = useI18n()
  const presetId = useSettingValue('player.audioEffectPreset')
  const isEnableAudioOffload = useSettingValue('player.isEnableAudioOffload')
  const [show, setShow] = useState(false)

  const current = getAudioEffectPreset(presetId)

  const handleSelect = async(id: string) => {
    if (id === presetId) return
    updateSetting({ 'player.audioEffectPreset': id })
    const success = await applyAudioEffect(id)
    if (!success) {
      toast(t('setting_play_audio_effect_failed'))
      return
    }
    // 音频卸载会绕过软件音效处理链，选中音效时需要一并关闭
    if (id !== 'off' && isEnableAudioOffload) {
      updateSetting({ 'player.isEnableAudioOffload': false })
      toast(t('setting_play_audio_effect_offload_tip'))
    }
  }

  return (
    <View style={styles.content}>
      <TouchableOpacity style={styles.header} onPress={() => { setShow(!show) }} activeOpacity={0.5}>
        <Text style={styles.title}>{t('setting_play_audio_effect')}</Text>
        <Text style={styles.value}>{t(current.nameKey)}{show ? '  ▾' : '  ▸'}</Text>
      </TouchableOpacity>
      {show
        ? (
          <View style={styles.list}>
            {AUDIO_EFFECT_PRESETS.map(preset => (
              <CheckBox
                key={preset.id}
                check={preset.id === presetId}
                label={t(preset.nameKey)}
                onChange={() => { void handleSelect(preset.id) }}
                marginBottom={8}
              />
            ))}
            <Text style={styles.tip}>{t('setting_play_audio_effect_tip')}</Text>
          </View>
          )
        : null}
    </View>
  )
})

const styles = createStyle({
  content: {
    marginTop: 10,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingVertical: 6,
  },
  title: {
    fontSize: 15,
  },
  value: {
    fontSize: 14,
    opacity: 0.6,
  },
  list: {
    marginTop: 8,
    paddingLeft: 10,
  },
  tip: {
    fontSize: 12,
    opacity: 0.5,
    marginTop: 2,
  },
})
