import { memo, useRef, useState } from 'react'
import { View } from 'react-native'
import Button from '../../components/Button'
import ConfirmAlert, { type ConfirmAlertType } from '@/components/common/ConfirmAlert'
import Text from '@/components/common/Text'
import { createStyle, toast } from '@/utils/tools'
import { useI18n } from '@/lang'
import { useTheme } from '@/store/theme/hook'
import { checkLatestRelease, applyLatestRelease, type CheckResult, type ReleaseInfo } from '@/core/sourceUpdater'

export default memo(() => {
  const t = useI18n()
  const theme = useTheme()
  const alertRef = useRef<ConfirmAlertType>(null)
  const [checking, setChecking] = useState(false)
  const [applying, setApplying] = useState(false)
  const [result, setResult] = useState<CheckResult | null>(null)
  const [confirmText, setConfirmText] = useState('')

  const btnLabel = checking
    ? t('source_update_checking')
    : applying
      ? t('source_update_applying')
      : t('source_update_btn')

  const handleCheck = async() => {
    if (checking || applying) return
    setChecking(true)
    try {
      const check = await checkLatestRelease()
      setResult(check)
      if (check.hasUpdate) {
        setConfirmText(t('source_update_confirm'))
        alertRef.current?.setVisible(true)
      } else {
        toast(t('source_update_latest', { tag: check.currentTag }), 'long')
      }
    } catch (err: any) {
      toast(t('source_update_check_failed', { message: err?.message ?? String(err) }), 'long')
    } finally {
      setChecking(false)
    }
  }

  const handleApply = async() => {
    if (!result || applying) return
    const latest: ReleaseInfo = result.latest
    setApplying(true)
    setConfirmText(t('source_update_applying'))
    try {
      const res = await applyLatestRelease(latest)
      alertRef.current?.setVisible(false)
      toast(t('source_update_success', { imported: res.imported, tag: latest.tag }), 'long')
    } catch (err: any) {
      alertRef.current?.setVisible(false)
      toast(t('source_update_apply_failed', { message: err?.message ?? String(err) }), 'long')
    } finally {
      setApplying(false)
    }
  }

  const bodyText = result
    ? `${t('source_update_found', { tag: result.latest.tag })}\n\n${result.latest.body || t('source_update_no_desc')}`
    : ''

  return (
    <>
      <Button disabled={checking || applying} onPress={handleCheck}>{btnLabel}</Button>
      <ConfirmAlert
        ref={alertRef}
        title={t('source_update_title')}
        onConfirm={handleApply}
        confirmText={confirmText}
        disabledConfirm={applying}
      >
        <View style={styles.content}>
          <Text size={13}>{bodyText}</Text>
          <Text size={12} color={theme['c-500']} style={styles.note}>{t('source_update_note')}</Text>
        </View>
      </ConfirmAlert>
    </>
  )
})

const styles = createStyle({
  content: {
    flexShrink: 1,
  },
  note: {
    marginTop: 10,
  },
})
