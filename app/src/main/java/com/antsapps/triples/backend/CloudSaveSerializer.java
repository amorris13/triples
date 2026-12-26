package com.antsapps.triples.backend;

import com.google.protobuf.ByteString;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

/** Serializes and deserializes game data for cloud storage using Protocol Buffers. */
public class CloudSaveSerializer {
  private static final String TAG = "CloudSaveSerializer";

  /** Serialized payload and metadata produced for completed game snapshots. */
  public static final class SerializationResult {
    public final byte[] data;
    public final int totalGames;
    public final int gamesWithReplay;
    public final int replaysDroppedForSize;
    public final int gamesDroppedForSize;
    public final boolean truncatedForSize;

    public SerializationResult(
        byte[] data,
        int totalGames,
        int gamesWithReplay,
        int replaysDroppedForSize,
        int gamesDroppedForSize,
        boolean truncatedForSize) {
      this.data = data;
      this.totalGames = totalGames;
      this.gamesWithReplay = gamesWithReplay;
      this.replaysDroppedForSize = replaysDroppedForSize;
      this.gamesDroppedForSize = gamesDroppedForSize;
      this.truncatedForSize = truncatedForSize;
    }
  }

  public static byte[] serializeClassicCompleted(List<ClassicGame> games) {
    return serializeClassicCompleted(games, Integer.MAX_VALUE).data;
  }

