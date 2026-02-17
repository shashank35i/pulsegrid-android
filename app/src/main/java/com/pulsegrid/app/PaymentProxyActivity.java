package com.pulsegrid.app;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.razorpay.Checkout;
import com.razorpay.PaymentData;
import com.razorpay.PaymentResultWithDataListener;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * Lightweight proxy activity to launch Razorpay Checkout and persist payment result.
 * Returns result to caller for showing success/failure UI.
 */
public class PaymentProxyActivity extends AppCompatActivity implements PaymentResultWithDataListener {

    public static final String EXTRA_PATIENT_ID = "extra_patient_id";
    public static final String EXTRA_INVOICE_ID = "extra_invoice_id";
    public static final String EXTRA_AMOUNT_PAISE = "extra_amount_paise";

    // Result extras (returned to fragment)
    public static final String EXTRA_RESULT_STATUS = "extra_result_status"; // "PAID" / "FAILED" / "CANCELLED"
    public static final String EXTRA_RESULT_MESSAGE = "extra_result_message";
    public static final String EXTRA_RZP_PAYMENT_ID = "extra_rzp_payment_id";
    public static final String EXTRA_RZP_SIGNATURE = "extra_rzp_signature";
    public static final String EXTRA_RZP_ORDER_ID = "extra_rzp_order_id";

    private String patientId;
    private String invoiceId;
    private long amountPaise;

    // ⚠️ Keep only public key in app (test key is ok for demo). Production must use live key.
    private static final String RZP_TEST_KEY = "rzp_test_1DP5mmOlF5G5ag";

