package com.antsapps.triples;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.PreferenceManager;
import com.antsapps.triples.backend.Application;
import com.antsapps.triples.backend.OnStateChangedListener;
import com.google.android.gms.games.GamesSignInClient;
import com.google.android.gms.games.PlayGames;
import com.google.android.gms.games.PlayersClient;
import com.google.firebase.analytics.FirebaseAnalytics;

public abstract class BaseTriplesActivity extends AppCompatActivity {

  public interface OnSignInListener {
    void onSignInStateChanged(boolean signedInAndConnected);
  }

  interface PlayGamesClientProvider {
    GamesSignInClient getGamesSignInClient(Activity activity);

    PlayersClient getPlayersClient(Activity activity);
  }

  private static final PlayGamesClientProvider DEFAULT_PLAY_GAMES_CLIENT_PROVIDER =
      new PlayGamesClientProvider() {
        @Override
        public GamesSignInClient getGamesSignInClient(Activity activity) {
          return PlayGames.getGamesSignInClient(activity);
        }

        @Override
        public PlayersClient getPlayersClient(Activity activity) {
          return PlayGames.getPlayersClient(activity);
        }
      };

  static PlayGamesClientProvider sPlayGamesClientProvider = DEFAULT_PLAY_GAMES_CLIENT_PROVIDER;
  @Nullable private static String sPlayerDisplayName;

  static void resetPlayGamesForTesting() {
    sPlayGamesClientProvider = DEFAULT_PLAY_GAMES_CLIENT_PROVIDER;
    sPlayerDisplayName = null;
  }

  private static final String TAG = "SignInActivity";

  protected FirebaseAnalytics mFirebaseAnalytics;
  protected boolean mIsSignedIn = false;
  private boolean mIsSyncing = false;
  private OnStateChangedListener mOnStateChangedListener;

  @Nullable private OnSignInListener mSignInListener;

  @Override
  protected void onCreate(@Nullable Bundle savedInstanceState) {
    applyTheme();
    super.onCreate(savedInstanceState);

    mFirebaseAnalytics = FirebaseAnalytics.getInstance(this);
  }

  @Override
  public void setContentView(int layoutResID) {
    super.setContentView(layoutResID);
    setupToolbar();
  }

  private void setupToolbar() {
    Toolbar toolbar = findViewById(R.id.toolbar);
    if (toolbar != null) {
      setSupportActionBar(toolbar);
    }

    View appBarLayout = findViewById(R.id.app_bar_layout);
    if (appBarLayout != null) {
      ViewCompat.setOnApplyWindowInsetsListener(
          appBarLayout,
          (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
            return insets;
          });
    }

    View bottomInsetContainer = findViewById(R.id.bottom_inset_container);
    if (bottomInsetContainer != null) {
      ViewCompat.setOnApplyWindowInsetsListener(
          bottomInsetContainer,
          (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(0, 0, 0, systemBars.bottom);
            return insets;
          });
    }
  }

  @Override
  public boolean onOptionsItemSelected(MenuItem item) {
    if (item.getItemId() == android.R.id.home) {
      onBackPressed();
      return true;
    }
    return super.onOptionsItemSelected(item);
  }

  private void applyTheme() {
    String theme =
        PreferenceManager.getDefaultSharedPreferences(this)
            .getString(getString(R.string.pref_theme), "system");
    switch (theme) {
      case "light":
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        break;
      case "dark":
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        break;
      case "system":
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        break;
    }
  }

  @Override
  public void onStart() {
    super.onStart();
  }

  @Override
  protected void onResume() {
    super.onResume();
    signInSilently();
  }

  private void signInSilently() {
    sPlayGamesClientProvider
        .getGamesSignInClient(this)
        .isAuthenticated()
        .addOnCompleteListener(
            task -> {
              if (isFinishing() || isDestroyed()) {
                return;
              }
              boolean isAuthenticated =
                  task.isSuccessful()
                      && task.getResult() != null
                      && task.getResult().isAuthenticated();
              if (isAuthenticated) {
                Log.d(TAG, "signInSilently: success");
                boolean wasSignedIn = mIsSignedIn;
                mIsSignedIn = true;
                if (!wasSignedIn) {
                  mFirebaseAnalytics.logEvent(AnalyticsConstants.Event.SIGN_IN, null);
                }
                fetchCurrentPlayer();
                onSignInSucceeded();
              } else {
                Log.d(TAG, "signInSilently: failure");
                mIsSignedIn = false;
                sPlayerDisplayName = null;
                onSignInFailed();
              }
            });
  }

  private void fetchCurrentPlayer() {
    sPlayGamesClientProvider
        .getPlayersClient(this)
        .getCurrentPlayer()
        .addOnCompleteListener(
            task -> {
              if (isFinishing() || isDestroyed() || !mIsSignedIn) {
                return;
              }
              if (task.isSuccessful() && task.getResult() != null) {
                String displayName = task.getResult().getDisplayName();
                if (displayName != null && !displayName.isEmpty()) {
                  sPlayerDisplayName = displayName;
                  if (mSignInListener != null) {
                    mSignInListener.onSignInStateChanged(isSignedIn());
                  }
                }
              } else {
                Log.w(TAG, "fetchCurrentPlayer: failure", task.getException());
              }
            });
  }

  public void setSignInListener(OnSignInListener listener) {
    mSignInListener = listener;
  }

  public void onSignInFailed() {
    if (mSignInListener != null) {
      mSignInListener.onSignInStateChanged(isSignedIn());
    }
  }

  public void onSignInSucceeded() {
    if (mSignInListener != null) {
      mSignInListener.onSignInStateChanged(isSignedIn());
    }
    Application application = Application.getInstance(this);
    AchievementManager.syncAchievements(this, application);

    if (!mIsSyncing) {
      mIsSyncing = true;
      CloudSaveManager.syncAll(this, application)
          .addOnCompleteListener(
              t -> {
                mIsSyncing = false;
              });
    }

    if (mOnStateChangedListener == null) {
      mOnStateChangedListener =
          new OnStateChangedListener() {
            @Override
            public void onStateChanged() {
              if (isSignedIn() && !mIsSyncing) {
                CloudSaveManager.saveAll(BaseTriplesActivity.this, application);
              }
            }
          };
      application.addOnStateChangedListener(mOnStateChangedListener);
    }
  }

  public void signIn() {
    sPlayGamesClientProvider
        .getGamesSignInClient(this)
        .signIn()
        .addOnCompleteListener(
            task -> {
              if (isFinishing() || isDestroyed()) {
                return;
              }
              boolean isAuthenticated =
                  task.isSuccessful()
                      && task.getResult() != null
                      && task.getResult().isAuthenticated();
              if (isAuthenticated) {
                mIsSignedIn = true;
                mFirebaseAnalytics.logEvent(AnalyticsConstants.Event.SIGN_IN, null);
                fetchCurrentPlayer();
                onSignInSucceeded();
              } else {
                mIsSignedIn = false;
                sPlayerDisplayName = null;
                onSignInFailed();
              }
            });
  }

  public boolean isSignedIn() {
    return mIsSignedIn;
  }

  @Nullable
  public String getSignedInUserInfo() {
    return mIsSignedIn ? sPlayerDisplayName : null;
  }

  @Override
  protected void onDestroy() {
    if (mOnStateChangedListener != null) {
      Application.getInstance(this).removeOnStateChangedListener(mOnStateChangedListener);
      mOnStateChangedListener = null;
    }
    super.onDestroy();
  }

  @Override
  protected void onStop() {
    super.onStop();
  }
}
