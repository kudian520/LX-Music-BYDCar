package cn.toside.music.mobile.lyric;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Point;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.View;
import android.view.WindowManager;

import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.WritableMap;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import cn.toside.music.mobile.R;

public class LyricView extends Activity implements View.OnTouchListener {
  LyricSwitchView textView = null;
  WindowManager windowManager = null;
  WindowManager.LayoutParams layoutParams = null;
  final private ReactApplicationContext reactContext;
  final private LyricEvent lyricEvent;
  // 投到车机仪表盘：使用仪表屏的 DisplayContext / WindowManager 挂窗（与主屏桌面歌词互斥）
  private boolean isClusterLyric = false;
  private Context viewContext;
  private Display targetDisplay;

  // private int winWidth = 0;

  private float lastX; //上一次位置的X.Y坐标
  private float lastY;
  private float nowX;  //当前移动位置的X.Y坐标
  private float nowY;
  private float tranX; //悬浮窗移动位置的相对值
  private float tranY;
  private float prevViewPercentageX = 0;
  private float prevViewPercentageY = 0;
  private float widthPercentage = 1f;

  private float preY = 0;
  // private static boolean isVibrated = false;

  private boolean isLock = false;
  // 背景透明（与「锁定」解耦）：锁定时强制透明，未锁定时也可单独开启
  private boolean isTransparentBackground = false;
  // 背景颜色：默认与 res/drawable/rounded_corner.xml 的 #29000000 一致
  private String backgroundColor = "rgba(0, 0, 0, 0.16)";
  private boolean isSingleLine = false;
  private boolean isShowToggleAnima = false;
  private String unplayColor = "rgba(255, 255, 255, 1)";
  private String playedColor = "rgba(7, 197, 86, 1)";
  private String shadowColor = "rgba(0, 0, 0, 0.15)";
  // private String lastText = "LX Music ^-^";
  private String textX = "LEFT";
  private String textY = "TOP";
  private float alpha = 1f;
  private float textSize = 18f;
  private int maxWidth = 0;
  private int maxHeight = 0;

  private int maxLineNum = 5;
  // private float lineHeight = 1;
  private String currentLyric = "LX Music ^-^";
  // 实际渲染到悬浮窗上的完整文本（可能含多行与换行），用于计算窗口高度
  private String currentDisplayText = "";
  private ArrayList<String> currentExtendedLyrics = new ArrayList<>();

  private int mLastRotation;
  private OrientationEventListener orientationEventListener = null;

  final Handler fixViewPositionHandler;
  final Runnable fixViewPositionRunnable = this::updateViewPosition;

  LyricView(ReactApplicationContext reactContext, LyricEvent lyricEvent, boolean isClusterLyric) {
    this.reactContext = reactContext;
    this.lyricEvent = lyricEvent;
    this.isClusterLyric = isClusterLyric;
    fixViewPositionHandler = new Handler();
  }

  /**
   * 定位车机仪表盘 Display：海狮05 DMi 上为 shared_fission_bg_XDJAScreenProjection_0 / _1
   * （1280x480，state=ON）。与 MAXTRIQ 的 findProjectionDisplay 一致，优先名字命中的屏，
   * 取最后一个匹配（实测 #4 为当前可见的仪表屏层）；找不到再按 shared / _0 回退。
   */
  private Display findClusterDisplay() {
    DisplayManager dm = (DisplayManager) reactContext.getSystemService(Context.DISPLAY_SERVICE);
    if (dm == null) return null;
    Display[] displays = dm.getDisplays();
    Display result = null;
    for (Display d : displays) {
      if (d.getDisplayId() == Display.DEFAULT_DISPLAY || d.getState() != Display.STATE_ON) continue;
      String name = d.getName();
      if (name != null && name.toLowerCase().contains("xdjascreenprojection")) result = d;
    }
    if (result != null) return result;
    for (Display d : displays) {
      if (d.getDisplayId() == Display.DEFAULT_DISPLAY || d.getState() != Display.STATE_ON) continue;
      String name = d.getName();
      if (name != null && (name.toLowerCase().contains("shared") || name.toLowerCase().endsWith("_0"))) result = d;
    }
    return result;
  }

