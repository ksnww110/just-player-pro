package com.brouken.player;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.AudioManager;
import android.os.Build;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.GestureDetectorCompat;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.text.CueGroup;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;

import com.brouken.player.subtitle.CueModifier;

import java.util.Collections;

public class CustomPlayerView extends PlayerView implements GestureDetector.OnGestureListener, ScaleGestureDetector.OnScaleGestureListener {

    private final GestureDetectorCompat mDetector;

    private Orientation gestureOrientation = Orientation.UNKNOWN;
    private float gestureScrollX = 0f;
    private boolean handleTouch;
    private long seekStart;
    private long seekChange;
    private long seekMax;
    private long seekLastPosition;
    public boolean seekProgress;
    private static final float VERTICAL_SENSITIVITY = 1.25f;
    private static final float RESTORE_AUTO_THRESHOLD = 0.06f;
    private final GestureLevelView gestureLevel;
    private final GestureVolume gestureVolume;
    private boolean adjustingLevel;
    private boolean adjustingBrightness;
    private boolean startedAtMinimumBrightness;
    private float gestureStartY;
    private float lastGestureY;
    private float levelTarget;
    private float gestureHeight;

    private final float IGNORE_BORDER = Utils.dpToPx(24);
    private final float SCROLL_STEP = Utils.dpToPx(16);
    private final float SCROLL_STEP_SEEK = Utils.dpToPx(8);
    @SuppressWarnings("FieldCanBeLocal")
    private final long SEEK_STEP = 1000;
    public static final int MESSAGE_TIMEOUT_TOUCH = 400;
    public static final int MESSAGE_TIMEOUT_KEY = 800;
    public static final int MESSAGE_TIMEOUT_LONG = 1400;

    private boolean restorePlayState;
    private boolean canScale = true;
    private boolean isHandledLongPress = false;
    public long keySeekStart = -1;
    public int volumeUpsInRow = 0;

    private final ScaleGestureDetector mScaleDetector;
    private float mScaleFactor = 1.f;
    private float mScaleFactorFit;
    Rect systemGestureExclusionRect = new Rect();

    public final Runnable textClearRunnable = () -> {
        setCustomErrorMessage(null);
        clearIcon();
        keySeekStart = -1;
    };

    private BrightnessControl brightnessControl;

    private final TextView exoErrorMessage;
    private final View exoProgress;
    private final ComponentListener componentListener;
    public final CueModifier cueModifier;

    public CustomPlayerView(Context context) {
        this(context, null);
    }

