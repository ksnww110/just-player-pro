package com.brouken.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import androidx.media3.common.text.Cue;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.brouken.player.osd.subtitle.SubtitleBackground;
import com.brouken.player.osd.subtitle.SubtitleEdgeType;
import com.brouken.player.subtitle.CueModifier;
import com.brouken.player.subtitle.ShadowSpan;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collections;

@RunWith(AndroidJUnit4.class)
public class SubtitleAppearanceDeviceTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test
    public void localBuildLoadsBothPackagedFonts() {
        Paint paint = new Paint();
        for (SubtitleFont font : new SubtitleFont[]{SubtitleFont.JIANGXI, SubtitleFont.WENMING}) {
            Typeface typeface = SubtitleUtils.loadBuiltInSubtitleTypeface(context, font.assetPath);
            assertNotNull(font.name(), typeface);
            assertFalse(typeface.equals(Typeface.DEFAULT));
            paint.setTypeface(typeface);
            for (int codePoint : "简体中文，。！？0123456789ABCxyz".codePoints().toArray()) {
                String glyph = new String(Character.toChars(codePoint));
                assertTrue(font.name() + " lacks " + glyph, paint.hasGlyph(glyph));
            }
        }
    }

    @Test
    public void missingAssetLetsThePlayerUseItsSystemTypeface() {
        assertNull(SubtitleUtils.loadBuiltInSubtitleTypeface(context, "fonts/missing-test-font.ttf"));
    }

    @Test
    public void fontChoiceSurvivesOpeningPreferencesAndSupportsLegacyImports() {
        String name = "subtitle-appearance-device-test";
        SharedPreferences preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE);
        try {
            assertTrue(preferences.edit().clear().commit());
            assertEquals(SubtitleFont.SYSTEM, SubtitleFont.selected(preferences));
            assertTrue(preferences.edit().putBoolean(Prefs.PREF_KEY_SUBTITLE_CUSTOM_FONT_ENABLED, true).commit());
            assertEquals(SubtitleFont.IMPORTED, SubtitleFont.selected(preferences));

            SharedPreferences.Editor editor = preferences.edit();
            SubtitleFont.WENMING.writeTo(editor);
            assertTrue(editor.commit());
            SharedPreferences reopened = context.getSharedPreferences(name, Context.MODE_PRIVATE);
            assertEquals(SubtitleFont.WENMING, SubtitleFont.selected(reopened));
            assertFalse(reopened.getBoolean(Prefs.PREF_KEY_SUBTITLE_CUSTOM_FONT_ENABLED, true));
        } finally {
            context.deleteSharedPreferences(name);
        }
    }

    @Test
    public void overridingBackgroundKeepsOtherSpansAndCanRestoreTheOriginalBox() {
        SpannableString text = new SpannableString("字幕");
        text.setSpan(new BackgroundColorSpan(Color.BLACK), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new ForegroundColorSpan(Color.YELLOW), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        Cue original = new Cue.Builder().setText(text).setWindowColor(Color.RED)
                .setLine(0.2f, Cue.LINE_TYPE_FRACTION).setPosition(0.3f).build();
        CueModifier modifier = new CueModifier(context);
        modifier.setSubtitleEdgeType(SubtitleEdgeType.OutlineShadow);

        modifier.setBackgroundOverrides(true, false);
        Cue withoutBox = modify(modifier, original);
        Spanned styled = (Spanned) withoutBox.text;
        assertEquals(0, styled.getSpans(0, 2, BackgroundColorSpan.class).length);
        assertEquals(Color.YELLOW, styled.getSpans(0, 2, ForegroundColorSpan.class)[0].getForegroundColor());
        assertEquals(Typeface.BOLD, styled.getSpans(0, 2, StyleSpan.class)[0].getStyle());
        assertEquals(1, styled.getSpans(0, 2, ShadowSpan.class).length);
        assertTrue(withoutBox.windowColorSet);
        assertEquals(Color.RED, withoutBox.windowColor);
        assertEquals(original.line, withoutBox.line, 0f);
        assertEquals(original.position, withoutBox.position, 0f);

        modifier.setBackgroundOverrides(false, true);
        Cue withoutWindow = modify(modifier, original);
        assertFalse(withoutWindow.windowColorSet);
        assertEquals(1, ((Spanned) withoutWindow.text).getSpans(0, 2, BackgroundColorSpan.class).length);

        modifier.setBackgroundOverrides(false, false);
        Cue restored = modify(modifier, original);
        assertTrue(restored.windowColorSet);
        assertEquals(1, ((Spanned) restored.text).getSpans(0, 2, BackgroundColorSpan.class).length);
    }

    @Test
    public void backgroundModesResolveColorsAndLeaveBitmapCuesIntact() {
        assertEquals(Color.TRANSPARENT, SubtitleBackground.TRANSPARENT.resolve(Color.RED));
        assertEquals(0x80000000, SubtitleBackground.TRANSLUCENT.resolve(Color.RED));
        assertEquals(Color.BLACK, SubtitleBackground.OPAQUE.resolve(Color.RED));
        assertEquals(Color.RED, SubtitleBackground.ORIGINAL.resolve(Color.RED));

        Bitmap bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        try {
            Cue picture = new Cue.Builder().setBitmap(bitmap).build();
            CueModifier modifier = new CueModifier(context);
            modifier.setBackgroundOverrides(true, true);
            assertSame(picture, modify(modifier, picture));
        } finally {
            bitmap.recycle();
        }
    }

    @Test
    public void backgroundStepsRoundTripAndLegacyValuesKeepTheirMeaning() {
        assertEquals(0, SubtitleBackground.opacity(null));
        assertEquals(0, SubtitleBackground.opacity("TRANSPARENT"));
        assertEquals(50, SubtitleBackground.opacity("TRANSLUCENT"));
        assertEquals(100, SubtitleBackground.opacity("OPAQUE"));
        assertEquals(SubtitleBackground.FOLLOW_ORIGINAL, SubtitleBackground.opacity("ORIGINAL"));
        for (int percent = 0; percent <= 100; percent += 10) {
            assertEquals(percent, SubtitleBackground.opacity(SubtitleBackground.storedOpacity(percent)));
            assertEquals(Math.round(255 * percent / 100f),
                    Color.alpha(SubtitleBackground.resolveOpacity(percent, Color.RED)));
        }
    }

    @Test
    public void textOpacityPreservesEmbeddedRgbBackgroundAndOriginalAlpha() {
        int embeddedColor = 0x80654321;
        SpannableString text = new SpannableString("字幕");
        text.setSpan(new ForegroundColorSpan(embeddedColor), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new BackgroundColorSpan(Color.BLACK), 0, 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        Cue original = new Cue.Builder().setText(text).build();
        CueModifier modifier = new CueModifier(context);
        modifier.setTextOpacity(50);
        Spanned faded = (Spanned) modify(modifier, original).text;
        assertEquals(0x40654321, faded.getSpans(0, 2, ForegroundColorSpan.class)[0].getForegroundColor());
        assertEquals(Color.BLACK, faded.getSpans(0, 2, BackgroundColorSpan.class)[0].getBackgroundColor());
        modifier.setTextOpacity(100);
        Spanned restored = (Spanned) modify(modifier, original).text;
        assertEquals(embeddedColor,
                restored.getSpans(0, 2, ForegroundColorSpan.class)[0].getForegroundColor());
    }

    private static Cue modify(CueModifier modifier, Cue cue) {
        return modifier.modifyCues(Collections.singletonList(cue)).get(0);
    }
}
