package com.brouken.player;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.provider.Settings;
import android.view.WindowManager;

class BrightnessControl {

    private final Activity activity;

    public BrightnessControl(Activity activity) {
        this.activity = activity;
    }

    float override() {
        return activity.getWindow().getAttributes().screenBrightness;
    }

    void setOverride(final float brightness) {
        WindowManager.LayoutParams lp = activity.getWindow().getAttributes();
        if (lp.screenBrightness == brightness) {
            return;
        }
        lp.screenBrightness = brightness;
        activity.getWindow().setAttributes(lp);
    }

    boolean supportsTouchAdjustment() {
        PackageManager packages = activity.getPackageManager();
        UiModeManager mode = activity.getSystemService(UiModeManager.class);
        return !packages.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                && !packages.hasSystemFeature(Utils.FEATURE_FIRE_TV)
                && (mode == null || mode.getCurrentModeType() != Configuration.UI_MODE_TYPE_TELEVISION);
    }

    void setLevel(final int level) {
        setOverride(level < 0 ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : level / 100f);
    }

    int level() {
        float value = override();
        return value < 0f ? -1 : Math.round(value * 100f);
    }

    float current() {
        float value = override();
        return value < 0f ? systemBrightness() : value;
    }

    // 1.x saved 0 to 30 on a curve; the same brightness on the new scale
    static int fromOldLevel(final int oldLevel) {
        final double d = 0.064 + 0.936 / 30d * oldLevel;
        return (int) Math.round(d * d * 100);
    }

    private float systemBrightness() {
        try {
            final int value = Settings.System.getInt(activity.getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS);
            return Math.max(0f, Math.min(1f, value / 255f));
        } catch (Settings.SettingNotFoundException | SecurityException e) {
            return 0.5f;
        }
    }
}
