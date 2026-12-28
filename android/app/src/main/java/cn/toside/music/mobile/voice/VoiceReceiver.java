package cn.toside.music.mobile.voice;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.facebook.react.ReactInstanceManager;
import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.ReactContext;
import com.facebook.react.bridge.WritableMap;

import cn.toside.music.mobile.MainActivity;
import cn.toside.music.mobile.MainApplication;

public class VoiceReceiver extends BroadcastReceiver {
  private static final String TAG = "VoiceCommand";

  public static final String TYPE_SEARCH_PLAY = "searchPlay";
  public static final String TYPE_PLAYER = "player";
  public static final String TYPE_CONTINUE_PLAY = "continuePlay";
  public static final String TYPE_OPEN_APP = "openApp";
  public static final String TYPE_PLAY_FAVORITE = "playFavorite";

  public static final String ACTION_SEARCH_MUSIC = "cn.kuwo.kwmusicauto.action.SEARCH_MUSIC";
  public static final String ACTION_PLAY_MUSIC = "cn.kuwo.kwmusicauto.action.PLAY_MUSIC";
  public static final String ACTION_SEARCH_AND_PLAY_BY_SONGLISTID = "cn.kuwo.kwmusicauto.action.SEARCH_AND_PLAY_MUSIC_BY_SONGLISTID";
  public static final String ACTION_PLAY_ALBUM = "cn.kuwo.kwmusicauto.action.PLAY_ALBUM";
  public static final String ACTION_RANDOM_PLAY = "cn.kuwo.kwmusicauto.action.RANDOM_PLAY_MUSIC";
  public static final String ACTION_STARTAPP = "cn.kuwo.kwmusicauto.action.STARTAPP";
  public static final String ACTION_JUMP = "cn.kuwo.kwmusicauto.action.JUMP";
  public static final String ACTION_PLAY_MUSIC_INDEX = "cn.kuwo.kwmusicauto.action.PLAY_MUSIC_INDEX";
  public static final String ACTION_PLAY_MUSIC_BY_TYPE = "cn.kuwo.kwmusicauto.action.PLAY_MUSIC_BY_TYPE";
  public static final String ACTION_PAGE_OPERATION = "cn.kuwo.kwmusicauto.action.PAGE_OPERATION";
  public static final String ACTION_MEDIA_BUTTON = "cn.kuwo.kwmusicauto.action.MEDIA_BUTTON";
  public static final String ACTION_OPEN_FAVORITE_MUSIC = "cn.kuwo.kwmusicauto.action.OPEN_FAVORITE_MUSIC";
  public static final String ACTION_PLAY_ALL_MUSIC = "cn.kuwo.kwmusicauto.action.vip.PLAY_ALL_MUSIC";
  public static final String ACTION_CAR_ACTIONS = "cn.kuwo.music.car.actions";

  public static final String ACTION_BYD_SEARCH = "com.byd.action.AUTOVOICE_SEARCH";
  public static final String ACTION_BYD_SEARCH_PLUS = "com.byd.action.AUTOVOICE_SEARCH_PLUS";
  public static final String ACTION_BYD_PLAY_RANDOM = "com.byd.action.AUTOVOICE_PLAY_RANDOM";
  public static final String ACTION_BYD_PLAY_FAVORITE = "com.byd.action.AUTOVOICE_PLAY_FAVORITE";
  public static final String ACTION_BYD_PLAY_LATELY = "com.byd.action.AUTOVOICE_PLAY_LATELY";
  public static final String ACTION_BYD_PLAY_DOWNLOAD = "com.byd.action.AUTOVOICE_PLAY_DOWNLOAD";
  public static final String ACTION_BYD_RECOMMEND = "com.byd.action.AUTOVOICE_RECOMMEND";
  public static final String ACTION_BYD_JUMP_TO = "com.byd.action.AUTOVOICE_JUMP_TO";
  // 车机媒体控制协议（对应能分屏的「小迪音乐」版本所声明的 action）
  public static final String ACTION_BYD_SKIP_TITLE = "com.byd.action.AUTOVOICE_SKIP_TITLE";
  public static final String ACTION_BYD_SKIP_END = "com.byd.action.AUTOVOICE_SKIP_END";
  public static final String ACTION_BYD_FORWARD = "com.byd.action.AUTOVOICE_FORWARD";
  public static final String ACTION_BYD_REVERSE = "com.byd.action.AUTOVOICE_REVERSE";
  public static final String ACTION_BYD_PLAY_MODE = "com.byd.action.AUTOVOICE_PLAY_MODE";
  public static final String ACTION_BYD_COMMON_OPERATION = "com.byd.action.AUTOVOICE_COMMON_OPERATION";
  public static final String ACTION_BYD_COMMON_CONTROL = "com.byd.action.AUTOVOICE_COMMON_CONTROL";
  public static final String ACTION_BYD_MEDIA_REGISTER = "com.byd.action.AUTOVOICE_MEDIA_REGISTER";
  public static final String ACTION_BYD_CONTROLLER_REG = "com.byd.action.AUTO_VOICE_CONTROLLER_REG";

