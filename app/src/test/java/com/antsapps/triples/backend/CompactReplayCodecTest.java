package com.antsapps.triples.backend;

import static com.google.common.truth.Truth.assertThat;

import com.antsapps.triples.BaseRobolectricTest;
import com.google.common.collect.Lists;
import com.google.common.collect.Sets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.Test;

public class CompactReplayCodecTest extends BaseRobolectricTest {

  private static ClassicGame playFullClassicGame(long seed, Random rng) {
    Deck deck = new Deck(new Random(seed));
    List<Card> board = Lists.newArrayList();
    Game.initCardsInPlayStatic(board, deck);

    List<Set<Card>> foundTriples = new ArrayList<>();
    List<Long> findTimes = new ArrayList<>();
    long t = 0;

    while (true) {
      List<Set<Card>> valid = Game.getAllValidTriples(board);
      if (valid.isEmpty()) {
        break;
      }
      Set<Card> choice = valid.get(rng.nextInt(valid.size()));
      t += 1200 + rng.nextInt(8000);
      foundTriples.add(choice);
      findTimes.add(t);
      Game.updateBoardStatic(board, deck, choice);
    }

    return new ClassicGame(
        1,
        seed,
        board,
        findTimes,
        deck,
        t,
        new Date(seed),
        Game.GameState.COMPLETED,
        false,
        foundTriples);
  }

  private static ArcadeGame playArcadeGame(long seed, int steps, Random rng) {
    Deck deck = new Deck(new Random(seed));
    List<Card> board = Lists.newArrayList();
    Game.initCardsInPlayStatic(board, deck);

    List<Set<Card>> foundTriples = new ArrayList<>();
    List<Long> findTimes = new ArrayList<>();
    long t = 0;

    for (int i = 0; i < steps; i++) {
      List<Set<Card>> valid = Game.getAllValidTriples(board);
      Set<Card> choice = valid.get(rng.nextInt(valid.size()));
      t += 1000 + rng.nextInt(3000);
      foundTriples.add(choice);
      findTimes.add(Math.min(t, ArcadeGame.TIME_LIMIT_MS - 1));
      Game.updateBoardStatic(board, deck, choice);
      deck.readdCards(choice.toArray(new Card[0]));
    }

    return new ArcadeGame(
        1,
        seed,
        board,
        findTimes,
        deck,
        ArcadeGame.TIME_LIMIT_MS + 100,
        new Date(seed),
        Game.GameState.COMPLETED,
        steps,
        false,
        foundTriples);
  }

  private static DailyGame playFullDailyGame(DailyGame.Day day, Random rng) {
    List<Card> board = DailyGame.generateCardsForDay(day);
    List<Set<Card>> remaining = new ArrayList<>(Game.getAllValidTriples(board));
    Collections.shuffle(remaining, rng);

    List<Long> findTimes = new ArrayList<>();
    long t = 0;
    for (int i = 0; i < remaining.size(); i++) {
      t += 1500 + rng.nextInt(10000);
      findTimes.add(t);
    }

    return new DailyGame(
        1,
        day.getSeed(),
        board,
        findTimes,
        new Deck(Collections.<Card>emptyList()),
        t,
        day.getCalendar().getTime(),
        day,
        Game.GameState.COMPLETED,
        false,
        remaining,
        new Date(day.getCalendar().getTimeInMillis() + 3600_000L));
  }

  @Test
  public void testClassicRoundTripAndSize() {
    Random rng = new Random(42L);
    long totalBytes = 0;
    int numGames = 50;

    for (int g = 0; g < numGames; g++) {
      ClassicGame original = playFullClassicGame(1700000000000L + g * 1000L, rng);
      byte[] encoded = CompactReplayCodec.encodeClassic(original);
      assertThat(encoded[0]).isEqualTo(CompactReplayCodec.VERSION_BITPACKED_DECI);
      totalBytes += encoded.length;

      CompactReplayCodec.DecodedReplay decoded =
          CompactReplayCodec.decodeClassic(
              original.getRandomSeed(), original.getTimeElapsed(), encoded);
      ClassicGame reconstructed =
          new ClassicGame(
              -1,
              original.getRandomSeed(),
              decoded.cardsInPlay,
              decoded.tripleFindTimes,
              decoded.deck,
              original.getTimeElapsed(),
              original.getDateStarted(),
              Game.GameState.COMPLETED,
              original.areHintsUsed(),
              decoded.foundTriples);

      assertAnalysisMatches(original.reconstruct(), reconstructed.reconstruct(), true);
      assertThat(reconstructed.getFinalBoardState())
          .containsExactlyElementsIn(original.getFinalBoardState());
      assertThat(reconstructed.getTripleFindTimes().get(original.getFoundTriples().size() - 1))
          .isEqualTo(original.getTimeElapsed());
    }

    double avgBytes = (double) totalBytes / numGames;
    assertThat(avgBytes).isLessThan(40.0);
  }

