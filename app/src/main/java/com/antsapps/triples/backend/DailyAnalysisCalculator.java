package com.antsapps.triples.backend;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes order- and time-based analysis across completed Daily puzzles.
 *
 * <p>Unlike Classic/Arcade where cards are replaced and every triple is a choice among currently
 * available options, Daily puzzles require finding all valid triples on a fixed 15-card board.
 * Therefore discovery order (normalized 0%-100%), step duration, and saved-for-last frequency are
 * the meaningful metrics.
 */
public class DailyAnalysisCalculator {

  private static final Card.PropertyType[] PROPERTIES = {
    Card.PropertyType.NUMBER,
    Card.PropertyType.SHAPE,
    Card.PropertyType.PATTERN,
    Card.PropertyType.COLOR
  };

  private static class OrderTimeAccumulator {
    int count;
    double orderPercentSum;
    long durationSum;
    int lastCount;

    void add(double orderPercent, long durationMs, boolean isLast) {
      count++;
      orderPercentSum += orderPercent;
      durationSum += durationMs;
      if (isLast) {
        lastCount++;
      }
    }

    DailyAnalysisSummary.OrderTimeBucket build() {
      if (count == 0) {
        return new DailyAnalysisSummary.OrderTimeBucket(0, 0.0, 0L, 0);
      }
      return new DailyAnalysisSummary.OrderTimeBucket(
          count, orderPercentSum / count, durationSum / count, lastCount);
    }
  }

  private static class DurationAccumulator {
    int count;
    long durationSum;

    void add(long durationMs) {
      count++;
      durationSum += durationMs;
    }

    DailyAnalysisSummary.RemainingBucket build(int key) {
      long avg = count > 0 ? durationSum / count : 0L;
      return new DailyAnalysisSummary.RemainingBucket(key, count, avg);
    }
  }

  private DailyAnalysisCalculator() {}

  public static DailyAnalysisSummary compute(Iterable<DailyGame> dailyGames) {
    int numCompleted = 0;
    int numWithAnalysis = 0;
    int totalTriples = 0;
    long totalSolveTimeMs = 0L;
    long totalFinalTripleTimeMs = 0L;
    long totalTripleDurationMs = 0L;

    // Buckets keyed by 4 (4+ left), 3, 2, 1 in discovery progression order
    Map<Integer, DurationAccumulator> remainingAcc = new LinkedHashMap<>();
    for (int key = 4; key >= 1; key--) {
      remainingAcc.put(key, new DurationAccumulator());
    }

    // Buckets keyed by number of different properties (1..4)
    Map<Integer, OrderTimeAccumulator> sameDiffAcc = new LinkedHashMap<>();
    for (int diff = 1; diff <= 4; diff++) {
      sameDiffAcc.put(diff, new OrderTimeAccumulator());
    }

    OrderTimeAccumulator[] samePropAcc = new OrderTimeAccumulator[PROPERTIES.length];
    OrderTimeAccumulator[] diffPropAcc = new OrderTimeAccumulator[PROPERTIES.length];
    for (int p = 0; p < PROPERTIES.length; p++) {
      samePropAcc[p] = new OrderTimeAccumulator();
      diffPropAcc[p] = new OrderTimeAccumulator();
    }

    for (DailyGame game : dailyGames) {
      if (game.getGameState() != Game.GameState.COMPLETED) {
        continue;
      }
      numCompleted++;

      if (game.getFoundTriples().isEmpty()) {
        continue;
      }

      List<TripleAnalysis> steps = game.reconstruct();
      if (steps.isEmpty()) {
        continue;
      }

      numWithAnalysis++;
      totalSolveTimeMs += game.getTimeElapsed();

      int n = steps.size();
      for (int i = 0; i < n; i++) {
        TripleAnalysis step = steps.get(i);
        double orderPercent = n > 1 ? (i * 100.0) / (n - 1) : 0.0;
        boolean isLast = (i == n - 1);
        int remainingBeforeFind = n - i;
        int remainingKey = Math.min(remainingBeforeFind, 4);

        totalTriples++;
        totalTripleDurationMs += step.duration;
        if (isLast) {
          totalFinalTripleTimeMs += step.duration;
        }

        remainingAcc.get(remainingKey).add(step.duration);

        int diffCount = step.getNumDifferentProperties();
        if (diffCount >= 1 && diffCount <= 4) {
          sameDiffAcc.get(diffCount).add(orderPercent, step.duration, isLast);
        }

        for (int p = 0; p < PROPERTIES.length; p++) {
          if (step.isPropertySame(PROPERTIES[p])) {
            samePropAcc[p].add(orderPercent, step.duration, isLast);
          } else {
            diffPropAcc[p].add(orderPercent, step.duration, isLast);
          }
        }
      }
    }

    Map<Integer, DailyAnalysisSummary.RemainingBucket> remainingBuckets = new LinkedHashMap<>();
    for (Map.Entry<Integer, DurationAccumulator> entry : remainingAcc.entrySet()) {
      remainingBuckets.put(entry.getKey(), entry.getValue().build(entry.getKey()));
    }

    Map<Integer, DailyAnalysisSummary.OrderTimeBucket> sameDiffBuckets = new LinkedHashMap<>();
    for (Map.Entry<Integer, OrderTimeAccumulator> entry : sameDiffAcc.entrySet()) {
      sameDiffBuckets.put(entry.getKey(), entry.getValue().build());
    }

    List<DailyAnalysisSummary.PropertyContrast> propertyContrasts = new ArrayList<>();
    for (int p = 0; p < PROPERTIES.length; p++) {
      propertyContrasts.add(
          new DailyAnalysisSummary.PropertyContrast(
              PROPERTIES[p], samePropAcc[p].build(), diffPropAcc[p].build()));
    }

    double avgTriplesPerPuzzle =
        numWithAnalysis > 0 ? (double) totalTriples / numWithAnalysis : 0.0;
    long avgSolveTimeMs = numWithAnalysis > 0 ? totalSolveTimeMs / numWithAnalysis : 0L;
    long avgFinalTripleTimeMs = numWithAnalysis > 0 ? totalFinalTripleTimeMs / numWithAnalysis : 0L;
    long avgTripleDurationMs = totalTriples > 0 ? totalTripleDurationMs / totalTriples : 0L;

    return new DailyAnalysisSummary(
        numCompleted,
        numWithAnalysis,
        totalTriples,
        avgTriplesPerPuzzle,
        avgSolveTimeMs,
        avgFinalTripleTimeMs,
        avgTripleDurationMs,
        remainingBuckets,
        sameDiffBuckets,
        propertyContrasts);
  }
}
