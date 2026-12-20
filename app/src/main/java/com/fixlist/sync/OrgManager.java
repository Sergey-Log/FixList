package com.fixlist.sync;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fixlist.R;
import com.fixlist.access.AccessManager;
import com.fixlist.access.AccessUser;
import com.fixlist.access.Permission;
import com.fixlist.data.database.AppDatabase;
import com.fixlist.data.database.entity.Employee;
import com.fixlist.profile.ProfileStore;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Управление организациями и кодами приглашения в Firebase Realtime Database (Этап B).
 * У каждого сотрудника свой Firebase-аккаунт: владелец выдаёт одноразовый 8-символьный код,
 * сотрудник вводит его на своём телефоне и получает доступ к общей организации и свои права.
 */
public final class OrgManager {

    public interface InviteCallback {
        void onCreated(@NonNull String formattedCode);
        void onError(@NonNull String message);
    }

    public interface JoinCallback {
        void onJoined(@NonNull String orgName, @NonNull String employeeName);
        void onError(@NonNull String message);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private OrgManager() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(ProfileStore.PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Гарантирует, что у владельца есть узел организации {@code orgs/{ownerUid}} в Firebase и локально. */
    @Nullable
    public static String ensureOwnerOrg(@NonNull Context ctx) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return null;
        SharedPreferences p = prefs(ctx);
        OrgStore.Membership m = OrgStore.load(p);
        if (m.isCloudEmployee()) return m.orgId;

        String orgId = user.getUid();
        String orgName = (user.getDisplayName() != null && !user.getDisplayName().trim().isEmpty())
                ? user.getDisplayName().trim()
                : (user.getEmail() != null ? user.getEmail() : "FixList");

        OrgStore.saveOwner(p, orgId, orgName);

        DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        long now = System.currentTimeMillis();

        Map<String, Object> meta = new HashMap<>();
        meta.put("ownerUid", orgId);
        meta.put("name", orgName);
        meta.put("updatedAt", now);
        root.child("orgs").child(orgId).child("meta").updateChildren(meta);

        Map<String, Object> ownerMember = new HashMap<>();
        ownerMember.put("role", OrgStore.ROLE_OWNER);
        ownerMember.put("employeeUuid", "");
        ownerMember.put("employeeName", orgName);
        ownerMember.put("permissions", Permission.all());
        ownerMember.put("active", true);
        ownerMember.put("joinedAt", now);
        root.child("orgs").child(orgId).child("members").child(orgId).updateChildren(ownerMember);

        Map<String, Object> userLink = new HashMap<>();
        userLink.put("orgId", orgId);
        userLink.put("orgRole", OrgStore.ROLE_OWNER);
        root.child("users").child(orgId).updateChildren(userLink);

        return orgId;
    }

    /**
     * Создаёт одноразовый код приглашения (на 7 дней) для конкретного сотрудника.
     * Вызывается только владельцем при активном входе в Firebase.
     */
    public static void createInvite(@NonNull Context ctx, @NonNull Employee employee, @NonNull InviteCallback callback) {
        final Context app = ctx.getApplicationContext();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            callback.onError(app.getString(R.string.org_need_cloud_login));
            return;
        }
        String orgId = ensureOwnerOrg(app);
        if (orgId == null) {
            callback.onError(app.getString(R.string.org_need_cloud_login));
            return;
        }
        if (employee.getUuid() == null || employee.getUuid().trim().isEmpty()) {
            employee.setUuid(UUID.randomUUID().toString());
            new Thread(() -> AppDatabase.getInstance(app).employeeDao().update(employee)).start();
        }

        String orgName = OrgStore.load(prefs(app)).orgName;
        String code = InviteCode.generate();
        long now = System.currentTimeMillis();

        Map<String, Object> invite = new HashMap<>();
        invite.put("orgId", orgId);
        invite.put("orgName", orgName);
        invite.put("ownerUid", user.getUid());
        invite.put("employeeUuid", employee.getUuid());
        invite.put("employeeName", employee.getName() != null ? employee.getName() : "");
        invite.put("permissions", Permission.normalize(employee.getPermissions()));
        invite.put("createdAt", now);
        invite.put("expiresAt", now + InviteCode.DEFAULT_TTL_MS);

        FirebaseDatabase.getInstance().getReference("invites").child(code).setValue(invite)
                .addOnSuccessListener(unused -> MAIN.post(() -> callback.onCreated(InviteCode.formatForDisplay(code))))
                .addOnFailureListener(e -> MAIN.post(() -> callback.onError(
                        e.getMessage() != null ? e.getMessage() : app.getString(R.string.error_generic_save))));
    }

    /**
     * Синхронизирует обновлённые права сотрудника в узел {@code orgs/{orgId}/members/{firebaseUid}},
     * если сотрудник уже присоединился со своего телефона.
     */
    public static void syncMemberPermissions(@NonNull Context ctx, @NonNull Employee employee) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        String memberUid = employee.getFirebaseUid();
        if (memberUid == null || memberUid.trim().isEmpty()) return;

