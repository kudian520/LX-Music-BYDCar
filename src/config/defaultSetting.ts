const defaultSetting: LX.AppSetting = {
  version: '2.0',
  'common.isAutoTheme': false,
  'common.langId': null,
  'common.apiSource': '',
  'common.wy_cookie': '',
  'common.wy_cookie_at': 0,
  'common.wy_auto_refresh': true,
  'common.wy_accounts': [],
  'common.wy_scrobble': false,
  'common.sourceNameType': 'alias',
  'common.shareType': 'system',
  'common.isAgreePact': false,
  'common.autoHidePlayBar': true,
  'common.drawerLayoutPosition': 'left',
  'common.homePageScroll': true,
  'common.allowProgressBarSeek': true,
  'common.showBackBtn': false,
  'common.showExitBtn': true,
  'common.useSystemFileSelector': true,
  'common.alwaysKeepStatusbarHeight': false,
  // 车机开机自启动开关：全新安装默认关闭（不自启），用户手动开启后保存到设置，
  // 后续启动一律按保存值走（mergeSetting 让本地值覆盖此默认值）。
  'common.autoStart': false,

  'player.startupAutoPlay': false,
  // 已停用（v1.9.39）：全源竞速入口已移除，保留键仅为兼容旧存档，播放器不再读取
  'player.raceAllSources': false,
  'player.startupPushPlayDetailScreen': false,
  'player.togglePlayMethod': 'listLoop',
  'player.playQuality': '320k',
  // 「合并优质源」的响应达标阈值（ms）；500 起每 500 一档，最高 3000
  'player.mergeSpeedLimit': 1000,
  'player.isSavePlayTime': false,
  'player.volume': 1,
  'player.playbackRate': 1,
  'player.cacheSize': '1024',
  'player.timeoutExit': '',
  'player.timeoutExitPlayed': true,
  'player.isAutoCleanPlayedList': false,
  'player.isHandleAudioFocus': true,
  // 车机版强制关闭音频卸载：自研音效 + 响度归一化都走软件处理链，offload 会绕过它
  'player.isEnableAudioOffload': false,
  'player.audioEffectPreset': 'viper_pop',
  // 统一音量（响度归一化）：默认开启，把不同歌曲的响度对齐并整体放大，切歌不忽大忽小。
  // 关闭后完全按歌曲原始音量播放，方便直观对比开关效果。
  'player.isLoudnessNormalize': true,
  'player.isShowVoiceTip': true,
  'player.isShowLyricTranslation': false,
  'player.isShowLyricRoma': false,
  'player.isShowNotificationImage': true,
  'player.isS2t': false,
  'player.isShowBluetoothLyric': false,
  'player.isShowBluetoothFullLyric': false,

  // 'playDetail.isZoomActiveLrc': false,
  // 'playDetail.isShowLyricProgressSetting': false,
  'playDetail.style.align': 'left',
  'playDetail.vertical.style.lrcFontSize': 210,
  'playDetail.horizontal.style.lrcFontSize': 220,
  'playDetail.isShowLyricProgressSetting': false,
  'playDetail.isCoverSpin': true,

  'desktopLyric.enable': false,
  'desktopLyric.isLock': false,
  'desktopLyric.isTransparentBackground': false,
  // 车机仪表盘歌词：与主屏桌面歌词完全独立，两开关各管各的，可同时显示
  // position.x/y 为仪表屏百分比坐标；可在仪表盘上直接拖动，位置单独保存
  'desktopLyric.cluster.enable': false,
  'desktopLyric.cluster.isTransparentBackground': true,
  'desktopLyric.cluster.width': 60,
  'desktopLyric.cluster.maxLineNum': 2,
  'desktopLyric.cluster.position.x': 4,
  'desktopLyric.cluster.position.y': 10,
  'desktopLyric.cluster.textPosition.x': 'center',
  'desktopLyric.cluster.textPosition.y': 'center',
  'desktopLyric.cluster.style.fontSize': 160,
  'desktopLyric.cluster.style.opacity': 100,
  'desktopLyric.cluster.style.lyricUnplayColor': 'rgba(255, 255, 255, 1)',
  'desktopLyric.cluster.style.lyricPlayedColor': 'rgba(7, 197, 86, 1)',
  'desktopLyric.cluster.style.lyricShadowColor': 'rgba(0, 0, 0, 0.6)',
  'desktopLyric.cluster.style.backgroundColor': 'rgba(0, 0, 0, 0.45)',
  // 车机默认布局：字号更大、窗口占屏宽 58%，两行歌词，文字与窗口都居中。
  // position.x/y = -1 是「窗口在屏幕上居中」的标记，原生层据此按实际窗口尺寸计算居中坐标。
  'desktopLyric.width': 58,
  'desktopLyric.maxLineNum': 2,
  'desktopLyric.isSingleLine': false,
  'desktopLyric.showToggleAnima': true,
  'desktopLyric.position.x': -1,
  'desktopLyric.position.y': -1,
  'desktopLyric.textPosition.x': 'center',
  'desktopLyric.textPosition.y': 'center',
  'desktopLyric.style.fontSize': 250,
  'desktopLyric.style.opacity': 100,
  'desktopLyric.style.lyricUnplayColor': 'rgba(255, 255, 255, 1)',
  'desktopLyric.style.lyricPlayedColor': 'rgba(7, 197, 86, 1)',
  'desktopLyric.style.lyricShadowColor': 'rgba(0, 0, 0, 0.6)',
  'desktopLyric.style.backgroundColor': 'rgba(0, 0, 0, 0.16)',

  'search.isShowHotSearch': false,
  'search.isShowHistorySearch': false,

  'list.isClickPlayList': false,
  'list.isShowSource': true,
  'list.isShowAlbumName': false,
  'list.isShowInterval': true,
  'list.isShowCoverHorizontal': true,
  'list.isSaveScrollLocation': true,
  'list.addMusicLocationType': 'top',

  'download.savePath': '',
  'download.maxConcurrent': 2,
  'player.cacheLocation': 'internal',
  'player.cachePath': '',
  'download.fileName': '歌名 - 歌手',

  'sync.enable': false,

  // 'theme.id': 'blue_plus',
  'theme.id': 'green',
  'theme.lightId': 'green',
  'theme.darkId': 'black',
  'theme.hideBgDark': false,
  'theme.dynamicBg': false,
  'theme.fontShadow': false,
}


// 使用新年皮肤
if (new Date().getMonth() < 2) {
  defaultSetting['theme.id'] = 'happy_new_year'
  defaultSetting['desktopLyric.style.lyricPlayedColor'] = 'rgba(255, 18, 34, 1)'
}

export default defaultSetting
