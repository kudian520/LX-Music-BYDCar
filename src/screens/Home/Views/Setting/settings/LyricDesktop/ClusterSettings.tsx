import { memo, useCallback, useRef, useState } from 'react'
import { TouchableOpacity, View } from 'react-native'

import CheckBoxItem from '../../components/CheckBoxItem'
import SubTitle from '../../components/SubTitle'
import BackgroundColor from './BackgroundColor'
import Slider, { type SliderProps } from '../../components/Slider'
import ConfirmAlert, { type ConfirmAlertType } from '@/components/common/ConfirmAlert'
import CheckBox from '@/components/common/CheckBox'
import Text from '@/components/common/Text'
import { useI18n } from '@/lang'
import { useSettingValue } from '@/store/setting/hook'
import { useTheme } from '@/store/theme/hook'
import { createStyle } from '@/utils/tools'
import { updateSetting } from '@/core/common'
import {
  checkDesktopLyricOverlayPermission,
  hideClusterLyric,
  openDesktopLyricOverlayPermissionActivity,
  setDesktopLyricClusterAlpha,
  setDesktopLyricClusterColor,
  setDesktopLyricClusterMaxLineNum,
  setDesktopLyricClusterPosition,
  setDesktopLyricClusterTextPosition,
  setDesktopLyricClusterTextSize,
  setDesktopLyricClusterTransparentBackground,
  setDesktopLyricClusterWidth,
  showClusterLyric,
} from '@/core/desktopLyric'

const themes = [
  ['#08e664', 'rgba(0,0,0,0.6)'],
  ['#fffa12', 'rgba(0,0,0,0.6)'],
  ['#019ce4', 'rgba(0,0,0,0.6)'],
  ['#ff1222', 'rgba(0,0,0,0.6)'],
  ['#ef6976', 'rgba(0,0,0,0.6)'],
  ['#c851d4', 'rgba(0,0,0,0.6)'],
  ['#ffa600', 'rgba(0,0,0,0.6)'],
  ['#000000', '#ffffff'],
  ['#ffffff', 'rgba(0,0,0,0.6)'],
] as const

/**
 * 仪表盘歌词开关：与主屏「显示歌词」完全独立，互不开关对方窗口。
 */
const ClusterEnable = memo(() => {
  const t = useI18n()
  const isEnable = useSettingValue('desktopLyric.cluster.enable')
  const [visible, setVisible] = useState(false)
  const confirmAlertRef = useRef<ConfirmAlertType>(null)

  const handleShowModal = () => {
    if (visible) confirmAlertRef.current?.setVisible(true)
    else {
      setVisible(true)
      requestAnimationFrame(() => {
        confirmAlertRef.current?.setVisible(true)
      })
    }
  }

  const handleChange = async(enabled: boolean) => {
    if (enabled) {
      try {
        await checkDesktopLyricOverlayPermission()
        await showClusterLyric()
      } catch (err) {
        console.log(err)
        handleShowModal()
        return
      }
    } else await hideClusterLyric()
    updateSetting({ 'desktopLyric.cluster.enable': enabled })
  }

  return (
    <View style={styles.content}>
      <CheckBoxItem
        check={isEnable}
        onChange={(enable) => { void handleChange(enable) }}
        helpDesc={t('setting_lyric_cluster_enable_tip')}
        label={t('setting_lyric_cluster_enable')}
      />
      {visible
        ? (
            <ConfirmAlert
              ref={confirmAlertRef}
              onCancel={() => {
                updateSetting({ 'desktopLyric.cluster.enable': false })
              }}
              onConfirm={() => {
                confirmAlertRef.current?.setVisible(false)
                void openDesktopLyricOverlayPermissionActivity()
              }}
              bgHide={false}
              closeBtn={false}
              cancelText={t('disagree')}
              confirmText={t('agree_go')}
              text={t('setting_lyric_desktop_permission_tip')} />
          )
        : null}
    </View>
  )
})

