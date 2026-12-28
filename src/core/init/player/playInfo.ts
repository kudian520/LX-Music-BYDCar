import { getPlayInfo } from '@/utils/data'
import { getListMusics } from '@/core/list'
import { playList, play } from '@/core/player/player'
import { checkBootLaunch, bootSilentPlay, bootNormalPlay } from './bootSilent'
import { markBootProbe } from '@/utils/nativeModules/utils'


export default async(setting: LX.AppSetting) => {
  const info = await getPlayInfo()
  global.lx.restorePlayInfo = null
  if (!info?.listId || info.index < 0) return

  const list = await getListMusics(info.listId)
  if (!list[info.index]) return
  global.lx.restorePlayInfo = info

  await playList(info.listId, info.index)

  // 三种启动场景：
  //  ① 开机自启 + 开了「启动自动播放」→ 真正播放，等出声后再退后台
  //  ② 开机自启 + 未开「启动自动播放」→ 静音试播约 1 秒后暂停，只为让车机识别到
  //     活跃媒体应用、进「音乐」列表与状态栏 ♪，不真正出声
  //  ③ 用户手动点图标启动 → 完全按设置里的自动播放开关判断（不影响原行为）
  const isBootLaunch = checkBootLaunch()
  markBootProbe(`启动场景=${isBootLaunch ? '开机自启' : '手动启动'}，启动自动播放=${setting['player.startupAutoPlay']}`)
  if (isBootLaunch) {
    if (setting['player.startupAutoPlay']) {
      void bootNormalPlay()
    } else {
      void bootSilentPlay()
    }
  } else if (setting['player.startupAutoPlay']) {
    setTimeout(play)
  }


  // if (!info.list || !info.list[info.index]) {
  //   const info2 = { ...info }
  //   if (info2.list) {
  //     info2.music = info2.list[info2.index]?.name
  //     info2.list = info2.list.length
  //   }
  //   toast('恢复播放数据失败，请去错误日志查看', 'long')
  //   log.warn('Restore Play Info failed: ', JSON.stringify(info2, null, 2))

  //   return
  // }

  // let setting = store.getState().common.setting
  // global.restorePlayInfo = {
  //   info,
  //   startupAutoPlay: setting.startupAutoPlay,
  // }

  // store.dispatch(playerAction.setList({
  //   list: {
  //     list: info.list,
  //     id: info.listId,
  //   },
  //   index: info.index,
  // }))
}
