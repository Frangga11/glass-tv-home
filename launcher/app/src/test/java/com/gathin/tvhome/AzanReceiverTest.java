package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.AlarmManager;
import android.app.Application;
import android.app.NotificationManager;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

/** What the prayer-time alarm does, by what is on screen. Times and the following alarm never depend on it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class AzanReceiverTest {
    private Application app;
    private InputKeyService service;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        Azan.schedule(app, "ID_PGA");
        service = Robolectric.setupService(InputKeyService.class);
    }

    @After public void nothingInFront() {
        service.onUnbind(new Intent());
    }

    @Test public void playsOverHomeAndOrdinaryApps() {
        for (String pkg : new String[] {app.getPackageName(), "com.google.android.youtube.tv"}) {
            bringToFront(pkg);
            fire(true);
        }
    }

    @Test public void playsWhenTheForegroundAppIsUnknown() {
        fire(true);
    }

    @Test public void staysQuietOverLiveTvAndHdmiInputs() {
        for (String pkg : new String[] {"com.android.tv", "com.mediatek.wwtv.tvcenter", "com.sony.dtv.tvx"}) {
            bringToFront(pkg);
            fire(false);
        }
    }

    @Test public void theSetsOwnLiveTvAppCountsToo() {
        bringToFront("com.vendor.tuner");
        org.junit.Assert.assertFalse(InputKeyService.liveTvInFront(""));
        org.junit.Assert.assertTrue(InputKeyService.liveTvInFront("com.vendor.tuner"));
    }

    @Test public void playsAgainOnceLiveTvIsLeft() {
        bringToFront("com.android.tv");
        bringToFront(app.getPackageName());
        fire(true);
    }

    @Test public void forgetsTheForegroundAppWhenItCanNoLongerSeeIt() {
        bringToFront("com.android.tv");
        service.onUnbind(new Intent());
        fire(true);
    }

    private void bringToFront(String pkg) {
        AccessibilityEvent event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        event.setPackageName(pkg);
        service.onAccessibilityEvent(event);
    }

    /** Fires the Maghrib alarm on time and checks both the popup and that the next alarm is unchanged. */
    private void fire(boolean plays) {
        ShadowAlarmManager alarms = Shadows.shadowOf(app.getSystemService(AlarmManager.class));
        NotificationManager notifications = app.getSystemService(NotificationManager.class);
        notifications.cancelAll();
        while (Shadows.shadowOf(app).getNextStartedActivity() != null) { }
        long next = alarms.peekNextScheduledAlarm().triggerAtTime;

        new AzanReceiver().onReceive(app, new Intent().putExtra("prayer", 4).putExtra("at", System.currentTimeMillis()));

        Intent started = Shadows.shadowOf(app).getNextStartedActivity();
        if (plays) {
            assertNotNull("the azan must open", started);
            assertEquals(AzanActivity.class.getName(), started.getComponent().getClassName());
            assertEquals(4, started.getIntExtra("prayer", -1));
        } else {
            assertNull("no azan over " + InputKeyService.front(), started);
        }
        assertEquals(plays ? 1 : 0, Shadows.shadowOf(notifications).size());
        assertEquals("the next azan keeps its time", next, alarms.peekNextScheduledAlarm().triggerAtTime);
    }
}