    // Track if checkout was opened (helps detect cancel/back)
    private boolean checkoutOpened = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        patientId = getIntent().getStringExtra(EXTRA_PATIENT_ID);
        invoiceId  = getIntent().getStringExtra(EXTRA_INVOICE_ID);
        amountPaise = getIntent().getLongExtra(EXTRA_AMOUNT_PAISE, 0);

        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(invoiceId) || amountPaise <= 0) {
            Toast.makeText(this, "Invalid payment data", Toast.LENGTH_SHORT).show();
            finishWithResult("FAILED", "Invalid payment data", null, null, null);
            return;
        }

        Checkout.preload(getApplicationContext());
        startCheckout();
    }

    private void startCheckout() {
        try {
            Checkout checkout = new Checkout();
            checkout.setKeyID(RZP_TEST_KEY);

            JSONObject options = new JSONObject();
            options.put("name", "PulseGrid");
            options.put("description", "Invoice " + invoiceId);
            options.put("currency", "INR");
            options.put("amount", amountPaise); // paise

            // Optional: attach "notes" (shows in dashboard)
            JSONObject notes = new JSONObject();
            notes.put("patientId", patientId);
            notes.put("invoiceId", invoiceId);
            options.put("notes", notes);

            JSONObject theme = new JSONObject();
            theme.put("color", "#059669");
            options.put("theme", theme);

            // ⚠️ IMPORTANT:
            // order_id will be null unless you create an order from backend and pass it here.
            // Example (backend): options.put("order_id", "order_XXXXXXXX");

            checkoutOpened = true;
            checkout.open(this, options);

        } catch (Exception e) {
            Toast.makeText(this, "Unable to start payment: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finishWithResult("FAILED", e.getMessage(), null, null, null);
        }
    }

    @Override
    public void onPaymentSuccess(String razorpayPaymentId, PaymentData paymentData) {
        String orderId = (paymentData != null) ? paymentData.getOrderId() : null;
        String signature = (paymentData != null) ? paymentData.getSignature() : null;

        // orderId/signature may be null in client-only flow — that is expected.
        markInvoicePaid(orderId, razorpayPaymentId, signature);
    }

    @Override
    public void onPaymentError(int code, String description, PaymentData paymentData) {
        // Razorpay sends "Payment Cancelled" or similar text when user closes
        String msg = !TextUtils.isEmpty(description) ? description : ("Error code: " + code);

        // Distinguish cancel vs failure (best-effort)
        String status = (msg.toLowerCase().contains("cancel")) ? "CANCELLED" : "FAILED";

        Toast.makeText(this, "Payment " + (status.equals("CANCELLED") ? "cancelled" : "failed") + ": " + msg, Toast.LENGTH_LONG).show();
        finishWithResult(status, msg,
                paymentData != null ? paymentData.getOrderId() : null,
                paymentData != null ? paymentData.getPaymentId() : null,
                paymentData != null ? paymentData.getSignature() : null
        );
    }

    /**
     * If user backs out / closes checkout without triggering callbacks reliably,
     * finish with cancelled. This is a defensive fallback.
     */
    @Override
    protected void onStop() {
        super.onStop();
        // If checkout opened and activity is stopping without finishing,
        // let it continue; no forced cancel here.
    }

    @Override
    public void onBackPressed() {
        // User pressed back from activity while payment may be in progress
        finishWithResult("CANCELLED", "Payment cancelled", null, null, null);
        super.onBackPressed();
    }

    private void markInvoicePaid(@Nullable String orderId, @Nullable String paymentId, @Nullable String signature) {
        long now = System.currentTimeMillis();
        FirebaseDatabase db = FirebaseDatabase.getInstance();

        DatabaseReference caseRef = db.getReference("patients_all")
                .child(patientId)
                .child("activeCaseId");

        caseRef.get()
                .addOnSuccessListener(snap -> applyPayment(db, now, snap.getValue(String.class), orderId, paymentId, signature))
                .addOnFailureListener(e -> applyPayment(db, now, null, orderId, paymentId, signature));
    }

    private void applyPayment(FirebaseDatabase db, long now, @Nullable String caseId,
                              @Nullable String orderId, @Nullable String paymentId, @Nullable String signature) {

        Map<String, Object> updates = new HashMap<>();
        updates.put("status", "PAID");
        updates.put("paidAt", now);
        updates.put("mode", "RAZORPAY");

        // Store only if present (can be null in client-only checkout)
        if (!TextUtils.isEmpty(orderId)) updates.put("razorpayOrderId", orderId);
        if (!TextUtils.isEmpty(paymentId)) updates.put("razorpayPaymentId", paymentId);
        if (!TextUtils.isEmpty(signature)) updates.put("razorpaySignature", signature);
        if (!TextUtils.isEmpty(caseId)) updates.put("caseId", caseId);

        DatabaseReference invRef = db.getReference("invoices").child(patientId).child(invoiceId);

        invRef.updateChildren(updates).addOnSuccessListener(v -> {

            // Audit
            Map<String, Object> audit = new HashMap<>();
            audit.put("type", "INVOICE_PAID_RAZORPAY");
            audit.put("timestamp", now);
            audit.put("invoiceId", invoiceId);
            audit.put("patientId", patientId);
            if (!TextUtils.isEmpty(caseId)) audit.put("caseId", caseId);
            if (!TextUtils.isEmpty(paymentId)) audit.put("razorpayPaymentId", paymentId);
            if (!TextUtils.isEmpty(orderId)) audit.put("razorpayOrderId", orderId);

            db.getReference("audit")
                    .child(patientId)
                    .child(String.valueOf(now))
                    .setValue(audit);

            RevenueTracker.addPaidRevenue(amountPaise);

            Toast.makeText(this, "Payment success", Toast.LENGTH_SHORT).show();

            // ✅ Return result to fragment so it can show success UI
            finishWithResult("PAID", "Payment successful", orderId, paymentId, signature);

        }).addOnFailureListener(e -> {
            Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
            finishWithResult("FAILED", "Save failed: " + e.getMessage(), orderId, paymentId, signature);
        });
    }

    private void finishWithResult(String status, @Nullable String message,
                                  @Nullable String orderId, @Nullable String paymentId, @Nullable String signature) {
        Intent data = new Intent();
        data.putExtra(EXTRA_RESULT_STATUS, status);
        if (!TextUtils.isEmpty(message)) data.putExtra(EXTRA_RESULT_MESSAGE, message);
        if (!TextUtils.isEmpty(orderId)) data.putExtra(EXTRA_RZP_ORDER_ID, orderId);
        if (!TextUtils.isEmpty(paymentId)) data.putExtra(EXTRA_RZP_PAYMENT_ID, paymentId);
        if (!TextUtils.isEmpty(signature)) data.putExtra(EXTRA_RZP_SIGNATURE, signature);
        setResult(RESULT_OK, data);
        finish();
    }
}
