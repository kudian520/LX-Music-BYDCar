import { storageDataPrefix, storageDataPrefixOld } from '@/config/constant'
import defaultSetting from '@/config/defaultSetting'
import { getData, removeData, saveData } from '@/plugins/storage'
import migrateSetting from './migrateSetting'
import settingState from '@/store/setting/state'
import { migrateMetaData, migrateListData } from './migrate'
import { exitApp, tipDialog } from '@/utils/tools'

// 业务相关工具方法

// 桌面歌词布局历史脏值纠正标记（只纠正一次，避免覆盖用户后续设置）
const DESKTOP_LYRIC_LAYOUT_FIXED_KEY = '@desktop_lyric_layout_fixed'
// 桌面歌词「车机默认布局」纠正标记：老版本持久化的旧值（字号180/宽度100/5行/左对齐/左上角）
// 优先级高于新的 defaultSetting，光改默认值对已安装用户不生效。用新 key 只强制覆盖一次，
// 之后用户在设置页的调整不会被再覆盖。
const DESKTOP_LYRIC_LAYOUT_PRESET_KEY = '@desktop_lyric_layout_preset_v1'
// 优先播放音质车机预设：老版本持久化了 128k，优先级高于新默认值，光改 defaultSetting
// 对已安装用户不生效。用新 key 只强制覆盖一次，之后用户在设置页的调整不会被再覆盖。
const PLAY_QUALITY_PRESET_KEY = '@play_quality_preset_320k_v1'


const primitiveType = ['string', 'boolean', 'number']
const checkPrimitiveType = (val: any): boolean => val === null || primitiveType.includes(typeof val)

const mergeSetting = (originSetting: LX.AppSetting, targetSetting?: Partial<LX.AppSetting> | null): {
  setting: LX.AppSetting
  updatedSettingKeys: Array<keyof LX.AppSetting>
  updatedSetting: Partial<LX.AppSetting>
} => {
  let originSettingCopy: LX.AppSetting = { ...originSetting }
  // const defaultVersion = targetSettingCopy.version
  const updatedSettingKeys: Array<keyof LX.AppSetting> = []
  const updatedSetting: Partial<LX.AppSetting> = {}

  if (targetSetting) {
    const originSettingKeys = Object.keys(originSettingCopy)
    const targetSettingKeys = Object.keys(targetSetting)

    if (originSettingKeys.length > targetSettingKeys.length) {
      for (const key of targetSettingKeys as Array<keyof LX.AppSetting>) {
        const targetValue: any = targetSetting[key]
        const isPrimitive = checkPrimitiveType(targetValue)
        // if (checkPrimitiveType(value)) {
        if (!isPrimitive || targetValue == originSettingCopy[key] || originSettingCopy[key] === undefined) continue
        updatedSettingKeys.push(key)
        updatedSetting[key] = targetValue
        // @ts-expect-error
        originSettingCopy[key] = targetValue
        // } else {
        //   if (!isPrimitive && currentValue != undefined) handleMergeSetting(value, currentValue)
        // }
      }
    } else {
      for (const key of originSettingKeys as Array<keyof LX.AppSetting>) {
        const targetValue: any = targetSetting[key]
        const isPrimitive = checkPrimitiveType(targetValue)
        // if (checkPrimitiveType(value)) {
        if (!isPrimitive || targetValue == originSettingCopy[key]) continue
        updatedSettingKeys.push(key)
        updatedSetting[key] = targetValue
        // @ts-expect-error
        originSettingCopy[key] = targetValue
        // } else {
        //   if (!isPrimitive && currentValue != undefined) handleMergeSetting(value, currentValue)
        // }
      }
    }
  }

  return {
    setting: originSettingCopy,
    updatedSettingKeys,
    updatedSetting,
  }
}
export const updateSetting = (setting?: Partial<LX.AppSetting> | null, isInit: boolean = false) => {
  let originSetting: LX.AppSetting
  if (isInit) {
    originSetting = { ...defaultSetting }
  } else originSetting = settingState.setting

  const result = mergeSetting(originSetting, setting)

  result.setting.version = defaultSetting.version

  return result
}

export const initSetting = async() => {
  let setting: Partial<LX.AppSetting> | null = await getData(storageDataPrefix.setting)


  // try migrate setting before v1
  if (!setting) {
    const config = await getData<{ setting?: any }>(storageDataPrefixOld.setting)
    if (config != null) {
      setting = migrateSetting(config)
      try {
        await migrateListData()
        await migrateMetaData()
      } catch (err: any) {
        void tipDialog({
          title: '数据迁移失败 (Failed to migrate data)',
          message: `请截图并在 GitHub 反馈。为了防止数据丢失，应用将停止运行。错误信息：\n${(err.stack ?? err.message) as string}`,
          btnText: 'Exit',
          bgClose: false,
        }).then(() => {
          exitApp()
        })
        throw err
      }
      await removeData(storageDataPrefixOld.setting)
    }
  }

  // console.log(setting)
  const updatedSetting = updateSetting(setting, true)
  // 强制重置桌面歌词的显示布局设置（只纠正一次历史脏值）：
  // 早期版本曾把 isSingleLine 默认改为 true、maxLineNum 改为 1，并被写入了设备存储。
  // 这些持久化值优先级高于新默认值，会导致桌面歌词始终只显示一行、
  // 「最大行数」滑块调了也不生效，且走单行组件时长句被截断显示不全。
  // 注意：必须只执行一次。若每次启动都重置，用户在设置页调好的行数会被覆盖回去，
  // 表现为「最大行数不记忆，关闭再打开又变回 5 行」。
  if (!await getData<boolean>(DESKTOP_LYRIC_LAYOUT_FIXED_KEY)) {
    updatedSetting.setting['desktopLyric.isSingleLine'] = false
    updatedSetting.setting['desktopLyric.maxLineNum'] = 5
    await saveData(DESKTOP_LYRIC_LAYOUT_FIXED_KEY, true)
  }
  // 车机默认布局预设（只覆盖一次）：字号250 / 窗口宽58% / 2行 / 水平垂直居中 / 窗口屏幕居中
  if (!await getData<boolean>(DESKTOP_LYRIC_LAYOUT_PRESET_KEY)) {
    updatedSetting.setting['desktopLyric.style.fontSize'] = 250
    updatedSetting.setting['desktopLyric.width'] = 58
    updatedSetting.setting['desktopLyric.maxLineNum'] = 2
    updatedSetting.setting['desktopLyric.isSingleLine'] = false
    updatedSetting.setting['desktopLyric.textPosition.x'] = 'center'
    updatedSetting.setting['desktopLyric.textPosition.y'] = 'center'
    updatedSetting.setting['desktopLyric.position.x'] = -1
    updatedSetting.setting['desktopLyric.position.y'] = -1
    await saveData(DESKTOP_LYRIC_LAYOUT_PRESET_KEY, true)
  }
  // 优先播放音质强制设为 320k（只覆盖一次，之后尊重用户自己的调整）
  if (!await getData<boolean>(PLAY_QUALITY_PRESET_KEY)) {
    updatedSetting.setting['player.playQuality'] = '320k'
    await saveData(PLAY_QUALITY_PRESET_KEY, true)
  }
  void saveData(storageDataPrefix.setting, updatedSetting.setting)

  return updatedSetting
}
