package com.fixlist.ui.access;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.access.AccessPolicy;
import com.fixlist.access.EmployeePins;
import com.fixlist.access.OwnerPinStore;
import com.fixlist.access.Permission;
import com.fixlist.access.PermissionTemplate;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.Employee;
import com.fixlist.profile.ProfileStore;
import com.fixlist.sync.OrgManager;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Доступ сотрудника: может ли входить в приложение, какие права ему выданы (как права администраторов
 * в Telegram: владелец ставит галочки из перечня или применяет быстрый набор) и его PIN.
 * Открывается только у владельца. Изменения сохраняются кнопкой «Сохранить».
 */
public final class EmployeeAccessDialog {

    private EmployeeAccessDialog() {}

    public static void show(final Activity activity, final int employeeId, @Nullable final Runnable onSaved) {
        if (!AccessManager.isOwner()) {
            Toast.makeText(activity, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
            return;
        }
        final Context app = activity.getApplicationContext();
        new Thread(() -> {
            final Employee employee = AppDatabase.getInstance(app).employeeDao().getByIdSync(employeeId);
            activity.runOnUiThread(() -> {
                if (employee == null || activity.isFinishing() || activity.isDestroyed()) return;
                open(activity, employee, onSaved);
            });
        }).start();
    }

    private static void open(final Activity activity, final Employee employee, @Nullable final Runnable onSaved) {
        final SharedPreferences prefs = activity.getSharedPreferences(ProfileStore.PREFS_NAME, Context.MODE_PRIVATE);

        // Первый раз доступ выдаётся с правами по умолчанию (заказы и клиенты), чтобы не показывать пустой набор.
        final int[] mask = { Permission.normalize(employee.getPermissions()) };
        if (mask[0] == 0 && !employee.isAppAccess()) mask[0] = PermissionTemplate.defaultForNewAccess();
        final boolean[] allow = { employee.isAppAccess() };
        final boolean[] updating = { false };

        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_employee_access, null);
        final CheckBox checkAllow = view.findViewById(R.id.check_access_allow);
        final LinearLayout container = view.findViewById(R.id.container_permissions);
        final TextView pinState = view.findViewById(R.id.text_employee_pin_state);

        // Права: по галочке на каждое. Правка включает просмотр, а без просмотра правка отключается.
        final Map<Permission, CheckBox> boxes = new LinkedHashMap<>();
        final int indent = (int) (24 * activity.getResources().getDisplayMetrics().density);
        for (final Permission p : Permission.values()) {
            CheckBox box = new CheckBox(activity);
            box.setText(PermissionLabels.resId(p));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (p.requires() != null) lp.leftMargin = indent;
            container.addView(box, lp);
            boxes.put(p, box);
        }
        final Runnable refreshBoxes = () -> {
            updating[0] = true;
            for (Map.Entry<Permission, CheckBox> e : boxes.entrySet()) {
                e.getValue().setChecked(Permission.has(mask[0], e.getKey()));
            }
            updating[0] = false;
        };
        for (final Map.Entry<Permission, CheckBox> e : boxes.entrySet()) {
            e.getValue().setOnCheckedChangeListener((button, checked) -> {
                if (updating[0]) return;
                mask[0] = checked ? Permission.grant(mask[0], e.getKey()) : Permission.revoke(mask[0], e.getKey());
                refreshBoxes.run();
            });
        }
        refreshBoxes.run();

        // Быстрые наборы
        bindTemplate(view, R.id.btn_template_receiver, PermissionTemplate.RECEIVER, mask, refreshBoxes);
        bindTemplate(view, R.id.btn_template_executor, PermissionTemplate.EXECUTOR, mask, refreshBoxes);
        bindTemplate(view, R.id.btn_template_manager, PermissionTemplate.MANAGER, mask, refreshBoxes);
        bindTemplate(view, R.id.btn_template_director, PermissionTemplate.DIRECTOR, mask, refreshBoxes);

        // Вход в приложение: без PIN владельца включить нельзя (иначе любой выбрал бы «Владелец»).
        final boolean[] allowUpdating = { false };
        checkAllow.setChecked(allow[0]);
        checkAllow.setOnCheckedChangeListener((button, checked) -> {
            if (allowUpdating[0]) return;
            if (checked && !AccessPolicy.canEnableAppAccess(OwnerPinStore.hasPin(prefs))) {
                allowUpdating[0] = true;
                checkAllow.setChecked(false);
                allowUpdating[0] = false;
                AccessUi.showSetOwnerPin(activity, AccessUi.PinMode.SETTINGS, () -> {
                    if (OwnerPinStore.hasPin(prefs)) {
                        allowUpdating[0] = true;
                        checkAllow.setChecked(true);
                        allowUpdating[0] = false;
                        allow[0] = true;
                    }
                });
                return;
            }
            allow[0] = checked;
        });

        // PIN сотрудника
        final Runnable refreshPin = () -> pinState.setText(EmployeePins.hasPin(employee)
                ? R.string.employee_access_pin_set : R.string.employee_access_pin_unset);
        refreshPin.run();
        view.findViewById(R.id.btn_employee_set_pin).setOnClickListener(v ->
                AccessUi.promptNewPin(activity, R.string.employee_access_pin_button, new AccessUi.PinCallback() {
                    @Override public void onPin(@NonNull String pin) {
                        EmployeePins.setPin(employee, pin);
                        refreshPin.run();
                    }
                }));
        view.findViewById(R.id.btn_employee_clear_pin).setOnClickListener(v -> {
            EmployeePins.clear(employee);
            refreshPin.run();
        });

        // Приглашение на собственный телефон сотрудника (Этап B)
        TextView cloudStatus = view.findViewById(R.id.text_employee_cloud_status);
        if (employee.getFirebaseUid() != null && !employee.getFirebaseUid().trim().isEmpty()) {
            cloudStatus.setText(R.string.org_employee_linked);
            cloudStatus.setVisibility(View.VISIBLE);
        }
        view.findViewById(R.id.btn_employee_invite).setOnClickListener(v -> {
            // Передаём актуальную выбранную маску прав в приглашение
            employee.setPermissions(Permission.normalize(mask[0]));
            OrgManager.createInvite(activity, employee, new OrgManager.InviteCallback() {
                @Override
                public void onCreated(@NonNull String formattedCode) {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    showInviteCodeDialog(activity, employee.getName(), formattedCode);
                }

                @Override
                public void onError(@NonNull String message) {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
                }
            });
        });

        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.employee_access_title, employee.getName()))
                .setView(view)
                .setPositiveButton(R.string.action_save, null)
                .setNegativeButton(R.string.action_cancel, null)
                .create();
        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (allow[0] && !EmployeePins.hasPin(employee)) {
                Toast.makeText(activity, R.string.employee_access_pin_required, Toast.LENGTH_LONG).show();
                return;
            }
            employee.setAppAccess(allow[0]);
            employee.setPermissions(Permission.normalize(mask[0]));
            employee.setUpdatedAt(System.currentTimeMillis());
            final Context app = activity.getApplicationContext();
            new Thread(() -> {
                AppDatabase.getInstance(app).employeeDao().update(employee);
                OrgManager.syncMemberPermissions(app, employee);
                activity.runOnUiThread(() -> {
                    Toast.makeText(activity, R.string.employee_access_saved, Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                    if (onSaved != null) onSaved.run();
                });
            }).start();
        });
    }

    private static void showInviteCodeDialog(Activity activity, String employeeName, String formattedCode) {
        String message = activity.getString(R.string.org_invite_dialog_message, employeeName, formattedCode);
        new AlertDialog.Builder(activity)
                .setTitle(R.string.org_invite_dialog_title)
                .setMessage(message)
                .setPositiveButton(R.string.org_invite_copy, (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("invite_code", formattedCode));
                        Toast.makeText(activity, R.string.org_invite_copied, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNeutralButton(R.string.org_invite_share, (d, w) -> {
                    android.content.Intent share = new android.content.Intent(android.content.Intent.ACTION_SEND);
                    share.setType("text/plain");
                    share.putExtra(android.content.Intent.EXTRA_TEXT, message);
                    activity.startActivity(android.content.Intent.createChooser(
                            share, activity.getString(R.string.org_invite_dialog_title)));
                })
                .setNegativeButton(R.string.about_app_close, null)
                .show();
    }

    private static void bindTemplate(View root, int buttonId, final PermissionTemplate template,
                                     final int[] mask, final Runnable refresh) {
        root.findViewById(buttonId).setOnClickListener(v -> {
            mask[0] = template.mask();
            refresh.run();
        });
    }
}
