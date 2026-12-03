package com.fixlist.ui.charts;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Простая столбчатая диаграмма, нарисованная через Canvas — без сторонних
 * библиотек. Используется для «Выручка по дням» и «Выплаты по сотрудникам»
 * в отчёте за период.
 *
 * Данные задаются через {@link #setData(List, List, int)}, ось Y считается
 * автоматически от максимального значения.
 */
public class BarChartView extends View {

    private List<String> labels = new ArrayList<>();
    private List<Float> values = new ArrayList<>();
    private int barColor = Color.parseColor("#FFFF6F00"); // orange по умолчанию

    private String emptyMessage = "";

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.text.TextPaint labelPaint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BarChartView(Context context) {
        super(context);
        init();
    }

    public BarChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        float density = getResources().getDisplayMetrics().density;

        barPaint.setStyle(Paint.Style.FILL);

        axisPaint.setColor(Color.parseColor("#33000000"));
        axisPaint.setStrokeWidth(density);

        labelPaint.setColor(Color.parseColor("#8A888888"));
        labelPaint.setTextSize(11 * density);
        labelPaint.setTextAlign(Paint.Align.CENTER);

        valuePaint.setColor(Color.parseColor("#DE888888"));
        valuePaint.setTextSize(11 * density);
        valuePaint.setTextAlign(Paint.Align.CENTER);

        emptyPaint.setColor(Color.parseColor("#8A888888"));
        emptyPaint.setTextSize(13 * density);
        emptyPaint.setTextAlign(Paint.Align.CENTER);
    }

    /**
     * @param labels    подписи под столбцами (например, даты "21.09")
     * @param values    значения столбцов, тот же порядок и размер, что и labels
     * @param barColor  цвет заливки столбцов
     */
    public void setData(List<String> labels, List<Float> values, int barColor) {
        this.labels = labels != null ? labels : new ArrayList<>();
        this.values = values != null ? values : new ArrayList<>();
        this.barColor = barColor;
        barPaint.setColor(barColor);
        requestLayout(); // пересчитать нужную ширину (см. onMeasure) — данные пришли уже после первого layout-прохода
        invalidate();
    }

    /** Текст, показываемый вместо графика, если данных нет. */
    public void setEmptyMessage(String message) {
        this.emptyMessage = message;
        invalidate();
    }

    /**
     * Задаёт цвет подписей/значений/базовой линии на диаграмме — под текущую
     * тему приложения (тёмная/светлая). Без вызова используется нейтральный
     * серый по умолчанию, который виден на обоих фонах, но хуже согласован
     * с темой — вызывающий код должен передавать реальный цвет темы.
     */
    public void setTextColor(int color) {
        labelPaint.setColor(color);
        valuePaint.setColor(withAlpha(color, 0xDE));
        axisPaint.setColor(withAlpha(color, 0x33));
        emptyPaint.setColor(withAlpha(color, 0x8A));
        invalidate();
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /**
     * Баг: раньше ширина столбца всегда была `доступная_ширина / count`, поэтому
     * при большом числе сотрудников/дней длинные подписи ("Сергей Логутов",
     * "Виктор Иванов") вылезали за пределы своего слота и накладывались на
     * соседние — именно то, что видно на скриншоте с 11 сотрудниками.
     *
     * Правим через onMeasure: считаем реальную ширину, нужную самой длинной
     * подписи, и просим себе как минимум count * (эта ширина + отступы).
     * Работает только внутри HorizontalScrollView — иначе родитель принудительно
     * даст EXACTLY match_parent, и запрошенная ширина будет проигнорирована,
     * поэтому оба использования этого View в dialog_shift_report.xml обёрнуты
     * в HorizontalScrollView.
     */
    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        float density = getResources().getDisplayMetrics().density;
        int heightSize = View.MeasureSpec.getSize(heightMeasureSpec);

        int count = values.size();
        float minSlot = 56 * density; // минимум на столбец, даже для коротких подписей
        if (count > 0) {
            float maxLabelWidth = 0f;
            for (String label : labels) {
                if (label == null) continue;
                float w = labelPaint.measureText(label);
                if (w > maxLabelWidth) maxLabelWidth = w;
            }
            minSlot = Math.max(minSlot, maxLabelWidth + 12 * density);
        }
        int desiredWidth = (int) (minSlot * Math.max(count, 1));

        int widthMode = View.MeasureSpec.getMode(widthMeasureSpec);
        int parentWidth = View.MeasureSpec.getSize(widthMeasureSpec);
        int width = (widthMode == View.MeasureSpec.EXACTLY)
                ? parentWidth
                : Math.max(desiredWidth, parentWidth);

        setMeasuredDimension(width, heightSize);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float density = getResources().getDisplayMetrics().density;
        float width = getWidth();
        float height = getHeight();

        if (values.isEmpty() || width <= 0 || height <= 0) {
            if (!emptyMessage.isEmpty() && width > 0 && height > 0) {
                canvas.drawText(emptyMessage, width / 2f, height / 2f, emptyPaint);
            }
            return;
        }

        float maxValue = 0f;
        for (Float v : values) {
            if (v != null && v > maxValue) maxValue = v;
        }
        if (maxValue <= 0f) maxValue = 1f;

        float bottomPadding = 20 * density;   // место под подписи оси X
        float topPadding = 18 * density;      // место над самым высоким столбцом под число
        float sidePadding = 6 * density;

        float chartTop = topPadding;
        float chartBottom = height - bottomPadding;
        float chartHeight = Math.max(1f, chartBottom - chartTop);

        // Линия базовой оси
        canvas.drawLine(sidePadding, chartBottom, width - sidePadding, chartBottom, axisPaint);

        int count = values.size();
        float availableWidth = width - sidePadding * 2;
        float slot = availableWidth / count;
        float barWidth = Math.min(slot * 0.55f, 40 * density);

        for (int i = 0; i < count; i++) {
            Float rawValue = values.get(i);
            float value = rawValue != null ? rawValue : 0f;
            float barHeight = chartHeight * (value / maxValue);

            float centerX = sidePadding + slot * i + slot / 2f;
            float left = centerX - barWidth / 2f;
            float right = centerX + barWidth / 2f;
            float top = chartBottom - barHeight;

            RectF rect = new RectF(left, top, right, chartBottom);
            canvas.drawRoundRect(rect, 4 * density, 4 * density, barPaint);

            // Значение над столбцом (округляем, чтобы не загромождать)
            if (value > 0) {
                canvas.drawText(formatValue(value), centerX, Math.max(top - 4 * density, labelPaint.getTextSize()), valuePaint);
            }

            // Подпись под столбцом. Страховка от наложения (даже если по какой-то
            // причине HorizontalScrollView не даст лишней ширины — например,
            // старый закэшированный билд): обрезаем текст многоточием, если он
            // не помещается в отведённый слот, вместо наложения на соседей.
            if (i < labels.size() && labels.get(i) != null) {
                String label = labels.get(i);
                float maxLabelWidth = slot - 4 * density;
                if (labelPaint.measureText(label) > maxLabelWidth) {
                    label = android.text.TextUtils.ellipsize(label, labelPaint,
                            maxLabelWidth, android.text.TextUtils.TruncateAt.END).toString();
                }
                canvas.drawText(label, centerX, height - 4 * density, labelPaint);
            }
        }
    }

    private String formatValue(float value) {
        if (value == Math.floor(value)) {
            return String.format(java.util.Locale.getDefault(), "%.0f", value);
        }
        return String.format(java.util.Locale.getDefault(), "%.1f", value);
    }
}
