package com.antsapps.triples.backend;

import com.google.protobuf.ByteString;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;

/** Serializes and deserializes game data for cloud storage using Protocol Buffers. */
public class CloudSaveSerializer {
  private static final String TAG = "CloudSaveSerializer";

  public static byte[] serializeClassicCompleted(List<ClassicGame> games) {
    ClassicCompletedData.Builder builder = ClassicCompletedData.newBuilder();
    for (ClassicGame g : games) {
      builder.addClassicGames(
          ClassicGameSummary.newBuilder()
              .setDateStartedMillis(g.getDateStarted().getTime())
              .setTimeElapsedMillis(g.getTimeElapsed())
              .setHintsUsed(g.areHintsUsed())
              .build());
    }
    return builder.build().toByteArray();
  }

  public static List<ClassicGame> deserializeClassicCompleted(byte[] data) throws IOException {
    if (data == null || data.length == 0) return Collections.emptyList();
    ClassicCompletedData completedData = ClassicCompletedData.parseFrom(data);
    List<ClassicGame> games = new ArrayList<>(completedData.getClassicGamesCount());
    for (ClassicGameSummary summary : completedData.getClassicGamesList()) {
      games.add(
          new ClassicGame(
              -1,
              0,
              Collections.<Card>emptyList(),
              Collections.<Long>emptyList(),
              new Deck(Collections.<Card>emptyList()),
              summary.getTimeElapsedMillis(),
              new Date(summary.getDateStartedMillis()),
              Game.GameState.COMPLETED,
              summary.getHintsUsed(),
              Collections.<Set<Card>>emptyList()));
    }
    return games;
  }

  public static byte[] serializeArcadeCompleted(List<ArcadeGame> games) {
    ArcadeCompletedData.Builder builder = ArcadeCompletedData.newBuilder();
    for (ArcadeGame g : games) {
      builder.addArcadeGames(
          ArcadeGameSummary.newBuilder()
              .setDateStartedMillis(g.getDateStarted().getTime())
              .setNumTriplesFound(g.getNumTriplesFound())
              .setHintsUsed(g.areHintsUsed())
              .setStyle(toArcadeStyleProto(g.getStyle()))
              .build());
    }
    return builder.build().toByteArray();
  }

  public static List<ArcadeGame> deserializeArcadeCompleted(byte[] data) throws IOException {
    if (data == null || data.length == 0) return Collections.emptyList();
    ArcadeCompletedData completedData = ArcadeCompletedData.parseFrom(data);
    List<ArcadeGame> games = new ArrayList<>(completedData.getArcadeGamesCount());
    for (ArcadeGameSummary summary : completedData.getArcadeGamesList()) {
      games.add(
          new ArcadeGame(
              -1,
              0,
              Collections.<Card>emptyList(),
              Collections.<Long>emptyList(),
              new Deck(Collections.<Card>emptyList()),
              ArcadeGame.TIME_LIMIT_MS + 100,
              new Date(summary.getDateStartedMillis()),
              Game.GameState.COMPLETED,
              summary.getNumTriplesFound(),
              summary.getHintsUsed(),
              Collections.<Set<Card>>emptyList(),
              fromArcadeStyleProto(summary.getStyle())));
    }
    return games;
  }

  public static byte[] serializeDailyCompleted(List<DailyGame> games) {
    DailyCompletedData.Builder builder = DailyCompletedData.newBuilder();
    for (DailyGame g : games) {
      builder.addDailyGames(
          DailyGameSummary.newBuilder()
              .setGameDay(g.getGameDay().toString())
              .setTimeElapsedMillis(g.getTimeElapsed())
              .setHintsUsed(g.areHintsUsed())
              .setDateCompletedMillis(
                  g.getDateCompleted() != null ? g.getDateCompleted().getTime() : 0)
              .setNumTriplesFound(g.getNumTriplesFound())
              .build());
    }
    return builder.build().toByteArray();
  }

