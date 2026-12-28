import { memo, useRef, useState, useEffect } from 'react'
import { View } from 'react-native'
import { externalDirectoryPath, readFile, existsFile, unlink } from '@/utils/fs'

import SubTitle from '../../components/SubTitle'
import Button from '../../components/Button'
import { createStyle, toast } from '@/utils/tools'
import ConfirmAlert, { type ConfirmAlertType } from '@/components/common/ConfirmAlert'
import { useI18n } from '@/lang'
import Text from '@/components/common/Text'

const PROBE_FILE = `${externalDirectoryPath}/boot_probe.log`

export default memo(() => {
  const t = useI18n()
  const alertRef = useRef<ConfirmAlertType>(null)
  const [probeText, setProbeText] = useState('')
  const isUnmountedRef = useRef(true)

  const loadProbe = () => {
    void (async() => {
      let text = ''
      try {
        if (await existsFile(PROBE_FILE)) text = await readFile(PROBE_FILE, 'utf8')
      } catch (err) {
        text = `读取失败：${String(err)}`
      }
      if (isUnmountedRef.current) return
      setProbeText(text.replace(/^\n+|\n+$/, ''))
    })()
  }

  const openModal = () => {
    loadProbe()
    alertRef.current?.setVisible(true)
  }

  const handleClean = () => {
    void unlink(PROBE_FILE).catch(() => {}).then(() => {
      toast(t('setting_other_boot_probe_clean_success'))
      loadProbe()
    })
  }

  useEffect(() => {
    isUnmountedRef.current = false
    return () => {
      isUnmountedRef.current = true
    }
  }, [])

  return (
    <>
      <SubTitle title={t('setting_other_boot_probe')}>
        <View style={styles.btn}>
          <Button onPress={openModal}>{t('setting_other_boot_probe_show')}</Button>
        </View>
      </SubTitle>
      <ConfirmAlert
        ref={alertRef}
        title={t('setting_other_boot_probe')}
        cancelText={t('setting_other_log_btn_hide')}
        confirmText={t('setting_other_log_btn_clean')}
        onConfirm={handleClean}
        showConfirm={!!probeText}
        reverseBtn={true}>
        <View onStartShouldSetResponder={() => true}>
          {
            probeText
              ? <Text selectable size={13}>{ probeText }</Text>
              : <Text size={13}>{t('setting_other_boot_probe_tip_null')}</Text>
          }
        </View>
      </ConfirmAlert>
    </>
  )
})

const styles = createStyle({
  btn: {
    flexDirection: 'row',
  },
})
