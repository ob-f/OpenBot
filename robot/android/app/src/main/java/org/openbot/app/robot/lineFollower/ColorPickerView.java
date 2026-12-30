package org.openbot.app.robot.lineFollower;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** Colour picker: saturation/brightness square above a hue bar. */
public class ColorPickerView extends View {
  public interface OnColorChangedListener {
    void onColorChanged(int color);
  }

  private static final int[] HUES = {
    0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000
  };

  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF square = new RectF();
  private final RectF bar = new RectF();
  private final float[] hsv = {60f, 1f, 1f};
  private final float density;
  // Shaders are built when the size or hue changes, not on every draw.
  private Shader saturationShader;
  private Shader brightnessShader;
  private Shader hueShader;
  private float shaderHue = -1;
  private boolean draggingBar;
  private OnColorChangedListener listener;

  public ColorPickerView(Context context, AttributeSet attrs) {
    super(context, attrs);
    density = getResources().getDisplayMetrics().density;
  }

  public ColorPickerView(Context context) {
    this(context, null);
  }

  public void setOnColorChangedListener(OnColorChangedListener listener) {
    this.listener = listener;
  }

  /** Moves the pickers to this colour without calling the listener. */
  public void setColor(int color) {
    float[] next = new float[3];
    Color.colorToHSV(color, next);
    // Grey has no hue, so keep the shown one.
    if (next[1] > 0 && next[2] > 0) hsv[0] = next[0];
    hsv[1] = next[1];
    hsv[2] = next[2];
    invalidate();
  }

  @Override
  protected void onMeasure(int widthSpec, int heightSpec) {
    int width = resolveSize(Math.round(240 * density), widthSpec);
    int height = Math.round(width * 0.55f + 40 * density);
    setMeasuredDimension(width, height);
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh) {
    square.set(0, 0, w, h - 40 * density);
    bar.set(0, h - 28 * density, w, h);
    brightnessShader =
        new LinearGradient(
            0, square.top, 0, square.bottom, 0x00000000, Color.BLACK, Shader.TileMode.CLAMP);
    hueShader = new LinearGradient(bar.left, 0, bar.right, 0, HUES, null, Shader.TileMode.CLAMP);
    shaderHue = -1;
  }

  @Override
  protected void onDraw(Canvas canvas) {
    if (hsv[0] != shaderHue) {
      shaderHue = hsv[0];
      int hue = Color.HSVToColor(new float[] {shaderHue, 1f, 1f});
      saturationShader =
          new LinearGradient(
              square.left, 0, square.right, 0, Color.WHITE, hue, Shader.TileMode.CLAMP);
    }
    paint.setShader(saturationShader);
    canvas.drawRect(square, paint);
    paint.setShader(brightnessShader);
    canvas.drawRect(square, paint);
    paint.setShader(hueShader);
    canvas.drawRect(bar, paint);
    paint.setShader(null);

    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(2 * density);
    float x = square.left + hsv[1] * square.width();
    float y = square.top + (1 - hsv[2]) * square.height();
    paint.setColor(Color.WHITE);
    canvas.drawCircle(x, y, 9 * density, paint);
    paint.setColor(Color.DKGRAY);
    canvas.drawCircle(x, y, 11 * density, paint);
    float hueX = bar.left + hsv[0] / 360f * bar.width();
    paint.setColor(Color.WHITE);
    canvas.drawRect(hueX - 3 * density, bar.top, hueX + 3 * density, bar.bottom, paint);
    paint.setColor(Color.DKGRAY);
    canvas.drawRect(hueX - 5 * density, bar.top, hueX + 5 * density, bar.bottom, paint);
    paint.setStyle(Paint.Style.FILL);
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        draggingBar = e.getY() >= square.bottom + 6 * density;
        getParent().requestDisallowInterceptTouchEvent(true);
        pick(e.getX(), e.getY());
        return true;
      case MotionEvent.ACTION_MOVE:
        pick(e.getX(), e.getY());
        return true;
      case MotionEvent.ACTION_UP:
        performClick();
        return true;
      default:
        return super.onTouchEvent(e);
    }
  }

  @Override
  public boolean performClick() {
    return super.performClick();
  }

  private void pick(float x, float y) {
    if (draggingBar) {
      hsv[0] = clamp((x - bar.left) / bar.width()) * 359.99f;
    } else {
      hsv[1] = clamp((x - square.left) / square.width());
      hsv[2] = 1 - clamp((y - square.top) / square.height());
    }
    invalidate();
    if (listener != null) listener.onColorChanged(Color.HSVToColor(hsv));
  }

  private static float clamp(float value) {
    return Math.max(0f, Math.min(1f, value));
  }
}