  /**
   * 按「投仪表盘」开关解析挂窗用的 Context / WindowManager / Display。
   * 仪表屏使用 createDisplayContext(display)，其 WindowManager 只作用于该屏，
   * 且用该 Context 创建 View 才能匹配仪表屏自身的 density（2.0，主屏为 1.5）。
   */
  private void resolveWindowManager() {
    if (isClusterLyric) {
      Display cluster = findClusterDisplay();
      if (cluster != null) {
        try {
          Context displayContext = reactContext.createDisplayContext(cluster);
          WindowManager wm = (WindowManager) displayContext.getSystemService(Context.WINDOW_SERVICE);
          if (wm != null) {
            viewContext = displayContext;
            targetDisplay = cluster;
            windowManager = wm;
            Log.d("Lyric", "仪表盘歌词挂窗 Display: id=" + cluster.getDisplayId() + " name=" + cluster.getName());
            return;
          }
        } catch (Throwable t) {
          Log.e("Lyric", "仪表盘 DisplayContext 创建失败: " + t);
        }
      }
      Log.e("Lyric", "未找到可用的仪表盘 Display，降级到主屏");
      isClusterLyric = false;
    }
    viewContext = reactContext;
    windowManager = (WindowManager) reactContext.getSystemService(Context.WINDOW_SERVICE);
    targetDisplay = windowManager == null ? null : windowManager.getDefaultDisplay();
  }

  private void listenOrientationEvent() {
    if (orientationEventListener == null) {
      orientationEventListener = new OrientationEventListener(reactContext, SensorManager.SENSOR_DELAY_NORMAL) {
        @Override
        public void onOrientationChanged(int orientation) {
          Display display = targetDisplay != null ? targetDisplay
            : (windowManager != null ? windowManager.getDefaultDisplay() : null);
          if (display == null) return;
          int rotation = display.getRotation();
          if(rotation != mLastRotation){
            //rotation changed
            // if (rotation == Surface.ROTATION_90){} // check rotations here
            // if (rotation == Surface.ROTATION_270){} //
            // Log.d("Lyric", "rotation: " + rotation);
            fixViewPositionHandler.postDelayed(fixViewPositionRunnable, 300);
          }
          mLastRotation = rotation;
        }
      };
    }
    // Log.d("Lyric", "orientationEventListener: " + orientationEventListener.canDetectOrientation());
    if (orientationEventListener.canDetectOrientation()) {
      orientationEventListener.enable();
    }
  }
  private void removeOrientationEvent() {
    if (orientationEventListener == null) return;
    orientationEventListener.disable();
    // orientationEventListener = null;
  }

  private int getLayoutParamsFlags() {
    int flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
      WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL |
      WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN |
      WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;

    if (isLock) {
      flag = flag | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
    }

    return flag;
  }

  /**
   * update screen width and height
   * @return has updated
   */
  private boolean updateWH() {
    Display display = targetDisplay != null ? targetDisplay
      : (windowManager != null ? windowManager.getDefaultDisplay() : null);
    if (display == null) return false;
    Point size = new Point();
    display.getRealSize(size);
    if (maxWidth == size.x && maxHeight == size.y) return false;
    maxWidth = size.x;
    maxHeight = size.y;
    return true;
  }

