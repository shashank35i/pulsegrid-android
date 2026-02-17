package com.pulsegrid.app;

import static org.junit.Assert.assertEquals;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.firebase.database.FirebaseDatabase;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Instrumented sanity test plus a helper that marks a test patient resolved
 * by clearing critical notifications. This mirrors the "Mark Resolved" button.
 */
@RunWith(AndroidJUnit4.class)
public class ExampleInstrumentedTest {

    @Test
    public void useAppContext() {
        Context appContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals("com.pulsegrid.app", appContext.getPackageName());
    }

    /**
     * Marks a test patient resolved and clears the alert node. Adjust doctorId/patientId
     * to match your test data before running.
     */
    @Test
    public void markResolvedClearsCriticalAlert() {
        String doctorId = "TEST_DOCTOR";
        String patientId = "TEST_PATIENT";

        FirebaseDatabase db = FirebaseDatabase.getInstance();
        db.getReference("criticalNotifications").child(doctorId).child(patientId).removeValue();
        db.getReference("critical_resolved").child(doctorId).child(patientId).setValue(true);
    }
}
