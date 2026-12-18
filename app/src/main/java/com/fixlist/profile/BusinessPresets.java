package com.fixlist.profile;

import com.fixlist.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Пресеты предметных областей: набор встроенных полей карточки заказа.
 * Названия встроенных полей берутся из строковых ресурсов (русский и английский).
 * Поля, их порядок и обязательность повторяют прежние формы заказа, чтобы старые заказы
 * продолжали читаться, а список заказов и поиск работали как раньше.
 */
public final class BusinessPresets {

    private BusinessPresets() {}

    /** Свежие описания встроенных полей пресета в порядке показа. Неизвестный ключ = ремонт. */
    public static List<FieldDef> builtinFields(String presetKey) {
        List<FieldDef> list = new ArrayList<>();
        if (BusinessTypes.AUTO_SERVICE.equals(presetKey)) {
            list.add(FieldDef.builtin("model", R.string.order_auto_model, FieldType.TEXT, false, false,
                    LegacySource.DEVICE, "Марка:", "Model:"));
            list.add(FieldDef.builtin("vin", R.string.order_auto_vin, FieldType.TEXT, false, false,
                    LegacySource.DEVICE, "VIN:", "VIN:"));
            list.add(FieldDef.builtin("plate", R.string.order_auto_plate, FieldType.TEXT, false, false,
                    LegacySource.DEVICE, "Гос.номер:", "Plate:"));
            // Пробег: число (в старой форме поле принимало только цифры).
            list.add(FieldDef.builtin("mileage", R.string.order_auto_mileage, FieldType.NUMBER, false, false,
                    LegacySource.DEVICE, "Пробег:", "Mileage:"));
            list.add(FieldDef.builtin("work_type", R.string.order_auto_work_type, FieldType.TEXT, true, false,
                    LegacySource.PROBLEM, null, null));
        } else {
            list.add(FieldDef.builtin("device", R.string.order_device, FieldType.TEXT, false, true,
                    LegacySource.DEVICE, null, null));
            list.add(FieldDef.builtin("problem", R.string.order_problem, FieldType.TEXT, true, false,
                    LegacySource.PROBLEM, null, null));
        }
        for (int i = 0; i < list.size(); i++) list.get(i).order = i;
        return list;
    }

    /** Профиль пресета без правок владельца. */
    public static BusinessProfile createDefault(String presetKey) {
        String key = BusinessTypes.normalize(presetKey);
        return new BusinessProfile(key, builtinFields(key));
    }
}
