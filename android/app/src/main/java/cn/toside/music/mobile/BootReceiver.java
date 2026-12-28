package cn.toside.music.mobile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 开机自启验证接收器（第一步：纯验证，不做任何播放）。
 *
 * 收到开机类广播后：
 *   1) 写一条"广播收到"标记到 /sdcard/Android/data/<包名>/files/boot_probe.log
 *   2) 尝试 startActivity 拉起 MainActivity（带 from_boot extra）
 *
 * MainActivity 起来后会写第二条"界面拉起"标记。
 * 两条标记配合即可判断卡在哪一步：
 *   - 都没有            → 广播根本没送到（白名单没放行 / receiver 没注册）
 *   - 只有"广播收到"    → 广播送达，但后台 startActivity 被系统拦了
 *   - 两条都有          → 广播送达且成功拉起界面（自启链路打通）
 */
public class BootReceiver extends BroadcastReceiver {
    public static final String TAG = "LxBootProbe";
    public static final String EXTRA_FROM_BOOT = "lx_from_boot";
    private static final String MARK_FILE = "boot_probe.log";

    // 开机标记持久化到「设备保护存储」：车机开机慢，BootReceiver 置位后到
    // MainActivity.onCreate / JS init 之间进程可能已被系统回收重建，进程内静态变量
    // 会随之归零（实测 24 秒后标记从 true 变 false）。用 SharedPreferences 落盘，
    // 且必须写在设备保护存储，才能被 directBootAware 的 receiver 在解锁前读写。
    private static final String BOOT_PENDING_PREFS = "lx_boot_pending";
    private static final String KEY_BOOT_PENDING = "pending";
    private static final String KEY_BOOT_AT = "at";
    private static final String KEY_BOOT_LAUNCHED = "launched";
    // 标记有效期：由开机广播置位，供无界面 RN 初始化后 playInfo 消费。
    // 车机冷启动 RN 可能较慢，放宽到 120 秒；手动点图标时 MainActivity 会主动清除，
    // 因此不会残留污染手动会话。
    private static final long BOOT_PENDING_TTL_MS = 120 * 1000L;

    private static Context storageContext(Context c) {
        return android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N
            ? c.createDeviceProtectedStorageContext()
            : c;
    }

    private static SharedPreferences prefs(Context c) {
        return storageContext(c).getSharedPreferences(BOOT_PENDING_PREFS, Context.MODE_PRIVATE);
    }

    /** 开机广播收到时置位持久化标记 */
    public static void setBootLaunchFlag(Context c) {
        try {
            prefs(c).edit()
                .putBoolean(KEY_BOOT_PENDING, true)
                .putLong(KEY_BOOT_AT, System.currentTimeMillis())
                .commit();
        } catch (Throwable t) {
            Log.e(TAG, "setBootLaunchFlag failed", t);
        }
    }

    /** 清除陈旧标记：手动点图标启动时调用，避免历史残留污染手动会话 */
    public static void clearBootLaunchFlag(Context c) {
        try {
            prefs(c).edit().remove(KEY_BOOT_PENDING).remove(KEY_BOOT_AT).commit();
        } catch (Throwable t) {
            Log.e(TAG, "clearBootLaunchFlag failed", t);
        }
    }

    /** 读取并消费标记：有效返回 true 并清除，超时/无标记返回 false */
    public static boolean consumeBootLaunchFlag(Context c) {
        try {
            SharedPreferences sp = prefs(c);
            boolean pending = sp.getBoolean(KEY_BOOT_PENDING, false);
            long at = sp.getLong(KEY_BOOT_AT, 0);
            // 无条件清除，避免残留
            sp.edit().remove(KEY_BOOT_PENDING).remove(KEY_BOOT_AT).commit();
            return pending && at > 0 && (System.currentTimeMillis() - at) < BOOT_PENDING_TTL_MS;
        } catch (Throwable t) {
            Log.e(TAG, "consumeBootLaunchFlag failed", t);
            return false;
        }
    }

    /** 界面已拉起（无论开机还是手动）：用于让迟到的重试 Alarm 自动跳过 */
    public static void setBootLaunched(Context c) {
        try {
            prefs(c).edit().putBoolean(KEY_BOOT_LAUNCHED, true).commit();
        } catch (Throwable t) {
            Log.e(TAG, "setBootLaunched failed", t);
        }
    }

    public static boolean isBootLaunched(Context c) {
        try {
            return prefs(c).getBoolean(KEY_BOOT_LAUNCHED, false);
        } catch (Throwable t) {
            return false;
        }
    }

    /** 只读不消费，供诊断日志查看标记状态 */
    public static String peekBootLaunchInfo(Context c) {
        try {
            SharedPreferences sp = prefs(c);
            boolean pending = sp.getBoolean(KEY_BOOT_PENDING, false);
            long at = sp.getLong(KEY_BOOT_AT, 0);
            long age = at > 0 ? System.currentTimeMillis() - at : -1;
            return "pending=" + pending + " age=" + age + "ms";
        } catch (Throwable t) {
            return "peek异常=" + t;
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? "null" : intent.getAction();
        mark(context, "广播收到 action=" + action);

        // 用户在设置里关掉「开机自启动」后直接忽略。
        // 关键（2026-12-23 复盘）：这里必须用普通 getSharedPreferences，
        // 绝不可调用 createDeviceProtectedStorageContext() 或任何 prefs commit / Alarm 排程。
        // 12-21 13:58~14:38 验证成功的版本，onReceive 里只有 mark + startActivity 两步；
        // 15:09 加入设备保护存储读取后，同车机同包名的 startActivity 即被系统静默丢弃。
        boolean enabled = false;
        try {
            enabled = context.getSharedPreferences("lx_autostart", Context.MODE_PRIVATE)
                .getBoolean("enabled", false);
        } catch (Throwable ignored) {
        }
        if (!enabled) {
            mark(context, "自启开关已关闭，忽略广播 action=" + action);
            return;
        }

        // 2026-12-23 真机定论：车机硬拦第三方 Activity 开机启动（广播直拉、
        // 前台服务借豁免拉起都被静默丢弃，onCreate 从不执行），但前台服务本身可运行。
        // 因此不再尝试拉 MainActivity，改由 BootLaunchService 无界面启动 RN 运行时。
        // 置位开机标记供 JS playInfo 区分「开机自启」与「手动点图标」，TTL 60 秒。
        setBootLaunchFlag(context);

        try {
            Intent svc = new Intent(context, BootLaunchService.class);
            svc.putExtra("boot_action", action == null ? "" : action);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(svc);
            } else {
                context.startService(svc);
            }
            mark(context, "开机无界面服务已请求启动");
        } catch (Throwable t) {
            mark(context, "开机无界面服务启动异常=" + t);
            try {
                context.startService(new Intent(context, BootLaunchService.class));
                mark(context, "开机无界面服务已降级 startService");
            } catch (Throwable t2) {
                mark(context, "开机无界面服务降级失败=" + t2);
            }
        }
    }

    /** 追加一行标记到外部文件目录（无需存储权限）并打 logcat */
    public static void mark(Context context, String msg) {
        String line = stamp() + "  " + msg + "\n";
        try {
            File dir = context.getExternalFilesDir(null);
            if (dir != null) {
                File f = new File(dir, MARK_FILE);
                FileOutputStream out = new FileOutputStream(f, true);
                try {
                    out.write(line.getBytes("UTF-8"));
                } finally {
                    out.close();
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "write mark failed", t);
        }
        Log.i(TAG, msg);
    }

    private static String stamp() {
        return new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
    }
}
