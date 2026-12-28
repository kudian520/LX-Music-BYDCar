import { memo } from 'react'
import { View } from 'react-native'
import { useSettingValue } from '@/store/setting/hook'
import { useI18n } from '@/lang'
import { createStyle } from '@/utils/tools'

import CheckBoxItem from '../../components/CheckBoxItem'
import { setDesktopLyricTransparentBackground } from '@/core/desktopLyric'
import { updateSetting } from '@/core/common'

export default memo(() => {
  const t = useI18n()
  const isTransparentBackground = useSettingValue('desktopLyric.isTransparentBackground')
  const setTransparent = (isTransparent: boolean) => {
    void setDesktopLyricTransparentBackground(isTransparent).then(() => {
      updateSetting({ 'desktopLyric.isTransparentBackground': isTransparent })
    })
  }

  return (
    <View style={styles.content}>
      <CheckBoxItem
        check={isTransparentBackground}
        onChange={setTransparent}
        helpDesc={t('setting_lyric_desktop_transparent_bg_tip')}
        label={t('setting_lyric_desktop_transparent_bg')}
      />
    </View>
  )
})

const styles = createStyle({
  content: {
    marginTop: 5,
  },
})
