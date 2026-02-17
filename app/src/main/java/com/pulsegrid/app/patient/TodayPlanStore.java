package com.pulsegrid.app.patient;

import android.content.Context;
import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Stores daily checklist completion per patient per date.
 */
public class TodayPlanStore {
    private static final String PREF = "today_plan_store";
    private final SharedPreferences prefs;
    private final SimpleDateFormat dayFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());

    public TodayPlanStore(Context ctx) {
        prefs = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private String key(String patientId, int index) {
        return patientId + "_" + dayFmt.format(new Date()) + "_" + index;
    }

    public boolean isChecked(String patientId, int index) {
        return prefs.getBoolean(key(patientId, index), false);
    }

    public void setChecked(String patientId, int index, boolean val) {
        prefs.edit().putBoolean(key(patientId, index), val).apply();
    }
}
