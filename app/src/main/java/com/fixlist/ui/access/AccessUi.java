package com.fixlist.ui.access;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.access.AccessPolicy;
import com.fixlist.access.AccessUser;
import com.fixlist.access.EmployeePins;
import com.fixlist.access.OwnerPinStore;
import com.fixlist.access.PinHasher;
import com.fixlist.access.SessionStore;
import com.fixlist.sync.OrgStore;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.Employee;
import com.fixlist.profile.ProfileStore;
import com.fixlist.utils.FirebaseAuthHelper;
import com.fixlist.utils.FirebaseProfileSync;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.util.List;

/**
 * Экраны входа: выбор пользователя и PIN при запуске, смена пользователя, PIN владельца и его
 * восстановление. Права ограничивают только интерфейс приложения, данные они не защищают.
 */
public final class AccessUi {

    /** Режим диалога PIN владельца. */
    public enum PinMode {
        /** Права действуют, а PIN не задан: диалог нельзя закрыть без PIN. */
        FORCED,
        /** Обычное задание или смена PIN из настроек. */
        SETTINGS,
        /** Восстановление по паролю облачного аккаунта: старый PIN не спрашивается. */
        RECOVERY
    }

    /** Результат ввода нового PIN (для PIN сотрудника). */
    public interface PinCallback {
        void onPin(@NonNull String pin);
    }

    private interface StateCallback {
        void onState(List<Employee> employees, boolean ownerHasPin);
    }

    private static final class Choice {
        final String label;
        /** null = владелец. */
        final Employee employee;

        Choice(String label, Employee employee) {
            this.label = label;
            this.employee = employee;
        }
    }