  @Test
  public void testArcadeRoundTrip_normalAndHighScoreRecycling() {
    Random rng = new Random(99L);

    // Normal game (<= 20 triples, no deck recycling)
    ArcadeGame normal = playArcadeGame(1700000000000L, 18, rng);
    byte[] normalBytes = CompactReplayCodec.encodeArcade(normal);
    assertThat(normalBytes[0]).isEqualTo(CompactReplayCodec.VERSION_BITPACKED_DECI);
    verifyArcadeRoundTrip(normal, normalBytes);

    // High-score games (> 23 triples, triggers deck recycling & HashSet bucket collision fallback)
    for (int g = 0; g < 20; g++) {
      ArcadeGame highScore = playArcadeGame(1700000100000L + g * 97L, 30, rng);
      byte[] encoded = CompactReplayCodec.encodeArcade(highScore);
      verifyArcadeRoundTrip(highScore, encoded);
    }
  }

  private void verifyArcadeRoundTrip(ArcadeGame original, byte[] encoded) {
    CompactReplayCodec.DecodedReplay decoded =
        CompactReplayCodec.decodeArcade(
            original.getRandomSeed(), original.getNumTriplesFound(), encoded);
    ArcadeGame reconstructed =
        new ArcadeGame(
            -1,
            original.getRandomSeed(),
            decoded.cardsInPlay,
            decoded.tripleFindTimes,
            decoded.deck,
            original.getTimeElapsed(),
            original.getDateStarted(),
            Game.GameState.COMPLETED,
            original.getNumTriplesFound(),
            original.areHintsUsed(),
            decoded.foundTriples);

    assertAnalysisMatches(original.reconstruct(), reconstructed.reconstruct(), false);
    assertThat(reconstructed.getFinalBoardState())
        .containsExactlyElementsIn(original.getFinalBoardState());
  }

  @Test
  public void testDailyRoundTripAndSize() {
    Random rng = new Random(123L);
    long totalBytes = 0;
    int numGames = 50;

    for (int g = 0; g < numGames; g++) {
      DailyGame.Day day = new DailyGame.Day(2026, (g / 28) + 1, (g % 28) + 1);
      DailyGame original = playFullDailyGame(day, rng);
      byte[] encoded = CompactReplayCodec.encodeDaily(original);
      assertThat(encoded[0]).isEqualTo(CompactReplayCodec.VERSION_BITPACKED_DECI);
      totalBytes += encoded.length;

      CompactReplayCodec.DecodedReplay decoded =
          CompactReplayCodec.decodeDaily(day, original.getTimeElapsed(), encoded);
      DailyGame reconstructed =
          new DailyGame(
              -1,
              day.getSeed(),
              decoded.cardsInPlay,
              decoded.tripleFindTimes,
              decoded.deck,
              original.getTimeElapsed(),
              original.getDateStarted(),
              day,
              Game.GameState.COMPLETED,
              original.areHintsUsed(),
              decoded.foundTriples,
              original.getDateCompleted());

      assertAnalysisMatches(original.reconstruct(), reconstructed.reconstruct(), true);
      assertThat(reconstructed.getTotalTriplesCount()).isEqualTo(original.getTotalTriplesCount());

      DailyAnalysisSummary origSummary =
          DailyAnalysisCalculator.compute(Collections.singletonList(original));
      DailyAnalysisSummary decSummary =
          DailyAnalysisCalculator.compute(Collections.singletonList(reconstructed));
      assertThat(decSummary.numPuzzlesWithAnalysis).isEqualTo(origSummary.numPuzzlesWithAnalysis);
      assertThat(decSummary.totalTriplesAnalyzed).isEqualTo(origSummary.totalTriplesAnalyzed);
      for (int diff = 1; diff <= 4; diff++) {
        assertThat(decSummary.sameDiffBuckets.get(diff).count)
            .isEqualTo(origSummary.sameDiffBuckets.get(diff).count);
        assertThat(decSummary.sameDiffBuckets.get(diff).lastFoundCount)
            .isEqualTo(origSummary.sameDiffBuckets.get(diff).lastFoundCount);
        assertThat(decSummary.sameDiffBuckets.get(diff).avgOrderPercent)
            .isWithin(0.001)
            .of(origSummary.sameDiffBuckets.get(diff).avgOrderPercent);
      }
    }

    double avgBytes = (double) totalBytes / numGames;
    assertThat(avgBytes).isLessThan(15.0);
  }