        OrgStore.Membership m = OrgStore.load(prefs(ctx));
        if (!m.isOwner()) return;

        Map<String, Object> updates = new HashMap<>();
        updates.put("permissions", Permission.normalize(employee.getPermissions()));
        updates.put("active", employee.isAppAccess());
        updates.put("employeeName", employee.getName() != null ? employee.getName() : "");
        FirebaseDatabase.getInstance().getReference("orgs")
                .child(m.orgId).child("members").child(memberUid).updateChildren(updates);
    }

    /**
     * Присоединение сотрудника к организации по 8-символьному коду приглашения.
     * Сотрудник должен войти в собственный Firebase-аккаунт на своём телефоне.
     */
    public static void joinByInviteCode(@NonNull Context ctx, @NonNull String rawCode, @NonNull JoinCallback callback) {
        final Context app = ctx.getApplicationContext();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            callback.onError(app.getString(R.string.org_need_cloud_login));
            return;
        }
        final String code = InviteCode.normalize(rawCode);
        if (!InviteCode.isValid(code)) {
            callback.onError(app.getString(R.string.org_invite_invalid));
            return;
        }

        final String uid = user.getUid();
        final DatabaseReference root = FirebaseDatabase.getInstance().getReference();
        root.child("invites").child(code).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snap) {
                if (!snap.exists()) {
                    MAIN.post(() -> callback.onError(app.getString(R.string.org_invite_not_found)));
                    return;
                }
                String orgId = str(snap, "orgId");
                String orgName = str(snap, "orgName");
                String ownerUid = str(snap, "ownerUid");
                String empUuid = str(snap, "employeeUuid");
                String empName = str(snap, "employeeName");
                int perms = (int) lng(snap, "permissions");
                long expiresAt = lng(snap, "expiresAt");
                String usedBy = str(snap, "usedByUid");

                if (orgId.isEmpty() || empUuid.isEmpty()) {
                    MAIN.post(() -> callback.onError(app.getString(R.string.org_invite_not_found)));
                    return;
                }
                if (uid.equals(ownerUid)) {
                    MAIN.post(() -> callback.onError(app.getString(R.string.org_invite_own_org)));
                    return;
                }
                if (InviteCode.isExpired(expiresAt, System.currentTimeMillis())) {
                    MAIN.post(() -> callback.onError(app.getString(R.string.org_invite_expired)));
                    return;
                }
                if (!usedBy.isEmpty() && !usedBy.equals(uid)) {
                    MAIN.post(() -> callback.onError(app.getString(R.string.org_invite_already_used)));
                    return;
                }

                long now = System.currentTimeMillis();
                Map<String, Object> member = new HashMap<>();
                member.put("role", OrgStore.ROLE_EMPLOYEE);
                member.put("employeeUuid", empUuid);
                member.put("employeeName", empName);
                member.put("permissions", Permission.normalize(perms));
                member.put("active", true);
                member.put("joinedAt", now);
                member.put("inviteCode", code);

                root.child("orgs").child(orgId).child("members").child(uid).setValue(member)
                        .addOnSuccessListener(unused -> {
                            root.child("invites").child(code).child("usedByUid").setValue(uid);
                            Map<String, Object> userLink = new HashMap<>();
                            userLink.put("orgId", orgId);
                            userLink.put("orgRole", OrgStore.ROLE_EMPLOYEE);
                            root.child("users").child(uid).updateChildren(userLink);

                            OrgStore.saveEmployee(prefs(app), orgId, orgName, empUuid, empName, perms, true);
                            new Thread(() -> {
                                List<Employee> localEmps = AppDatabase.getInstance(app).employeeDao().getAllSync();
                                AccessUser resolved = OrgStore.resolveCloudEmployeeUser(prefs(app), localEmps);
                                if (resolved != null) AccessManager.setCurrent(resolved);
                                MAIN.post(() -> callback.onJoined(orgName, empName));
                            }).start();
                        })
                        .addOnFailureListener(e -> MAIN.post(() -> callback.onError(
                                e.getMessage() != null ? e.getMessage() : app.getString(R.string.error_generic_save))));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                MAIN.post(() -> callback.onError(error.getMessage()));
            }
        });
    }

    /** Выход сотрудника из организации на этом устройстве. */
    public static void leaveOrg(@NonNull Context ctx) {
        SharedPreferences p = prefs(ctx);
        OrgStore.clear(p);
        AccessManager.reset();
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null) {
            FirebaseDatabase.getInstance().getReference("users")
                    .child(user.getUid()).child("orgId").removeValue();
            FirebaseDatabase.getInstance().getReference("users")
                    .child(user.getUid()).child("orgRole").removeValue();
        }
    }

    private static String str(DataSnapshot s, String key) {
        Object v = s.child(key).getValue();
        return v != null ? String.valueOf(v).trim() : "";
    }

    private static long lng(DataSnapshot s, String key) {
        Object v = s.child(key).getValue();
        if (v instanceof Number) return ((Number) v).longValue();
        try { return v != null ? Long.parseLong(String.valueOf(v)) : 0L; }
        catch (Exception e) { return 0L; }
    }
}
