package com.antsapps.triples.backend;

import com.google.protobuf.ByteString;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/** Serializes and deserializes game data for cloud storage using Protocol Buffers. */
public class CloudSaveSerializer {
  private static final String TAG = "CloudSaveSerializer";

  public static byte[] serializeClassicCompleted(List<ClassicGame> games) {
    ClassicCompletedData.Builder builder = ClassicCompletedData.newBuilder();
    for (ClassicGame g : games) {
      long dateStartedMillis = g.getDateStarted().getTime();
      ClassicGameSummary.Builder summary =
          ClassicGameSummary.newBuilder()
              .setDateStartedMillis(dateStartedMillis)
              .setTimeElapsedMillis(g.getTimeElapsed())
              .setHintsUsed(g.areHintsUsed());
      long seedOffset = g.getRandomSeed() - dateStartedMillis;
      if (seedOffset != 0) {
        summary.setSeedOffset(seedOffset);
      }
      if (!g.getFoundTriples().isEmpty()) {
        byte[] replay = CompactReplayCodec.encodeClassic(g);
        if (replay.length > 0) {
          summary.setReplayData(ByteString.copyFrom(replay));
        }
      }
      builder.addClassicGames(summary.build());
    }
    return builder.build().toByteArray();
  }

  public static List<ClassicGame> deserializeClassicCompleted(byte[] data) throws IOException {
    if (data == null || data.length == 0) return Collections.emptyList();
    ClassicCompletedData completedData = ClassicCompletedData.parseFrom(data);
    List<ClassicGame> games = new ArrayList<>(completedData.getClassicGamesCount());
    for (ClassicGameSummary summary : completedData.getClassicGamesList()) {
      long seed = summary.getDateStartedMillis() + summary.getSeedOffset();
      CompactReplayCodec.DecodedReplay replay =
          CompactReplayCodec.decodeClassic(
              seed, summary.getTimeElapsedMillis(), summary.getReplayData().toByteArray());
      games.add(
          new ClassicGame(
              -1,
              seed,
              replay.cardsInPlay,
              replay.tripleFindTimes,
              replay.deck,
              summary.getTimeElapsedMillis(),
              new Date(summary.getDateStartedMillis()),
              Game.GameState.COMPLETED,
              summary.getHintsUsed(),
              replay.foundTriples));
    }
    return games;
  }

  public static byte[] serializeArcadeCompleted(List<ArcadeGame> games) {
    ArcadeCompletedData.Builder builder = ArcadeCompletedData.newBuilder();
    for (ArcadeGame g : games) {
      long dateStartedMillis = g.getDateStarted().getTime();
      ArcadeGameSummary.Builder summary =
          ArcadeGameSummary.newBuilder()
              .setDateStartedMillis(dateStartedMillis)
              .setNumTriplesFound(g.getNumTriplesFound())
              .setHintsUsed(g.areHintsUsed());
      long seedOffset = g.getRandomSeed() - dateStartedMillis;
      if (seedOffset != 0) {
        summary.setSeedOffset(seedOffset);
      }
      if (!g.getFoundTriples().isEmpty()) {
        byte[] replay = CompactReplayCodec.encodeArcade(g);
        if (replay.length > 0) {
          summary.setReplayData(ByteString.copyFrom(replay));
        }
      }
      builder.addArcadeGames(summary.build());
    }
    return builder.build().toByteArray();
  }

  public static List<ArcadeGame> deserializeArcadeCompleted(byte[] data) throws IOException {
    if (data == null || data.length == 0) return Collections.emptyList();
    ArcadeCompletedData completedData = ArcadeCompletedData.parseFrom(data);
    List<ArcadeGame> games = new ArrayList<>(completedData.getArcadeGamesCount());
    for (ArcadeGameSummary summary : completedData.getArcadeGamesList()) {
      long seed = summary.getDateStartedMillis() + summary.getSeedOffset();
      CompactReplayCodec.DecodedReplay replay =
          CompactReplayCodec.decodeArcade(
              seed, summary.getNumTriplesFound(), summary.getReplayData().toByteArray());
      games.add(
          new ArcadeGame(
              -1,
              seed,
              replay.cardsInPlay,
              replay.tripleFindTimes,
              replay.deck,
              ArcadeGame.TIME_LIMIT_MS + 100,
              new Date(summary.getDateStartedMillis()),
              Game.GameState.COMPLETED,
              summary.getNumTriplesFound(),
              summary.getHintsUsed(),
              replay.foundTriples));
    }
    return games;
  }

  public static byte[] serializeDailyCompleted(List<DailyGame> games) {
    DailyCompletedData.Builder builder = DailyCompletedData.newBuilder();
    for (DailyGame g : games) {
      DailyGameSummary.Builder summary =
          DailyGameSummary.newBuilder()
              .setGameDay(g.getGameDay().toString())
              .setTimeElapsedMillis(g.getTimeElapsed())
              .setHintsUsed(g.areHintsUsed())
              .setDateCompletedMillis(
                  g.getDateCompleted() != null ? g.getDateCompleted().getTime() : 0)
              .setNumTriplesFound(g.getNumTriplesFound());
      if (!g.getFoundTriples().isEmpty()) {
        byte[] replay = CompactReplayCodec.encodeDaily(g);
        if (replay.length > 0) {
          summary.setReplayData(ByteString.copyFrom(replay));
        }
      }
      builder.addDailyGames(summary.build());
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
        CompactReplayCodec.DecodedReplay replay =
            CompactReplayCodec.decodeDaily(
                gameDay, summary.getTimeElapsedMillis(), summary.getReplayData().toByteArray());
        games.add(
            new DailyGame(
                -1,
                gameDay.getSeed(),
                replay.cardsInPlay,
                replay.tripleFindTimes,
                replay.deck,
                summary.getTimeElapsedMillis(),
                gameDay.getCalendar().getTime(),
                gameDay,
                Game.GameState.COMPLETED,
                summary.getHintsUsed(),
                replay.foundTriples,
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
        Utils.triplesListFromByteArray(state.getFoundTriples().toByteArray()));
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
}
