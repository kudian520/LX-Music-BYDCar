package cn.toside.music.mobile.lyric;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.util.Log;

import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.WritableMap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

/**
 * 桌面歌词与仪表盘歌词完全独立：
 * - lyricView      挂主屏（车机中控），由「显示桌面歌词」开关控制；
 * - clusterLyricView 挂仪表屏 Display，由「显示仪表盘歌词」开关控制。
 * 两者共用同一个播放器/歌词解析实例（歌词内容、进度同步），但窗口、颜色、
 * 字号、透明度、背景、宽度、行数、文字对齐、位置全部各自独立保存。
 */
public class Lyric extends LyricPlayer {
  LyricView lyricView = null;
  LyricView clusterLyricView = null;
  LyricEvent lyricEvent = null;
  ReactApplicationContext reactAppContext;

  boolean isRunPlayer = false;
  int lastLine = 0;
  List lines = new ArrayList();
  boolean isShowTranslation;
  boolean isShowRoma;
  boolean isShowLyricView = false;
  boolean isShowClusterLyricView = false;
  boolean isSendLyricTextEvent = false;
  boolean isScreenOff = false;
  String lyricText = "";
  String translationText = "";
  String romaLyricText = "";
  // 记住设置页调整的最大行数：悬浮窗未创建时设置的滑块值也会保留下来
  int maxLineNum = 5;
  int clusterMaxLineNum = 2;
  // 背景透明（与「锁定」解耦）：锁定时强制透明，未锁定时也可单独开启
  boolean isTransparentBackground = false;
  boolean isClusterTransparentBackground = true;
  Bundle lastShowOptions = null;
  Bundle lastClusterShowOptions = null;

  Lyric(ReactApplicationContext reactContext, boolean isShowTranslation, boolean isShowRoma, float playbackRate) {
    this.reactAppContext = reactContext;
    this.isShowTranslation = isShowTranslation;
    this.isShowRoma = isShowRoma;
    this.playbackRate = playbackRate;
    this.lyricEvent = new LyricEvent(reactContext);
    // 两个 View 实例都提前创建（此时不挂窗、不创建 Android View），
    // 这样在窗口还没打开时调整样式也能直接存进对应实例，开窗时生效。
    this.lyricView = new LyricView(reactContext, lyricEvent, false);
    this.clusterLyricView = new LyricView(reactContext, lyricEvent, true);
    registerScreenBroadcastReceiver();
  }

  private void registerScreenBroadcastReceiver() {
    final IntentFilter theFilter = new IntentFilter();
    theFilter.addAction(Intent.ACTION_SCREEN_ON);
    theFilter.addAction(Intent.ACTION_SCREEN_OFF);

    BroadcastReceiver screenOnOffReceiver = new BroadcastReceiver() {
      @Override
      public void onReceive(Context context, Intent intent) {
        String strAction = intent.getAction();
        if (strAction == null) return;
        switch (strAction) {
          case Intent.ACTION_SCREEN_OFF:
            Log.d("Lyric", "ACTION_SCREEN_OFF");
            handleScreenOff();
            break;
          case Intent.ACTION_SCREEN_ON:
            Log.d("Lyric", "ACTION_SCREEN_ON");
            handleScreenOn();
            break;
        }
      }
    };

    reactAppContext.registerReceiver(screenOnOffReceiver, theFilter);
  }

  private boolean isDisableAutoPause() {
    return !isRunPlayer || isSendLyricTextEvent;
  }

  private void handleScreenOff() {
    isScreenOff = true;
    if (isDisableAutoPause()) return;
    setTempPause(true);
  }

  private void handleScreenOn() {
    isScreenOff = false;
    if (isDisableAutoPause()) return;
    if (isShowLyricView && lyricView == null) {
      lyricView = new LyricView(reactAppContext, lyricEvent, false);
      lyricView.setMaxLineNum(maxLineNum);
      lyricView.setTransparentBackground(isTransparentBackground);
      if (lastShowOptions != null) lyricView.showLyricView(lastShowOptions);
    }
    if (isShowClusterLyricView && clusterLyricView == null) {
      clusterLyricView = new LyricView(reactAppContext, lyricEvent, true);
      clusterLyricView.setMaxLineNum(clusterMaxLineNum);
      clusterLyricView.setTransparentBackground(isClusterTransparentBackground);
      if (lastClusterShowOptions != null) clusterLyricView.showLyricView(lastClusterShowOptions);
    }
    if (lyricView != null) {
      lyricView.runOnUiThread(() -> {
        handleGetCurrentLyric(lastLine);
        setTempPause(false);
      });
    }
  }

  private void pausePlayer() {
    if (!isRunPlayer || isShowLyricView || isShowClusterLyricView || isSendLyricTextEvent) return;
    isRunPlayer = false;
    this.pause();
  }

