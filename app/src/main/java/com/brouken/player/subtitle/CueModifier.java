package com.brouken.player.subtitle;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.fonts.FontStyle;
import android.os.Build;
import android.text.SpannableString;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.DisplayMetrics;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.media3.common.text.Cue;

import com.brouken.player.osd.subtitle.SubtitleEdgeType;
import com.brouken.player.osd.subtitle.SubtitleBackground;
import com.brouken.player.osd.subtitle.SubtitleTypeface;

import java.util.ArrayList;
import java.util.List;

public class CueModifier {

    private final ShadowSpan shadowSpan;

    private SubtitleTypeface subtitleTypeface;
    private Typeface italicTypeface;
    private SubtitleEdgeType subtitleEdgeType;

    // bottom padding ignores positioned cues, so bottom cues get an explicit line
    private float bottomFraction = 0.08f;
    private float pictureTop;
    private float pictureBottom = 1f;

    // same units and direction as the value given to mpv
    public void setVerticalPosition(final int position) {
        bottomFraction = Math.max(0f, Math.min(0.9f, 0.08f + position * 0.01f));
    }

    // off works like mpv's "strip": every line at the bottom middle, wherever the file put it
    private boolean embeddedStyles = true;
    private boolean overrideTextBackground;
    private boolean overrideWindowBackground;
    private int textOpacity = SubtitleBackground.FULL_OPACITY;

    public void setEmbeddedStyles(final boolean embedded) {
        embeddedStyles = embedded;
    }

    public void setBackgroundOverrides(final boolean textBackground, final boolean windowBackground) {
        overrideTextBackground = textBackground;
        overrideWindowBackground = windowBackground;
    }

    public void setTextOpacity(final int percent) {
        textOpacity = percent;
    }

    // extra room under the subtitles, as a share of the picture
    private float lift;

    public void setLift(final float fraction) {
        lift = Math.max(0f, Math.min(0.5f, fraction));
    }

    // fractions of the subtitle view's height
    public void setPictureArea(final float top, final float bottom) {
        pictureTop = Math.max(0f, Math.min(1f, top));
        pictureBottom = Math.max(pictureTop, Math.min(1f, bottom));
    }

    public CueModifier(Context context) {
        DisplayMetrics displayMetrics = context.getResources().getDisplayMetrics();
        int oneDpInPx = Math.round((1f * displayMetrics.densityDpi) / DisplayMetrics.DENSITY_DEFAULT);
        shadowSpan = new ShadowSpan(oneDpInPx, oneDpInPx);
    }

    @SuppressLint("InlinedApi")
    public void setSubtitleTypeface(SubtitleTypeface subtitleTypeface, Typeface typeface) {
        this.subtitleTypeface = subtitleTypeface;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            this.italicTypeface = Typeface.create(typeface, FontStyle.FONT_WEIGHT_MEDIUM, true);
        }
    }

    public SubtitleTypeface getSubtitleTypeface() {
        return subtitleTypeface;
    }

    public void setSubtitleEdgeType(SubtitleEdgeType edgeType) {
        this.subtitleEdgeType = edgeType;
    }

    public SubtitleEdgeType getSubtitleEdgeType() {
        return subtitleEdgeType;
    }

    public void setShadowColor(@ColorInt int shadowColor) {
        shadowSpan.setShadowColor(shadowColor);
    }

    @ColorInt
    public int getShadowColor() {
        return shadowSpan.getShadowColor();
    }

    public List<Cue> modifyCues(@NonNull List<Cue> cues) {
        List<Cue> modifiedCues = new ArrayList<>(cues.size());
        for (int i = 0; i < cues.size(); i++) {
            modifiedCues.add(modifyCue(cues.get(i)));
        }
        return modifiedCues;
    }

    private Cue modifyCue(Cue cue) {
        if (cue.text == null) {
            return cue;
        }

        // Keep the player's original spans intact so switching back can restore them.
        SpannableString spannableString = new SpannableString(cue.text);
        if (textOpacity != SubtitleBackground.FULL_OPACITY) {
            for (ForegroundColorSpan span : spannableString.getSpans(
                    0, spannableString.length(), ForegroundColorSpan.class)) {
                ForegroundColorSpan adjusted = new ForegroundColorSpan(
                        SubtitleBackground.multiplyAlpha(span.getForegroundColor(), textOpacity));
                spannableString.setSpan(adjusted, spannableString.getSpanStart(span),
                        spannableString.getSpanEnd(span), spannableString.getSpanFlags(span));
                spannableString.removeSpan(span);
            }
        }
        if (overrideTextBackground) {
            for (BackgroundColorSpan span : spannableString.getSpans(
                    0, spannableString.length(), BackgroundColorSpan.class)) {
                spannableString.removeSpan(span);
            }
        }
        addTextPaintModifier(spannableString);
        modifyItalicTypeface(spannableString);
        addShadow(spannableString);

        final Cue.Builder builder = cue.buildUpon().setText(spannableString);
        if (overrideWindowBackground) {
            builder.clearWindowColor();
        }
        placeAtBottom(cue, builder);
        return builder.build();
    }

    private void placeAtBottom(final Cue cue, final Cue.Builder builder) {
        final float height = pictureBottom - pictureTop;
        if (height <= 0f) {
            return;
        }

        if (embeddedStyles && isSign(cue)) {
            return;
        }

        final float line = pictureBottom - Math.min(0.9f, bottomFraction + lift) * height;
        builder.setLine(Math.max(pictureTop, Math.min(pictureBottom, line)),
                        Cue.LINE_TYPE_FRACTION)
                .setLineAnchor(Cue.ANCHOR_TYPE_END);
        if (!embeddedStyles) {
            builder.setPosition(0.5f).setPositionAnchor(Cue.ANCHOR_TYPE_MIDDLE)
                    .setTextAlignment(null).setSize(Cue.DIMEN_UNSET);
        } else if (cue.position == Cue.DIMEN_UNSET) {
            builder.setPosition(0.5f).setPositionAnchor(Cue.ANCHOR_TYPE_MIDDLE);
        }
    }

    // a cue in the top half is a sign; negative lines count up from the bottom
    static boolean isSign(final Cue cue) {
        if (cue.line == Cue.DIMEN_UNSET) {
            return false;
        }
        if (cue.lineType == Cue.LINE_TYPE_FRACTION) {
            return cue.line < 0.5f;
        }
        return cue.line >= 0;
    }

    private boolean addTextPaintModifier(SpannableString spannableString) {
        spannableString.setSpan(new TextPaintModifierSpan(), 0, spannableString.length(), 0);
        return true;
    }

    private boolean modifyItalicTypeface(SpannableString spannableString) {
        boolean modified = false;
        if (subtitleTypeface == SubtitleTypeface.Medium && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            StyleSpan[] styleSpans = spannableString.getSpans(0, spannableString.length(), StyleSpan.class);
            for (StyleSpan span : styleSpans) {
                if (span.getStyle() == Typeface.ITALIC) {
                    int start = spannableString.getSpanStart(span);
                    int end = spannableString.getSpanEnd(span);
                    int flags = spannableString.getSpanFlags(span);
                    spannableString.removeSpan(span);
                    TypefaceSpan newSpan = new TypefaceSpan(italicTypeface);
                    spannableString.setSpan(newSpan, start, end, flags);
                    modified = true;
                }
            }
        }
        return modified;
    }

    private boolean addShadow(SpannableString spannableString) {
        if (subtitleEdgeType == SubtitleEdgeType.OutlineShadow) {
            spannableString.setSpan(shadowSpan, 0, spannableString.length(), 0);
            return true;
        }
        return false;
    }

}
