package com.brouken.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class VerticalGestureDeviceTest {
    @Test
    public void smallMovesAccumulateAndDirectionReversesImmediately() {
        float height = 1000f;
        float small = CustomPlayerView.verticalGestureDelta(500f, 499.75f, height);
        assertTrue(small > 0f);
        assertEquals(-small, CustomPlayerView.verticalGestureDelta(499.75f, 500f, height), 0f);
        assertEquals(CustomPlayerView.verticalGestureDelta(500f, 400f, height),
                CustomPlayerView.verticalGestureDelta(500f, 470f, height)
                        + CustomPlayerView.verticalGestureDelta(470f, 400f, height), 0.000001f);
    }

    @Test
    public void theFirstReverseMoveRespondsAfterSaturation() {
        float up = CustomPlayerView.verticalGestureDelta(900f, 100f, 800f);
        assertEquals(1f, CustomPlayerView.clampLevel(0.8f + up), 0f);
        assertEquals(0f, CustomPlayerView.clampLevel(0.2f - up), 0f);
        assertTrue(CustomPlayerView.clampLevel(1f
                + CustomPlayerView.verticalGestureDelta(100f, 101f, 800f)) < 1f);
    }
}