  public static List<DailyGame> deserializeDailyCompleted(byte[] data) throws IOException {
    if (data == null || data.length == 0) return Collections.emptyList();
    try {
      DailyCompletedData completedData = DailyCompletedData.parseFrom(data);
      List<DailyGame> games = new ArrayList<>(completedData.getDailyGamesCount());
      for (DailyGameSummary summary : completedData.getDailyGamesList()) {
        DailyGame.Day gameDay = DailyGame.Day.fromString(summary.getGameDay());
        games.add(
            new DailyGame(
                -1,
                gameDay.getSeed(),
                createFakeCardsInPlay(),
                Collections.<Long>emptyList(),
                new Deck(Collections.<Card>emptyList()),
                summary.getTimeElapsedMillis(),
                gameDay.getCalendar().getTime(),
                gameDay,
                Game.GameState.COMPLETED,
                summary.getHintsUsed(),
                Collections.<Set<Card>>emptyList(),
                summary.getDateCompletedMillis() != 0
                    ? new Date(summary.getDateCompletedMillis())
                    : null));
      }
      return games;
    } catch (IllegalArgumentException e) {
      throw new IOException(
          "Failed to deserialize DailyCompletedData due to invalid day format", e);
    }
  }

  public static byte[] serializeClassicGameState(ClassicGame game) {
    return ClassicGameState.newBuilder()
        .setSeed(game.getRandomSeed())
        .setCardsInPlay(ByteString.copyFrom(game.getCardsInPlayAsByteArray()))
        .setTripleFindTimes(
            ByteString.copyFrom(Utils.longListToByteArray(game.getTripleFindTimes())))
        .setCardsInDeck(ByteString.copyFrom(game.getCardsInDeckAsByteArray()))
        .setTimeElapsedMillis(game.getTimeElapsed())
        .setGameState(toGameStateProto(game.getGameState()))
        .setHintsUsed(game.areHintsUsed())
        .setFoundTriples(ByteString.copyFrom(Utils.triplesListToByteArray(game.getFoundTriples())))
        .build()
        .toByteArray();
  }

  public static ClassicGame deserializeClassicGameState(byte[] data) throws IOException {
    ClassicGameState state = ClassicGameState.parseFrom(data);
    return new ClassicGame(
        -1,
        state.getSeed(),
        Utils.cardListFromByteArray(state.getCardsInPlay().toByteArray()),
        Utils.longListFromByteArray(state.getTripleFindTimes().toByteArray()),
        Deck.fromByteArray(state.getCardsInDeck().toByteArray()),
        state.getTimeElapsedMillis(),
        new Date(state.getSeed()),
        fromGameStateProto(state.getGameState()),
        state.getHintsUsed(),
        Utils.triplesListFromByteArray(state.getFoundTriples().toByteArray()));
  }

  public static byte[] serializeArcadeGameState(ArcadeGame game) {
    return ArcadeGameState.newBuilder()
        .setSeed(game.getRandomSeed())
        .setCardsInPlay(ByteString.copyFrom(game.getCardsInPlayAsByteArray()))
        .setTripleFindTimes(
            ByteString.copyFrom(Utils.longListToByteArray(game.getTripleFindTimes())))
        .setCardsInDeck(ByteString.copyFrom(game.getCardsInDeckAsByteArray()))
        .setTimeElapsedMillis(game.getTimeElapsed())
        .setGameState(toGameStateProto(game.getGameState()))
        .setNumTriplesFound(game.getNumTriplesFound())
        .setHintsUsed(game.areHintsUsed())
        .setFoundTriples(ByteString.copyFrom(Utils.triplesListToByteArray(game.getFoundTriples())))
        .setStyle(toArcadeStyleProto(game.getStyle()))
        .build()
        .toByteArray();
  }

