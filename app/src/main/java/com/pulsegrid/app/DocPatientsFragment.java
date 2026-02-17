package com.pulsegrid.app;

import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * DocPatientsFragment
 * ✅ Fixes Chip crash (TextView chips in XML)
 * ✅ Active count includes STABLE (Active = NOT discharged)
 * ✅ Cards + chips counts update correctly
 * ✅ Search works across Name + ID
 * ✅ Footer shows "Showing X of Y patients"
 */
public class DocPatientsFragment extends Fragment {

    private static final String TAG = "DocPatientsFragment";
    private static final String PREFS_NAME = "UserPrefs";

    private static final int FILTER_ACTIVE = 0;
    private static final int FILTER_DISCHARGED = 1;

    private RecyclerView rv;
    private ProgressBar progress;
    private View emptyView;

    private EditText etSearch;

    // chips are TextView in your XML (NOT Material Chip)
    private TextView chipActive, chipDischarged;

    // hero card counts
    private TextView tvActiveCountCard, tvDischargedCountCard;

    // footer
    private TextView footer;

    // clickable summary cards
    private View cardActive, cardDischarged;

    private PatientAdapter adapter;

    private DatabaseReference patientsRef;
    private ValueEventListener listener;

    private final List<Patient> allPatients = new ArrayList<>();
    private final Map<String, String> latestReportLabels = new HashMap<>();
    private final Set<String> reportFetchInFlight = new HashSet<>();

    private int currentFilter = FILTER_ACTIVE;
    private String searchQuery = "";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_doc_patients, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        rv = view.findViewById(R.id.recycler_view_patients);
        progress = view.findViewById(R.id.progress_bar);
        emptyView = view.findViewById(R.id.empty_state_container);

        etSearch = view.findViewById(R.id.etSearch);

        chipActive = view.findViewById(R.id.chipActive);
        chipDischarged = view.findViewById(R.id.chipDischarged);

        tvActiveCountCard = view.findViewById(R.id.tv_active_count_card);
        tvDischargedCountCard = view.findViewById(R.id.tv_discharged_count_card);

        footer = view.findViewById(R.id.footer);

        cardActive = view.findViewById(R.id.card_active_section);
        cardDischarged = view.findViewById(R.id.card_discharged_section);

        if (rv != null) {
            rv.setLayoutManager(new LinearLayoutManager(requireContext()));
            adapter = new PatientAdapter();
            rv.setAdapter(adapter);
        }

        // Click handlers: chips + cards switch filter
        View.OnClickListener activeClick = v -> {
            currentFilter = FILTER_ACTIVE;
            updateChipUI(true);
            applyFilterAndRender();
        };

        View.OnClickListener dischargedClick = v -> {
            currentFilter = FILTER_DISCHARGED;
            updateChipUI(false);
            applyFilterAndRender();
        };

        if (chipActive != null) chipActive.setOnClickListener(activeClick);
        if (chipDischarged != null) chipDischarged.setOnClickListener(dischargedClick);
        if (cardActive != null) cardActive.setOnClickListener(activeClick);
        if (cardDischarged != null) cardDischarged.setOnClickListener(dischargedClick);

