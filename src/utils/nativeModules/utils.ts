import { AppState, NativeEventEmitter, NativeModules } from 'react-native'

const { UtilsModule } = NativeModules

export const exitApp = UtilsModule.exitApp

export const getSupportedAbis = UtilsModule.getSupportedAbis

// 探测所有存储卷根节点（含车机多存储 / 外置 SD 卡），供目录浏览器回退
export const getStorageRoots = async(): Promise<Array<{ path: string, removable: boolean }>> => {
  return UtilsModule.getStorageRoots()
}

export const installApk = (filePath: string, fileProviderAuthority: string) => UtilsModule.installApk(filePath, fileProviderAuthority)


export const screenkeepAwake = () => {
  if (global.lx.isScreenKeepAwake) return
  global.lx.isScreenKeepAwake = true
  UtilsModule.screenkeepAwake()
}
export const screenUnkeepAwake = () => {
  // console.log('screenUnkeepAwake')
  if (!global.lx.isScreenKeepAwake) return
  global.lx.isScreenKeepAwake = false
  UtilsModule.screenUnkeepAwake()
}

export const getWIFIIPV4Address = UtilsModule.getWIFIIPV4Address as () => Promise<string>

export const getDeviceName = async(): Promise<string> => {
  return UtilsModule.getDeviceName().then((deviceName: string) => deviceName || 'Unknown')
}

export const isNotificationsEnabled = UtilsModule.isNotificationsEnabled as () => Promise<boolean>

export const requestNotificationPermission = async() => new Promise<boolean>((resolve) => {
  let subscription = AppState.addEventListener('change', (state) => {
    if (state != 'active') return
    subscription.remove()
    setTimeout(() => {
      void isNotificationsEnabled().then(resolve)
    }, 1000)
  })
  UtilsModule.openNotificationPermissionActivity().then((result: boolean) => {
    if (result) return
    subscription.remove()
    resolve(false)
  })
})

export const shareText = async(shareTitle: string, title: string, text: string): Promise<void> => {
  UtilsModule.shareText(shareTitle, title, text)
}

export const getSystemLocales = async(): Promise<string> => {
  return UtilsModule.getSystemLocales()
}

export const onScreenStateChange = (handler: (state: 'ON' | 'OFF') => void): () => void => {
  // eslint-disable-next-line @typescript-eslint/no-unsafe-argument
  const eventEmitter = new NativeEventEmitter(UtilsModule)
  const eventListener = eventEmitter.addListener('screen-state', event => {
    handler(event.state as 'ON' | 'OFF')
  })

  return () => {
    eventListener.remove()
  }
}

export const getWindowSize = async(): Promise<{ width: number, height: number }> => {
  return UtilsModule.getWindowSize()
}

/**
 * 获取物理屏幕尺寸（px）。与 getWindowSize 对比可判断应用是否处于分屏 / 小窗中。
 */
export const getRealScreenSize = async(): Promise<{ width: number, height: number }> => {
  return UtilsModule.getRealScreenSize()
}

export const onWindowSizeChange = (handler: (size: { width: number, height: number }) => void): () => void => {
  UtilsModule.listenWindowSizeChanged()
  // eslint-disable-next-line @typescript-eslint/no-unsafe-argument
  const eventEmitter = new NativeEventEmitter(UtilsModule)
  const eventListener = eventEmitter.addListener('screen-size-changed', event => {
    handler(event as { width: number, height: number })
  })

  return () => {
    eventListener.remove()
  }
}

export const isIgnoringBatteryOptimization = async(): Promise<boolean> => {
  return UtilsModule.isIgnoringBatteryOptimization()
}

/**
 * 读取并消费「本次进程是否由开机广播拉起」（同步原生调用，读一次即清）。
 * 用于区分开机静音试播与用户手动启动后按 startupAutoPlay 判断。
 */
export const consumeBootLaunch = UtilsModule.consumeBootLaunch as () => boolean

/**
 * 打开车机「选择禁止后台启动项」页（BYD 私有启动管理），失败时退回应用详情页。
 * 返回是否成功拉起系统设置页。
 */
export const openAutoStartSetting = async(): Promise<boolean> => {
  return UtilsModule.openAutoStartSetting() as Promise<boolean>
}

/**
 * 启用/禁用开机自启动。状态落到原生层，开机阶段 JS 未初始化时也能生效。
 */
export const setAutoStartEnabled = async(enabled: boolean): Promise<boolean> => {
  return UtilsModule.setAutoStartEnabled(enabled) as Promise<boolean>
}

/**
 * 开机静音试播：先把 RNTP 音量置 0，让真实曲目能进入 Playing 而不出声。
 */
export const setBootSilentMute = async(mute: boolean): Promise<boolean> => {
  return UtilsModule.setBootSilentMute(mute) as Promise<boolean>
}

/**
 * 开机静音试播：让原生层 1 秒后原生 pause 并恢复原音量。
 * 必须走原生——退后台后 JS 线程冻结，JS 定时器回调会积压到回前台才执行。
 */
export const scheduleBootSilentPause = async(restoreVolume: number): Promise<boolean> => {
  return UtilsModule.scheduleBootSilentPause(restoreVolume) as Promise<boolean>
}

/**
 * 开机自启后由 JS 决策主动请求退后台。
 * 静音试播 / 真播放：都等真正出声（playerPlaying）后再调用。
 * 过早退后台会冻结 JS 线程，导致取链 / 装载回调积压、歌曲起不来。
 */
export const requestBootBackground = () => {
  UtilsModule.requestBootBackground()
}

/** JS 关键节点写入 boot_probe.log，供 App 内「开机自启验证」查看 */
export const markBootProbe = (msg: string) => {
  try {
    UtilsModule.markBootProbe(msg)
  } catch {
    // 诊断埋点不能影响主流程
  }
}

/** JS 监听就绪后主动向原生领取开机事件，避免原生提前 emit 丢失 */
export const requestHeadlessBoot = async(): Promise<boolean> => {
  return Boolean(await UtilsModule.requestHeadlessBoot())
}

/** 用户手动打开界面后收掉开机引导前台服务 */
export const stopBootService = () => {
  try {
    UtilsModule.stopBootService()
  } catch {
    // 忽略
  }
}

export const requestIgnoreBatteryOptimization = async() => new Promise<boolean>((resolve) => {
  let subscription = AppState.addEventListener('change', (state) => {
    if (state != 'active') return
    subscription.remove()
    setTimeout(() => {
      void isIgnoringBatteryOptimization().then(resolve)
    }, 1000)
  })
  UtilsModule.requestIgnoreBatteryOptimization().then((result: boolean) => {
    if (result) return
    subscription.remove()
    resolve(false)
  })
})