  /**
   * 精确计算文本渲染后的实际高度（含长句自动换行）。
   * 不能用 measure()：LyricSwitchView 继承 TextSwitcher，其内部 TextView 被强制为
   * MATCH_PARENT 高度，测容器得到的值与文本实际所需高度不一致，
   * 导致悬浮窗高度（也就是圆角背景）不随歌词行数变化。
   */
  private int calcTextHeight(String text) {
    if (text == null || text.isEmpty()) return 0;
    int width = (layoutParams != null && layoutParams.width > 0) ? layoutParams.width : maxWidth;
    if (textView instanceof LyricSwitchView) {
      // 优先用真实 TextView 自行测量的结果（与渲染完全一致）
      int real = ((LyricSwitchView) textView).measureRealHeight(text, width);
      if (real > 0) return real;
      // 测量失败再退回估算
      return ((LyricSwitchView) textView).calcTextHeight(text, width);
    }
    try {
      android.text.TextPaint paint = textView.getPaint();
      if (paint == null) return 0;
      android.text.StaticLayout sl = android.text.StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
        .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(0f, 1f)
        .setIncludePad(true)
        .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE)
        .setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE)
        .build();
      return sl.getHeight();
    } catch (Exception e) {
      Log.e("Lyric", "calcTextHeight: " + e.getMessage());
      return 0;
    }
  }

  private void setLayoutParamsHeight() {
    if (textView == null) return;
    int height = calcTextHeight(currentDisplayText);
    if (height <= 0) {
      // 兜底：用单行字体高估算
      android.text.TextPaint paint = textView instanceof LyricSwitchView
        ? ((LyricSwitchView) textView).getMeasurePaint()
        : textView.getPaint();
      int fontHeight = paint != null ? paint.getFontMetricsInt(null) : 0;
      height = fontHeight * Math.max(1, maxLineNum);
    }
    // 留一点余量：测量值与实际渲染可能有 1~2px 舍入差，
    // 差一点点就会让末行贴着容器边缘被裁掉。
    height += 6;
    if (height > maxHeight - 100) height = maxHeight - 100;
    if (layoutParams == null) return;
    layoutParams.height = height;
    Log.d("Lyric", "setLayoutParamsHeight: " + height + " maxLineNum: " + maxLineNum
      + " text: " + (currentDisplayText == null ? "" : currentDisplayText.replace('\n', '|')));
  }

  // position 传负数（默认 -1）表示「窗口居中」，此时忽略百分比，按窗口实际尺寸算居中坐标。
  // 用窗口真实宽高而非固定百分比，可保证任意分辨率/窗口宽度/行数下都精确居中。
  private boolean isCenterX() { return prevViewPercentageX < 0; }
  private boolean isCenterY() { return prevViewPercentageY < 0; }

  private void fixViewPosition() {
    int maxX = Math.max(0, maxWidth - layoutParams.width);
    // 仪表盘默认放左上角（实测不遮挡车速/导航/挡位），用户可在仪表屏上拖动微调；
    // 主屏仍沿用原有居中/百分比逻辑，互不影响。
    boolean clusterDefault = isClusterLyric && isCenterX() && isCenterY();
    int x = clusterDefault ? Math.min(24, maxX)
      : (isCenterX() ? maxX / 2 : (int)(maxWidth * prevViewPercentageX));
    if (x < 0) x = 0;
    else if (x > maxX) x = maxX;
    if (layoutParams.x != x) layoutParams.x = x;

    setLayoutParamsHeight();

    int maxY = Math.max(0, maxHeight - layoutParams.height);
    int y = clusterDefault ? Math.min(24, maxY)
      : (isCenterY() ? maxY / 2 : (int)(maxHeight * prevViewPercentageY));
    if (y < 0) y = 0;
    else if (y > maxY) y = maxY;
    if (layoutParams.y != y) layoutParams.y = y;
  }

  private void updateViewPosition() {
    if (!updateWH()) return;

    int width = (int)(maxWidth * widthPercentage);
    if (layoutParams.width != width) {
      layoutParams.width = width;
      if (textView != null) textView.setWidth(width);
    }

    fixViewPosition();
    // Log.d("Lyric", "widthPercentage: " + widthPercentage + "  prevViewPercentageX: " + prevViewPercentageX);
    // Log.d("Lyric", "prevViewPercentageY: " + prevViewPercentageY + "  layoutParams.x: " + layoutParams.x);
    // Log.d("Lyric", "layoutParams.y: " + layoutParams.y + "  layoutParams.width: " + layoutParams.width);

    windowManager.updateViewLayout(textView, layoutParams);
  }

  public void sendPositionEvent(float x, float y) {
    WritableMap params = Arguments.createMap();
    params.putDouble("x", x);
    params.putDouble("y", y);
    lyricEvent.sendEvent(isClusterLyric ? lyricEvent.CLUSTER_SET_VIEW_POSITION : lyricEvent.SET_VIEW_POSITION, params);
  }

