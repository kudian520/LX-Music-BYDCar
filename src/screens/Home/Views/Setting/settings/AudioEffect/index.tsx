import { memo } from 'react'
import { TouchableOpacity, View } from 'react-native'

import { AUDIO_EFFECT_PRESETS } from '@/config/audioEffect'
import Text from '@/components/common/Text'
import Section from '../../components/Section'
import { updateSetting } from '@/core/common'
import { useI18n } from '@/lang'
import { useSettingValue } from '@/store/setting/hook'
import { useTheme } from '@/store/theme/hook'
import { createStyle, toast } from '@/utils/tools'
import { applyAudioEffect } from '@/utils/nativeModules/audioEffect'

export default memo(() => {
  const t = useI18n()
  const theme = useTheme()
  const presetId = useSettingValue('player.audioEffectPreset')
  const isEnableAudioOffload = useSettingValue('player.isEnableAudioOffload')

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
    <Section title={t('setting_play_audio_effect')}>
      <View style={styles.tipBox}>
        <Text size={13} style={styles.tip}>{t('setting_play_audio_effect_tip')}</Text>
      </View>
      <View style={styles.list}>
        {AUDIO_EFFECT_PRESETS.map(preset => {
          const active = preset.id === presetId
          return (
            <TouchableOpacity
              key={preset.id}
              activeOpacity={0.6}
              onPress={() => { void handleSelect(preset.id) }}
              style={{
                ...styles.item,
                backgroundColor: active ? theme['c-primary-background-active'] : 'transparent',
                borderColor: active ? theme['c-primary'] : theme['c-border-background'],
              }}
            >
              <View style={[styles.radio, { borderColor: active ? theme['c-primary'] : theme['c-600'] }]}>
                {active ? <View style={[styles.radioDot, { backgroundColor: theme['c-primary'] }]} /> : null}
              </View>
              <Text size={16} color={active ? theme['c-primary-font'] : theme['c-font']}>{t(preset.nameKey)}</Text>
            </TouchableOpacity>
          )
        })}
      </View>
    </Section>
  )
})

const styles = createStyle({
  tipBox: {
    marginBottom: 12,
    paddingHorizontal: 2,
  },
  tip: {
    opacity: 0.6,
    lineHeight: 19,
  },
  list: {
    flexGrow: 0,
  },
  item: {
    flexDirection: 'row',
    alignItems: 'center',
    borderWidth: 1,
    borderRadius: 8,
    paddingVertical: 12,
    paddingHorizontal: 14,
    marginBottom: 8,
  },
  radio: {
    width: 20,
    height: 20,
    borderRadius: 10,
    borderWidth: 2,
    alignItems: 'center',
    justifyContent: 'center',
    marginRight: 12,
  },
  radioDot: {
    width: 10,
    height: 10,
    borderRadius: 5,
  },
})