    private AccessUi() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(ProfileStore.PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static String ownerLabel(Context context) {
        return context.getString(R.string.access_owner);
    }

    /** Текст статуса для карточки в настройках: задан ли PIN владельца. */
    public static String ownerPinStatus(Context context) {
        return context.getString(OwnerPinStore.hasPin(prefs(context))
                ? R.string.settings_access_pin_set : R.string.settings_access_pin_unset);
    }

    /** Читает сотрудников в фоновом потоке и возвращает результат в основной. */
    private static void loadState(final Activity activity, final StateCallback callback) {
        final Context app = activity.getApplicationContext();
        new Thread(() -> {
            final List<Employee> employees = AppDatabase.getInstance(app).employeeDao().getAllSync();
            final boolean hasPin = OwnerPinStore.hasPin(prefs(app));
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                callback.onState(employees, hasPin);
            });
        }).start();
    }

    // ------------------------------------------------------------------ вход при запуске

    /**
     * Вызывается при запуске. Если вход в этом запуске уже выполнен, сразу вызывает onReady.
     * Если ни PIN владельца, ни доступа сотрудников нет, приложение открывается как раньше от имени владельца.
     * Иначе пробует восстановить последнего вошедшего пользователя из {@link SessionStore};
     * если сессии нет или профиль больше недействителен, показывается выбор пользователя и PIN.
     */
    public static void requireLogin(final Activity activity, final Runnable onReady) {
        if (AccessManager.isLoggedIn()) {
            onReady.run();
            return;
        }
        loadState(activity, (employees, ownerHasPin) -> {
            SharedPreferences p = prefs(activity);
            if (OrgStore.isCloudEmployee(p)) {
                // Телефон привязан к организации как сотрудник: всегда применяем синхронизированные права.
                AccessUser cloudUser = OrgStore.resolveCloudEmployeeUser(p, employees);
                if (cloudUser != null) {
                    AccessManager.setCurrent(cloudUser);
                    onReady.run();
                    return;
                }
            }
            if (!AccessPolicy.isLoginRequired(ownerHasPin, employees)) {
                // Один пользователь без PIN: имя не задаётся, и записи журнала остаются без подписи автора.
                AccessManager.setCurrent(AccessUser.owner(null));
                onReady.run();
            } else if (AccessPolicy.needsOwnerPinSetup(ownerHasPin, employees)) {
                showSetOwnerPin(activity, PinMode.FORCED, () -> showLogin(activity, employees, false, onReady));
            } else {
                AccessUser restored = AccessPolicy.resolveSession(
                        SessionStore.getSavedUserId(p), ownerHasPin, employees, ownerLabel(activity));
                if (restored != null) {
                    AccessManager.setCurrent(restored);
                    onReady.run();
                } else {
                    SessionStore.clear(p);
                    showLogin(activity, employees, false, onReady);
                }
            }
        });
    }

    /** Смена пользователя: тот же вход, но его можно отменить. */
    public static void switchUser(final Activity activity, final Runnable afterSwitch) {
        SharedPreferences p = prefs(activity);
        if (OrgStore.isCloudEmployee(p)) {
            OrgStore.Membership m = OrgStore.load(p);
            Toast.makeText(activity,
                    activity.getString(R.string.org_status_employee, m.orgName.isEmpty() ? m.orgId : m.orgName),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        loadState(activity, (employees, ownerHasPin) -> {
            if (AccessPolicy.isLoginRequired(ownerHasPin, employees)) {
                showLogin(activity, employees, true, afterSwitch);
            }
        });
    }

    /** Показывает кнопку смены пользователя с именем текущего профиля, если вход по PIN включён или это облачный сотрудник. */
    public static void refreshSwitchButton(final Activity activity, final View button) {
        if (button == null) return;
        SharedPreferences p = prefs(activity);
        if (OrgStore.isCloudEmployee(p)) {
            button.setVisibility(View.VISIBLE);
            if (button instanceof TextView) {
                AccessUser current = AccessManager.current();
                String label = (current.name != null && !current.name.trim().isEmpty())
                        ? current.name.trim()
                        : OrgStore.load(p).employeeName;
                ((TextView) button).setText(label);
            }
            return;
        }
        loadState(activity, (employees, ownerHasPin) -> {
            boolean show = AccessPolicy.isLoginRequired(ownerHasPin, employees);
            button.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show && button instanceof TextView) {
                AccessUser current = AccessManager.current();
                String label = (current.name != null && !current.name.trim().isEmpty())
                        ? current.name.trim()
                        : ownerLabel(activity);
                ((TextView) button).setText(label);
            }
        });
    }

    static void showLogin(final Activity activity, List<Employee> employees, final boolean cancelable,
                          final Runnable onSuccess) {
        final List<Choice> choices = new ArrayList<>();
        choices.add(new Choice(ownerLabel(activity), null));
        for (Employee e : AccessPolicy.loginCandidates(employees)) {
            choices.add(new Choice(e.getName(), e));
        }

        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_login, null);
        final AutoCompleteTextView dropdown = view.findViewById(R.id.spinner_login_user);
        final TextInputLayout layoutPin = view.findViewById(R.id.layout_login_pin);
        final EditText editPin = view.findViewById(R.id.edit_login_pin);

        String[] names = new String[choices.size()];
        final int[] selected = { 0 };
        AccessUser current = AccessManager.current();
        for (int i = 0; i < choices.size(); i++) {
            names[i] = choices.get(i).label;
            Employee e = choices.get(i).employee;
            boolean isCurrent = e == null ? current.owner : (!current.owner && current.id == e.getId());
            if (AccessManager.isLoggedIn() && isCurrent) selected[0] = i;
        }
        dropdown.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_dropdown_item_1line, names));
        dropdown.setText(names[selected[0]], false);
        dropdown.setOnItemClickListener((parent, v, position, id) -> {
            selected[0] = position;
            layoutPin.setError(null);
        });
        view.findViewById(R.id.btn_login_forgot).setOnClickListener(
                v -> showForgotPin(activity, choices.get(selected[0]).employee == null));

        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(R.string.access_login_title)
                .setView(view)
                .setCancelable(cancelable)
                .setPositiveButton(R.string.access_login_button, null);
        if (cancelable) {
            builder.setNegativeButton(R.string.action_cancel, null);
            builder.setNeutralButton(R.string.access_lock_button, (d, w) -> {
                SessionStore.clear(prefs(activity));
                AccessManager.reset();
                onSuccess.run();
            });
        }
        final AlertDialog dialog = builder.create();
        dialog.show();

        // «Войти» переопределена, чтобы при неверном PIN диалог не закрывался.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            AccessUser user = authenticate(activity, choices.get(selected[0]), editPin.getText().toString(), layoutPin);
            if (user == null) {
                editPin.setText("");
                return;
            }
            AccessManager.setCurrent(user);
            SessionStore.save(prefs(activity), user);
            dialog.dismiss();
            onSuccess.run();
        });
    }

    /** Проверяет PIN выбранного пользователя. null = вход не удался (ошибка уже показана под полем). */
    @Nullable
    private static AccessUser authenticate(Context context, Choice choice, String pin, TextInputLayout layoutPin) {
        if (choice.employee == null) {
            SharedPreferences prefs = prefs(context);
            // Если PIN владельца не задан, входить с ним некуда: пускаем (так бывает только до включения доступа сотрудникам).
            if (!OwnerPinStore.hasPin(prefs) || OwnerPinStore.verify(prefs, pin)) {
                return AccessUser.owner(ownerLabel(context));
            }
            layoutPin.setError(context.getString(R.string.access_login_wrong_pin));
            return null;
        }
        Employee employee = choice.employee;
        if (!EmployeePins.hasPin(employee)) {
            layoutPin.setError(context.getString(R.string.access_login_no_pin_employee));
            return null;
        }
        if (!EmployeePins.verify(employee, pin)) {
            layoutPin.setError(context.getString(R.string.access_login_wrong_pin));
            return null;
        }
        return AccessPolicy.userFor(employee);
    }

    // ------------------------------------------------------------------ забытый PIN

    /**
     * Забытый PIN. Сотруднику: PIN сбрасывает владелец. Владельцу: при входе в облачный аккаунт новый PIN
     * задаётся по паролю аккаунта, без аккаунта остаётся только очистка данных приложения (честный текст).
     */
    static void showForgotPin(final Activity activity, boolean forOwner) {
        if (!forOwner) {
            new AlertDialog.Builder(activity)
                    .setTitle(R.string.access_forgot_title)
                    .setMessage(R.string.access_forgot_employee_hint)
                    .setPositiveButton(R.string.action_cancel, null)
                    .show();
            return;
        }
        final FirebaseAuthHelper auth = new FirebaseAuthHelper();
        FirebaseUser user = auth.isLoggedIn() ? auth.getCurrentUser() : null;
        if (user == null || user.getEmail() == null) {
            new AlertDialog.Builder(activity)
                    .setTitle(R.string.access_forgot_title)
                    .setMessage(R.string.access_forgot_owner_noaccount)
                    .setPositiveButton(R.string.action_cancel, null)
                    .show();
            return;
        }
        final String email = user.getEmail();
        int pad = (int) (20 * activity.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);
        TextView message = new TextView(activity);
        message.setText(activity.getString(R.string.access_forgot_owner_account, email));
        box.addView(message);
        final EditText editPassword = new EditText(activity);
        editPassword.setHint(R.string.access_forgot_password_hint);
        editPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(editPassword);

        new AlertDialog.Builder(activity)
                .setTitle(R.string.access_forgot_title)
                .setView(box)
                .setPositiveButton(R.string.access_forgot_continue, (d, w) ->
                        auth.login(activity, email, editPassword.getText().toString(), new FirebaseAuthHelper.AuthCallback() {
                            @Override public void onSuccess(@NonNull FirebaseUser u) {
                                showSetOwnerPin(activity, PinMode.RECOVERY, null);
                            }
                            @Override public void onError(@NonNull String errorMessage) {
                                Toast.makeText(activity, errorMessage, Toast.LENGTH_LONG).show();
                            }
                        }))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ PIN владельца

    /** Карточка «PIN владельца» в настройках. Доступна только владельцу. */
    public static void showOwnerPinSettings(Activity activity, @Nullable Runnable onChanged) {
        if (!AccessManager.isOwner()) {
            Toast.makeText(activity, R.string.access_owner_only, Toast.LENGTH_SHORT).show();
            return;
        }
        showSetOwnerPin(activity, PinMode.SETTINGS, onChanged);
    }

    static void showSetOwnerPin(final Activity activity, final PinMode mode, @Nullable final Runnable onDone) {
        final SharedPreferences prefs = prefs(activity);
        final boolean askCurrent = OwnerPinStore.hasPin(prefs) && mode == PinMode.SETTINGS;

        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_set_pin, null);
        final TextInputLayout layoutCurrent = view.findViewById(R.id.layout_pin_current);
        final TextInputLayout layoutNew = view.findViewById(R.id.layout_pin_new);
        final TextInputLayout layoutConfirm = view.findViewById(R.id.layout_pin_confirm);
        final EditText editCurrent = view.findViewById(R.id.edit_pin_current);
        final EditText editNew = view.findViewById(R.id.edit_pin_new);
        final EditText editConfirm = view.findViewById(R.id.edit_pin_confirm);
        if (mode == PinMode.FORCED) {
            TextView message = view.findViewById(R.id.text_pin_message);
            message.setText(R.string.access_set_pin_required);
            message.setVisibility(View.VISIBLE);
        }
        if (askCurrent) layoutCurrent.setVisibility(View.VISIBLE);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(R.string.access_set_pin_title)
                .setView(view)
                .setCancelable(mode != PinMode.FORCED)
                .setPositiveButton(R.string.action_save, null);
        if (mode != PinMode.FORCED) builder.setNegativeButton(R.string.action_cancel, null);
        if (askCurrent) builder.setNeutralButton(R.string.access_pin_remove, null);
        final AlertDialog dialog = builder.create();
        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (askCurrent && !OwnerPinStore.verify(prefs, editCurrent.getText().toString())) {
                layoutCurrent.setError(activity.getString(R.string.access_login_wrong_pin));
                return;
            }
            String pin = editNew.getText().toString();
            if (!PinHasher.isValidPin(pin)) {
                layoutNew.setError(activity.getString(R.string.access_pin_invalid));
                return;
            }
            if (!pin.equals(editConfirm.getText().toString())) {
                layoutConfirm.setError(activity.getString(R.string.access_pin_mismatch));
                return;
            }
            OwnerPinStore.setPin(prefs, pin);
            // Синхронизируем хэш PIN владельца в аккаунт бизнеса (открытый PIN не передаётся)
            new FirebaseProfileSync().saveOwnerPinHash(prefs);
            if (mode == PinMode.SETTINGS) {
                // Владелец уже авторизован: запоминаем его сессию, чтобы при следующем запуске PIN не спрашивался.
                AccessUser owner = AccessUser.owner(ownerLabel(activity));
                AccessManager.setCurrent(owner);
                SessionStore.save(prefs, owner);
            }
            Toast.makeText(activity, R.string.access_pin_saved, Toast.LENGTH_SHORT).show();
            dialog.dismiss();
            if (onDone != null) onDone.run();
        });

        if (askCurrent) {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                if (!OwnerPinStore.verify(prefs, editCurrent.getText().toString())) {
                    layoutCurrent.setError(activity.getString(R.string.access_login_wrong_pin));
                    return;
                }
                // Убрать PIN можно, только пока ни у кого из сотрудников нет доступа в приложение.
                loadState(activity, (employees, hasPin) -> {
                    if (!AccessPolicy.canRemoveOwnerPin(employees)) {
                        Toast.makeText(activity, R.string.access_pin_remove_blocked, Toast.LENGTH_LONG).show();
                        return;
                    }
                    OwnerPinStore.clear(prefs);
                    // Очищаем хэш PIN владельца в облачном аккаунте бизнеса
                    new FirebaseProfileSync().saveOwnerPinHash(prefs);
                    SessionStore.clear(prefs);
                    AccessManager.setCurrent(AccessUser.owner(null));
                    Toast.makeText(activity, R.string.access_pin_removed, Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                    if (onDone != null) onDone.run();
                });
            });
        }
    }

    // ------------------------------------------------------------------ новый PIN сотрудника

    /** Запрашивает новый PIN (дважды) и отдаёт его вызывающему. Сохранение выполняет вызывающий. */
    static void promptNewPin(final Activity activity, int titleRes, final PinCallback callback) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_set_pin, null);
        final TextInputLayout layoutNew = view.findViewById(R.id.layout_pin_new);
        final TextInputLayout layoutConfirm = view.findViewById(R.id.layout_pin_confirm);
        final EditText editNew = view.findViewById(R.id.edit_pin_new);
        final EditText editConfirm = view.findViewById(R.id.edit_pin_confirm);
        // Пояснения про PIN владельца и его восстановление здесь не нужны.
        view.findViewById(R.id.text_pin_forgot_note).setVisibility(View.GONE);

        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(titleRes)
                .setView(view)
                .setPositiveButton(R.string.action_save, null)
                .setNegativeButton(R.string.action_cancel, null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String pin = editNew.getText().toString();
            if (!PinHasher.isValidPin(pin)) {
                layoutNew.setError(activity.getString(R.string.access_pin_invalid));
                return;
            }
            if (!pin.equals(editConfirm.getText().toString())) {
                layoutConfirm.setError(activity.getString(R.string.access_pin_mismatch));
                return;
            }
            dialog.dismiss();
            callback.onPin(pin);
        });
    }
}
