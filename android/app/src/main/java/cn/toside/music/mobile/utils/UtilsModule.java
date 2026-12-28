package cn.toside.music.mobile.utils;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.graphics.Point;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Environment;
import android.util.Log;
import android.view.Window;
import android.view.WindowManager;
import android.view.Display;

import androidx.core.app.LocaleManagerCompat;
import androidx.core.content.FileProvider;
import androidx.core.os.LocaleListCompat;

import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.NativeModule;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.PromiseImpl;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;
import com.facebook.react.bridge.ReactMethod;
import com.facebook.react.bridge.WritableArray;
import com.facebook.react.bridge.WritableMap;
import com.facebook.react.bridge.WritableNativeArray;

import java.io.File;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;

public class UtilsModule extends ReactContextBaseJavaModule {
  private final ReactApplicationContext reactContext;

  private int listenerCount = 0;

  UtilsEvent utilsEvent;

  UtilsModule(ReactApplicationContext reactContext) {
    super(reactContext);
    this.reactContext = reactContext;
    utilsEvent = new UtilsEvent(reactContext);
    registerScreenBroadcastReceiver();
  }

  @Override
  public String getName() {
    return "UtilsModule";
  }

  // 探测所有存储卷根节点（含车机多存储 / 外置 SD 卡），供目录浏览器回退使用。
  // getExternalFilesDirs() 在部分比亚迪 DLINK 车机上返回的路径与 RNFS 不一致，
  // 这里从 /Android/data/ 处截断出真实卷根，再用 Environment 判断是否可移除。
  @ReactMethod
  public void getStorageRoots(Promise promise) {
    WritableArray array = Arguments.createArray();
    try {
      File[] dirs = reactContext.getExternalFilesDirs(null);
      HashSet<String> seen = new HashSet<>();
      for (int i = 0; i < dirs.length; i++) {
        File dir = dirs[i];
        if (dir == null) continue;
        String rawPath = dir.getAbsolutePath();
        int dataIndex = rawPath.indexOf("/Android/data/");
        String rootPath = dataIndex > 0 ? rawPath.substring(0, dataIndex) : rawPath;
        if (!seen.add(rootPath)) continue;
        boolean removable = i > 0;
        try {
          removable = Environment.isExternalStorageRemovable(dir) || removable;
        } catch (Exception ignored) {}
        WritableMap item = Arguments.createMap();
        item.putString("path", rootPath);
        item.putBoolean("removable", removable);
        array.pushMap(item);
      }
    } catch (Exception e) {
      Log.w("Utils", "getStorageRoots failed", e);
    }
    promise.resolve(array);
  }

  @ReactMethod
  public void addListener(String eventName) {
    if (listenerCount == 0) {
      // Set up any upstream listeners or background tasks as necessary
    }

    listenerCount += 1;
  }

  @ReactMethod
  public void removeListeners(Integer count) {
    listenerCount -= count;
    if (listenerCount == 0) {
      // Remove upstream listeners, stop unnecessary background tasks
    }
  }

  private void registerScreenBroadcastReceiver() {
    final IntentFilter theFilter = new IntentFilter();
    /** System Defined Broadcast */
    theFilter.addAction(Intent.ACTION_SCREEN_ON);
    theFilter.addAction(Intent.ACTION_SCREEN_OFF);

    BroadcastReceiver screenOnOffReceiver = new BroadcastReceiver() {
      @Override
      public void onReceive(Context context, Intent intent) {
        String strAction = intent.getAction();

        WritableMap params = Arguments.createMap();

        switch (Objects.requireNonNull(strAction)) {
          case Intent.ACTION_SCREEN_OFF:

            params.putString("state", "OFF");
            utilsEvent.sendEvent(utilsEvent.SCREEN_STATE, params);
            break;
          case Intent.ACTION_SCREEN_ON:
            params.putString("state", "ON");
            utilsEvent.sendEvent(utilsEvent.SCREEN_STATE, params);
            break;
        }
      }
    };

    reactContext.registerReceiver(screenOnOffReceiver, theFilter);
  }

