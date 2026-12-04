package com.brouken.player;

import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

/** Volume gestures use the current media stream, including external audio routes. */
final class GestureVolume {
    private static final int STREAM = AudioManager.STREAM_MUSIC;
    private static final long SYNC_MS = 160;
    private final AudioManager audio;
    private final GestureLevelView levelView;
    private final Runnable sync = this::syncVisibleLevel;
    private float target;
    private int step;
    private int max;
    private int min;
    private boolean muted;
    private boolean fixed;
    private boolean adjusting;
    private boolean volumeDenied;
    private long syncUntil;

    GestureVolume(AudioManager audio, GestureLevelView levelView) {
        this.audio = audio;
        this.levelView = levelView;
    }

    void start() {
        volumeDenied = false;
        adjusting = true;
        readStream();
        target = actual();
        levelView.update(target, target);
        levelView.postDelayed(sync, SYNC_MS);
    }

    void adjust(float delta) {
        if (max <= 0 || volumeDenied || fixed) {
            return;
        }
        target = CustomPlayerView.clampLevel(target + delta);
        int wanted = Math.max(min, Math.round(target * max));
        if (wanted != step || (muted && wanted > min)) {
            try {
                audio.setStreamVolume(STREAM, wanted, AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE);
            } catch (SecurityException e) {
                volumeDenied = true;
                Log.w(Utils.TAG, "Media volume adjustment unavailable", e);
            }
            readStream();
            if (volumeDenied || step != wanted || (muted && wanted > min)) {
                target = actual();
            }
        }
        if (step < max && PlayerActivity.boostLevel > 0) {
            PlayerActivity.boostLevel = 0;
            PlayerActivity.applyBoostLevel();
        }
        levelView.update(target, actual());
    }

    private boolean readStream() {
        int newMax = audio.getStreamMaxVolume(STREAM);
        int newMin = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? audio.getStreamMinVolume(STREAM) : 0;
        int newStep = audio.getStreamVolume(STREAM);
        boolean isMuted = audio.isStreamMute(STREAM);
        boolean isFixed = audio.isVolumeFixed();
        boolean changed = newMax != max || newMin != min || newStep != step
                || isMuted != muted || isFixed != fixed;
        max = newMax;
        min = newMin;
        step = newStep;
        muted = isMuted;
        fixed = isFixed;
        return changed;
    }

    private float actual() {
        return muted || max <= 0 ? 0f : CustomPlayerView.clampLevel(step / (float) max);
    }

    void finish() {
        adjusting = false;
        syncUntil = SystemClock.uptimeMillis() + GestureLevelView.HOLD_MS;
        readStream();
        target = actual();
        levelView.update(target, target);
    }

    void stopSync() {
        adjusting = false;
        levelView.removeCallbacks(sync);
    }

    private void syncVisibleLevel() {
        if (readStream()) {
            target = actual();
            levelView.update(target, target);
        }
        if (adjusting || SystemClock.uptimeMillis() < syncUntil) {
            levelView.postDelayed(sync, SYNC_MS);
        }
    }
}