    public CustomPlayerView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public CustomPlayerView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);

        componentListener = new ComponentListener();
        mDetector = new GestureDetectorCompat(context, this);
        cueModifier = new CueModifier(getContext());

        exoErrorMessage = findViewById(R.id.exo_error_message);
        exoProgress = findViewById(R.id.exo_progress);

        mScaleDetector = new ScaleGestureDetector(context, this);
        gestureLevel = new GestureLevelView(context);
        gestureVolume = new GestureVolume(context.getSystemService(AudioManager.class), gestureLevel);
        FrameLayout.LayoutParams levelParams = new FrameLayout.LayoutParams(
                Utils.dpToPx(54), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.LEFT);
        levelParams.leftMargin = levelParams.rightMargin = Utils.dpToPx(12);
        addView(gestureLevel, levelParams);

        // on TV the click never arrives; the activity's key handling unlocks there
        exoErrorMessage.setOnClickListener(v -> {
            if (PlayerActivity.locked) {
                PlayerActivity.locked = false;
                Utils.showText(CustomPlayerView.this, "", MESSAGE_TIMEOUT_LONG);
                setIconLock(false);
            }
        });
    }

    // the lock check here also catches auto-show, player rebuilds and PiP
    @Override
    public void showController() {
        if (PlayerActivity.locked) {
            return;
        }
        super.showController();
    }

    // with no media the controls are the only way to open anything
    @Override
    public void hideController() {
        if (!PlayerActivity.haveMedia) {
            return;
        }
        super.hideController();
    }

    public void clearIcon() {
        exoErrorMessage.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, 0);
        setHighlight(false);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (PlayerActivity.restoreControllerTimeout) {
            setControllerShowTimeoutMs(PlayerActivity.CONTROLLER_TIMEOUT);
            PlayerActivity.restoreControllerTimeout = false;
        }

        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            gestureOrientation = Orientation.UNKNOWN;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && gestureOrientation == Orientation.UNKNOWN)
            mScaleDetector.onTouchEvent(ev);

        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (PlayerActivity.snackbar != null && PlayerActivity.snackbar.isShown()) {
                    PlayerActivity.snackbar.dismiss();
                    handleTouch = false;
                } else {
                    removeCallbacks(textClearRunnable);
                    handleTouch = true;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (PlayerActivity.locked) {
                    finishVerticalGesture();
                } else if (adjustingLevel && ev.getPointerCount() == 1) {
                    updateVerticalGesture(ev.getY());
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                finishVerticalGesture();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (adjustingLevel && !PlayerActivity.locked && ev.getActionMasked() == MotionEvent.ACTION_UP) {
                    updateVerticalGesture(ev.getY());
                }
                finishVerticalGesture();
                endSpeedBoost();
                if (handleTouch) {
                    if (gestureOrientation == Orientation.HORIZONTAL) {
                        setCustomErrorMessage(null);
                        // the swipe seeked to keyframes; next seeks are exact again
                        com.brouken.player.engine.SeekPrecision.exact(PlayerActivity.player);
                    } else {
                        postDelayed(textClearRunnable, isHandledLongPress ? MESSAGE_TIMEOUT_LONG : MESSAGE_TIMEOUT_TOUCH);
                    }

                    if (restorePlayState) {
                        restorePlayState = false;
                        if (PlayerActivity.player != null) {
                            PlayerActivity.player.play();
                        }
                    }

                    setControllerAutoShow(true);

                    if (seekProgress) {
                        seekProgress = false;
                        hideControllerImmediately();
                    }
                    break;
                }
        }

        if (handleTouch)
            mDetector.onTouchEvent(ev);

        // handle all events to avoid conflict with internal handlers
        return true;
    }

    @Override
    public boolean onDown(MotionEvent motionEvent) {
        gestureScrollX = 0;
        gestureOrientation = Orientation.UNKNOWN;
        isHandledLongPress = false;

        return false;
    }

    @Override
    public void onShowPress(MotionEvent motionEvent) {
    }



    @Override
    public boolean onSingleTapUp(MotionEvent motionEvent) {
        return false;
    }

    public boolean tap() {
        if (PlayerActivity.locked) {
            // with the locked timeline on, stay as long as the controls would
            final PlayerActivity activity = getContext() instanceof PlayerActivity
                    ? (PlayerActivity) getContext() : null;
            final boolean timeline = activity != null && activity.showLockedTimeline(0);
            Utils.showText(this, "",
                    timeline ? PlayerActivity.CONTROLLER_TIMEOUT : MESSAGE_TIMEOUT_LONG);
            setIconLock(true);
            return true;
        }

        // this view's own state, not the value cached when the controls began to show
        if (!isControllerFullyVisible()) {
            showController();
            return true;
        } else if (PlayerActivity.haveMedia && PlayerActivity.player != null) {
            hideController();
            return true;
        }

        // PlayerView can't reshow the controls without a player, so keep them
        return true;
    }

    @Override
    public boolean onScroll(MotionEvent motionEvent, MotionEvent motionEvent1, float distanceX, float distanceY) {
        if (mScaleDetector.isInProgress() || PlayerActivity.player == null || PlayerActivity.locked
                || motionEvent == null || motionEvent1.getPointerCount() != 1) {
            return false;
        }

        if (motionEvent.getY() < IGNORE_BORDER || motionEvent.getX() < IGNORE_BORDER ||
                motionEvent.getY() > getHeight() - IGNORE_BORDER || motionEvent.getX() > getWidth() - IGNORE_BORDER)
            return false;

        if (gestureOrientation == Orientation.UNKNOWN) {
            float x = motionEvent.getX() - motionEvent1.getX();
            float y = motionEvent.getY() - motionEvent1.getY();
            if (Math.abs(y) > Math.abs(x)) {
                gestureOrientation = Orientation.VERTICAL;
                startVerticalGesture(motionEvent, motionEvent1);
                return true;
            }
        }

        if (gestureOrientation == Orientation.HORIZONTAL || gestureOrientation == Orientation.UNKNOWN) {
            gestureScrollX += distanceX;
            if (Math.abs(gestureScrollX) > SCROLL_STEP || (gestureOrientation == Orientation.HORIZONTAL && Math.abs(gestureScrollX) > SCROLL_STEP_SEEK)) {
                setControllerAutoShow(false);

                if (gestureOrientation == Orientation.UNKNOWN) {
                    if (PlayerActivity.player.isPlaying()) {
                        restorePlayState = true;
                        PlayerActivity.player.pause();
                    }
                    clearIcon();
                    seekLastPosition = seekStart = PlayerActivity.player.getCurrentPosition();
                    seekChange = 0L;
                    seekMax = PlayerActivity.player.getDuration();

                    if (!isControllerFullyVisible()) {
                        seekProgress = true;
                        showProgress();
                    }
                }

                gestureOrientation = Orientation.HORIZONTAL;
                long position = 0;
                float distanceDiff = Math.max(0.5f, Math.min(Math.abs(Utils.pxToDp(distanceX) / 4), 10.f));

                if (PlayerActivity.haveMedia) {
                    if (gestureScrollX > 0) {
                        if (seekStart + seekChange - SEEK_STEP  * distanceDiff >= 0) {
                            com.brouken.player.engine.SeekPrecision.apply(
                                    PlayerActivity.player, SeekParameters.PREVIOUS_SYNC);
                            seekChange -= SEEK_STEP * distanceDiff;
                            position = seekStart + seekChange;
                            PlayerActivity.player.seekTo(position);
                        }
                    } else {
                        com.brouken.player.engine.SeekPrecision.apply(
                                PlayerActivity.player, SeekParameters.NEXT_SYNC);
                        if (seekMax == C.TIME_UNSET) {
                            seekChange += SEEK_STEP * distanceDiff;
                            position = seekStart + seekChange;
                            PlayerActivity.player.seekTo(position);
                        } else if (seekStart + seekChange + SEEK_STEP < seekMax) {
                            seekChange += SEEK_STEP  * distanceDiff;
                            position = seekStart + seekChange;
                            PlayerActivity.player.seekTo(position);
                        }
                    }
                    String message = Utils.formatMilisSign(seekChange);
                    if (!isControllerFullyVisible()) {
                        message += "\n" + Utils.formatMilis(position);
                    }
                    setCustomErrorMessage(message);
                    gestureScrollX = 0.0001f;
                }
            }
        }

        return true;
    }

    @SuppressLint("RtlHardcoded")
    private void startVerticalGesture(MotionEvent start, MotionEvent move) {
        boolean brightness = start.getX() < getWidth() / 2f;
        if (brightness && (brightnessControl == null || !brightnessControl.supportsTouchAdjustment())) {
            return;
        }
        gestureVolume.stopSync();
        adjustingBrightness = brightness;
        adjustingLevel = true;
        gestureStartY = lastGestureY = start.getY();
        gestureHeight = Math.max(1f, getHeight() - 2f * IGNORE_BORDER);
        if (brightness) {
            levelTarget = brightnessControl.current();
            startedAtMinimumBrightness = brightnessControl.override() == 0f;
            gestureLevel.update(levelTarget, levelTarget);
        } else {
            gestureVolume.start();
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) gestureLevel.getLayoutParams();
        int gravity = brightness ? Gravity.LEFT : Gravity.RIGHT;
        if (params.gravity != gravity) {
            params.gravity = gravity;
            gestureLevel.setLayoutParams(params);
        }
        clearIcon();
        setCustomErrorMessage(null);
        gestureLevel.show(brightness);
        updateVerticalGesture(move.getY());
    }

    private void updateVerticalGesture(float y) {
        float delta = verticalGestureDelta(lastGestureY, y, gestureHeight);
        lastGestureY = y;
        if (!adjustingBrightness) {
            gestureVolume.adjust(delta);
            return;
        }
        if (startedAtMinimumBrightness && y - gestureStartY > gestureHeight * RESTORE_AUTO_THRESHOLD) {
            brightnessControl.setLevel(-1);
            float automatic = brightnessControl.current();
            gestureLevel.update(automatic, automatic);
            finishVerticalGesture();
            return;
        }
        if (delta > 0f) {
            startedAtMinimumBrightness = false;
        }
        levelTarget = clampLevel(levelTarget + delta);
        brightnessControl.setOverride(levelTarget);
        gestureLevel.update(levelTarget, levelTarget);
    }

    private void finishVerticalGesture() {
        if (!adjustingLevel) {
            return;
        }
        adjustingLevel = false;
        if (adjustingBrightness) {
            if (getContext() instanceof PlayerActivity) {
                ((PlayerActivity) getContext()).saveWindowBrightness();
            }
        } else {
            gestureVolume.finish();
        }
        gestureLevel.finish();
    }

    static float clampLevel(float level) {
        return Math.max(0f, Math.min(1f, level));
    }

    static float verticalGestureDelta(float previousY, float y, float height) {
        return (previousY - y) / height * VERTICAL_SENSITIVITY;
    }

    @Override
    protected void onDetachedFromWindow() {
        gestureVolume.stopSync();
        super.onDetachedFromWindow();
    }

    // one-finger hold plays at 2x, two-finger hold locks; either one unlocks
    @Override
    public void onLongPress(MotionEvent motionEvent) {
        if (PlayerActivity.locked) {
            PlayerActivity.locked = false;
            isHandledLongPress = true;
            Utils.showText(this, "", MESSAGE_TIMEOUT_LONG);
            setIconLock(false);
            return;
        }

        if (motionEvent.getPointerCount() > 1) {
            PlayerActivity.locked = true;
            isHandledLongPress = true;
            hideController();
            setIconLock(true);
            Utils.showText(this, getContext().getString(R.string.locked_hint),
                    MESSAGE_TIMEOUT_LONG);
            return;
        }

        final Player player = getPlayer();
        if (player == null || !player.isPlaying() || speedBoosted) {
            return;
        }
        speedBoosted = true;
        isHandledLongPress = true;
        speedBeforeBoost = player.getPlaybackParameters().speed;
        player.setPlaybackSpeed(SPEED_BOOST);
        Utils.showText(this, "2×", MESSAGE_TIMEOUT_LONG);
    }

    private static final float SPEED_BOOST = 2f;
    private boolean speedBoosted;
    private float speedBeforeBoost = 1f;

    private void endSpeedBoost() {
        if (!speedBoosted) {
            return;
        }
        speedBoosted = false;
        final Player player = getPlayer();
        if (player != null) {
            player.setPlaybackSpeed(speedBeforeBoost);
        }
        setCustomErrorMessage(null);
    }

    @Override
    public boolean onFling(MotionEvent motionEvent, MotionEvent motionEvent1, float v, float v1) {
        return false;
    }

    @Override
    public boolean onScale(ScaleGestureDetector scaleGestureDetector) {
        if (PlayerActivity.locked)
            return false;

        if (canScale) {
            final float factor = scaleGestureDetector.getScaleFactor();
            mScaleFactor *= factor + (1 - factor) / 3 * 2;
            mScaleFactor = Utils.normalizeScaleFactor(mScaleFactor, mScaleFactorFit);
            final com.brouken.player.engine.EngineUi ui = engineUi();
            if (ui != null && ui.zoomsInEngine()) {
                ui.setZoom(mScaleFactor);
            } else {
                setScale(mScaleFactor);
            }
            restoreSurfaceView();
            clearIcon();
            setCustomErrorMessage((int)(mScaleFactor * 100) + "%");
            return true;
        }
        return false;
    }

    @Override
    public boolean onScaleBegin(ScaleGestureDetector scaleGestureDetector) {
        if (PlayerActivity.locked)
            return false;

        // mpv zooms in its own surface; its frame never reports an aspect ratio
        final com.brouken.player.engine.EngineUi ui = engineUi();
        if (ui != null && ui.zoomsInEngine()) {
            mScaleFactor = ui.zoom();
            mScaleFactorFit = ui.zoomFit();
            canScale = true;
            ImageButton buttonAspectRatio = findViewById(Integer.MAX_VALUE - 100);
            buttonAspectRatio.setImageResource(R.drawable.ic_fit_screen_24dp);
            hideController();
            return true;
        }
        mScaleFactor = getVideoSurfaceView().getScaleX();
        if (getResizeMode() != AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
            canScale = false;
            setAspectRatioListener((targetAspectRatio, naturalAspectRatio, aspectRatioMismatch) -> {
                setAspectRatioListener(null);
                mScaleFactor = mScaleFactorFit = getScaleFit();
                canScale = true;
            });
            getVideoSurfaceView().setAlpha(0);
            setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
        } else {
            mScaleFactorFit = getScaleFit();
            canScale = true;
        }
        ImageButton buttonAspectRatio = findViewById(Integer.MAX_VALUE - 100);
        buttonAspectRatio.setImageResource(R.drawable.ic_fit_screen_24dp);
        hideController();
        return true;
    }

    @Override
    public void onScaleEnd(ScaleGestureDetector scaleGestureDetector) {
        if (PlayerActivity.locked)
            return;
        final com.brouken.player.engine.EngineUi ui = engineUi();
        if (mScaleFactor - mScaleFactorFit < 0.001) {
            if (ui != null && ui.zoomsInEngine()) {
                ui.setZoom(1f);
            } else {
                setScale(1.f);
                setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
            }

            ImageButton buttonAspectRatio = findViewById(Integer.MAX_VALUE - 100);
            buttonAspectRatio.setImageResource(R.drawable.ic_aspect_ratio_24dp);
        }
        if (PlayerActivity.player != null && !PlayerActivity.player.isPlaying()) {
            showController();
        }
        restoreSurfaceView();
    }

    @Nullable
    private com.brouken.player.engine.EngineUi engineUi() {
        return getContext() instanceof PlayerActivity
                ? ((PlayerActivity) getContext()).engineUi() : null;
    }

    private void restoreSurfaceView() {
        if (getVideoSurfaceView().getAlpha() != 1) {
            getVideoSurfaceView().setAlpha(1);
        }
    }

    public float getScaleFit() {
        return Math.min((float)getHeight() / (float)getVideoSurfaceView().getHeight(),
                (float)getWidth() / (float)getVideoSurfaceView().getWidth());
    }

    private enum Orientation {
        HORIZONTAL, VERTICAL, UNKNOWN
    }

    public void setIconVolume(boolean volumeActive) {
        exoErrorMessage.setCompoundDrawablesWithIntrinsicBounds(volumeActive ? R.drawable.ic_volume_up_24dp : R.drawable.ic_volume_off_24dp, 0, 0, 0);
    }

    public void setHighlight(boolean active) {
        if (active)
            exoErrorMessage.getBackground().setTint(Color.RED);
        else
            exoErrorMessage.getBackground().setTintList(null);
    }

    public void setIconLock(boolean locked) {
        if (getContext() instanceof PlayerActivity) {
            ((PlayerActivity) getContext()).updateButtonLock();
            // every way out of the lock passes here
            if (!locked) {
                ((PlayerActivity) getContext()).hideLockedTimeline();
            }
        }
        exoErrorMessage.setCompoundDrawablesWithIntrinsicBounds(locked ? R.drawable.ic_lock_24dp : R.drawable.ic_lock_open_24dp, 0, 0, 0);
    }

    public void setScale(final float scale) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            final View videoSurfaceView = getVideoSurfaceView();
            try {
                videoSurfaceView.setScaleX(scale);
                videoSurfaceView.setScaleY(scale);
            } catch (IllegalArgumentException e) {
                e.printStackTrace();
            }
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (Build.VERSION.SDK_INT >= 29) {
            exoProgress.getGlobalVisibleRect(systemGestureExclusionRect);
            systemGestureExclusionRect.left = left;
            systemGestureExclusionRect.right = right;
            setSystemGestureExclusionRects(Collections.singletonList(systemGestureExclusionRect));
        }
    }

    public void setBrightnessControl(BrightnessControl brightnessControl) {
        this.brightnessControl = brightnessControl;
    }

    @Override
    public void setPlayer(@Nullable Player player) {
        Player oldPlayer = getPlayer();
        if (oldPlayer != null) {
            oldPlayer.removeListener(componentListener);
        }

        super.setPlayer(player);

        SubtitleView subtitleView = getSubtitleView();
        if (subtitleView != null) {
            subtitleView.setCues(null);
            if (player != null) {
                if (player.isCommandAvailable(Player.COMMAND_GET_TEXT)) {
                    subtitleView.setCues(cueModifier.modifyCues(player.getCurrentCues().cues));
                }
            }
        }

        if (player != null) {
            player.addListener(componentListener);
        }
    }

    private final class ComponentListener implements Player.Listener {

        @Override
        public void onCues(@NonNull CueGroup cueGroup) {
            if (BuildConfig.DEBUG) {
                // what is on screen, so device tests can follow subtitles without screenshots
                final StringBuilder shown = new StringBuilder();
                for (final androidx.media3.common.text.Cue cue : cueGroup.cues) {
                    shown.append(cue.text == null ? "[picture]" : cue.text.toString().replace('\n', ' ')).append(" | ");
                }
                Utils.log("Cues at " + cueGroup.presentationTimeUs / 1000 + ": " + shown);
            }
            SubtitleView subtitleView = getSubtitleView();
            if (subtitleView != null) {
                subtitleView.setCues(cueModifier.modifyCues(cueGroup.cues));
            }
        }
    }
}
