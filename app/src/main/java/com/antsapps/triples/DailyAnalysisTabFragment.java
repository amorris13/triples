package com.antsapps.triples;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import com.antsapps.triples.backend.Application;
import com.antsapps.triples.backend.DailyAnalysisSummary;
import com.antsapps.triples.stats.DailyAnalysisSummaryView;
import com.antsapps.triples.stats.StatisticsSelectorView;

/** Displays aggregate order- and time-based analysis for completed Daily puzzles. */
public class DailyAnalysisTabFragment extends Fragment {

  public static DailyAnalysisTabFragment newInstance() {
    return new DailyAnalysisTabFragment();
  }

  @Nullable
  @Override
  public View onCreateView(
      @NonNull LayoutInflater inflater,
      @Nullable ViewGroup container,
      @Nullable Bundle savedInstanceState) {
    View view = inflater.inflate(R.layout.daily_analysis_tab, container, false);

    Application app = Application.getInstance(requireActivity());
    DailyStatisticsViewModel viewModel =
        new ViewModelProvider(requireParentFragment()).get(DailyStatisticsViewModel.class);
    viewModel.init(app);

    StatisticsSelectorView selector = view.findViewById(R.id.daily_analysis_selector);
    selector.setAccentColor(ContextCompat.getColor(requireContext(), R.color.daily_accent));
    selector.setOnPeriodChangeListener(viewModel::setPeriod);
    selector.setOnIncludeHintedChangeListener(viewModel::setIncludeHinted);

    View scrollView = view.findViewById(R.id.daily_analysis_scroll);
    DailyAnalysisSummaryView summaryView = view.findViewById(R.id.daily_analysis_summary);
    View emptyState = view.findViewById(R.id.daily_analysis_empty_state);
    TextView warningView = view.findViewById(R.id.daily_analysis_warning);

    viewModel
        .getDailyAnalysis()
        .observe(
            getViewLifecycleOwner(),
            summary -> bindSummary(summary, scrollView, summaryView, emptyState, warningView));

    View root = view.findViewById(R.id.daily_analysis_tab_root);
    ViewCompat.setOnApplyWindowInsetsListener(
        root,
        (v, insets) -> {
          int bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom;
          v.setPadding(0, 0, 0, bottom);
          return insets;
        });

    return view;
  }

  private void bindSummary(
      @Nullable DailyAnalysisSummary summary,
      View scrollView,
      DailyAnalysisSummaryView summaryView,
      View emptyState,
      TextView warningView) {
    if (summary == null || !summary.hasData()) {
      scrollView.setVisibility(View.GONE);
      emptyState.setVisibility(View.VISIBLE);
    } else {
      scrollView.setVisibility(View.VISIBLE);
      emptyState.setVisibility(View.GONE);
      summaryView.setSummary(summary);
    }

    if (summary != null && summary.hasPartialData()) {
      warningView.setVisibility(View.VISIBLE);
      warningView.setText(
          getString(
              R.string.daily_analysis_partial_warning,
              summary.numPuzzlesWithAnalysis,
              summary.numPuzzlesCompleted));
    } else {
      warningView.setVisibility(View.GONE);
    }
  }
}
