import { memo, useRef, useEffect } from 'react'
import { View } from 'react-native'

import { updateSetting } from '@/core/common'
import { useI18n } from '@/lang'
import { createStyle, toast } from '@/utils/tools'
import { useSettingValue } from '@/store/setting/hook'
import { openAutoStartSetting, setAutoStartEnabled } from '@/utils/nativeModules/utils'
import ConfirmAlert, { type ConfirmAlertType } from '@/components/common/ConfirmAlert'

import CheckBoxItem from '../../components/CheckBoxItem'

export default memo(() => {
  const t = useI18n()
  const alertRef = useRef<ConfirmAlertType>(null)
  const autoStart = useSettingValue('common.autoStart')

  // 每次进入设置页/开关变化时把状态同步到原生层（原生读不到 JS 的 setting）
  useEffect(() => {
    void setAutoStartEnabled(autoStart)
  }, [autoStart])

  const handleChange = (value: boolean) => {
    if (value) {
      // 开启时先弹说明框，用户确认「去设置」后才真正置位
      alertRef.current?.setVisible(true)
      return
    }
    updateSetting({ 'common.autoStart': false })
  }

  const handleGoSetting = () => {
    alertRef.current?.setVisible(false)
    updateSetting({ 'common.autoStart': true })
    void openAutoStartSetting().then((ok) => {
      toast(ok
        ? t('setting_basic_auto_start_opened')
        : t('setting_basic_auto_start_open_failed'))
    }).catch(() => {
      toast(t('setting_basic_auto_start_open_failed'))
    })
  }

  return (
    <View style={styles.content}>
      <CheckBoxItem
        check={autoStart}
        label={t('setting_basic_auto_start')}
        helpDesc={t('setting_basic_auto_start_tip')}
        onChange={handleChange}
      />
      <ConfirmAlert
        ref={alertRef}
        title={t('setting_basic_auto_start_title')}
        text={t('setting_basic_auto_start_desc')}
        cancelText={t('cancel')}
        confirmText={t('setting_basic_auto_start_go')}
        onConfirm={handleGoSetting}
      />
    </View>
  )
})

const styles = createStyle({
  content: {
    marginTop: 5,
  },
})