  // 车机通用控制/操作的两个参数键：方法名 + 参数
  public static final String EXTRA_BYD_COMMON_METHOD = "EXTRA_BYD_COMMON_METHOD";
  public static final String EXTRA_BYD_COMMON_PARAM = "EXTRA_BYD_COMMON_PARAM";
  public static final String EXTRA_BYD_CONTROL_METHOD = "EXTRA_BYD_CONTROL_METHOD";
  public static final String EXTRA_BYD_CONTROL_PARAM = "EXTRA_BYD_CONTROL_PARAM";

  public static final String EXTRA_BYD_KEYWORDS = "EXTRA_KEYWORDS_SEARCH";
  public static final String EXTRA_BYD_ARTIST = "EXTRA_ARTIST_SEARCH";

  @Override
  public void onReceive(Context context, Intent intent) {
    if (intent == null) return;
    VoiceRegistrar.register(context);
    String action = intent.getAction();
    Log.d(TAG, "receive action=" + action);
    VoiceDebugLog.append(context, "收到", "action=" + (action == null ? "(无)" : action));

    Bundle extras = intent.getExtras();
    if (extras != null) {
      StringBuilder sb = new StringBuilder();
      for (String key : extras.keySet()) {
        Log.d(TAG, "extra[" + key + "] = " + extras.get(key));
        if (sb.length() > 0) sb.append(" | ");
        sb.append(key).append('=').append(extras.get(key));
      }
      if (sb.length() > 0) VoiceDebugLog.append(context, "参数", sb.toString());
    }
    if (VoiceSettings.isTipEnabled(context)) {
      showToast(context, "语音指令已到: " + (action == null ? "(无action)" : action));
    }

    if (action == null) return;

    if (ACTION_STARTAPP.equals(action)) {
      dispatch(context, TYPE_OPEN_APP, null, null, null);
      return;
    }

    if (ACTION_BYD_SEARCH.equals(action) || ACTION_BYD_SEARCH_PLUS.equals(action)) {
      String keyword = extras == null ? null : extras.getString(EXTRA_BYD_KEYWORDS);
      String artist = extras == null ? null : extras.getString(EXTRA_BYD_ARTIST);
      if (keyword != null && !keyword.trim().isEmpty()) {
        String cleaned = stripPlayPrefix(keyword.trim());
        if (!cleaned.isEmpty()) {
          dispatch(context, TYPE_SEARCH_PLAY, cleaned, trimSinger(artist), null);
        } else {
          dispatchKeywordFallback(context, artist);
        }
      } else {
        dispatchKeywordFallback(context, artist);
      }
      return;
    }

    if (ACTION_BYD_PLAY_FAVORITE.equals(action)) {
      dispatch(context, TYPE_PLAY_FAVORITE, null, null, null);
      return;
    }

    if (ACTION_BYD_PLAY_RANDOM.equals(action)
            || ACTION_BYD_PLAY_LATELY.equals(action)
            || ACTION_BYD_PLAY_DOWNLOAD.equals(action)
            || ACTION_BYD_RECOMMEND.equals(action)
            || ACTION_BYD_JUMP_TO.equals(action)
            || ACTION_OPEN_FAVORITE_MUSIC.equals(action)
            || ACTION_PLAY_ALL_MUSIC.equals(action)
            || ACTION_CAR_ACTIONS.equals(action)
            || ACTION_RANDOM_PLAY.equals(action)) {
      dispatch(context, TYPE_CONTINUE_PLAY, null, null, null);
      return;
    }

    if (ACTION_SEARCH_MUSIC.equals(action)
            || ACTION_PLAY_MUSIC.equals(action)
            || ACTION_SEARCH_AND_PLAY_BY_SONGLISTID.equals(action)
            || ACTION_PLAY_MUSIC_INDEX.equals(action)
            || ACTION_PLAY_MUSIC_BY_TYPE.equals(action)
            || ACTION_PLAY_ALBUM.equals(action)) {
      String query = extractQuery(extras);
      if (query != null && !query.isEmpty()) {
        dispatch(context, TYPE_SEARCH_PLAY, query, extractSinger(extras), null);
      } else {
        dispatchKeywordFallback(context, extractSinger(extras));
      }
      return;
    }

    if (ACTION_JUMP.equals(action) || ACTION_PAGE_OPERATION.equals(action)) {
      dispatch(context, TYPE_OPEN_APP, null, null, null);
      return;
    }

    if (ACTION_MEDIA_BUTTON.equals(action)) {
      // 酷我/车机协议里媒体控制指令的写法不统一：
      // 有的放 String "EXTRA"（next/prev/MEDIA_NEXT...），有的直接是整数 keycode。
      // 之前只 getStringExtra("EXTRA")，整数写法会拿到 null 被静默丢弃 → 「下一首没反应」。
      String cmd = firstNonEmpty(intent, "EXTRA", "extra", "cmd", "command", "method",
              "EXTRA_COMMON_CONTROL_METHOD", "EXTRA_COMMON_OPERATION_METHOD",
              "EXTRA_BYD_COMMON_METHOD", "EXTRA_BYD_CONTROL_METHOD");
      if (cmd == null) {
        int keycode = firstInt(intent, -1, "keycode", "KEYCODE", "code", "keyCode", "EXTRA_KEYCODE");
        cmd = keycodeToCmd(keycode);
      }
      Log.d(TAG, "MEDIA_BUTTON cmd=" + cmd);
      if (cmd != null && !cmd.trim().isEmpty()) {
        dispatch(context, TYPE_PLAYER, null, null, cmd.trim());
      }
      return;
    }

    // 车机媒体控制：上一首 / 下一首
    if (ACTION_BYD_SKIP_TITLE.equals(action)) {
      dispatch(context, TYPE_PLAYER, null, null, "MEDIA_NEXT");
      return;
    }
    if (ACTION_BYD_SKIP_END.equals(action)) {
      dispatch(context, TYPE_PLAYER, null, null, "MEDIA_PRE");
      return;
    }
    // 车机媒体控制：快进 / 快退
    if (ACTION_BYD_FORWARD.equals(action)) {
      dispatch(context, TYPE_PLAYER, null, null, "MEDIA_FORWARD");
      return;
    }
    if (ACTION_BYD_REVERSE.equals(action)) {
      dispatch(context, TYPE_PLAYER, null, null, "MEDIA_REWIND");
      return;
    }
    // 车机媒体控制：切换播放模式
    if (ACTION_BYD_PLAY_MODE.equals(action)) {
      dispatch(context, TYPE_PLAYER, null, null, "PLAY_MODE");
      return;
    }
    // 车机媒体控制：通用操作 / 通用控制，方法名透传给 JS 侧映射。
    // method 可能不在约定键下，也可能藏在 param 里（不同车型实现不一致），全部兜底尝试。
    if (ACTION_BYD_COMMON_OPERATION.equals(action) || ACTION_BYD_COMMON_CONTROL.equals(action)) {
      // 真实车机（海狮05 DMi / DiLink 23.1.122.2606166.1）发的键名是不带 BYD_ 前缀的
      // EXTRA_COMMON_*_METHOD / PARAM，与早期样本里挖到的 EXTRA_BYD_* 不同。
      // 调试日志实证：AUTOVOICE_COMMON_CONTROL 携带 EXTRA_COMMON_CONTROL_METHOD=next。
      // 之前只读 EXTRA_BYD_CONTROL_METHOD → 取到 null → 指令被静默丢弃（表现为下一首没反应）。
      String method = firstNonEmpty(intent,
              "EXTRA_COMMON_CONTROL_METHOD", "EXTRA_COMMON_OPERATION_METHOD",
              EXTRA_BYD_CONTROL_METHOD, EXTRA_BYD_COMMON_METHOD,
              "method", "cmd", "command", "operation", "action", "EXTRA_METHOD");
      String param = firstNonEmpty(intent,
              "EXTRA_COMMON_CONTROL_PARAM", "EXTRA_COMMON_OPERATION_PARAM",
              EXTRA_BYD_CONTROL_PARAM, EXTRA_BYD_COMMON_PARAM,
              "param", "params", "value", "EXTRA_PARAM");
      Log.d(TAG, "BYD common action=" + action + " method=" + method + " param=" + param);
      if (method != null && !method.trim().isEmpty()) {
        dispatch(context, TYPE_PLAYER, null, null, method.trim());
      } else if (param != null && !param.trim().isEmpty()) {
        // 有些实现把指令名放在 param 里
        dispatch(context, TYPE_PLAYER, null, null, param.trim());
      }
      return;
    }
    // 媒体注册 / 语音控制器注册：车机用来确认本应用是可被语音与方向盘控制的媒体应用。
    // 只需在清单中声明即可，这里不做额外处理。
    if (ACTION_BYD_MEDIA_REGISTER.equals(action) || ACTION_BYD_CONTROLLER_REG.equals(action)) {
      Log.d(TAG, "media register received: " + action);
      VoiceRegistrar.register(context);
      return;
    }
  }

