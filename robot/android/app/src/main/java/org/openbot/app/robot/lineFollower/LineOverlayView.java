package org.openbot.app.robot.lineFollower;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import androidx.annotation.Nullable;

/** Draws the band, the picture centre, the line found (start to end) and the status. */
public class LineOverlayView extends View {
  private final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint centrePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint pathPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path line = new Path();
  private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint chipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

  private float[] path = new float[0];
  private PreviewMapper mapper;
  private int imageWidth;
  private int imageHeight;
  private String status = "";
  private int statusColor = Color.GRAY;

  public LineOverlayView(Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    float density = getResources().getDisplayMetrics().density;
    bandPaint.setStyle(Paint.Style.STROKE);
    bandPaint.setStrokeWidth(1.5f * density);
    bandPaint.setColor(Color.argb(200, 255, 255, 255));
    centrePaint.setStyle(Paint.Style.STROKE);
    centrePaint.setStrokeWidth(1.5f * density);
    centrePaint.setColor(Color.YELLOW);
    centrePaint.setPathEffect(new DashPathEffect(new float[] {8 * density, 6 * density}, 0));
    pointPaint.setColor(Color.GREEN);
    pathPaint.setStyle(Paint.Style.STROKE);
    pathPaint.setStrokeWidth(3 * density);
    pathPaint.setColor(Color.GREEN);
    textPaint.setColor(Color.WHITE);
    textPaint.setTextSize(14 * density);
    chipPaint.setStyle(Paint.Style.FILL);
  }

  /** Call on the UI thread; path holds x, y in image pixels, empty without a line. */
  public void update(
      float[] path,
      PreviewMapper mapper,
      int imageWidth,
      int imageHeight,
      String status,
      int statusColor) {
    this.path = path;
    this.mapper = mapper;
    this.imageWidth = imageWidth;
    this.imageHeight = imageHeight;
    this.status = status;
    this.statusColor = statusColor;
    invalidate();
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    if (mapper != null) {
      drawBand(canvas);
      drawPath(canvas);
    }
    drawStatus(canvas);
  }

  private void drawBand(Canvas canvas) {
    int top = LineDetector.bandTop(imageHeight);
    int bottom = LineDetector.bandBottom(imageHeight);
    float centre = (imageWidth - 1) / 2f;
    float[] a = mapper.imageToView(0, top);
    float[] b = mapper.imageToView(imageWidth - 1, bottom);
    canvas.drawRect(Math.min(a[0], b[0]), a[1], Math.max(a[0], b[0]), b[1], bandPaint);
    float[] c = mapper.imageToView(centre, top);
    canvas.drawLine(c[0], a[1], c[0], b[1], centrePaint);
  }

  // The robot steers by the big dot; small dots are the path, a ring marks its end.
  private void drawPath(Canvas canvas) {
    if (path.length == 0) return;
    float radius = 6 * getResources().getDisplayMetrics().density;
    float[] start = mapper.imageToView(path[0], path[1]);
    float[] end = start;
    line.reset();
    line.moveTo(start[0], start[1]);
    for (int i = 2; i < path.length; i += 2) {
      end = mapper.imageToView(path[i], path[i + 1]);
      line.lineTo(end[0], end[1]);
      canvas.drawCircle(end[0], end[1], radius / 2, pointPaint);
    }
    canvas.drawPath(line, pathPaint);
    canvas.drawCircle(start[0], start[1], radius, pointPaint);
    if (end != start) canvas.drawCircle(end[0], end[1], radius, pathPaint);
  }

  private void drawStatus(Canvas canvas) {
    if (status.isEmpty()) return;
    float density = getResources().getDisplayMetrics().density;
    float pad = 6 * density;
    float width = textPaint.measureText(status) + 2 * pad;
    float height = textPaint.getTextSize() + 2 * pad;
    chipPaint.setColor(statusColor);
    canvas.drawRoundRect(pad, pad, pad + width, pad + height, pad, pad, chipPaint);
    canvas.drawText(status, 2 * pad, pad + pad + textPaint.getTextSize() * 0.85f, textPaint);
  }
}
