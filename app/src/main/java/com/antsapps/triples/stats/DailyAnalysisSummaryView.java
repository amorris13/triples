package com.antsapps.triples.stats;

import android.content.Context;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import com.antsapps.triples.R;
import com.antsapps.triples.backend.Card;
import com.antsapps.triples.backend.DailyAnalysisSummary;
import java.util.Locale;

/** Renders order- and time-based aggregate analysis for completed Daily puzzles. */
public class DailyAnalysisSummaryView extends LinearLayout {

  private final TextView mKpiPuzzles;
  private final TextView mKpiAvgTriples;
  private final TextView mKpiAvgTime;
  private final TextView mKpiFinalTriple;
  private final LinearLayout mRemainingContainer;
  private final LinearLayout mTypeContainer;
  private final LinearLayout mPropertyContainer;

  public DailyAnalysisSummaryView(Context context) {
    this(context, null);
  }

  public DailyAnalysisSummaryView(Context context, @Nullable AttributeSet attrs) {
    this(context, attrs, 0);
  }

  public DailyAnalysisSummaryView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
    super(context, attrs, defStyleAttr);
    setOrientation(VERTICAL);
    LayoutInflater.from(context).inflate(R.layout.daily_analysis_summary, this, true);

    mKpiPuzzles = findViewById(R.id.daily_kpi_puzzles);
    mKpiAvgTriples = findViewById(R.id.daily_kpi_avg_triples);
    mKpiAvgTime = findViewById(R.id.daily_kpi_avg_time);
    mKpiFinalTriple = findViewById(R.id.daily_kpi_final_triple);
    mRemainingContainer = findViewById(R.id.daily_remaining_container);
    mTypeContainer = findViewById(R.id.daily_type_container);
    mPropertyContainer = findViewById(R.id.daily_property_container);

