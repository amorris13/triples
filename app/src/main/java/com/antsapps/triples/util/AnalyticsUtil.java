package com.antsapps.triples.util;

import android.os.Bundle;
import com.antsapps.triples.AnalyticsConstants;
import com.google.firebase.analytics.FirebaseAnalytics;

public class AnalyticsUtil {
  public static void logGameEvent(FirebaseAnalytics analytics, String event, String gameType) {
    if (analytics == null) return;
    Bundle bundle = new Bundle();
    bundle.putString(AnalyticsConstants.Param.GAME_TYPE, gameType);
    analytics.logEvent(event, bundle);
  }

  public static void logCloudSaveSnapshot(
      FirebaseAnalytics analytics,
      String snapshotName,
      String operation,
      int payloadBytes,
      int maxBytes,
      int gameCount,
      int replayCount,
      int replaysDropped,
      int gamesDropped,
      boolean truncated) {
    if (analytics == null) return;
    int usagePercent = maxBytes > 0 ? (int) Math.min(100L, (payloadBytes * 100L) / maxBytes) : 0;
    Bundle bundle = new Bundle();
    bundle.putString(AnalyticsConstants.Param.SNAPSHOT_NAME, snapshotName);
    bundle.putString(AnalyticsConstants.Param.OPERATION, operation);
    bundle.putLong(AnalyticsConstants.Param.PAYLOAD_BYTES, payloadBytes);
    bundle.putLong(AnalyticsConstants.Param.MAX_BYTES, maxBytes);
    bundle.putLong(AnalyticsConstants.Param.USAGE_PERCENT, usagePercent);
    bundle.putLong(AnalyticsConstants.Param.GAME_COUNT, gameCount);
    bundle.putLong(AnalyticsConstants.Param.REPLAY_COUNT, replayCount);
    bundle.putLong(AnalyticsConstants.Param.REPLAYS_DROPPED, replaysDropped);
    bundle.putLong(AnalyticsConstants.Param.GAMES_DROPPED, gamesDropped);
    bundle.putBoolean(AnalyticsConstants.Param.TRUNCATED, truncated);
    analytics.logEvent(AnalyticsConstants.Event.CLOUD_SAVE_SNAPSHOT, bundle);
  }

  public static void logCloudSaveError(
      FirebaseAnalytics analytics,
      String snapshotName,
      String operation,
      int errorCode,
      String errorType,
      int payloadBytes) {
    if (analytics == null) return;
    Bundle bundle = new Bundle();
    bundle.putString(AnalyticsConstants.Param.SNAPSHOT_NAME, snapshotName);
    bundle.putString(AnalyticsConstants.Param.OPERATION, operation);
    bundle.putLong(AnalyticsConstants.Param.ERROR_CODE, errorCode);
    bundle.putString(AnalyticsConstants.Param.ERROR_TYPE, errorType);
    bundle.putLong(AnalyticsConstants.Param.PAYLOAD_BYTES, payloadBytes);
    analytics.logEvent(AnalyticsConstants.Event.CLOUD_SAVE_ERROR, bundle);
  }
}
