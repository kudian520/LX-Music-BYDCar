package cn.toside.music.mobile;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import com.facebook.react.bridge.ReactContext;
import com.facebook.react.modules.core.DeviceEventManagerModule;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 开机无界面自启服务（不拉 Activity）。
 *
 * 2026-12-23 真机定论：车机对第三方 Activity 开机启动是硬拦截——
 * BootReceiver 直接 startActivity、前台服务借豁免 startActivity 都调用了但
 * MainActivity.onCreate 从未出现；而前台服务本身 startForeground 成功。
 *
 * 因此改为「前台服务 + 无 Activity 的 RN 运行时」：
 *   1) startForeground 拿保活（MAXTRIQ 在该车机同原理），常驻直到用户手动打开 App；
 *   2) MainApplication.startHeadlessReact() 直接创建 RN 上下文，无需 Activity；
 *   3) 不再抢跑 emit：由 JS 监听注册完成后调用 requestHeadlessBoot() 主动领取，
 *      彻底消除「原生发事件早于 JS addListener」导致的事件丢失；
 *   4) JS 只跑核心 init（MediaSession、warmupPlayer、静音试播/真播放、语音注册），
 *      绝不 pushHome、不弹界面；车机桌面全程不被遮挡。
 */
public class BootLaunchService extends Service {
    private static final int NOTI_ID = 0x4C58;
    private static final String CHANNEL_ID = "lx_boot_launch";

    /** 是否还有一次开机事件等待 JS 领取（JS 握手后消费，避免抢跑丢事件） */
    private static final AtomicBoolean pendingHeadlessBoot = new AtomicBoolean(false);

    /**
     * JS 的 lx.headlessBoot 监听器注册完成后调用：
     * 有待派发事件时此刻才 emit，保证 JS 一定接得住。
     * 返回是否确实派发了一次开机事件。
     */
    public static boolean consumePendingHeadlessBoot(Context context) {
        if (!pendingHeadlessBoot.compareAndSet(true, false)) return false;
        try {
            MainApplication app = (MainApplication) context.getApplicationContext();
            ReactContext rc = app.getReactNativeHost().getReactInstanceManager().getCurrentReactContext();
            if (rc == null || !rc.hasActiveCatalystInstance()) {
                BootReceiver.mark(context, "开机无界面服务：JS 来领取时 RN 上下文未就绪");
                pendingHeadlessBoot.set(true);
                return false;
            }
            rc.getJSModule(DeviceEventManagerModule.RCTDeviceEventEmitter.class)
                .emit("lx.headlessBoot", null);
            BootReceiver.mark(context, "开机无界面服务：JS 握手后已发 lx.headlessBoot");
            return true;
        } catch (Throwable t) {
            BootReceiver.mark(context, "开机无界面服务发事件异常=" + t);
            pendingHeadlessBoot.set(true);
            return false;
        }
    }

    /** 用户手动打开 App 后收掉临时引导服务，避免与 Activity / RNTP 通知重复 */
    public static void stopBootService(Context context) {
        pendingHeadlessBoot.set(false);
        try {
            context.stopService(new Intent(context, BootLaunchService.class));
            BootReceiver.mark(context, "开机引导服务已由用户打开界面后收掉");
        } catch (Throwable t) {
            BootReceiver.mark(context, "收掉开机引导服务异常=" + t);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        BootReceiver.mark(this, "开机无界面服务 onCreate");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? "" : intent.getStringExtra("boot_action");
        BootReceiver.mark(this, "开机无界面服务 onStartCommand action=" + action);

        try {
            startForegroundCompat();
        } catch (Throwable t) {
            BootReceiver.mark(this, "开机无界面服务 startForeground 异常=" + t);
        }

        pendingHeadlessBoot.set(true);
        try {
            MainApplication app = (MainApplication) getApplication();
            app.startHeadlessReact(() -> {
                BootReceiver.mark(this, "开机无界面服务：RN 上下文就绪，等待 JS 领取开机事件");
            });
        } catch (Throwable t) {
            BootReceiver.mark(this, "开机无界面服务启动RN异常=" + t);
        }
        // 常驻保活：开机后无 Activity、无 RNTP 播放通知时，靠本前台服务维持进程优先级，
        // 防止 MediaSession / 语音注册 / 音乐列表状态被系统回收。用户手动打开 App 时收掉。
        return START_STICKY;
    }

    private void startForegroundCompat() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "音乐后台服务", NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("车机开机自启保活通道");
            nm.createNotificationChannel(ch);
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? new Notification.Builder(this, CHANNEL_ID)
            : new Notification.Builder(this);
        Notification n = builder
            .setSmallIcon(android.R.drawable.ic_menu_rotate)
            .setContentTitle("LX Music")
            .setContentText("音乐后台服务已就绪")
            .setOngoing(true)
            .build();
        startForeground(NOTI_ID, n);
        BootReceiver.mark(this, "开机无界面服务 startForeground 成功");
    }

    @Override
    public void onDestroy() {
        pendingHeadlessBoot.set(false);
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
