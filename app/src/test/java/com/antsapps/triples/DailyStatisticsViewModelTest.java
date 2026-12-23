package com.antsapps.triples;

import static com.google.common.truth.Truth.assertThat;

import androidx.test.core.app.ApplicationProvider;
import com.antsapps.triples.backend.Application;
import com.antsapps.triples.backend.Card;
import com.antsapps.triples.backend.DailyAnalysisSummary;
import com.antsapps.triples.backend.DailyGame;
import com.antsapps.triples.backend.DailyStatisticsUtil;
import com.antsapps.triples.backend.FakeGameRenderer;
import com.antsapps.triples.backend.Game;
import com.antsapps.triples.backend.NumGamesPeriod;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.shadows.ShadowLooper;

public class DailyStatisticsViewModelTest extends BaseRobolectricTest {

  private Application mApplication;
  private DailyStatisticsViewModel mViewModel;

  @Before
  public void setUp() {
    mApplication = Application.getInstance(ApplicationProvider.getApplicationContext());
    mViewModel = new DailyStatisticsViewModel();
    mViewModel.init(mApplication);
  }

  @Test
  public void dailyGames_areSortedByDayDescending() {
    AtomicReference<List<DailyGame>> gamesRef = new AtomicReference<>();
    mViewModel.getDailyGames().observeForever(gamesRef::set);

    DailyGame.Day day1 = new DailyGame.Day(2023, 1, 1);
    DailyGame.Day day2 = new DailyGame.Day(2023, 1, 2);
    DailyGame.Day day3 = new DailyGame.Day(2023, 1, 3);

    mApplication.addDailyGame(DailyGame.createFromDay(day1));
    mApplication.addDailyGame(DailyGame.createFromDay(day3));
    mApplication.addDailyGame(DailyGame.createFromDay(day2));

    ShadowLooper.idleMainLooper();

    List<DailyGame> games = gamesRef.get();
    assertThat(games).isNotNull();
    assertThat(games).hasSize(3);
    assertThat(games.get(0).getGameDay()).isEqualTo(day3);
    assertThat(games.get(1).getGameDay()).isEqualTo(day2);
    assertThat(games.get(2).getGameDay()).isEqualTo(day1);
  }

  @Test
  public void analysisFilters_respectIncludeHintedAndPeriodWithoutChangingCalendarStats() {
    AtomicReference<DailyAnalysisSummary> analysisRef = new AtomicReference<>();
    AtomicReference<DailyStatisticsUtil.DailyStatistics> statsRef = new AtomicReference<>();
    mViewModel.getDailyAnalysis().observeForever(analysisRef::set);
    mViewModel.getDailyStatistics().observeForever(statsRef::set);

    DailyGame cleanGame1 = createCompletedGame(new DailyGame.Day(2025, 1, 1), false);
    DailyGame hintedGame = createCompletedGame(new DailyGame.Day(2025, 1, 2), true);
    DailyGame cleanGame2 = createCompletedGame(new DailyGame.Day(2025, 1, 3), false);

    mApplication.addDailyGame(cleanGame1);
    mApplication.addDailyGame(hintedGame);
    mApplication.addDailyGame(cleanGame2);
    ShadowLooper.idleMainLooper();

    // Default: hinted excluded
    assertThat(analysisRef.get().numPuzzlesCompleted).isEqualTo(2);
    assertThat(statsRef.get().totalGamesCompleted).isEqualTo(2);

    // Include hinted: analysis includes all 3
    mViewModel.setIncludeHinted(true);
    ShadowLooper.idleMainLooper();
    assertThat(analysisRef.get().numPuzzlesCompleted).isEqualTo(3);
    // Calendar stats remain unaffected
    assertThat(statsRef.get().totalGamesCompleted).isEqualTo(2);

    // Period filter (last 1 game): analysis narrows to 1
    mViewModel.setPeriod(new NumGamesPeriod<>(1));
    ShadowLooper.idleMainLooper();
    assertThat(analysisRef.get().numPuzzlesCompleted).isEqualTo(1);
    assertThat(statsRef.get().totalGamesCompleted).isEqualTo(2);
  }

  private DailyGame createCompletedGame(DailyGame.Day day, boolean useHint) {
    DailyGame game = DailyGame.createFromDay(day);
    game.setGameRenderer(new FakeGameRenderer());
    game.begin();
    if (useHint) {
      game.addHint();
    }
    for (Set<Card> triple : Game.getAllValidTriples(game.getCardsInPlay())) {
      game.commitTriple(triple.toArray(new Card[0]));
    }
    return game;
  }
}
