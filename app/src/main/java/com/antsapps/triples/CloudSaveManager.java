package com.antsapps.triples;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.antsapps.triples.backend.Application;
import com.antsapps.triples.backend.ArcadeGame;
import com.antsapps.triples.backend.ClassicGame;
import com.antsapps.triples.backend.CloudSaveSerializer;
import com.antsapps.triples.backend.DailyGame;
import com.antsapps.triples.backend.Game;
import com.antsapps.triples.util.AnalyticsUtil;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.games.GamesClientStatusCodes;
import com.google.android.gms.games.PlayGames;
import com.google.android.gms.games.SnapshotsClient;
import com.google.android.gms.games.snapshot.Snapshot;
import com.google.android.gms.games.snapshot.SnapshotMetadata;
import com.google.android.gms.games.snapshot.SnapshotMetadataBuffer;
import com.google.android.gms.games.snapshot.SnapshotMetadataChange;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.TaskCompletionSource;
import com.google.android.gms.tasks.Tasks;
import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;
import com.google.firebase.analytics.FirebaseAnalytics;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class CloudSaveManager {
  private static final String TAG = "CloudSaveManager";

  static final String CLASSIC_COMPLETED = "ClassicCompleted";
  static final String ARCADE_COMPLETED = "ArcadeCompleted";
  static final String DAILY_COMPLETED = "DailyCompleted";
  static final String CLASSIC_CURRENT = "ClassicCurrent";
  static final String ARCADE_CURRENT = "ArcadeCurrent";
  static final String DAILY_CURRENT_PREFIX = "DailyInProgress_";
  static final String DAILY_CURRENT_ANALYTICS_NAME = "DailyInProgress";

  static final int DEFAULT_MAX_SNAPSHOT_BYTES = 3_000_000;
  static final int SNAPSHOT_SAFETY_MARGIN_BYTES = 4096;

  private static volatile int sMaxSnapshotDataBytes = -1;
  private static final Map<String, Integer> sLastLoggedPayloadSize = new ConcurrentHashMap<>();

  private static final ExecutorService DEFAULT_BACKGROUND_EXECUTOR =
      Executors.newSingleThreadExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "CloudSaveWorker");
            thread.setDaemon(true);
            return thread;
          });

  private static final Executor DEFAULT_MAIN_EXECUTOR =
      command -> new Handler(Looper.getMainLooper()).post(command);

  static Executor sBackgroundExecutor = DEFAULT_BACKGROUND_EXECUTOR;
  static Executor sMainExecutor = DEFAULT_MAIN_EXECUTOR;

  static void resetForTesting() {
    sBackgroundExecutor = DEFAULT_BACKGROUND_EXECUTOR;
    sMainExecutor = DEFAULT_MAIN_EXECUTOR;
    sMaxSnapshotDataBytes = -1;
    sLastLoggedPayloadSize.clear();
  }

  interface AnalyticsLogger {
    void logSnapshot(
        String snapshotName,
        String operation,
        int payloadBytes,
        int maxBytes,
        int gameCount,
        int replayCount,
        int replaysDropped,
        int gamesDropped,
        boolean truncated);

    void logError(
        String snapshotName, String operation, int errorCode, String errorType, int payloadBytes);
  }

  static AnalyticsLogger createAnalyticsLogger(Context appContext) {
    FirebaseAnalytics analytics = null;
    try {
      analytics = FirebaseAnalytics.getInstance(appContext);
    } catch (Exception e) {
      Log.w(TAG, "FirebaseAnalytics unavailable for cloud save telemetry", e);
    }
    final FirebaseAnalytics finalAnalytics = analytics;
    return new AnalyticsLogger() {
      @Override
      public void logSnapshot(
          String snapshotName,
          String operation,
          int payloadBytes,
          int maxBytes,
          int gameCount,
          int replayCount,
          int replaysDropped,
          int gamesDropped,
          boolean truncated) {
        AnalyticsUtil.logCloudSaveSnapshot(
            finalAnalytics,
            snapshotName,
            operation,
            payloadBytes,
            maxBytes,
            gameCount,
            replayCount,
            replaysDropped,
            gamesDropped,
            truncated);
      }

      @Override
      public void logError(
          String snapshotName,
          String operation,
          int errorCode,
          String errorType,
          int payloadBytes) {
        AnalyticsUtil.logCloudSaveError(
            finalAnalytics, snapshotName, operation, errorCode, errorType, payloadBytes);
      }
    };
  }

  static String normalizeSnapshotNameForAnalytics(String snapshotName) {
    if (snapshotName != null && snapshotName.startsWith(DAILY_CURRENT_PREFIX)) {
      return DAILY_CURRENT_ANALYTICS_NAME;
    }
    return snapshotName;
  }

  static int effectiveSnapshotBudget(int maxDataSize) {
    return maxDataSize > SNAPSHOT_SAFETY_MARGIN_BYTES * 2
        ? maxDataSize - SNAPSHOT_SAFETY_MARGIN_BYTES
        : maxDataSize;
  }

  static void maybeLogSnapshotStats(
      AnalyticsLogger logger,
      String snapshotName,
      String operation,
      int payloadBytes,
      int maxBytes,
      int gameCount,
      int replayCount,
      int replaysDropped,
      int gamesDropped,
      boolean truncated) {
    if (logger == null) return;
    String normalized = normalizeSnapshotNameForAnalytics(snapshotName);
    boolean shouldLog;
    synchronized (sLastLoggedPayloadSize) {
      Integer previous = sLastLoggedPayloadSize.get(normalized);
      shouldLog = truncated || previous == null || previous != payloadBytes;
      if (shouldLog) {
        sLastLoggedPayloadSize.put(normalized, payloadBytes);
      }
    }
    if (shouldLog) {
      logger.logSnapshot(
          normalized,
          operation,
          payloadBytes,
          maxBytes,
          gameCount,
          replayCount,
          replaysDropped,
          gamesDropped,
          truncated);
    }
  }

  static Task<Integer> fetchMaxSnapshotBytes(SnapshotsClient snapshotsClient) {
    int cached = sMaxSnapshotDataBytes;
    if (cached > 0) {
      return Tasks.forResult(cached);
    }
    return snapshotsClient
        .getMaxDataSize()
        .continueWith(
            sBackgroundExecutor,
            task -> {
              if (task.isSuccessful() && task.getResult() != null && task.getResult() > 0) {
                sMaxSnapshotDataBytes = task.getResult();
                return task.getResult();
              }
              Log.w(
                  TAG,
                  "Falling back to default max snapshot size: " + DEFAULT_MAX_SNAPSHOT_BYTES,
                  task.getException());
              return DEFAULT_MAX_SNAPSHOT_BYTES;
            });
  }

  public static void saveAll(final Activity activity, final Application application) {
    Log.d(TAG, "saveAll");
    final Context appContext = activity.getApplicationContext();
    PlayGames.getGamesSignInClient(activity)
        .isAuthenticated()
        .addOnCompleteListener(
            task -> {
              boolean isAuthenticated = (task.isSuccessful() && task.getResult().isAuthenticated());
              if (isAuthenticated) {
                doSaveAll(
                    PlayGames.getSnapshotsClient(activity),
                    application,
                    createAnalyticsLogger(appContext));
              } else {
                Log.d(TAG, "saveAll: not authenticated, skipping");
              }
            });
  }

  static void doSaveAll(
      final SnapshotsClient snapshotsClient,
      final Application application,
      final AnalyticsLogger analyticsLogger) {
    // Capture completed lists and serialize small mutable in-progress games on the main thread
    // before handing completed game replay encoding and snapshot I/O to the background executor.
    final List<ClassicGame> classicCompleted =
        Lists.newArrayList(application.getCompletedClassicGames());
    final List<ArcadeGame> arcadeCompleted =
        Lists.newArrayList(application.getCompletedArcadeGames());
    final List<DailyGame> dailyCompleted = Lists.newArrayList(application.getCompletedDailyGames());

    final ClassicGame classicCurrent =
        Iterables.getFirst(application.getCurrentClassicGames(), null);
    final byte[] classicCurrentBytes =
        classicCurrent != null
            ? CloudSaveSerializer.serializeClassicGameState(classicCurrent)
            : null;

    final ArcadeGame arcadeCurrent = Iterables.getFirst(application.getCurrentArcadeGames(), null);
    final byte[] arcadeCurrentBytes =
        arcadeCurrent != null ? CloudSaveSerializer.serializeArcadeGameState(arcadeCurrent) : null;

    final Map<String, byte[]> dailyCurrentBytes = new LinkedHashMap<>();
    for (DailyGame dailyCurrent : application.getCurrentDailyGames()) {
      dailyCurrentBytes.put(
          DAILY_CURRENT_PREFIX + dailyCurrent.getGameDay().toString(),
          CloudSaveSerializer.serializeDailyGameState(dailyCurrent));
    }

    fetchMaxSnapshotBytes(snapshotsClient)
        .addOnCompleteListener(
            sBackgroundExecutor,
            maxTask -> {
              int maxBytes =
                  (maxTask.isSuccessful() && maxTask.getResult() != null)
                      ? maxTask.getResult()
                      : DEFAULT_MAX_SNAPSHOT_BYTES;
              int budget = effectiveSnapshotBudget(maxBytes);

              saveCompletedInBackground(
                  snapshotsClient,
                  CLASSIC_COMPLETED,
                  () -> CloudSaveSerializer.serializeClassicCompleted(classicCompleted, budget),
                  maxBytes,
                  analyticsLogger);
              saveCompletedInBackground(
                  snapshotsClient,
                  ARCADE_COMPLETED,
                  () -> CloudSaveSerializer.serializeArcadeCompleted(arcadeCompleted, budget),
                  maxBytes,
                  analyticsLogger);
              saveCompletedInBackground(
                  snapshotsClient,
                  DAILY_COMPLETED,
                  () -> CloudSaveSerializer.serializeDailyCompleted(dailyCompleted, budget),
                  maxBytes,
                  analyticsLogger);

              if (classicCurrentBytes != null) {
                saveBytesToCloud(
                    snapshotsClient,
                    CLASSIC_CURRENT,
                    classicCurrentBytes,
                    analyticsLogger,
                    null,
                    maxBytes);
              }
              if (arcadeCurrentBytes != null) {
                saveBytesToCloud(
                    snapshotsClient,
                    ARCADE_CURRENT,
                    arcadeCurrentBytes,
                    analyticsLogger,
                    null,
                    maxBytes);
              }
              for (Map.Entry<String, byte[]> entry : dailyCurrentBytes.entrySet()) {
                saveBytesToCloud(
                    snapshotsClient,
                    entry.getKey(),
                    entry.getValue(),
                    analyticsLogger,
                    null,
                    maxBytes);
              }
            });
  }

  private interface CompletedSerializer {
    CloudSaveSerializer.SerializationResult serialize();
  }

  private static void saveCompletedInBackground(
      final SnapshotsClient snapshotsClient,
      final String snapshotName,
      final CompletedSerializer serializer,
      final int maxBytes,
      final AnalyticsLogger analyticsLogger) {
    Tasks.call(sBackgroundExecutor, serializer::serialize)
        .addOnCompleteListener(
            sBackgroundExecutor,
            serializeTask -> {
              if (serializeTask.isSuccessful() && serializeTask.getResult() != null) {
                saveSerializedCompletedToCloud(
                    snapshotsClient,
                    snapshotName,
                    serializeTask.getResult(),
                    maxBytes,
                    analyticsLogger);
              } else {
                handleSnapshotError(
                    analyticsLogger,
                    snapshotName,
                    "serialize_save",
                    serializeTask.getException(),
                    -1);
              }
            });
  }

  static void saveSerializedCompletedToCloud(
      final SnapshotsClient snapshotsClient,
      final String snapshotName,
      final CloudSaveSerializer.SerializationResult result,
      final int maxBytes,
      final AnalyticsLogger analyticsLogger) {
    saveBytesToCloud(snapshotsClient, snapshotName, result.data, analyticsLogger, result, maxBytes);
  }

  private static void saveBytesToCloud(
      final SnapshotsClient snapshotsClient,
      final String snapshotName,
      final byte[] data,
      final AnalyticsLogger analyticsLogger,
      final CloudSaveSerializer.SerializationResult completedResult,
      final int maxBytes) {
    snapshotsClient
        .open(snapshotName, true, SnapshotsClient.RESOLUTION_POLICY_MOST_RECENTLY_MODIFIED)
        .addOnCompleteListener(
            sBackgroundExecutor,
            task -> {
              if (!task.isSuccessful()) {
                handleSnapshotError(
                    analyticsLogger, snapshotName, "open_save", task.getException(), data.length);
                return;
              }
              SnapshotsClient.DataOrConflict<Snapshot> dataOrConflict = task.getResult();
              Snapshot snapshot = dataOrConflict != null ? dataOrConflict.getData() : null;
              if (snapshot == null) {
                handleSnapshotError(
                    analyticsLogger,
                    snapshotName,
                    "open_save",
                    new IOException("Opened snapshot was null"),
                    data.length);
                return;
              }
              try {
                boolean wrote = snapshot.getSnapshotContents().writeBytes(data);
                if (!wrote) {
                  Log.e(TAG, "Failed writing bytes for save " + snapshotName);
                  if (analyticsLogger != null) {
                    analyticsLogger.logError(
                        normalizeSnapshotNameForAnalytics(snapshotName),
                        "write_save",
                        -1,
                        "WriteFailed",
                        data.length);
                  }
                  snapshotsClient.discardAndClose(snapshot);
                  return;
                }
                SnapshotMetadataChange metadataChange =
                    new SnapshotMetadataChange.Builder()
                        .setDescription("Triples Game Data: " + snapshotName)
                        .build();
                snapshotsClient
                    .commitAndClose(snapshot, metadataChange)
                    .addOnCompleteListener(
                        sMainExecutor,
                        commitTask -> {
                          if (commitTask.isSuccessful()) {
                            Log.d(TAG, "Cloud save successful: " + snapshotName);
                            if (completedResult != null) {
                              maybeLogSnapshotStats(
                                  analyticsLogger,
                                  snapshotName,
                                  "save",
                                  data.length,
                                  maxBytes,
                                  completedResult.totalGames,
                                  completedResult.gamesWithReplay,
                                  completedResult.replaysDroppedForSize,
                                  completedResult.gamesDroppedForSize,
                                  completedResult.truncatedForSize);
                            }
                          } else {
                            handleSnapshotError(
                                analyticsLogger,
                                snapshotName,
                                "commit_save",
                                commitTask.getException(),
                                data.length);
                          }
                        });
              } catch (RuntimeException e) {
                handleSnapshotError(analyticsLogger, snapshotName, "write_save", e, data.length);
                snapshotsClient.discardAndClose(snapshot);
              }
            });
  }

  public static Task<Void> syncAll(final Activity activity, final Application application) {
    Log.d(TAG, "syncAll");
    final Context appContext = activity.getApplicationContext();
    TaskCompletionSource<Void> tcs = new TaskCompletionSource<>();
    PlayGames.getGamesSignInClient(activity)
        .isAuthenticated()
        .addOnCompleteListener(
            task -> {
              boolean isAuthenticated = (task.isSuccessful() && task.getResult().isAuthenticated());
              if (isAuthenticated) {
                doSyncAll(
                        PlayGames.getSnapshotsClient(activity),
                        application,
                        createAnalyticsLogger(appContext))
                    .addOnCompleteListener(
                        t -> {
                          if (t.isSuccessful()) {
                            tcs.setResult(null);
                          } else {
                            tcs.setException(t.getException());
                          }
                        });
              } else {
                Log.d(TAG, "syncAll: not authenticated, skipping");
                tcs.setResult(null);
              }
            });
    return tcs.getTask();
  }

  interface SyncHandler<T, S> {
    T deserializeInBackground(byte[] cloudBytes) throws IOException;

    boolean mergeOnMainThread(T cloudData);

    S captureLocalForUploadOnMainThread();

    CloudSaveSerializer.SerializationResult serializeInBackground(S localSnapshot, int budget);

    boolean isCompletedSnapshot();

    int countGames(T cloudData);

    int countReplays(T cloudData);
  }

  static SyncHandler<List<ClassicGame>, List<ClassicGame>> classicCompletedHandler(
      final Application application) {
    return new SyncHandler<List<ClassicGame>, List<ClassicGame>>() {
      @Override
      public List<ClassicGame> deserializeInBackground(byte[] cloudBytes) throws IOException {
        return CloudSaveSerializer.deserializeClassicCompleted(cloudBytes);
      }

      @Override
      public boolean mergeOnMainThread(List<ClassicGame> cloudData) {
        return application.mergeClassicCompleted(cloudData);
      }

      @Override
      public List<ClassicGame> captureLocalForUploadOnMainThread() {
        return Lists.newArrayList(application.getCompletedClassicGames());
      }

      @Override
      public CloudSaveSerializer.SerializationResult serializeInBackground(
          List<ClassicGame> localSnapshot, int budget) {
        return CloudSaveSerializer.serializeClassicCompleted(localSnapshot, budget);
      }

      @Override
      public boolean isCompletedSnapshot() {
        return true;
      }

      @Override
      public int countGames(List<ClassicGame> cloudData) {
        return cloudData.size();
      }

      @Override
      public int countReplays(List<ClassicGame> cloudData) {
        int count = 0;
        for (ClassicGame game : cloudData) {
          if (!game.getFoundTriples().isEmpty()) {
            count++;
          }
        }
        return count;
      }
    };
  }

  private static SyncHandler<List<ArcadeGame>, List<ArcadeGame>> arcadeCompletedHandler(
      final Application application) {
    return new SyncHandler<List<ArcadeGame>, List<ArcadeGame>>() {
      @Override
      public List<ArcadeGame> deserializeInBackground(byte[] cloudBytes) throws IOException {
        return CloudSaveSerializer.deserializeArcadeCompleted(cloudBytes);
      }

      @Override
      public boolean mergeOnMainThread(List<ArcadeGame> cloudData) {
        return application.mergeArcadeCompleted(cloudData);
      }

      @Override
      public List<ArcadeGame> captureLocalForUploadOnMainThread() {
        return Lists.newArrayList(application.getCompletedArcadeGames());
      }

      @Override
      public CloudSaveSerializer.SerializationResult serializeInBackground(
          List<ArcadeGame> localSnapshot, int budget) {
        return CloudSaveSerializer.serializeArcadeCompleted(localSnapshot, budget);
      }

      @Override
      public boolean isCompletedSnapshot() {
        return true;
      }

      @Override
      public int countGames(List<ArcadeGame> cloudData) {
        return cloudData.size();
      }

      @Override
      public int countReplays(List<ArcadeGame> cloudData) {
        int count = 0;
        for (ArcadeGame game : cloudData) {
          if (!game.getFoundTriples().isEmpty()) {
            count++;
          }
        }
        return count;
      }
    };
  }

  private static SyncHandler<List<DailyGame>, List<DailyGame>> dailyCompletedHandler(
      final Application application) {
    return new SyncHandler<List<DailyGame>, List<DailyGame>>() {
      @Override
      public List<DailyGame> deserializeInBackground(byte[] cloudBytes) throws IOException {
        return CloudSaveSerializer.deserializeDailyCompleted(cloudBytes);
      }

      @Override
      public boolean mergeOnMainThread(List<DailyGame> cloudData) {
        return application.mergeDailyCompleted(cloudData);
      }

      @Override
      public List<DailyGame> captureLocalForUploadOnMainThread() {
        return Lists.newArrayList(application.getCompletedDailyGames());
      }

      @Override
      public CloudSaveSerializer.SerializationResult serializeInBackground(
          List<DailyGame> localSnapshot, int budget) {
        return CloudSaveSerializer.serializeDailyCompleted(localSnapshot, budget);
      }

      @Override
      public boolean isCompletedSnapshot() {
        return true;
      }

      @Override
      public int countGames(List<DailyGame> cloudData) {
        return cloudData.size();
      }

      @Override
      public int countReplays(List<DailyGame> cloudData) {
        int count = 0;
        for (DailyGame game : cloudData) {
          if (!game.getFoundTriples().isEmpty()) {
            count++;
          }
        }
        return count;
      }
    };
  }

  private static SyncHandler<ClassicGame, byte[]> classicCurrentHandler(
      final Application application) {
    return new SyncHandler<ClassicGame, byte[]>() {
      @Override
      public ClassicGame deserializeInBackground(byte[] cloudBytes) throws IOException {
        return CloudSaveSerializer.deserializeClassicGameState(cloudBytes);
      }

      @Override
      public boolean mergeOnMainThread(ClassicGame cloudData) {
        return application.mergeClassicCurrent(cloudData);
      }

      @Override
      public byte[] captureLocalForUploadOnMainThread() {
        ClassicGame game = Iterables.getFirst(application.getCurrentClassicGames(), null);
        return game != null ? CloudSaveSerializer.serializeClassicGameState(game) : null;
      }

      @Override
      public CloudSaveSerializer.SerializationResult serializeInBackground(
          byte[] localSnapshot, int budget) {
        return new CloudSaveSerializer.SerializationResult(localSnapshot, 1, 0, 0, 0, false);
      }

      @Override
      public boolean isCompletedSnapshot() {
        return false;
      }

      @Override
      public int countGames(ClassicGame cloudData) {
        return 1;
      }

      @Override
      public int countReplays(ClassicGame cloudData) {
        return 0;
      }
    };
  }

  private static SyncHandler<ArcadeGame, byte[]> arcadeCurrentHandler(
      final Application application) {
    return new SyncHandler<ArcadeGame, byte[]>() {
      @Override
      public ArcadeGame deserializeInBackground(byte[] cloudBytes) throws IOException {
        return CloudSaveSerializer.deserializeArcadeGameState(cloudBytes);
      }

      @Override
      public boolean mergeOnMainThread(ArcadeGame cloudData) {
        return application.mergeArcadeCurrent(cloudData);
      }

      @Override
      public byte[] captureLocalForUploadOnMainThread() {
        ArcadeGame game = Iterables.getFirst(application.getCurrentArcadeGames(), null);
        return game != null ? CloudSaveSerializer.serializeArcadeGameState(game) : null;
      }

      @Override
      public CloudSaveSerializer.SerializationResult serializeInBackground(
          byte[] localSnapshot, int budget) {
        return new CloudSaveSerializer.SerializationResult(localSnapshot, 1, 0, 0, 0, false);
      }

      @Override
      public boolean isCompletedSnapshot() {
        return false;
      }

      @Override
      public int countGames(ArcadeGame cloudData) {
        return 1;
      }

      @Override
      public int countReplays(ArcadeGame cloudData) {
        return 0;
      }
    };
  }

  private static SyncHandler<DailyGame, byte[]> dailyCurrentHandler(
      final Application application, final String snapshotName) {
    return new SyncHandler<DailyGame, byte[]>() {
      @Override
      public DailyGame deserializeInBackground(byte[] cloudBytes) throws IOException {
        return CloudSaveSerializer.deserializeDailyGameState(cloudBytes);
      }

      @Override
      public boolean mergeOnMainThread(DailyGame cloudData) {
        return application.mergeDailyCurrent(cloudData);
      }

      @Override
      public byte[] captureLocalForUploadOnMainThread() {
        try {
          DailyGame.Day gameDay =
              DailyGame.Day.fromString(snapshotName.substring(DAILY_CURRENT_PREFIX.length()));
          DailyGame game = application.getDailyGameByGameDay(gameDay);
          return (game != null && game.getGameState() != Game.GameState.COMPLETED)
              ? CloudSaveSerializer.serializeDailyGameState(game)
              : null;
        } catch (IllegalArgumentException e) {
          Log.e(TAG, "Error parsing daily game day from snapshot name: " + snapshotName, e);
          return null;
        }
      }

      @Override
      public CloudSaveSerializer.SerializationResult serializeInBackground(
          byte[] localSnapshot, int budget) {
        return new CloudSaveSerializer.SerializationResult(localSnapshot, 1, 0, 0, 0, false);
      }

      @Override
      public boolean isCompletedSnapshot() {
        return false;
      }

      @Override
      public int countGames(DailyGame cloudData) {
        return 1;
      }

      @Override
      public int countReplays(DailyGame cloudData) {
        return 0;
      }
    };
  }

  static Task<Void> doSyncAll(
      final SnapshotsClient snapshotsClient,
      final Application application,
      final AnalyticsLogger analyticsLogger) {
    return fetchMaxSnapshotBytes(snapshotsClient)
        .continueWithTask(
            sBackgroundExecutor,
            maxTask -> {
              int maxBytes =
                  (maxTask.isSuccessful() && maxTask.getResult() != null)
                      ? maxTask.getResult()
                      : DEFAULT_MAX_SNAPSHOT_BYTES;
              int budget = effectiveSnapshotBudget(maxBytes);
              List<Task<?>> tasks = new ArrayList<>();

              tasks.add(
                  syncFile(
                      snapshotsClient,
                      CLASSIC_COMPLETED,
                      classicCompletedHandler(application),
                      maxBytes,
                      budget,
                      analyticsLogger));
              tasks.add(
                  syncFile(
                      snapshotsClient,
                      ARCADE_COMPLETED,
                      arcadeCompletedHandler(application),
                      maxBytes,
                      budget,
                      analyticsLogger));
              tasks.add(
                  syncFile(
                      snapshotsClient,
                      DAILY_COMPLETED,
                      dailyCompletedHandler(application),
                      maxBytes,
                      budget,
                      analyticsLogger));
              tasks.add(
                  syncFile(
                      snapshotsClient,
                      CLASSIC_CURRENT,
                      classicCurrentHandler(application),
                      maxBytes,
                      budget,
                      analyticsLogger));
              tasks.add(
                  syncFile(
                      snapshotsClient,
                      ARCADE_CURRENT,
                      arcadeCurrentHandler(application),
                      maxBytes,
                      budget,
                      analyticsLogger));

              // Sync all DailyCurrent files
              TaskCompletionSource<Void> dailyTcs = new TaskCompletionSource<>();
              tasks.add(dailyTcs.getTask());

              snapshotsClient
                  .load(true)
                  .addOnCompleteListener(
                      sBackgroundExecutor,
                      task -> {
                        if (task.isSuccessful()) {
                          SnapshotMetadataBuffer buffer = task.getResult().get();
                          List<Task<?>> dailyTasks = new ArrayList<>();
                          try {
                            for (SnapshotMetadata metadata : buffer) {
                              String name = metadata.getUniqueName();
                              if (name.startsWith(DAILY_CURRENT_PREFIX)) {
                                dailyTasks.add(
                                    syncFile(
                                        snapshotsClient,
                                        name,
                                        dailyCurrentHandler(application, name),
                                        maxBytes,
                                        budget,
                                        analyticsLogger));
                              }
                            }
                            Tasks.whenAll(dailyTasks)
                                .addOnCompleteListener(
                                    sBackgroundExecutor, t -> dailyTcs.setResult(null));
                          } finally {
                            buffer.release();
                          }
                        } else {
                          handleSnapshotError(
                              analyticsLogger,
                              DAILY_CURRENT_ANALYTICS_NAME,
                              "load_sync",
                              task.getException(),
                              -1);
                          dailyTcs.setResult(null);
                        }
                      });

              return Tasks.whenAll(tasks);
            });
  }

  static <T, S> Task<Void> syncFile(
      final SnapshotsClient snapshotsClient,
      final String snapshotName,
      final SyncHandler<T, S> handler,
      final int maxBytes,
      final int budget,
      final AnalyticsLogger analyticsLogger) {
    TaskCompletionSource<Void> tcs = new TaskCompletionSource<>();
    snapshotsClient
        .open(snapshotName, true, SnapshotsClient.RESOLUTION_POLICY_MOST_RECENTLY_MODIFIED)
        .addOnCompleteListener(
            sBackgroundExecutor,
            task -> {
              if (!task.isSuccessful()) {
                handleSnapshotError(
                    analyticsLogger, snapshotName, "open_sync", task.getException(), -1);
                tcs.setResult(null);
                return;
              }
              SnapshotsClient.DataOrConflict<Snapshot> dataOrConflict = task.getResult();
              final Snapshot snapshot = dataOrConflict != null ? dataOrConflict.getData() : null;
              if (snapshot == null) {
                handleSnapshotError(
                    analyticsLogger,
                    snapshotName,
                    "open_sync",
                    new IOException("Opened snapshot was null"),
                    -1);
                tcs.setResult(null);
                return;
              }

              final byte[] cloudBytes;
              final T cloudData;
              try {
                byte[] rawBytes = snapshot.getSnapshotContents().readFully();
                cloudBytes = rawBytes != null ? rawBytes : new byte[0];
                cloudData = handler.deserializeInBackground(cloudBytes);
              } catch (IOException | RuntimeException e) {
                Log.e(TAG, "Error reading/deserializing cloud data for " + snapshotName, e);
                handleSnapshotError(analyticsLogger, snapshotName, "read_sync", e, -1);
                snapshotsClient.discardAndClose(snapshot);
                tcs.setResult(null);
                return;
              }

              sMainExecutor.execute(
                  () -> {
                    final boolean changed;
                    final S localSnapshot;
                    try {
                      changed = handler.mergeOnMainThread(cloudData);
                      if (!changed) {
                        snapshotsClient.discardAndClose(snapshot);
                        if (handler.isCompletedSnapshot()) {
                          maybeLogSnapshotStats(
                              analyticsLogger,
                              snapshotName,
                              "sync",
                              cloudBytes.length,
                              maxBytes,
                              handler.countGames(cloudData),
                              handler.countReplays(cloudData),
                              0,
                              0,
                              false);
                        }
                        Log.d(TAG, "Cloud sync successful: " + snapshotName + ". Changed: false");
                        tcs.setResult(null);
                        return;
                      }
                      localSnapshot = handler.captureLocalForUploadOnMainThread();
                    } catch (RuntimeException e) {
                      handleSnapshotError(
                          analyticsLogger, snapshotName, "merge_sync", e, cloudBytes.length);
                      snapshotsClient.discardAndClose(snapshot);
                      tcs.setResult(null);
                      return;
                    }

                    if (localSnapshot == null) {
                      snapshotsClient
                          .delete(snapshot.getMetadata())
                          .addOnCompleteListener(
                              sMainExecutor,
                              delTask -> {
                                if (!delTask.isSuccessful()) {
                                  handleSnapshotError(
                                      analyticsLogger,
                                      snapshotName,
                                      "delete_sync",
                                      delTask.getException(),
                                      -1);
                                } else {
                                  Log.d(TAG, "Cloud delete successful: " + snapshotName);
                                }
                                tcs.setResult(null);
                              });
                      return;
                    }

                    sBackgroundExecutor.execute(
                        () -> {
                          final CloudSaveSerializer.SerializationResult result;
                          try {
                            result = handler.serializeInBackground(localSnapshot, budget);
                          } catch (RuntimeException e) {
                            handleSnapshotError(
                                analyticsLogger, snapshotName, "serialize_sync", e, -1);
                            snapshotsClient.discardAndClose(snapshot);
                            tcs.setResult(null);
                            return;
                          }

                          if (Arrays.equals(cloudBytes, result.data)) {
                            snapshotsClient.discardAndClose(snapshot);
                            if (handler.isCompletedSnapshot()) {
                              maybeLogSnapshotStats(
                                  analyticsLogger,
                                  snapshotName,
                                  "sync",
                                  result.data.length,
                                  maxBytes,
                                  result.totalGames,
                                  result.gamesWithReplay,
                                  result.replaysDroppedForSize,
                                  result.gamesDroppedForSize,
                                  result.truncatedForSize);
                            }
                            Log.d(
                                TAG,
                                "Cloud sync skipped upload (identical payload): " + snapshotName);
                            tcs.setResult(null);
                            return;
                          }

                          try {
                            boolean wrote = snapshot.getSnapshotContents().writeBytes(result.data);
                            if (!wrote) {
                              Log.e(TAG, "Failed writing bytes for sync " + snapshotName);
                              if (analyticsLogger != null) {
                                analyticsLogger.logError(
                                    normalizeSnapshotNameForAnalytics(snapshotName),
                                    "write_sync",
                                    -1,
                                    "WriteFailed",
                                    result.data.length);
                              }
                              snapshotsClient.discardAndClose(snapshot);
                              tcs.setResult(null);
                              return;
                            }
                            SnapshotMetadataChange metadataChange =
                                new SnapshotMetadataChange.Builder()
                                    .setDescription("Triples Game Data: " + snapshotName)
                                    .build();
                            snapshotsClient
                                .commitAndClose(snapshot, metadataChange)
                                .addOnCompleteListener(
                                    sMainExecutor,
                                    commitTask -> {
                                      if (commitTask.isSuccessful()) {
                                        Log.d(
                                            TAG,
                                            "Cloud sync successful: "
                                                + snapshotName
                                                + ". Changed: true");
                                        if (handler.isCompletedSnapshot()) {
                                          maybeLogSnapshotStats(
                                              analyticsLogger,
                                              snapshotName,
                                              "sync_upload",
                                              result.data.length,
                                              maxBytes,
                                              result.totalGames,
                                              result.gamesWithReplay,
                                              result.replaysDroppedForSize,
                                              result.gamesDroppedForSize,
                                              result.truncatedForSize);
                                        }
                                      } else {
                                        handleSnapshotError(
                                            analyticsLogger,
                                            snapshotName,
                                            "commit_sync",
                                            commitTask.getException(),
                                            result.data.length);
                                      }
                                      tcs.setResult(null);
                                    });
                          } catch (RuntimeException e) {
                            handleSnapshotError(
                                analyticsLogger, snapshotName, "write_sync", e, result.data.length);
                            snapshotsClient.discardAndClose(snapshot);
                            tcs.setResult(null);
                          }
                        });
                  });
            });
    return tcs.getTask();
  }

  static void handleSnapshotError(
      AnalyticsLogger logger,
      String snapshotName,
      String operation,
      Exception exception,
      int payloadBytes) {
    if (exception instanceof ApiException) {
      ApiException apiException = (ApiException) exception;
      if (apiException.getStatusCode() == GamesClientStatusCodes.SIGN_IN_REQUIRED) {
        Log.w(
            TAG,
            "Cloud " + operation + " " + snapshotName + " skipped: User is not fully signed in.");
        return;
      }
    }
    Log.e(TAG, "Error during " + operation + " for snapshot " + snapshotName, exception);
    if (logger != null) {
      int errorCode =
          (exception instanceof ApiException) ? ((ApiException) exception).getStatusCode() : -1;
      String errorType = exception != null ? exception.getClass().getSimpleName() : "Unknown";
      logger.logError(
          normalizeSnapshotNameForAnalytics(snapshotName),
          operation,
          errorCode,
          errorType,
          payloadBytes);
    }
  }

  public static void deleteFromCloud(final Activity activity) {
    Log.d(TAG, "deleteFromCloud");
    PlayGames.getGamesSignInClient(activity)
        .isAuthenticated()
        .addOnCompleteListener(
            task -> {
              boolean isAuthenticated = (task.isSuccessful() && task.getResult().isAuthenticated());
              if (isAuthenticated) {
                SnapshotsClient snapshotsClient = PlayGames.getSnapshotsClient(activity);
                snapshotsClient
                    .load(true)
                    .addOnCompleteListener(
                        loadTask -> {
                          if (loadTask.isSuccessful()) {
                            SnapshotMetadataBuffer buffer = loadTask.getResult().get();
                            try {
                              for (SnapshotMetadata metadata : buffer) {
                                snapshotsClient.delete(metadata);
                              }
                              Log.d(TAG, "All cloud data deleted successfully");
                            } finally {
                              buffer.release();
                            }
                          } else {
                            Log.e(
                                TAG,
                                "Error loading snapshots for deletion",
                                loadTask.getException());
                          }
                        });
              } else {
                Log.d(TAG, "deleteFromCloud: not authenticated, skipping");
              }
            });
  }
}
