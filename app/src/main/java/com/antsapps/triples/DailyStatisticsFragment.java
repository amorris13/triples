package com.antsapps.triples;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.viewpager2.adapter.FragmentStateAdapter;
import androidx.viewpager2.widget.ViewPager2;
import com.antsapps.triples.backend.Application;
import com.antsapps.triples.backend.DailyGame;
import com.antsapps.triples.util.CsvExportable;
import com.antsapps.triples.util.CsvUtil;
import com.antsapps.triples.util.ShareUtil;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;
import java.util.ArrayList;
import java.util.List;

/** Hosts the Calendar and Analysis tabs for Daily Puzzle statistics plus CSV export. */
public class DailyStatisticsFragment extends Fragment implements CsvExportable {

  private List<DailyGame> mDailyGames = new ArrayList<>();

  @Nullable
  @Override
  public View onCreateView(
      @NonNull LayoutInflater inflater,
      @Nullable ViewGroup container,
      @Nullable Bundle savedInstanceState) {
    View view = inflater.inflate(R.layout.daily_stats_tabbed_fragment, container, false);

    Application application = Application.getInstance(requireActivity());
    DailyStatisticsViewModel viewModel =
        new ViewModelProvider(this).get(DailyStatisticsViewModel.class);
    viewModel.init(application);
    viewModel
        .getDailyGames()
        .observe(
            getViewLifecycleOwner(),
            games -> mDailyGames = games != null ? games : new ArrayList<>());

    ViewPager2 viewPager = view.findViewById(R.id.daily_view_pager);
    TabLayout tabLayout = view.findViewById(R.id.daily_tabs);

    viewPager.setAdapter(new DailyStatsPagerAdapter(this));
    new TabLayoutMediator(
            tabLayout,
            viewPager,
            (tab, position) -> {
              switch (position) {
                case 0 -> tab.setText(R.string.daily_tab_calendar);
                case 1 -> tab.setText(R.string.daily_tab_analysis);
              }
            })
        .attach();

    return view;
  }

  @Override
  public void exportToCsv() {
    ShareUtil.shareCsv(
        getActivity(), "daily_statistics.csv", CsvUtil.getDailyCsvContent(mDailyGames));
  }

  private static class DailyStatsPagerAdapter extends FragmentStateAdapter {
    DailyStatsPagerAdapter(@NonNull Fragment fragment) {
      super(fragment);
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
      return switch (position) {
        case 0 -> DailyCalendarTabFragment.newInstance();
        case 1 -> DailyAnalysisTabFragment.newInstance();
        default -> throw new IllegalArgumentException("Invalid position: " + position);
      };
    }

    @Override
    public int getItemCount() {
      return 2;
    }
  }
}
