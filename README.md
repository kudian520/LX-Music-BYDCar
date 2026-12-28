<div align="center">

# LX-N-MUSIC-PLUS · 比亚迪海狮05 DMi 车机定制版

**基于 [HFPlayAI/LX-N-MUSIC-PLUS](https://github.com/HFPlayAI/LX-N-MUSIC-PLUS) 二次修改，面向 2026 款比亚迪海狮05 DMi（DiLink `23.1.122.2606166.1`）深度适配：无界面开机自启、37/3 分屏、小迪语音、仪表盘歌词双窗口独立、自研 5 段 EQ 与统一音量、内置音源。**

</div>

---

## 来源与定位

- **上游**：[HFPlayAI/LX-N-MUSIC-PLUS](https://github.com/HFPlayAI/LX-N-MUSIC-PLUS)；上游又基于 [lyswhut/lx-music-mobile](https://github.com/lyswhut/lx-music-mobile)（Apache-2.0）。
- **本仓库**：在上游源码基础上，按比亚迪海狮05 DMi 真机逐项验证后做的车机定制版。默认包名 `com.luna.music`、versionName `1.9.65`、versionCode `142003`、仅提供 arm64-v8a 包。
- 下面先用一个简表列出**上游已有能力**（本仓库完整保留或按需替换），之后是**本仓库自行修改与新增的功能详解**。

## 上游已有功能（简表）

| 模块 | 上游已有的内容 | 本仓库处理 |
| --- | --- | --- |
| 音源与「合并优质源」 | 四平台各挑最快音源自动合成为一个源、失败自动换源、达标阈值可调、随时还原 | 保留 |
| 自动更新音源仓库 | 自动拉取 GitHub 音源发布仓库、镜像节点测速、启动自检 | 改为**内置音源 +「检查音源更新」+ 默认源自愈**（见 5） |
| 网易云账号 | 扫码 / 网页 / Cookie 登录、每日推荐、我的歌单、评论与红心、网盘歌曲 | 保留，并修正 EAPI Cookie 续期 |
| 四平台歌手 / 专辑 | 网易云、QQ 音乐、酷我、酷狗 | 保留 |
| 下载与缓存 | 并发队列、暂停继续、断点重连、独立下载页、本地优先播放、缓存分类清理 | 保留，并修复车机下载/缓存目录选择 |
| 比亚迪车机语音 | 小迪 `AUTOVOICE_*` 与酷我协议双通道、模拟点歌调试面板 | 保留，并修复控制类指令键名（见 1） |
| 高亮玻璃主题 | 播放详情、歌单、歌手、专辑、搜索弹窗统一高亮玻璃与动态模糊背景 | 保留 |
| 桌面歌词 | 自绘悬浮窗，支持拖动位置、宽高、字号、颜色、对齐、纯净模式、锁定、背景透明度 | 保留并扩展背景颜色 + 仪表盘双窗口（见 3） |
| 播放详情音效 | 详情页音效入口、均衡器 / 混响 / 变调预设 | 改为**自研 5 段 EQ + 统一音量**（见 4） |
| 车机 / 横屏界面 | 横屏列表 5~6 行 10~12 首、横屏方形封面与播放光柱、播放栏精简/中等样式、评论数角标、封面缩略图缓存 | 保留并补充 3 分屏字号与竖版详情页调整（见 6） |
| 其它 | 关闭版本更新检查、精简冗余统计与菜单 | 保留 |

> 上游各功能的完整介绍见 [上游仓库 README](https://github.com/HFPlayAI/LX-N-MUSIC-PLUS#readme)。

---

## 本仓库修改与新增功能详解

### 1. 车机包名、37 分屏与小迪语音（真机实测定论）

针对海狮05 DMi 做了 5 个车机包名的交叉实测，最终选定 `com.luna.music`（构建参数 `-PtestAppId=com.luna.music`）作为交付包名：

| 能力 | 实测结论 |
| --- | --- |
| 37 分屏 | `com.luna.music` ✅、`com.apple.android.music` ✅；网易云 `.iot` / 喜马拉雅 `.car` / 酷狗 `.auto` / QQ 音乐 `qqmusiccar` 均不进 |
| 小迪语音控制 | 与包名无关，5 个包名全部可用；原先「能点歌但不能下一首/暂停」是**参数键名错读**——车机实际下发 `EXTRA_COMMON_CONTROL_METHOD`（不带 `BYD_` 前缀），已修 `VoiceReceiver.java` 与 JS 别名归一化 |
| 左下角「三方应用」列表 | 又一套独立包名机制，只有 `com.luna.music` 同时占「分屏 ✅ + 语音 ✅ + 三方应用列表 ✅」 |

- 配套 Manifest 适配：`android:resizeableActivity="true"`、全量 `configChanges`、不锁方向（必要但非充分，仍需包名在白名单内）。
- 安装代价：与车机自带汽水同包名但签名不同，无法共存，需先卸载车机自带汽水；不想卸载时可改用 `-PtestAppId=com.apple.android.music`（分屏 + 语音 OK，但会丢失「三方应用」列表）。
- 3 分屏显示：竖屏播放页在窄窗下不再出现「大字压小字」，见第 6 节。
- 详见根目录 `车机37分屏适配指南.md`。

### 2. 开机自启动（无界面 RN 架构，真机验收通过）

海狮05 DMi 会**硬拦第三方 Activity 开机启动**（广播直拉、前台服务借 BAL 豁免 `startActivity` 都会被静默丢弃，`MainActivity.onCreate` 从不执行），但放行**开机广播 + 前台服务 + 无 Activity 的 React Native 运行时**。据此重做了整套自启链路，开机不弹界面、不挡桌面：

- **开关**：设置 → 基本设置第一行「开机自启动」，**默认关闭**；开启时弹窗引导跳转比亚迪自启动权限页。开关仅写普通 SharedPreferences，不调用 `setComponentEnabledSetting`（该操作曾导致组件被系统禁用且覆盖安装不清）。
- **链路**：`BootReceiver`（`enabled=true`、`directBootAware=true`，TTL 120s 启动标记）→ `BootLaunchService`（`IMPORTANCE_MIN` 常驻通知「音乐后台服务已就绪」，直到用户手动打开 App 时由 `stopBootService()` 收掉）→ `MainApplication.startHeadlessReact()` 创建无界面 RN 上下文 → JS 注册 `lx.headlessBoot` 后主动调用 `requestHeadlessBoot()` 握手（消除原生早发事件被丢的竞态），只执行核心 `handleInit()`，**绝不 `pushHome`**。
- **三种启动规则**：
  1. 开机自启 ON + 启动自动播放 ON → 真播放上次歌曲后退到后台；
  2. 开机自启 ON + 启动自动播放 OFF → 真播上次曲约 1 秒、音量置 0 后由原生反射 RNTP 暂停并恢复音量，只让车机识别活跃 MediaSession（进「音乐」列表 / 状态栏 ♪），**不会出声**；
  3. 手动点击桌面图标 → 按「启动自动播放」设置判断。
- **诊断能力**：关键节点统一写入 `boot_probe.log`（前缀「无界面RN：」），App 内「开机自启验证」面板可直接查看，无需连电脑抓日志。静音试播必须真实播放进入 Playing 状态，无 URL 的占位静音曲车机完全不认。

### 3. 仪表盘歌词（全新）+ 桌面歌词双窗口独立

逆向分析 `MAXTRIQ-1.0.0.apk` 后确认：仪表屏挂窗不需要平台签名，用**普通第三方签名 + `SYSTEM_ALERT_WINDOW` + `createDisplayContext(display)` + `TYPE_APPLICATION_OVERLAY`** 即可。海狮05 共 3 个 Display：中控 `id=0`（1920×1080，density 1.5）与两块仪表投射屏 `id=3/4 shared_fission_bg_XDJAScreenProjection_0/1`（1280×480，density 2.0）。

- **两个开关各管各的**：「显示桌面歌词」与「显示仪表盘歌词」可同时开启，**绝不会开仪表盘就把中控主屏歌词顶掉**；仪表屏挂窗失败也绝不降级回主屏。
- **双窗口独立架构**：`Lyric.java` 同时持有 `lyricView`（中控）与 `clusterLyricView`（仪表），共用同一套歌词解析与播放进度；窗口、颜色、字号、背景、宽度、行数、透明度、对齐、位置全部独立。按 `xdjascreenprojection` 匹配仪表 Display（取最后一个可见匹配）。
- **仪表盘歌词单独控制**（设置 → 桌面歌词 →「仪表盘歌词」Section，也可在仪表屏直接拖动）：开关与悬浮窗权限引导、背景透明、主题色、字号、宽度、行数、透明度、水平/垂直位置滑块、文字对齐；位置写入独立的 `'desktopLyric.cluster.position.x/y'`，拖动发 `cluster-set-position` 事件。默认关闭、背景透明、字号 160、宽度 60%、2 行、位置 (4%, 10%)、绿色。
- **两块歌词各自新增「背景颜色」设置**：`'desktopLyric.style.backgroundColor'`（默认 `rgba(0, 0, 0, 0.16)`，对齐原圆角底）与 `'desktopLyric.cluster.style.backgroundColor'`（默认 `rgba(0, 0, 0, 0.45)`）互不影响。原生 `LyricView.applyBackground()` 用圆角 2dp 的 `GradientDrawable` + 自定义颜色；锁定时仍强制透明。设置页共享组件 `BackgroundColor.tsx` 提供 10 个预设色块 + 自定义输入（`#RRGGBB` / `#AARRGGBB` / `rgba(...)` / `transparent`），**选具体颜色自动关闭对应窗口的「背景透明」开关、选「透明」自动开启**，避免背景色被透明开关盖住。
- 配合无界面开机自启，可在开机不弹界面的情况下让中控与仪表两块屏同时出歌词。

### 4. 自研 5 段 EQ 与「统一音量」响度归一化

上游 2.0 的音效处理器只有 16bit 兼容且**没有统一音量**，车机切歌忽大忽小。本仓库保留自研 DSP 管线（Media3 无现成 EqualizerAudioProcessor，接口倒置：library 定义 `AudioEffectProvider`、app 实现，`onConfigure()` 永远返回输入格式，启用音效时强制 `audioOffload=false`）：

- **5 段 peaking EQ**：60 / 230 / 910 / 3600 / 14000 Hz，±12 dB，不依赖车机系统均衡器。
- **统一音量（播放设置开关）**：响度优先，对齐桌面 `ffmpeg loudnorm=I=-14:TP=-1.0:LRA=7` 的响度基准，参数 `TARGET_RMS=0.32`、`MAX_GAIN=8`、`LIMITER_THRESHOLD=0.70`；增益只由 RMS 决定，峰值交给 tanh 软限幅兜底（不做峰值压制，避免整首歌被压轻）。
- **切歌初期过响修复**：响度状态在 `onFlush()` 重置，包络 `ENV_ATTACK=0.12`、增益平滑非对称（降 0.30 / 升 0.10），解决安静歌的高增益带到下一首大声歌的问题。
- 支持 FLOAT / PCM_16BIT 双编码、全程 try-catch 旁路兜底，重启后音效设置不失效。

### 5. 内置音源与默认源失效自愈

- **音源随包内置**：精选社区音源脚本直接打包在 `src/core/init/userApi/builtInApis/scripts.ts`，首次安装自动导入，不依赖运行时联网拉取。
- **检查音源更新**：设置 → 基本设置 →「检查音源更新」可从 GitHub 音源发布仓库查询最新 release 并一键更新，仅导入「优质」分类音源、覆盖同名旧源；经 `gh-proxy` 中转，避开车机直连 GitHub 失败的问题。
- 内置源带版本号（`BUILT_IN_USER_APIS_VERSION`），只有版本变化才触发「删旧同名源 → 重导全部」，用户手动导入的其它源保留。
- **默认源自愈**：启动时会校验 `common.apiSource` 是否仍存在于源列表，若失效则自动回落默认源并写回设置；该校验放在版本判断之外，换包后即使残留失效旧 id 也能恢复，用户手动选的有效源不受影响。
- 音频播放链接缓存 15 分钟 TTL，导入/移除音源后自动清空缓存。

### 6. 播放、歌词与界面细节

- **3 分屏字号修复**：`pixelRatio.ts` 的 `computeTextScale` 用手机基准计算，车机 3 分屏窄窗会把固定小字压到 6~8dp。增加下限 `TEXT_SCALE_MIN=0.8` 与 `getTextSize` 兜底 `MIN_TEXT_SIZE_DP=10`，只在窄窗缩放过小时生效，手机全屏与车机全屏字号不变。
- **竖版详情页**：恢复上游 2.0 的封面 / 歌词双页，默认歌词页、左滑封面；「歌词字体大小」拖滑块时，歌名 / 歌手 / 播放时间 / 状态文字按相同幅度联动，默认仍保持 2.0 的小字基准；顶部栏在放大字号时自动抬高防截断。
- **默认播放音质 320k**：新装默认 `320k`，并通过一次性预设标记对已安装老用户升级覆盖一次，之后尊重手动选择。
- **列表封面支持本地 MP3 内嵌封面**：在线源走 150px 缩略图与地址缓存，本地歌曲走 `Metadata.readPic()` 读取 ID3 artwork（内存缓存，不落临时目录持久化），长列表滚动暂停补图不卡。
- **评论数角标全音源保留**：保留所有平台的评论入口，角标仅对网易云请求并做切歌重置与竞态保护。
- 桌面歌词透明背景与锁定解耦；语音 pending 残留重启重放修复；免唤醒切歌 150ms 按方向去重；歌单下拉刷新防卡死；抽屉方向实时跟随；车机下载 / 缓存目录改用应用内目录浏览器（`ChoosePath.show({ dirOnly: true })`），绕开 DocumentsUI SAF 在车机上无法选目录的问题。

### 7. 工程、构建与交付

- **node_modules 外置（junction）**：597M 依赖移到 `D:\workbuddytools\lxnm\node_modules`，项目根 `node_modules` 为指向它的 Windows junction；`metro.config.js` 用动态 `fs.realpathSync('node_modules')` 纳入 `watchFolders` 与 `resolver.nodeModulesPaths`，避免 Metro 报模块找不到。
- **换机一键脚本（仅本地留底，不随本公开仓库发布）**：`setup-new-machine.bat` + `setup-new-machine.ps1`（UTF-8 with BOM），自动探测 SDK / 工具链、重建 junction、配置本地 Gradle，详见本地 `换机配置说明.md`。
- **正式 release 签名**：统一使用正式签名 `android/app/lxmusic-release.jks`（alias `lxmusic`），配置写在 `android/keystore.properties`。**签名文件与含密码的配置不随本公开仓库上传**，见下方编译说明。
- **构建命令**（统一只打 arm64）：

```bash
cd android
JAVA_HOME=D:/workbuddytools/jdk-17/jdk-17 ./gradlew assembleRelease \
  -PtestAppId=com.luna.music -PreactNativeArchitectures=arm64-v8a --no-daemon
```

---

## 安装与升级（比亚迪海狮05 DMi）

1. 下载 arm64 包（默认包名 `com.luna.music`）。**换过签名，不能直接覆盖旧版，必须先卸载旧包再安装**；同时先卸载车机自带汽水（同包名签名不同装不上）。
2. 首次打开建议点一次「音源设置 → 合并优质源」，按当前网络挑一遍四平台路线。
3. 需要开机自启：设置 → 基本设置第一行打开「开机自启动」，并按弹窗去车机自启动权限页放行；按需要决定是否打开「启动后自动播放」。
4. 需要仪表盘歌词：设置 → 桌面歌词 → 打开「显示仪表盘歌词」并授予悬浮窗权限，再按需单独调颜色 / 字号 / 背景 / 位置；中控桌面歌词开关互不影响。

## 自己编译

环境：JDK 17、Android SDK Platform 36 / Build-Tools 35 / NDK 26、Node.js。

1. `npm ci`
2. 准备签名：把正式 `.jks` 放到 `android/app/`，在 `android/keystore.properties` 中填写：
   ```properties
   storeFile=<你的签名文件名>
   storePassword=<store 密码>
   keyAlias=<别名>
   keyPassword=<key 密码>
   ```
   （该文件与 `*.jks` / `*.keystore` 已在 `.gitignore` 中排除，不会误传仓库。）
3. 执行上面的 `assembleRelease` 命令，产物在 `android/app/build/outputs/apk/release/`。

## 来源与感谢

- 基于 [HFPlayAI/LX-N-MUSIC-PLUS](https://github.com/HFPlayAI/LX-N-MUSIC-PLUS) 修改；上游基于 [lyswhut/lx-music-mobile](https://github.com/lyswhut/lx-music-mobile)（Apache-2.0），原版版权归原作者和贡献者所有。
- 内置音源来自公开社区，版权归各自作者。

本项目仅供学习研究，**不提供任何歌曲，也不提供找歌服务**；音乐版权归各平台和版权方，请支持正版。使用第三方音源带来的后果由使用者自行承担。软件完全免费，不接受商业合作与捐赠。

---

<sub>上游版本变更记录：[CHANGELOG-LXN.md](./CHANGELOG-LXN.md) · 车机分屏适配细节：[车机37分屏适配指南.md](./车机37分屏适配指南.md)</sub>
