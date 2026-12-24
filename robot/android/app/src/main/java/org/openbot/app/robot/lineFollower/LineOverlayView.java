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

/** Draws ROIs, image centre, the followed line (start to end), corner and status. */
public class LineOverlayView extends View {
  private final Paint roiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint centrePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint pathPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint chipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint endPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path path = new Path();

  private LineTrackingResult result;
  private PreviewMapper mapper;
  private int[] roiTop;
  private int[] roiBottom;
  private int imageWidth;
  private String status = "";
  private int statusColor = Color.GRAY;

  public LineOverlayView(Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    float density = getResources().getDisplayMetrics().density;
    roiPaint.setStyle(Paint.Style.STROKE);
    roiPaint.setStrokeWidth(1.5f * density);
    roiPaint.setColor(Color.argb(200, 255, 255, 255));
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
    endPaint.setStyle(Paint.Style.STROKE);
    endPaint.setStrokeWidth(3 * density);
    endPaint.setColor(Color.GREEN);
    cornerPaint.setColor(Color.rgb(255, 140, 0));
  }

  /** Call on the UI thread. */
  public void update(
      LineTrackingResult result,
      PreviewMapper mapper,
      int imageWidth,
      int[] roiTop,
      int[] roiBottom,
      String status,
      int statusColor) {
    this.result = result;
    this.mapper = mapper;
    this.imageWidth = imageWidth;
    this.roiTop = roiTop;
    this.roiBottom = roiBottom;
    this.status = status;
    this.statusColor = statusColor;
    invalidate();
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    if (mapper != null && roiTop != null) {
      for (int i = 0; i < roiTop.length; i++) {
        float[] a = mapper.imageToView(0, roiTop[i]);
        float[] b = mapper.imageToView(imageWidth - 1, roiBottom[i]);
        canvas.drawRect(Math.min(a[0], b[0]), a[1], Math.max(a[0], b[0]), b[1], roiPaint);
      }
      float[] top = mapper.imageToView((imageWidth - 1) / 2f, roiTop[roiTop.length - 1]);
      float[] bottom = mapper.imageToView((imageWidth - 1) / 2f, roiBottom[0]);
      canvas.drawLine(top[0], top[1], bottom[0], bottom[1], centrePaint);
      drawLine(canvas);
    }
    drawStatus(canvas);
  }

  private void drawLine(Canvas canvas) {
    if (result == null || !result.detected) return;
    float radius = 6 * getResources().getDisplayMetrics().density;
    path.reset();
    boolean started = false;
    for (int i = 0; i < result.centroidX.length; i++) {
      if (!result.roiFound[i]) continue;
      float[] p = mapper.imageToView(result.centroidX[i], result.centroidY[i]);
      canvas.drawCircle(p[0], p[1], radius, pointPaint);
      if (started) path.lineTo(p[0], p[1]);
      else path.moveTo(p[0], p[1]);
      started = true;
    }
    // The line goes on to its end point (ring); a corner shows as an orange dot.
    if (started && !Float.isNaN(result.endX)) {
      float[] corner = null;
      if (result.hasCorner()) {
        corner = mapper.imageToView(result.cornerX, result.cornerY);
        path.lineTo(corner[0], corner[1]);
      }
      float[] end = mapper.imageToView(result.endX, result.endY);
      path.lineTo(end[0], end[1]);
      canvas.drawCircle(end[0], end[1], radius, endPaint);
      if (corner != null) canvas.drawCircle(corner[0], corner[1], radius * 1.3f, cornerPaint);
    }
    canvas.drawPath(path, pathPaint);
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
