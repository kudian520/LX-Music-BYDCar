import { memo, useRef, useState } from 'react'
import { ScrollView, View } from 'react-native'
import { Navigation } from 'react-native-navigation'

import Button from '@/components/common/Button'
import Text from '@/components/common/Text'
import { createStyle } from '@/utils/tools'
import { sizeFormate } from '@/utils'
import { useTheme } from '@/store/theme/hook'
import {
  cancelAppUpdateDownload,
  downloadAppUpdate,
  installAppUpdate,
  markAppUpdateHandled,
  type AppRelease,
} from '@/core/appUpdater'
import ModalContent from './ModalContent'

type ModalStatus = 'idle' | 'downloading' | 'downloaded' | 'error'

interface Props {
  componentId: string
  release: AppRelease
}

const AppUpdateModal = memo(({ componentId, release }: Props) => {
  const theme = useTheme()
  const [status, setStatus] = useState<ModalStatus>('idle')
  const [progress, setProgress] = useState({ current: 0, total: release.size })
  const [error, setError] = useState('')
  const canceledRef = useRef(false)

  const dismiss = () => {
    void Navigation.dismissOverlay(componentId)
  }

  // 单次取消：只关弹窗、不写忽略标记，下次冷启动仍会提示
  const handleCancel = () => {
    cancelAppUpdateDownload()
    dismiss()
  }

  const handleIgnore = async() => {
    await markAppUpdateHandled(release.tag)
    dismiss()
  }

  const handleUpdate = async() => {
    if (status === 'downloading') return
    canceledRef.current = false
    setError('')
    setProgress({ current: 0, total: release.size })
    setStatus('downloading')
    try {
      const path = await downloadAppUpdate(release, (current, total) => {
        setProgress({ current, total })
      })
      if (canceledRef.current) return
      await installAppUpdate(path)
      await markAppUpdateHandled(release.tag)
      setStatus('downloaded')
      dismiss()
    } catch (err: any) {
      if (canceledRef.current) {
        setStatus('idle')
        return
      }
      setError(err?.message ?? String(err))
      setStatus('error')
    }
  }

  const handleCancelDownload = () => {
    canceledRef.current = true
    cancelAppUpdateDownload()
  }

  const percent = progress.total > 0
    ? Math.min(100, Math.round(progress.current / progress.total * 100))
    : 0
  const btnStyle = { ...styles.btn, backgroundColor: theme['c-button-background'] } as const

  return (
    <ModalContent>
      <View style={styles.main}>
        <Text style={styles.title}>发现新版本：{release.tag}</Text>
        <Text style={styles.label}>更新内容：</Text>
        <ScrollView style={styles.changeLog} nestedScrollEnabled>
          <Text style={styles.text}>{release.body || '（无更新说明）'}</Text>
        </ScrollView>

        {status === 'downloading' ? (
          <View style={styles.progressBox}>
            <Text style={styles.text}>
              正在下载 {release.assetName}... {percent}% ({sizeFormate(progress.current)} / {sizeFormate(progress.total)})
            </Text>
            <View style={styles.progressTrack}>
              <View style={[styles.progressFill, { width: `${percent}%`, backgroundColor: theme['c-primary'] }]} />
            </View>
          </View>
        ) : null}

        {status === 'error' ? <Text style={styles.errorText}>更新失败：{error}</Text> : null}

        <View style={styles.btns}>
          {status === 'downloading' ? (
            <Button style={btnStyle} onPress={handleCancelDownload}>
              <Text color={theme['c-button-font']}>取消下载</Text>
            </Button>
          ) : (
            <>
              <Button style={btnStyle} onPress={handleCancel}>
                <Text color={theme['c-button-font']}>取消</Text>
              </Button>
              <Button style={btnStyle} onPress={() => { void handleIgnore() }}>
                <Text color={theme['c-button-font']}>忽略此版本</Text>
              </Button>
              <Button style={btnStyle} onPress={() => { void handleUpdate() }}>
                <Text color={theme['c-button-font']}>{status === 'error' ? '重试' : '更新'}</Text>
              </Button>
            </>
          )}
        </View>
      </View>
    </ModalContent>
  )
})

const styles = createStyle({
  main: {
    flexShrink: 1,
    marginTop: 15,
    marginLeft: 15,
    marginRight: 15,
    marginBottom: 20,
  },
  title: {
    fontSize: 18,
    textAlign: 'center',
    marginBottom: 15,
  },
  label: {
    fontSize: 14,
    fontWeight: 'bold',
    marginBottom: 6,
  },
  text: {
    fontSize: 13,
    lineHeight: 18,
  },
  changeLog: {
    maxHeight: 180,
    padding: 8,
    borderRadius: 4,
    backgroundColor: 'rgba(128, 128, 128, 0.14)',
  },
  progressBox: {
    marginTop: 10,
  },
  progressTrack: {
    height: 8,
    marginTop: 8,
    borderRadius: 4,
    overflow: 'hidden',
    backgroundColor: 'rgba(128, 128, 128, 0.3)',
  },
  progressFill: {
    height: 8,
    borderRadius: 4,
  },
  errorText: {
    fontSize: 13,
    color: '#e64545',
    marginTop: 8,
  },
  btns: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'center',
    marginTop: 15,
  },
  btn: {
    flex: 1,
    minWidth: 90,
    paddingTop: 10,
    paddingBottom: 10,
    paddingLeft: 8,
    paddingRight: 8,
    marginBottom: 8,
    marginRight: 8,
    alignItems: 'center',
    borderRadius: 4,
  },
})

export default AppUpdateModal
