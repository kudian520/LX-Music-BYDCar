import { useEffect, useState } from 'react'
import { PixelRatio } from 'react-native'

import { getRealScreenSize } from '@/utils/nativeModules/utils'
import { windowSizeTools } from '@/utils/windowSizeTools'

// 窗口宽度小于真实屏幕宽度的这个比例，就认为应用处在车机分屏 / 小窗中
const SPLIT_SCREEN_RATIO = 0.92

/**
 * 判断当前是否处于车机分屏（如 3/7 分屏）状态。
 *
 * 车机分屏后应用窗口宽度会明显小于物理屏幕宽度，
 * 而手机全屏时两者一致，用这个差值就能把「车机窄条分屏」和「手机竖屏」区分开。
 */
export const isSplitScreen = async(): Promise<boolean> => {
  try {
    const real = await getRealScreenSize()
    if (!real.width) return false
    const realDpWidth = real.width / PixelRatio.get()
    const winDpWidth = windowSizeTools.getSize().width
    if (!realDpWidth || !winDpWidth) return false
    return winDpWidth < realDpWidth * SPLIT_SCREEN_RATIO
  } catch (err) {
    console.log('[split screen] check failed:', err)
    return false
  }
}

/**
 * 订阅分屏状态变化（车机拖动分割条时窗口尺寸会变）
 */
export const useIsSplitScreen = (): boolean => {
  const [isSplit, setIsSplit] = useState(false)

  useEffect(() => {
    let disposed = false
    const check = async() => {
      const result = await isSplitScreen()
      if (!disposed) setIsSplit(result)
    }
    void check()
    const unsubscribe = windowSizeTools.onSizeChanged(() => {
      void check()
    })
    return () => {
      disposed = true
      unsubscribe()
    }
  }, [])

  return isSplit
}