//  public void permission(){
//    if (Build.VERSION.SDK_INT >= 23) {
//      if(!Settings.canDrawOverlays(this)) {
//        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
//        startActivity(intent);
//        return;
//      } else {
//        //Android6.0以上
//        if (mFloatView!=null && mFloatView.isShow()==false) {
//          mFloatView.show();
//        }
//      }
//    } else {
//      //Android6.0以下，不用动态声明权限
//      if (mFloatView!=null && mFloatView.isShow()==false) {
//        mFloatView.show();
//      }
//    }
//  }
// boolean isLock, String themeColor, float alpha, int lyricViewX, int lyricViewY, String textX, String textY
  public void showLyricView(Bundle options) {
    isLock = options.getBoolean("isLock", isLock);
    isTransparentBackground = options.getBoolean("isTransparentBackground", isTransparentBackground);
    backgroundColor = options.getString("backgroundColor", backgroundColor);
    isSingleLine = options.getBoolean("isSingleLine", isSingleLine);
    isShowToggleAnima = options.getBoolean("isShowToggleAnima", isShowToggleAnima);
    unplayColor = options.getString("unplayColor", unplayColor);
    playedColor = options.getString("playedColor", playedColor);
    shadowColor = options.getString("shadowColor", shadowColor);
    prevViewPercentageX = (float) options.getDouble("lyricViewX", 0f) / 100f;
    prevViewPercentageY = (float) options.getDouble("lyricViewY", 0f) / 100f;
    textX = options.getString("textX", textX);
    textY = options.getString("textY", textY);
    alpha = (float) options.getDouble("alpha", alpha);
    textSize = (float) options.getDouble("textSize", textSize);
    // 仪表盘字号由独立设置项控制，不再对传入值做固定缩放
    widthPercentage = (float) options.getDouble("width", 100) / 100f;
    maxLineNum = (int) options.getDouble("maxLineNum", maxLineNum);
    handleShowLyric();
    listenOrientationEvent();
  }
  public void showLyricView() {
    try {
      handleShowLyric();
    } catch (Exception e) {
      Log.e("Lyric", e.getMessage());
      return;
    }
    listenOrientationEvent();
  }
  public static int parseColor(String input) {
    try {
      if (input.startsWith("#")) return Color.parseColor(input);
      Pattern c = Pattern.compile("rgba? *\\( *(\\d+), *(\\d+), *(\\d+)(?:, *([\\d.]+))? *\\)");
      Matcher m = c.matcher(input);
      if (m.matches()) {
        int red = Integer.parseInt(m.group(1));
        int green = Integer.parseInt(m.group(2));
        int blue = Integer.parseInt(m.group(3));
        float a = 1;
        if (m.group(4) != null) a = Float.parseFloat(m.group(4));
        return Color.argb((int) (a * 255), red, green, blue);
      }
    } catch (Throwable ignored) {
    }
    return Color.parseColor("#000000");
  }

  /**
   * 把颜色淡化为半透明版本（alpha 按比例缩小到 40%）。
   * 用于多行歌词中「后面的行」，与当前行（原色）在视觉上区分开。
   */
  private static int dimColor(int color) {
    int a = Color.alpha(color);
    int r = Color.red(color);
    int g = Color.green(color);
    int b = Color.blue(color);
    return Color.argb((int) (a * 0.4f), r, g, b);
  }

  private void createTextView() {
    Context ctx = viewContext != null ? viewContext : reactContext;
    textView = new LyricSwitchView(ctx, isSingleLine, isShowToggleAnima);
    textView.setText("");
    textView.setText(currentLyric);
    // 同步实际渲染文本，保证建窗时首次计算的高度准确
    currentDisplayText = currentLyric;

    textView.setTextColor(parseColor(playedColor));
    textView.setShadowColor(parseColor(shadowColor));
    textView.setAlpha(alpha);
    textView.setTextSize(textSize);
    // Log.d("Lyric", "alpha: " + alpha + " text size: " + textSize);

    //监听 OnTouch 事件 为了实现"移动歌词"功能
    textView.setOnTouchListener(this);

    int textPositionX;
    int textPositionY;
    switch (textX) {
      case "CENTER":
        textPositionX = Gravity.CENTER;
        break;
      case "RIGHT":
        textPositionX = Gravity.END;
        break;
      case "Left":
      default:
        textPositionX = Gravity.START;
        break;
    }
    switch (textY) {
      case "CENTER":
        textPositionY = Gravity.CENTER;
        break;
      case "BOTTOM":
        textPositionY = Gravity.BOTTOM;
        break;
      case "TOP":
      default:
        textPositionY = Gravity.TOP;
        break;
    }
    textView.setGravity(textPositionX | textPositionY);

    if (!isSingleLine) {
      // 不限制最大行数：长句会自动换行，由 setLayoutParamsHeight() 按实测高度自适应，
      // 若这里用 setMaxLines 限制，换行后的超出部分会被裁掉，表现为「显示不全」。
      textView.setMaxLines(Integer.MAX_VALUE);
    }
  }
  private void handleShowLyric() {
    if (windowManager == null) {
      resolveWindowManager();
      //设置TextView的属性
      layoutParams = new WindowManager.LayoutParams();
    }

    // 注意，悬浮窗只有一个，而当打开应用的时候才会产生悬浮窗，所以要判断悬浮窗是否已经存在，
    if (textView != null) {
      try {
        windowManager.removeView(textView);
      } catch (Exception e) {
        Log.e("Lyric", "remove old lyric view: " + e.getMessage());
      }
    }

    // 使用Application context
    // 创建UI控件，避免Activity销毁导致上下文出现问题,因为现在的悬浮窗是系统级别的，不依赖与Activity存在
    //创建自定义的TextView
    createTextView();

    // layoutParams.type = WindowManager.LayoutParams.TYPE_SYSTEM_ALERT | WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY;
    // layoutParams.type = WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY;
    layoutParams.type = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ?
      WindowManager.LayoutParams.TYPE_SYSTEM_ALERT :
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;

    // layoutParams.flags = isLock
    //  ? WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    //  : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
    layoutParams.flags = getLayoutParamsFlags();
    applyBackground();

    // TYPE_SYSTEM_ALERT  系统提示,它总是出现在应用程序窗口之上
    // TYPE_SYSTEM_OVERLAY   系统顶层窗口。显示在其他一切内容之上。此窗口不能获得输入焦点，否则影响锁屏
    // FLAG_NOT_FOCUSABLE 悬浮窗口较小时，后面的应用图标由不可长按变为可长按,不设置这个flag的话，home页的划屏会有问题
    // FLAG_NOT_TOUCH_MODAL不阻塞事件传递到后面的窗口
    layoutParams.gravity = Gravity.TOP | Gravity.START;  //显示在屏幕上中部

    updateWH();

    //悬浮窗的宽高
    // layoutParams.width = WindowManager.LayoutParams.WRAP_CONTENT;
    // layoutParams.height = WindowManager.LayoutParams.WRAP_CONTENT;
    // layoutParams.width= DisplayUtil.dp2px(mContext,55);
    // layoutParams.height= DisplayUtil.dp2px(mContext,55);
    layoutParams.width = (int)(maxWidth * widthPercentage);
    textView.setWidth(layoutParams.width);
    setLayoutParamsHeight();

    //显示位置与指定位置的相对位置差
    layoutParams.x = (int)(maxWidth * prevViewPercentageX);
    layoutParams.y = (int)(maxHeight * prevViewPercentageY);

    fixViewPosition();

    //设置透明
    layoutParams.format = PixelFormat.TRANSPARENT;

    //添加到window中
    // 注意：仪表盘窗口失败绝不降级挂到主屏，否则会顶掉主屏桌面歌词，
    // 破坏「两个开关各管各的」语义。
    try {
      windowManager.addView(textView, layoutParams);
    } catch (Throwable t) {
      Log.e("Lyric", (isClusterLyric ? "仪表盘" : "主屏") + "歌词挂窗失败: " + t);
      throw t;
    }
  }

  public void setLyric(String text, ArrayList<String> extendedLyrics) {
    if (text.equals("") && text.equals(currentLyric) && extendedLyrics.size() == 0) return;
    currentLyric = text;
    currentExtendedLyrics = extendedLyrics;
    if (textView == null) return;
    CharSequence display = text;
    if (extendedLyrics.size() > 0 && maxLineNum > 1 && !isSingleLine) {
      // 附加行最多补 maxLineNum - 1 行（加上当前行共 maxLineNum 行）
      int num = maxLineNum - 1;
      StringBuilder textBuilder = new StringBuilder(text);
      for (String lrc : extendedLyrics) {
        textBuilder.append("\n").append(lrc);
        if (--num < 1) break;
      }
      // 当前行保持原色（TextView 的 playedColor），
      // 后面的行用 playedColor 的半透明淡化版，视觉上区分「当前正在唱的」与「接下来要唱的」。
      String plain = textBuilder.toString();
      SpannableString spanText = new SpannableString(plain);
      int spanStart = text.length() + 1; // 跳过当前行 + 分隔的 \n
      if (spanStart < plain.length()) {
        spanText.setSpan(new ForegroundColorSpan(dimColor(parseColor(playedColor))),
          spanStart, plain.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      }
      display = spanText;
      text = plain;
    }
    if (textView == null) return;
    // 记录实际渲染文本
    currentDisplayText = text;
    // 先切换文字（同步写入两个 TextView，保证测量与渲染一致），再按新文本调整窗口尺寸。
    // updateViewLayout 是异步生效的，故随后 post 一帧再同步一次，
    // 确保「新文字出现」与「窗口已是新高度」之间没有时间差，
    // 否则那一瞬间会表现为「多行时最后几行被裁掉」。
    if (textView instanceof LyricSwitchView) {
      ((LyricSwitchView) textView).setTextSync(display);
    } else {
      textView.setText(display);
    }
    setLayoutParamsHeight();
    applyLayoutParams();
    textView.post(() -> {
      if (textView == null) return;
      setLayoutParamsHeight();
      applyLayoutParams();
    });
  }

  private void applyLayoutParams() {
    if (windowManager == null || layoutParams == null || textView == null) return;
    try {
      windowManager.updateViewLayout(textView, layoutParams);
    } catch (Exception e) {
      Log.e("Lyric", "updateViewLayout: " + e.getMessage());
    }
  }

  public void setMaxLineNum(int maxLineNum) {
    this.maxLineNum = maxLineNum;
    if (textView == null) return;
    if (!isSingleLine) textView.setMaxLines(Integer.MAX_VALUE);
    // 先按新的行数重绘当前歌词：setLyric 内部会用新文本重算窗口高度并更新布局，
    // 若先用旧文本算高度，顺序颠倒会导致背景尺寸不对。
    if (!isSingleLine && !currentLyric.equals("")) {
      setLyric(currentLyric, currentExtendedLyrics);
    } else {
      setLayoutParamsHeight();
    }

    int maxY = maxHeight - layoutParams.height;
    int y = isCenterY() ? maxY / 2 : layoutParams.y;
    if (y < 0) y = 0;
    else if (y > maxY) y = maxY;
    if (layoutParams.y != y) layoutParams.y = y;

    applyLayoutParams();
    // 滑块调整后同步一次最终尺寸，避免行数与窗口高度不一致
    textView.post(() -> {
      if (textView == null) return;
      setLayoutParamsHeight();
      applyLayoutParams();
    });
  }

  /**
   * 按屏宽/屏高百分比设置窗口位置（设置页滑块调用），立即生效。
   */
  public void setViewPosition(float xPercentage, float yPercentage) {
    prevViewPercentageX = xPercentage / 100f;
    prevViewPercentageY = yPercentage / 100f;
    if (windowManager == null || layoutParams == null || textView == null) return;
    fixViewPosition();
    applyLayoutParams();
  }

  public void setWidth(int width) {
    widthPercentage = width / 100f;
    if (textView == null || layoutParams == null) return;
    layoutParams.width = (int)(maxWidth * widthPercentage);
    textView.setWidth(layoutParams.width);

    int maxX = maxWidth - layoutParams.width;
    int x = isCenterX() ? maxX / 2 : layoutParams.x;
    if (x < 0) x = 0;
    else if (x > maxX) x = maxX;
    if (layoutParams.x != x) layoutParams.x = x;

    windowManager.updateViewLayout(textView, layoutParams);
  }

  @Override
  public boolean onTouch(View v, MotionEvent event) {
    int maxX = maxWidth - layoutParams.width;
    int maxY = maxHeight - layoutParams.height;

    switch (event.getAction()){
      case MotionEvent.ACTION_DOWN:
        // 获取按下时的X，Y坐标
        lastX = event.getRawX();
        lastY = event.getRawY();

        preY = lastY;
        break;
      case MotionEvent.ACTION_MOVE:
        // 获取移动时的X，Y坐标
        nowX = event.getRawX();
        nowY = event.getRawY();
        if (preY == 0){
          preY = nowY;
        }
        // 计算XY坐标偏移量
        tranX = nowX - lastX;
        tranY = nowY - lastY;

        int x = layoutParams.x + (int)tranX;
        if (x < 0) x = 0;
        else if (x > maxX) x = maxX;
        int y = layoutParams.y + (int)tranY;
        if (y < 0) y = 0;
        else if (y > maxY) y = maxY;

        // 移动悬浮窗
        layoutParams.x = x;
        layoutParams.y = y;
        //更新悬浮窗位置
        windowManager.updateViewLayout(textView, layoutParams);
        //记录当前坐标作为下一次计算的上一次移动的位置坐标
        lastX = nowX;
        lastY = nowY;
        break;
      case MotionEvent.ACTION_UP:
        // float dy = nowY - preY;
        // Log.d("Lyric","dy: " + dy);
        // if (isVibrated){
        //   if (dy > 10){
        //     //down
        //     actions(AppHolder.actions[3]);
        //   }else if (dy<-10){
        //     //up
        //     actions(AppHolder.actions[4]);
        //   }else {
        //     //longClick
        //     actions(AppHolder.actions[2]);
        //   }
        //   isVibrated =false;
        // }
        //根据移动的位置来判断
        // dy = 0;
        tranY = 0;
        if (maxWidth <= 0 || maxHeight <= 0) break;
        float percentageX = (float)layoutParams.x / (float) maxWidth * 100f;
        float percentageY = (float)layoutParams.y / (float) maxHeight * 100f;
        if (percentageX != prevViewPercentageX || percentageY != prevViewPercentageY) {
          prevViewPercentageX = percentageX / 100f;
          prevViewPercentageY = percentageY / 100f;
          // 主屏/仪表盘各自发自己的事件，分别写入独立的位置设置项
          sendPositionEvent(percentageX, percentageY);
        }
        break;
    }
    return true;
  }

  public void lockView() {
    isLock = true;
    if (windowManager == null || textView == null) return;
    layoutParams.flags = getLayoutParamsFlags();
    applyBackground();
    windowManager.updateViewLayout(textView, layoutParams);
  }

  public void unlockView() {
    isLock = false;
    if (windowManager == null || textView == null) return;
    layoutParams.flags = getLayoutParamsFlags();
    applyBackground();
    windowManager.updateViewLayout(textView, layoutParams);
  }

  /**
   * 单独开关背景透明（不锁定时也能让歌词背景透明）。
   */
  public void setTransparentBackground(boolean transparent) {
    isTransparentBackground = transparent;
    if (windowManager == null || textView == null) return;
    applyBackground();
    windowManager.updateViewLayout(textView, layoutParams);
  }

  /**
   * 应用背景样式：锁定或开启背景透明（或颜色设为 transparent）时用透明背景，
   * 否则用「圆角 + 自定义背景颜色」。
   */
  private void applyBackground() {
    if (textView == null) return;
    if (isLock || isTransparentBackground || "transparent".equals(backgroundColor)) {
      textView.setBackgroundColor(Color.TRANSPARENT);

      // 修复 Android 12 的穿透点击问题
      if (Build.VERSION.SDK_INT > Build.VERSION_CODES.R) {
        layoutParams.alpha = 0.8f;
      }
    } else {
      Context ctx = viewContext != null ? viewContext : reactContext;
      float density = ctx.getResources().getDisplayMetrics().density;
      GradientDrawable drawable = new GradientDrawable();
      drawable.setShape(GradientDrawable.RECTANGLE);
      drawable.setCornerRadius(2f * density);
      drawable.setColor(parseColor(backgroundColor));
      textView.setBackground(drawable);

      if (Build.VERSION.SDK_INT > Build.VERSION_CODES.R) {
        layoutParams.alpha = 1.0f;
      }
    }
  }

  /**
   * 单独设置背景颜色（支持 #RRGGBB / #AARRGGBB / rgba(r,g,b,a) / transparent）。
   */
  public void setBackgroundColor(String color) {
    if (color == null) return;
    this.backgroundColor = color;
    if (windowManager == null || textView == null) return;
    applyBackground();
    windowManager.updateViewLayout(textView, layoutParams);
  }

  public void setColor(String unplayColor, String playedColor, String shadowColor) {
    this.unplayColor = unplayColor;
    this.playedColor = playedColor;
    this.shadowColor = shadowColor;
    if (textView == null) return;
    textView.setTextColor(parseColor(playedColor));
    textView.setShadowColor(parseColor(shadowColor));
    // 多行模式下附加行的淡化色取自 playedColor，颜色变了要按新颜色重绘当前歌词，
    // 否则附加行仍沿用旧的淡化色。
    if (!isSingleLine && maxLineNum > 1 && !currentLyric.equals("")
      && currentExtendedLyrics != null && currentExtendedLyrics.size() > 0) {
      setLyric(currentLyric, currentExtendedLyrics);
    }
    // windowManager.updateViewLayout(textView, layoutParams);
  }

  public void setLyricTextPosition(String textX, String textY) {
    this.textX = textX;
    this.textY = textY;
    if (windowManager == null || textView == null) return;
    int textPositionX;
    int textPositionY;
    // Log.d("Lyric", "textX: " + textX + "  textY: " + textY);
    switch (textX) {
      case "CENTER":
        textPositionX = Gravity.CENTER_HORIZONTAL;
        break;
      case "RIGHT":
        textPositionX = Gravity.END;
        break;
      case "LEFT":
      default:
        textPositionX = Gravity.START;
        break;
    }
    switch (textY) {
      case "CENTER":
        textPositionY = Gravity.CENTER_VERTICAL;
        break;
      case "BOTTOM":
        textPositionY = Gravity.BOTTOM;
        break;
      case "TOP":
      default:
        textPositionY = Gravity.TOP;
        break;
    }
    textView.setGravity(textPositionX | textPositionY);
    windowManager.updateViewLayout(textView, layoutParams);
  }

  public void setAlpha(float alpha) {
    this.alpha = alpha;
    if (textView == null) return;
    textView.setAlpha(alpha);
  }

  public void setSingleLine(boolean isSingleLine) {
    this.isSingleLine = isSingleLine;
    if (textView == null) return;
    windowManager.removeView(textView);
    createTextView();
    textView.setWidth(layoutParams.width);
    textView.setHeight(layoutParams.height);
    windowManager.addView(textView, layoutParams);

    if (isLock) lockView();
    else unlockView();

    setLyric(currentLyric, currentExtendedLyrics);
  }

  public void setShowToggleAnima(boolean showToggleAnima) {
    isShowToggleAnima = showToggleAnima;
    if (textView == null) return;
    textView.setShowAnima(showToggleAnima);
  }

  public void setTextSize(float size) {
    this.textSize = size;
    if (windowManager == null || textView == null) return;
    textView.setTextSize(size);
    setLayoutParamsHeight();
    windowManager.updateViewLayout(textView, layoutParams);
  }

  public void destroyView() {
    if (textView == null || windowManager == null) return;
    windowManager.removeView(textView);
    textView = null;
    removeOrientationEvent();
  }

  public void destroy() {
    destroyView();
    windowManager = null;
    layoutParams = null;
  }
}
