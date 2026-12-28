package cn.toside.music.mobile.voice;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

public final class VoicePendingStore {
  private static final String PREF_NAME = "voice_pending";
  private static final String KEY = "command";

  private static String sPending = null;

  private VoicePendingStore() {}

  public static synchronized void save(Context context, String type, String keyword, String artist,
                                       String playerAction) {
    try {
      JSONObject json = new JSONObject();
      json.put("type", type);
      json.put("at", System.currentTimeMillis());
      if (keyword != null) json.put("keyword", keyword);
      if (artist != null) json.put("artist", artist);
      if (playerAction != null) json.put("playerAction", playerAction);
      String value = json.toString();
      sPending = value;
      prefs(context).edit().putString(KEY, value).apply();
    } catch (Exception ignored) {
    }
  }

  public static synchronized void clear(Context context) {
    sPending = null;
    prefs(context).edit().remove(KEY).apply();
  }

  /** 补偿命令有效期：超过此时长的残留（例如下电上电后）不再执行，默认 60 秒 */
  private static final long MAX_PENDING_AGE_MS = 60_000L;

  public static synchronized String consume(Context context) {
    String value = sPending;
    if (value == null) value = prefs(context).getString(KEY, null);
    sPending = null;
    if (value != null) {
      prefs(context).edit().remove(KEY).apply();
      if (isExpired(value)) {
        VoiceDebugLog.append(context, "pending过期", "丢弃超过60秒的残留指令，不再补偿执行");
        return null;
      }
    }
    return value;
  }

  private static boolean isExpired(String value) {
    try {
      JSONObject json = new JSONObject(value);
      long at = json.optLong("at", 0);
      // 老版本残留没有时间戳，保守起见不做过期判断（改动1 已从源头杜绝新残留）
      if (at <= 0) return false;
      return System.currentTimeMillis() - at > MAX_PENDING_AGE_MS;
    } catch (Exception ignored) {
      return false;
    }
  }

  private static SharedPreferences prefs(Context context) {
    return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
  }
}