        // Search
        if (etSearch != null) {
            etSearch.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    searchQuery = s == null ? "" : s.toString().trim();
                    applyFilterAndRender();
                }
            });
        }

        // Default UI
        updateChipUI(true);
        setCountsUI(0, 0);
        updateFooter(0, 0);

        // Firebase
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS_NAME, 0);
        String doctorId = prefs.getString("userId", "");
        if (TextUtils.isEmpty(doctorId)) {
            progressVisible(false);
            showEmpty(true);
            return;
        }

        patientsRef = FirebaseDatabase.getInstance().getReference("patients").child(doctorId);
        attachListener();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (patientsRef != null && listener != null) {
            try { patientsRef.removeEventListener(listener); } catch (Exception ignored) {}
        }
    }

    private void attachListener() {
        if (patientsRef == null) return;

        if (listener != null) {
            try { patientsRef.removeEventListener(listener); } catch (Exception ignored) {}
        }

        progressVisible(true);

        listener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                allPatients.clear();

                for (DataSnapshot child : snapshot.getChildren()) {
                    Patient p = snapshotToPatient(child);
                    if (p != null) allPatients.add(p);
                }

                // Always update counts and list from same source of truth
                applyFilterAndRender();
                progressVisible(false);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.e(TAG, "patients load failed: " + error.getMessage(), error.toException());
                progressVisible(false);
                applyFilterAndRender(); // still refresh UI based on whatever we have
            }
        };

        patientsRef.addValueEventListener(listener);
    }

    private void progressVisible(boolean show) {
        if (progress != null) progress.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void showEmpty(boolean empty) {
        if (emptyView != null) emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (rv != null) rv.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    /**
     * ACTIVE = NOT discharged (Stable / Critical / etc all count as Active)
     * DISCHARGED = status == "Discharged" OR discharged boolean true (if present)
     */
    private boolean isDischarged(@NonNull Patient p) {
        if (p.discharged != null) return p.discharged; // preferred if exists
        return p.status != null && p.status.trim().equalsIgnoreCase("discharged");
    }

    private boolean matchesSearch(@NonNull Patient p, @NonNull String q) {
        if (q.isEmpty()) return true;
        String qq = q.toLowerCase(Locale.ROOT);

        String name = p.name == null ? "" : p.name.toLowerCase(Locale.ROOT);
        String id = p.id == null ? "" : p.id.toLowerCase(Locale.ROOT);

        return name.contains(qq) || id.contains(qq);
    }

    private void applyFilterAndRender() {
        // 1) counts
        int activeCount = 0;
        int dischargedCount = 0;
        for (Patient p : allPatients) {
            if (isDischarged(p)) dischargedCount++;
            else activeCount++;
        }
        setCountsUI(activeCount, dischargedCount);

        // 2) filtered list (filter + search)
        List<Patient> filtered = new ArrayList<>();
        for (Patient p : allPatients) {
            boolean discharged = isDischarged(p);

            if (currentFilter == FILTER_ACTIVE) {
                if (discharged) continue;
            } else {
                if (!discharged) continue;
            }

            if (!matchesSearch(p, searchQuery == null ? "" : searchQuery)) continue;

            filtered.add(p);
        }

        if (adapter != null) adapter.submitList(filtered);

        // 3) empty + footer
        showEmpty(filtered.isEmpty());
        updateFooter(filtered.size(), allPatients.size());
    }

    private void setCountsUI(int activeCount, int dischargedCount) {
        if (tvActiveCountCard != null) tvActiveCountCard.setText(String.valueOf(activeCount));
        if (tvDischargedCountCard != null) tvDischargedCountCard.setText(String.valueOf(dischargedCount));

        if (chipActive != null) chipActive.setText("Active (" + activeCount + ")");
        if (chipDischarged != null) chipDischarged.setText("Discharged (" + dischargedCount + ")");
    }

    private void updateFooter(int showing, int total) {
        if (footer != null) {
            footer.setText("Showing " + showing + " of " + total + " patients");
        }
    }

    // -------------------------------------------------------------------------------------------------
    // Latest lab report badge on patient cards
    // -------------------------------------------------------------------------------------------------
    private void fetchLatestReportLabel(@NonNull String patientId) {
        if (latestReportLabels.containsKey(patientId) || reportFetchInFlight.contains(patientId)) return;
        reportFetchInFlight.add(patientId);

        FirebaseDatabase.getInstance()
                .getReference("test_latest")
                .child(patientId)
                .orderByChild("timestampMs")
                .limitToLast(1)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String label = buildReportLabel(snapshot);

                        if (TextUtils.isEmpty(label)) {
                            FirebaseDatabase.getInstance()
                                    .getReference("lab_latest")
                                    .child(patientId)
                                    .orderByChild("timestampMs")
                                    .limitToLast(1)
                                    .addListenerForSingleValueEvent(new ValueEventListener() {
                                        @Override
                                        public void onDataChange(@NonNull DataSnapshot snap) {
                                            String l2 = buildReportLabel(snap);
                                            latestReportLabels.put(patientId, l2);
                                            reportFetchInFlight.remove(patientId);
                                            if (adapter != null) adapter.notifyDataSetChanged();
                                        }

                                        @Override
                                        public void onCancelled(@NonNull DatabaseError error) {
                                            reportFetchInFlight.remove(patientId);
                                            latestReportLabels.put(patientId, "");
                                            if (adapter != null) adapter.notifyDataSetChanged();
                                        }
                                    });
                            return;
                        }

                        latestReportLabels.put(patientId, label);
                        reportFetchInFlight.remove(patientId);
                        if (adapter != null) adapter.notifyDataSetChanged();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        reportFetchInFlight.remove(patientId);
                        latestReportLabels.put(patientId, "");
                    }
                });
    }

    private String buildReportLabel(@NonNull DataSnapshot snapshot) {
        long ts = 0L;
        String cat = "";
        for (DataSnapshot child : snapshot.getChildren()) {
            Long t = child.child("timestampMs").getValue(Long.class);
            if (t != null && t > ts) ts = t;
            String c = child.child("category").getValue(String.class);
            if (TextUtils.isEmpty(c) && child.getKey() != null) c = child.getKey();
            if (!TextUtils.isEmpty(c)) cat = c;
        }
        if (ts > 0) {
            return "Report received " + formatReportTime(ts) + (TextUtils.isEmpty(cat) ? "" : " • " + cat);
        }
        return "";
    }

    private String formatReportTime(long ts) {
        SimpleDateFormat sdf = new SimpleDateFormat("MMM d, h:mm a", Locale.getDefault());
        return sdf.format(new Date(ts));
    }

    private void updateChipUI(boolean activeSelected) {
        if (!isAdded()) return;

        if (chipActive != null) {
            chipActive.setBackgroundResource(activeSelected
                    ? R.drawable.bg_chip_selected_dark
                    : R.drawable.bg_chip_unselected_dark);

            chipActive.setTextColor(ContextCompat.getColor(requireContext(),
                    activeSelected ? R.color.white : R.color.ink_400));

            chipActive.setTypeface(null, activeSelected ? Typeface.BOLD : Typeface.NORMAL);
        }

        if (chipDischarged != null) {
            chipDischarged.setBackgroundResource(!activeSelected
                    ? R.drawable.bg_chip_selected_dark
                    : R.drawable.bg_chip_unselected_dark);

            chipDischarged.setTextColor(ContextCompat.getColor(requireContext(),
                    !activeSelected ? R.color.white : R.color.ink_400));

            chipDischarged.setTypeface(null, !activeSelected ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private Patient snapshotToPatient(@NonNull DataSnapshot snap) {
        String patientId = snap.child("patientId").getValue(String.class);
        if (patientId == null) patientId = snap.getKey();
        if (patientId == null) return null;

        // Your DB sometimes uses fullName, sometimes name
        String fullName = snap.child("fullName").getValue(String.class);
        if (TextUtils.isEmpty(fullName)) fullName = snap.child("name").getValue(String.class);
        if (TextUtils.isEmpty(fullName)) fullName = "Patient";

        String photo = snap.child("photoUrl").getValue(String.class);

        String status = snap.child("status").getValue(String.class);
        if (status == null) status = "Stable";

        // Some structures store labTechId, some store labTech, some under activeCase
        String labTechId = snap.child("labTechId").getValue(String.class);
        if (TextUtils.isEmpty(labTechId)) labTechId = snap.child("labTech").getValue(String.class);
        if (TextUtils.isEmpty(labTechId)) labTechId = snap.child("activeCase").child("labTechId").getValue(String.class);

        String activeCase = snap.child("activeCaseId").getValue(String.class);

        Boolean discharged = snap.child("discharged").getValue(Boolean.class);

        String contact = snap.child("contactNumber").getValue(String.class);
        if (TextUtils.isEmpty(contact)) contact = snap.child("phone").getValue(String.class);
        if (contact == null) contact = "";

        String testsOrdered = snap.child("testsOrdered").getValue(String.class);
        if (testsOrdered == null) testsOrdered = "";

        return new Patient(patientId, fullName, photo, status, labTechId, activeCase, discharged, contact, testsOrdered);
    }

    // =============================================================================================
    // Adapter
    // =============================================================================================

    private class PatientAdapter extends ListAdapter<Patient, PatientAdapter.VH> {

        PatientAdapter() {
            super(new DiffUtil.ItemCallback<Patient>() {
                @Override
                public boolean areItemsTheSame(@NonNull Patient o, @NonNull Patient n) {
                    return o.id.equals(n.id);
                }

                @Override
                public boolean areContentsTheSame(@NonNull Patient o, @NonNull Patient n) {
                    return o.id.equals(n.id)
                            && TextUtils.equals(o.name, n.name)
                            && TextUtils.equals(o.status, n.status)
                            && TextUtils.equals(o.labTechId, n.labTechId)
                            && TextUtils.equals(o.photo, n.photo)
                            && TextUtils.equals(o.activeCaseId, n.activeCaseId)
                            && TextUtils.equals(o.contactNumber, n.contactNumber)
                            && TextUtils.equals(o.testsOrdered, n.testsOrdered)
                            && ((o.discharged == null && n.discharged == null) ||
                            (o.discharged != null && o.discharged.equals(n.discharged)));
                }
            });
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_patient, parent, false);
            return new VH(v);
        }

            @Override
            public void onBindViewHolder(@NonNull VH h, int position) {
                h.bind(getItem(position));
            }

        class VH extends RecyclerView.ViewHolder {
            final TextView name, id, status;
            final ImageView avatar;
            final TextView reportStatus;

            VH(View item) {
                super(item);
                name = item.findViewById(R.id.patient_name);
                id = item.findViewById(R.id.patient_id);
                status = item.findViewById(R.id.status_text);
                avatar = item.findViewById(R.id.iv_avatar);
                reportStatus = item.findViewById(R.id.report_status);
            }

            void bind(Patient p) {
                name.setText(p.name);

                StringBuilder sub = new StringBuilder("ID: ").append(p.id);
                if (!TextUtils.isEmpty(p.labTechId)) {
                    sub.append(" • Lab tech: ").append(p.labTechId);
                }
                id.setText(sub.toString());

                String st = p.status == null ? "STABLE" : p.status.toUpperCase(Locale.getDefault());
                status.setText(st);

                bindReportBadge(reportStatus, p);

                // hide avatar; no patient photos used
                if (avatar != null) avatar.setVisibility(View.GONE);

                itemView.setOnClickListener(v -> {
                    Bundle b = new Bundle();
                    b.putString("patientId", p.id);
                    b.putString("patientName", p.name);
                    b.putString("caseId", p.activeCaseId);
                    b.putString("doctorId", requireContext().getSharedPreferences(PREFS_NAME, 0).getString("userId", ""));

                    b.putString("labTechId", p.labTechId != null ? p.labTechId : "");
                    b.putString("status", p.status != null ? p.status : "Stable");
                    b.putString("contactNumber", p.contactNumber != null ? p.contactNumber : "");

                    DocPatientsDataFragment frag = new DocPatientsDataFragment();
                    frag.setArguments(b);

                    requireActivity().getSupportFragmentManager()
                            .beginTransaction()
                            .replace(R.id.fragment_container, frag)
                            .addToBackStack(null)
                            .commit();
                });
            }
        }
    }

    private void bindReportBadge(@Nullable TextView badge, @NonNull Patient p) {
        if (badge == null) return;
        if (TextUtils.isEmpty(p.id)) {
            badge.setVisibility(View.GONE);
            return;
        }

        String cached = latestReportLabels.get(p.id);
        if (cached != null) {
            if (cached.isEmpty()) {
                badge.setVisibility(View.VISIBLE);
                badge.setText(TextUtils.isEmpty(p.testsOrdered)
                        ? "Awaiting results"
                        : "Awaiting results for " + p.testsOrdered);
            } else {
                badge.setVisibility(View.VISIBLE);
                badge.setText(cached);
            }
            return;
        }

        badge.setVisibility(View.VISIBLE);
        badge.setText(TextUtils.isEmpty(p.testsOrdered)
                ? "Awaiting results"
                : "Awaiting results for " + p.testsOrdered);
        fetchLatestReportLabel(p.id);
    }

    private void bindAvatar(@NonNull ImageView avatarView, @Nullable String photo) {
        avatarView.setVisibility(View.GONE);
    }

    // =============================================================================================
    // Model
    // =============================================================================================

    private static class Patient {
        final String id;
        final String name;
        final String photo;
        final String status;
        final String labTechId;
        final String activeCaseId;
        final Boolean discharged; // optional if your DB has it
        final String contactNumber;
        final String testsOrdered;

        Patient(String id, String name, String photo, String status, String labTechId, String activeCaseId, Boolean discharged,
                String contactNumber, String testsOrdered) {
            this.id = id;
            this.name = name;
            this.photo = photo;
            this.status = status;
            this.labTechId = labTechId;
            this.activeCaseId = activeCaseId;
            this.discharged = discharged;
            this.contactNumber = contactNumber;
            this.testsOrdered = testsOrdered;
        }
    }
}

