package com.antsapps.triples;

import static com.google.common.truth.Truth.assertThat;

import androidx.test.core.app.ApplicationProvider;
import com.antsapps.triples.backend.Application;
import com.antsapps.triples.backend.ArcadeGame;
import com.antsapps.triples.backend.Card;
import com.antsapps.triples.backend.ClassicGame;
import com.antsapps.triples.backend.DailyGame;
import com.antsapps.triples.backend.Deck;
import com.antsapps.triples.backend.Game;
import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;
import java.util.Collections;
import java.util.Date;
import java.util.Random;
import org.junit.Before;
import org.junit.Test;

public class CloudSyncBugTest extends BaseRobolectricTest {

  private Application mApplication;

  @Before
  public void setUp() {
    mApplication = Application.getInstance(ApplicationProvider.getApplicationContext());
    mApplication.clearAllData();
  }

  @Test
  public void mergeClassicCurrent_withStaleCloudGame_returnsTrueAndDoesNotAdd() {
    long timeStale = 1000L;
    long timeNewer = 2000L;

    // Start a game
    ClassicGame newerGame =
        new ClassicGame(
            -1,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(new Random(0)),
            0,
            new Date(timeNewer),
            Game.GameState.ACTIVE,
            false,
            Lists.newArrayList());
    mApplication.addClassicGame(newerGame);

    // Simulate cloud sync with the stale game
    ClassicGame staleCloudGame =
        new ClassicGame(
            -1,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(new Random(0)),
            0,
            new Date(timeStale),
            Game.GameState.ACTIVE,
            false,
            Lists.newArrayList());

    boolean changed = mApplication.mergeClassicCurrent(staleCloudGame);

    // It should return true to signal that the cloud state needs updating/deletion
    assertThat(changed).isTrue();
    // But it should NOT have added the stale game
    assertThat(Iterables.size(mApplication.getCurrentClassicGames())).isEqualTo(1);
    assertThat(
            Iterables.getOnlyElement(mApplication.getCurrentClassicGames())
                .getDateStarted()
                .getTime())
        .isEqualTo(timeNewer);
  }

  @Test
  public void mergeArcadeCurrent_withStaleCloudGame_returnsTrueAndDoesNotAdd() {
    long timeStale = 1000L;
    long timeNewer = 2000L;

    // Start a game
    ArcadeGame newerGame =
        new ArcadeGame(
            -1,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(new Random(0)),
            0,
            new Date(timeNewer),
            Game.GameState.ACTIVE,
            0,
            false,
            Lists.newArrayList());
    mApplication.addArcadeGame(newerGame);

    // Simulate cloud sync with the stale game
    ArcadeGame staleCloudGame =
        new ArcadeGame(
            -1,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(new Random(0)),
            0,
            new Date(timeStale),
            Game.GameState.ACTIVE,
            0,
            false,
            Lists.newArrayList());

    boolean changed = mApplication.mergeArcadeCurrent(staleCloudGame);

    assertThat(changed).isTrue();
    assertThat(Iterables.size(mApplication.getCurrentArcadeGames())).isEqualTo(1);
    assertThat(
            Iterables.getOnlyElement(mApplication.getCurrentArcadeGames())
                .getDateStarted()
                .getTime())
        .isEqualTo(timeNewer);
  }

  @Test
  public void mergeClassicCurrent_withStaleCloudGameAndNoCurrentLocally_returnsTrueAndDoesNotAdd() {
    long timeStale = 1000L;
    long timeNewer = 2000L;

    // A game was started at 2000L and COMPLETED.
    ClassicGame completedGame =
        new ClassicGame(
            -1,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            10000,
            new Date(timeNewer),
            Game.GameState.COMPLETED,
            false,
            Lists.newArrayList());
    mApplication.addClassicGame(completedGame);

    // Simulate cloud sync with the stale game (started at 1000L)
    ClassicGame staleCloudGame =
        new ClassicGame(
            -1,
            0,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(new Random(0)),
            0,
            new Date(timeStale),
            Game.GameState.ACTIVE,
            false,
            Lists.newArrayList());

    boolean changed = mApplication.mergeClassicCurrent(staleCloudGame);

    assertThat(changed).isTrue();
    assertThat(Iterables.isEmpty(mApplication.getCurrentClassicGames())).isTrue();
  }

