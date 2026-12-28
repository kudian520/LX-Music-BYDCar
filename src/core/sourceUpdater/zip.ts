// 极简 ZIP 解析器：只读取 local file header，解压 store(0)/deflate(8) 条目。
// 不依赖 text-encoding 的 GBK 解码：Hermes 下编码索引可能缺失，
// 直接用原始文件名字节识别「优质」目录（GBK/UTF-8 两种编码都覆盖）。
// eslint-disable-next-line @typescript-eslint/no-var-requires
const pako = require('pako') as { inflateRaw: (data: Uint8Array) => Uint8Array }

export interface ZipEntry {
  name: string
  rawName: Uint8Array
  data: Uint8Array
}

const SIG_LOCAL = 0x04034b50
const SIG_CENTRAL = 0x02014b50

/** '优质' 的 GBK / UTF-8 字节序列 */
const YOUZHI_GBK = [0xd3, 0xc5, 0xd6, 0xca]
const YOUZHI_UTF8 = [0xe4, 0xbc, 0x98, 0xe8, 0xb4, 0xa8]

const containsBytes = (bytes: Uint8Array, pattern: number[]): boolean => {
  if (bytes.length < pattern.length) return false
  for (let i = 0; i + pattern.length <= bytes.length; i++) {
    let matched = true
    for (let j = 0; j < pattern.length; j++) {
      if (bytes[i + j] !== pattern[j]) {
        matched = false
        break
      }
    }
    if (matched) return true
  }
  return false
}

/** 判断是否为 .js 文件（大小写不敏感，直接看原始字节） */
export const isJsEntry = (entry: ZipEntry): boolean => {
  const bytes = entry.rawName
  const suffix = 'js'
  if (bytes.length < suffix.length + 1) return false
  if (bytes[bytes.length - 3] !== 0x2e) return false
  for (let i = 0; i < suffix.length; i++) {
    let b = bytes[bytes.length - suffix.length + i]
    if (b >= 0x41 && b <= 0x5a) b += 0x20
    if (b !== suffix.charCodeAt(i)) return false
  }
  return true
}

/** 判断条目是否位于「优质」目录（兼容 GBK / UTF-8 文件名） */
export const isPremiumEntry = (entry: ZipEntry): boolean =>
  containsBytes(entry.rawName, YOUZHI_GBK) || containsBytes(entry.rawName, YOUZHI_UTF8)

/** 自实现 UTF-8 解码，避开 Hermes 全局 TextDecoder 差异 */
const utf8Decode = (data: Uint8Array): string => {
  let out = ''
  let i = 0
  // 跳过 UTF-8 BOM
  if (data.length >= 3 && data[0] === 0xef && data[1] === 0xbb && data[2] === 0xbf) i = 3
  while (i < data.length) {
    const b = data[i]
    let code: number
    let len: number
    if (b < 0x80) {
      code = b
      len = 1
    } else if ((b & 0xe0) === 0xc0) {
      code = ((b & 0x1f) << 6) | ((data[i + 1] ?? 0) & 0x3f)
      len = 2
    } else if ((b & 0xf0) === 0xe0) {
      code = ((b & 0x0f) << 12) | (((data[i + 1] ?? 0) & 0x3f) << 6) | ((data[i + 2] ?? 0) & 0x3f)
      len = 3
    } else if ((b & 0xf8) === 0xf0) {
      code = ((b & 0x07) << 18) | (((data[i + 1] ?? 0) & 0x3f) << 12) | (((data[i + 2] ?? 0) & 0x3f) << 6) | ((data[i + 3] ?? 0) & 0x3f)
      len = 4
    } else {
      code = 0xfffd
      len = 1
    }
    out += String.fromCodePoint(code)
    i += len
  }
  return out
}

/** 文件名仅用于日志：UTF-8 正常解码，GBK 保留 ASCII 部分，其余用 _ 代替 */
const decodeName = (bytes: Uint8Array, isUtf8: boolean): string => {
  if (isUtf8) return utf8Decode(bytes)
  let out = ''
  for (const b of bytes) out += b >= 0x20 && b < 0x7f ? String.fromCharCode(b) : '_'
  return out
}

/**
 * 解析 ZIP 二进制，返回 { name, rawName, data } 列表。
 * data 为解压后的字节（调用方自行转字符串）。
 */
export const parseZip = (buffer: Uint8Array): ZipEntry[] => {
  const view = new DataView(buffer.buffer, buffer.byteOffset, buffer.byteLength)
  const entries: ZipEntry[] = []
  let offset = 0

  while (offset + 30 <= buffer.byteLength) {
    const sig = view.getUint32(offset, true)
    if (sig === SIG_CENTRAL) break // 到达 central directory，结束
    if (sig !== SIG_LOCAL) break

    const flags = view.getUint16(offset + 6, true)
    const method = view.getUint16(offset + 8, true)
    const compressedSize = view.getUint32(offset + 18, true)
    const nameLen = view.getUint16(offset + 26, true)
    const extraLen = view.getUint16(offset + 28, true)
    const nameBytes = buffer.subarray(offset + 30, offset + 30 + nameLen)
    const dataStart = offset + 30 + nameLen + extraLen
    const dataEnd = dataStart + compressedSize

    if (dataEnd > buffer.byteLength) break

    const name = decodeName(nameBytes, (flags & 0x800) !== 0)
    const packed = buffer.subarray(dataStart, dataEnd)
    let data: Uint8Array
    if (method === 0) {
      data = packed
    } else if (method === 8) {
      data = pako.inflateRaw(packed)
    } else {
      offset = dataEnd
      continue
    }

    entries.push({ name, rawName: nameBytes, data })
    offset = dataEnd
  }

  return entries
}

/** Uint8Array(UTF-8) 转字符串 */
export const bytesToString = utf8Decode
