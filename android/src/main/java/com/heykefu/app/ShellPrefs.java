package com.heykefu.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Local shell preferences matching iOS Appearance, AssigneeDisplay, and picked Space. */
final class ShellPrefs {
    static final String APPEARANCE_SYSTEM = "system";
    static final String APPEARANCE_LIGHT = "light";
    static final String APPEARANCE_DARK = "dark";

    static final String ASSIGNEE_PHOTO = "photo";
    static final String ASSIGNEE_NAME = "name";
    static final String ASSIGNEE_NONE = "none";

    private static final String PREFS = "heykefu_shell_prefs";
    private static final String KEY_APPEARANCE = "shell.appearance";
    private static final String KEY_ASSIGNEE_DISPLAY = "inbox.list.assignee";
    private static final String KEY_PICKED_SPACE_PREFIX = "spaces.picked.";

    private final SharedPreferences prefs;

    ShellPrefs(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    String appearance() {
        String value = prefs.getString(KEY_APPEARANCE, APPEARANCE_SYSTEM);
        if (APPEARANCE_LIGHT.equals(value) || APPEARANCE_DARK.equals(value)) return value;
        return APPEARANCE_SYSTEM;
    }

    void setAppearance(String value) {
        String clean = APPEARANCE_LIGHT.equals(value) || APPEARANCE_DARK.equals(value) ? value : APPEARANCE_SYSTEM;
        prefs.edit().putString(KEY_APPEARANCE, clean).apply();
    }

    String assigneeDisplay() {
        String value = prefs.getString(KEY_ASSIGNEE_DISPLAY, ASSIGNEE_PHOTO);
        if (ASSIGNEE_NAME.equals(value) || ASSIGNEE_NONE.equals(value)) return value;
        return ASSIGNEE_PHOTO;
    }

    void setAssigneeDisplay(String value) {
        String clean = ASSIGNEE_NAME.equals(value) || ASSIGNEE_NONE.equals(value) ? value : ASSIGNEE_PHOTO;
        prefs.edit().putString(KEY_ASSIGNEE_DISPLAY, clean).apply();
    }

    String pickedSpace(String userId) {
        if (userId == null || userId.isEmpty()) return "";
        return prefs.getString(KEY_PICKED_SPACE_PREFIX + userId, "");
    }

    void setPickedSpace(String userId, String spaceId) {
        if (userId == null || userId.isEmpty()) return;
        SharedPreferences.Editor editor = prefs.edit();
        if (spaceId == null || spaceId.isEmpty()) editor.remove(KEY_PICKED_SPACE_PREFIX + userId);
        else editor.putString(KEY_PICKED_SPACE_PREFIX + userId, spaceId);
        editor.apply();
    }
}