  @Test
  public void mergeDailyCurrent_alreadyCompletedLocally_returnsTrueAndDoesNotAdd() {
    DailyGame.Day today = DailyGame.Day.forToday();
    // Actually, I'll just create it as completed
    DailyGame completedGame =
        new DailyGame(
            -1,
            today.getSeed(),
            Lists.newArrayList(new Card(0, 0, 0, 0), new Card(1, 1, 1, 1), new Card(2, 2, 2, 2)),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            5000,
            new Date(),
            today,
            Game.GameState.COMPLETED,
            false,
            Collections.emptyList(),
            new Date());
    mApplication.addDailyGame(completedGame);

    // Simulate cloud sync with an in-progress version of today's game
    DailyGame cloudGame =
        new DailyGame(
            -1,
            today.getSeed(),
            Lists.newArrayList(new Card(0, 0, 0, 0), new Card(1, 1, 1, 1), new Card(2, 2, 2, 2)),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            0,
            new Date(),
            today,
            Game.GameState.ACTIVE,
            false,
            Collections.emptyList(),
            null);

    boolean changed = mApplication.mergeDailyCurrent(cloudGame);

    assertThat(changed).isTrue();
    DailyGame local = mApplication.getDailyGameByGameDay(today);
    assertThat(local.getGameState()).isEqualTo(Game.GameState.COMPLETED);
    // Should still only have one daily game for today
    assertThat(mApplication.getDailyGames()).hasSize(1);
  }

  @Test
  public void mergeClassicCompleted_backfillsFromCloudWithoutChangingId() {
    long dateStarted = 5000L;
    java.util.Set<Card> triple =
        com.google.common.collect.Sets.newHashSet(
            new Card(0, 0, 0, 0), new Card(1, 1, 1, 1), new Card(2, 2, 2, 2));
    ClassicGame localSummary =
        new ClassicGame(
            -1,
            dateStarted,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            10000L,
            new Date(dateStarted),
            Game.GameState.COMPLETED,
            false,
            Collections.emptyList());
    mApplication.addClassicGame(localSummary);
    long originalId = localSummary.getId();

    ClassicGame cloudEnriched =
        new ClassicGame(
            -1,
            dateStarted,
            Collections.<Card>emptyList(),
            Collections.singletonList(10000L),
            new Deck(Collections.<Card>emptyList()),
            10000L,
            new Date(dateStarted),
            Game.GameState.COMPLETED,
            false,
            Collections.singletonList(triple));

    boolean cloudNeedsUpload =
        mApplication.mergeClassicCompleted(Collections.singletonList(cloudEnriched));

    assertThat(cloudNeedsUpload).isFalse();
    ClassicGame updated = Iterables.getOnlyElement(mApplication.getCompletedClassicGames());
    assertThat(updated.getId()).isEqualTo(originalId);
    assertThat(updated.getFoundTriples()).containsExactly(triple);
  }

  @Test
  public void mergeClassicCompleted_localHasAnalysisCloudMissing_requestsUpload() {
    long dateStarted = 6000L;
    java.util.Set<Card> triple =
        com.google.common.collect.Sets.newHashSet(
            new Card(0, 0, 0, 0), new Card(1, 1, 1, 1), new Card(2, 2, 2, 2));
    ClassicGame localEnriched =
        new ClassicGame(
            -1,
            dateStarted,
            Collections.<Card>emptyList(),
            Collections.singletonList(10000L),
            new Deck(Collections.<Card>emptyList()),
            10000L,
            new Date(dateStarted),
            Game.GameState.COMPLETED,
            false,
            Collections.singletonList(triple));
    mApplication.addClassicGame(localEnriched);

    ClassicGame cloudSummary =
        new ClassicGame(
            -1,
            dateStarted,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            10000L,
            new Date(dateStarted),
            Game.GameState.COMPLETED,
            false,
            Collections.emptyList());

    boolean cloudNeedsUpload =
        mApplication.mergeClassicCompleted(Collections.singletonList(cloudSummary));

    assertThat(cloudNeedsUpload).isTrue();
    ClassicGame kept = Iterables.getOnlyElement(mApplication.getCompletedClassicGames());
    assertThat(kept.getFoundTriples()).containsExactly(triple);
  }

