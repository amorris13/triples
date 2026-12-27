package com.antsapps.triples;

import com.google.android.gms.games.PlayGamesSdk;

public class TriplesApplication extends android.app.Application {
  @Override
  public void onCreate() {
    super.onCreate();
    PlayGamesSdk.initialize(this);
  }
}