  private void dispatch(@NonNull Context context, @NonNull String type, @Nullable String keyword,
                        @Nullable String artist, @Nullable String playerAction) {
    Log.d(TAG, "dispatch: type=" + type + " keyword=" + keyword + " artist=" + artist + " cmd=" + playerAction);
    VoiceDebugLog.append(context, "解析", "type=" + type
            + (keyword == null ? "" : " 关键词=" + keyword)
            + (artist == null ? "" : " 歌手=" + artist)
            + (playerAction == null ? "" : " 指令=" + playerAction));
    String keywordValue = keyword == null ? null : truncate(keyword, 200);
    String artistValue = artist == null ? null : truncate(artist, 200);
    if (TYPE_SEARCH_PLAY.equals(type) || TYPE_PLAYER.equals(type) || TYPE_CONTINUE_PLAY.equals(type) || TYPE_PLAY_FAVORITE.equals(type)) {
      VoicePendingStore.save(context, type, keywordValue, artistValue, playerAction);
    }
    ReactContext reactContext = getReactContext(context);
    if (reactContext != null && reactContext.hasActiveReactInstance()) {
      WritableMap params = Arguments.createMap();
      params.putString("type", type);
      if (keywordValue != null) params.putString("keyword", keywordValue);
      if (artistValue != null) params.putString("artist", artistValue);
      if (playerAction != null) params.putString("playerAction", playerAction);
      VoiceEvent.send(reactContext, params);
      // 指令已直接交给 JS，不再需要冷启动补偿。立即清掉 pending，
      // 避免这条指令残留到下次开机被 consumePendingCommand 重放
      // （表现为「下电上电后启动 LX 又播一次以前搜的歌」）。
      VoicePendingStore.clear(context);
      VoiceDebugLog.append(context, "已发JS", "指令已交给 JS 处理并清除 pending");
      return;
    }
    // RN 未就绪：拉起 App，指令已存 pending，App 起来后由 JS 消费执行
    VoiceDebugLog.append(context, "冷启动", "RN 未就绪，拉起 App 并通过 pending 补偿");
    launchApp(context);
  }