  @Test
  public void mergeArcadeCompleted_backfillsBidirectionally() {
    long dateStarted = 7000L;
    java.util.Set<Card> triple =
        com.google.common.collect.Sets.newHashSet(
            new Card(0, 0, 0, 0), new Card(1, 1, 1, 1), new Card(2, 2, 2, 2));
    ArcadeGame localSummary =
        new ArcadeGame(
            -1,
            dateStarted,
            Collections.<Card>emptyList(),
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            ArcadeGame.TIME_LIMIT_MS + 100,
            new Date(dateStarted),
            Game.GameState.COMPLETED,
            1,
            false,
            Collections.emptyList());
    mApplication.addArcadeGame(localSummary);
    long originalId = localSummary.getId();

    ArcadeGame cloudEnriched =
        new ArcadeGame(
            -1,
            dateStarted,
            Collections.<Card>emptyList(),
            Collections.singletonList(3000L),
            new Deck(Collections.<Card>emptyList()),
            ArcadeGame.TIME_LIMIT_MS + 100,
            new Date(dateStarted),
            Game.GameState.COMPLETED,
            1,
            false,
            Collections.singletonList(triple));

    assertThat(mApplication.mergeArcadeCompleted(Collections.singletonList(cloudEnriched)))
        .isFalse();
    ArcadeGame updated = Iterables.getOnlyElement(mApplication.getCompletedArcadeGames());
    assertThat(updated.getId()).isEqualTo(originalId);
    assertThat(updated.getFoundTriples()).containsExactly(triple);

    // Local has enriched, cloud is empty -> requests upload
    assertThat(mApplication.mergeArcadeCompleted(Collections.emptyList())).isTrue();
  }

  @Test
  public void mergeDailyCompleted_backfillsFromCloudAndRequestsUploadWhenLocalEnriched() {
    DailyGame.Day day = new DailyGame.Day(2026, 5, 10);
    java.util.List<Card> realBoard = DailyGame.generateCardsForDay(day);
    java.util.List<java.util.Set<Card>> allTriples = Game.getAllValidTriples(realBoard);
    DailyGame localSummary =
        new DailyGame(
            -1,
            day.getSeed(),
            realBoard,
            Collections.<Long>emptyList(),
            new Deck(Collections.<Card>emptyList()),
            20000L,
            day.getCalendar().getTime(),
            day,
            Game.GameState.COMPLETED,
            false,
            Collections.emptyList(),
            new Date());
    mApplication.addDailyGame(localSummary);
    long originalId = localSummary.getId();

    DailyGame cloudEnriched =
        new DailyGame(
            -1,
            day.getSeed(),
            realBoard,
            Collections.nCopies(allTriples.size(), 5000L),
            new Deck(Collections.<Card>emptyList()),
            20000L,
            day.getCalendar().getTime(),
            day,
            Game.GameState.COMPLETED,
            false,
            allTriples,
            new Date());

    assertThat(mApplication.mergeDailyCompleted(Collections.singletonList(cloudEnriched)))
        .isFalse();
    DailyGame updated = mApplication.getDailyGameByGameDay(day);
    assertThat(updated.getId()).isEqualTo(originalId);
    assertThat(updated.getFoundTriples()).isEqualTo(allTriples);

    assertThat(mApplication.mergeDailyCompleted(Collections.singletonList(localSummary))).isTrue();
  }
}
