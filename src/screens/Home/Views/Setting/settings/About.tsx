import { memo, useCallback, useEffect, useRef, useState } from 'react'
import { ScrollView, TouchableOpacity, View } from 'react-native'

import Section from '../components/Section'
import Button from '../components/Button'
import Text from '@/components/common/Text'
import { createStyle, openUrl } from '@/utils/tools'
import { sizeFormate } from '@/utils'
import { useTheme } from '@/store/theme/hook'
import {
  REPO_URL,
  cancelAppUpdateDownload,
  checkAppUpdate,
  downloadAppUpdate,
  getAppUpdateNotice,
  installAppUpdate,
  markAppUpdateHandled,
  subscribeAppUpdateNotice,
  type AppRelease,
  type AppUpdateNotice,
} from '@/core/appUpdater'

type UpdateStatus = 'idle' | 'checking' | 'latest' | 'available' | 'downloading' | 'downloaded' | 'error'

const currentVer = process.versions.app ?? '1.9.67'

export default memo(() => {
  const theme = useTheme()
  const initialNotice = getAppUpdateNotice()
  const [status, setStatus] = useState<UpdateStatus>(initialNotice ? 'available' : 'idle')
  const [release, setRelease] = useState<AppRelease | null>(initialNotice)
  const [notice, setNotice] = useState<AppUpdateNotice | null>(initialNotice)
  const [error, setError] = useState('')
  const [progress, setProgress] = useState({ current: 0, total: 0 })
  const canceledRef = useRef(false)

  // 冷启动弹窗点「取消」后提示仍在，进入关于页直接展示最新版本号、红点与更新内容
  useEffect(() => subscribeAppUpdateNotice(next => {
    setNotice(next)
    if (next) {
      setRelease(next)
      setStatus(prev => prev === 'downloading' || prev === 'checking' ? prev : 'available')
    } else {
      setStatus(prev => prev === 'downloading' || prev === 'checking' ? prev : 'latest')
    }
  }), [])

  const linkStyle = {
    ...styles.text,
    color: theme['c-primary-font'],
    textDecorationLine: 'underline',
  } as const

  const subTitleStyle = {
    ...styles.subTitle,
    color: theme['c-primary-font'],
  } as const

  const handleCheck = useCallback(async(quiet = false) => {
    if (status === 'checking' || status === 'downloading') return
    if (!quiet) setStatus('checking')
    setError('')
    try {
      const result = await checkAppUpdate(currentVer)
      setRelease(result.release)
      setStatus(result.hasUpdate ? 'available' : 'latest')
    } catch (err: any) {
      setError(err?.message ?? String(err))
      if (!quiet) setStatus('error')
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [status])

  // 进入关于页时若尚无更新提示，静默检查一次以显示最新版本号和红点
  useEffect(() => {
    if (!getAppUpdateNotice()) void handleCheck(true)
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const handleDownload = async() => {
    if (!release || status === 'downloading') return
    canceledRef.current = false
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
    } catch (err: any) {
      if (canceledRef.current) {
        setStatus('available')
        return
      }
      setError(err?.message ?? String(err))
      setStatus('error')
    }
  }

  const handleCancel = () => {
    canceledRef.current = true
    cancelAppUpdateDownload()
  }

  const handleIgnore = async() => {
    if (!release) return
    await markAppUpdateHandled(release.tag)
    setStatus('latest')
  }

  const percent = progress.total > 0
    ? Math.min(100, Math.round(progress.current / progress.total * 100))
    : 0

  const latestTag = notice?.tag ?? release?.tag ?? ''

  return (
    <Section title="关于">
      <View style={styles.part}>
        <Text style={styles.text}>当前版本：{currentVer}</Text>
      </View>
      {latestTag ? (
        <View style={styles.part}>
          <Text style={notice ? styles.latestText : styles.text}>最新版本：{latestTag}</Text>
        </View>
      ) : null}
      <View style={styles.part}>
        <Text style={styles.text}>作者：酷点</Text>
      </View>
      <View style={styles.part}>
        <Text style={styles.text}>仓库地址：</Text>
        <TouchableOpacity onPress={() => { void openUrl(REPO_URL).catch(() => {}) }}>
          <Text style={linkStyle}>{REPO_URL}</Text>
        </TouchableOpacity>
      </View>

      <View style={styles.updateBox}>
        <View style={styles.updateTitle}>
          <Text style={{ ...subTitleStyle, marginBottom: 0 }}>在线更新</Text>
          {notice ? <View style={styles.redDot} /> : null}
        </View>
        <View style={styles.btnRow}>
          <Button
            disabled={status === 'checking' || status === 'downloading'}
            onPress={() => { void handleCheck() }}
          >
            {status === 'checking' ? '检查中...' : '检查更新'}
          </Button>
          {status === 'available' ? <Button onPress={handleDownload}>下载并安装</Button> : null}
          {status === 'available' ? <Button onPress={() => { void handleIgnore() }}>忽略此版本</Button> : null}
          {status === 'downloading' ? <Button onPress={handleCancel}>取消下载</Button> : null}
          {status === 'error' ? <Button onPress={() => { void handleCheck() }}>重试</Button> : null}
          {status === 'downloaded' ? <Button onPress={handleDownload}>重新安装</Button> : null}
        </View>

        {status === 'latest' ? <Text style={styles.text}>当前已是最新版本</Text> : null}

        {status === 'available' && release ? (
          <View style={styles.info}>
            <Text style={styles.boldText}>发现新版本：{release.tag}</Text>
            <Text style={subTitleStyle}>更新内容：</Text>
            <ScrollView style={styles.changeLog} nestedScrollEnabled>
              <Text style={styles.text}>{release.body || '（无更新说明）'}</Text>
            </ScrollView>
          </View>
        ) : null}

        {status === 'downloading' ? (
          <View style={styles.info}>
            <Text style={styles.text}>
              正在下载 {release?.assetName ?? '安装包'}... {percent}% ({sizeFormate(progress.current)} / {sizeFormate(progress.total)})
            </Text>
            <View style={styles.progressTrack}>
              <View style={[styles.progressFill, { width: `${percent}%`, backgroundColor: theme['c-primary'] }]} />
            </View>
          </View>
        ) : null}

        {status === 'downloaded' ? <Text style={styles.text}>安装包已下载，请在系统安装界面确认完成更新。</Text> : null}
        {status === 'error' ? <Text style={styles.errorText}>更新失败：{error}</Text> : null}
      </View>
    </Section>
  )
})

const styles = createStyle({
  part: {
    marginLeft: 15,
    marginRight: 15,
    marginBottom: 10,
    flexDirection: 'row',
    flexWrap: 'wrap',
  },
  text: {
    fontSize: 14,
    textAlignVertical: 'bottom',
  },
  boldText: {
    fontSize: 14,
    fontWeight: 'bold',
    marginBottom: 6,
  },
  latestText: {
    fontSize: 14,
    color: '#e64545',
    fontWeight: 'bold',
    textAlignVertical: 'bottom',
  },
  updateTitle: {
    flexDirection: 'row',
    alignItems: 'center',
    marginBottom: 6,
  },
  redDot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    marginLeft: 6,
    backgroundColor: '#e64545',
  },
  subTitle: {
    fontSize: 14,
    fontWeight: 'bold',
    marginBottom: 6,
  },
  errorText: {
    fontSize: 13,
    color: '#e64545',
    marginTop: 6,
  },
  updateBox: {
    marginLeft: 15,
    marginRight: 15,
    marginTop: 6,
    marginBottom: 20,
  },
  btnRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    marginBottom: 10,
  },
  info: {
    marginTop: 4,
  },
  changeLog: {
    maxHeight: 180,
    padding: 8,
    borderRadius: 4,
    backgroundColor: 'rgba(128, 128, 128, 0.14)',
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
})
