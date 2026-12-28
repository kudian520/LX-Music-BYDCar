# LX Music 换机一键配置
# 双击 setup-new-machine.bat 即可运行本脚本
$ErrorActionPreference = 'Stop'

Write-Host "============================================"
Write-Host "  LX Music 换机一键配置"
Write-Host "============================================"
Write-Host ""
Write-Host "用法: 先解压源码包到项目目录、工具链包到 D:\workbuddytools，"
Write-Host "      再双击 setup-new-machine.bat 自动完成配置。"
Write-Host ""

$PROJ = Split-Path -Parent $MyInvocation.MyCommand.Path

# ---------- 1. 自动探测 Android SDK ----------
$SDK = $null
$candidates = @()
if ($env:ANDROID_HOME)    { $candidates += $env:ANDROID_HOME }
if ($env:ANDROID_SDK_ROOT){ $candidates += $env:ANDROID_SDK_ROOT }
if ($env:LOCALAPPDATA)    { $candidates += (Join-Path $env:LOCALAPPDATA 'Android\Sdk') }
$candidates += 'C:\Android\Sdk'

foreach ($c in $candidates) {
    if ($c -and (Test-Path (Join-Path $c 'platform-tools\adb.exe'))) { $SDK = $c; break }
}
if (-not $SDK) {
    $SDK = Read-Host "未自动找到 Android SDK, 请输入 SDK 路径"
}
if (-not (Test-Path (Join-Path $SDK 'platform-tools\adb.exe'))) {
    Write-Host "[错误] SDK 路径无效: $SDK" -ForegroundColor Red
    throw "SDK 无效"
}
Write-Host "[OK] SDK = $SDK"

# ---------- 2. 探测工具链根目录 ----------
$TOOLS = 'D:\workbuddytools'
if (-not (Test-Path (Join-Path $TOOLS 'lxnm\node_modules\react-native\package.json'))) {
    $TOOLS = Read-Host "未在默认位置找到工具链, 请输入 workbuddytools 解压位置"
}
if (-not (Test-Path (Join-Path $TOOLS 'lxnm\node_modules\react-native\package.json'))) {
    Write-Host "[错误] 工具链路径无效: $TOOLS\lxnm\node_modules 不存在" -ForegroundColor Red
    throw "工具链无效"
}
Write-Host "[OK] 工具链 = $TOOLS"

# ---------- 3. 写 local.properties (properties 格式转义 : 和 \) ----------
$sdkEsc = $SDK -replace '\\', '\\' -replace ':', '\:'
$sdkLine = "sdk.dir=$sdkEsc"
[System.IO.File]::WriteAllText((Join-Path $PROJ 'android\local.properties'), $sdkLine + "`n", [System.Text.Encoding]::ASCII)
Write-Host "[OK] local.properties 已写入"

# ---------- 4. 建 / 重建 node_modules junction ----------
$link = Join-Path $PROJ 'node_modules'
$target = Join-Path $TOOLS 'lxnm\node_modules'
if (Test-Path $link) {
    $item = Get-Item $link -Force
    if ($item.LinkType -eq 'Junction' -or $item.Attributes -band [IO.FileAttributes]::ReparsePoint) {
        [System.IO.Directory]::Delete($link, $false)
    } else {
        throw "node_modules 是非空实体目录, 请手动删除后重试"
    }
}
New-Item -ItemType Junction -Path $link -Target $target | Out-Null
Write-Host "[OK] node_modules 链接已建立 -> $target"

# ---------- 5. 写 gradle wrapper (指向工具链里的 gradle 包, 免联网) ----------
$toolsUrl = $TOOLS -replace '\\', '/'
$wrapperLines = @(
    'distributionBase=GRADLE_USER_HOME',
    'distributionPath=wrapper/dists',
    "distributionUrl=file\:///$toolsUrl/gradle-8.8-all.zip",
    'networkTimeout=10000',
    'validateDistributionUrl=true',
    'zipStoreBase=GRADLE_USER_HOME',
    'zipStorePath=wrapper/dists'
)
[System.IO.File]::WriteAllLines((Join-Path $PROJ 'android\gradle\wrapper\gradle-wrapper.properties'), $wrapperLines, [System.Text.Encoding]::ASCII)
Write-Host "[OK] gradle-wrapper.properties 已写入"

Write-Host ""
Write-Host "============================================"
Write-Host "  配置完成! 现在可直接打包:"
Write-Host "  cd android"
Write-Host "  JAVA_HOME=D:/workbuddytools/jdk-17/jdk-17 ./gradlew assembleRelease -PtestAppId=com.luna.music -PreactNativeArchitectures=arm64-v8a --no-daemon"
Write-Host "============================================"
