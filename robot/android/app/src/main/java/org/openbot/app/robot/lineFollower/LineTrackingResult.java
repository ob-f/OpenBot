package org.openbot.app.robot.lineFollower;

/** One frame's tracking output. Immutable. */
public final class LineTrackingResult {
  public final boolean detected;
  public final boolean[] roiFound;
  /** Centroids in image pixels per ROI (0 = bottom); NaN when not found. */
  public final float[] centroidX;

  public final float[] centroidY;
  /** Line offset at the lowest found ROI, -100 (left) to 100 (right). */
  public final double positionPct;
  /** Line heading, -90 (left) to 90 (right); 0 = straight ahead. */
  public final double angleDeg;
  /** Upper minus lower segment angle; NaN with fewer than 3 ROIs. */
  public final double curveDeg;

  public final double confidence;
  public final long timestampMs;
  /** End of the followed line in image pixels; NaN when not traced. */
  public final float endX;

  public final float endY;
  /** Corner in image pixels; NaN when there is none. */
  public final float cornerX;

  public final float cornerY;
  /** Corner turn in degrees, + right; NaN when there is none. */
  public final double cornerTurnDeg;
  /** Corner height: 0 (top) to 1 (bottom). */
  public final double cornerRowPct;
  /** Side of the line end, -100 (left) to 100 (right); NaN if unknown. */
  public final double endPositionPct;

  public LineTrackingResult(
      boolean detected,
      boolean[] roiFound,
      float[] centroidX,
      float[] centroidY,
      double positionPct,
      double angleDeg,
      double curveDeg,
      double confidence,
      long timestampMs) {
    this(
        detected,
        roiFound,
        centroidX,
        centroidY,
        positionPct,
        angleDeg,
        curveDeg,
        confidence,
        timestampMs,
        Float.NaN,
        Float.NaN,
        Float.NaN,
        Float.NaN,
        Double.NaN,
        Double.NaN);
  }

  public LineTrackingResult(
      boolean detected,
      boolean[] roiFound,
      float[] centroidX,
      float[] centroidY,
      double positionPct,
      double angleDeg,
      double curveDeg,
      double confidence,
      long timestampMs,
      float endX,
      float endY,
      float cornerX,
      float cornerY,
      double cornerTurnDeg,
      double cornerRowPct) {
    this(
        detected,
        roiFound,
        centroidX,
        centroidY,
        positionPct,
        angleDeg,
        curveDeg,
        confidence,
        timestampMs,
        endX,
        endY,
        cornerX,
        cornerY,
        cornerTurnDeg,
        cornerRowPct,
        Double.NaN);
  }

  public LineTrackingResult(
      boolean detected,
      boolean[] roiFound,
      float[] centroidX,
      float[] centroidY,
      double positionPct,
      double angleDeg,
      double curveDeg,
      double confidence,
      long timestampMs,
      float endX,
      float endY,
      float cornerX,
      float cornerY,
      double cornerTurnDeg,
      double cornerRowPct,
      double endPositionPct) {
    this.endPositionPct = endPositionPct;
    this.detected = detected;
    this.roiFound = roiFound;
    this.centroidX = centroidX;
    this.centroidY = centroidY;
    this.positionPct = positionPct;
    this.angleDeg = angleDeg;
    this.curveDeg = curveDeg;
    this.confidence = confidence;
    this.timestampMs = timestampMs;
    this.endX = endX;
    this.endY = endY;
    this.cornerX = cornerX;
    this.cornerY = cornerY;
    this.cornerTurnDeg = cornerTurnDeg;
    this.cornerRowPct = cornerRowPct;
  }

  public boolean hasCorner() {
    return !Double.isNaN(cornerTurnDeg);
  }
}
