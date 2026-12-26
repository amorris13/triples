package com.antsapps.triples.backend;

import static com.google.common.truth.Truth.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class CloudSaveSerializerTest {

  @Test
  public void testClassicCompletedRoundTrip() throws IOException {
    List<ClassicGame> classicGames = new ArrayList<>();
    classicGames.add(
        new ClassicGame(
            1,
            123,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            60000,
            new Date(1000000),
            Game.GameState.COMPLETED,
            false,
            Collections.emptyList()));
    classicGames.add(
        new ClassicGame(
            2,
            456,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            120000,
            new Date(2000000),
            Game.GameState.COMPLETED,
            true,
            Collections.emptyList()));

    byte[] serialized = CloudSaveSerializer.serializeClassicCompleted(classicGames);
    List<ClassicGame> deserialized = CloudSaveSerializer.deserializeClassicCompleted(serialized);

    assertThat(deserialized).hasSize(2);
    assertThat(deserialized.get(0).getTimeElapsed()).isEqualTo(60000);
    assertThat(deserialized.get(1).getTimeElapsed()).isEqualTo(120000);
    assertThat(deserialized.get(1).areHintsUsed()).isTrue();
  }

  @Test
  public void testArcadeCompletedRoundTrip() throws IOException {
    List<ArcadeGame> arcadeGames = new ArrayList<>();
    arcadeGames.add(
        new ArcadeGame(
            3,
            789,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            ArcadeGame.TIME_LIMIT_MS + 100,
            new Date(3000000),
            Game.GameState.COMPLETED,
            15,
            false,
            Collections.emptyList()));

    byte[] serialized = CloudSaveSerializer.serializeArcadeCompleted(arcadeGames);
    List<ArcadeGame> deserialized = CloudSaveSerializer.deserializeArcadeCompleted(serialized);

    assertThat(deserialized).hasSize(1);
    assertThat(deserialized.get(0).getNumTriplesFound()).isEqualTo(15);
  }

  @Test
  public void testDailyCompletedRoundTrip() throws IOException {
    List<DailyGame> dailyGames = new ArrayList<>();
    List<Card> cards =
        Arrays.asList(
            new Card(0, 0, 0, 0),
            new Card(1, 1, 1, 1),
            new Card(2, 2, 2, 2),
            new Card(0, 1, 1, 2),
            new Card(1, 2, 2, 0),
            new Card(2, 0, 0, 1),
            new Card(0, 2, 2, 1),
            new Card(1, 0, 0, 2),
            new Card(2, 1, 1, 0),
            new Card(0, 0, 1, 1),
            new Card(1, 1, 2, 2),
            new Card(2, 2, 0, 0),
            new Card(0, 1, 2, 0),
            new Card(1, 2, 0, 1),
            new Card(2, 0, 1, 2));
    dailyGames.add(
        new DailyGame(
            1,
            1000000,
            cards,
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            60000,
            new Date(1000000),
            new DailyGame.Day(2026, 03, 11),
            Game.GameState.COMPLETED,
            false,
            Collections.<Set<Card>>emptyList(),
            new Date(2000000)));

    byte[] serialized = CloudSaveSerializer.serializeDailyCompleted(dailyGames);
    List<DailyGame> deserialized = CloudSaveSerializer.deserializeDailyCompleted(serialized);

    assertThat(deserialized).hasSize(1);
    assertThat(deserialized.get(0).getDateCompleted().getTime()).isEqualTo(2000000);
  }

  @Test
  public void testClassicGameStateRoundTrip() throws IOException {
    ClassicGame game =
        new ClassicGame(
            1,
            123,
            Arrays.asList(new Card(0, 0, 0, 0), new Card(1, 1, 1, 1)),
            Arrays.asList(1000L, 2000L),
            new Deck(Arrays.asList(new Card(2, 2, 2, 2))),
            5000L,
            new Date(1000000L),
            Game.GameState.ACTIVE,
            true,
            Collections.emptyList());

    byte[] serialized = CloudSaveSerializer.serializeClassicGameState(game);
    ClassicGame deserialized = CloudSaveSerializer.deserializeClassicGameState(serialized);

    assertThat(deserialized.getRandomSeed()).isEqualTo(123);
    assertThat(deserialized.getCardsInPlay()).hasSize(2);
    assertThat(deserialized.getTripleFindTimes()).containsExactly(1000L, 2000L).inOrder();
    assertThat(deserialized.getCardsRemaining()).isEqualTo(3);
    assertThat(deserialized.getTimeElapsed()).isEqualTo(5000);
    assertThat(deserialized.getGameState()).isEqualTo(Game.GameState.ACTIVE);
    assertThat(deserialized.areHintsUsed()).isTrue();
  }

  @Test
  public void testArcadeGameStateRoundTrip() throws IOException {
    ArcadeGame game =
        new ArcadeGame(
            1,
            123,
            Arrays.asList(new Card(0, 0, 0, 0)),
            Arrays.asList(1000L),
            new Deck(Collections.<Card>emptyList()),
            5000L,
            new Date(1000000L),
            Game.GameState.PAUSED,
            10,
            false,
            Collections.emptyList());

    byte[] serialized = CloudSaveSerializer.serializeArcadeGameState(game);
    ArcadeGame deserialized = CloudSaveSerializer.deserializeArcadeGameState(serialized);

    assertThat(deserialized.getGameState()).isEqualTo(Game.GameState.PAUSED);
    assertThat(deserialized.getNumTriplesFound()).isEqualTo(10);
  }

  @Test
  public void testDailyGameStateRoundTrip() throws IOException {
    Set<Card> triple =
        com.google.common.collect.Sets.newHashSet(
            new Card(0, 0, 0, 0), new Card(1, 1, 1, 1), new Card(2, 2, 2, 2));
    List<Card> cards =
        Arrays.asList(
            new Card(0, 0, 0, 0),
            new Card(1, 1, 1, 1),
            new Card(2, 2, 2, 2),
            new Card(0, 1, 1, 2),
            new Card(1, 2, 2, 0),
            new Card(2, 0, 0, 1),
            new Card(0, 2, 2, 1),
            new Card(1, 0, 0, 2),
            new Card(2, 1, 1, 0),
            new Card(0, 0, 1, 1),
            new Card(1, 1, 2, 2),
            new Card(2, 2, 0, 0),
            new Card(0, 1, 2, 0),
            new Card(1, 2, 0, 1),
            new Card(2, 0, 1, 2));
    DailyGame game =
        new DailyGame(
            1,
            123,
            cards,
            Arrays.asList(1000L),
            new Deck(Collections.<Card>emptyList()),
            5000L,
            new Date(123),
            new DailyGame.Day(2026, 03, 11),
            Game.GameState.ACTIVE,
            false,
            Collections.singletonList(triple),
            null);

    byte[] serialized = CloudSaveSerializer.serializeDailyGameState(game);
    DailyGame deserialized = CloudSaveSerializer.deserializeDailyGameState(serialized);

    assertThat(deserialized.getRandomSeed()).isEqualTo(123);
    assertThat(deserialized.getFoundTriples()).hasSize(1);
    assertThat(deserialized.getDateCompleted()).isNull();
  }

  @Test(expected = IOException.class)
  public void testDeserializeDailyCompleted_withMalformedGameDay_throwsIOException()
      throws IOException {
    DailyCompletedData.Builder builder = DailyCompletedData.newBuilder();
    builder.addDailyGames(
        DailyGameSummary.newBuilder()
            .setGameDay("") // empty game day!
            .setTimeElapsedMillis(60000)
            .setHintsUsed(false)
            .setDateCompletedMillis(2000000)
            .setNumTriplesFound(1)
            .build());
    byte[] data = builder.build().toByteArray();
    CloudSaveSerializer.deserializeDailyCompleted(data);
  }

  @Test(expected = IOException.class)
  public void testDeserializeDailyGameState_withMalformedGameDay_throwsIOException()
      throws IOException {
    DailyGameState.Builder builder =
        DailyGameState.newBuilder()
            .setSeed(123)
            .setGameDay("") // empty game day!
            .setCardsInPlay(com.google.protobuf.ByteString.EMPTY)
            .setTripleFindTimes(com.google.protobuf.ByteString.EMPTY)
            .setTimeElapsedMillis(5000L)
            .setGameState(GameStateProto.ACTIVE)
            .setHintsUsed(false)
            .setFoundTriples(com.google.protobuf.ByteString.EMPTY);
    byte[] data = builder.build().toByteArray();
    CloudSaveSerializer.deserializeDailyGameState(data);
  }

  @Test
  public void testClassicCompletedWithReplayAndSeedOffset() throws IOException {
    long dateStarted = 1700000000000L;
    long seed = dateStarted - 3L; // negative offset (and test arbitrary seed too)
    ClassicGame game = buildFullClassicGame(seed, dateStarted);

    byte[] serialized =
        CloudSaveSerializer.serializeClassicCompleted(Collections.singletonList(game));
    List<ClassicGame> deserialized = CloudSaveSerializer.deserializeClassicCompleted(serialized);

    assertThat(deserialized).hasSize(1);
    ClassicGame restored = deserialized.get(0);
    assertThat(restored.getRandomSeed()).isEqualTo(seed);
    assertThat(restored.getDateStarted().getTime()).isEqualTo(dateStarted);
    assertThat(restored.getFoundTriples()).isEqualTo(game.getFoundTriples());
    assertThat(restored.reconstruct()).hasSize(game.getFoundTriples().size());
    assertThat(restored.getFinalBoardState()).containsExactlyElementsIn(game.getFinalBoardState());
  }

  @Test
  public void testClassicCompletedLegacySummaryOnlyStillParses() throws IOException {
    ClassicCompletedData legacy =
        ClassicCompletedData.newBuilder()
            .addClassicGames(
                ClassicGameSummary.newBuilder()
                    .setDateStartedMillis(1700000000000L)
                    .setTimeElapsedMillis(95000L)
                    .setHintsUsed(true)
                    .build())
            .build();

    List<ClassicGame> restored =
        CloudSaveSerializer.deserializeClassicCompleted(legacy.toByteArray());
    assertThat(restored).hasSize(1);
    assertThat(restored.get(0).getTimeElapsed()).isEqualTo(95000L);
    assertThat(restored.get(0).areHintsUsed()).isTrue();
    assertThat(restored.get(0).getFoundTriples()).isEmpty();
  }

  @Test
  public void testArcadeCompletedWithReplayAndSeedOffset() throws IOException {
    long dateStarted = 1700000000000L;
    long seed = dateStarted + 5L;
    Deck deck = new Deck(new java.util.Random(seed));
    List<Card> board = com.google.common.collect.Lists.newArrayList();
    Game.initCardsInPlayStatic(board, deck);
    List<Set<Card>> found = new ArrayList<>();
    List<Long> times = new ArrayList<>();
    long t = 0;
    for (int i = 0; i < 12; i++) {
      Set<Card> choice = Game.getAllValidTriples(board).get(0);
      t += 3200;
      found.add(choice);
      times.add(t);
      Game.updateBoardStatic(board, deck, choice);
      deck.readdCards(choice.toArray(new Card[0]));
    }
    ArcadeGame game =
        new ArcadeGame(
            1,
            seed,
            board,
            times,
            deck,
            ArcadeGame.TIME_LIMIT_MS + 100,
            new Date(dateStarted),
            Game.GameState.COMPLETED,
            12,
            false,
            found);

    byte[] serialized =
        CloudSaveSerializer.serializeArcadeCompleted(Collections.singletonList(game));
    List<ArcadeGame> deserialized = CloudSaveSerializer.deserializeArcadeCompleted(serialized);

    assertThat(deserialized).hasSize(1);
    ArcadeGame restored = deserialized.get(0);
    assertThat(restored.getRandomSeed()).isEqualTo(seed);
    assertThat(restored.getFoundTriples()).isEqualTo(found);
    assertThat(restored.getTripleFindTimes()).hasSize(12);
    assertThat(restored.getFinalBoardState()).containsExactlyElementsIn(board);
  }

  @Test
  public void testDailyCompletedWithReplayRestoresRealBoard() throws IOException {
    DailyGame.Day day = new DailyGame.Day(2026, 3, 11);
    List<Card> realBoard = DailyGame.generateCardsForDay(day);
    List<Set<Card>> allTriples = Game.getAllValidTriples(realBoard);
    List<Long> times = new ArrayList<>();
    long t = 0;
    for (int i = 0; i < allTriples.size(); i++) {
      t += 4321;
      times.add(t);
    }
    DailyGame game =
        new DailyGame(
            1,
            day.getSeed(),
            realBoard,
            times,
            new Deck(Collections.<Card>emptyList()),
            t,
            day.getCalendar().getTime(),
            day,
            Game.GameState.COMPLETED,
            false,
            allTriples,
            new Date(2000000));

    byte[] serialized =
        CloudSaveSerializer.serializeDailyCompleted(Collections.singletonList(game));
    List<DailyGame> deserialized = CloudSaveSerializer.deserializeDailyCompleted(serialized);

    assertThat(deserialized).hasSize(1);
    DailyGame restored = deserialized.get(0);
    assertThat(restored.getCardsInPlay()).containsExactlyElementsIn(realBoard).inOrder();
    assertThat(restored.getTotalTriplesCount()).isEqualTo(allTriples.size());
    assertThat(restored.getFoundTriples()).isEqualTo(allTriples);
    assertThat(restored.getTripleFindTimes().get(allTriples.size() - 1)).isEqualTo(t);
  }

  @Test
  public void testDailyCompletedLegacySummaryRestoresRealBoard() throws IOException {
    DailyGame.Day day = new DailyGame.Day(2026, 3, 11);
    List<Card> realBoard = DailyGame.generateCardsForDay(day);
    DailyCompletedData legacy =
        DailyCompletedData.newBuilder()
            .addDailyGames(
                DailyGameSummary.newBuilder()
                    .setGameDay(day.toString())
                    .setTimeElapsedMillis(45000)
                    .setHintsUsed(false)
                    .setDateCompletedMillis(2000000)
                    .setNumTriplesFound(Game.getAllValidTriples(realBoard).size())
                    .build())
            .build();

    List<DailyGame> restored = CloudSaveSerializer.deserializeDailyCompleted(legacy.toByteArray());
    assertThat(restored).hasSize(1);
    assertThat(restored.get(0).getCardsInPlay()).containsExactlyElementsIn(realBoard).inOrder();
    assertThat(restored.get(0).getFoundTriples()).isEmpty();
  }

  private static ClassicGame buildFullClassicGame(long seed, long dateStarted) {
    Deck deck = new Deck(new java.util.Random(seed));
    List<Card> board = com.google.common.collect.Lists.newArrayList();
    Game.initCardsInPlayStatic(board, deck);
    List<Set<Card>> found = new ArrayList<>();
    List<Long> times = new ArrayList<>();
    long t = 0;
    while (true) {
      List<Set<Card>> valid = Game.getAllValidTriples(board);
      if (valid.isEmpty()) break;
      Set<Card> choice = valid.get(0);
      t += 2345;
      found.add(choice);
      times.add(t);
      Game.updateBoardStatic(board, deck, choice);
    }
    return new ClassicGame(
        1,
        seed,
        board,
        times,
        deck,
        t,
        new Date(dateStarted),
        Game.GameState.COMPLETED,
        false,
        found);
  }
}