  private void launchApp(@NonNull Context context) {
    try {
      Intent launch = new Intent(context, MainActivity.class);
      launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
      context.startActivity(launch);
    } catch (Exception e) {
      Log.w(TAG, "launchApp failed", e);
    }
  }

  private void dispatchKeywordFallback(@NonNull Context context, @Nullable String artist) {
    String singer = trimSinger(artist);
    if (singer != null && !singer.isEmpty()) {
      dispatch(context, TYPE_SEARCH_PLAY, stripPlayPrefix(singer), null, null);
    } else {
      dispatch(context, TYPE_OPEN_APP, null, null, null);
    }
  }

  @Nullable
  private ReactContext getReactContext(@NonNull Context context) {
    try {
      MainApplication app = (MainApplication) context.getApplicationContext();
      ReactInstanceManager rim = app.getReactNativeHost().getReactInstanceManager();
      return rim == null ? null : rim.getCurrentReactContext();
    } catch (Exception e) {
      return null;
    }
  }

  @Nullable
  private String extractQuery(@Nullable Bundle extras) {
    if (extras == null) return null;
    String[] candidates = {
            "keyword", "query", "songname", "songName", "song", "name",
            "value", "content", "key", "search", "title", "word", "searchKey"
    };
    for (String key : candidates) {
      if (extras.containsKey(key)) {
        Object v = extras.get(key);
        if (v != null) {
          String s = v.toString().trim();
          if (!s.isEmpty()) return stripPlayPrefix(s);
        }
      }
    }
    for (String key : extras.keySet()) {
      if (isSystemExtra(key)) continue;
      Object v = extras.get(key);
      if (v instanceof String) {
        String s = ((String) v).trim();
        if (!s.isEmpty() && !isSystemValue(s)) {
          return stripPlayPrefix(s);
        }
      }
    }
    return null;
  }

