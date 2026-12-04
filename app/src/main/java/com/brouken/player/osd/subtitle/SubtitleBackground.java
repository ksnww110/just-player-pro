package com.brouken.player.osd.subtitle;

import android.graphics.Color;

import androidx.annotation.ColorInt;

public enum SubtitleBackground {
    TRANSPARENT(Color.TRANSPARENT),
    TRANSLUCENT(0x80000000),
    OPAQUE(Color.BLACK),
    ORIGINAL(Color.TRANSPARENT);

    public static final int FOLLOW_ORIGINAL = -1;
    public static final int STEP = 10;
    public static final int FULL_OPACITY = 100;
    public static final int OPACITY_CHOICES = FULL_OPACITY / STEP + 1;

    @ColorInt
    private final int color;

    SubtitleBackground(@ColorInt int color) {
        this.color = color;
    }

    @ColorInt
    public int resolve(@ColorInt int systemColor) {
        return this == ORIGINAL ? systemColor : color;
    }

    public static int opacity(String stored) {
        if (stored == null) {
            return 0;
        }
        switch (stored) {
            case "ORIGINAL": return FOLLOW_ORIGINAL;
            case "TRANSPARENT": return 0;
            case "TRANSLUCENT": return 50;
            case "OPAQUE": return FULL_OPACITY;
            default:
                try {
                    return snapOpacity(Integer.parseInt(stored));
                } catch (NumberFormatException e) {
                    return 0;
                }
        }
    }

    public static int snapOpacity(int percent) {
        return Math.round(Math.max(0, Math.min(FULL_OPACITY, percent)) / (float) STEP) * STEP;
    }

    public static String storedOpacity(int percent) {
        switch (percent) {
            case FOLLOW_ORIGINAL: return ORIGINAL.name();
            case 0: return TRANSPARENT.name();
            case 50: return TRANSLUCENT.name();
            case FULL_OPACITY: return OPAQUE.name();
            default: return Integer.toString(snapOpacity(percent));
        }
    }

    @ColorInt
    public static int resolveOpacity(int percent, @ColorInt int systemColor) {
        return percent == FOLLOW_ORIGINAL ? systemColor : multiplyAlpha(Color.BLACK, percent);
    }

    @ColorInt
    public static int multiplyAlpha(@ColorInt int color, int percent) {
        return (color & 0x00ffffff) | (Math.round(Color.alpha(color) * (percent / 100f)) << 24);
    }

    public static String percentLabel(int value, java.util.Locale locale) {
        return java.text.NumberFormat.getPercentInstance(locale).format(value / 100d);
    }
}
