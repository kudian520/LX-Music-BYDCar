const { getDefaultConfig, mergeConfig } = require('@react-native/metro-config')
const path = require('path')
const fs = require('fs')

// node_modules 通过 Windows junction 指到项目外的独立目录（D:\workbuddytools\lxnm\node_modules）。
// Node 用 realpath 解析依赖，Metro 默认只监视项目根，会把外部真实路径判为"项目外"而拒绝加载。
// 这里把 node_modules 的真实路径纳入 watchFolders + nodeModulesPaths，动态计算不写死绝对路径，
// 换机器 / junction 换位置都能自动适配。
const projectRoot = __dirname
const nodeModulesLink = path.join(projectRoot, 'node_modules')
const realNodeModules = fs.existsSync(nodeModulesLink)
  ? fs.realpathSync(nodeModulesLink)
  : nodeModulesLink
const needsExternalWatch = path.normalize(realNodeModules) !== path.normalize(nodeModulesLink)

const config = {
  watchFolders: needsExternalWatch ? [realNodeModules] : [],
  resolver: {
    // 排除项目根目录下的大体积二进制（ROM/备份 zip、APK 等），
    // 否则 Metro 文件扫描会尝试读取 7.5G 的 ROM zip 导致 ERR_FS_FILE_TOO_LARGE 构建失败。
    blockList: [/\.(zip|apk|img|bin|7z|rar)(\/|\\)?$/i],
    // Metro 的 nodeModulesPaths 要填「包含 node_modules 的父目录」，不是 node_modules 目录本身。
    // 外置 junction 的真实目录是 D:\...\lxnm\node_modules，
    // 这里传它的父目录，Metro 才能解析到 @babel/runtime 等包。
    nodeModulesPaths: needsExternalWatch
      ? [projectRoot, path.dirname(realNodeModules)]
      : [projectRoot],
    extraNodeModules: {
      // crypto: require.resolve('react-native-quick-crypto'),
      // stream: require.resolve('stream-browserify'),
      buffer: require.resolve('@craftzdog/react-native-buffer'),
    },
  },
}

module.exports = mergeConfig(getDefaultConfig(__dirname), config)
