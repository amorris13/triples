package com.antsapps.triples;

import static com.google.common.truth.Truth.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.antsapps.triples.backend.Application;
import com.antsapps.triples.backend.ArcadeGame;
import com.antsapps.triples.backend.Card;
import com.antsapps.triples.backend.ClassicGame;
import com.antsapps.triples.backend.CloudSaveSerializer;
import com.antsapps.triples.backend.Deck;
import com.antsapps.triples.backend.Game;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.Status;
import com.google.android.gms.games.SnapshotsClient;
import com.google.android.gms.games.snapshot.Snapshot;
import com.google.android.gms.games.snapshot.SnapshotContents;
import com.google.android.gms.games.snapshot.SnapshotMetadata;
import com.google.android.gms.games.snapshot.SnapshotMetadataChange;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.common.collect.Lists;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 36)
public class CloudSaveManagerTest {

  @After
  public void tearDown() {
    CloudSaveManager.resetForTesting();
  }

  @Test
  public void testMergeNewGames() {
    Application application = mock(Application.class);

    // Setup local games
    ClassicGame localClassic =
        new ClassicGame(
            1,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            0,
            new Date(1000),
            Game.GameState.COMPLETED,
            false,
            Lists.newArrayList());
    when(application.getCompletedClassicGames()).thenReturn(Lists.newArrayList(localClassic));

    ArcadeGame localArcade =
        new ArcadeGame(
            2,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            0,
            new Date(2000),
            Game.GameState.COMPLETED,
            10,
            false,
            Lists.newArrayList());
    when(application.getCompletedArcadeGames()).thenReturn(Lists.newArrayList(localArcade));

    // Setup cloud data
    ClassicGame cloudClassicNew =
        new ClassicGame(
            -1,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            0,
            new Date(3000),
            Game.GameState.COMPLETED,
            false,
            Lists.newArrayList());
    ClassicGame cloudClassicExisting =
        new ClassicGame(
            -1,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            0,
            new Date(1000),
            Game.GameState.COMPLETED,
            false,
            Lists.newArrayList());

    ArcadeGame cloudArcadeNew =
        new ArcadeGame(
            -1,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            0,
            new Date(4000),
            Game.GameState.COMPLETED,
            15,
            false,
            Lists.newArrayList());

    when(application.mergeClassicCompleted(
            Lists.newArrayList(cloudClassicNew, cloudClassicExisting)))
        .thenCallRealMethod();
    when(application.mergeArcadeCompleted(Lists.newArrayList(cloudArcadeNew))).thenCallRealMethod();

    boolean changedClassic =
        application.mergeClassicCompleted(
            Lists.newArrayList(cloudClassicNew, cloudClassicExisting));
    boolean changedArcade = application.mergeArcadeCompleted(Lists.newArrayList(cloudArcadeNew));

    assertThat(changedClassic).isFalse();
    assertThat(changedArcade).isTrue();
    verify(application).addClassicGame(cloudClassicNew);
    verify(application).addArcadeGame(cloudArcadeNew);
  }