  private void setCurrentLyric(String lyric, ArrayList<String> extendedLyrics, ArrayList<String> viewExtended) {
    if (isShowLyricView && !isScreenOff && lyricView != null) {
      lyricView.setLyric(lyric, viewExtended);
    }
    if (isShowClusterLyricView && !isScreenOff && clusterLyricView != null) {
      clusterLyricView.setLyric(lyric, viewExtended);
    }
    if (isSendLyricTextEvent) {
      WritableMap params = Arguments.createMap();
      params.putString("text", lyric);
      params.putArray("extendedLyrics", Arguments.makeNativeArray(extendedLyrics));
      lyricEvent.sendEvent(lyricEvent.LYRIC_Line_PLAY, params);
    }
  }

  private void handleGetCurrentLyric(int lineNum) {
    lastLine = lineNum;
    if (lineNum >= 0 && lineNum < lines.size()) {
      HashMap line = (HashMap) lines.get(lineNum);
      if (line != null) {
        String text = (String) line.get("text");
        ArrayList<String> baseExtended = (ArrayList<String>) line.get("extendedLyrics");
        if (baseExtended == null) baseExtended = new ArrayList<>();
        // 悬浮窗多行：附加行 = 当前行翻译/罗马音 + 后续歌词行。
        // LyricView.setLyric 会按各自 maxLineNum 截断，故这里多塞几行即可。
        ArrayList<String> viewExtended = new ArrayList<>(baseExtended);
        for (int i = lineNum + 1; i < lines.size() && viewExtended.size() < 10; i++) {
          HashMap nextLine = (HashMap) lines.get(i);
          if (nextLine == null) continue;
          String nextText = (String) nextLine.get("text");
          if (nextText != null && !nextText.isEmpty()) viewExtended.add(nextText);
        }
        setCurrentLyric(text, baseExtended, viewExtended);
        return;
      }
    }
    setCurrentLyric("", new ArrayList<>(0), new ArrayList<>(0));
  }

  public void setSendLyricTextEvent(boolean isSend) {
    if (isSendLyricTextEvent == isSend) return;
    isSendLyricTextEvent = isSend;
    if (isSend) {
      isRunPlayer = true;
    } else {
      pausePlayer();
    }
  }

  // ---------- 主屏桌面歌词 ----------

  public void showDesktopLyric(Bundle options, Promise promise) {
    if (isShowLyricView && lyricView != null) {
      promise.resolve(null);
      return;
    }
    isShowLyricView = true;
    if (options != null) lastShowOptions = options;
    if (lyricView == null) {
      lyricView = new LyricView(reactAppContext, lyricEvent, false);
      lyricView.setMaxLineNum(maxLineNum);
    }
    lyricView.setTransparentBackground(isTransparentBackground);
    try {
      Bundle opts = options != null ? options : new Bundle();
      opts.putDouble("maxLineNum", maxLineNum);
      opts.putBoolean("isSingleLine", false);
      lyricView.showLyricView(opts);
    } catch (Exception e) {
      isShowLyricView = false;
      promise.reject(e);
      Log.e("Lyric", "showDesktopLyric: " + e.getMessage());
      return;
    }
    isRunPlayer = true;
    promise.resolve(null);
  }

  public void hideDesktopLyric() {
    if (!isShowLyricView) return;
    isShowLyricView = false;
    if (lyricView != null) {
      lyricView.destroy();
      lyricView = null;
    }
    pausePlayer();
  }

  // ---------- 仪表盘歌词 ----------

  public void showClusterLyric(Bundle options, Promise promise) {
    if (isShowClusterLyricView && clusterLyricView != null) {
      promise.resolve(null);
      return;
    }
    isShowClusterLyricView = true;
    if (options != null) lastClusterShowOptions = options;
    if (clusterLyricView == null) {
      clusterLyricView = new LyricView(reactAppContext, lyricEvent, true);
      clusterLyricView.setMaxLineNum(clusterMaxLineNum);
    }
    clusterLyricView.setTransparentBackground(isClusterTransparentBackground);
    try {
      Bundle opts = options != null ? options : new Bundle();
      opts.putDouble("maxLineNum", clusterMaxLineNum);
      opts.putBoolean("isSingleLine", false);
      clusterLyricView.showLyricView(opts);
    } catch (Exception e) {
      isShowClusterLyricView = false;
      promise.reject(e);
      Log.e("Lyric", "showClusterLyric: " + e.getMessage());
      return;
    }
    isRunPlayer = true;
    promise.resolve(null);
  }

  public void hideClusterLyric() {
    if (!isShowClusterLyricView) return;
    isShowClusterLyricView = false;
    if (clusterLyricView != null) {
      clusterLyricView.destroy();
      clusterLyricView = null;
    }
    pausePlayer();
  }

  // ---------- 共享歌词数据 ----------

