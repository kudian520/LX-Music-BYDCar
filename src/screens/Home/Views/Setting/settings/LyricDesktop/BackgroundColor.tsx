import { memo, useCallback } from 'react'
import { TouchableOpacity, View } from 'react-native'

import SubTitle from '../../components/SubTitle'
import InputItem from '../../components/InputItem'
import { useI18n } from '@/lang'
import { useSettingValue } from '@/store/setting/hook'
import { useTheme } from '@/store/theme/hook'
import { createStyle } from '@/utils/tools'
import { updateSetting } from '@/core/common'
import {
  setDesktopLyricBackgroundColor,
  setDesktopLyricClusterBackgroundColor,
  setDesktopLyricTransparentBackground,
  setDesktopLyricClusterTransparentBackground,
} from '@/core/desktopLyric'

const backgroundColors = [
  'transparent',
  'rgba(0, 0, 0, 0.16)',
  'rgba(0, 0, 0, 0.45)',
  'rgba(0, 0, 0, 0.85)',
  'rgba(255, 255, 255, 0.35)',
  'rgba(255, 255, 255, 0.85)',
  'rgba(20, 60, 140, 0.55)',
  'rgba(120, 20, 30, 0.55)',
  'rgba(10, 90, 50, 0.55)',
  'rgba(60, 64, 72, 0.6)',
] as const

const isValidColor = (value: string): boolean => {
  const v = value.trim()
  if (v === 'transparent') return true
  if (/^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$/.test(v)) return true
  return /^rgba?\(\s*\d{1,3}\s*,\s*\d{1,3}\s*,\s*\d{1,3}\s*(,\s*(?:0|1|0?\.\d+)\s*)?\)$/.test(v)
}

/**
 * 桌面歌词 / 仪表盘歌词各自的背景颜色设置。
 * 选具体颜色会自动关闭对应窗口的「背景透明」开关，选「透明」则自动开启，
 * 避免背景色被透明开关盖住而看起来没生效；两块屏的状态完全独立。
 */
export default memo(({ cluster = false }: { cluster?: boolean }) => {
  const t = useI18n()
  const theme = useTheme()
  const color = useSettingValue(cluster
    ? 'desktopLyric.cluster.style.backgroundColor'
    : 'desktopLyric.style.backgroundColor')

  const applyColor = useCallback(async(value: string) => {
    const normalized = value.trim()
    const isTransparent = normalized === 'transparent'
    if (cluster) {
      await Promise.all([
        setDesktopLyricClusterBackgroundColor(normalized),
        setDesktopLyricClusterTransparentBackground(isTransparent),
      ])
      updateSetting({
        'desktopLyric.cluster.style.backgroundColor': normalized,
        'desktopLyric.cluster.isTransparentBackground': isTransparent,
      })
    } else {
      await Promise.all([
        setDesktopLyricBackgroundColor(normalized),
        setDesktopLyricTransparentBackground(isTransparent),
      ])
      updateSetting({
        'desktopLyric.style.backgroundColor': normalized,
        'desktopLyric.isTransparentBackground': isTransparent,
      })
    }
  }, [cluster])

  const handleCustomInput = useCallback((text: string, callback: (value: string) => void) => {
    const normalized = text.trim()
    if (!isValidColor(normalized)) {
      callback(color)
      return
    }
    void applyColor(normalized).then(() => {
      callback(normalized)
    }).catch(() => {
      callback(color)
    })
  }, [applyColor, color])

  return (
    <>
      <SubTitle title={cluster ? t('setting_lyric_cluster_bg_color') : t('setting_lyric_desktop_bg_color')}>
        <View style={styles.list}>
          {backgroundColors.map(c => (
            <TouchableOpacity
              key={c}
              style={styles.item}
              activeOpacity={0.5}
              onPress={() => { void applyColor(c) }}>
              <View style={{
                ...styles.image,
                backgroundColor: c === 'transparent' ? theme['c-primary-background'] : c,
                borderColor: color === c ? theme['c-primary-font'] : 'transparent',
                borderWidth: color === c ? 2 : 0,
              }}>
                {c === 'transparent'
                  ? <View style={styles.transparentMark} />
                  : null}
              </View>
            </TouchableOpacity>
          ))}
        </View>
      </SubTitle>
      <InputItem
        label={t('setting_lyric_desktop_bg_color_custom')}
        value={color}
        placeholder="#RRGGBB 或 rgba(r,g,b,a) 或 transparent"
        onChanged={handleCustomInput}
      />
    </>
  )
})

const styles = createStyle({
  list: {
    flexDirection: 'row',
    flexWrap: 'wrap',
  },
  item: {
    marginRight: 15,
    marginTop: 5,
    alignItems: 'center',
    width: 26,
  },
  image: {
    width: 22,
    height: 22,
    borderRadius: 4,
    elevation: 1,
    alignItems: 'center',
    justifyContent: 'center',
  },
  transparentMark: {
    width: 24,
    height: 2,
    backgroundColor: '#ff5252',
    transform: [{ rotate: '-45deg' }],
  },
})
