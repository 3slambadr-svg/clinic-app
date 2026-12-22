package com.drbadr.clinic;

import android.content.Context;
import android.content.SharedPreferences;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SettingsStoreData — the adapter that feeds {@link SettingsPage} (شاشة «الإعدادات») from
 * {@link Store}. It implements the screen's {@code Data} contract (through
 * {@link SettingsPage.BaseData}, which already answers every method with the page's empty value)
 * and the part of the {@code Actions} contract that the data layer can really do.
 *
 * <p>Every key below is read off the delivered sources, never guessed:
 * <pre>
 *   clinic name / phone / address / hours   Store.clinic["name" | "phone" | "address" | "hours"]
 *                                           ← firebase-sync.js maps exactly these four fields onto
 *                                             db.clinic, and Store.refresh() loads clinics/main2.
 *   settings.overdueDays                    clinic["overdueDays"] → clinic.settings["overdueDays"]
 *                                           → me["overdueDays"] → 7
 *                                           ← same chain as HomeStoreData/AccountsStoreData; the page
 *                                             keeps this one on the clinic doc (firebase-sync.js:
 *                                             «عدد أيام التأخير بقى في مستند العيادة»).
 *   settings.theme / driveClientId / driveSync / lastBackupAt / lastSyncAt / supplyTemplate
 *                                           device-local, exactly like the page: defaultDB().settings
 *                                           (app.js:259) lives in localStorage and is never synced.
 *                                           Here: the injected map, then SharedPreferences("clinic")
 *                                           under the page's own key names, then the page's default.
 *   users                                   clinics/main2/users (see the loader note below).
 *   services                                Store.get("services") — {id, name, price, active}.
 *   medicines                               RxRepo.DRUGS — the same drug list the prescription
 *                                           picker reads; Store does not load "drugs" on purpose
 *                                           (RxRepo's own header explains the read budget).
 *   cloud                                   Fb.PROJECT / Fb.API_KEY / Fb.uid() / Fb.email() /
 *                                           Store.lastSync / Store.err, with Cloud.status()'s own
 *                                           four labels (محلي · غير مسجل · بيتصل… · متزامن).
 * </pre>
 *
 * <p>Money: this screen shows no balance at all, so this class does no money arithmetic. The only
 * number it derives from a document is a service price, which it copies through {@code U.n}.
 *
 * <p>Writes go through {@link Store#patch} / {@link Store#remove}, which reach
 * {@code clinics/main2/{coll}/{id}} (Fb.patch builds that path and masks exactly the keys written),
 * so a user patch merges and never rewrites name/email/role/createdAt.
 *
 * <p><b>What this adapter cannot serve, and why</b> (each one is also in the report):
 * <ul>
 *   <li>{@code users()} — {@code Store.collsToLoad()} never loads "users" (it reads only the signed-in
 *       user's own doc into {@code Store.me}), so {@code Store.get("users")} is always empty. Rather
 *       than return that quiet zero, this adapter keeps the list itself: one background
 *       {@code Fb.listAll("users")}, cached 10 minutes per signed-in uid, then {@code Store.fire()}
 *       so the shell re-renders — the loader the previous native SettingsPage had (10-minute cache,
 *       same rules). The right home for it is {@code Store.loadUsers(Store.After)}; see the report.</li>
 *   <li>{@code outboxCount()} — the page queues failed writes in {@code ClinicOutbox} and retries
 *       them; {@code Store} has no queue and no outbox, so a failed write is simply failed. Returns
 *       the BaseData zero and the card stays hidden. This is a real behaviour gap, not a UI one.</li>
 *   <li>{@code backups()}, {@code drive()}, {@code backupScriptUrl/Secret}, {@code lastScriptBackup*},
 *       {@code notifOn}, {@code notifDigestAt}, {@code motion}, {@code version}, {@code presence()},
 *       {@code errorCount/errors/prunedErrors} — no Store surface, no local owner yet. Left at the
 *       BaseData defaults, so the cards render the page's empty state instead of a fake number.</li>
 *   <li>{@code saveDriveClientId} persists (device-local, the page's own key). {@code driveConnect}
 *       cannot: it needs the OAuth flow ({@code DriveSync.connect()} on the page), which no class in
 *       this project exposes. It still does the page's first step — refuse with «حط الـ OAuth Client
 *       ID الأول واضغط حفظ» when no client id is saved — and the report names the method to add.</li>
 * </ul>
 *
 * <p>Usage: {@code SettingsPage.Data d = new SettingsStoreData(ctx); SettingsPage.Actions a =
 * (SettingsPage.Actions) d;} — build one per render; it holds no per-render state.
 */
public final class SettingsStoreData extends SettingsPage.BaseData implements SettingsPage.Actions {

    /** The page's own default when settings.overdueDays is missing (app.js:259). */
    private static final int DEFAULT_OVERDUE_DAYS = 7;

    /**
     * Settings live in their own prefs file, NOT Session's "clinic" file: Session.clear() wipes
     * that whole file on sign-out, and the page's db.settings survive a logout (they sit beside
     * the session in localStorage, not inside it).
     */
    private static final String PREFS = "clinic_settings";

    /** How long a users() read stays fresh before the next render asks the cloud again. */
    private static final long USERS_TTL_MS = 10L * 60L * 1000L;

    /** After a failed users() read, wait this long before trying again (no retry storm). */
    private static final long USERS_RETRY_MS = 10L * 1000L;

    /* نقطة الحضور: قراءة واحدة للكولكشن وبتتحدّث كل 20 ثانية على الأكتر. */
    private static volatile List<Map<String, Object>> PRESENCE = null;
    private static volatile long PRESENCE_AT = 0L;
    private static volatile boolean PRESENCE_LOADING = false;
    private static final long PRESENCE_TTL_MS = 20L * 1000L;

    /* The users list is static so a re-render or a rotation does not re-read the collection. */
    private static volatile List<Map<String, Object>> USERS = null;
    private static volatile long USERS_AT = 0L;
    private static volatile long USERS_NEXT_TRY = 0L;
    private static volatile boolean USERS_LOADING = false;
    private static volatile String USERS_UID = "";

    private final Context ctx;
    private final Map<String, Object> localSettings;

    /** No context: settings that live on the device fall back to the page's defaults. */
    public SettingsStoreData() {
        this(null, null);
    }

    public SettingsStoreData(Context ctx) {
        this(ctx, null);
    }

    /**
     * localSettings = the shell's own settings map when it keeps one (keys: theme, driveClientId,
     * driveSync, lastBackupAt, lastSyncAt, supplyTemplate). It wins over SharedPreferences on read.
     */
    public SettingsStoreData(Context ctx, Map<String, Object> localSettings) {
        this.ctx = ctx == null ? null : ctx.getApplicationContext();
        this.localSettings = localSettings;
    }

    /* =====================================================================================
       SettingsPage.Data — the part Store can answer
       ===================================================================================== */

    @Override
    public boolean admin() {
        return Store.isAdmin();
    }

    /** Admin implies every permission inside Store.can(). */
    @Override
    public boolean can(String perm) {
        return Store.can(perm);
    }

    /**
     * The page's seven settings keys. overdueDays is the live clinic value; the other six are
     * device-local (localStorage on the page, SharedPreferences here) and fall back to
     * {@link SettingsPage.Settings#defaults()} exactly as defaultDB().settings does.
     */
    @Override
    public SettingsPage.Settings settings() {
        return new SettingsPage.Settings(
                local("theme"),
                local("driveClientId"),
                truthy(local("driveSync")),
                millis(local("lastBackupAt")),
                millis(local("lastSyncAt")),
                windowDays(),
                local("supplyTemplate"));
    }

    @Override
    public String clinicName() {
        return U.s(Store.clinic, "name");
    }

    @Override
    public String clinicPhone() {
        return U.s(Store.clinic, "phone");
    }

    @Override
    public String clinicAddress() {
        return U.s(Store.clinic, "address");
    }

    @Override
    public String clinicHours() {
        return U.s(Store.clinic, "hours");
    }

    /** Every account in clinics/main2/users, in the collection's own order — the page does not sort. */
    @Override
    public List<SettingsPage.User> users() {
        List<Map<String, Object>> rows = userRows();
        List<SettingsPage.User> out = new ArrayList<SettingsPage.User>(rows.size());
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            String id = U.s(row, "id");
            if (id.isEmpty()) {
                continue;
            }
            String role = U.s(row, "role").trim();
            out.add(new SettingsPage.User(
                    id,
                    U.s(row, "name"),
                    U.s(row, "email"),
                    role.isEmpty() ? "assistant" : role,   // the page treats a missing role as assistant
                    active(row),
                    perms(row)));
        }
        return out;
    }

    /** Every service, active or not, in collection order — the settings card edits the whole list. */
    @Override
    public List<SettingsPage.Service> services() {
        List<SettingsPage.Service> out = new ArrayList<SettingsPage.Service>();
        for (Map<String, Object> s : Store.get("services")) {
            if (s == null) {
                continue;
            }
            String id = U.s(s, "id");
            if (id.isEmpty()) {
                continue;
            }
            out.add(new SettingsPage.Service(id, U.s(s, "name"), U.n(s, "price"), active(s)));
        }
        return out;
    }

    /**
     * The saved drug list — the same documents the prescription picker offers (clinics/main2/drugs).
     * Store deliberately does not load that collection; RxRepo owns it. Empty until RxRepo has
     * loaded once (it loads when the prescriptions tab opens).
     */
    @Override
    public List<SettingsPage.Medicine> medicines() {
        List<SettingsPage.Medicine> out = new ArrayList<SettingsPage.Medicine>();
        for (Map<String, Object> d : RxRepo.DRUGS) {
            if (d == null) {
                continue;
            }
            String id = U.s(d, "id");
            if (id.isEmpty()) {
                continue;
            }
            out.add(new SettingsPage.Medicine(id, U.s(d, "name"), U.s(d, "dose")));
        }
        return out;
    }

    /** data-motion: device-local, default 'c' as the page's data-motion attribute is. */
    @Override
    public String motion() {
        String m = local("motion").trim();
        return "a".equals(m) || "b".equals(m) || "c".equals(m) ? m : "c";
    }

    /** Cloud.status() with the page's own four labels, from the real Firebase session in Fb. */
    @Override
    public SettingsPage.Cloud cloud() {
        boolean enabled = !Fb.PROJECT.isEmpty() && !Fb.API_KEY.isEmpty();
        boolean signedIn = Fb.uid() != null && !Fb.uid().isEmpty();
        String label;
        if (!enabled) {
            label = "محلي";
        } else if (!signedIn) {
            label = "غير مسجل";
        } else if (Store.lastSync > 0L) {
            label = "متزامن";
        } else {
            label = "بيتصل…";
        }
        return new SettingsPage.Cloud(enabled, Fb.PROJECT, Fb.email() == null ? "" : Fb.email(),
                signedIn, label, Store.lastSync, Store.err, false);
    }

    /* =====================================================================================
       SettingsPage.Actions — what the data layer can really do
       approveUser · rejectUser · removeUser · setUserActive · savePermissions   (users/{id})
       saveDriveClientId · setTheme · setMotion                                  (device-local)
       driveConnect                                                              (client-id guard only)
       ===================================================================================== */

    /**
     * app.js:4621-4628 — {@code active:true} plus all ten permission keys, four of them true
     * (book, checkin, patients, prescribe). The payload comes from
     * {@link SettingsPage#approvalPayload()} so this adapter cannot drift from the screen's own
     * constant.
     */
    @Override
    public void approveUser(final SettingsPage.User user) {
        if (user == null || user.id.isEmpty()) {
            return;
        }
        final Map<String, Object> body = SettingsPage.approvalPayload();
        Store.patch("users", user.id, body, new Store.After() {
            @Override
            public void done(boolean success, String error) {
                if (!success) {
                    toast(error);
                    return;
                }
                mergeUser(user.id, body);
                toast("اتوافق على " + user.name
                        + (error != null && !error.isEmpty() ? " — على الجهاز، مستني يبعت للسحابة" : ""));
            }
        });
    }

    /**
     * app.js:4643-4652 — reject deletes the users/{id} doc, so the next sign-in asks to join again.
     * Same delete as removeUser; only the toast differs, as on the page.
     */
    @Override
    public void rejectUser(final SettingsPage.User user) {
        deleteUser(user, "الطلب اترفض");                       // app.js:4650
    }

    /** app.js:4630-4641 — remove also deletes the doc; the Firebase account itself stays. */
    @Override
    public void removeUser(final SettingsPage.User user) {
        deleteUser(user, "اتمسح — لو دخل تاني هيظهر في طلبات الانضمام");   // app.js:4640
    }

    /** app.js:5123 — {@code patchRec('users', id, {active})}, then the page's two toasts. */
    @Override
    public void setUserActive(final SettingsPage.User user, final boolean active) {
        if (user != null && user.isMe()) {
            U.toast(ctx, "مش هتقدر توقف حسابك أنت — ده بيقفل العيادة");
            return;
        }
        if (user == null || user.id.isEmpty()) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("active", Boolean.valueOf(active));
        Store.patch("users", user.id, body, new Store.After() {
            @Override
            public void done(boolean success, String error) {
                if (!success) {
                    toast(error);
                    return;
                }
                mergeUser(user.id, body);
                toast((active ? "الحساب اتفعّل" : "الحساب اتوقف")
                        + (error != null && !error.isEmpty() ? " — على الجهاز، مستني يبعت للسحابة" : ""));
            }
        });
    }

    /**
     * app.js:5773-5781 — the page rebuilds the whole ten-key map from the checkboxes
     * ({@code ALL_PERMS.forEach(p => perms[p.key] = !!d['perm_' + p.key])}), so a key that is
     * missing from the incoming map is written false rather than left behind.
     */
    @Override
    public void savePermissions(final SettingsPage.User user, Map<String, Boolean> perms) {
        if (user == null || user.id.isEmpty()) {
            return;
        }
        Map<String, Object> full = new LinkedHashMap<String, Object>();
        for (int i = 0; i < SettingsPage.PERMS.length; i++) {
            String key = SettingsPage.PERMS[i][0];
            Object raw = perms == null ? null : perms.get(key);
            full.put(key, Boolean.valueOf(Boolean.TRUE.equals(raw) || "true".equals(String.valueOf(raw))));
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("perms", full);
        Store.patch("users", user.id, body, new Store.After() {
            @Override
            public void done(boolean success, String error) {
                if (!success) {
                    toast(error);
                    return;
                }
                mergeUser(user.id, body);
                // لو الكتابة في الطابور، السحابة لسه ما استلمتش — نقولها زي ما هي
                toast(error != null && !error.isEmpty() ? "الصلاحيات اتحفظت على الجهاز — " + error
                        : "الصلاحيات اتحفظت");
            }
        });
    }

    /** app.js:5832-5837 — {@code db.settings.driveClientId = d.clientId} verbatim, then «اتحفظ». */
    @Override
    public void saveDriveClientId(String clientId) {
        localPut("driveClientId", clientId == null ? "" : clientId);
        toast("اتحفظ");
    }

    /** app.js:5192-5202 — the client-id guard is real; the OAuth step has no native home yet. */
    @Override
    public void driveConnect() {
        if (local("driveClientId").isEmpty()) {
            toast("حط الـ OAuth Client ID الأول واضغط حفظ");   // app.js:5194
            return;
        }
        // DriveSync.connect() has no native equivalent in this project (drive.js is browser-only).
        // Reported, not faked: nothing here pretends the account was linked.
    }

    /** app.js:5215-5220 — {@code db.settings.theme} is device-local; the shell repaints from it. */
    @Override
    public void setTheme(boolean dark) {
        // الوضع الليلي بقى على التطبيق كله: بنحفظ التفضيل، بنقلب البالِت،
        // وبعدين بنعيد بناء الشاشة عشان كل لون يتقري من جديد.
        localPut("theme", dark ? "dark" : "light");
        Skin.save(ctx, dark);
        Store.fire();
        if (ctx instanceof android.app.Activity) {
            ((android.app.Activity) ctx).recreate();
        }
        toast(dark ? "الوضع الليلي اتفعّل" : "رجعنا للوضع العادي");
    }

    /** app.js:5204-5208 — {@code db.settings.motion = m}, also device-local. */
    @Override
    public void setMotion(String motion) {
        if (motion == null) {
            return;
        }
        String m = motion.trim();
        if (!"a".equals(m) && !"b".equals(m) && !"c".equals(m)) {
            return;                                  // the screen only sends the three keys
        }
        localPut("motion", m);
        Store.fire();
    }

    /* =====================================================================================
       Actions with no data layer behind them yet — left empty on purpose, never faked
       ===================================================================================== */

    /** بيانات العيادة بتتحفظ في مستند العيادة على السحابة (كانت فاضية تمامًا). */
    @Override
    public void saveClinic(final String name, final String phone, final String address, final String hours) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("name", name == null ? "" : name.trim());
        data.put("phone", phone == null ? "" : phone.trim());
        data.put("address", address == null ? "" : address.trim());
        data.put("hours", hours == null ? "" : hours.trim());
        Store.patchClinic(data, new Store.After() {
            @Override public void done(boolean ok, String error) {
                U.toast(ctx, ok ? (error == null || error.isEmpty() ? "بيانات العيادة اتحفظت" : error)
                        : "ماتحفظتش: " + error);
            }
        });
    }

    /** تغيير كلمة السر: بيتأكد من الحالية بالدخول بيها الأول، وبعدها بيغيّرها. */
    @Override
    public void changePassword(String current, String next) {
        final String email = Store.me == null ? "" : U.s(Store.me, "email");
        if (email.isEmpty()) { U.toast(ctx, "مش عارف إيميل الحساب"); return; }
        if (next == null || next.length() < 6) { U.toast(ctx, "كلمة السر الجديدة قصيرة (٦ حروف على الأقل)"); return; }
        final String fNext = next;
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    Fb.signIn(email, current);      // نتأكد إن الحالية صح
                    Fb.changePassword(fNext);
                } catch (Exception e) { error = Fb.errMsg(e); }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        U.toast(ctx, fe == null ? "كلمة السر اتغيرت" : "ماتغيرتش: " + fe);
                    }
                });
            }
        });
    }

    /** «إضافة مساعد»: المساعد بيعمل حسابه بنفسه من شاشة الدخول، وبعدها المدير يوافق عليه. */
    @Override
    public void addAssistant() {
        U.toast(ctx, "المساعد بيعمل حسابه من شاشة الدخول «مساعد جديد؟ اعمل حساب»، وبعدها بيظهر لك هنا للموافقة");
    }

    /** «جرّب الإرسال دلوقتي» — كان فاضي، فالزرار ما كانش بيعمل حاجة. */
    @Override
    public void flushOutbox() {
        Store.flushOutbox(new Runnable() {
            @Override public void run() {
                U.toast(ctx, Store.outboxCount() == 0 ? "كل حاجة وصلت السحابة" : "لسه " + Store.outboxCount() + " مستني");
            }
        });
    }

    @Override public int outboxCount() { return Store.outboxCount(); }

    @Override
    public void clearErrLog() {
        ErrLog.clear();
        Store.fire();
    }

    @Override
    public List<SettingsPage.AppError> errors() {
        return ErrLog.list();
    }

    @Override
    public int errorCount() {
        return ErrLog.count();
    }

    @Override
    public int prunedErrors() {
        return 0;
    }

    /** services/{id} — نفس serviceModal في الصفحة: اسم + سعر. */
    @Override
    public void addService() {
        if (!(ctx instanceof android.app.Activity)) return;
        final android.app.Activity a = (android.app.Activity) ctx;
        Dlg.form(a, "خدمة جديدة", new String[]{"اسم الخدمة", "السعر (ج.م)"},
                new String[]{"", ""}, new String[]{"", ""}, "حفظ", null,
                new Dlg.FormCb() {
                    @Override public void onOk(String[] v) { saveService(null, v[0], U.num(v[1])); }
                }, null);
    }

    @Override
    public void editService(final SettingsPage.Service service) {
        if (service == null || !(ctx instanceof android.app.Activity)) return;
        final android.app.Activity a = (android.app.Activity) ctx;
        Dlg.form(a, "تعديل خدمة", new String[]{"اسم الخدمة", "السعر (ج.م)"},
                new String[]{"", ""},
                new String[]{service.name, String.valueOf((long) Math.round(service.price))},
                "حفظ", "مسح الخدمة",
                new Dlg.FormCb() {
                    @Override public void onOk(String[] v) { saveService(service.id, v[0], U.num(v[1])); }
                },
                new Runnable() {
                    @Override public void run() { removeService(service); }
                });
    }

    private void saveService(String id, String name, double price) {
        final String sid = id == null || id.length() == 0 ? U.newId("svc") : id;
        Map<String, Object> rec = new LinkedHashMap<String, Object>();
        rec.put("id", sid);
        rec.put("name", name);
        rec.put("price", U.round2(price));
        rec.put("active", Boolean.TRUE);
        Store.ensure("services", null);
        if (id == null || id.length() == 0) {
            Store.create("services", sid, rec, new Store.After() {
                @Override public void done(boolean ok, String err) {
                    toast(ok ? "اتحفظت الخدمة" : "الخدمة ماتحفظتش — جرّب تاني");
                    if (ok) Store.refresh(null);
                }
            });
        } else {
            Store.patch("services", sid, rec, new Store.After() {
                @Override public void done(boolean ok, String err) {
                    toast(ok ? "اتحفظت الخدمة" : "الخدمة ماتحفظتش — جرّب تاني");
                    if (ok) Store.refresh(null);
                }
            });
        }
    }

    private void removeService(final SettingsPage.Service service) {
        Store.remove("services", service.id, new Store.After() {
            @Override public void done(boolean ok, String err) {
                toast(ok ? "اتمسحت الخدمة" : "الخدمة ماتمسحتش — جرّب تاني");
                if (ok) Store.refresh(null);
            }
        });
    }

    /** drugs/{id} — نفس drugModal في الصفحة: اسم + الجرعة المعتادة. */
    @Override
    public void addMedicine() {
        if (!(ctx instanceof android.app.Activity)) return;
        final android.app.Activity a = (android.app.Activity) ctx;
        Dlg.form(a, "دواء جديد", new String[]{"اسم الدواء", "الجرعة المعتادة"},
                new String[]{"مثال: Augmentin 1g", "مثال: قرص كل 12 ساعة لمدة 5 أيام"},
                new String[]{"", ""}, "حفظ", null,
                new Dlg.FormCb() {
                    @Override public void onOk(String[] v) { saveMedicine(null, v[0], v[1]); }
                }, null);
    }

    @Override
    public void editMedicine(final SettingsPage.Medicine medicine) {
        if (medicine == null || !(ctx instanceof android.app.Activity)) return;
        final android.app.Activity a = (android.app.Activity) ctx;
        Dlg.form(a, "تعديل الدواء", new String[]{"اسم الدواء", "الجرعة المعتادة"},
                new String[]{"", ""}, new String[]{medicine.name, medicine.dose},
                "حفظ", "مسح الدواء",
                new Dlg.FormCb() {
                    @Override public void onOk(String[] v) { saveMedicine(medicine.id, v[0], v[1]); }
                },
                new Runnable() {
                    @Override public void run() { removeMedicine(medicine); }
                });
    }

    private void saveMedicine(String id, String name, String dose) {
        final String mid = id == null || id.length() == 0 ? U.newId("drg") : id;
        Map<String, Object> rec = new LinkedHashMap<String, Object>();
        rec.put("id", mid);
        rec.put("name", name);
        rec.put("dose", dose == null ? "" : dose);
        Store.ensure("drugs", null);
        if (id == null || id.length() == 0) {
            Store.create("drugs", mid, rec, new Store.After() {
                @Override public void done(boolean ok, String err) {
                    toast(ok ? "اتحفظ الدواء" : "الدواء ماتحفظش — جرّب تاني");
                    if (ok) Store.refresh(null);
                }
            });
        } else {
            Store.patch("drugs", mid, rec, new Store.After() {
                @Override public void done(boolean ok, String err) {
                    toast(ok ? "اتحفظ الدواء" : "الدواء ماتحفظش — جرّب تاني");
                    if (ok) Store.refresh(null);
                }
            });
        }
    }

    @Override
    public void removeMedicine(final SettingsPage.Medicine medicine) {
        Store.remove("drugs", medicine.id, new Store.After() {
            @Override public void done(boolean ok, String err) {
                toast(ok ? "اتمسح الدواء" : "الدواء ماتمسحش — جرّب تاني");
                if (ok) Store.refresh(null);
            }
        });
    }

    /* ---- النسخ السحابية: clinics/main2/backups (نفس اللي الصفحة بتقراه) ---- */

    private static volatile List<SettingsPage.Backup> BACKUPS = null;
    private static volatile long BACKUPS_AT = 0L;
    private static volatile boolean BACKUPS_LOADING = false;
    private static final long BACKUPS_TTL_MS = 60L * 1000L;

    @Override
    public List<SettingsPage.Backup> backups() {
        long now = System.currentTimeMillis();
        if (BACKUPS != null && now - BACKUPS_AT < BACKUPS_TTL_MS) return BACKUPS;
        if (!BACKUPS_LOADING) {
            BACKUPS_LOADING = true;
            BACKUPS_AT = now;
            Fb.run(new Runnable() {
                @Override
                public void run() {
                    List<SettingsPage.Backup> got = null;
                    try {
                        List<Map<String, Object>> rows = Fb.listAll("backups");
                        List<SettingsPage.Backup> out = new ArrayList<SettingsPage.Backup>();
                        for (Map<String, Object> r : rows) {
                            if (r == null) continue;
                            long at = 0L;
                            String created = U.s(r, "createdAt");
                            try {
                                at = java.time.Instant.parse(created).toEpochMilli();
                            } catch (Exception ignored) { }
                            out.add(new SettingsPage.Backup(U.s(r, "id"), at,
                                    (int) U.n(r, "records"), (long) U.n(r, "bytes"),
                                    (int) U.n(r, "parts")));
                        }
                        java.util.Collections.sort(out, new java.util.Comparator<SettingsPage.Backup>() {
                            @Override public int compare(SettingsPage.Backup a, SettingsPage.Backup b) {
                                return Long.compare(b.createdAt, a.createdAt);
                            }
                        });
                        got = new ArrayList<SettingsPage.Backup>(
                                out.subList(0, Math.min(3, out.size())));
                    } catch (Exception e) {
                        got = null;
                    }
                    final List<SettingsPage.Backup> fg = got;
                    Fb.MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            BACKUPS_LOADING = false;
                            if (fg == null) return;
                            BACKUPS = fg;
                            BACKUPS_AT = System.currentTimeMillis();
                            Store.fire();
                        }
                    });
                }
            });
        }
        return BACKUPS == null ? new ArrayList<SettingsPage.Backup>() : BACKUPS;
    }

    /** «نسخة دلوقتي»: نسخة كاملة في نفس قاعدة البيانات السحابية، بنفس صيغة الصفحة. */
    @Override
    public void backupNow() {
        if (!Store.isAdmin()) {
            toast("النسخة الاحتياطية للمدير بس");
            return;
        }
        toast("بعمل نسخة احتياطية…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String id = null;
                String error = null;
                try {
                    id = CloudBackup.create(Fb.email() == null ? "" : Fb.email());
                } catch (Exception e) {
                    error = e.getMessage() == null ? "النسخة فشلت" : e.getMessage();
                }
                final String fid = id;
                final String ferror = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (ferror != null) {
                            toast("النسخة ماتعملتش: " + ferror);
                            return;
                        }
                        BACKUPS = null;
                        BACKUPS_AT = 0;
                        Store.fire();
                        toast("النسخة اتعملت: " + fid + " · " + stampOf(U.isoNow()));
                    }
                });
            }
        });
    }

    /** وقت مقروء من مللي ثانية: «22/12/2026 · 5:39 م» */
    static String timeOf(long ms) {
        if (ms <= 0) return "وقت غير معروف";
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd/MM/yyyy · h:mm a", java.util.Locale.US);
        String out = f.format(new java.util.Date(ms));
        return out.replace("AM", "ص").replace("PM", "م");
    }

    /** وقت مقروء من ISO (UTC) بساعة الجهاز: «٥:٣٩ م» */
    static String stampOf(String iso) {
        long ms = U.isoMillis(iso);
        if (ms <= 0) return "—";
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("h:mm a", java.util.Locale.US);
        return f.format(new java.util.Date(ms)).replace("AM", "ص").replace("PM", "م");
    }

    /**
     * استرجاع نسخة: تأكيدين. الأول بيقول النسخة إيه، والتاني بيقول بالحرف إنه هيستبدل البيانات
     * الحالية. مفيش استرجاع بضغطة واحدة.
     */
    @Override
    public void restoreBackup(final SettingsPage.Backup backup) {
        if (!Store.isAdmin()) { toast("الاسترجاع للمدير بس"); return; }
        if (backup == null || backup.records <= 0) { toast("النسخة دي فاضية"); return; }
        new Sheet.Builder((android.app.Activity) ctx)
                .setTitle("استرجاع نسخة")
                .setMessage("النسخة دي فيها " + backup.records + " سجل، واتعملت "
                        + timeOf(backup.createdAt) + ". الاسترجاع بيتم على مرحلتين، والتاني بيسألك تأكيد أخير.")
                .setPositiveButton("متابعة", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { confirmRestore(backup); }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /** التأكيد التاني: بالنص الصريح إن البيانات الحالية هتتستبدل */
    void confirmRestore(final SettingsPage.Backup backup) {
        new Sheet.Builder((android.app.Activity) ctx)
                .setTitle("تأكيد أخير")
                .setMessage("الاسترجاع هيستبدل البيانات الحالية كلها ببيانات النسخة دي، وأي حاجة اتسجلت بعدها هتتشال. مش ممكن التراجع.")
                .setPositiveButton("استرجع", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { runRestore(backup); }
                })
                .setNegativeButton("رجوع", null)
                .show();
    }

    void runRestore(final SettingsPage.Backup backup) {
        toast("بسترجع النسخة…");
        Fb.run(new Runnable() {
            @Override public void run() {
                int[] res = null;
                String error = null;
                try {
                    res = CloudBackup.restore(backup.id);
                } catch (Exception e) {
                    error = e.getMessage() == null ? "الاسترجاع فشل" : e.getMessage();
                }
                final int[] fres = res;
                final String ferror = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (ferror != null) { toast("الاسترجاع ماتمش: " + ferror); return; }
                        Store.refresh(null);
                        toast("الاسترجاع تم: " + fres[0] + " سجل اتكتب، و" + fres[1] + " اتشال");
                    }
                });
            }
        });
    }

    /** «تنزيل نسخة (JSON)»: ملف بكل البيانات في مجلد التنزيلات. */
    @Override
    public void exportJson() {
        toast("بجهّز الملف…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String name = null;
                String err = null;
                try { name = CloudBackup.exportFile(ctx); }
                catch (Exception e) { err = e.getMessage() == null ? "الملف مطلعش" : e.getMessage(); }
                final String fname = name;
                final String ferr = err;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (ferr != null) toast("الملف مطلعش: " + ferr);
                        else toast("الملف نزل في التنزيلات: " + fname);
                    }
                });
            }
        });
    }

    /** «استيراد نسخة»: بيختار ملف JSON، وبعد تأكيدين بيستبدل البيانات الحالية. */
    @Override
    public void importJson() {
        if (!(ctx instanceof android.app.Activity)) return;
        android.app.Activity a = (android.app.Activity) ctx;
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(android.content.Intent.EXTRA_MIME_TYPES,
                new String[]{"application/json", "text/plain", "application/octet-stream"});
        try {
            a.startActivityForResult(i, REQ_IMPORT);
        } catch (Exception e) {
            toast("مفيش تطبيق بيفتح الملفات على الجهاز");
        }
    }

    static final int REQ_IMPORT = 4711;
    private static SettingsStoreData importTarget = null;

    /** بينادى من onActivityResult في الشاشة الرئيسية. */
    static void handleImportResult(final android.app.Activity a, int requestCode, int resultCode,
                                   final android.content.Intent data) {
        if (requestCode != REQ_IMPORT) return;
        if (resultCode != android.app.Activity.RESULT_OK || data == null || data.getData() == null) return;
        final android.net.Uri uri = data.getData();
        String json = null;
        try {
            java.io.InputStream in = a.getContentResolver().openInputStream(uri);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            json = new String(bos.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            U.toast(a, "مش قادر أقرا الملف ده");
            return;
        }
        int records = 0;
        try { records = CloudBackup.normalize(json).optInt("records", 0); }
        catch (Exception e) { U.toast(a, "الملف ده مش نسخة صالحة: " + e.getMessage()); return; }
        if (records <= 0) { U.toast(a, "الملف ده مش نسخة صالحة — مفيش سجلات فيه"); return; }
        final String payload = json;
        final int recs = records;

        new Sheet.Builder(a)
                .setTitle("استيراد نسخة")
                .setMessage("الملف فيه " + recs + " سجل. الاستيراد بيكتب البيانات دي فوق بيانات العيادة الحالية.")
                .setPositiveButton("متابعة", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        new Sheet.Builder(a)
                                .setTitle("تأكيد أخير")
                                .setMessage("الاستيراد هيستبدل البيانات الحالية كلها باللي في الملف، وأي حاجة اتسجلت بعد النسخة دي هتتشال. مش ممكن التراجع.")
                                .setPositiveButton("استورد", new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d2, int w2) {
                                        doImport(a, payload);
                                    }
                                })
                                .setNegativeButton("رجوع", null)
                                .show();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private static void doImport(final android.app.Activity a, final String json) {
        Fb.run(new Runnable() {
            @Override public void run() {
                int[] res = null;
                String err = null;
                try { res = CloudBackup.restoreFromJson(json); }
                catch (Exception e) { err = e.getMessage() == null ? "الاستيراد فشل" : e.getMessage(); }
                final int[] fres = res;
                final String ferr = err;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (ferr != null) { U.toast(a, "الاستيراد فشل: " + ferr); return; }
                        U.toast(a, "تم الاستيراد: " + fres[0] + " سجل اتكتب، " + fres[1] + " اتشال");
                        Store.refresh(null);
                    }
                });
            }
        });
    }

    @Override
    public void driveBackupNow() {
    }

    @Override
    public void driveRestore() {
    }

    @Override
    public void driveUndoRestore() {
    }

    /** apps-script backup: the URL and secret are device-local and nothing calls the script yet. */
    /* ---- نسخة درايف بالسكربت (نفس سكربت Apps Script اللي الصفحة بتستخدمه) ---- */

    @Override
    public String backupScriptUrl() {
        return local("backupUrl");
    }

    @Override
    public String backupScriptSecret() {
        return local("backupSecret");
    }

    @Override
    public long lastScriptBackupAt() {
        return millis(local("lastScriptBackupAt"));
    }

    @Override
    public String lastScriptBackupName() {
        return local("lastScriptBackupName");
    }

    @Override
    public boolean lastScriptBackupUnconfirmed() {
        return truthy(local("lastScriptBackupUnconfirmed"));
    }

    @Override
    public void saveBackupScript(String url, String secret) {
        localPut("backupUrl", url == null ? "" : url.trim());
        localPut("backupSecret", secret == null ? "" : secret.trim());
        Store.fire();
        toast("اتحفظ — جرّب «نسخة دلوقتي»");
    }

    /** نسخة واحدة على درايف على طول. قراءة الكولكشنات كلها مرة واحدة، وبعدين POST للسكربت. */
    @Override
    public void scriptBackupNow() {
        if (!Store.isAdmin()) {
            toast("النسخة الاحتياطية للمدير بس");
            return;
        }
        toast("بعمل نسخة على درايف…");
        final String url = DriveScript.url(local("backupUrl"));
        final String secret = DriveScript.secret(local("backupSecret"));
        Fb.run(new Runnable() {
            @Override
            public void run() {
                String name = null;
                String error = null;
                try {
                    name = DriveScript.backupNow(url, secret);
                } catch (Exception e) {
                    error = e.getMessage() == null ? "النسخة فشلت" : e.getMessage();
                }
                final String fname = name;
                final String ferror = error;
                Fb.MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (ferror != null) {
                            localPut("lastScriptBackupUnconfirmed", "false");
                            Store.fire();
                            toast("ماتعملتش: " + ferror);
                            return;
                        }
                        localPut("lastScriptBackupAt", U.isoNow());
                        localPut("lastScriptBackupName", fname == null ? "" : fname);
                        localPut("lastScriptBackupUnconfirmed", "false");
                        Store.fire();
                        toast("اتعملت نسخة على درايف" + (fname == null || fname.isEmpty() ? "" : ": " + fname));
                    }
                });
            }
        });
    }

    @Override
    public void resetAll() {
    }

    @Override
    public void notifyEnable() {
    }

    @Override
    public void notifyTest() {
    }

    @Override
    public void notifySync() {
    }

    @Override
    public void forceUpdate() {
    }

    /* =====================================================================================
       users — one read per 10 minutes, because Store never loads the collection
       ===================================================================================== */

    /* ---- نقطة الحضور (presenceText في الصفحة) ---- */

    @Override
    public String presence(String userId) {
        if (userId == null || userId.isEmpty()) return "";
        Map<String, Object> row = presenceRow(userId);
        if (row == null) return "مش فاتح — لسه مفتحش التطبيق";
        long at = presenceAt(row);
        if (at <= 0) return "مش فاتح — لسه مفتحش التطبيق";
        if (presenceLive(userId)) return "فاتح دلوقتي";
        String iso = U.s(row, "at");
        String when = iso.length() >= 16 ? U.dmy(iso) + " · " + U.time12(iso.substring(11, 16)) : "";
        return when.isEmpty() ? "مش فاتح" : "مش فاتح · آخر ظهور " + when;
    }

    @Override
    public boolean presenceLive(String userId) {
        Map<String, Object> row = presenceRow(userId);
        if (row == null) return false;
        Object online = row.get("online");
        if (Boolean.FALSE.equals(online)) return false;
        long at = presenceAt(row);
        return at > 0 && System.currentTimeMillis() - at <= 150000L;
    }

    private Map<String, Object> presenceRow(String id) {
        List<Map<String, Object>> rows = presenceRows();
        if (rows == null) return null;
        for (Map<String, Object> row : rows) {
            if (row != null && id.equals(U.s(row, "id"))) return row;
        }
        return null;
    }

    /** `at` ممكن يكون ISO من التطبيق أو Timestamp من الصفحة — الاتنين بيتحوّلوا لميلي. */
    private static long presenceAt(Map<String, Object> row) {
        String raw = U.s(row, "at");
        if (raw.isEmpty()) return 0L;
        try {
            return java.time.Instant.parse(raw).toEpochMilli();
        } catch (Exception e) {
            return 0L;
        }
    }

    private List<Map<String, Object>> presenceRows() {
        if (!Store.isAdmin()) return PRESENCE;
        long now = System.currentTimeMillis();
        if (PRESENCE != null && now - PRESENCE_AT < PRESENCE_TTL_MS) return PRESENCE;
        if (!PRESENCE_LOADING) {
            PRESENCE_LOADING = true;
            PRESENCE_AT = now;
            Fb.run(new Runnable() {
                @Override
                public void run() {
                    List<Map<String, Object>> got = null;
                    try {
                        got = Fb.listAll("presence");
                    } catch (Exception e) {
                        got = null;
                    }
                    final List<Map<String, Object>> fg = got;
                    Fb.MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            PRESENCE_LOADING = false;
                            if (fg == null) return;
                            PRESENCE = fg;
                            PRESENCE_AT = System.currentTimeMillis();
                            Store.fire();
                        }
                    });
                }
            });
        }
        return PRESENCE;
    }

    private List<Map<String, Object>> userRows() {
        if (!Store.isAdmin()) {
            return new ArrayList<Map<String, Object>>();   // the page's card is admin-only anyway
        }
        String uid = Fb.uid() == null ? "" : Fb.uid();
        if (!uid.equals(USERS_UID)) {
            USERS = null;                                     // a different account: never reuse the list
            USERS_AT = 0L;
            USERS_NEXT_TRY = 0L;
            USERS_UID = uid;
        }
        // Store هي المصدر: loadUsers() بتحمّل users في Store.D، فمفيش كاشين لنفس القايمة
        List<Map<String, Object>> fromStore = Store.users();
        if (!fromStore.isEmpty()) {
            USERS = fromStore;
            USERS_AT = System.currentTimeMillis();
            USERS_NEXT_TRY = 0L;
            return new ArrayList<Map<String, Object>>(fromStore);
        }
        List<Map<String, Object>> cur = USERS;
        long now = System.currentTimeMillis();
        boolean stale = cur == null || now - USERS_AT > USERS_TTL_MS;
        if (stale && now >= USERS_NEXT_TRY) {
            loadUsers();
        }
        return cur == null ? new ArrayList<Map<String, Object>>() : new ArrayList<Map<String, Object>>(cur);
    }

    private static void loadUsers() {
        if (USERS_LOADING) {
            return;
        }
        USERS_LOADING = true;
        Fb.run(new Runnable() {
            @Override
            public void run() {
                List<Map<String, Object>> got = null;
                try {
                    got = Fb.listAll("users");
                } catch (Exception e) {
                    got = null;
                }
                final List<Map<String, Object>> fg = got;
                Fb.MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        USERS_LOADING = false;
                        if (fg == null) {
                            USERS_NEXT_TRY = System.currentTimeMillis() + USERS_RETRY_MS;
                            return;                        // the shell keeps the last list it had
                        }
                        USERS = fg;
                        USERS_AT = System.currentTimeMillis();
                        USERS_NEXT_TRY = 0L;
                        Store.fire();                      // the shell re-renders with the real list
                    }
                });
            }
        });
    }

    /** Keeps the cached list in step with a successful write, so the row moves immediately. */
    private static void mergeUser(String id, Map<String, Object> body) {
        List<Map<String, Object>> cur = USERS;
        if (cur == null) {
            return;
        }
        synchronized (SettingsStoreData.class) {
            for (Map<String, Object> row : cur) {
                if (row != null && id.equals(U.s(row, "id"))) {
                    row.putAll(body);
                    return;
                }
            }
        }
    }

    private static void dropUser(String id) {
        List<Map<String, Object>> cur = USERS;
        if (cur == null) {
            return;
        }
        synchronized (SettingsStoreData.class) {
            for (int i = 0; i < cur.size(); i++) {
                Map<String, Object> row = cur.get(i);
                if (row != null && id.equals(U.s(row, "id"))) {
                    cur.remove(i);
                    return;
                }
            }
        }
    }

    private void deleteUser(final SettingsPage.User user, final String done) {
        if (user == null || user.id.isEmpty()) {
            return;
        }
        if ("admin".equals(user.role)) {
            toast("مينفعش تمسح حساب المدير");   // app.js:4633
            return;
        }
        Store.remove("users", user.id, new Store.After() {
            @Override
            public void done(boolean success, String error) {
                if (!success) {
                    toast(error);
                    return;
                }
                dropUser(user.id);
                toast(done);
            }
        });
    }

    /* =====================================================================================
       The late window, the document coercions, and the device-local settings
       ===================================================================================== */

    /** clinic.overdueDays → clinic.settings.overdueDays → me.overdueDays → 7. */
    private static int windowDays() {
        double v = U.n(Store.clinic, "overdueDays");
        if (v <= 0) {
            Map<String, Object> nested = nested(Store.clinic, "settings");
            if (nested != null) {
                v = U.n(nested, "overdueDays");
            }
        }
        if (v <= 0) {
            v = U.n(Store.me, "overdueDays");
        }
        return v > 0 ? (int) Math.round(v) : DEFAULT_OVERDUE_DAYS;
    }

    private static Map<String, Object> nested(Map<String, Object> doc, String key) {
        if (doc == null) {
            return null;
        }
        Object v = doc.get(key);
        if (v instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) v;
            return m;
        }
        return null;
    }

    /** The page's {@code x !== false} for an account flag: only an explicit false is off. */
    private static boolean active(Map<String, Object> row) {
        Object v = row.get("active");
        if (v == null) {
            return true;
        }
        if (v instanceof Boolean) {
            return ((Boolean) v).booleanValue();
        }
        return !"false".equals(String.valueOf(v).trim());
    }

    private static Map<String, Boolean> perms(Map<String, Object> row) {
        Map<String, Boolean> out = new LinkedHashMap<String, Boolean>();
        Object raw = row.get("perms");
        if (raw instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) raw).entrySet()) {
                if (e.getKey() == null) {
                    continue;
                }
                Object v = e.getValue();
                out.put(String.valueOf(e.getKey()),
                        Boolean.valueOf(Boolean.TRUE.equals(v) || "true".equals(String.valueOf(v))));
            }
        }
        return out;
    }

    /** The injected map first (the shell's own home), then SharedPreferences, then "". */
    private String local(String key) {
        if (localSettings != null && localSettings.containsKey(key)) {
            Object v = localSettings.get(key);
            return v == null ? "" : String.valueOf(v);
        }
        SharedPreferences p = prefs();
        if (p == null) {
            return "";
        }
        return p.getString(key, "");
    }

    private void localPut(String key, String value) {
        SharedPreferences p = prefs();
        if (p != null) {
            p.edit().putString(key, value).apply();
        }
        if (localSettings != null) {
            try {
                localSettings.put(key, value);
            } catch (RuntimeException ignored) {
                // an immutable map from the shell: the prefs copy above is the one that persists
            }
        }
    }

    private SharedPreferences prefs() {
        return ctx == null ? null : ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static boolean truthy(String raw) {
        String s = raw == null ? "" : raw.trim();
        return "true".equalsIgnoreCase(s) || "1".equals(s);
    }

    /** millis from a stored number or an ISO-8601 stamp; 0 when there is none (Settings: 0 = null). */
    private static long millis(String raw) {
        if (raw == null) {
            return 0L;
        }
        String s = raw.trim();
        if (s.isEmpty() || "null".equals(s)) {
            return 0L;
        }
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException ignored) {
            // fall through to the date forms
        }
        try {
            return Instant.parse(s).toEpochMilli();
        } catch (RuntimeException ignored) {
            // try an offset form such as 2026-12-22T12:51:39+02:00
        }
        try {
            return OffsetDateTime.parse(s).toInstant().toEpochMilli();
        } catch (RuntimeException ignored) {
            return 0L;
        }
    }

    private void toast(String message) {
        if (ctx != null && message != null && !message.isEmpty()) {
            U.toast(ctx, message);
        }
    }
}
