package com.fixlist.ui.orders;

import androidx.appcompat.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.TextView;

import com.fixlist.R;

import java.util.Calendar;

public class ShiftPeriodDialog {

    public interface OnPeriodSelectedListener {
        void onPeriodSelected(long startTime, long endTime);
    }

    private Context context;
    private long startTime;
    private long endTime;
    private OnPeriodSelectedListener listener;

    public ShiftPeriodDialog(Context context, OnPeriodSelectedListener listener) {
        this.context = context;
        this.listener = listener;
    }

    public void show() {
        View dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_shift_period, null);

        RadioGroup radioGroup = dialogView.findViewById(R.id.radio_period);
        Button btnStartDate = dialogView.findViewById(R.id.btn_start_date);
        Button btnEndDate = dialogView.findViewById(R.id.btn_end_date);
        TextView textPeriod = dialogView.findViewById(R.id.text_period_info);

        // По умолчанию - последние 24 часа
        Calendar calendar = Calendar.getInstance();
        endTime = calendar.getTimeInMillis();
        calendar.add(Calendar.HOUR_OF_DAY, -24);
        startTime = calendar.getTimeInMillis();

        updatePeriodText(textPeriod, startTime, endTime);

        radioGroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.radio_last_24h) {
                Calendar cal = Calendar.getInstance();
                endTime = cal.getTimeInMillis();
                cal.add(Calendar.HOUR_OF_DAY, -24);
                startTime = cal.getTimeInMillis();
                updatePeriodText(textPeriod, startTime, endTime);
                btnStartDate.setEnabled(false);
                btnEndDate.setEnabled(false);
            } else if (checkedId == R.id.radio_today) {
                Calendar cal = Calendar.getInstance();
                cal.set(Calendar.HOUR_OF_DAY, 0);
                cal.set(Calendar.MINUTE, 0);
                startTime = cal.getTimeInMillis();

                cal.set(Calendar.HOUR_OF_DAY, 23);
                cal.set(Calendar.MINUTE, 59);
                endTime = cal.getTimeInMillis();

                updatePeriodText(textPeriod, startTime, endTime);
                btnStartDate.setEnabled(false);
                btnEndDate.setEnabled(false);
            } else if (checkedId == R.id.radio_custom) {
                btnStartDate.setEnabled(true);
                btnEndDate.setEnabled(true);
            }
        });

        btnStartDate.setOnClickListener(v -> {
            showDateTimePicker(true, textPeriod);
        });

        btnEndDate.setOnClickListener(v -> {
            showDateTimePicker(false, textPeriod);
        });

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setView(dialogView)
                .setPositiveButton(R.string.shift_generate, (d, which) -> {
                    listener.onPeriodSelected(startTime, endTime);
                })
                .create();
        dialog.setCustomTitle(createTitleWithClose(context.getString(R.string.shift_report_title), dialog));
        dialog.show();
    }

    /** Заголовок диалога: текст слева + крестик закрытия справа (вместо кнопки "Отмена"). */
    private View createTitleWithClose(String titleText, AlertDialog dialogRef) {
        int pad = (int) (16 * context.getResources().getDisplayMetrics().density);
        android.widget.LinearLayout row = new android.widget.LinearLayout(context);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(pad, pad, pad, pad / 2);

        TextView title = new TextView(context);
        title.setText(titleText);
        title.setTextSize(20);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        android.widget.LinearLayout.LayoutParams titleParams = new android.widget.LinearLayout.LayoutParams(
                0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        title.setLayoutParams(titleParams);
        row.addView(title);

        android.widget.ImageButton close = new android.widget.ImageButton(context);
        close.setImageResource(R.drawable.ic_close);
        close.setBackground(null);
        close.setOnClickListener(v -> dialogRef.dismiss());
        row.addView(close);

        return row;
    }

    private void showDateTimePicker(boolean isStart, TextView textPeriod) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(isStart ? startTime : endTime);

        new DatePickerDialog(context, (view, year, month, day) -> {
            calendar.set(Calendar.YEAR, year);
            calendar.set(Calendar.MONTH, month);
            calendar.set(Calendar.DAY_OF_MONTH, day);

            new TimePickerDialog(context, (view1, hour, minute) -> {
                calendar.set(Calendar.HOUR_OF_DAY, hour);
                calendar.set(Calendar.MINUTE, minute);

                if (isStart) {
                    startTime = calendar.getTimeInMillis();
                } else {
                    endTime = calendar.getTimeInMillis();
                }

                updatePeriodText(textPeriod, startTime, endTime);
            }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), true).show();
        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void updatePeriodText(TextView textView, long start, long end) {
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault());
        textView.setText(sdf.format(start) + " - " + sdf.format(end));
    }
}