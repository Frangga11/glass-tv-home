package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Looper;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class ClassicHomeScrollViewTest {
    private ClassicHomeScrollView scroll;
    private int ends;

    @Before public void setUp() {
        scroll = new ClassicHomeScrollView(RuntimeEnvironment.getApplication());
        View content = new View(RuntimeEnvironment.getApplication());
        content.setMinimumHeight(3000);
        scroll.addView(content, new android.widget.FrameLayout.LayoutParams(1000, 3000));
        scroll.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY));
        scroll.layout(0, 0, 1000, 500);
        scroll.setGlideListener(new ClassicHomeScrollView.GlideListener() {
            @Override public void onGlideFrame(float progress) { }
            @Override public void onGlideEnd() { ends++; }
        });
    }

    private void advance(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    @Test public void repeatedRequestsForOneTargetDoNotJump() {
        scroll.glideTo(400, false);
        scroll.glideTo(400, false);
        assertTrue(scroll.getScrollY() < 400);
        advance(500);
        assertEquals(400, scroll.getScrollY());
        assertFalse(scroll.isGliding());
        assertEquals(1, ends);
    }

    @Test public void fastRetargetContinuesFromTheCurrentOffset() {
        scroll.glideTo(400, false);
        advance(64);
        int mid = scroll.getScrollY();
        scroll.glideTo(800, false);
        assertEquals(mid, scroll.getScrollY(), 1);
        advance(500);
        assertEquals(800, scroll.getScrollY());
        assertEquals(1, ends);
    }

    @Test public void jumpStopsTheGlide() {
        scroll.glideTo(400, false);
        scroll.jumpTo(0);
        advance(500);
        assertEquals(0, scroll.getScrollY());
    }
}
