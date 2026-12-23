package com.antsapps.triples;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.ViewModel;
import com.antsapps.triples.backend.Application;
import com.antsapps.triples.backend.DailyAnalysisCalculator;
import com.antsapps.triples.backend.DailyAnalysisSummary;
import com.antsapps.triples.backend.DailyGame;
import com.antsapps.triples.backend.DailyStatisticsUtil;
import com.antsapps.triples.backend.Period;
import com.google.common.collect.Lists;
import java.util.Collections;
import java.util.List;

public class DailyStatisticsViewModel extends ViewModel {
  private final MediatorLiveData<List<DailyGame>> mDailyGames = new MediatorLiveData<>();
  private final MediatorLiveData<DailyStatisticsUtil.DailyStatistics> mDailyStatistics =
      new MediatorLiveData<>();
  private final MediatorLiveData<DailyAnalysisSummary> mDailyAnalysis = new MediatorLiveData<>();

  private List<DailyGame> mCompletedGames = Collections.emptyList();
  private Period mPeriod = Period.ALL_TIME;
  private boolean mIncludeHinted = false;
  private boolean mInitialized = false;

  public void init(Application application) {
    if (mInitialized) {
      return;
    }
    mInitialized = true;

    LiveData<List<DailyGame>> source = application.getDailyGamesLiveData();
    mDailyGames.addSource(
        source,
        games -> {
          List<DailyGame> dailyGames = Lists.newArrayList(games);
          Collections.sort(dailyGames, (g1, g2) -> g2.getGameDay().compareTo(g1.getGameDay()));
          mDailyGames.setValue(dailyGames);
        });

    mDailyStatistics.addSource(
        source,
        games ->
            mDailyStatistics.setValue(
                DailyStatisticsUtil.computeDailyStatistics(filterCompleted(games))));

    mDailyAnalysis.addSource(
        source,
        games -> {
          mCompletedGames = filterCompleted(games);
          recomputeAnalysis();
        });
  }

  private List<DailyGame> filterCompleted(List<DailyGame> games) {
    List<DailyGame> completedGames = Lists.newArrayList();
    for (DailyGame game : games) {
      if (game.getGameState() == DailyGame.GameState.COMPLETED) {
        completedGames.add(game);
      }
    }
    return completedGames;
  }

  public void setPeriod(Period period) {
    mPeriod = period != null ? period : Period.ALL_TIME;
    recomputeAnalysis();
  }

  public void setIncludeHinted(boolean includeHinted) {
    mIncludeHinted = includeHinted;
    recomputeAnalysis();
  }

  public Period getPeriod() {
    return mPeriod;
  }

  public boolean isIncludeHinted() {
    return mIncludeHinted;
  }

  private void recomputeAnalysis() {
    List<DailyGame> hintFiltered = Lists.newArrayList();
    for (DailyGame game : mCompletedGames) {
      if (mIncludeHinted || !game.areHintsUsed()) {
        hintFiltered.add(game);
      }
    }
    @SuppressWarnings("unchecked")
    List<DailyGame> periodFiltered = mPeriod.filter(hintFiltered);
    mDailyAnalysis.setValue(DailyAnalysisCalculator.compute(periodFiltered));
  }

  public LiveData<List<DailyGame>> getDailyGames() {
    return mDailyGames;
  }

  public LiveData<DailyStatisticsUtil.DailyStatistics> getDailyStatistics() {
    return mDailyStatistics;
  }

  public LiveData<DailyAnalysisSummary> getDailyAnalysis() {
    return mDailyAnalysis;
  }
}
