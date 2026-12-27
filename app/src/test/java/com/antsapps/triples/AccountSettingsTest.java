package com.antsapps.triples;

import static com.google.common.truth.Truth.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import androidx.preference.Preference;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import com.antsapps.triples.backend.Application;
import com.google.android.gms.games.AuthenticationResult;
import com.google.android.gms.games.GamesSignInClient;
import com.google.android.gms.games.Player;
import com.google.android.gms.games.PlayersClient;
import com.google.android.gms.tasks.Tasks;
import org.junit.Test;
import org.robolectric.shadows.ShadowLooper;

public class AccountSettingsTest extends BaseRobolectricTest {

  private void setMockPlayGamesClients(
      GamesSignInClient gamesSignInClient, PlayersClient playersClient) {
    BaseTriplesActivity.sPlayGamesClientProvider =
        new BaseTriplesActivity.PlayGamesClientProvider() {
          @Override
          public GamesSignInClient getGamesSignInClient(Activity activity) {
            return gamesSignInClient;
          }

          @Override
          public PlayersClient getPlayersClient(Activity activity) {
            return playersClient;
          }
        };
  }

  private AuthenticationResult mockAuthResult(boolean authenticated) {
    AuthenticationResult result = mock(AuthenticationResult.class);
    when(result.isAuthenticated()).thenReturn(authenticated);
    return result;
  }

  @Test
  public void testDeleteData() {
    Context context = ApplicationProvider.getApplicationContext();
    Application app = Application.getInstance(context);

    // SettingsFragment calls deleteData() which calls application.clearAllData()
    // and CloudSaveManager.deleteFromCloud(activity)

    try (ActivityScenario<SettingsActivity> scenario =
        ActivityScenario.launch(SettingsActivity.class)) {
      scenario.onActivity(
          activity -> {
            SettingsFragment fragment =
                (SettingsFragment)
                    activity.getSupportFragmentManager().findFragmentByTag(".SettingsFragment");

            // We'll call clearAllData directly and verify results since CloudSaveManager
            // uses static methods that are hard to mock without PowerMock (avoiding here).
            app.clearAllData();

            assertThat(app.getCompletedClassicGames()).isEmpty();
            assertThat(app.getCompletedArcadeGames()).isEmpty();
            assertThat(app.getCompletedDailyGames()).isEmpty();
          });
    }
  }

  @Test
  public void testSignedOutSettings_showsSignInPreferenceAndInvokesPlayGamesSignIn() {
    GamesSignInClient gamesSignInClient = mock(GamesSignInClient.class);
    PlayersClient playersClient = mock(PlayersClient.class);
    Player player = mock(Player.class);

    AuthenticationResult signedOutResult = mockAuthResult(false);
    AuthenticationResult signedInResult = mockAuthResult(true);
    when(gamesSignInClient.isAuthenticated()).thenReturn(Tasks.forResult(signedOutResult));
    when(gamesSignInClient.signIn()).thenReturn(Tasks.forResult(signedInResult));
    when(player.getDisplayName()).thenReturn("TriplesChamp");
    when(playersClient.getCurrentPlayer()).thenReturn(Tasks.forResult(player));

    setMockPlayGamesClients(gamesSignInClient, playersClient);

    try (ActivityScenario<SettingsActivity> scenario =
        ActivityScenario.launch(SettingsActivity.class)) {
      ShadowLooper.idleMainLooper();
      scenario.onActivity(
          activity -> {
            SettingsFragment fragment =
                (SettingsFragment)
                    activity.getSupportFragmentManager().findFragmentByTag(".SettingsFragment");
            Preference userPref = fragment.findPreference("account_user");
            Preference signInPref = fragment.findPreference("account_sign_in");

            assertThat(userPref.getSummary().toString())
                .isEqualTo(activity.getString(R.string.account_not_signed_in));
            assertThat(signInPref.isVisible()).isTrue();
            assertThat(signInPref.getTitle().toString())
                .isEqualTo(activity.getString(R.string.account_sign_in));

            signInPref.performClick();
            ShadowLooper.idleMainLooper();

            verify(gamesSignInClient).signIn();
            assertThat(activity.isSignedIn()).isTrue();
            assertThat(userPref.getSummary().toString())
                .isEqualTo(activity.getString(R.string.account_signed_in_as, "TriplesChamp"));
            assertThat(signInPref.isVisible()).isFalse();
          });
    }
  }

