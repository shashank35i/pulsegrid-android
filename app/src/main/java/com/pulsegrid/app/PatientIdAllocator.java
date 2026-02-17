package com.pulsegrid.app;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;

public final class PatientIdAllocator {

    private static final String COUNTER_PATH = "counters/patientSeq10";
    private static final long FIRST_PATIENT_ID = 1234567891L;

    private PatientIdAllocator() {}

    public interface Callback {
        void onOk(@NonNull String patientId);
        void onFail(@NonNull String message);
    }

    public static void allocate(@NonNull Callback cb) {
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        allocateUnique(root, 0, cb);
    }

    private static void allocateUnique(@NonNull DatabaseReference root, int attempt, @NonNull Callback cb) {
        final int MAX_ATTEMPTS = 25;
        if (attempt >= MAX_ATTEMPTS) {
            cb.onFail("Failed to generate unique Patient ID. Check counters/patientSeq10.");
            return;
        }

        DatabaseReference seqRef = root.child(COUNTER_PATH);

        seqRef.runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                Long lastIssued = currentData.getValue(Long.class);
                long next = (lastIssued == null) ? FIRST_PATIENT_ID : (lastIssued + 1L);
                if (next < 1000000000L || next > 9999999999L) {
                    return Transaction.abort();
                }
                currentData.setValue(next);
                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(@Nullable DatabaseError error, boolean committed, @Nullable DataSnapshot currentData) {
                if (error != null || !committed || currentData == null) {
                    cb.onFail("Failed to generate Patient ID: " + (error != null ? error.getMessage() : "Try again"));
                    return;
                }
                Long issued = currentData.getValue(Long.class);
                if (issued == null) {
                    cb.onFail("Failed to generate Patient ID");
                    return;
                }

                String candidateId = String.valueOf(issued);
                root.child("patients_all").child(candidateId).get()
                        .addOnSuccessListener(snap -> {
                            if (snap.exists()) {
                                allocateUnique(root, attempt + 1, cb);
                            } else {
                                cb.onOk(candidateId);
                            }
                        })
                        .addOnFailureListener(e -> cb.onFail("ID check failed: " + e.getMessage()));
            }
        });
    }
}
