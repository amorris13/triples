package com.antsapps.triples;

import static com.google.common.truth.Truth.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.antsapps.triples.backend.Application;
import com.antsapps.triples.backend.ArcadeGame;
import com.antsapps.triples.backend.Card;
import com.antsapps.triples.backend.ClassicGame;
import com.antsapps.triples.backend.Deck;
import com.antsapps.triples.backend.Game;
import com.google.common.collect.Lists;
import java.util.Collections;
import java.util.Date;
import org.junit.Test;

public class CloudSaveManagerTest {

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
}