  @Test
  public void testSyncFile_runsDecodeAndIoOffMainThreadAndMergeOnMainThread() throws Exception {
    ExecutorService bgExecutor = namedExecutor("test-bg-worker");
    ExecutorService mainExecutor = namedExecutor("test-main-thread");
    CloudSaveManager.sBackgroundExecutor = bgExecutor;
    CloudSaveManager.sMainExecutor = mainExecutor;
    try {
      AtomicReference<String> readThread = new AtomicReference<>();
      AtomicReference<String> deserializeThread = new AtomicReference<>();
      AtomicReference<String> mergeThread = new AtomicReference<>();
      AtomicReference<String> captureThread = new AtomicReference<>();
      AtomicReference<String> serializeThread = new AtomicReference<>();
      AtomicReference<String> writeThread = new AtomicReference<>();

      SnapshotsClient snapshotsClient = mock(SnapshotsClient.class);
      Snapshot snapshot = mock(Snapshot.class);
      SnapshotContents contents = mock(SnapshotContents.class);
      SnapshotMetadata metadata = mock(SnapshotMetadata.class);
      @SuppressWarnings("unchecked")
      SnapshotsClient.DataOrConflict<Snapshot> dataOrConflict =
          mock(SnapshotsClient.DataOrConflict.class);
      CloudSaveManager.AnalyticsLogger logger = mock(CloudSaveManager.AnalyticsLogger.class);

      ClassicGame localGame = buildClassicGame(1700000000000L, 1700000000000L);
      byte[] uploadedBytes =
          CloudSaveSerializer.serializeClassicCompleted(Collections.singletonList(localGame));

      when(dataOrConflict.getData()).thenReturn(snapshot);
      when(snapshot.getSnapshotContents()).thenReturn(contents);
      when(contents.readFully())
          .thenAnswer(
              inv -> {
                readThread.set(Thread.currentThread().getName());
                return new byte[0];
              });
      when(contents.writeBytes(any(byte[].class)))
          .thenAnswer(
              inv -> {
                writeThread.set(Thread.currentThread().getName());
                return true;
              });
      when(snapshotsClient.open(anyString(), anyBoolean(), anyInt()))
          .thenReturn(Tasks.forResult(dataOrConflict));
      when(snapshotsClient.commitAndClose(eq(snapshot), any(SnapshotMetadataChange.class)))
          .thenReturn(Tasks.forResult(metadata));

      CloudSaveManager.SyncHandler<List<ClassicGame>, List<ClassicGame>> handler =
          new CloudSaveManager.SyncHandler<List<ClassicGame>, List<ClassicGame>>() {
            @Override
            public List<ClassicGame> deserializeInBackground(byte[] cloudBytes) throws IOException {
              deserializeThread.set(Thread.currentThread().getName());
              return CloudSaveSerializer.deserializeClassicCompleted(cloudBytes);
            }

            @Override
            public boolean mergeOnMainThread(List<ClassicGame> cloudData) {
              mergeThread.set(Thread.currentThread().getName());
              return true;
            }

            @Override
            public List<ClassicGame> captureLocalForUploadOnMainThread() {
              captureThread.set(Thread.currentThread().getName());
              return Collections.singletonList(localGame);
            }

            @Override
            public CloudSaveSerializer.SerializationResult serializeInBackground(
                List<ClassicGame> localSnapshot, int budget) {
              serializeThread.set(Thread.currentThread().getName());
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
              return 0;
            }
          };

      Task<Void> syncTask =
          CloudSaveManager.syncFile(
              snapshotsClient,
              CloudSaveManager.CLASSIC_COMPLETED,
              handler,
              3_000_000,
              2_995_904,
              logger);
      awaitTask(syncTask);

      assertThat(syncTask.isSuccessful()).isTrue();
      assertThat(readThread.get()).isEqualTo("test-bg-worker");
      assertThat(deserializeThread.get()).isEqualTo("test-bg-worker");
      assertThat(mergeThread.get()).isEqualTo("test-main-thread");
      assertThat(captureThread.get()).isEqualTo("test-main-thread");
      assertThat(serializeThread.get()).isEqualTo("test-bg-worker");
      assertThat(writeThread.get()).isEqualTo("test-bg-worker");
      verify(contents).writeBytes(uploadedBytes);
    } finally {
      bgExecutor.shutdownNow();
      mainExecutor.shutdownNow();
    }
  }

  @Test
  public void testSyncFile_commitFailureLogsAnalyticsError() throws Exception {
    CloudSaveManager.sBackgroundExecutor = Runnable::run;
    CloudSaveManager.sMainExecutor = Runnable::run;

    SnapshotsClient snapshotsClient = mock(SnapshotsClient.class);
    Snapshot snapshot = mock(Snapshot.class);
    SnapshotContents contents = mock(SnapshotContents.class);
    @SuppressWarnings("unchecked")
    SnapshotsClient.DataOrConflict<Snapshot> dataOrConflict =
        mock(SnapshotsClient.DataOrConflict.class);
    Application application = mock(Application.class);
    CloudSaveManager.AnalyticsLogger logger = mock(CloudSaveManager.AnalyticsLogger.class);

    ClassicGame localGame = buildClassicGame(1700000000000L, 1700000000000L);
    byte[] expectedPayload =
        CloudSaveSerializer.serializeClassicCompleted(Collections.singletonList(localGame));
    when(application.getCompletedClassicGames()).thenReturn(Collections.singletonList(localGame));
    when(application.mergeClassicCompleted(any())).thenReturn(true);

    when(dataOrConflict.getData()).thenReturn(snapshot);
    when(snapshot.getSnapshotContents()).thenReturn(contents);
    when(contents.readFully()).thenReturn(new byte[0]);
    when(contents.writeBytes(any(byte[].class))).thenReturn(true);
    when(snapshotsClient.open(anyString(), anyBoolean(), anyInt()))
        .thenReturn(Tasks.forResult(dataOrConflict));
    when(snapshotsClient.commitAndClose(eq(snapshot), any(SnapshotMetadataChange.class)))
        .thenReturn(Tasks.forException(new ApiException(new Status(10))));

    Task<Void> syncTask =
        CloudSaveManager.syncFile(
            snapshotsClient,
            CloudSaveManager.CLASSIC_COMPLETED,
            CloudSaveManager.classicCompletedHandler(application),
            3_000_000,
            2_995_904,
            logger);
    awaitTask(syncTask);

    assertThat(syncTask.isSuccessful()).isTrue();
    verify(logger)
        .logError(
            CloudSaveManager.CLASSIC_COMPLETED,
            "commit_sync",
            10,
            "ApiException",
            expectedPayload.length);
  }

