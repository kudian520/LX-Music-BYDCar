import { useSettingValue } from '@/store/setting/hook'

/**
 * 竖屏播放详情页的歌词字号（lrcFontSize / 10，默认 21）。
 */
export const useLyricFontSize = () => useSettingValue('playDetail.vertical.style.lrcFontSize') / 10

/**
 * 竖版辅助文字（歌名/歌手/时间/状态）字号基准。
 *
 * 以 2.0 默认小字为基准，跟随「歌词字体大小」设置联动：
 * - 默认歌词字号 210 时偏移为 0，保持 2.0 原样（歌名 15 / 歌手 12 / 时间 15 / 状态 13）
 * - 拖动歌词字号滑块时按相同幅度增减，辅助文字与歌词同步变化
 * - 加 10 的下限，避免歌词调到最小时辅助文字看不清
 * 仅在本页（Vertical）使用，不影响其他界面。
 */
export const useUiFontSize = (base: number) => {
  const lrcFontSize = useSettingValue('playDetail.vertical.style.lrcFontSize')
  return Math.max(10, base + (lrcFontSize - 210) / 10)
}