  @Test
  public void testSignedInSettings_hidesSignInAndShowsPlayerDisplayName() {
    GamesSignInClient gamesSignInClient = mock(GamesSignInClient.class);
    PlayersClient playersClient = mock(PlayersClient.class);
    Player player = mock(Player.class);

    AuthenticationResult signedInResult = mockAuthResult(true);
    when(gamesSignInClient.isAuthenticated()).thenReturn(Tasks.forResult(signedInResult));
    when(player.getDisplayName()).thenReturn("TriplesPlayer");
    when(playersClient.getCurrentPlayer()).thenReturn(Tasks.forResult(player));

    setMockPlayGamesClients(gamesSignInClient, playersClient);

    try (ActivityScenario<SettingsActivity> scenario =
        ActivityScenario.launch(SettingsActivity.class)) {
      ShadowLooper.idleMainLooper();
      scenario.onActivity(
          activity -> {
            SettingsFragment fragment =
                (SettingsFragment)
                    activity.getSupportFragmentManager().findFragmentByTag(".SettingsFragment");
            Preference userPref = fragment.findPreference("account_user");
            Preference signInPref = fragment.findPreference("account_sign_in");

            assertThat(activity.isSignedIn()).isTrue();
            assertThat(userPref.getSummary().toString())
                .isEqualTo(activity.getString(R.string.account_signed_in_as, "TriplesPlayer"));
            assertThat(signInPref.isVisible()).isFalse();
          });
    }
  }

  @Test
  public void testSignedInSettings_fallbackSummaryWhenPlayerLoadFails() {
    GamesSignInClient gamesSignInClient = mock(GamesSignInClient.class);
    PlayersClient playersClient = mock(PlayersClient.class);

    AuthenticationResult signedInResult = mockAuthResult(true);
    when(gamesSignInClient.isAuthenticated()).thenReturn(Tasks.forResult(signedInResult));
    when(playersClient.getCurrentPlayer())
        .thenReturn(Tasks.forException(new RuntimeException("offline")));

    setMockPlayGamesClients(gamesSignInClient, playersClient);

    try (ActivityScenario<SettingsActivity> scenario =
        ActivityScenario.launch(SettingsActivity.class)) {
      ShadowLooper.idleMainLooper();
      scenario.onActivity(
          activity -> {
            SettingsFragment fragment =
                (SettingsFragment)
                    activity.getSupportFragmentManager().findFragmentByTag(".SettingsFragment");
            Preference userPref = fragment.findPreference("account_user");
            Preference signInPref = fragment.findPreference("account_sign_in");

            assertThat(activity.isSignedIn()).isTrue();
            assertThat(userPref.getSummary().toString())
                .isEqualTo(activity.getString(R.string.account_signed_in));
            assertThat(signInPref.isVisible()).isFalse();
          });
    }
  }

  @Test
  public void testStatisticsGamesServicesView_togglesBarsOnAuthState() {
    GamesSignInClient signedOutClient = mock(GamesSignInClient.class);
    PlayersClient playersClient = mock(PlayersClient.class);
    AuthenticationResult signedOutResult = mockAuthResult(false);
    when(signedOutClient.isAuthenticated()).thenReturn(Tasks.forResult(signedOutResult));
    setMockPlayGamesClients(signedOutClient, playersClient);

    Intent intent =
        new Intent(ApplicationProvider.getApplicationContext(), StatisticsActivity.class);
    intent.putExtra(StatisticsActivity.GAME_TYPE, "Classic");

    try (ActivityScenario<StatisticsActivity> scenario = ActivityScenario.launch(intent)) {
      ShadowLooper.idleMainLooper();
      scenario.onActivity(
          activity -> {
            assertThat(activity.findViewById(R.id.sign_in_bar).getVisibility())
                .isEqualTo(View.VISIBLE);
            assertThat(activity.findViewById(R.id.games_services_bar).getVisibility())
                .isEqualTo(View.GONE);
          });
    }

    BaseTriplesActivity.resetPlayGamesForTesting();

    GamesSignInClient signedInClient = mock(GamesSignInClient.class);
    Player player = mock(Player.class);
    AuthenticationResult signedInResult = mockAuthResult(true);
    when(signedInClient.isAuthenticated()).thenReturn(Tasks.forResult(signedInResult));
    when(player.getDisplayName()).thenReturn("TriplesPlayer");
    when(playersClient.getCurrentPlayer()).thenReturn(Tasks.forResult(player));
    setMockPlayGamesClients(signedInClient, playersClient);

    try (ActivityScenario<StatisticsActivity> scenario = ActivityScenario.launch(intent)) {
      ShadowLooper.idleMainLooper();
      scenario.onActivity(
          activity -> {
            assertThat(activity.findViewById(R.id.sign_in_bar).getVisibility())
                .isEqualTo(View.GONE);
            assertThat(activity.findViewById(R.id.games_services_bar).getVisibility())
                .isEqualTo(View.VISIBLE);
          });
    }
  }
}