  private void refreshLyric() {
    if (!isRunPlayer) return;
    ArrayList<String> extendedLyrics = new ArrayList<>(2);
    if (isShowTranslation && !"".equals(translationText)) extendedLyrics.add(translationText);
    if (isShowRoma && !"".equals(romaLyricText)) extendedLyrics.add(romaLyricText);
    super.setLyric(lyricText, extendedLyrics);
  }

  public void setLyric(String lyric, String translation, String romaLyric) {
    lyricText = lyric;
    translationText = translation;
    romaLyricText = romaLyric;
    refreshLyric();
  }

  public void setLyricAndPlay(String lyric, String translation, String romaLyric, int curTimeMs) {
    lyricText = lyric;
    translationText = translation;
    romaLyricText = romaLyric;
    isRunPlayer = true;
    refreshLyric();
    play(curTimeMs);
  }

  @Override
  public void onSetLyric(List lines) {
    this.lines = lines;
    handleGetCurrentLyric(-1);
  }

  @Override
  public void onPlay(int lineNum) {
    handleGetCurrentLyric(lineNum);
  }

  public void pauseLyric() {
    pause();
    if (!isRunPlayer) return;
    handleGetCurrentLyric(-1);
  }

  public void toggleTranslation(boolean isShowTranslation) {
    this.isShowTranslation = isShowTranslation;
    refreshLyric();
  }

  public void toggleRoma(boolean isShowRoma) {
    this.isShowRoma = isShowRoma;
    refreshLyric();
  }

  // ---------- 主屏样式 ----------

  public void setTransparentBackground(boolean transparent) {
    this.isTransparentBackground = transparent;
    if (lyricView != null) lyricView.setTransparentBackground(transparent);
  }

  public void setBackgroundColor(String color) {
    if (lyricView != null) lyricView.setBackgroundColor(color);
  }

  public void lockLyric() {
    if (lyricView != null) lyricView.lockView();
  }

  public void unlockLyric() {
    if (lyricView != null) lyricView.unlockView();
  }

  public void setMaxLineNum(int maxLineNum) {
    this.maxLineNum = maxLineNum;
    if (lyricView != null) lyricView.setMaxLineNum(maxLineNum);
  }

  public void setWidth(int width) {
    if (lyricView != null) lyricView.setWidth(width);
  }

  public void setSingleLine(boolean singleLine) {
    if (lyricView != null) lyricView.setSingleLine(singleLine);
  }

  public void setShowToggleAnima(boolean showToggleAnima) {
    if (lyricView != null) lyricView.setShowToggleAnima(showToggleAnima);
  }

  public void setPlayedColor(String unplayColor, String playedColor, String shadowColor) {
    if (lyricView != null) lyricView.setColor(unplayColor, playedColor, shadowColor);
  }

  public void setAlpha(float alpha) {
    if (lyricView != null) lyricView.setAlpha(alpha);
  }

  public void setTextSize(float size) {
    if (lyricView != null) lyricView.setTextSize(size);
  }

  public void setLyricTextPosition(String positionX, String positionY) {
    if (lyricView != null) lyricView.setLyricTextPosition(positionX, positionY);
  }

  // ---------- 仪表盘独立样式 ----------

  public void setClusterTransparentBackground(boolean transparent) {
    this.isClusterTransparentBackground = transparent;
    if (clusterLyricView != null) clusterLyricView.setTransparentBackground(transparent);
  }

  public void setClusterBackgroundColor(String color) {
    if (clusterLyricView != null) clusterLyricView.setBackgroundColor(color);
  }

  public void setClusterLock(boolean isLock) {
    if (clusterLyricView != null) {
      if (isLock) clusterLyricView.lockView();
      else clusterLyricView.unlockView();
    }
  }

  public void setClusterMaxLineNum(int maxLineNum) {
    this.clusterMaxLineNum = maxLineNum;
    if (clusterLyricView != null) clusterLyricView.setMaxLineNum(maxLineNum);
  }

  public void setClusterWidth(int width) {
    if (clusterLyricView != null) clusterLyricView.setWidth(width);
  }

  public void setClusterPlayedColor(String unplayColor, String playedColor, String shadowColor) {
    if (clusterLyricView != null) clusterLyricView.setColor(unplayColor, playedColor, shadowColor);
  }

  public void setClusterAlpha(float alpha) {
    if (clusterLyricView != null) clusterLyricView.setAlpha(alpha);
  }

  public void setClusterTextSize(float size) {
    if (clusterLyricView != null) clusterLyricView.setTextSize(size);
  }

  public void setClusterLyricTextPosition(String positionX, String positionY) {
    if (clusterLyricView != null) clusterLyricView.setLyricTextPosition(positionX, positionY);
  }

  public void setClusterPosition(float xPercentage, float yPercentage) {
    if (clusterLyricView != null) clusterLyricView.setViewPosition(xPercentage, yPercentage);
  }
}
