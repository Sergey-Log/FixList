package com.fixlist.utils;

import android.content.Context;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import com.fixlist.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Общая логика динамических строк "дополнительный номер телефона" —
 * используется и в форме клиента (ClientsFragment), и в форме заказа
 * (OrdersFragment), чтобы не дублировать код и не чинить баг в двух местах.
 */
public final class ClientFormHelper {

    private ClientFormHelper() {}

    /** Добавляет в container новую строку "номер + кнопка удаления". */
    public static void addExtraPhoneRow(Context context, LinearLayout container, String initialValue) {
        int pad = (int) (4 * context.getResources().getDisplayMetrics().density);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, pad, 0, pad);
        row.setTag("extra_phone_row");

        EditText editExtraPhone = new EditText(context);
        editExtraPhone.setHint(R.string.client_hint_extra_phone);
        editExtraPhone.setInputType(InputType.TYPE_CLASS_PHONE);
        editExtraPhone.setText(initialValue);
        PhoneNumberFormatter.attach(editExtraPhone);
        LinearLayout.LayoutParams editParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        editExtraPhone.setLayoutParams(editParams);
        editExtraPhone.setTag("extra_phone_edit");
        row.addView(editExtraPhone);

        ImageButton btnRemove = new ImageButton(context);
        btnRemove.setImageResource(android.R.drawable.ic_menu_delete);
        btnRemove.setBackground(null);
        btnRemove.setOnClickListener(v -> container.removeView(row));
        row.addView(btnRemove);

        container.addView(row);
    }

    /** Собирает список дополнительных номеров из динамически добавленных строк. */
    public static List<String> collectExtraPhones(LinearLayout container) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < container.getChildCount(); i++) {
            android.view.View row = container.getChildAt(i);
            EditText edit = row.findViewWithTag("extra_phone_edit");
            if (edit == null) continue;
            String value = PhoneNumberFormatter.stripSpaces(edit.getText() != null ? edit.getText().toString().trim() : "");
            if (!value.isEmpty()) result.add(value);
        }
        return result;
    }
}
