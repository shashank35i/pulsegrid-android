package com.pulsegrid.app;

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * LabTechPatientAdapter — updated to:
 *  - show up to 3 chips on first row,
 *  - show "+X more" on a separate second row when more exist,
 *  - expand to a wrapping FlowLayout when "+X more" clicked.
 *
 * FlowLayout is an internal lightweight ViewGroup (no external dependency).
 */
public class LabTechPatientAdapter extends RecyclerView.Adapter<LabTechPatientAdapter.ViewHolder> {

    private List<LabReportsFragment.LabTechPatient> patients;
    private OnPatientClickListener listener;

    public interface OnPatientClickListener {
        void onPatientClick(LabReportsFragment.LabTechPatient patient);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        public TextView tvName;
        public TextView tvPatientId;
        public TextView tvAgeGender;
        public LinearLayout llTestChips;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tv_name);
            tvPatientId = itemView.findViewById(R.id.tv_patient_id);
            tvAgeGender = itemView.findViewById(R.id.tv_age_gender);
            llTestChips = itemView.findViewById(R.id.ll_test_chips);
        }
    }

    public LabTechPatientAdapter(List<LabReportsFragment.LabTechPatient> patients, OnPatientClickListener listener) {
        this.patients = patients;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_labtechpatient, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        LabReportsFragment.LabTechPatient patient = patients.get(position);

        // No patient photos collected; hide avatar container for cleaner list
        View avatar = holder.itemView.findViewById(R.id.iv_avatar);
        if (avatar != null) avatar.setVisibility(View.GONE);

        // Set patient details
        holder.tvName.setText(patient.getFullName());
        holder.tvPatientId.setText("ID: " + patient.getPatientId());
        holder.tvAgeGender.setText(patient.getAge() + "y, " + patient.getGender());

        // ✅ FIX: build chips from testsOrdered (NO getTestResults dependency)
        holder.llTestChips.removeAllViews();
        Context ctx = holder.llTestChips.getContext();
        float d = ctx.getResources().getDisplayMetrics().density;

        List<String> tests = new ArrayList<>();
        String testsOrderedRaw = patient.getTestsOrdered();

        if (testsOrderedRaw != null) {
            String normalized = testsOrderedRaw.replace("\n", ",").replace(";", ",");
            String[] parts = normalized.split(",");
            for (String p : parts) {
                if (p == null) continue;
                String t = p.trim();
                if (!t.isEmpty()) tests.add(t);
            }
        }

        if (tests.isEmpty()) {
            // "No tests ordered" chip
            TextView noTestsView = new TextView(ctx);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (int) (28 * d)
            );
            params.setMargins(0, (int) (8 * d), 0, 0);
            noTestsView.setLayoutParams(params);
            noTestsView.setText("No tests ordered");
            noTestsView.setTextColor(ContextCompat.getColor(ctx, R.color.ink_400));
            noTestsView.setTextSize(11);
            noTestsView.setPadding((int) (10 * d), 0, (int) (10 * d), 0);
            noTestsView.setBackgroundResource(R.drawable.bg_chip_pill_dark);
            noTestsView.setGravity(Gravity.CENTER);
            noTestsView.setMaxLines(1);
            noTestsView.setIncludeFontPadding(false);
            holder.llTestChips.addView(noTestsView);
        } else {
            // Root container (vertical) holds first row + optional "+X more" row
            LinearLayout rootContainer = new LinearLayout(ctx);
            LinearLayout.LayoutParams rootLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            rootLp.setMargins(0, (int) (8 * d), 0, 0);
            rootContainer.setLayoutParams(rootLp);
            rootContainer.setOrientation(LinearLayout.VERTICAL);

            final int MAX_VISIBLE_CHIPS = 3;

            // First row
            LinearLayout firstRow = new LinearLayout(ctx);
            firstRow.setOrientation(LinearLayout.HORIZONTAL);
            firstRow.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));

            for (int i = 0; i < Math.min(MAX_VISIBLE_CHIPS, tests.size()); i++) {
                TextView chip = createChipView(ctx, tests.get(i), false, i);
                firstRow.addView(chip);
            }
            rootContainer.addView(firstRow);

            // If more, show "+X more" row
            if (tests.size() > MAX_VISIBLE_CHIPS) {
                final int hiddenCount = tests.size() - MAX_VISIBLE_CHIPS;
                TextView moreChip = createChipView(ctx, "+" + hiddenCount + " more", true, 0);

                LinearLayout secondRow = new LinearLayout(ctx);
                LinearLayout.LayoutParams secondLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                );
                secondLp.setMargins(0, (int) (6 * d), 0, 0);
                secondRow.setLayoutParams(secondLp);
                secondRow.setOrientation(LinearLayout.HORIZONTAL);
                secondRow.addView(moreChip);
                rootContainer.addView(secondRow);

                moreChip.setOnClickListener(v -> {
                    FlowLayout flow = new FlowLayout(ctx);
                    FlowLayout.LayoutParams flowLp = new FlowLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    );
                    flow.setLayoutParams(flowLp);

                    for (int j = 0; j < tests.size(); j++) {
                        TextView chip = createChipView(ctx, tests.get(j), false, j);

                        ViewGroup.MarginLayoutParams mlp = new ViewGroup.MarginLayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                (int) (28 * d)
                        );
                        mlp.setMargins(0, 0, (int) (8 * d), (int) (8 * d));
                        chip.setLayoutParams(mlp);

                        ViewParent p = chip.getParent();
                        if (p instanceof ViewGroup) ((ViewGroup) p).removeView(chip);

                        flow.addView(chip);
                    }

                    holder.llTestChips.removeAllViews();
                    holder.llTestChips.addView(flow);
                });
            }

            holder.llTestChips.addView(rootContainer);
        }

        holder.llTestChips.post(() -> {
            int height = holder.llTestChips.getHeight();
            Log.d("LabTechPatientAdapter", "Chip container height at position " + position + ": " + height);
        });

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onPatientClick(patient);
        });
    }


    /**
     * Helper method to create a chip with exact XML styling
     * Note: this returns a TextView whose LayoutParams are LinearLayout.LayoutParams
     * The caller may replace LayoutParams when adding to a different parent.
     */
    private TextView createChipView(Context context, String text, boolean isMoreChip, int position) {
        TextView chip = new TextView(context);
        float d = context.getResources().getDisplayMetrics().density;

        // Set layout parameters: wrap_content width, 28dp height
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                (int) (28 * d) // 28dp height
        );
        // Apply 8dp end margin for all chips except maybe the first
        if (position > 0 || isMoreChip) {
            params.setMargins(0, 0, (int) (8 * d), 0); // 8dp end margin
        }
        chip.setLayoutParams(params);

        // Set background: outline for "+X more", pill for regular chips
        chip.setBackgroundResource(isMoreChip ? R.drawable.bg_chip_outline_dark : R.drawable.bg_chip_pill_dark);

        // Set gravity to center
        chip.setGravity(Gravity.CENTER);

        // Set padding: 10dp start and end
        chip.setPadding(
                (int) (10 * d), // 10dp left
                0,
                (int) (10 * d), // 10dp right
                0
        );

        // Set text and styling
        chip.setText(text);
        chip.setTextColor(ContextCompat.getColor(context, R.color.ink_400));
        chip.setTextSize(11); // 11sp
        chip.setMaxLines(1);
        chip.setEllipsize(TextUtils.TruncateAt.END);
        chip.setIncludeFontPadding(false);
        chip.setClickable(true);
        chip.setFocusable(true);

        return chip;
    }

    @Override
    public int getItemCount() {
        return patients != null ? patients.size() : 0;
    }

    // -------------------------------------------------------
    // Simple FlowLayout implementation (internal, lightweight)
    // -------------------------------------------------------
    /**
     * FlowLayout: layouts children left-to-right and wraps to next line when width exceeded.
     * Accepts MarginLayoutParams for spacing (we use margins to space chips).
     */
    public static class FlowLayout extends ViewGroup {

        public FlowLayout(Context context) {
            super(context);
        }

        @Override
        protected boolean checkLayoutParams(LayoutParams p) {
            return p instanceof MarginLayoutParams;
        }

        @Override
        protected LayoutParams generateDefaultLayoutParams() {
            return new MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        }

        @Override
        public LayoutParams generateLayoutParams(AttributeSet attrs) {
            return new MarginLayoutParams(getContext(), attrs);
        }

        @Override
        protected LayoutParams generateLayoutParams(LayoutParams p) {
            return new MarginLayoutParams(p);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int widthSize = MeasureSpec.getSize(widthMeasureSpec);

            int maxWidth = (widthMode == MeasureSpec.UNSPECIFIED) ? Integer.MAX_VALUE : widthSize;

            int childCount = getChildCount();

            int lineWidth = 0;
            int lineHeight = 0;
            int totalHeight = 0;
            int maxLineWidth = 0;

            for (int i = 0; i < childCount; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;

                measureChildWithMargins(child, widthMeasureSpec, 0, heightMeasureSpec, 0);
                MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();

                int childW = child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
                int childH = child.getMeasuredHeight() + lp.topMargin + lp.bottomMargin;

                if (lineWidth + childW > maxWidth) {
                    // wrap to next line
                    totalHeight += lineHeight;
                    maxLineWidth = Math.max(maxLineWidth, lineWidth);

                    lineWidth = childW;
                    lineHeight = childH;
                } else {
                    lineWidth += childW;
                    lineHeight = Math.max(lineHeight, childH);
                }
            }

            // add last line
            totalHeight += lineHeight;
            maxLineWidth = Math.max(maxLineWidth, lineWidth);

            int finalWidth = (widthMode == MeasureSpec.EXACTLY) ? widthSize : maxLineWidth;
            int finalHeight = resolveSize(totalHeight, heightMeasureSpec);

            setMeasuredDimension(finalWidth, finalHeight);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l;
            int x = 0;
            int y = 0;
            int lineHeight = 0;

            int childCount = getChildCount();
            for (int i = 0; i < childCount; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;

                MarginLayoutParams lp = (MarginLayoutParams) child.getLayoutParams();

                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();

                int childW = cw + lp.leftMargin + lp.rightMargin;

                if (x + childW > width) {
                    // wrap
                    x = 0;
                    y += lineHeight;
                    lineHeight = 0;
                }

                int left = x + lp.leftMargin;
                int top = y + lp.topMargin;
                int right = left + cw;
                int bottom = top + ch;

                child.layout(left, top, right, bottom);

                x += childW;
                lineHeight = Math.max(lineHeight, ch + lp.topMargin + lp.bottomMargin);
            }
        }

    }
}
