package cn.toside.music.mobile.lyric;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.TranslateAnimation;
import android.widget.TextSwitcher;
import android.widget.TextView;

import androidx.annotation.Nullable;

import java.util.ArrayList;

// https://github.com/Block-Network/StatusBarLyric/blob/main/app/src/main/java/statusbar/lyric/view/LyricSwitchView.kt
@SuppressLint({"ViewConstructor"})
public final class LyricSwitchView extends TextSwitcher {
  private final TextView textView;
  private final TextView textView2;
  private final ArrayList<TextView> viewArray;
  // private final boolean isSingleLine;
  private boolean isShowAnima;

  private boolean isSingleLine;

  public LyricSwitchView(Context context, boolean isSingleLine, boolean isShowAnima) {
    super(context);
    // this.isSingleLine = isSingleLine;
    this.isShowAnima = isShowAnima;
    this.isSingleLine = isSingleLine;

    if (isSingleLine) {
      viewArray = new ArrayList<>(2);
      textView = new LyricTextView(context);
      textView2 = new LyricTextView(context);
      viewArray.add(textView);
      viewArray.add(textView2);
//      for (TextView v : viewArray) {
//        v.setShadowLayer(0.1f, 0, 0, Color.BLACK);
//      }
    } else {
      viewArray = new ArrayList<>(2);
      textView = new TextView(context);
      textView2 = new TextView(context);
      viewArray.add(textView);
      viewArray.add(textView2);
      for (TextView v : viewArray) {
//        v.setShadowLayer(0.2f, 0, 0, Color.BLACK);
        // 不设 ellipsize：长句应以换行方式完整显示，而不是被省略号截断（显示不全）
        v.setEllipsize(null);
      }
    }
    setAnima();
    // TextSwitcher 默认给子视图 MATCH_PARENT 宽高，会把超出容器的文字裁掉（显示不全）。
    // 这里显式改为：宽度 MATCH_PARENT，高度 WRAP_CONTENT，让文字高度由内容决定。
    android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
      android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
      android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
    this.addView(textView, lp);
    this.addView(textView2, lp);
  }

  @Nullable
  public Animation inAnim(String str, float height) {
    AnimationSet animationSet = new AnimationSet(true);
    if (str == null) return null;

    TranslateAnimation translateAnimation;
    switch (str) {
      case "top":
        translateAnimation = new TranslateAnimation(0.0F, 0.0F, height, 0.0F);
        break;
      case "bottom":
        translateAnimation = new TranslateAnimation(0.0F, 0.0F, -height, 0.0F);
        break;
      case "left":
        translateAnimation = new TranslateAnimation(100.0F, 0.0F, 0.0F, 0.0F);
        break;
      case "right":
        translateAnimation = new TranslateAnimation(-100.0F, 0.0F, 0.0F, 0.0F);
        break;
      default: return null;
    }

    translateAnimation.setDuration(300L);
    AlphaAnimation alphaAnimation = new AlphaAnimation(0.0F, 1.0F);
    alphaAnimation.setDuration(300L);
    animationSet.addAnimation(translateAnimation);
    animationSet.addAnimation(alphaAnimation);
    return animationSet;
  }

  @Nullable
  public Animation outAnim(String str, float height) {
    AnimationSet animationSet = new AnimationSet(true);
    if (str == null) return null;

    TranslateAnimation translateAnimation;
    switch (str) {
      case "top":
        translateAnimation = new TranslateAnimation(0.0F, 0.0F, 0.0F, -height);
        break;
      case "bottom":
        translateAnimation = new TranslateAnimation(0.0F, 0.0F, 0.0F, height);
        break;
      case "left":
        translateAnimation = new TranslateAnimation(0.0F, -100.0F, 0.0F, 0.0F);
        break;
      case "right":
        translateAnimation = new TranslateAnimation(0.0F, 100.0F, 0.0F, 0.0F);
        break;
      default: return null;
    }
    translateAnimation.setDuration(300L);
    AlphaAnimation alphaAnimation = new AlphaAnimation(1.0F, 0.0F);
    alphaAnimation.setDuration(300L);
    animationSet.addAnimation(translateAnimation);
    animationSet.addAnimation(alphaAnimation);
    return animationSet;
  }

  private void setAnima() {
    if (textView == null) return;
    if (isShowAnima) {
      float size = textView.getTextSize();
      setInAnimation(inAnim("top", size));
      setOutAnimation(outAnim("top", size));
    } else {
      setInAnimation(null);
      setOutAnimation(null);
    }
  }

  public void setShowAnima(boolean showAnima) {
    isShowAnima = showAnima;
    setAnima();
  }

  public CharSequence getText() {
    View currentView = this.getCurrentView();
    return currentView == null ? "" : ((TextView)currentView).getText();
  }

  public TextPaint getPaint() {
    TextView v = (TextView)this.getCurrentView();
    if (v == null) return null;
    return v.getPaint();
  }

  /**
   * 获取用于测量文本的画笔。
   * getCurrentView() 在 TextSwitcher 动画切换期间可能返回空或处于中间状态的视图，
   * 这里固定取第一个 TextView 的画笔（两个 TextView 字号始终一致），测量结果更稳定。
   */
  public TextPaint getMeasurePaint() {
    for (TextView v : viewArray) {
      if (v != null) return v.getPaint();
    }
    return null;
  }

