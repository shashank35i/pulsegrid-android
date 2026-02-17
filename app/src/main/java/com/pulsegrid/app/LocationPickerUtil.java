package com.pulsegrid.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class LocationPickerUtil {

    private static final String PREFS = "UserPrefs";
    private static final String KEY_LOCATION = "patient_location";

    public interface OnLocationSelected {
        void onSelected(String location);
    }

    private LocationPickerUtil() {}

    public static String getSaved(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return prefs.getString(KEY_LOCATION, "Select location");
    }

    public static void show(Context ctx, OnLocationSelected listener) {
        View dialogView = LayoutInflater.from(ctx).inflate(R.layout.dialog_location_picker, null, false);
        EditText etSearch = dialogView.findViewById(R.id.etLocationSearch);
        ListView list = dialogView.findViewById(R.id.listLocation);

        String[] presets = new String[]{
                "Bengaluru, KA", "Chennai, TN", "Hyderabad, TS", "Mumbai, MH", "Delhi, DL",
                "Kochi, KL", "Kozhikode, KL", "Mysuru, KA", "Visakhapatnam, AP",
                "Coimbatore, TN", "Pune, MH", "Lucknow, UP", "Jaipur, RJ", "Ahmedabad, GJ"
        };
        List<String> data = new ArrayList<>(Arrays.asList(presets));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(ctx, android.R.layout.simple_list_item_1, data);
        list.setAdapter(adapter);

        AlertDialog dialog = new AlertDialog.Builder(ctx, R.style.CustomDialogTheme)
                .setView(dialogView)
                .create();

        list.setOnItemClickListener((parent, view, position, id) -> {
            String val = adapter.getItem(position);
            save(ctx, val);
            if (listener != null && val != null) listener.onSelected(val);
            dialog.dismiss();
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                adapter.getFilter().filter(s);
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        dialog.show();
    }

    private static void save(Context ctx, String val) {
        if (val == null) return;
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_LOCATION, val).apply();
    }
}