  private boolean isSystemExtra(String key) {
    return "android.intent.extra.TEXT".equals(key) || key.startsWith("android.");
  }

  private boolean isSystemValue(String s) {
    return s.startsWith("cn.kuwo") || s.startsWith("com.kuwo") || s.startsWith("http");
  }

  @Nullable
  private String extractSinger(@Nullable Bundle extras) {
    if (extras == null) return null;
    String[] candidates = {
            "singer", "singerName", "singername", "singer_name", "singers",
            "artist", "artistName", "artist_name", "artists",
            "albumArtist", "album_artist"
    };
    for (String key : candidates) {
      if (extras.containsKey(key)) {
        Object v = extras.get(key);
        if (v != null) {
          String s = v.toString().trim();
          if (!s.isEmpty()) return s;
        }
      }
    }
    return null;
  }

  /** 依次尝试多个 extra 键，返回第一个非空字符串 */
  @Nullable
  private String firstNonEmpty(@NonNull Intent intent, String... keys) {
    if (intent.getExtras() == null) return null;
    for (String key : keys) {
      Object v = intent.getExtras().get(key);
      if (v == null) continue;
      String s = String.valueOf(v).trim();
      if (!s.isEmpty()) return s;
    }
    return null;
  }

  /** 依次尝试多个 extra 键，返回第一个存在的整数 */
  private int firstInt(@NonNull Intent intent, int defaultValue, String... keys) {
    if (intent.getExtras() == null) return defaultValue;
    for (String key : keys) {
      Object v = intent.getExtras().get(key);
      if (v instanceof Integer) return (Integer) v;
      if (v instanceof Number) return ((Number) v).intValue();
      if (v instanceof String) {
        try {
          return Integer.parseInt(((String) v).trim());
        } catch (NumberFormatException ignored) {
        }
      }
    }
    return defaultValue;
  }

  /** 把 Android 媒体 keycode 转成 JS 侧认识的指令名 */
  @Nullable
  private String keycodeToCmd(int keycode) {
    switch (keycode) {
      case 87:  // KEYCODE_MEDIA_NEXT
      case 127: // KEYCODE_MEDIA_SKIP_FORWARD
        return "MEDIA_NEXT";
      case 88:  // KEYCODE_MEDIA_PREVIOUS
      case 128: // KEYCODE_MEDIA_SKIP_BACKWARD
        return "MEDIA_PRE";
      case 85:  // KEYCODE_MEDIA_PLAY
        return "MEDIA_PLAY";
      case 86:  // KEYCODE_MEDIA_PAUSE
        return "MEDIA_PAUSE";
      case 129: // KEYCODE_MEDIA_PLAY_PAUSE
        return "MEDIA_PLAY_PAUSE";
      case 90:  // KEYCODE_MEDIA_FAST_FORWARD
        return "MEDIA_FORWARD";
      case 89:  // KEYCODE_MEDIA_REWIND
        return "MEDIA_REWIND";
      default:
        return null;
    }
  }

  private String stripPlayPrefix(String raw) {
    String s = raw.trim();
    String[] prefixes = {"播放", "来一首", "来首", "放一首", "放首", "播放一下", "给我播放", "想听", "我想听", "听听", "来听"};
    for (String p : prefixes) {
      if (s.startsWith(p)) {
        return s.substring(p.length()).trim();
      }
    }
    String[] enPrefixes = {"play ", "play:", "song ", "search "};
    for (String p : enPrefixes) {
      if (s.toLowerCase().startsWith(p)) {
        return s.substring(p.length()).trim();
      }
    }
    return s;
  }

  @Nullable
  private String trimSinger(@Nullable String artist) {
    if (artist == null) return null;
    String s = artist.trim();
    return s.isEmpty() ? null : s;
  }

  private String truncate(@NonNull String s, int max) {
    return s.length() > max ? s.substring(0, max) : s;
  }

  private void showToast(@NonNull final Context context, @NonNull final String msg) {
    try {
      new Handler(Looper.getMainLooper()).post(() ->
              Toast.makeText(context.getApplicationContext(), msg, Toast.LENGTH_LONG).show());
    } catch (Exception e) {
      Log.w(TAG, "toast failed", e);
    }
  }
}