  @ReactMethod
  public void exitApp() {
    // https://github.com/wumke/react-native-exit-app/blob/master/android/src/main/java/com/github/wumke/RNExitApp/RNExitAppModule.java
    // android.os.Process.killProcess(android.os.Process.myPid());

    // https://stackoverflow.com/questions/6330200/how-to-quit-android-application-programmatically
    Activity currentActivity = reactContext.getCurrentActivity();
    Log.d("Utils", "Exit app...");
    if (currentActivity == null) {
      Log.d("Utils", "killProcess");
      android.os.Process.killProcess(android.os.Process.myPid());
    } else {
      currentActivity.finishAndRemoveTask();
      System.exit(0);
    }
  }

  @ReactMethod
  public void getSupportedAbis(Promise promise) {
    // https://github.com/react-native-device-info/react-native-device-info/blob/ff8f672cb08fa39a887567d6e23e2f08778e8340/android/src/main/java/com/learnium/RNDeviceInfo/RNDeviceModule.java#L877
    WritableArray array = new WritableNativeArray();
    for (String abi : Build.SUPPORTED_ABIS) {
      array.pushString(abi);
    }
    promise.resolve(array);
  }

  @ReactMethod
  public void installApk(String filePath, String fileProviderAuthority, Promise promise) {
    // https://github.com/mikehardy/react-native-update-apk/blob/master/android/src/main/java/net/mikehardy/rnupdateapk/RNUpdateAPK.java
    File file = new File(filePath);
    if (!file.exists()) {
      Log.e("Utils", "installApk: file doe snot exist '" + filePath + "'");
      // FIXME this should take a promise and fail it
      promise.reject("Utils", "installApk: file doe snot exist '" + filePath + "'");
      return;
    }

    if (Build.VERSION.SDK_INT >= 24) {
      // API24 and up has a package installer that can handle FileProvider content:// URIs
      Uri contentUri;
      try {
        contentUri = FileProvider.getUriForFile(getReactApplicationContext(), fileProviderAuthority, file);
      } catch (Exception e) {
        // FIXME should be a Promise.reject really
        Log.e("Utils", "installApk exception with authority name '" + fileProviderAuthority + "'", e);
        promise.reject("Utils", "installApk exception with authority name '" + fileProviderAuthority + "'");
        return;
        // throw e;
      }
      Intent installApp = new Intent(Intent.ACTION_INSTALL_PACKAGE);
      installApp.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      installApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      installApp.setData(contentUri);
      installApp.putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, reactContext.getApplicationInfo().packageName);
      reactContext.startActivity(installApp);
      promise.resolve(null);
    } else {
      // Old APIs do not handle content:// URIs, so use an old file:// style
      String cmd = "chmod 777 " + file;
      try {
        Runtime.getRuntime().exec(cmd);
      } catch (Exception e) {
        // e.printStackTrace();
        Log.e("Utils", "installApk exception : " + e.getMessage(), e);
        promise.reject("Utils", e.getMessage());
      }
      Intent intent = new Intent(Intent.ACTION_VIEW);
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      intent.setDataAndType(Uri.parse("file://" + file), "application/vnd.android.package-archive");
      reactContext.startActivity(intent);
      promise.resolve(null);
    }
  }

  @ReactMethod
  public void screenkeepAwake() {
    // https://github.com/corbt/react-native-keep-awake/blob/master/android/src/main/java/com/corbt/keepawake/KCKeepAwake.java
    final Activity activity = getCurrentActivity();

    if (activity != null) {
      activity.runOnUiThread(() -> {
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
      });
    }
  }

  @ReactMethod
  public void screenUnkeepAwake() {
    // https://github.com/corbt/react-native-keep-awake/blob/master/android/src/main/java/com/corbt/keepawake/KCKeepAwake.java
    final Activity activity = getCurrentActivity();

    if (activity != null) {
      activity.runOnUiThread(() -> {
        activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
      });
    }
  }

  /**
   Gets the device's WiFi interface IP address
   @return device's WiFi IP if connected to WiFi, else '0.0.0.0'
   */
  @ReactMethod
  public void getWIFIIPV4Address(final Promise promise) throws Exception {
    // https://github.com/pusherman/react-native-network-info/blob/master/android/src/main/java/com/pusherman/networkinfo/RNNetworkInfo.java
    WifiManager wifi = (WifiManager) reactContext.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
    new Thread(new Runnable() {
      public void run() {
        try {
          WifiInfo info = wifi.getConnectionInfo();
          int ipAddress = info.getIpAddress();
          @SuppressLint("DefaultLocale") String stringip = String.format("%d.%d.%d.%d", (ipAddress & 0xff), (ipAddress >> 8 & 0xff),
            (ipAddress >> 16 & 0xff), (ipAddress >> 24 & 0xff));
          promise.resolve(stringip);
        }catch (Exception e) {
          promise.resolve(null);
        }
      }
    }).start();
  }

  // https://stackoverflow.com/a/26117646
  @ReactMethod
  public void getDeviceName(final Promise promise) {
    String manufacturer = Build.MANUFACTURER;
    String model = Build.MODEL;
    if (model.startsWith(manufacturer)) {
      promise.resolve(capitalize(model));
    } else {
      promise.resolve(capitalize(manufacturer) + " " + model);
    }
  }
  private String capitalize(String s) {
    if (s == null || s.isEmpty()) {
      return "";
    }
    char first = s.charAt(0);
    if (Character.isUpperCase(first)) {
      return s;
    } else {
      return Character.toUpperCase(first) + s.substring(1);
    }
  }

  @ReactMethod
  public void isNotificationsEnabled(final Promise promise) {
    new Thread(() -> {
      boolean enabled = NotificationPermissionUtil.isNotificationsEnabled(
        reactContext.getApplicationContext());
      promise.resolve(enabled);
    }).start();
  }

  @ReactMethod
  public void openNotificationPermissionActivity(Promise promise) {
    new Thread(() -> {
      boolean result = NotificationPermissionUtil.openNotificationPermissionActivity(
        reactContext.getApplicationContext());
      promise.resolve(result);
    }).start();
  }

  @ReactMethod
  public void shareText(String shareTitle, String title, String text) {
    Intent shareIntent = new Intent(Intent.ACTION_SEND);
    shareIntent.setType("text/plain");
    shareIntent.putExtra(Intent.EXTRA_TEXT,text);
    shareIntent.putExtra(Intent.EXTRA_SUBJECT, title);
    Objects.requireNonNull(reactContext.getCurrentActivity()).startActivity(Intent.createChooser(shareIntent, shareTitle));
  }

  // https://stackoverflow.com/questions/73463341/in-per-app-language-how-to-get-app-locale-in-api-33-if-system-locale-is-diffe
  @ReactMethod
  public void getSystemLocales(Promise promise) {
    Locale locale = null;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      LocaleListCompat list = LocaleManagerCompat.getSystemLocales(reactContext);
      if (!list.isEmpty()) {
        locale = list.get(0);
      } else {
        promise.resolve(null);
        return;
      }
    } else {
      locale = Locale.getDefault();
    }
    if (locale == null) {
      promise.resolve("");
      return;
    }

    // 格式化成 zh_cn、en_us 等
    String language = locale.getLanguage(); // zh, en
    String country = locale.getCountry();   // CN, US
    String localeStr;

    if (!country.isEmpty()) {
      localeStr = language.toLowerCase() + "_" + country.toLowerCase();
    } else {
      localeStr = language.toLowerCase();
    }

    promise.resolve(localeStr);
  }

  // https://github.com/Anthonyzou/react-native-full-screen/blob/master/android/src/main/java/com/rn/full/screen/FullScreen.java
  //  @ReactMethod
  //  public void onFullScreen() {
  //    UiThreadUtil.runOnUiThread(() -> {
  //      Activity currentActivity = reactContext.getCurrentActivity();
  //      if (currentActivity == null) return;
  //      currentActivity.getWindow().getDecorView().setSystemUiVisibility(
  //        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
  //          | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
  //          | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
  //          | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION // hide nav bar
  //          | View.SYSTEM_UI_FLAG_FULLSCREEN // hide status bar
  //          | View.SYSTEM_UI_FLAG_IMMERSIVE
  //      );
  //    });
  //  }
  //  @ReactMethod
  //  public void offFullScreen() {
  //    UiThreadUtil.runOnUiThread(() -> {
  //      Activity currentActivity = reactContext.getCurrentActivity();
  //      if (currentActivity == null) return;
  //      currentActivity.getWindow().getDecorView().setSystemUiVisibility(
  //        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
  //          | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
  //          | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
  //      );
  //    });
  //  }

  @ReactMethod
  public void getWindowSize(Promise promise) {
    WritableMap params = Arguments.createMap();

    Activity currentActivity = reactContext.getCurrentActivity();
    if (currentActivity == null) {
      params.putInt("width", 0);
      params.putInt("height", 0);
      promise.resolve(params);
      return;
    }
    // 获取当前应用可用区域大小
    Window window = currentActivity.getWindow();
    Rect rect = new Rect();
    window.getDecorView().getWindowVisibleDisplayFrame(rect);
    // View decorView = window.getDecorView();
    // int width = decorView.getMeasuredWidth();
    // int height = decorView.getMeasuredHeight();
    params.putInt("width", rect.width());
    params.putInt("height", rect.height());
    promise.resolve(params);
  }

  @ReactMethod
  public void getRealScreenSize(Promise promise) {
    WritableMap params = Arguments.createMap();
    try {
      Point size = new Point();
      Display display = null;
      Activity currentActivity = reactContext.getCurrentActivity();
      if (currentActivity != null) {
        display = currentActivity.getWindowManager().getDefaultDisplay();
      } else {
        display = reactContext.getApplicationContext().getDisplay();
      }
      if (display == null) {
        params.putInt("width", 0);
        params.putInt("height", 0);
        promise.resolve(params);
        return;
      }
      // 物理屏幕尺寸：与窗口尺寸对比即可判断应用是否处于车机分屏 / 小窗中
      display.getRealSize(size);
      params.putInt("width", size.x);
      params.putInt("height", size.y);
    } catch (Exception e) {
      params.putInt("width", 0);
      params.putInt("height", 0);
    }
    promise.resolve(params);
  }

  @ReactMethod
  public void isIgnoringBatteryOptimization(Promise promise) {
    new Thread(() -> {
      boolean result = BatteryOptimizationUtil.isIgnoringBatteryOptimization(
        reactContext.getApplicationContext(),
        reactContext.getPackageName()
      );
      promise.resolve(result);
    }).start();
  }

  @ReactMethod
  public void requestIgnoreBatteryOptimization(Promise promise) {
    new Thread(() -> {
      try {
        boolean result = BatteryOptimizationUtil.requestIgnoreBatteryOptimization(
          reactContext.getApplicationContext(),
          reactContext.getPackageName()
        );
        promise.resolve(result);
      } catch (Exception e) {
        promise.reject("ERROR", e);
      }
    }).start();
  }

  /**
   * 读取并消费「本次进程是否由开机广播拉起」。
   * MainActivity.onCreate 时写入，JS 初始化阶段读一次即清，
   * 用于区分开机静音试播与用户手动打开（按 startupAutoPlay 判断）。
   */
  @ReactMethod(isBlockingSynchronousMethod = true)
  public boolean consumeBootLaunch() {
    try {
      return cn.toside.music.mobile.BootReceiver.consumeBootLaunchFlag(
        reactContext.getApplicationContext());
    } catch (Throwable t) {
      return false;
    }
  }

  /**
   * 打开车机「选择禁止后台启动项 / 自启动管理」页，让用户手动放行本应用。
   * BYD 启动管理的包名与 Activity 来自 MAXTRIQ 真机实测，按优先级逐个尝试；
   * 全部失败时退回本应用详情页，保证普通 Android 也能进权限设置。
   */
  @ReactMethod
  public void openAutoStartSetting(Promise promise) {
    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
      boolean opened = false;
      Context context = reactContext.getApplicationContext();

      String[][] bydPages = new String[][] {
        { "com.byd.appstartmanagement", "com.byd.appstartmanagement.frame.AppStartManagement" },
        { "com.byd.appstartmanagement", "com.byd.appstartmanagement.frame.AppStartManagementActivity" },
        { "com.byd.appstartmanagement", "com.byd.appstartmanagement.AppStartManagementActivity" },
      };
      for (String[] page : bydPages) {
        try {
          Intent intent = new Intent(Intent.ACTION_MAIN);
          intent.setClassName(page[0], page[1]);
          intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
          context.startActivity(intent);
          opened = true;
          break;
        } catch (Throwable ignored) {
          // 该机型没有这个 Activity，试下一个
        }
      }

      if (!opened) {
        try {
          Intent launchIntent = context.getPackageManager()
            .getLaunchIntentForPackage("com.byd.appstartmanagement");
          if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(launchIntent);
            opened = true;
          }
        } catch (Throwable ignored) {
          // 继续降级
        }
      }

      if (!opened) {
        try {
          Intent intent = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
          intent.setData(Uri.parse("package:" + context.getPackageName()));
          intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
          context.startActivity(intent);
          opened = true;
        } catch (Throwable ignored) {
          // 最终失败，交给 JS 提示用户手动找设置
        }
      }

      promise.resolve(opened);
    });
  }

  /**
   * 开关车机开机自启动：只写普通 SharedPreferences，绝不碰系统 PackageManager。
   *
   * 2026-12-23 复盘：12-21 15:09 引入开关时同时调用了
   * createDeviceProtectedStorageContext() 与 setComponentEnabledSetting()，
   * 此后同车机同包名的 BOOT_COMPLETED startActivity 被系统静默丢弃（广播收到了、
   * startActivity 也调用了，但 MainActivity.onCreate 从没出现）。
   * 12-21 13:58~14:38 验证成功的版本完全没有这两类调用。
   * 开关语义由 BootReceiver.onReceive 读取同一个 lx_autostart sp 实现（默认 false）。
   */
  @ReactMethod
  public void setAutoStartEnabled(boolean enabled, Promise promise) {
    new Handler(Looper.getMainLooper()).post(() -> {
      try {
        Context context = reactContext.getApplicationContext();
        SharedPreferences sp = context.getSharedPreferences("lx_autostart", Context.MODE_PRIVATE);
        // commit() 同步落盘，避免车机快速重启时 apply() 尚未写盘。
        sp.edit().putBoolean("enabled", enabled).commit();
        cn.toside.music.mobile.BootReceiver.mark(context, "自启开关已同步=" + enabled);
        promise.resolve(true);
      } catch (Throwable t) {
        cn.toside.music.mobile.BootReceiver.mark(reactContext.getApplicationContext(), "自启开关同步异常=" + t);
        promise.resolve(false);
      }
    });
  }

  /**
   * 开机自启后由 JS 决策主动请求退后台。
   *
   * 静音试播：排程原生暂停后立即调用；真播放：等 playerPlaying 真正出声后再调用。
   * 只有 JS 知道当前走哪条分支、什么时候取链完成，所以退后台时机必须由 JS 触发，
   * 原生只兜底一个超时（见 MainActivity），避免过早退后台冻结 JS 导致播放起不来。
   */
  @ReactMethod
  public void requestBootBackground() {
    new Handler(Looper.getMainLooper()).post(() -> {
      try {
        cn.toside.music.mobile.MainActivity.markBootBackgroundRequested();
        Activity activity = reactContext.getCurrentActivity();
        if (activity != null) {
          activity.moveTaskToBack(true);
          cn.toside.music.mobile.BootReceiver.mark(reactContext.getApplicationContext(), "JS决策 → 退到后台");
        } else {
          cn.toside.music.mobile.BootReceiver.mark(reactContext.getApplicationContext(), "JS请求退后台：无 Activity");
        }
      } catch (Throwable t) {
        cn.toside.music.mobile.BootReceiver.mark(reactContext.getApplicationContext(), "JS请求退后台异常=" + t);
      }
    });
  }

  /** 反射定位 RNTP 原生模块，避免编译期依赖其 media3 类型 */
  private NativeModule findTrackPlayerModule() {
    for (NativeModule module : reactContext.getNativeModules()) {
      if (module instanceof ReactContextBaseJavaModule
        && "TrackPlayerModule".equals(((ReactContextBaseJavaModule) module).getName())) {
        return module;
      }
    }
    return null;
  }

  private void invokeTrackPlayer(NativeModule module, String methodName, Class<?>[] types, Object... args) throws Exception {
    Method method = module.getClass().getMethod(methodName, types);
    method.invoke(module, args);
  }

  /**
   * 开机静音试播：先把 RNTP 音量置 0，让真实曲目进入 Playing 状态
   * （车机据此识别活跃媒体应用、显示状态栏 ♪ / 通知 / 进「音乐」列表），但全程不出声。
   * 纯原生调用 setVolume，不依赖 JS 线程。
   */
  @ReactMethod
  public void setBootSilentMute(boolean mute, Promise promise) {
    try {
      NativeModule trackModule = findTrackPlayerModule();
      if (trackModule == null) {
        cn.toside.music.mobile.BootReceiver.mark(reactContext.getApplicationContext(), "静音试播置静：未找到 TrackPlayerModule");
        promise.resolve(false);
        return;
      }
      if (mute) {
        invokeTrackPlayer(trackModule, "setVolume", new Class<?>[]{float.class, Promise.class},
          0f, new PromiseImpl(null, null));
        cn.toside.music.mobile.BootReceiver.mark(reactContext.getApplicationContext(), "静音试播：音量已置0");
      }
      promise.resolve(true);
    } catch (Throwable t) {
      cn.toside.music.mobile.BootReceiver.mark(reactContext.getApplicationContext(), "静音试播置静异常=" + t);
      promise.resolve(false);
    }
  }

  /**
   * 开机静音试播的收尾：1 秒后由原生层暂停播放并恢复原音量。
   *
   * 不能用 JS 的 BackgroundTimer：退后台后 JS 线程冻结，setTimeout 回调
   * 会积压到用户点图标回前台才执行，造成「静音一直播、点开后变停止」。
   * 原生 Handler 在主线程跑，不受影响；pause / setVolume 均反射直调 RNTP
   * 原生模块（内部走 binder → ExoPlayback），完全不经过 JS。
   */
  @ReactMethod
  public void scheduleBootSilentPause(float restoreVolume, Promise promise) {
    try {
      new Handler(Looper.getMainLooper()).postDelayed(() -> {
        try {
          NativeModule trackModule = findTrackPlayerModule();
          if (trackModule == null) {
            cn.toside.music.mobile.BootReceiver.mark(reactContext.getApplicationContext(), "静音试播收尾：未找到 TrackPlayerModule");
            promise.resolve(false);
            return;
          }
          PromiseImpl noop = new PromiseImpl(null, null);
          invokeTrackPlayer(trackModule, "pause", new Class<?>[]{Promise.class}, noop);
          invokeTrackPlayer(trackModule, "setVolume", new Class<?>[]{float.class, Promise.class},
            restoreVolume, noop);
          cn.toside.music.mobile.BootReceiver.mark(reactContext.getApplicationContext(),
            "静音试播收尾：原生 pause + 恢复音量=" + restoreVolume);
          promise.resolve(true);
        } catch (Throwable t) {
          cn.toside.music.mobile.BootReceiver.mark(reactContext.getApplicationContext(), "静音试播收尾异常=" + t);
          promise.resolve(false);
        }
      }, 1000);
    } catch (Throwable t) {
      promise.resolve(false);
    }
  }

  /** JS 侧把无界面自启的关键节点写进 boot_probe.log，App 内「开机自启验证」可直接看到 */
  @ReactMethod
  public void markBootProbe(String msg) {
    try {
      cn.toside.music.mobile.BootReceiver.mark(
        reactContext.getApplicationContext(), "无界面RN：" + msg);
    } catch (Throwable ignored) {
    }
  }

  /**
   * JS 的 lx.headlessBoot 监听器注册完成后主动领取开机事件。
   * 原生绝不提前 emit，彻底消除「事件早于监听器注册」的竞态。
   */
  @ReactMethod
  public void requestHeadlessBoot(Promise promise) {
    try {
      boolean sent = cn.toside.music.mobile.BootLaunchService.consumePendingHeadlessBoot(
        reactContext.getApplicationContext());
      promise.resolve(sent);
    } catch (Throwable t) {
      promise.resolve(false);
    }
  }

  /** 用户手动打开界面后收掉开机引导前台服务（交回 Activity + RNTP 保活） */
  @ReactMethod
  public void stopBootService() {
    try {
      cn.toside.music.mobile.BootLaunchService.stopBootService(
        reactContext.getApplicationContext());
    } catch (Throwable ignored) {
    }
  }

}

