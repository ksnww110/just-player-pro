package com.brouken.player.osd.subtitle;

import android.graphics.Color;

import androidx.annotation.ColorInt;

public enum SubtitleBackground {
    TRANSPARENT(Color.TRANSPARENT),
    TRANSLUCENT(0x80000000),
    OPAQUE(Color.BLACK),
    ORIGINAL(Color.TRANSPARENT);

    @ColorInt
    private final int color;

    SubtitleBackground(@ColorInt int color) {
        this.color = color;
    }

    @ColorInt
    public int resolve(@ColorInt int systemColor) {
        return this == ORIGINAL ? systemColor : color;
    }
}
