import { useEffect, useState } from 'react'

import { usePlayMusicInfo } from '@/store/player/hook'
import playerState from '@/store/player/state'
import { getNewComment } from './utils'

/** 支持评论总数的在线音源（xm 为占位空实现，local 无评论接口） */
const COMMENT_SUPPORTED_SOURCES = new Set<string>(['wy', 'tx', 'kg', 'kw', 'mg'])

/** 成功结果缓存 5 分钟，失败结果短暂缓存 1 分钟，避免弱网下切歌反复请求 */
const COUNT_CACHE_TTL = 5 * 60 * 1000
const FAIL_CACHE_TTL = 60 * 1000

interface CachedCount {
  count: number | null
  at: number
  ttl: number
}

const countCache = new Map<string, CachedCount>()
/** 同一首歌的并发请求合并，避免多个评论按钮同时挂载时重复请求 */
const inflight = new Map<string, Promise<number | null>>()

/** 评论数角标文案：1~999 原样、999+、1W+、10W+ */
export const formatCommentCount = (count: number | null): string => {
  if (count == null || !Number.isFinite(count) || count < 0) return ''
  if (count < 1000) return String(count)
  if (count < 10000) return '999+'
  if (count < 100000) return '1W+'
  return '10W+'
}

const normalizeTotal = (total: unknown): number | null => {
  if (total == null) return null
  const value = typeof total == 'string' ? Number(total) : total
  return typeof value == 'number' && Number.isFinite(value) && value >= 0 ? value : null
}

/**
 * 取评论总数：命中缓存直接返回；同一首歌并发请求复用同一个 Promise。
 * 失败静默返回 null，不抛给 UI。
 */
const fetchCommentCount = (musicInfo: LX.Music.MusicInfoOnline, cacheKey: string): Promise<number | null> => {
  const cached = countCache.get(cacheKey)
  if (cached && Date.now() - cached.at < cached.ttl) return Promise.resolve(cached.count)

  const pending = inflight.get(cacheKey)
  if (pending) return pending

  const task = getNewComment(musicInfo, 1, 20).then(
    res => {
      const count = normalizeTotal(res?.total)
      countCache.set(cacheKey, { count, at: Date.now(), ttl: COUNT_CACHE_TTL })
      inflight.delete(cacheKey)
      return count
    },
    () => {
      countCache.set(cacheKey, { count: null, at: Date.now(), ttl: FAIL_CACHE_TTL })
      inflight.delete(cacheKey)
      return null
    },
  )
  inflight.set(cacheKey, task)
  return task
}

/**
 * 播放页评论按钮的评论数角标数据（对齐 2.0 v1.10.1 / v1.13.1，扩展为全音源）。
 * 仅支持评论接口的有效在线音源会请求总数；本地歌曲、虾米不请求。
 * 切歌时重置并取消上一次未完成的请求。
 */
export const useCommentCount = () => {
  const playMusicInfo = usePlayMusicInfo()
  const rawMusicInfo = playMusicInfo.musicInfo
  const musicInfo = rawMusicInfo && 'progress' in rawMusicInfo ? rawMusicInfo.metadata.musicInfo : rawMusicInfo
  const source = musicInfo?.source
  const songId = source && COMMENT_SUPPORTED_SOURCES.has(source) ? musicInfo?.id : null
  const cacheKey = source && songId ? `${source}:${songId}` : null
  const [count, setCount] = useState<number | null>(null)

  useEffect(() => {
    setCount(null)
    if (!cacheKey || !source || !songId) return

    let cancelled = false
    const cached = countCache.get(cacheKey)
    if (cached && Date.now() - cached.at < cached.ttl) {
      setCount(cached.count)
      return
    }

    // 与 store 当前歌曲再校验一次，避免切歌时序导致旧歌请求覆盖新歌角标
    let current = playerState.playMusicInfo.musicInfo
    if (!current) return
    if ('progress' in current) current = current.metadata.musicInfo
    if (current.source !== source || current.id !== songId) return

    void fetchCommentCount(current, cacheKey).then(next => {
      if (!cancelled) setCount(next)
    })
    return () => { cancelled = true }
  }, [cacheKey, source, songId])

  return { countText: formatCommentCount(count) }
}
