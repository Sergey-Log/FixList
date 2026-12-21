package com.fixlist.ui.common;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Фон раскрытого попапа выпадающего списка без верхней грани:
 * заливка цветом поверхности из текущей темы и П-образная обводка
 * слева, снизу (со скруглением углов) и справа для бесшовного стыка с TextInputLayout.
 */
public class SeamlessPopupDrawable extends Drawable {

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path fillPath = new Path();
    private final Path strokePath = new Path();
    private final RectF fillRect = new RectF();
    private final RectF arcRect = new RectF();
    private final float[] fillRadii = new float[8];

    private float strokeWidthPx;
    private float bottomLeftRadiusPx;
    private float bottomRightRadiusPx;

    public SeamlessPopupDrawable(@ColorInt int fillColor,
                                 @ColorInt int strokeColor,
                                 float strokeWidthPx,
                                 float bottomLeftRadiusPx,
                                 float bottomRightRadiusPx) {
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(fillColor);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.BUTT);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setColor(strokeColor);

        this.strokeWidthPx = Math.max(0f, strokeWidthPx);
        this.strokePaint.setStrokeWidth(this.strokeWidthPx);
        this.bottomLeftRadiusPx = Math.max(0f, bottomLeftRadiusPx);
        this.bottomRightRadiusPx = Math.max(0f, bottomRightRadiusPx);
    }

    /** Обновляет цвета, толщину обводки и нижние радиусы скругления без пересоздания Drawable. */
    public void updateStyle(@ColorInt int fillColor,
                            @ColorInt int strokeColor,
                            float strokeWidthPx,
                            float bottomLeftRadiusPx,
                            float bottomRightRadiusPx) {
        fillPaint.setColor(fillColor);
        strokePaint.setColor(strokeColor);
        this.strokeWidthPx = Math.max(0f, strokeWidthPx);
        strokePaint.setStrokeWidth(this.strokeWidthPx);
        this.bottomLeftRadiusPx = Math.max(0f, bottomLeftRadiusPx);
        this.bottomRightRadiusPx = Math.max(0f, bottomRightRadiusPx);
        rebuildPaths(getBounds());
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        rebuildPaths(bounds);
    }

    private void rebuildPaths(@NonNull Rect bounds) {
        fillPath.reset();
        strokePath.reset();

        int width = bounds.width();
        int height = bounds.height();
        if (width <= 0 || height <= 0) {
            return;
        }

        float halfStroke = strokeWidthPx / 2f;
        float left = bounds.left + halfStroke;
        float top = bounds.top;
        float right = bounds.right - halfStroke;
        float bottom = bounds.bottom - halfStroke;

        if (right <= left || bottom <= top) {
            return;
        }

        float maxRadiusX = (right - left) / 2f;
        float maxRadiusY = bottom - top;
        float maxRadius = Math.min(maxRadiusX, maxRadiusY);
        float rBL = Math.max(0f, Math.min(bottomLeftRadiusPx, maxRadius));
        float rBR = Math.max(0f, Math.min(bottomRightRadiusPx, maxRadius));

        // Заливка начинается строго от верхней границы (y = bounds.top),
        // чтобы перекрыть нижнюю линию рамки TextInputLayout при сдвиге вверх.
        fillRect.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
        fillRadii[0] = 0f;
        fillRadii[1] = 0f;
        fillRadii[2] = 0f;
        fillRadii[3] = 0f;
        fillRadii[4] = rBR;
        fillRadii[5] = rBR;
        fillRadii[6] = rBL;
        fillRadii[7] = rBL;
        fillPath.addRoundRect(fillRect, fillRadii, Path.Direction.CW);

        // Обводка без верхней грани: левая вертикаль -> нижний левый угол -> низ -> нижний правый угол -> правая вертикаль.
        strokePath.moveTo(left, top);
        strokePath.lineTo(left, bottom - rBL);
        if (rBL > 0f) {
            arcRect.set(left, bottom - 2f * rBL, left + 2f * rBL, bottom);
            strokePath.arcTo(arcRect, 180f, -90f, false);
        }
        strokePath.lineTo(right - rBR, bottom);
        if (rBR > 0f) {
            arcRect.set(right - 2f * rBR, bottom - 2f * rBR, right, bottom);
            strokePath.arcTo(arcRect, 90f, -90f, false);
        }
        strokePath.lineTo(right, top);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (fillPath.isEmpty()) {
            rebuildPaths(getBounds());
        }
        canvas.drawPath(fillPath, fillPaint);
        if (strokeWidthPx > 0f && !strokePath.isEmpty()) {
            canvas.drawPath(strokePath, strokePaint);
        }
    }

    @Override
    public boolean getPadding(@NonNull Rect padding) {
        // Отступы слева, снизу и справа не дают элементам списка перекрывать обводку,
        // а верхний отступ 0 сохраняет бесшовный стык с полем ввода.
        int pad = Math.max(1, (int) Math.ceil(strokeWidthPx));
        padding.set(pad, 0, pad, pad);
        return true;
    }

    @Override
    public void setAlpha(int alpha) {
        fillPaint.setAlpha(alpha);
        strokePaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        fillPaint.setColorFilter(colorFilter);
        strokePaint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
