import { DeviceEventEmitter } from 'react-native'
import '@/utils/errorHandle'
import { init as initLog } from '@/utils/log'
import { bootLog, getBootLog } from '@/utils/bootLog'
import '@/config/globalData'
import { getFontSize } from '@/utils/data'
import { exitApp, markBootProbe, requestHeadlessBoot, stopBootService } from './utils/nativeModules/utils'
import { windowSizeTools } from './utils/windowSizeTools'
import { listenLaunchEvent } from './navigation/regLaunchedEvent'
import { tipDialog } from './utils/tools'

console.log('starting app...')
listenLaunchEvent()

void Promise.all([getFontSize(), windowSizeTools.init()]).then(async([fontSize]) => {
  global.lx.fontSize = fontSize
  bootLog('Font size setting loaded.')

  let isInited = false
  let handlePushedHomeScreen: (() => void | Promise<void>) | undefined
  // 初始化只跑一次；appLaunched 可能多次触发，用 promise 去重。
  let initPromise: Promise<void> | null = null

  const tryGetBootLog = () => {
    try {
      return getBootLog()
    } catch (err) {
      return 'Get boot log failed.'
    }
  }

  const handleInit = (): Promise<void> => {
    if (initPromise) return initPromise
    initPromise = (async() => {
      void initLog()
      const { default: init } = await import('@/core/init')
      try {
        handlePushedHomeScreen = await init()
      } catch (err: any) {
        void tipDialog({
          title: '初始化失败 (Init Failed)',
          message: `Boot Log:\n${tryGetBootLog()}\n\n${(err.stack ?? err.message) as string}`,
          btnText: 'Exit',
          bgClose: false,
        }).then(() => {
          exitApp()
        })
        return
      }
      isInited ||= true
      markBootProbe('核心初始化完成')
    })()
    return initPromise
  }
  const { init: initNavigation, navigations } = await import('@/navigation')

  const pushHome = async() => {
    // 必须等初始化完成再推首页，且 handlePushedHomeScreen 一定已就绪。
    await handleInit()
    if (!isInited) return
    // import('@/utils/nativeModules/cryptoTest')

    try {
      await navigations.pushHomeScreen()
      // 用户已手动打开界面：收掉开机引导前台服务，交回 Activity + RNTP 保活
      stopBootService()
      if (handlePushedHomeScreen) void handlePushedHomeScreen()
      // 仅手动点图标启动时静默检查更新；无界面开机自启不加载此模块、不弹窗
      void import('@/core/appUpdater').then(m => m.checkAppUpdateOnColdStart())
    } catch (err: any) {
      void tipDialog({
        title: 'Error',
        message: err.message,
        btnText: 'Exit',
        bgClose: false,
      }).then(() => {
        exitApp()
      })
    }
  }

  // 车机开机无界面自启：BootLaunchService 在无 Activity 的情况下启动 RN 运行时。
  // 原生不抢跑 emit，等这里监听注册好之后主动 requestHeadlessBoot() 领取，
  // 彻底消除「事件早于监听器」的竞态。只跑核心 init（MediaSession / warmupPlayer /
  // 静音试播 / 语音注册），绝不 pushHome，车机桌面全程不被遮挡。
  let headlessBootHandled = false
  DeviceEventEmitter.addListener('lx.headlessBoot', () => {
    if (headlessBootHandled) return
    headlessBootHandled = true
    bootLog('Headless boot event received.')
    markBootProbe('收到 lx.headlessBoot，开始核心初始化')
    void handleInit().then(() => {
      bootLog(isInited ? 'Headless boot inited.' : 'Headless boot init failed.')
      markBootProbe(isInited ? '核心初始化完成（无界面）' : '核心初始化失败（无界面）')
    })
  })
  void requestHeadlessBoot().then(sent => {
    if (sent) markBootProbe('已向原生领取开机事件')
  })

  initNavigation(async() => {
    await handleInit()
    if (!isInited) return
    await pushHome()
  })
}).catch((err) => {
  void tipDialog({
    title: '初始化失败 (Init Failed)',
    message: `Boot Log:\n\n${(err.stack ?? err.message) as string}`,
    btnText: 'Exit',
    bgClose: false,
  }).then(() => {
    exitApp()
  })
})
