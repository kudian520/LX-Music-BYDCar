package cn.toside.music.mobile;

import com.facebook.react.PackageList;
import com.facebook.react.ReactInstanceManager;
import com.facebook.react.ReactInstanceEventListener;
import com.facebook.react.bridge.ReactContext;
import com.facebook.react.flipper.ReactNativeFlipper;
import com.reactnativenavigation.NavigationApplication;
import com.facebook.react.ReactNativeHost;
import com.facebook.react.ReactPackage;
import com.facebook.react.defaults.DefaultNewArchitectureEntryPoint;
import com.reactnativenavigation.react.NavigationReactNativeHost;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import java.util.List;

import com.guichaguri.trackplayer.service.MusicManager;

import cn.toside.music.mobile.cache.CachePackage;
import cn.toside.music.mobile.crypto.CryptoPackage;
import cn.toside.music.mobile.equalizer.AudioEffectManager;
import cn.toside.music.mobile.equalizer.AudioEffectPackage;
import cn.toside.music.mobile.lyric.LyricPackage;
import cn.toside.music.mobile.userApi.UserApiPackage;
import cn.toside.music.mobile.utils.UtilsPackage;
import cn.toside.music.mobile.voice.VoicePackage;
import cn.toside.music.mobile.voice.VoiceRegistrar;
import cn.toside.music.mobile.voice.VoiceWakeReceiver;

public class MainApplication extends NavigationApplication {

  private final ReactNativeHost mReactNativeHost =
      new NavigationReactNativeHost(this) {
        @Override
        public boolean getUseDeveloperSupport() {
          return BuildConfig.DEBUG;
        }

        @Override
        protected List<ReactPackage> getPackages() {
          @SuppressWarnings("UnnecessaryLocalVariable")
          List<ReactPackage> packages = new PackageList(this).getPackages();
          // Packages that cannot be autolinked yet can be added manually here, for example:
          // packages.add(new MyReactNativePackage());
          packages.add(new CachePackage());
          packages.add(new LyricPackage());
          packages.add(new UtilsPackage());
          packages.add(new CryptoPackage());
          packages.add(new UserApiPackage());
          packages.add(new VoicePackage());
          packages.add(new AudioEffectPackage());
          return packages;
        }

        @Override
        protected String getJSMainModuleName() {
          return "index";
        }

        @Override
        protected boolean isNewArchEnabled() {
          return BuildConfig.IS_NEW_ARCHITECTURE_ENABLED;
        }

        @Override
        protected Boolean isHermesEnabled() {
          return BuildConfig.IS_HERMES_ENABLED;
        }
      };

  @Override
  public ReactNativeHost getReactNativeHost() {
    return mReactNativeHost;
  }

  /**
   * 无 Activity 启动 RN 运行时（车机开机自启专用）。
   *
   * 车机开机阶段硬拦第三方 Activity（BroadcastReceiver 与前台服务发起都会被静默丢弃），
   * 但允许前台服务运行。RNN 默认只在 MainActivity.onResume 时才创建 RN 上下文，
   * 这里在前台服务里主动创建，让 JS 侧核心初始化（MediaSession / warmupPlayer /
   * 语音注册 / 静音试播）无需界面也能完整跑起来。
   * 必须在主线程调用。
   */
  public void startHeadlessReact(final Runnable onReady) {
    final ReactInstanceManager rim = getReactNativeHost().getReactInstanceManager();
    if (rim.getCurrentReactContext() != null) {
      onReady.run();
      return;
    }
    rim.addReactInstanceEventListener(new ReactInstanceEventListener() {
      @Override
      public void onReactContextInitialized(ReactContext context) {
        rim.removeReactInstanceEventListener(this);
        onReady.run();
      }
    });
    if (!rim.hasStartedCreatingInitialContext()) {
      rim.createReactContextInBackground();
    }
  }

  @Override
  public void onCreate() {
    super.onCreate();

    // 自研音效：提前创建处理器，并向播放器注册（播放器构建音频链时会取用）
    AudioEffectManager audioEffectManager = AudioEffectManager.getInstance();
    MusicManager.audioEffectProvider = audioEffectManager;

    // 比亚迪小迪 / 车机语音：注册为音乐类应用，并定时维持注册状态
    VoiceRegistrar.register(this);
    IntentFilter wakeFilter = new IntentFilter();
    wakeFilter.addAction(Intent.ACTION_SCREEN_ON);
    wakeFilter.addAction(Intent.ACTION_USER_PRESENT);
    registerReceiver(new VoiceWakeReceiver(), wakeFilter);
    final Handler voiceHandler = new Handler(Looper.getMainLooper());
    voiceHandler.postDelayed(new Runnable() {
      @Override
      public void run() {
        VoiceRegistrar.register(MainApplication.this);
        voiceHandler.postDelayed(this, 5 * 60 * 1000);
      }
    }, 5 * 60 * 1000);

    if (BuildConfig.IS_NEW_ARCHITECTURE_ENABLED) {
      // If you opted-in for the New Architecture, we load the native entry point for this app.
      DefaultNewArchitectureEntryPoint.load();
    }
    ReactNativeFlipper.initializeFlipper(this, getReactNativeHost().getReactInstanceManager());
  }
}
