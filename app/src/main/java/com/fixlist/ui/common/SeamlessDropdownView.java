package com.fixlist.ui.common;

import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.text.InputType;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewParent;
import android.widget.ListAdapter;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatAutoCompleteTextView;
import androidx.core.content.ContextCompat;

import com.fixlist.R;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * Переиспользуемое поле цельного выпадающего списка (Exposed Dropdown Menu),
 * наследник AppCompatAutoCompleteTextView (НЕ MaterialAutoCompleteTextView).
 *
 * Особенности:
 * - динамически подстраивается под светлую/тёмную тему (?attr/colorSurface, @color/orange / ?attr/colorOutline);
 * - при открытии обнуляет нижние скругления у TextInputLayout, рисует попап без верхней грани,
 *   выравнивает попап по ширине TextInputLayout и сдвигает вверх на (толщина обводки + 1 px);
 * - при закрытии возвращает скругления обратно, не затирая внутренний OnDismissListener
 *   от TextInputLayout (чтобы стрелка выпадающего списка продолжала переворачиваться).
 */
public class SeamlessDropdownView extends AppCompatAutoCompleteTextView {

    @Nullable
    private TextInputLayout attachedInputLayout;
    @Nullable
    private SeamlessPopupDrawable popupDrawable;

    // Основной слушатель закрытия (обычно его устанавливает TextInputLayout для переворота стрелки).
    @Nullable
    private OnDismissListener primaryDismissListener;
    // Дополнительные внешние слушатели, которые не конфликтуют с TextInputLayout.
    private final List<OnDismissListener> extraDismissListeners = new ArrayList<>();
    private boolean dismissDispatcherInstalled = false;

    private boolean cornersFlattened = false;
    private float savedBottomStartRadius = 0f;
    private float savedBottomEndRadius = 0f;

    private boolean useAccentStroke = true;
    @Nullable
    private Integer customStrokeColor = null;

    public SeamlessDropdownView(@NonNull Context context) {
        super(context);
        init();
    }