  public static SerializationResult serializeClassicCompleted(
      List<ClassicGame> games, int maxBytes) {
    List<ClassicGameSummary> summaries = new ArrayList<>(games.size());
    int[] entryWireSizes = new int[games.size()];
    boolean[] hasReplay = new boolean[games.size()];
    int totalSize = 0;
    int gamesWithReplay = 0;

    for (int i = 0; i < games.size(); i++) {
      ClassicGame g = games.get(i);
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
          hasReplay[i] = true;
          gamesWithReplay++;
        }
      }
      ClassicGameSummary built = summary.build();
      summaries.add(built);
      int wireSize = repeatedField1EntryWireSize(built.getSerializedSize());
      entryWireSizes[i] = wireSize;
      totalSize += wireSize;
    }

    int replaysDropped = 0;
    int gamesDropped = 0;
    boolean[] omitted = new boolean[games.size()];

    if (maxBytes > 0 && totalSize > maxBytes) {
      List<Integer> oldestFirst =
          indicesSortedOldestFirst(
              games.size(),
              (a, b) ->
                  Long.compare(
                      games.get(a).getDateStarted().getTime(),
                      games.get(b).getDateStarted().getTime()));

      for (int idx : oldestFirst) {
        if (totalSize <= maxBytes) break;
        if (hasReplay[idx]) {
          ClassicGameSummary stripped = summaries.get(idx).toBuilder().clearReplayData().build();
          int newWireSize = repeatedField1EntryWireSize(stripped.getSerializedSize());
          totalSize -= (entryWireSizes[idx] - newWireSize);
          entryWireSizes[idx] = newWireSize;
          summaries.set(idx, stripped);
          hasReplay[idx] = false;
          replaysDropped++;
          gamesWithReplay--;
        }
      }

      for (int idx : oldestFirst) {
        if (totalSize <= maxBytes) break;
        omitted[idx] = true;
        totalSize -= entryWireSizes[idx];
        gamesDropped++;
      }
    }

    ClassicCompletedData.Builder builder = ClassicCompletedData.newBuilder();
    for (int i = 0; i < summaries.size(); i++) {
      if (!omitted[i]) {
        builder.addClassicGames(summaries.get(i));
      }
    }
    byte[] data = builder.build().toByteArray();
    boolean truncated = replaysDropped > 0 || gamesDropped > 0;
    return new SerializationResult(
        data,
        games.size() - gamesDropped,
        gamesWithReplay,
        replaysDropped,
        gamesDropped,
        truncated);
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
    return serializeArcadeCompleted(games, Integer.MAX_VALUE).data;
  }

  public static SerializationResult serializeArcadeCompleted(List<ArcadeGame> games, int maxBytes) {
    List<ArcadeGameSummary> summaries = new ArrayList<>(games.size());
    int[] entryWireSizes = new int[games.size()];
    boolean[] hasReplay = new boolean[games.size()];
    int totalSize = 0;
    int gamesWithReplay = 0;

    for (int i = 0; i < games.size(); i++) {
      ArcadeGame g = games.get(i);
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
          hasReplay[i] = true;
          gamesWithReplay++;
        }
      }
      ArcadeGameSummary built = summary.build();
      summaries.add(built);
      int wireSize = repeatedField1EntryWireSize(built.getSerializedSize());
      entryWireSizes[i] = wireSize;
      totalSize += wireSize;
    }

    int replaysDropped = 0;
    int gamesDropped = 0;
    boolean[] omitted = new boolean[games.size()];

    if (maxBytes > 0 && totalSize > maxBytes) {
      List<Integer> oldestFirst =
          indicesSortedOldestFirst(
              games.size(),
              (a, b) ->
                  Long.compare(
                      games.get(a).getDateStarted().getTime(),
                      games.get(b).getDateStarted().getTime()));

      for (int idx : oldestFirst) {
        if (totalSize <= maxBytes) break;
        if (hasReplay[idx]) {
          ArcadeGameSummary stripped = summaries.get(idx).toBuilder().clearReplayData().build();
          int newWireSize = repeatedField1EntryWireSize(stripped.getSerializedSize());
          totalSize -= (entryWireSizes[idx] - newWireSize);
          entryWireSizes[idx] = newWireSize;
          summaries.set(idx, stripped);
          hasReplay[idx] = false;
          replaysDropped++;
          gamesWithReplay--;
        }
      }

      for (int idx : oldestFirst) {
        if (totalSize <= maxBytes) break;
        omitted[idx] = true;
        totalSize -= entryWireSizes[idx];
        gamesDropped++;
      }
    }

    ArcadeCompletedData.Builder builder = ArcadeCompletedData.newBuilder();
    for (int i = 0; i < summaries.size(); i++) {
      if (!omitted[i]) {
        builder.addArcadeGames(summaries.get(i));
      }
    }
    byte[] data = builder.build().toByteArray();
    boolean truncated = replaysDropped > 0 || gamesDropped > 0;
    return new SerializationResult(
        data,
        games.size() - gamesDropped,
        gamesWithReplay,
        replaysDropped,
        gamesDropped,
        truncated);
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
    return serializeDailyCompleted(games, Integer.MAX_VALUE).data;
  }

  public static SerializationResult serializeDailyCompleted(List<DailyGame> games, int maxBytes) {
    List<DailyGameSummary> summaries = new ArrayList<>(games.size());
    int[] entryWireSizes = new int[games.size()];
    boolean[] hasReplay = new boolean[games.size()];
    int totalSize = 0;
    int gamesWithReplay = 0;

    for (int i = 0; i < games.size(); i++) {
      DailyGame g = games.get(i);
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
          hasReplay[i] = true;
          gamesWithReplay++;
        }
      }
      DailyGameSummary built = summary.build();
      summaries.add(built);
      int wireSize = repeatedField1EntryWireSize(built.getSerializedSize());
      entryWireSizes[i] = wireSize;
      totalSize += wireSize;
    }

    int replaysDropped = 0;
    int gamesDropped = 0;
    boolean[] omitted = new boolean[games.size()];

    if (maxBytes > 0 && totalSize > maxBytes) {
      List<Integer> oldestFirst =
          indicesSortedOldestFirst(
              games.size(),
              (a, b) -> games.get(a).getGameDay().compareTo(games.get(b).getGameDay()));

      for (int idx : oldestFirst) {
        if (totalSize <= maxBytes) break;
        if (hasReplay[idx]) {
          DailyGameSummary stripped = summaries.get(idx).toBuilder().clearReplayData().build();
          int newWireSize = repeatedField1EntryWireSize(stripped.getSerializedSize());
          totalSize -= (entryWireSizes[idx] - newWireSize);
          entryWireSizes[idx] = newWireSize;
          summaries.set(idx, stripped);
          hasReplay[idx] = false;
          replaysDropped++;
          gamesWithReplay--;
        }
      }

      for (int idx : oldestFirst) {
        if (totalSize <= maxBytes) break;
        omitted[idx] = true;
        totalSize -= entryWireSizes[idx];
        gamesDropped++;
      }
    }

    DailyCompletedData.Builder builder = DailyCompletedData.newBuilder();
    for (int i = 0; i < summaries.size(); i++) {
      if (!omitted[i]) {
        builder.addDailyGames(summaries.get(i));
      }
    }
    byte[] data = builder.build().toByteArray();
    boolean truncated = replaysDropped > 0 || gamesDropped > 0;
    return new SerializationResult(
        data,
        games.size() - gamesDropped,
        gamesWithReplay,
        replaysDropped,
        gamesDropped,
        truncated);
  }

  private static List<Integer> indicesSortedOldestFirst(int count, Comparator<Integer> comparator) {
    List<Integer> indices = new ArrayList<>(count);
    for (int i = 0; i < count; i++) {
      indices.add(i);
    }
    indices.sort(
        (a, b) -> {
          int cmp = comparator.compare(a, b);
          return cmp != 0 ? cmp : Integer.compare(a, b);
        });
    return indices;
  }

  private static int repeatedField1EntryWireSize(int messageSerializedSize) {
    return 1 + varintSize(messageSerializedSize) + messageSerializedSize;
  }

  private static int varintSize(int value) {
    int size = 1;
    int v = value;
    while ((v & ~0x7F) != 0) {
      size++;
      v >>>= 7;
    }
    return size;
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