const ClusterTransparentBackground = memo(() => {
  const t = useI18n()
  const transparent = useSettingValue('desktopLyric.cluster.isTransparentBackground')
  const onChange = (value: boolean) => {
    void setDesktopLyricClusterTransparentBackground(value).then(() => {
      updateSetting({ 'desktopLyric.cluster.isTransparentBackground': value })
    })
  }
  return (
    <View style={styles.content}>
      <CheckBoxItem
        check={transparent}
        onChange={onChange}
        label={t('setting_lyric_cluster_transparent_bg')}
      />
    </View>
  )
})

const ClusterTheme = memo(() => {
  const t = useI18n()
  const setColor = (color: readonly [string, string]) => {
    void setDesktopLyricClusterColor(null, color[0], color[1]).then(() => {
      updateSetting({
        'desktopLyric.cluster.style.lyricPlayedColor': color[0],
        'desktopLyric.cluster.style.lyricShadowColor': color[1],
      })
    })
  }
  return (
    <SubTitle title={t('setting_lyric_cluster_theme')}>
      <View style={styles.list}>
        {themes.map((c, i) => (
          <TouchableOpacity key={i.toString()} style={styles.item} activeOpacity={0.5} onPress={() => { setColor(c) }}>
            <View style={styles.colorContent}>
              <View style={{ ...styles.image, backgroundColor: c[0] }} />
            </View>
          </TouchableOpacity>
        ))}
      </View>
    </SubTitle>
  )
})

const ClusterSlider = memo(({ title, value, min, max, step, onChange }: {
  title: string
  value: number
  min: number
  max: number
  step: number
  onChange: (value: number) => Promise<void>
}) => {
  const theme = useTheme()
  const [sliderSize, setSliderSize] = useState(value)
  const [isSliding, setSliding] = useState(false)
  const handleSlidingStart = useCallback<NonNullable<SliderProps['onSlidingStart']>>(() => {
    setSliding(true)
  }, [])
  const handleValueChange = useCallback<NonNullable<SliderProps['onValueChange']>>(v => {
    setSliderSize(v)
  }, [])
  const handleSlidingComplete = useCallback<NonNullable<SliderProps['onSlidingComplete']>>(v => {
    if (value == v) {
      setSliding(false)
      return
    }
    void onChange(v).finally(() => {
      setSliding(false)
    })
  }, [value, onChange])

  return (
    <SubTitle title={title}>
      <View style={styles.sliderContent}>
        <Text style={{ color: theme['c-primary-font'] }}>{isSliding ? sliderSize : value}</Text>
        <Slider
          minimumValue={min}
          maximumValue={max}
          onSlidingComplete={handleSlidingComplete}
          onValueChange={handleValueChange}
          onSlidingStart={handleSlidingStart}
          step={step}
          value={value}
        />
      </View>
    </SubTitle>
  )
})

const ClusterTextSize = memo(() => {
  const t = useI18n()
  const value = useSettingValue('desktopLyric.cluster.style.fontSize')
  const onChange = useCallback(async(v: number) => {
    await setDesktopLyricClusterTextSize(v)
    updateSetting({ 'desktopLyric.cluster.style.fontSize': v })
  }, [])
  return <ClusterSlider title={t('setting_lyric_cluster_text_size')} value={value} min={80} max={360} step={2} onChange={onChange} />
})

const ClusterViewWidth = memo(() => {
  const t = useI18n()
  const value = useSettingValue('desktopLyric.cluster.width')
  const onChange = useCallback(async(v: number) => {
    await setDesktopLyricClusterWidth(v)
    updateSetting({ 'desktopLyric.cluster.width': v })
  }, [])
  return <ClusterSlider title={t('setting_lyric_cluster_view_width')} value={value} min={10} max={100} step={1} onChange={onChange} />
})

const ClusterMaxLineNum = memo(() => {
  const t = useI18n()
  const value = useSettingValue('desktopLyric.cluster.maxLineNum')
  const onChange = useCallback(async(v: number) => {
    await setDesktopLyricClusterMaxLineNum(v)
    updateSetting({ 'desktopLyric.cluster.maxLineNum': v })
  }, [])
  return <ClusterSlider title={t('setting_lyric_cluster_maxlineNum')} value={value} min={1} max={5} step={1} onChange={onChange} />
})