  /**
   * 精确测量承载指定文字的 TextView 渲染后的实际高度。
   *
   * 不能自己用 StaticLayout 估算：TextSwitcher.setText() 会把文字设置到
   * getNextView()（下一个视图）而非当前视图，两者排版状态可能不同；
   * 且估算时 padding、includeFontPadding、换行策略任一项对不上都会偏小，
   * 导致末行被裁（表现为「歌词显示不全」）。
   * 这里直接让真实持有该文字的 TextView 自行测量，结果与渲染完全一致。
   */
  public int measureRealHeight(CharSequence text, int totalWidth) {
    if (text == null || text.length() == 0) return 0;
    // 找到真正持有这段文字的 TextView
    TextView target = null;
    for (TextView v : viewArray) {
      if (v == null) continue;
      CharSequence t = v.getText();
      if (t != null && text.toString().contentEquals(t)) {
        target = v;
        break;
      }
    }
    if (target == null) target = viewArray.isEmpty() ? null : viewArray.get(0);
    if (target == null) return 0;
    try {
      int width = totalWidth > 0 ? totalWidth : target.getWidth();
      if (width <= 0) return 0;
      // 用 AT_MOST 高度让 TextView 按内容自然撑开，测出真实所需高度
      target.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
      int h = target.getMeasuredHeight();
      Log.d("Lyric", "measureRealHeight: h=" + h + " width=" + width
        + " targetText=" + target.getText() + " view0=" + viewArray.get(0).getText()
        + " view1=" + viewArray.get(1).getText());
      if (h > 0) return h;
    } catch (Exception e) {
      Log.e("Lyric", "measureRealHeight: " + e.getMessage());
    }
    return 0;
  }

  /**
   * 计算文本在给定宽度下渲染所需的实际高度（含 TextView 的上下内边距）。
   * 参数与 TextView 内部排版保持一致：
   * - 排版宽度 = 总宽 - 左右内边距（TextView 就是这么算的）
   * - includeFontPadding = true（TextView 默认开启，字体上下留白要算进去）
   * - breakStrategy = simple（与 TextView 默认一致）
   * 少算任何一项都会导致高度偏小、末行被裁掉，表现为「显示不全」。
   */
  public int calcTextHeight(CharSequence text, int totalWidth) {
    if (text == null || text.length() == 0) return 0;
    TextPaint paint = getMeasurePaint();
    if (paint == null) return 0;
    int paddingLeft = 0;
    int paddingRight = 0;
    int paddingTop = 0;
    int paddingBottom = 0;
    for (TextView v : viewArray) {
      if (v == null) continue;
      paddingLeft = v.getPaddingLeft();
      paddingRight = v.getPaddingRight();
      paddingTop = v.getPaddingTop();
      paddingBottom = v.getPaddingBottom();
      break;
    }
    int layoutWidth = totalWidth - paddingLeft - paddingRight;
    if (layoutWidth <= 0) return 0;
    try {
      android.text.StaticLayout sl = android.text.StaticLayout.Builder.obtain(text, 0, text.length(), paint, layoutWidth)
        .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(0f, 1f)
        .setIncludePad(true)
        .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE)
        .setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE)
        .build();
      return sl.getHeight() + paddingTop + paddingBottom;
    } catch (Exception e) {
      Log.e("Lyric", "calcTextHeight: " + e.getMessage());
      return 0;
    }
  }

  public void setWidth(int i) {
    // 多行模式下宽度交给布局参数（MATCH_PARENT）控制：
    // 若这里给内部 TextView 设固定宽度，其排版宽度会与实际容器宽度不一致，
    // 导致换行位置与实际渲染不同，高度算出来也会偏小。
    if (isSingleLine) {
      for (TextView v : viewArray) v.setWidth(i);
    }
  }

  public void setTextColor(int i) {
    for (TextView v : viewArray) v.setTextColor(i);
  }

  public void setShadowColor(int i) {
    // float radius;
    // if (isSingleLine) {
    //   radius = 1.2f;
    // } else {
    //   radius = 2f;
    // }
    // https://stackoverflow.com/a/28367917
    for (TextView v : viewArray) v.setShadowLayer(1.6f, 1.5f, 1.3f, i);
  }

  public void setSourceText(CharSequence str) {
    for (TextView v : viewArray) v.setText(str);
  }

  /**
   * 同步设置文本：两个 TextView 都写入同样的文字，不走 TextSwitcher 的切换动画。
   *
   * 原因：TextSwitcher.setText() 只把文字设到 getNextView()（下一个视图），
   * 旧文字仍留在当前视图上。若在此之后立刻测量窗口高度，测到的是
   * 「旧文字 + 新文字」混合状态的高度，或测到尚未换字的那个视图，
   * 导致窗口高度与实际渲染内容不一致（表现为多行时末行被裁）。
   */
  public void setTextSync(CharSequence str) {
    for (TextView v : viewArray) v.setText(str);
  }

  public void setLetterSpacings(float letterSpacing) {
    for (TextView v : viewArray) v.setLetterSpacing(letterSpacing);
  }

  public void setHeight(int i) {
    // 多行模式下不给内部 TextView 设固定高度：固定高度一旦与文字实际需要的高度
    // 有偏差，超出的部分就会被裁掉（表现为「歌词显示不全」）。
    // 高度改由外层窗口 layoutParams 控制，内部 TextView 用 WRAP_CONTENT 自适应。
    if (isSingleLine) {
      for (TextView v : viewArray) v.setHeight(i);
    }
  }

  public void setTypeface(Typeface typeface) {
    for (TextView v : viewArray) v.setTypeface(typeface);
  }

  public void setSingleLine(boolean bool) {
    for (TextView v : viewArray) v.setSingleLine(bool);
  }

  public void setMaxLines(int i) {
    for (TextView v : viewArray) v.setMaxLines(i);
  }

  public void setTextSize(float f) {
    for (TextView v : viewArray) v.setTextSize(f);
    setAnima();
  }

  public void setGravity(int i) {
    for (TextView v : viewArray) v.setGravity(i);
  }

}