  @Test
  public void testSyncFile_writeBytesFalseDiscardsAndLogsError() throws Exception {
    CloudSaveManager.sBackgroundExecutor = Runnable::run;
    CloudSaveManager.sMainExecutor = Runnable::run;

    SnapshotsClient snapshotsClient = mock(SnapshotsClient.class);
    Snapshot snapshot = mock(Snapshot.class);
    SnapshotContents contents = mock(SnapshotContents.class);
    @SuppressWarnings("unchecked")
    SnapshotsClient.DataOrConflict<Snapshot> dataOrConflict =
        mock(SnapshotsClient.DataOrConflict.class);
    Application application = mock(Application.class);
    CloudSaveManager.AnalyticsLogger logger = mock(CloudSaveManager.AnalyticsLogger.class);

    ClassicGame localGame = buildClassicGame(1700000000000L, 1700000000000L);
    byte[] expectedPayload =
        CloudSaveSerializer.serializeClassicCompleted(Collections.singletonList(localGame));
    when(application.getCompletedClassicGames()).thenReturn(Collections.singletonList(localGame));
    when(application.mergeClassicCompleted(any())).thenReturn(true);

    when(dataOrConflict.getData()).thenReturn(snapshot);
    when(snapshot.getSnapshotContents()).thenReturn(contents);
    when(contents.readFully()).thenReturn(new byte[0]);
    when(contents.writeBytes(any(byte[].class))).thenReturn(false);
    when(snapshotsClient.open(anyString(), anyBoolean(), anyInt()))
        .thenReturn(Tasks.forResult(dataOrConflict));

    Task<Void> syncTask =
        CloudSaveManager.syncFile(
            snapshotsClient,
            CloudSaveManager.CLASSIC_COMPLETED,
            CloudSaveManager.classicCompletedHandler(application),
            3_000_000,
            2_995_904,
            logger);
    awaitTask(syncTask);

    assertThat(syncTask.isSuccessful()).isTrue();
    verify(snapshotsClient).discardAndClose(snapshot);
    verify(snapshotsClient, never()).commitAndClose(any(), any());
    verify(logger)
        .logError(
            CloudSaveManager.CLASSIC_COMPLETED,
            "write_sync",
            -1,
            "WriteFailed",
            expectedPayload.length);
  }

  @Test
  public void testSyncFile_identicalPayloadAfterBudgetTrimSkipsUpload() throws Exception {
    CloudSaveManager.sBackgroundExecutor = Runnable::run;
    CloudSaveManager.sMainExecutor = Runnable::run;

    List<ClassicGame> localGames = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      long date = 1700000000000L + i * 60_000L;
      localGames.add(buildClassicGame(date, date));
    }
    ClassicGame oldestSummary =
        new ClassicGame(
            -1,
            localGames.get(0).getRandomSeed(),
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            localGames.get(0).getTimeElapsed(),
            localGames.get(0).getDateStarted(),
            Game.GameState.COMPLETED,
            false,
            Collections.emptyList());
    byte[] budgetBytes =
        CloudSaveSerializer.serializeClassicCompleted(
            Arrays.asList(oldestSummary, localGames.get(1), localGames.get(2)));
    int maxBytes = budgetBytes.length;

    SnapshotsClient snapshotsClient = mock(SnapshotsClient.class);
    Snapshot snapshot = mock(Snapshot.class);
    SnapshotContents contents = mock(SnapshotContents.class);
    @SuppressWarnings("unchecked")
    SnapshotsClient.DataOrConflict<Snapshot> dataOrConflict =
        mock(SnapshotsClient.DataOrConflict.class);
    Application application = mock(Application.class);
    CloudSaveManager.AnalyticsLogger logger = mock(CloudSaveManager.AnalyticsLogger.class);

    when(application.getCompletedClassicGames()).thenReturn(localGames);
    when(application.mergeClassicCompleted(any())).thenReturn(true);

