package com.brouken.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.appcompat.content.res.AppCompatResources;

import java.text.NumberFormat;

/** The floating control is drawn independently of the video and subtitle views. */
final class GestureLevelView extends View {
    static final long HOLD_MS = 800;
    private static final long FADE_IN_MS = 80;
    private static final long FADE_OUT_MS = 200;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private final Drawable sun;
    private final Drawable speaker;
    private final Drawable mute;
    private final NumberFormat percent;
    private final float dp;
    private final Runnable fadeOut = () -> animate().alpha(0f).setDuration(FADE_OUT_MS)
            .withEndAction(() -> setVisibility(INVISIBLE)).start();
    private float target;
    private float actual;
    private boolean brightness;
    private int lastPercent = -1;
    private String label = "";

    GestureLevelView(Context context) {
        super(context);
        dp = getResources().getDisplayMetrics().density;
        percent = NumberFormat.getPercentInstance(getResources().getConfiguration().getLocales().get(0));
        sun = icon(R.drawable.ic_brightness_medium_24);
        speaker = icon(R.drawable.ic_volume_up_24dp);
        mute = icon(R.drawable.ic_volume_off_24dp);
        setVisibility(INVISIBLE);
        setAlpha(0f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private Drawable icon(int id) {
        Drawable drawable = AppCompatResources.getDrawable(getContext(), id).mutate();
        drawable.setTint(Color.WHITE);
        return drawable;
    }

    void show(boolean brightness) {
        this.brightness = brightness;
        removeCallbacks(fadeOut);
        animate().cancel();
        if (getVisibility() != VISIBLE || getAlpha() < 1f) {
            setVisibility(VISIBLE);
            animate().alpha(1f).setDuration(FADE_IN_MS).start();
        }
    }

    void update(float target, float actual) {
        this.target = target;
        this.actual = actual;
        int rounded = Math.round(100f * actual);
        if (rounded != lastPercent) {
            lastPercent = rounded;
            label = percent.format(rounded / 100d);
        }
        postInvalidateOnAnimation();
    }

    void finish() {
        removeCallbacks(fadeOut);
        postDelayed(fadeOut, HOLD_MS);
    }

    void hide() {
        removeCallbacks(fadeOut);
        animate().cancel();
        setVisibility(INVISIBLE);
        setAlpha(0f);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float center = getWidth() / 2f;
        float height = Math.min(184 * dp, getHeight() * 0.72f);
        float top = (getHeight() - height) / 2f;
        float bottom = top + height;
        float radius = 20 * dp;
        paint.setColor(0xc8212121);
        canvas.drawRoundRect(center - radius, top, center + radius, bottom, radius, radius, paint);

        float trackTop = top + 13 * dp;
        float trackBottom = bottom - 51 * dp;
        if (trackBottom > trackTop) {
            float barRadius = 5 * dp;
            track.set(center - barRadius, trackTop, center + barRadius, trackBottom);
            paint.setColor(0x46ffffff);
            canvas.drawRoundRect(track, barRadius, barRadius, paint);
            if (target > 0f) {
                float filled = track.height() * target;
                paint.setColor(0xfff5f5f5);
                float fillRadius = Math.min(barRadius, filled / 2f);
                canvas.drawRoundRect(track.left, trackBottom - filled, track.right,
                        trackBottom, fillRadius, fillRadius, paint);
            }
            // The fill follows the finger. The tick and number confirm the real audio step.
            if (!brightness && Math.abs(target - actual) > 0.001f) {
                float y = trackBottom - track.height() * actual;
                paint.setColor(0xfff5f5f5);
                canvas.drawRect(track.right + 2 * dp, y - dp, track.right + 6 * dp, y + dp, paint);
            }
        }

        Drawable icon = brightness ? sun : actual > 0f ? speaker : mute;
        int iconSize = Math.round(19 * dp);
        int left = Math.round(center - iconSize / 2f);
        int iconTop = Math.round(bottom - 44 * dp);
        icon.setBounds(left, iconTop, left + iconSize, iconTop + iconSize);
        icon.draw(canvas);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(11 * dp);
        canvas.drawText(label, center, bottom - 10 * dp, paint);
    }

    @Override
    protected void onDetachedFromWindow() {
        hide();
        super.onDetachedFromWindow();
    }
}
