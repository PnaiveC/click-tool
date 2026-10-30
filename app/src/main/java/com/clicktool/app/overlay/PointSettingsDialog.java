package com.clicktool.app.overlay;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import com.clicktool.app.ClickPoint;
import com.clicktool.app.ClickPointMode;
import com.clicktool.app.ClickScript;
import com.clicktool.app.R;

public final class PointSettingsDialog {
    public interface Callback {
        void onApply(
                ClickPointMode pointMode,
                int pointIntervalMs,
                int loopIntervalMs
        );
    }

    private PointSettingsDialog() {
    }

    public static void show(
            Context context,
            int windowType,
            ClickPoint point,
            int loopIntervalMs,
            Callback callback
    ) {
        Context themedContext = new ContextThemeWrapper(
                context,
                android.R.style.Theme_Material_Light_Dialog_Alert
        );
        LinearLayout content = new LinearLayout(themedContext);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = OverlayGeometry.dp(themedContext, 22);
        content.setPadding(padding, padding / 2, padding, 0);

        TextView modeLabel = new TextView(themedContext);
        modeLabel.setText(R.string.point_settings_mode);
        modeLabel.setTextSize(14);
        content.addView(modeLabel);

        RadioGroup modeGroup = new RadioGroup(themedContext);
        modeGroup.setOrientation(RadioGroup.VERTICAL);
        RadioButton loopButton = new RadioButton(themedContext);
        loopButton.setId(View.generateViewId());
        loopButton.setText(R.string.point_mode_loop);
        modeGroup.addView(loopButton);
        RadioButton alwaysButton = new RadioButton(themedContext);
        alwaysButton.setId(View.generateViewId());
        alwaysButton.setText(R.string.point_mode_always);
        modeGroup.addView(alwaysButton);
        modeGroup.check(point.isAlways() ? alwaysButton.getId() : loopButton.getId());
        content.addView(modeGroup);

        TextView pointIntervalLabel = new TextView(themedContext);
        pointIntervalLabel.setText(R.string.point_interval_label);
        pointIntervalLabel.setTextSize(14);
        pointIntervalLabel.setPadding(0, padding / 2, 0, 0);
        content.addView(pointIntervalLabel);

        EditText pointInterval = intervalInput(
                themedContext,
                point.getIntervalMs()
        );
        content.addView(pointInterval);

        TextView loopIntervalLabel = new TextView(themedContext);
        loopIntervalLabel.setText(R.string.loop_interval_label);
        loopIntervalLabel.setTextSize(14);
        loopIntervalLabel.setPadding(0, padding / 2, 0, 0);
        content.addView(loopIntervalLabel);

        EditText loopInterval = intervalInput(themedContext, loopIntervalMs);
        content.addView(loopInterval);

        TextView rangeHint = new TextView(themedContext);
        rangeHint.setText(R.string.interval_range_hint);
        rangeHint.setTextSize(12);
        rangeHint.setPadding(0, padding / 3, 0, 0);
        content.addView(rangeHint);

        updatePointIntervalEnabled(
                modeGroup,
                alwaysButton.getId(),
                pointIntervalLabel,
                pointInterval
        );
        modeGroup.setOnCheckedChangeListener((group, checkedId) ->
                updatePointIntervalEnabled(
                        group,
                        alwaysButton.getId(),
                        pointIntervalLabel,
                        pointInterval
                )
        );

        AlertDialog dialog = new AlertDialog.Builder(themedContext)
                .setTitle(themedContext.getString(
                        R.string.point_settings_title,
                        point.getOrder()
                ))
                .setView(content)
                .setNegativeButton(R.string.cancel_action, null)
                .setPositiveButton(R.string.save_action, null)
                .create();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setType(windowType);
        }
        dialog.setOnShowListener(ignored ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                    Integer pointValue = readInterval(pointInterval);
                    Integer loopValue = readInterval(loopInterval);
                    if (pointValue == null) {
                        pointInterval.setError(themedContext.getString(
                                R.string.interval_invalid_error
                        ));
                        return;
                    }
                    if (loopValue == null) {
                        loopInterval.setError(themedContext.getString(
                                R.string.interval_invalid_error
                        ));
                        return;
                    }
                    ClickPointMode mode = modeGroup.getCheckedRadioButtonId()
                            == alwaysButton.getId()
                            ? ClickPointMode.ALWAYS
                            : ClickPointMode.LOOP;
                    callback.onApply(mode, pointValue, loopValue);
                    dialog.dismiss();
                })
        );
        dialog.show();
    }

    private static EditText intervalInput(Context context, int value) {
        EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setText(String.valueOf(value));
        input.setSelectAllOnFocus(true);
        input.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        return input;
    }

    private static void updatePointIntervalEnabled(
            RadioGroup group,
            int alwaysButtonId,
            TextView label,
            EditText input
    ) {
        boolean enabled = group.getCheckedRadioButtonId() == alwaysButtonId;
        label.setAlpha(enabled ? 1f : 0.5f);
        input.setEnabled(enabled);
        input.setAlpha(enabled ? 1f : 0.5f);
    }

    private static Integer readInterval(EditText input) {
        try {
            int value = Integer.parseInt(input.getText().toString().trim());
            return value >= ClickScript.MIN_INTERVAL_MS
                    && value <= ClickScript.MAX_INTERVAL_MS
                    ? value
                    : null;
        } catch (NumberFormatException error) {
            return null;
        }
    }
}
