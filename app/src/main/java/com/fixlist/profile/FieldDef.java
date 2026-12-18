package com.fixlist.profile;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Описание одного поля карточки заказа.
 * Ключ поля постоянен: он не зависит от языка и переименования, по нему значение хранится
 * в Order.customFields. У полей пресета (builtin) ключи заданы в коде, у полей владельца
 * имеют вид «u_» + случайные символы.
 */
public final class FieldDef {

    private static final Pattern CUSTOM_KEY = Pattern.compile("u_[a-z0-9]{1,16}");
    private static final Pattern OPTION_ID = Pattern.compile("o_[a-z0-9]{1,16}");

    /** Вариант для поля типа «выбор из списка». Идентификатор постоянен. */
    public static final class Option {
        public final String id;
        public String ru;
        public String en;

        public Option(String id, String ru, String en) {
            this.id = id;
            this.ru = ru != null ? ru : "";
            this.en = en != null ? en : "";
        }

        /** Подпись на нужном языке. Если она пуста, показывается подпись на другом языке. */
        public String label(String lang) {
            String own = "en".equals(lang) ? en : ru;
            String other = "en".equals(lang) ? ru : en;
            if (!own.isEmpty()) return own;
            if (!other.isEmpty()) return other;
            return id;
        }
    }

    public final String key;
    public final boolean builtin;
    /** Ресурс подписи по умолчанию для поля пресета; 0 у полей владельца. */
    public final int labelResId;
    public final LegacySource legacySource;
    /** Метка поля в старой склеенной строке на русском и английском; null = в строке только значение. */
    public final String legacyKeyRu;
    public final String legacyKeyEn;

    public FieldType type;
    public boolean multiline;
    public boolean visible = true;
    public boolean required;
    public int order;
    /** Подпись поля владельца или переименование поля пресета; пустая строка = не задана. */
    public String labelRu = "";
    public String labelEn = "";
    public final List<Option> options = new ArrayList<>();

    private FieldDef(String key, boolean builtin, int labelResId, FieldType type, boolean multiline,
                     boolean required, LegacySource legacySource, String legacyKeyRu, String legacyKeyEn) {
        this.key = key;
        this.builtin = builtin;
        this.labelResId = labelResId;
        this.type = type;
        this.multiline = multiline;
        this.required = required;
        this.legacySource = legacySource;
        this.legacyKeyRu = legacyKeyRu;
        this.legacyKeyEn = legacyKeyEn;
    }

    /** Поле пресета. Тип, многострочность и устаревшие метки задаются кодом и не хранятся в профиле. */
    public static FieldDef builtin(String key, int labelResId, FieldType type, boolean multiline,
                                   boolean required, LegacySource legacySource,
                                   String legacyKeyRu, String legacyKeyEn) {
        return new FieldDef(key, true, labelResId, type, multiline, required,
                legacySource, legacyKeyRu, legacyKeyEn);
    }

    /** Поле владельца. */
    public static FieldDef custom(String key, FieldType type, String labelRu, String labelEn) {
        FieldDef f = new FieldDef(key, false, 0, type, false, false, LegacySource.NONE, null, null);
        f.labelRu = labelRu != null ? labelRu.trim() : "";
        f.labelEn = labelEn != null ? labelEn.trim() : "";
        return f;
    }

    /**
     * Убирает завершающую звёздочку обязательности вместе с пробелами. В некоторых строковых
     * ресурсах («Устройство *») она зашита в текст, а в форме её нужно ставить по флагу required.
     */
    public static String stripRequiredMark(String label) {
        if (label == null) return "";
        return label.replaceAll("\\s*\\*\\s*$", "");
    }

    public static boolean isValidCustomKey(String key) {
        return key != null && CUSTOM_KEY.matcher(key).matches();
    }

    public static boolean isValidOptionId(String id) {
        return id != null && OPTION_ID.matcher(id).matches();
    }

    /** Новый случайный ключ поля владельца. */
    public static String newCustomKey() {
        return "u_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    /** Новый случайный идентификатор варианта. */
    public static String newOptionId() {
        return "o_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    /**
     * Подпись, заданная владельцем, на нужном языке; если на этом языке пусто, берётся другой язык.
     * Пустая строка означает, что подписи нет и для поля пресета нужно взять ресурс labelResId.
     */
    public String label(String lang) {
        String own = "en".equals(lang) ? labelEn : labelRu;
        String other = "en".equals(lang) ? labelRu : labelEn;
        if (!own.isEmpty()) return own;
        return other;
    }

    public Option findOption(String id) {
        if (id == null) return null;
        for (Option o : options) {
            if (o.id.equals(id)) return o;
        }
        return null;
    }

    public Option addOption(String ru, String en) {
        Option o = new Option(newOptionId(), ru, en);
        options.add(o);
        return o;
    }

    /** Независимая копия: правки копии не затрагивают оригинал. */
    public FieldDef copy() {
        FieldDef c = new FieldDef(key, builtin, labelResId, type, multiline, required,
                legacySource, legacyKeyRu, legacyKeyEn);
        c.visible = visible;
        c.order = order;
        c.labelRu = labelRu;
        c.labelEn = labelEn;
        for (Option o : options) c.options.add(new Option(o.id, o.ru, o.en));
        return c;
    }
}