    public SeamlessDropdownView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SeamlessDropdownView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        applyDropdownDefaults();
        setThreshold(1);
        ensureDismissDispatcherInstalled();
        refreshThemeAppearance();
    }

    /**
     * Выставляет безопасные параметры нередактируемого выпадающего списка:
     * отключает сохранение состояния текста, ввод с клавиатуры, курсор и долгое нажатие.
     */
    public void applyDropdownDefaults() {
        setSaveEnabled(false);
        setInputType(InputType.TYPE_NULL);
        setCursorVisible(false);
        setLongClickable(false);
        setKeyListener(null);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            setShowSoftInputOnFocus(false);
        }
    }

    /** Привязывает родительский TextInputLayout для синхронизации рамки и геометрии попапа. */
    public void attachTextInputLayout(@Nullable TextInputLayout textInputLayout) {
        if (cornersFlattened && this.attachedInputLayout != null && this.attachedInputLayout != textInputLayout) {
            restoreInputLayoutCorners();
        }
        this.attachedInputLayout = textInputLayout;
    }

    /**
     * Управляет цветом обводки попапа: true — акцентный @color/orange (по умолчанию),
     * false — контур из текущей темы (?attr/colorOutline).
     */
    public void setUseAccentStroke(boolean useAccentStroke) {
        this.useAccentStroke = useAccentStroke;
        this.customStrokeColor = null;
    }

    /** Задаёт явный цвет обводки попапа (перекрывает настройку по умолчанию). */
    public void setPopupStrokeColor(@ColorInt int strokeColor) {
        this.customStrokeColor = strokeColor;
    }

    /** Сбрасывает явный цвет обводки обратно к динамическому выбору из темы/@color/orange. */
    public void clearCustomPopupStrokeColor() {
        this.customStrokeColor = null;
    }

    /**
     * Переопределяем установку OnDismissListener так, чтобы не затирать внутренний
     * слушатель TextInputLayout и при этом гарантированно восстанавливать нижние скругления.
     */
    @Override
    public void setOnDismissListener(@Nullable OnDismissListener dismissListener) {
        ensureDismissDispatcherInstalled();
        this.primaryDismissListener = dismissListener;
    }

    /** Добавляет дополнительный слушатель закрытия попапа, не затирая слушатель TextInputLayout. */
    public void addOnDismissListener(@NonNull OnDismissListener listener) {
        ensureDismissDispatcherInstalled();
        if (!extraDismissListeners.contains(listener)) {
            extraDismissListeners.add(listener);
        }
    }

    /** Удаляет ранее добавленный дополнительный слушатель закрытия попапа. */
    public void removeOnDismissListener(@NonNull OnDismissListener listener) {
        extraDismissListeners.remove(listener);
    }

    private void ensureDismissDispatcherInstalled() {
        if (dismissDispatcherInstalled) {
            return;
        }
        dismissDispatcherInstalled = true;
        super.setOnDismissListener(() -> {
            restoreInputLayoutCorners();
            if (primaryDismissListener != null) {
                primaryDismissListener.onDismiss();
            }
            if (!extraDismissListeners.isEmpty()) {
                for (OnDismissListener listener : new ArrayList<>(extraDismissListeners)) {
                    listener.onDismiss();
                }
            }
        });
    }

    @Override
    public boolean enoughToFilter() {
        // Раскрываем список всегда, даже если поле пустое или короткое.
        return true;
    }

    @Override
    protected void replaceText(CharSequence text) {
        // Меняем текст без запуска фильтрации адаптера.
        setText(text, false);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refreshThemeAppearance();
    }

    @Override
    protected void onDetachedFromWindow() {
        restoreInputLayoutCorners();
        super.onDetachedFromWindow();
    }

    /** Обновляет цвет текста под текущую светлую/тёмную тему. */
    public void refreshThemeAppearance() {
        int onSurface = resolveThemeColor(
                com.google.android.material.R.attr.colorOnSurface,
                ContextCompat.getColor(getContext(), R.color.on_surface)
        );
        setTextColor(onSurface);
    }

    @Override
    public void showDropDown() {
        ListAdapter adapter = getAdapter();
        if (adapter == null || adapter.getCount() == 0) {
            return;
        }

        ensureDismissDispatcherInstalled();
        TextInputLayout inputLayout = findTextInputLayout();

        int surfaceColor = resolveThemeColor(
                com.google.android.material.R.attr.colorSurface,
                ContextCompat.getColor(getContext(), R.color.surface_card)
        );
        int strokeColor = resolvePopupStrokeColor();

        int strokeWidthPx = resolveStrokeWidthPx(inputLayout);
        float bottomStartRadius;
        float bottomEndRadius;

        if (inputLayout != null) {
            if (!cornersFlattened) {
                savedBottomStartRadius = inputLayout.getBoxCornerRadiusBottomStart();
                savedBottomEndRadius = inputLayout.getBoxCornerRadiusBottomEnd();
            }
            bottomStartRadius = savedBottomStartRadius;
            bottomEndRadius = savedBottomEndRadius;

            // Если радиусы не заданы явно, берём аккуратное значение по умолчанию (4dp).
            if (bottomStartRadius <= 0f && bottomEndRadius <= 0f) {
                float fallbackRadius = dpToPx(4f);
                bottomStartRadius = fallbackRadius;
                bottomEndRadius = fallbackRadius;
            }

            // Выравниваем ширину и горизонтальную позицию попапа строго по TextInputLayout.
            int layoutWidth = inputLayout.getWidth();
            if (layoutWidth > 0) {
                setDropDownWidth(layoutWidth);
            }
            setDropDownHorizontalOffset(computeHorizontalOffsetTo(inputLayout));
            // Сдвигаем попап вверх на толщину нижней линии обводки + 1 px для бесшовного стыка.
            setDropDownVerticalOffset(-(strokeWidthPx + 1));

            // Временно обнуляем нижние скругления рамки TextInputLayout.
            inputLayout.setBoxCornerRadii(
                    inputLayout.getBoxCornerRadiusTopStart(),
                    inputLayout.getBoxCornerRadiusTopEnd(),
                    0f,
                    0f
            );
            cornersFlattened = true;
        } else {
            float fallbackRadius = dpToPx(4f);
            bottomStartRadius = fallbackRadius;
            bottomEndRadius = fallbackRadius;
            setDropDownVerticalOffset(-(strokeWidthPx + 1));
        }

        if (popupDrawable == null) {
            popupDrawable = new SeamlessPopupDrawable(
                    surfaceColor,
                    strokeColor,
                    strokeWidthPx,
                    bottomStartRadius,
                    bottomEndRadius
            );
        } else {
            popupDrawable.updateStyle(
                    surfaceColor,
                    strokeColor,
                    strokeWidthPx,
                    bottomStartRadius,
                    bottomEndRadius
            );
        }
        setDropDownBackgroundDrawable(popupDrawable);

        super.showDropDown();

        // Если попап по какой-то причине не открылся, сразу возвращаем нижние скругления.
        if (!isPopupShowing()) {
            restoreInputLayoutCorners();
        }
    }

    /** Возвращает исходные нижние скругления у TextInputLayout после закрытия попапа. */
    private void restoreInputLayoutCorners() {
        if (!cornersFlattened) {
            return;
        }
        cornersFlattened = false;
        TextInputLayout inputLayout = findTextInputLayout();
        if (inputLayout != null) {
            inputLayout.setBoxCornerRadii(
                    inputLayout.getBoxCornerRadiusTopStart(),
                    inputLayout.getBoxCornerRadiusTopEnd(),
                    savedBottomStartRadius,
                    savedBottomEndRadius
            );
        }
    }

    @Nullable
    private TextInputLayout findTextInputLayout() {
        if (attachedInputLayout != null) {
            return attachedInputLayout;
        }
        ViewParent parent = getParent();
        while (parent instanceof View) {
            if (parent instanceof TextInputLayout) {
                return (TextInputLayout) parent;
            }
            parent = parent.getParent();
        }
        return null;
    }

    private int resolveStrokeWidthPx(@Nullable TextInputLayout inputLayout) {
        int strokePx = 0;
        if (inputLayout != null) {
            strokePx = isFocused()
                    ? inputLayout.getBoxStrokeWidthFocused()
                    : inputLayout.getBoxStrokeWidth();
            if (strokePx <= 0) {
                strokePx = inputLayout.getBoxStrokeWidth();
            }
        }
        if (strokePx <= 0) {
            strokePx = Math.max(1, Math.round(dpToPx(1f)));
        }
        return strokePx;
    }

    @ColorInt
    private int resolvePopupStrokeColor() {
        if (customStrokeColor != null) {
            return customStrokeColor;
        }
        if (useAccentStroke) {
            return ContextCompat.getColor(getContext(), R.color.orange);
        }
        return resolveThemeColor(
                com.google.android.material.R.attr.colorOutline,
                ContextCompat.getColor(getContext(), R.color.orange)
        );
    }

    private int computeHorizontalOffsetTo(@NonNull TextInputLayout inputLayout) {
        int offset = 0;
        boolean isRtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        View current = this;
        while (current != null && current != inputLayout) {
            ViewParent parent = current.getParent();
            if (!(parent instanceof View)) {
                return 0;
            }
            View parentView = (View) parent;
            if (isRtl) {
                offset -= (parentView.getWidth() - current.getRight());
            } else {
                offset -= current.getLeft();
            }
            current = parentView;
        }
        return current == inputLayout ? offset : 0;
    }

    @ColorInt
    private int resolveThemeColor(@AttrRes int attrRes, @ColorInt int fallbackColor) {
        TypedValue typedValue = new TypedValue();
        Context context = getContext();
        if (context != null && context.getTheme().resolveAttribute(attrRes, typedValue, true)) {
            if (typedValue.resourceId != 0) {
                return ContextCompat.getColor(context, typedValue.resourceId);
            }
            if (typedValue.type >= TypedValue.TYPE_FIRST_COLOR_INT
                    && typedValue.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                return typedValue.data;
            }
        }
        return fallbackColor != 0 ? fallbackColor : Color.WHITE;
    }

    private float dpToPx(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }
}
