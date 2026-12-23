package com.antsapps.triples.backend;

import static com.google.common.truth.Truth.assertThat;

import com.antsapps.triples.BaseRobolectricTest;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class DailyAnalysisCalculatorTest extends BaseRobolectricTest {

  @Test
  public void emptyList_returnsEmptySummary() {
    DailyAnalysisSummary summary = DailyAnalysisCalculator.compute(Collections.emptyList());

    assertThat(summary.hasData()).isFalse();
    assertThat(summary.hasPartialData()).isFalse();
    assertThat(summary.numPuzzlesCompleted).isEqualTo(0);
    assertThat(summary.numPuzzlesWithAnalysis).isEqualTo(0);
    assertThat(summary.totalTriplesAnalyzed).isEqualTo(0);
  }

  @Test
  public void incompleteGames_areIgnored() {
    DailyGame.Day day = new DailyGame.Day(2025, 3, 1);
    DailyGame game = DailyGame.createFromDay(day);
    game.setGameRenderer(new FakeGameRenderer());
    game.begin();
    List<Set<Card>> allTriples = Game.getAllValidTriples(game.getCardsInPlay());
    game.commitTriple(allTriples.get(0).toArray(new Card[0]));

    DailyAnalysisSummary summary = DailyAnalysisCalculator.compute(List.of(game));

    assertThat(summary.hasData()).isFalse();
    assertThat(summary.numPuzzlesCompleted).isEqualTo(0);
  }

  @Test
  public void singleCompletedPuzzle_computesNormalizedOrderAndRemainingBuckets() {
    FakeTimeProvider timeProvider = new FakeTimeProvider(1_000_000L);
    Application.setTimeProvider(timeProvider);

    DailyGame.Day day = new DailyGame.Day(2025, 3, 10);
    DailyGame game = DailyGame.createFromDay(day);
    game.setGameRenderer(new FakeGameRenderer());
    game.begin();

    List<Set<Card>> allTriples = Game.getAllValidTriples(game.getCardsInPlay());
    int n = allTriples.size();
    assertThat(n).isAtLeast(4);

    // Commit triples with known durations: step i takes (i + 1) * 1000 ms
    List<Long> findTimes = new java.util.ArrayList<>();
    long elapsed = 0;
    for (int i = 0; i < n; i++) {
      elapsed += (i + 1) * 1000L;
      findTimes.add(elapsed);
    }

    game =
        new DailyGame(
            -1,
            game.getRandomSeed(),
            game.getCardsInPlay(),
            findTimes,
            new Deck(Collections.emptyList()),
            elapsed,
            new Date(),
            day,
            Game.GameState.COMPLETED,
            false,
            allTriples,
            new Date());

    assertThat(game.getGameState()).isEqualTo(Game.GameState.COMPLETED);

    DailyAnalysisSummary summary = DailyAnalysisCalculator.compute(List.of(game));

    assertThat(summary.hasData()).isTrue();
    assertThat(summary.hasPartialData()).isFalse();
    assertThat(summary.numPuzzlesCompleted).isEqualTo(1);
    assertThat(summary.numPuzzlesWithAnalysis).isEqualTo(1);
    assertThat(summary.totalTriplesAnalyzed).isEqualTo(n);
    assertThat(summary.avgTriplesPerPuzzle).isWithin(0.001).of((double) n);
    assertThat(summary.avgFinalTripleTimeMs).isEqualTo(n * 1000L);

    // Remaining buckets: 1, 2, 3 each have 1 step; 4+ has (n - 3) steps
    assertThat(summary.remainingBuckets.get(1).count).isEqualTo(1);
    assertThat(summary.remainingBuckets.get(1).avgDurationMs).isEqualTo(n * 1000L);
    assertThat(summary.remainingBuckets.get(2).count).isEqualTo(1);
    assertThat(summary.remainingBuckets.get(2).avgDurationMs).isEqualTo((n - 1) * 1000L);
    assertThat(summary.remainingBuckets.get(3).count).isEqualTo(1);
    assertThat(summary.remainingBuckets.get(3).avgDurationMs).isEqualTo((n - 2) * 1000L);
    assertThat(summary.remainingBuckets.get(4).count).isEqualTo(n - 3);

    // Exactly one triple across same/diff buckets should be marked last-found
    int totalSameDiffCount = 0;
    int totalLastCount = 0;
    for (DailyAnalysisSummary.OrderTimeBucket bucket : summary.sameDiffBuckets.values()) {
      totalSameDiffCount += bucket.count;
      totalLastCount += bucket.lastFoundCount;
    }
    assertThat(totalSameDiffCount).isEqualTo(n);
    assertThat(totalLastCount).isEqualTo(1);

    // Property contrast same + diff should equal n for every property
    assertThat(summary.propertyContrasts).hasSize(4);
    for (DailyAnalysisSummary.PropertyContrast contrast : summary.propertyContrasts) {
      assertThat(contrast.sameBucket.count + contrast.differentBucket.count).isEqualTo(n);
      assertThat(contrast.sameBucket.lastFoundCount + contrast.differentBucket.lastFoundCount)
          .isEqualTo(1);
    }
  }

  @Test
  public void partialHistory_setsPartialFlagAndCountsBoth() {
    DailyGame.Day day1 = new DailyGame.Day(2025, 4, 1);
    DailyGame fullGame = DailyGame.createFromDay(day1);
    fullGame.setGameRenderer(new FakeGameRenderer());
    fullGame.begin();
    for (Set<Card> triple : Game.getAllValidTriples(fullGame.getCardsInPlay())) {
      fullGame.commitTriple(triple.toArray(new Card[0]));
    }

    DailyGame.Day day2 = new DailyGame.Day(2025, 4, 2);
    DailyGame base = DailyGame.createFromDay(day2);
    DailyGame legacyNoHistory =
        new DailyGame(
            -1,
            base.getRandomSeed(),
            base.getCardsInPlay(),
            Collections.emptyList(),
            new Deck(Collections.emptyList()),
            30_000L,
            new Date(),
            day2,
            Game.GameState.COMPLETED,
            false,
            Collections.emptyList(),
            new Date());

    DailyAnalysisSummary summary =
        DailyAnalysisCalculator.compute(Arrays.asList(fullGame, legacyNoHistory));

    assertThat(summary.hasData()).isTrue();
    assertThat(summary.hasPartialData()).isTrue();
    assertThat(summary.numPuzzlesCompleted).isEqualTo(2);
    assertThat(summary.numPuzzlesWithAnalysis).isEqualTo(1);
  }
}