  @Test
  public void testTimestampQuantizationDoesNotDrift() {
    Random rng = new Random(7L);
    // Construct a Classic game where every step ends in +49ms (worst-case rounding direction).
    long seed = 1700005555555L;
    Deck deck = new Deck(new Random(seed));
    List<Card> board = Lists.newArrayList();
    Game.initCardsInPlayStatic(board, deck);

    List<Set<Card>> foundTriples = new ArrayList<>();
    List<Long> findTimes = new ArrayList<>();
    long t = 0;
    while (true) {
      List<Set<Card>> valid = Game.getAllValidTriples(board);
      if (valid.isEmpty()) break;
      Set<Card> choice = valid.get(rng.nextInt(valid.size()));
      t += 2049L;
      foundTriples.add(choice);
      findTimes.add(t);
      Game.updateBoardStatic(board, deck, choice);
    }

    ClassicGame original =
        new ClassicGame(
            1,
            seed,
            board,
            findTimes,
            deck,
            t,
            new Date(seed),
            Game.GameState.COMPLETED,
            false,
            foundTriples);
    byte[] encoded = CompactReplayCodec.encodeClassic(original);
    CompactReplayCodec.DecodedReplay decoded = CompactReplayCodec.decodeClassic(seed, t, encoded);

    for (int i = 0; i < findTimes.size() - 1; i++) {
      long error = Math.abs(decoded.tripleFindTimes.get(i) - findTimes.get(i));
      assertThat(error).isAtMost(50L);
    }
    assertThat(decoded.tripleFindTimes.get(findTimes.size() - 1)).isEqualTo(t);
  }

  @Test
  public void testGracefulHandlingOfEmptyAndUnknownVersion() {
    byte[] unknown = new byte[] {(byte) 0x7F, 1, 2, 3};
    assertThat(CompactReplayCodec.decodeClassic(123L, 5000L, new byte[0]).foundTriples).isEmpty();
    assertThat(CompactReplayCodec.decodeClassic(123L, 5000L, unknown).foundTriples).isEmpty();
    assertThat(CompactReplayCodec.decodeArcade(123L, 5, unknown).foundTriples).isEmpty();

    DailyGame.Day day = new DailyGame.Day(2026, 12, 25);
    CompactReplayCodec.DecodedReplay dailyDecoded =
        CompactReplayCodec.decodeDaily(day, 5000L, unknown);
    assertThat(dailyDecoded.foundTriples).isEmpty();
    assertThat(dailyDecoded.cardsInPlay).hasSize(15);
  }

  @Test
  public void testBitWidthBoundaries() {
    assertThat(CompactReplayCodec.bitWidth(1)).isEqualTo(0);
    assertThat(CompactReplayCodec.bitWidth(2)).isEqualTo(1);
    assertThat(CompactReplayCodec.bitWidth(3)).isEqualTo(2);
    assertThat(CompactReplayCodec.bitWidth(4)).isEqualTo(2);
    assertThat(CompactReplayCodec.bitWidth(5)).isEqualTo(3);
    assertThat(CompactReplayCodec.bitWidth(8)).isEqualTo(3);
    assertThat(CompactReplayCodec.bitWidth(9)).isEqualTo(4);
  }

  @Test
  public void testRawFallbackTriggeredOnDivergentClassic() {
    long seed = 99999L;
    Set<Card> fakeTriple =
        Sets.newHashSet(new Card(0, 0, 0, 0), new Card(1, 1, 1, 1), new Card(2, 2, 2, 2));
    ClassicGame synthetic =
        new ClassicGame(
            1,
            seed,
            Collections.<Card>emptyList(),
            Collections.singletonList(5432L),
            new Deck(Collections.<Card>emptyList()),
            5432L,
            new Date(seed),
            Game.GameState.COMPLETED,
            false,
            Collections.singletonList(fakeTriple));

    byte[] encoded = CompactReplayCodec.encodeClassic(synthetic);
    assertThat(encoded[0]).isEqualTo(CompactReplayCodec.VERSION_RAW_TRIPLES_DECI);

    CompactReplayCodec.DecodedReplay decoded =
        CompactReplayCodec.decodeClassic(seed, 5432L, encoded);
    assertThat(decoded.foundTriples).containsExactly(fakeTriple);
    assertThat(decoded.tripleFindTimes).containsExactly(5432L);
  }

  private static void assertAnalysisMatches(
      List<TripleAnalysis> expected, List<TripleAnalysis> actual, boolean exactFinalTime) {
    assertThat(actual).hasSize(expected.size());
    for (int i = 0; i < expected.size(); i++) {
      TripleAnalysis e = expected.get(i);
      TripleAnalysis a = actual.get(i);
      assertThat(a.foundTriple).isEqualTo(e.foundTriple);
      assertThat(a.allAvailableTriples).containsExactlyElementsIn(e.allAvailableTriples);
      assertThat(a.boardState).containsExactlyElementsIn(e.boardState);
      if (exactFinalTime && i == expected.size() - 1) {
        assertThat(a.findTime).isEqualTo(e.findTime);
      } else {
        assertThat(Math.abs(a.findTime - e.findTime)).isAtMost(50L);
      }
      assertThat(Math.abs(a.duration - e.duration)).isAtMost(100L);
    }
  }
}
