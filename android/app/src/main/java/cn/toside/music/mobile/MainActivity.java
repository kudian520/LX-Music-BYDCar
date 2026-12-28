package cn.toside.music.mobile;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.reactnativenavigation.NavigationActivity;

public class MainActivity extends NavigationActivity {
    // 开机自启后退后台改为「JS 决策驱动」：
    //   - 静音试播（自启且未开自动播放）：JS 排程完原生暂停后立即请求退后台；
    //   - 真播放（自启且开了自动播放）：JS 等 playerPlaying 真正出声后再请求退后台，
    //     过早退后台会冻结 JS，取链 / 装载回调积压导致歌曲起不来。
    // 这里只保留一条兜底超时，防止 JS 初始化异常时界面一直停在车机桌面。
    private static final long BOOT_BACKGROUND_FALLBACK_MS = 30000L;
    private static volatile boolean bootBackgroundRequested = false;

    /** JS 决策完成并主动请求过退后台后调用，让兜底超时不再重复执行 */
    public static void markBootBackgroundRequested() {
        bootBackgroundRequested = true;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        probeBootLaunch();
    }

    /**
     * 开机自启：来自 BootReceiver 时，先让 RN 正常初始化（MediaSession 注册、
     * 恢复播放照常），退后台时机交给 JS 决策；本类只作超时兜底。
     * 手动点图标打开不带 from_boot，走正常流程不受影响。
     */
    private void probeBootLaunch() {
        try {
            Intent intent = getIntent();
            boolean fromBoot = intent != null && intent.getBooleanExtra(BootReceiver.EXTRA_FROM_BOOT, false);
            // 只有真正由开机广播拉起的界面(fromBoot=true)才置位持久化开机标记；
            // 手动点图标启动则清除任何历史残留标记，避免误走静音试播 + 立刻退后台。
            BootReceiver.mark(this, "onCreate fromBoot=" + fromBoot + " 标记[" + BootReceiver.peekBootLaunchInfo(this) + "]");
            if (!fromBoot) {
                BootReceiver.clearBootLaunchFlag(this);
                BootReceiver.setBootLaunched(this);
                return;
            }
            BootReceiver.setBootLaunched(this);
            BootReceiver.setBootLaunchFlag(this);
            bootBackgroundRequested = false;
            String action = intent.getStringExtra("boot_action");
            BootReceiver.mark(this, "界面拉起 成功 boot_action=" + action);
            BootReceiver.mark(this, "等待JS决策退后台（兜底 " + BOOT_BACKGROUND_FALLBACK_MS + "ms）");

            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (bootBackgroundRequested) return;
                try {
                    // 只把本 task 压到后台：Activity 与 RNTP 播放服务都还活着，
                    // MediaSession 保持活跃、语音/方向盘键照常、状态栏 ♪ 不消失。
                    moveTaskToBack(true);
                    bootBackgroundRequested = true;
                    BootReceiver.mark(this, "兜底退到后台 action=" + action);
                } catch (Throwable t) {
                    BootReceiver.mark(this, "兜底退后台异常=" + t);
                }
            }, BOOT_BACKGROUND_FALLBACK_MS);
        } catch (Throwable ignored) {
        }
    }
}
