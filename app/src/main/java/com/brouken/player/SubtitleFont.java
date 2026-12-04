package com.brouken.player;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

public enum SubtitleFont {
    SYSTEM(R.string.pref_subtitle_font_system, null),
    JIANGXI(R.string.pref_subtitle_font_jiangxi, "fonts/江西拙楷.ttf"),
    WENMING(R.string.pref_subtitle_font_wenming, "fonts/猫啃网文明宋-H.ttf"),
    IMPORTED(R.string.pref_subtitle_font_imported, null);

    @StringRes
    private final int label;
    @Nullable
    final String assetPath;

    SubtitleFont(@StringRes int label, @Nullable String assetPath) {
        this.label = label;
        this.assetPath = assetPath;
    }

    public int label() {
        return label;
    }

    public String quickLabel(Context context) {
        return assetPath == null ? context.getString(label)
                : assetPath.substring(assetPath.lastIndexOf('/') + 1, assetPath.lastIndexOf('.'));
    }

    public static SubtitleFont selected(SharedPreferences preferences) {
        String stored = preferences.getString(Prefs.PREF_KEY_SUBTITLE_FONT, null);
        if (stored != null) {
            return Prefs.valueOfEnum(SubtitleFont.class, stored, SYSTEM);
        }
        return preferences.getBoolean(Prefs.PREF_KEY_SUBTITLE_CUSTOM_FONT_ENABLED, false)
                ? IMPORTED : SYSTEM;
    }

    public void writeTo(SharedPreferences.Editor editor) {
        editor.putString(Prefs.PREF_KEY_SUBTITLE_FONT, name());
        // The MPV adapter still reads the existing imported-font preference.
        editor.putBoolean(Prefs.PREF_KEY_SUBTITLE_CUSTOM_FONT_ENABLED, this == IMPORTED);
    }
}
