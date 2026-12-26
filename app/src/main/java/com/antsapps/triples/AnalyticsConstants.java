package com.antsapps.triples;

/** Constants for use with analytics events. */
public class AnalyticsConstants {

  public static class Param {
    public static final String GAME_TYPE = "game_type";
    public static final String SETTING_NAME = "setting_name";
    public static final String SETTING_VALUE = "setting_value";
    public static final String MODE = "mode";
    public static final String TAB_NAME = "tab_name";
    public static final String HINT_USED = "hint_used";
    public static final String TRIGGER_SOURCE = "trigger_source";
    public static final String TRIGGER_SOURCE_MENU = "menu";
    public static final String TRIGGER_SOURCE_SNACKBAR = "snackbar";
    public static final String TRIGGER_SOURCE_AUTO = "auto";
    public static final String DURATION = "duration";
    public static final String TRIPLES_FOUND = "triples_found";
    public static final String SNAPSHOT_NAME = "snapshot_name";
    public static final String OPERATION = "operation";
    public static final String PAYLOAD_BYTES = "payload_bytes";
    public static final String MAX_BYTES = "max_bytes";
    public static final String USAGE_PERCENT = "usage_percent";
    public static final String GAME_COUNT = "game_count";
    public static final String REPLAY_COUNT = "replay_count";
    public static final String REPLAYS_DROPPED = "replays_dropped";
    public static final String GAMES_DROPPED = "games_dropped";
    public static final String TRUNCATED = "truncated";
    public static final String ERROR_CODE = "error_code";
    public static final String ERROR_TYPE = "error_type";

    private Param() {}
    ;
  }

  public static class Event {

    public static final String NEW_GAME = "new_game";
    public static final String FINISH_GAME = "complete_game";
    public static final String VIEW_HELP = "view_help";
    public static final String PAUSE_GAME = "pause_game";
    public static final String RESUME_GAME = "resume_game";
    public static final String USE_HINT = "use_hint";
    public static final String SHUFFLE_CARDS = "shuffle_cards";
    public static final String SIGN_IN = "sign_in";
    public static final String SIGN_OUT = "sign_out";
    public static final String CHANGE_SETTING = "change_setting";
    public static final String SWITCH_GAME_MODE = "switch_game_mode";
    public static final String SELECT_TAB = "select_tab";
    public static final String FIND_TRIPLE = "find_triple";
    public static final String SHOW_EXPLANATION = "show_explanation";
    public static final String CLOUD_SAVE_SNAPSHOT = "cloud_save_snapshot";
    public static final String CLOUD_SAVE_ERROR = "cloud_save_error";

    private Event() {}
    ;
  }

  private AnalyticsConstants() {}
  ;
}
