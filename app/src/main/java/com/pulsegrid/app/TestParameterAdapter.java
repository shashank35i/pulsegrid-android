package com.pulsegrid.app;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.textfield.TextInputLayout;

import java.util.List;
import java.util.Map;

public class TestParameterAdapter {

    public static class ParameterItemAdapter extends RecyclerView.Adapter<ParameterItemAdapter.ParameterItemViewHolder> {

        // ✅ MUST match TestEntryPlaceholderFragment local model
        private final List<TestEntryPlaceholderFragment.TestParameter> parameters;
        private final Map<String, TestEntryPlaceholderFragment.TestParameter> parameterMap;

        public ParameterItemAdapter(
                @NonNull List<TestEntryPlaceholderFragment.TestParameter> parameters,
                @NonNull Map<String, TestEntryPlaceholderFragment.TestParameter> parameterMap
        ) {
            this.parameters = parameters;
            this.parameterMap = parameterMap;
        }

        @NonNull
        @Override
        public ParameterItemViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_test_parameter, parent, false);
            return new ParameterItemViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ParameterItemViewHolder holder, int position) {
            holder.bind(parameters.get(position));
        }

        @Override
        public int getItemCount() {
            return parameters == null ? 0 : parameters.size();
        }

        public String getValueForParameter(String paramName) {
            if (paramName == null || parameterMap == null) return "";
            TestEntryPlaceholderFragment.TestParameter p = parameterMap.get(paramName);
            return (p != null && p.getValue() != null) ? p.getValue().trim() : "";
        }

        public void setPrefillValues(Map<String, String> values, boolean overwriteNonEmpty) {
            if (values == null || values.isEmpty() || parameterMap == null) return;

            for (Map.Entry<String, String> e : values.entrySet()) {
                String name = e.getKey();
                String v = e.getValue();
                if (name == null || v == null) continue;

                TestEntryPlaceholderFragment.TestParameter p = parameterMap.get(name);
                if (p == null) continue;

                String existing = p.getValue();
                boolean hasValue = existing != null && !existing.trim().isEmpty();
                if (hasValue && !overwriteNonEmpty) continue;

                p.setValue(v);
            }
            notifyDataSetChanged();
        }


        static class ParameterItemViewHolder extends RecyclerView.ViewHolder {

            private final TextView tvParameterName;
            private final EditText etValue;
            private final TextView tvAlert;
            private final TextInputLayout tilValue;
            private TextWatcher watcher;

            ParameterItemViewHolder(@NonNull View itemView) {
                super(itemView);
                tvParameterName = itemView.findViewById(R.id.tv_parameter_name);
                etValue = itemView.findViewById(R.id.et_value);
                tvAlert = itemView.findViewById(R.id.tv_alert);

                TextInputLayout tmp = null;
                try { tmp = itemView.findViewById(R.id.til_value); } catch (Exception ignored) {}
                tilValue = tmp;
            }

            void bind(@NonNull TestEntryPlaceholderFragment.TestParameter p) {
                Context ctx = itemView.getContext();

                // input type
                if (p.isNumerical()) {
                    etValue.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                } else {
                    etValue.setInputType(InputType.TYPE_CLASS_TEXT);
                }

                // title line
                String name = safe(p.getName());
                String nr = safe(p.getNormalRange());
                String unit = safe(p.getUnit());

                if (!nr.isEmpty()) {
                    tvParameterName.setText(name + " — Normal: " + nr + (unit.isEmpty() ? "" : (" " + unit)));
                } else {
                    tvParameterName.setText(name);
                }

                // hint
                String hint = "Enter value" + (unit.isEmpty() ? "" : (" (" + unit + ")"));
                etValue.setHint(hint);

                // remove old watcher
                if (watcher != null) etValue.removeTextChangedListener(watcher);

                // set existing
                String existing = p.getValue() == null ? "" : p.getValue();
                etValue.setText(existing);

                setNormalAppearance(ctx);

                watcher = new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                    @Override public void afterTextChanged(Editable s) {
                        String v = (s == null) ? "" : s.toString().trim();
                        p.setValue(v);
                        if (tvAlert != null) tvAlert.setVisibility(View.GONE);
                        setNormalAppearance(ctx);
                    }
                };
                etValue.addTextChangedListener(watcher);


            }

            private void setNormalAppearance(Context ctx) {
                if (tvAlert != null) tvAlert.setVisibility(View.GONE);
                if (tilValue != null) {
                    try {
                        tilValue.setBoxStrokeColor(ContextCompat.getColor(ctx, android.R.color.darker_gray));
                    } catch (Exception ignored) {}
                }
            }

            private static String safe(String s) {
                return s == null ? "" : s.trim();
            }
        }
    }
}
