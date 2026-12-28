/**
 * 切歌去重守卫（车机免唤醒 / 媒体键）
 *
 * 车机语音或方向盘媒体键在同一次操作里可能下发 DOWN + UP 两个事件，
 * 甚至跨通道重复下发，导致一次「下一首」连跳两首、并发取链把播放器卡死。
 * 这里在「外部触发入口」按方向做 150ms 去重窗口：同方向窗口内的重复事件直接丢弃。
 *
 * 注意：只加在外部入口（service.ts 的 RemoteNext/Previous、playerAction.ts 的
 * skipNext/skipPrev），不能加在 playNext/playPrev 本体——自动切歌、稍后播放消费、
 * 播放结束续播等内部调用都走 playNext(true)，不应该被这个窗口拦掉。
 */
const SKIP_DEDUP_WINDOW = 150

const lastSkipTime = {
  next: 0,
  prev: 0,
}

export const allowSkipAction = (action: 'next' | 'prev'): boolean => {
  const now = Date.now()
  if (now - lastSkipTime[action] < SKIP_DEDUP_WINDOW) return false
  lastSkipTime[action] = now
  return true
}
