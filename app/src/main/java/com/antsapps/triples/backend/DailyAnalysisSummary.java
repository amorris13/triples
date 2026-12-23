package com.antsapps.triples.backend;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable aggregate summary of Daily puzzle discovery order and solve times. */
public class DailyAnalysisSummary {

  public static class OrderTimeBucket {
    public final int count;
    public final double avgOrderPercent;
    public final long avgDurationMs;
    public final int lastFoundCount;

    public OrderTimeBucket(
        int count, double avgOrderPercent, long avgDurationMs, int lastFoundCount) {
      this.count = count;
      this.avgOrderPercent = avgOrderPercent;
      this.avgDurationMs = avgDurationMs;
      this.lastFoundCount = lastFoundCount;
    }

    /** Fraction of triples of this bucket that were found last. */
    public double getLastFoundPercent() {
      return count > 0 ? (lastFoundCount * 100.0) / count : 0.0;
    }

    /** Fraction of analyzed puzzles where this bucket contained the final triple found. */
    public double getShareOfPuzzlesLastPercent(int totalPuzzles) {
      return totalPuzzles > 0 ? (lastFoundCount * 100.0) / totalPuzzles : 0.0;
    }
  }

  public static class RemainingBucket {
    /** 1 = "1 left", 2 = "2 left", 3 = "3 left", 4 = "4+ left". */
    public final int remainingKey;

    public final int count;
    public final long avgDurationMs;

    public RemainingBucket(int remainingKey, int count, long avgDurationMs) {
      this.remainingKey = remainingKey;
      this.count = count;
      this.avgDurationMs = avgDurationMs;
    }
  }

  public static class PropertyContrast {
    public final Card.PropertyType propertyType;
    public final OrderTimeBucket sameBucket;
    public final OrderTimeBucket differentBucket;

    public PropertyContrast(
        Card.PropertyType propertyType,
        OrderTimeBucket sameBucket,
        OrderTimeBucket differentBucket) {
      this.propertyType = propertyType;
      this.sameBucket = sameBucket;
      this.differentBucket = differentBucket;
    }
  }

  public final int numPuzzlesCompleted;
  public final int numPuzzlesWithAnalysis;
  public final int totalTriplesAnalyzed;
  public final double avgTriplesPerPuzzle;
  public final long avgSolveTimeMs;
  public final long avgFinalTripleTimeMs;
  public final long avgTripleDurationMs;
  public final Map<Integer, RemainingBucket> remainingBuckets;
  public final Map<Integer, OrderTimeBucket> sameDiffBuckets;
  public final List<PropertyContrast> propertyContrasts;

  public DailyAnalysisSummary(
      int numPuzzlesCompleted,
      int numPuzzlesWithAnalysis,
      int totalTriplesAnalyzed,
      double avgTriplesPerPuzzle,
      long avgSolveTimeMs,
      long avgFinalTripleTimeMs,
      long avgTripleDurationMs,
      Map<Integer, RemainingBucket> remainingBuckets,
      Map<Integer, OrderTimeBucket> sameDiffBuckets,
      List<PropertyContrast> propertyContrasts) {
    this.numPuzzlesCompleted = numPuzzlesCompleted;
    this.numPuzzlesWithAnalysis = numPuzzlesWithAnalysis;
    this.totalTriplesAnalyzed = totalTriplesAnalyzed;
    this.avgTriplesPerPuzzle = avgTriplesPerPuzzle;
    this.avgSolveTimeMs = avgSolveTimeMs;
    this.avgFinalTripleTimeMs = avgFinalTripleTimeMs;
    this.avgTripleDurationMs = avgTripleDurationMs;
    this.remainingBuckets = Collections.unmodifiableMap(new LinkedHashMap<>(remainingBuckets));
    this.sameDiffBuckets = Collections.unmodifiableMap(new LinkedHashMap<>(sameDiffBuckets));
    this.propertyContrasts = Collections.unmodifiableList(propertyContrasts);
  }

  public boolean hasData() {
    return totalTriplesAnalyzed > 0;
  }

  public boolean hasPartialData() {
    return numPuzzlesCompleted > 0 && numPuzzlesWithAnalysis < numPuzzlesCompleted;
  }
}
