package com.fixlist.profile;

import com.fixlist.R;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Реестр встроенных пресетов бизнеса: метаданные, встроенные поля карточки заказа и термины.
 * <p>
 * Чтобы добавить новый готовый пресет позже, достаточно зарегистрировать его в {@link #REGISTRY}
 * (и добавить ключ в {@link BusinessTypes}).
 * Поля и их обязательность для существующих пресетов повторяют прежние формы заказа, чтобы старые
 * заказы продолжали читаться, а список заказов и поиск работали как раньше.
 * Пользовательские профили ({@code c_...}) не имеют жёстких встроенных полей.
 */
public final class BusinessPresets {

    private interface FieldsFactory {
        List<FieldDef> create();
    }

    private interface TermsFactory {
        Map<String, String[]> create();
    }

    /** Описание одного встроенного пресета бизнеса. */
    public static final class PresetInfo {
        public final String key;
        public final String nameRu;
        public final String nameEn;
        public final String emoji;
        public final boolean useStock;
        private final FieldsFactory fieldsFactory;
        private final TermsFactory termsFactory;

        PresetInfo(String key, String nameRu, String nameEn, String emoji, boolean useStock,
                   FieldsFactory fieldsFactory, TermsFactory termsFactory) {
            this.key = key;
            this.nameRu = nameRu;
            this.nameEn = nameEn;
            this.emoji = emoji;
            this.useStock = useStock;
            this.fieldsFactory = fieldsFactory;
            this.termsFactory = termsFactory;
        }

        /** Свежий список встроенных полей пресета с проставленным порядком 0..n-1. */
        public List<FieldDef> createFields() {
            List<FieldDef> list = fieldsFactory.create();
            for (int i = 0; i < list.size(); i++) list.get(i).order = i;
            return list;
        }

        /** Названия разделов и ролей по умолчанию для этого пресета. */
        public Map<String, String[]> createTerms() {
            return termsFactory.create();
        }
    }

    private static final List<PresetInfo> REGISTRY;
    private static final Map<String, PresetInfo> BY_KEY;
    private static final Map<String, String[]> BUILTIN_FIELD_LABELS;

    static {
        List<PresetInfo> list = new ArrayList<>();
        list.add(new PresetInfo(
                BusinessTypes.MOBILE_REPAIR,
                "Ремонт техники",
                "Device repair",
                "🔧",
                true,
                new FieldsFactory() {
                    @Override public List<FieldDef> create() {
                        List<FieldDef> fields = new ArrayList<>();
                        fields.add(FieldDef.builtin("device", R.string.order_device, FieldType.TEXT,
                                false, true, LegacySource.DEVICE, null, null));
                        fields.add(FieldDef.builtin("problem", R.string.order_problem, FieldType.TEXT,
                                true, false, LegacySource.PROBLEM, null, null));
                        return fields;
                    }
                },
                new TermsFactory() {
                    @Override public Map<String, String[]> create() {
                        return new LinkedHashMap<>();
                    }
                }
        ));
        list.add(new PresetInfo(
                BusinessTypes.AUTO_SERVICE,
                "Автосервис",
                "Auto service",
                "🚗",
                true,
                new FieldsFactory() {
                    @Override public List<FieldDef> create() {
                        List<FieldDef> fields = new ArrayList<>();
                        fields.add(FieldDef.builtin("model", R.string.order_auto_model, FieldType.TEXT,
                                false, false, LegacySource.DEVICE, "Марка:", "Model:"));
                        fields.add(FieldDef.builtin("vin", R.string.order_auto_vin, FieldType.TEXT,
                                false, false, LegacySource.DEVICE, "VIN:", "VIN:"));
                        fields.add(FieldDef.builtin("plate", R.string.order_auto_plate, FieldType.TEXT,
                                false, false, LegacySource.DEVICE, "Гос.номер:", "Plate:"));
                        // Пробег: число (в старой форме поле принимало только цифры).
                        fields.add(FieldDef.builtin("mileage", R.string.order_auto_mileage, FieldType.NUMBER,
                                false, false, LegacySource.DEVICE, "Пробег:", "Mileage:"));
                        fields.add(FieldDef.builtin("work_type", R.string.order_auto_work_type, FieldType.TEXT,
                                true, false, LegacySource.PROBLEM, null, null));
                        return fields;
                    }
                },
                new TermsFactory() {
                    @Override public Map<String, String[]> create() {
                        Map<String, String[]> map = new LinkedHashMap<>();
                        map.put(Terms.ORDERS, new String[] { "Заказ-наряды", "Work orders" });
                        map.put(Terms.RECEIVED_BY, new String[] { "Приёмщик", "Service advisor" });
                        map.put(Terms.COMPLETED_BY, new String[] { "Мастер", "Mechanic" });
                        return map;
                    }
                }
        ));
        REGISTRY = Collections.unmodifiableList(list);

        Map<String, PresetInfo> byKey = new LinkedHashMap<>();
        for (PresetInfo info : REGISTRY) byKey.put(info.key, info);
        BY_KEY = Collections.unmodifiableMap(byKey);

        // Текстовые подписи встроенных полей на двух языках (используются при дублировании пресета без Context).
        Map<String, String[]> labels = new LinkedHashMap<>();
        labels.put("device", new String[] { "Устройство", "Device" });
        labels.put("problem", new String[] { "Описание проблемы", "Problem description" });
        labels.put("model", new String[] { "Марка / модель", "Make / model" });
        labels.put("vin", new String[] { "VIN", "VIN" });
        labels.put("plate", new String[] { "Гос.номер", "License plate" });
        labels.put("mileage", new String[] { "Пробег", "Mileage" });
        labels.put("work_type", new String[] { "Вид работ", "Work type" });
        BUILTIN_FIELD_LABELS = Collections.unmodifiableMap(labels);
    }

    private BusinessPresets() {}

    /** Список всех встроенных пресетов в порядке показа. */
    public static List<PresetInfo> presets() {
        return REGISTRY;
    }

    /** Описание встроенного пресета по ключу или null, если ключ не встроенный (например {@code c_...}). */
    public static PresetInfo findPreset(String presetKey) {
        return presetKey != null ? BY_KEY.get(presetKey) : null;
    }

    /**
     * Свежие описания встроенных полей пресета в порядке показа.
     * Для пользовательских профилей ({@code c_...}) и любых невстроенных ключей возвращает пустой список.
     */
    public static List<FieldDef> builtinFields(String presetKey) {
        PresetInfo info = findPreset(presetKey);
        return info != null ? info.createFields() : new ArrayList<>();
    }

    /** Названия разделов и ролей по умолчанию для встроенного пресета; для кастомных — пустая карта. */
    public static Map<String, String[]> defaultTerms(String presetKey) {
        PresetInfo info = findPreset(presetKey);
        return info != null ? info.createTerms() : new LinkedHashMap<>();
    }

    /** Русское название встроенного поля по умолчанию (для дублирования и fallback без Context). */
    public static String defaultFieldLabelRu(String fieldKey) {
        String[] pair = fieldKey != null ? BUILTIN_FIELD_LABELS.get(fieldKey) : null;
        return pair != null ? pair[0] : "";
    }

    /** Английское название встроенного поля по умолчанию (для дублирования и fallback без Context). */
    public static String defaultFieldLabelEn(String fieldKey) {
        String[] pair = fieldKey != null ? BUILTIN_FIELD_LABELS.get(fieldKey) : null;
        return pair != null ? pair[1] : "";
    }

    /**
     * Профиль по умолчанию без правок владельца:
     * для встроенного пресета — с его встроенными полями, метаданными и терминами;
     * для пользовательского ключа {@code c_...} — пустой кастомный профиль.
     */
    public static BusinessProfile createDefault(String presetKey) {
        String key = BusinessTypes.normalize(presetKey);
        if (BusinessTypes.isCustomId(key)) {
            return new BusinessProfile(key, true, new ArrayList<FieldDef>());
        }
        PresetInfo info = findPreset(key);
        if (info == null) info = findPreset(BusinessTypes.DEFAULT);
        BusinessProfile profile = new BusinessProfile(info.key, false, info.createFields());
        profile.nameRu = info.nameRu;
        profile.nameEn = info.nameEn;
        profile.emoji = info.emoji;
        profile.useStock = info.useStock;
        for (Map.Entry<String, String[]> e : info.createTerms().entrySet()) {
            profile.setTerm(e.getKey(), e.getValue()[0], e.getValue()[1]);
        }
        return profile;
    }
}