    setupInfoButton(
        R.id.daily_remaining_info_button,
        R.string.daily_analysis_remaining_title,
        R.string.daily_analysis_remaining_tooltip);
    setupInfoButton(
        R.id.daily_type_info_button,
        R.string.daily_analysis_type_title,
        R.string.daily_analysis_type_tooltip);
    setupInfoButton(
        R.id.daily_property_info_button,
        R.string.daily_analysis_property_title,
        R.string.daily_analysis_property_tooltip);
  }

  private void setupInfoButton(int buttonId, int titleResId, int messageResId) {
    findViewById(buttonId)
        .setOnClickListener(
            v ->
                new AlertDialog.Builder(getContext())
                    .setTitle(titleResId)
                    .setMessage(messageResId)
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
  }

  public void setSummary(DailyAnalysisSummary summary) {
    mRemainingContainer.removeAllViews();
    mTypeContainer.removeAllViews();
    mPropertyContainer.removeAllViews();

    if (summary == null || !summary.hasData()) {
      return;
    }

    // === Pace KPI Strip ===
    mKpiPuzzles.setText(String.valueOf(summary.numPuzzlesWithAnalysis));
    mKpiAvgTriples.setText(String.format(Locale.getDefault(), "%.1f", summary.avgTriplesPerPuzzle));
    mKpiAvgTime.setText(formatShortTime(summary.avgSolveTimeMs));
    mKpiFinalTriple.setText(TripleAnalysisSummaryView.formatDuration(summary.avgFinalTripleTimeMs));

    // === Find Time by Remaining Triples ===
    addTableHeader(
        mRemainingContainer,
        getContext().getString(R.string.daily_col_remaining),
        getContext().getString(R.string.daily_col_found),
        getContext().getString(R.string.analysis_col_avg_time));

    int[] remainingKeys = {4, 3, 2, 1};
    int[] remainingLabels = {
      R.string.daily_remaining_4_plus,
      R.string.daily_remaining_3,
      R.string.daily_remaining_2,
      R.string.daily_remaining_1
    };
    for (int i = 0; i < remainingKeys.length; i++) {
      DailyAnalysisSummary.RemainingBucket bucket = summary.remainingBuckets.get(remainingKeys[i]);
      if (bucket == null) continue;
      String timeStr =
          bucket.count > 0 ? TripleAnalysisSummaryView.formatDuration(bucket.avgDurationMs) : "-";
      addTableRow(
          mRemainingContainer,
          getContext().getString(remainingLabels[i]),
          String.valueOf(bucket.count),
          timeStr);
    }
    addTableRowBold(
        mRemainingContainer,
        getContext().getString(R.string.daily_remaining_overall),
        String.valueOf(summary.totalTriplesAnalyzed),
        TripleAnalysisSummaryView.formatDuration(summary.avgTripleDurationMs));

    // === Triple Type Order & Speed ===
    addTableHeaderWithWeights(
        mTypeContainer,
        new float[] {1.35f, 0.85f, 0.9f, 0.95f, 0.85f},
        getContext().getString(R.string.analysis_col_triple_type),
        getContext().getString(R.string.daily_col_found),
        getContext().getString(R.string.daily_col_avg_order),
        getContext().getString(R.string.analysis_col_avg_time),
        getContext().getString(R.string.daily_col_last_pct));

    String[] diffLabels = {"", "3 same 1 diff", "2 same 2 diff", "1 same 3 diff", "All diff"};
    for (int diff = 1; diff <= 4; diff++) {
      DailyAnalysisSummary.OrderTimeBucket bucket = summary.sameDiffBuckets.get(diff);
      if (bucket == null) continue;
      String orderStr =
          bucket.count > 0
              ? String.format(Locale.getDefault(), "%.0f%%", bucket.avgOrderPercent)
              : "-";
      String timeStr =
          bucket.count > 0 ? TripleAnalysisSummaryView.formatDuration(bucket.avgDurationMs) : "-";
      String lastStr =
          summary.numPuzzlesWithAnalysis > 0
              ? String.format(
                  Locale.getDefault(),
                  "%.0f%%",
                  (bucket.lastFoundCount * 100.0) / summary.numPuzzlesWithAnalysis)
              : "-";
      addTableRowWithWeights(
          mTypeContainer,
          new float[] {1.35f, 0.85f, 0.9f, 0.95f, 0.85f},
          diffLabels[diff],
          String.valueOf(bucket.count),
          orderStr,
          timeStr,
          lastStr);
    }

    // === Property Blind-Spot Comparison ===
    addTableHeaderWithWeights(
        mPropertyContainer,
        new float[] {1.0f, 1.3f, 1.3f, 0.8f},
        getContext().getString(R.string.analysis_col_property),
        getContext().getString(R.string.daily_col_same),
        getContext().getString(R.string.daily_col_diff),
        getContext().getString(R.string.daily_col_edge));

    int fasterColor = ContextCompat.getColor(getContext(), R.color.color_fastest);
    for (DailyAnalysisSummary.PropertyContrast contrast : summary.propertyContrasts) {
      String label = getPropertyLabel(contrast.propertyType);
      String sameStr = formatOrderTimeCell(contrast.sameBucket);
      String diffStr = formatOrderTimeCell(contrast.differentBucket);
      String edgeStr = getFasterLabel(contrast.sameBucket, contrast.differentBucket);
      LinearLayout row = createTableRow(getContext());
      row.addView(
          createWeightedCell(
              getContext(), label, 1.0f, false, Gravity.START | Gravity.CENTER_VERTICAL, null));
      row.addView(createWeightedCell(getContext(), sameStr, 1.3f, false, Gravity.CENTER, null));
      row.addView(createWeightedCell(getContext(), diffStr, 1.3f, false, Gravity.CENTER, null));
      Integer edgeColor =
          getContext().getString(R.string.daily_property_even).equals(edgeStr)
                  || "-".equals(edgeStr)
              ? null
              : fasterColor;
      row.addView(createWeightedCell(getContext(), edgeStr, 0.8f, true, Gravity.CENTER, edgeColor));
      mPropertyContainer.addView(row);
    }
  }

  private String getPropertyLabel(Card.PropertyType type) {
    return switch (type) {
      case NUMBER -> getContext().getString(R.string.number);
      case SHAPE -> getContext().getString(R.string.shape);
      case PATTERN -> getContext().getString(R.string.pattern);
      case COLOR -> getContext().getString(R.string.colour);
    };
  }

  private String formatOrderTimeCell(DailyAnalysisSummary.OrderTimeBucket bucket) {
    if (bucket.count == 0) {
      return "-";
    }
    return String.format(
        Locale.getDefault(),
        "%s · %.0f%%",
        TripleAnalysisSummaryView.formatDuration(bucket.avgDurationMs),
        bucket.avgOrderPercent);
  }

  private String getFasterLabel(
      DailyAnalysisSummary.OrderTimeBucket same, DailyAnalysisSummary.OrderTimeBucket diff) {
    if (same.count == 0 || diff.count == 0) {
      return "-";
    }
    long delta = same.avgDurationMs - diff.avgDurationMs;
    if (Math.abs(delta) < 100L) {
      return getContext().getString(R.string.daily_property_even);
    }
    return delta < 0
        ? getContext().getString(R.string.daily_property_same_faster)
        : getContext().getString(R.string.daily_property_diff_faster);
  }

  private static String formatShortTime(long ms) {
    long totalSeconds = ms / 1000;
    long minutes = totalSeconds / 60;
    long seconds = totalSeconds % 60;
    if (minutes > 0) {
      return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds);
    }
    return String.format(Locale.getDefault(), "%ds", seconds);
  }

  private void addTableHeader(LinearLayout container, String... cols) {
    float[] weights = new float[cols.length];
    for (int i = 0; i < cols.length; i++) weights[i] = 1f;
    addTableHeaderWithWeights(container, weights, cols);
  }

  private void addTableHeaderWithWeights(LinearLayout container, float[] weights, String... cols) {
    LinearLayout row = createTableRow(container.getContext());
    for (int i = 0; i < cols.length; i++) {
      int gravity = i == 0 ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.CENTER;
      row.addView(
          createWeightedCell(container.getContext(), cols[i], weights[i], true, gravity, null));
    }
    container.addView(row);
    addDivider(container);
  }

  private void addTableRow(LinearLayout container, String... cols) {
    float[] weights = new float[cols.length];
    for (int i = 0; i < cols.length; i++) weights[i] = 1f;
    addTableRowWithWeights(container, weights, cols);
  }

  private void addTableRowWithWeights(LinearLayout container, float[] weights, String... cols) {
    LinearLayout row = createTableRow(container.getContext());
    for (int i = 0; i < cols.length; i++) {
      int gravity = i == 0 ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.CENTER;
      row.addView(
          createWeightedCell(container.getContext(), cols[i], weights[i], false, gravity, null));
    }
    container.addView(row);
  }

  private void addTableRowBold(LinearLayout container, String... cols) {
    addDivider(container);
    LinearLayout row = createTableRow(container.getContext());
    for (int i = 0; i < cols.length; i++) {
      int gravity = i == 0 ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.CENTER;
      row.addView(createWeightedCell(container.getContext(), cols[i], 1f, true, gravity, null));
    }
    container.addView(row);
  }

  private void addDivider(LinearLayout container) {
    View divider = new View(container.getContext());
    divider.setLayoutParams(
        new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(1)));
    TypedValue value = new TypedValue();
    getContext().getTheme().resolveAttribute(android.R.attr.listDivider, value, true);
    divider.setBackgroundResource(value.resourceId);
    container.addView(divider);
  }

  private LinearLayout createTableRow(Context context) {
    LinearLayout row = new LinearLayout(context);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setLayoutParams(
        new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    return row;
  }

  private TextView createWeightedCell(
      Context context,
      String text,
      float weight,
      boolean bold,
      int gravity,
      @Nullable Integer textColor) {
    TextView tv = new TextView(context);
    tv.setText(text);
    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
    tv.setGravity(gravity);
    tv.setPadding(dpToPx(4), dpToPx(6), dpToPx(4), dpToPx(6));
    tv.setLayoutParams(
        new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight));
    if (bold) {
      tv.setTypeface(null, Typeface.BOLD);
    }
    if (textColor != null) {
      tv.setTextColor(textColor);
    }
    return tv;
  }

  private int dpToPx(float dp) {
    return (int)
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics());
  }
}