    when(dataOrConflict.getData()).thenReturn(snapshot);
    when(snapshot.getSnapshotContents()).thenReturn(contents);
    when(contents.readFully()).thenReturn(budgetBytes);
    when(snapshotsClient.open(anyString(), anyBoolean(), anyInt()))
        .thenReturn(Tasks.forResult(dataOrConflict));

    Task<Void> syncTask =
        CloudSaveManager.syncFile(
            snapshotsClient,
            CloudSaveManager.CLASSIC_COMPLETED,
            CloudSaveManager.classicCompletedHandler(application),
            maxBytes,
            maxBytes,
            logger);
    awaitTask(syncTask);

    assertThat(syncTask.isSuccessful()).isTrue();
    verify(snapshotsClient).discardAndClose(snapshot);
    verify(snapshotsClient, never()).commitAndClose(any(), any());
    verify(logger)
        .logSnapshot(
            CloudSaveManager.CLASSIC_COMPLETED,
            "sync",
            budgetBytes.length,
            maxBytes,
            3,
            2,
            1,
            0,
            true);
  }

  @Test
  public void testSnapshotTelemetryDeduplication_andDailyInProgressNormalization() {
    CloudSaveManager.AnalyticsLogger logger = mock(CloudSaveManager.AnalyticsLogger.class);

    CloudSaveManager.maybeLogSnapshotStats(
        logger, CloudSaveManager.CLASSIC_COMPLETED, "sync", 100, 1000, 2, 2, 0, 0, false);
    CloudSaveManager.maybeLogSnapshotStats(
        logger, CloudSaveManager.CLASSIC_COMPLETED, "save", 100, 1000, 2, 2, 0, 0, false);
    CloudSaveManager.maybeLogSnapshotStats(
        logger, CloudSaveManager.CLASSIC_COMPLETED, "save", 150, 1000, 3, 3, 0, 0, false);
    CloudSaveManager.maybeLogSnapshotStats(
        logger, CloudSaveManager.CLASSIC_COMPLETED, "sync", 150, 1000, 3, 2, 1, 0, true);

    verify(logger, times(1))
        .logSnapshot(CloudSaveManager.CLASSIC_COMPLETED, "sync", 100, 1000, 2, 2, 0, 0, false);
    verify(logger, times(1))
        .logSnapshot(CloudSaveManager.CLASSIC_COMPLETED, "save", 150, 1000, 3, 3, 0, 0, false);
    verify(logger, times(1))
        .logSnapshot(CloudSaveManager.CLASSIC_COMPLETED, "sync", 150, 1000, 3, 2, 1, 0, true);

    CloudSaveManager.handleSnapshotError(
        logger, "DailyInProgress_20260311", "open_sync", new ApiException(new Status(10)), -1);
    verify(logger).logError("DailyInProgress", "open_sync", 10, "ApiException", -1);
  }

  private static ExecutorService namedExecutor(String name) {
    return Executors.newSingleThreadExecutor(
        runnable -> {
          Thread thread = new Thread(runnable, name);
          thread.setDaemon(true);
          return thread;
        });
  }

  private static void awaitTask(Task<Void> task) throws InterruptedException {
    CountDownLatch latch = new CountDownLatch(1);
    task.addOnCompleteListener(Runnable::run, t -> latch.countDown());
    assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
  }

  private static ClassicGame buildClassicGame(long seed, long dateStarted) {
    ClassicGame game = ClassicGame.createFromSeed(seed);
    game.setGameRenderer(
        new Game.GameRenderer() {
          @Override
          public void updateCardsInPlay(com.google.common.collect.ImmutableList<Card> newCards) {}

          @Override
          public void addHint(Card card) {}

          @Override
          public void clearHintedCards() {}

          @Override
          public void clearSelectedCards() {}

          @Override
          public Set<Card> getSelectedCards() {
            return Collections.emptySet();
          }
        });
    List<Long> times = new ArrayList<>();
    long t = 0;
    while (game.getGameState() != Game.GameState.COMPLETED) {
      List<Set<Card>> valid = Game.getAllValidTriples(game.getCardsInPlay());
      if (valid.isEmpty()) break;
      Set<Card> choice = valid.get(0);
      t += 2345;
      times.add(t);
      game.commitTriple(choice.toArray(new Card[0]));
    }
    return new ClassicGame(
        1,
        seed,
        game.getCardsInPlay(),
        times,
        new Deck(Collections.<Card>emptyList()),
        t,
        new Date(dateStarted),
        Game.GameState.COMPLETED,
        false,
        game.getFoundTriples());
  }
}