  public static ArcadeGame deserializeArcadeGameState(byte[] data) throws IOException {
    ArcadeGameState state = ArcadeGameState.parseFrom(data);
    return new ArcadeGame(
        -1,
        state.getSeed(),
        Utils.cardListFromByteArray(state.getCardsInPlay().toByteArray()),
        Utils.longListFromByteArray(state.getTripleFindTimes().toByteArray()),
        Deck.fromByteArray(state.getCardsInDeck().toByteArray()),
        state.getTimeElapsedMillis(),
        new Date(state.getSeed()),
        fromGameStateProto(state.getGameState()),
        state.getNumTriplesFound(),
        state.getHintsUsed(),
        Utils.triplesListFromByteArray(state.getFoundTriples().toByteArray()),
        fromArcadeStyleProto(state.getStyle()));
  }

  public static byte[] serializeDailyGameState(DailyGame game) {
    return DailyGameState.newBuilder()
        .setSeed(game.getRandomSeed())
        .setGameDay(game.getGameDay().toString())
        .setCardsInPlay(ByteString.copyFrom(game.getCardsInPlayAsByteArray()))
        .setTripleFindTimes(
            ByteString.copyFrom(Utils.longListToByteArray(game.getTripleFindTimes())))
        .setTimeElapsedMillis(game.getTimeElapsed())
        .setGameState(toGameStateProto(game.getGameState()))
        .setHintsUsed(game.areHintsUsed())
        .setFoundTriples(ByteString.copyFrom(Utils.triplesListToByteArray(game.getFoundTriples())))
        .build()
        .toByteArray();
  }

  public static DailyGame deserializeDailyGameState(byte[] data) throws IOException {
    try {
      DailyGameState state = DailyGameState.parseFrom(data);
      return new DailyGame(
          -1,
          state.getSeed(),
          Utils.cardListFromByteArray(state.getCardsInPlay().toByteArray()),
          Utils.longListFromByteArray(state.getTripleFindTimes().toByteArray()),
          new Deck(Collections.<Card>emptyList()),
          state.getTimeElapsedMillis(),
          new Date(state.getSeed()),
          DailyGame.Day.fromString(state.getGameDay()),
          fromGameStateProto(state.getGameState()),
          state.getHintsUsed(),
          Utils.triplesListFromByteArray(state.getFoundTriples().toByteArray()),
          null);
    } catch (IllegalArgumentException e) {
      throw new IOException("Failed to deserialize DailyGameState due to invalid day format", e);
    }
  }

  private static GameStateProto toGameStateProto(Game.GameState state) {
    switch (state) {
      case STARTING:
        return GameStateProto.STARTING;
      case ACTIVE:
        return GameStateProto.ACTIVE;
      case PAUSED:
        return GameStateProto.PAUSED;
      case COMPLETED:
        return GameStateProto.COMPLETED;
      default:
        return GameStateProto.STARTING;
    }
  }

  private static Game.GameState fromGameStateProto(GameStateProto state) {
    switch (state) {
      case STARTING:
        return Game.GameState.STARTING;
      case ACTIVE:
        return Game.GameState.ACTIVE;
      case PAUSED:
        return Game.GameState.PAUSED;
      case COMPLETED:
        return Game.GameState.COMPLETED;
      default:
        return Game.GameState.STARTING;
    }
  }

  private static ArcadeStyleProto toArcadeStyleProto(ArcadeGame.ArcadeStyle style) {
    switch (style) {
      case FIXED:
        return ArcadeStyleProto.FIXED;
      case BONUS:
        return ArcadeStyleProto.BONUS;
      default:
        return ArcadeStyleProto.FIXED;
    }
  }

  private static ArcadeGame.ArcadeStyle fromArcadeStyleProto(ArcadeStyleProto style) {
    switch (style) {
      case FIXED:
        return ArcadeGame.ArcadeStyle.FIXED;
      case BONUS:
        return ArcadeGame.ArcadeStyle.BONUS;
      default:
        return ArcadeGame.ArcadeStyle.FIXED;
    }
  }

  private static List<Card> createFakeCardsInPlay() {
    List<Card> cards = new ArrayList<>();
    for (int i = 0; i < 15; i++) {
      cards.add(new Card(i / 9, (i / 3) % 3, i % 3, 0));
    }
    return cards;
  }
}
