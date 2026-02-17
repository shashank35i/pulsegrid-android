package com.pulsegrid.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Bundle;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class PatientPrescriptionFragment extends Fragment {

    private static final String ARG_PATIENT = "arg_patient";
    private static final String ARG_DOCTOR = "arg_doctor";
    private static final String ARG_RX_ID = "arg_rx_id";

    private String patientId;
    private String doctorId;
    private String prescriptionId;

    private TextView tvDoctorName;
    private TextView tvDoctorSpec;
    private TextView tvClinicLine;
    private TextView tvRegNo;
    private TextView tvPatientName;
    private TextView tvRxDateRight;
    private TextView tvPatientMeta;
    private TextView tvBannerSub;
    private TextView tvDiagnosis;
    private TextView tvNotes;
    private TextView tvSignatureName;
    private TextView tvViewFull;
    private RecyclerView rvMeds;
    private View vLoading;

    private MedsAdapter medsAdapter;

    public static PatientPrescriptionFragment newInstance(String patientId, String doctorId, String prescriptionId) {
        PatientPrescriptionFragment fragment = new PatientPrescriptionFragment();
        Bundle args = new Bundle();
        args.putString(ARG_PATIENT, patientId);
        args.putString(ARG_DOCTOR, doctorId);
        args.putString(ARG_RX_ID, prescriptionId);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_patient_prescription, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        patientId = getArguments() != null ? getArguments().getString(ARG_PATIENT, "") : "";
        doctorId = getArguments() != null ? getArguments().getString(ARG_DOCTOR, "") : "";
        prescriptionId = getArguments() != null ? getArguments().getString(ARG_RX_ID, "") : "";

        ImageView ivBack = view.findViewById(R.id.ivBack);
        tvDoctorName = view.findViewById(R.id.tvDoctorName);
        tvDoctorSpec = view.findViewById(R.id.tvDoctorSpec);
        tvClinicLine = view.findViewById(R.id.tvClinicLine);
        tvRegNo = view.findViewById(R.id.tvRegNo);
        tvPatientName = view.findViewById(R.id.tvPatientName);
        tvRxDateRight = view.findViewById(R.id.tvRxDateRight);
        tvPatientMeta = view.findViewById(R.id.tvPatientMeta);
        tvBannerSub = view.findViewById(R.id.tvBannerSub);
        tvDiagnosis = view.findViewById(R.id.tvDiagnosis);
        tvNotes = view.findViewById(R.id.tvNotes);
        tvSignatureName = view.findViewById(R.id.tvSignatureName);
        tvViewFull = view.findViewById(R.id.tvViewFull);
        rvMeds = view.findViewById(R.id.rvMeds);
        vLoading = view.findViewById(R.id.vLoading);

        if (rvMeds != null) {
            rvMeds.setLayoutManager(new LinearLayoutManager(requireContext()));
            medsAdapter = new MedsAdapter();
            rvMeds.setAdapter(medsAdapter);
        }

        if (ivBack != null) {
            ivBack.setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());
        }

        View btnHome = view.findViewById(R.id.btnHome);
        if (btnHome != null) {
            btnHome.setOnClickListener(v -> requireActivity().getSupportFragmentManager().popBackStack());
        }

        View btnDownload = view.findViewById(R.id.btnDownload);
        if (btnDownload != null) {
            btnDownload.setOnClickListener(v -> downloadPrescriptionPdf());
        }

        View btnShare = view.findViewById(R.id.btnShare);
        if (btnShare != null) {
            btnShare.setOnClickListener(v -> sharePrescriptionPdf());
        }

        if (tvViewFull != null) {
            tvViewFull.setOnClickListener(v -> {
                if (tvDiagnosis == null || tvNotes == null) return;
                String text = "Diagnosis:\n" + tvDiagnosis.getText() + "\n\nNotes:\n" + tvNotes.getText();
                new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setTitle("Prescription")
                        .setMessage(text)
                        .setPositiveButton("Close", null)
                        .show();
            });
        }

        loadPrescription();
    }

    private void loadPrescription() {
        if (TextUtils.isEmpty(patientId) || TextUtils.isEmpty(doctorId) || TextUtils.isEmpty(prescriptionId)) {
            Toast.makeText(requireContext(), "Prescription not found", Toast.LENGTH_SHORT).show();
            return;
        }
        if (vLoading != null) vLoading.setVisibility(View.VISIBLE);

        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("prescriptions")
                .child(doctorId)
                .child(patientId)
                .child(prescriptionId);

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (vLoading != null) vLoading.setVisibility(View.GONE);
                if (!snapshot.exists()) {
                    Toast.makeText(requireContext(), "Prescription not found", Toast.LENGTH_SHORT).show();
                    return;
                }

                String doctorName = snapshot.child("doctorName").getValue(String.class);
                String doctorSpec = snapshot.child("doctorSpecialty").getValue(String.class);
                String clinic = snapshot.child("clinicLine").getValue(String.class);
                String regNo = snapshot.child("registrationNo").getValue(String.class);
                String patientName = snapshot.child("patientName").getValue(String.class);
                String patientMeta = snapshot.child("patientMeta").getValue(String.class);
                String diagnosis = snapshot.child("diagnosis").getValue(String.class);
                String notes = snapshot.child("notes").getValue(String.class);
                String signature = snapshot.child("signatureName").getValue(String.class);
                String rxId = snapshot.child("prescriptionId").getValue(String.class);
                Long tsMs = snapshot.child("timestampMs").getValue(Long.class);
                String tsLabel = snapshot.child("timestamp").getValue(String.class);

                if (tvDoctorName != null) tvDoctorName.setText(!TextUtils.isEmpty(doctorName) ? doctorName : "Dr.");
                if (tvDoctorSpec != null) tvDoctorSpec.setText(!TextUtils.isEmpty(doctorSpec) ? doctorSpec : "General Physician");
                if (tvClinicLine != null) tvClinicLine.setText(!TextUtils.isEmpty(clinic) ? clinic : "Clinic details");
                if (tvRegNo != null) tvRegNo.setText(!TextUtils.isEmpty(regNo) ? regNo : "Medical registration number not available");
                if (tvPatientName != null) tvPatientName.setText(!TextUtils.isEmpty(patientName) ? patientName : "Patient");
                if (tvPatientMeta != null) tvPatientMeta.setText(!TextUtils.isEmpty(patientMeta) ? patientMeta : "Age, Gender, Location");
                if (tvDiagnosis != null) tvDiagnosis.setText(!TextUtils.isEmpty(diagnosis) ? diagnosis : "Not available");
                if (tvNotes != null) tvNotes.setText(!TextUtils.isEmpty(notes) ? notes : "Not available");
                if (tvSignatureName != null) tvSignatureName.setText(!TextUtils.isEmpty(signature) ? signature : "Doctor");
                if (tvBannerSub != null) tvBannerSub.setText(!TextUtils.isEmpty(rxId) ? ("Prescription Id: " + rxId) : "Prescription Id: --");

                String dateLabel = tsLabel;
                if (TextUtils.isEmpty(dateLabel) && tsMs != null) {
                    dateLabel = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(new Date(tsMs));
                }
                if (tvRxDateRight != null) tvRxDateRight.setText(!TextUtils.isEmpty(dateLabel) ? dateLabel : "Date not available");

                List<PrescriptionEntry.MedicineItem> meds = new ArrayList<>();
                for (DataSnapshot m : snapshot.child("medicines").getChildren()) {
                    String name = m.child("name").getValue(String.class);
                    String instruction = m.child("instruction").getValue(String.class);
                    if (!TextUtils.isEmpty(name)) {
                        meds.add(new PrescriptionEntry.MedicineItem(name, instruction != null ? instruction : ""));
                    }
                }
                if (medsAdapter != null) medsAdapter.setItems(meds);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (vLoading != null) vLoading.setVisibility(View.GONE);
                Toast.makeText(requireContext(), "Failed to load prescription", Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ===================== PDF: Download + Share =====================

    private void downloadPrescriptionPdf() {
        try {
            byte[] pdfBytes = buildPrescriptionPdfBytes();
            if (pdfBytes == null || pdfBytes.length == 0) {
                Toast.makeText(requireContext(), "Unable to generate PDF", Toast.LENGTH_SHORT).show();
                return;
            }

            String safeId = (!TextUtils.isEmpty(prescriptionId)) ? prescriptionId.trim() : "RX";
            String fileName = "Prescription_" + safeId + "_" + System.currentTimeMillis() + ".pdf";

            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PulseGrid");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);

            ContentResolver resolver = requireContext().getContentResolver();
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);

            if (uri == null) {
                Toast.makeText(requireContext(), "Download failed", Toast.LENGTH_SHORT).show();
                return;
            }

            OutputStream os = resolver.openOutputStream(uri);
            if (os == null) {
                Toast.makeText(requireContext(), "Download failed", Toast.LENGTH_SHORT).show();
                return;
            }

            os.write(pdfBytes);
            os.flush();
            os.close();

            values.clear();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(uri, values, null, null);

            Toast.makeText(requireContext(), "Saved to Downloads/PulseGrid", Toast.LENGTH_LONG).show();

            // ✅ Notification: tap to open the PDF
            showPdfSavedNotification(uri, fileName);

        } catch (Exception e) {
            Toast.makeText(requireContext(), "Download failed", Toast.LENGTH_SHORT).show();
        }
    }
    private void showPdfSavedNotification(@NonNull Uri fileUri, @NonNull String fileName) {
        try {
            final String channelId = "pdf_downloads";

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationManager nm = (NotificationManager) requireContext().getSystemService(NotificationManager.class);
                if (nm != null) {
                    NotificationChannel ch = new NotificationChannel(
                            channelId,
                            "PDF Downloads",
                            NotificationManager.IMPORTANCE_DEFAULT
                    );
                    nm.createNotificationChannel(ch);
                }
            }

            Intent openIntent = new Intent(Intent.ACTION_VIEW);
            openIntent.setDataAndType(fileUri, "application/pdf");
            openIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            PendingIntent pi = PendingIntent.getActivity(
                    requireContext(),
                    2001,
                    openIntent,
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                            ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                            : PendingIntent.FLAG_UPDATE_CURRENT
            );

            NotificationCompat.Builder builder = new NotificationCompat.Builder(requireContext(), channelId)
                    .setSmallIcon(R.drawable.ic_chevron_down) // if you don’t have this, replace with any existing icon
                    .setContentTitle("Prescription PDF saved")
                    .setContentText("Tap to open: " + fileName)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT);

            NotificationManagerCompat.from(requireContext())
                    .notify((int) System.currentTimeMillis(), builder.build());

        } catch (Exception ignored) { }
    }


    private void sharePrescriptionPdf() {
        try {
            byte[] pdfBytes = buildPrescriptionPdfBytes();
            if (pdfBytes == null || pdfBytes.length == 0) {
                Toast.makeText(requireContext(), "Unable to generate PDF", Toast.LENGTH_SHORT).show();
                return;
            }

            String safeId = (!TextUtils.isEmpty(prescriptionId)) ? prescriptionId.trim() : "RX";
            String fileName = "Prescription_" + safeId + ".pdf";

            File cacheDir = new File(requireContext().getCacheDir(), "pdfs");
            if (!cacheDir.exists()) cacheDir.mkdirs();

            File pdfFile = new File(cacheDir, fileName);
            FileOutputStream fos = new FileOutputStream(pdfFile);
            fos.write(pdfBytes);
            fos.flush();
            fos.close();

            Uri contentUri = FileProvider.getUriForFile(
                    requireContext(),
                    requireContext().getPackageName() + ".fileprovider",
                    pdfFile
            );

            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType("application/pdf");
            shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            startActivity(Intent.createChooser(shareIntent, "Share Prescription PDF"));

        } catch (Exception e) {
            Toast.makeText(requireContext(), "Share failed", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Renders the current fragment UI into a 1-page A4-like PDF (keeps your design).
     * If you want only a specific card/container, replace `content` with that view id.
     */
    @Nullable
    private byte[] buildPrescriptionPdfBytes() {
        View root = getView();
        if (root == null) return null;

        // Hide buttons ONLY while generating the PDF
        View btnDownload = root.findViewById(R.id.btnDownload);
        View btnShare = root.findViewById(R.id.btnShare);

        int visDownload = btnDownload != null ? btnDownload.getVisibility() : View.GONE;
        int visShare = btnShare != null ? btnShare.getVisibility() : View.GONE;

        try {
            if (btnDownload != null) btnDownload.setVisibility(View.GONE);
            if (btnShare != null) btnShare.setVisibility(View.GONE);

            // Capture full scroll content if root is a ScrollView
            View content = root;
            if (root instanceof android.widget.ScrollView) {
                android.widget.ScrollView sv = (android.widget.ScrollView) root;
                if (sv.getChildCount() > 0) content = sv.getChildAt(0);
            }

            int contentW = content.getWidth();
            int contentH = content.getHeight();
            if (contentW <= 0 || contentH <= 0) return null;

            // Draw current UI into bitmap (no re-layout)
            android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(
                    contentW, contentH, android.graphics.Bitmap.Config.ARGB_8888
            );
            Canvas bCanvas = new Canvas(bitmap);
            content.draw(bCanvas);

            // A4-ish at ~150dpi
            int pageWidth = 1240;
            int pageHeight = 1754;

            PdfDocument document = new PdfDocument();
            PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create();
            PdfDocument.Page page = document.startPage(pageInfo);
            Canvas pCanvas = page.getCanvas();

            float scale = Math.min(pageWidth / (float) contentW, pageHeight / (float) contentH);
            float dx = (pageWidth - (contentW * scale)) / 2f;

            pCanvas.save();
            pCanvas.translate(dx, 0f);
            pCanvas.scale(scale, scale);
            pCanvas.drawBitmap(bitmap, 0, 0, null);
            pCanvas.restore();

            document.finishPage(page);

            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            document.writeTo(bos);
            document.close();

            bitmap.recycle();
            return bos.toByteArray();

        } catch (Exception e) {
            return null;
        } finally {
            // Restore buttons after PDF is generated
            if (btnDownload != null) btnDownload.setVisibility(visDownload);
            if (btnShare != null) btnShare.setVisibility(visShare);
        }
    }



    // ===================== Adapter =====================

    private static class MedsAdapter extends RecyclerView.Adapter<MedsAdapter.ViewHolder> {
        private final List<PrescriptionEntry.MedicineItem> items = new ArrayList<>();

        void setItems(List<PrescriptionEntry.MedicineItem> list) {
            items.clear();
            if (list != null) items.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_prescription_med, parent, false);
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            holder.bind(items.get(position), position + 1);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            private final TextView tvIndex;
            private final TextView tvName;
            private final TextView tvInstruction;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                tvIndex = itemView.findViewById(R.id.tvMedIndex);
                tvName = itemView.findViewById(R.id.tvMedName);
                tvInstruction = itemView.findViewById(R.id.tvMedInstruction);
            }

            void bind(PrescriptionEntry.MedicineItem item, int index) {
                if (tvIndex != null) tvIndex.setText(String.valueOf(index));
                if (tvName != null) tvName.setText(item != null && item.name != null ? item.name : "");
                if (tvInstruction != null) tvInstruction.setText(item != null && item.instruction != null ? item.instruction : "");
            }
        }
    }
}