const ClusterTextOpacity = memo(() => {
  const t = useI18n()
  const value = useSettingValue('desktopLyric.cluster.style.opacity')
  const onChange = useCallback(async(v: number) => {
    await setDesktopLyricClusterAlpha(v)
    updateSetting({ 'desktopLyric.cluster.style.opacity': v })
  }, [])
  return <ClusterSlider title={t('setting_lyric_cluster_text_opacity')} value={value} min={10} max={100} step={2} onChange={onChange} />
})

const ClusterPositionX = memo(() => {
  const t = useI18n()
  const value = useSettingValue('desktopLyric.cluster.position.x')
  const y = useSettingValue('desktopLyric.cluster.position.y')
  const onChange = useCallback(async(v: number) => {
    await setDesktopLyricClusterPosition(v, y)
    updateSetting({ 'desktopLyric.cluster.position.x': v })
  }, [y])
  return <ClusterSlider title={t('setting_lyric_cluster_position_x')} value={value} min={0} max={96} step={1} onChange={onChange} />
})

const ClusterPositionY = memo(() => {
  const t = useI18n()
  const x = useSettingValue('desktopLyric.cluster.position.x')
  const value = useSettingValue('desktopLyric.cluster.position.y')
  const onChange = useCallback(async(v: number) => {
    await setDesktopLyricClusterPosition(x, v)
    updateSetting({ 'desktopLyric.cluster.position.y': v })
  }, [x])
  return <ClusterSlider title={t('setting_lyric_cluster_position_y')} value={value} min={0} max={96} step={1} onChange={onChange} />
})

const ClusterTextPositionX = memo(() => {
  const t = useI18n()
  const x = useSettingValue('desktopLyric.cluster.textPosition.x')
  const list = ['left', 'center', 'right'] as const
  const onChange = (id: typeof list[number]) => {
    void setDesktopLyricClusterTextPosition(id, null).then(() => {
      updateSetting({ 'desktopLyric.cluster.textPosition.x': id })
    })
  }
  return (
    <SubTitle title={t('setting_lyric_cluster_text_x')}>
      <View style={styles.list}>
        {list.map(id => (
          <CheckBox
            key={id}
            check={x == id}
            label={t(`setting_lyric_desktop_text_x_${id}`)}
            onChange={() => { onChange(id) }}
            need
          />
        ))}
      </View>
    </SubTitle>
  )
})

const ClusterTextPositionY = memo(() => {
  const t = useI18n()
  const y = useSettingValue('desktopLyric.cluster.textPosition.y')
  const list = ['top', 'center', 'bottom'] as const
  const onChange = (id: typeof list[number]) => {
    void setDesktopLyricClusterTextPosition(null, id).then(() => {
      updateSetting({ 'desktopLyric.cluster.textPosition.y': id })
    })
  }
  return (
    <SubTitle title={t('setting_lyric_cluster_text_y')}>
      <View style={styles.list}>
        {list.map(id => (
          <CheckBox
            key={id}
            check={y == id}
            label={t(`setting_lyric_desktop_text_y_${id}`)}
            onChange={() => { onChange(id) }}
            need
          />
        ))}
      </View>
    </SubTitle>
  )
})

export default memo(() => {
  return (
    <>
      <ClusterEnable />
      <ClusterTransparentBackground />
      <BackgroundColor cluster />
      <ClusterTheme />
      <ClusterTextSize />
      <ClusterViewWidth />
      <ClusterMaxLineNum />
      <ClusterTextOpacity />
      <ClusterPositionX />
      <ClusterPositionY />
      <ClusterTextPositionX />
      <ClusterTextPositionY />
    </>
  )
})

const styles = createStyle({
  content: {
    marginTop: 5,
  },
  sliderContent: {
    flexGrow: 0,
    flexShrink: 1,
    flexDirection: 'row',
    flexWrap: 'wrap',
    alignItems: 'center',
  },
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
  colorContent: {
    width: 26,
    height: 26,
    borderRadius: 4,
    alignItems: 'center',
    justifyContent: 'center',
  },
  image: {
    width: 20,
    height: 20,
    borderRadius: 4,
    elevation: 1,
  },
})
