import { saveSettingNow, updateSetting } from '@/core/common'
import { useI18n } from '@/lang'
import { createStyle, toast } from '@/utils/tools'
import { memo } from 'react'
import { View } from 'react-native'
import { useSettingValue } from '@/store/setting/hook'
import { setLoudnessNormalize } from '@/utils/nativeModules/audioEffect'


import CheckBoxItem from '../../components/CheckBoxItem'

/**
 * 统一音量（响度归一化）开关。
 *
 * 开启：原生 DSP 把不同歌曲的响度对齐并整体放大，切歌不忽大忽小。
 * 关闭：完全按歌曲原始音量播放，方便与开启状态直接对比。
 * 与音效预设相互独立——关掉统一音量不影响已选的 EQ 音效。
 */
export default memo(() => {
  const t = useI18n()
  const enabled = useSettingValue('player.isLoudnessNormalize')

  const handleChange = async(isEnable: boolean) => {
    updateSetting({ 'player.isLoudnessNormalize': isEnable })
    // 立即落盘：车机切完开关可能马上断电，等不及 100ms 的节流写入
    saveSettingNow()
    const success = await setLoudnessNormalize(isEnable)
    if (!success) toast(t('setting_play_loudness_failed'))
  }

  return (
    <View style={styles.content}>
      <CheckBoxItem
        check={enabled}
        onChange={(isEnable) => { void handleChange(isEnable) }}
        helpDesc={t('setting_play_loudness_tip')}
        label={t('setting_play_loudness')}
      />
    </View>
  )
})


const styles = createStyle({
  content: {
    marginTop: 5,
  },
})
