package com.pulsegrid.app;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Centralized revenue aggregation helper.
 * Keeps daily (yyyy-MM-dd), monthly (yyyy-MM) and total sums in paise using RTDB transactions.
 */
public final class RevenueTracker {
    private RevenueTracker() {}

    public static void addPaidRevenue(long amountPaise) {
        if (amountPaise <= 0) return;
        DatabaseReference base = FirebaseDatabase.getInstance().getReference("revenue");
        String dayKey = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
        String monthKey = new SimpleDateFormat("yyyy-MM", Locale.getDefault()).format(new Date());
        increment(base.child("daily").child(dayKey), amountPaise);
        increment(base.child("monthly").child(monthKey), amountPaise);
        increment(base.child("total"), amountPaise);
    }

    private static void increment(DatabaseReference ref, long delta) {
        ref.runTransaction(new Transaction.Handler() {
            @Override
            public Transaction.Result doTransaction(MutableData currentData) {
                Long cur = currentData.getValue(Long.class);
                if (cur == null) cur = 0L;
                currentData.setValue(cur + delta);
                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(DatabaseError error, boolean committed, DataSnapshot currentData) {
                // no-op; silent best-effort
            }
        });
    }
}
