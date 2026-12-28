/**
 * Created by qianxin on 17/6/1.
 * 屏幕工具类
 * ui设计基准,iphone 6
 * width:375
 * height:667
 */
import { PixelRatio } from 'react-native'
import { windowSizeTools } from './windowSizeTools'

// 高保真的宽度和高度
const designWidth = 375.0
const designHeight = 667.0

const fontScale = PixelRatio.getFontScale()
const pixelRatio = PixelRatio.get()

/**
 * 计算当前窗口下的缩放系数。
 *
 * 车机分屏（1/3、2/3 分屏、拖动分割条）会改变窗口尺寸，缩放系数必须跟着重算，
 * 否则界面会一直沿用全屏时的缩放，在窄栏里被放大到放不下。
 */
const computeScale = (size: { width: number, height: number }) => {
  let screenW = size.width
  let screenH = size.height
  if (screenW > screenH) {
    const temp = screenW
    screenW = screenH
    screenH = temp
  }
  if (!screenW || !screenH) return 1
  // 根据dp获取屏幕的px
  const screenPxW = PixelRatio.getPixelSizeForLayoutSize(screenW)
  const screenPxH = PixelRatio.getPixelSizeForLayoutSize(screenH)
  const scaleW = screenPxW / designWidth
  const scaleH = screenPxH / designHeight
  return Math.min(scaleW, scaleH, 3.1)
}

// 以窗口尺寸为键缓存缩放系数：窗口没变时直接复用，避免每次调用都重算
let cachedKey = ''
let cachedScale = 1

const getScale = () => {
  const size = windowSizeTools.getSize()
  const key = `${size.width}x${size.height}`
  if (key != cachedKey) {
    cachedKey = key
    cachedScale = computeScale(size)
  }
  return cachedScale
}

// 文字缩放的下限：车机 3 分屏等矮窄窗口下原始系数会降到 0.5 左右，
// 12~15 的辅助小字被压到 6~8dp 看不清，而歌词基数大（22）显得相对很大。
// 给系数加下限可等比抬升所有文字、保留字号层级；0.8 不影响手机全屏
// 与车机全屏横屏（两者系数≈1，远大于 0.8）。
const TEXT_SCALE_MIN = 0.8

/**
 * 文字尺寸使用 dp 比例（上限 1.3），与 scaleSizeH/W 的 px 比例不同，
 * 这里只把尺寸来源改成动态读取，缩放语义保持不变。
 */
const computeTextScale = (size: { width: number, height: number }) => {
  let screenW = size.width
  let screenH = size.height
  if (screenW > screenH) {
    const temp = screenW
    screenW = screenH
    screenH = temp
  }
  if (!screenW || !screenH) return 1
  const scaleWidth = screenW / designWidth
  const scaleHeight = screenH / designHeight
  return Math.max(Math.min(scaleWidth, scaleHeight, 1.3), TEXT_SCALE_MIN)
}

// 车机 3 分屏等矮窄窗口下 computeTextScale 会降到 0.5 左右，
// 12~15 的辅助小字（歌名/歌手/时间/状态）被压到 6~8dp 看不清，
// 而歌词基数大（22）显得相对很大 → 「有的大有的小」。
// 给字号结果加最小 dp 保护，仅在窄窗缩放过小时生效：
// 手机全屏 / 车机全屏横屏缩放≈1（12*1=12>10），表现完全不变。
const MIN_TEXT_SIZE_DP = 10

/**
 * 设置text
 * @param size  px
 * @returns dp
 */
export function getTextSize(size: number) {
  const scale = computeTextScale(windowSizeTools.getSize())
  size = Math.floor(size * scale / fontScale)
  // fontScale 外的系统缩放由 RN 再乘回来，这里按比例折算下限，保证最终物理字号≈10dp
  const minSize = MIN_TEXT_SIZE_DP / fontScale
  return size < minSize ? minSize : size
}
export function setSpText(size: number) {
  return getTextSize(size) * global.lx.fontSize
}

/**
 * 设置高度
 * @param size  px
 * @returns dp
 */
export function scaleSizeH(size: number) {
  const scaleHeight = size * getScale()
  size = Math.floor(scaleHeight / pixelRatio)
  return size * global.lx.fontSize
}

/**
 * 设置宽度
 * @param size  px
 * @returns dp
 */
export function scaleSizeW(size: number) {
  const scaleWidth = size * getScale()
  size = Math.floor(scaleWidth / pixelRatio)
  return size * global.lx.fontSize
}


export const scaleSizeWR = (size: number) => {
  return size * 2 - scaleSizeW(size)
}

export const scaleSizeHR = (size: number) => {
  return size * 2 - scaleSizeH(size)
}

export const scaleSizeAbsHR = (size: number) => {
  const scaleHeight = size * getScale()
  return size * 2 - Math.floor(scaleHeight / pixelRatio)
}
