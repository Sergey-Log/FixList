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
 * Круговая диаграмма с легендой, нарисованная через Canvas — без сторонних
 * библиотек. Используется для «Заказы по статусам» в отчёте за период.
 *
 * Слева рисуется сама диаграмма (кольцо), справа — легенда: цветной квадрат,
 * подпись и значение. При узкой ширине легенда переносится под диаграмму.
 */
public class PieChartView extends View {

    private List<String> labels = new ArrayList<>();
    private List<Float> values = new ArrayList<>();
    private List<Integer> colors = new ArrayList<>();
    private String emptyMessage = "";

    private final Paint slicePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pieRect = new RectF();

    private static final int[] FALLBACK_PALETTE = new int[]{
            Color.parseColor("#FF1565C0"),
            Color.parseColor("#FFE65100"),
            Color.parseColor("#FF6A1B9A"),
            Color.parseColor("#FF2E7D32"),
            Color.parseColor("#FF546E7A"),
            Color.parseColor("#FFAD1457"),
    };

    public PieChartView(Context context) {
        super(context);
        init();
    }

    public PieChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        float density = getResources().getDisplayMetrics().density;

        slicePaint.setStyle(Paint.Style.FILL);

        legendTextPaint.setColor(Color.parseColor("#DE888888"));
        legendTextPaint.setTextSize(12 * density);
        legendTextPaint.setTextAlign(Paint.Align.LEFT);

        emptyPaint.setColor(Color.parseColor("#8A888888"));
        emptyPaint.setTextSize(13 * density);
        emptyPaint.setTextAlign(Paint.Align.CENTER);
    }

    /**
     * Задаёт цвет легенды/подписи "нет данных" — под текущую тему приложения
     * (тёмная/светлая). Без вызова используется нейтральный серый по умолчанию.
     */
    public void setTextColor(int color) {
        legendTextPaint.setColor(withAlpha(color, 0xDE));
        emptyPaint.setColor(withAlpha(color, 0x8A));
        invalidate();
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /**
     * @param labels  подписи секторов (например, названия статусов заказа)
     * @param values  значения (например, количество заказов в каждом статусе)
     * @param colors  цвета секторов в том же порядке; если null или короче values — используется встроенная палитра
     */
    public void setData(List<String> labels, List<Float> values, List<Integer> colors) {
        this.labels = labels != null ? labels : new ArrayList<>();
        this.values = values != null ? values : new ArrayList<>();
        this.colors = new ArrayList<>();
        for (int i = 0; i < this.values.size(); i++) {
            if (colors != null && i < colors.size() && colors.get(i) != null) {
                this.colors.add(colors.get(i));
            } else {
                this.colors.add(FALLBACK_PALETTE[i % FALLBACK_PALETTE.length]);
            }
        }
        invalidate();
    }

    /** Текст, показываемый вместо графика, если данных нет. */
    public void setEmptyMessage(String message) {
        this.emptyMessage = message;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float density = getResources().getDisplayMetrics().density;
        float width = getWidth();
        float height = getHeight();
        if (width <= 0 || height <= 0) return;

        float total = 0f;
        for (Float v : values) {
            if (v != null) total += v;
        }

        if (values.isEmpty() || total <= 0f) {
            if (!emptyMessage.isEmpty()) {
                canvas.drawText(emptyMessage, width / 2f, height / 2f, emptyPaint);
            }
            return;
        }

        float padding = 8 * density;
        float pieDiameter = Math.min(height - padding * 2, width * 0.42f);
        float pieLeft = padding;
        float pieTop = (height - pieDiameter) / 2f;
        pieRect.set(pieLeft, pieTop, pieLeft + pieDiameter, pieTop + pieDiameter);

        float startAngle = -90f;
        for (int i = 0; i < values.size(); i++) {
            Float rawValue = values.get(i);
            float value = rawValue != null ? rawValue : 0f;
            float sweep = 360f * (value / total);
            slicePaint.setColor(colors.get(i));
            canvas.drawArc(pieRect, startAngle, sweep, true, slicePaint);
            startAngle += sweep;
        }

        // Легенда справа от диаграммы
        float legendLeft = pieLeft + pieDiameter + 16 * density;
        float swatchSize = 12 * density;
        float rowHeight = Math.min(24 * density, (height - padding * 2) / Math.max(1, values.size()));
        float legendTop = (height - rowHeight * values.size()) / 2f;

        for (int i = 0; i < values.size(); i++) {
            float rowCenterY = legendTop + rowHeight * i + rowHeight / 2f;

            slicePaint.setColor(colors.get(i));
            canvas.drawRect(legendLeft, rowCenterY - swatchSize / 2f,
                    legendLeft + swatchSize, rowCenterY + swatchSize / 2f, slicePaint);

            String label = i < labels.size() && labels.get(i) != null ? labels.get(i) : "";
            Float rawValue = values.get(i);
            float value = rawValue != null ? rawValue : 0f;
            String text = label + " (" + formatValue(value) + ")";

            canvas.drawText(text, legendLeft + swatchSize + 6 * density,
                    rowCenterY + legendTextPaint.getTextSize() / 3f, legendTextPaint);
        }
    }

    private String formatValue(float value) {
        if (value == Math.floor(value)) {
            return String.format(java.util.Locale.getDefault(), "%.0f", value);
        }
        return String.format(java.util.Locale.getDefault(), "%.1f", value);
    }
}
