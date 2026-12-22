package com.drbadr.clinic;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The app's route and navigation contract.
 *
 * The first ten entries are the live page's ROUTES array in its exact order.
 * Drawer and bottom-bar membership are flags on those rows, not second lists.
 * The hidden patient and prescription screens and the authentication screens
 * live in the same registry, but are not drawer items.
 *
 * Access is based on the live page's can(permission) rule. Admin access is
 * included explicitly, and an assistant's current permission grant is honored.
 * The assistant-money flag records what the current page exposes with the
 * default assistant permissions. It is informational, not an access rule.
 *
 * A view route resolves to a ViewFactory for the host to call. An Activity
 * route resolves to an explicit Intent. Child routes return to their actual
 * caller: the host must retain the caller route and its extras for view
 * children; Android's activity back stack returns for Activity children.
 */
public final class Routes {
    private Routes() { }

    public static final String PACKAGE_NAME = "com.drbadr.clinic";

    public static final class Id {
        private Id() { }
        public static final String DASHBOARD = "dashboard";
        public static final String BOOKINGS = "bookings";
        public static final String PATIENTS = "patients";
        public static final String ACCOUNTS = "accounts";
        public static final String EXPENSES = "expenses";
        public static final String SUPPLIES = "supplies";
        public static final String PRESCRIPTIONS = "prescriptions";
        public static final String REPORTS = "reports";
        public static final String SETTINGS = "settings";
        public static final String NOTIFICATIONS = "notifications";
        public static final String PATIENT = "patient";
        public static final String PRESCRIPTION = "prescription";
        public static final String LOGIN = "login";
        public static final String ASSISTANT_SIGNUP = "assistant-signup";
    }

    /** Permission keys from app.js ALL_PERMS. CHECKIN is shown in settings but is not a route gate. */
    public static final class Permission {
        private Permission() { }
        public static final String BOOK = "book";
        public static final String CHECKIN = "checkin";
        public static final String PATIENTS = "patients";
        public static final String ACCOUNTS = "accounts";
        public static final String REPORTS = "reports";
        public static final String PRICES = "prices";
        public static final String EXPENSES = "expenses";
        public static final String PRESCRIBE = "prescribe";
        public static final String DELETE = "delete";
        public static final String SETTINGS = "settings";
    }

    public static final String EXTRA_PATIENT_ID = "patientId";
    public static final String MORE_ACTION_OPEN_DRAWER = "open-drawer";
    public static final String MORE_LABEL = "المزيد";

    public enum Kind { VIEW, ACTIVITY }
    public enum BackBehavior { ROOT, RETURN_TO_CALLER }
    public enum BadgeSource { NONE, OVERDUE_COUNT, SUPPLIES_COUNT }

    /** The host implements these once and supplies its data/callback wiring. */
    public interface ViewHost {
        View createDashboard(Bundle extras);
        View createBookings(Bundle extras);
        View createAccounts(Bundle extras);
        View createExpenses(Bundle extras);
        View createSupplies(Bundle extras);
        View createPrescriptions(Bundle extras);
        View createSettings(Bundle extras);
        View createNotifications(Bundle extras);
        View createPrescriptionForm(Bundle extras);
    }

    /** A view-route factory. MainActivity calls it after resolve succeeds. */
    public interface ViewFactory {
        View create(ViewHost host, Bundle extras);
    }

    /** An Activity-route factory. */
    public interface IntentFactory {
        Intent create(Context context, Bundle extras);
    }

    public static final class MoreAction {
        public final String id = MORE_ACTION_OPEN_DRAWER;
        public final String title = MORE_LABEL;
        private MoreAction() { }
    }

    public static final MoreAction MORE_ACTION = new MoreAction();

    public static final class Route {
        public final String id;
        public final String title;
        public final String permission;
        /** Renderer or Activity class name, as supplied by the screen owners. */
        public final String implementation;
        public final String icon;
        public final Kind kind;
        public final BackBehavior backBehavior;
        /** Fixed parent only for signup. Null on patient/prescription means the actual caller. */
        public final String parentRoute;
        public final boolean pageRoute;
        public final int drawerOrder;
        public final int bottomOrder;
        public final BadgeSource badgeSource;
        public final boolean moneyVisibleToAssistant;
        public final IntentFactory intentFactory;
        public final ViewFactory viewFactory;

        private Route(String id, String title, String permission, String implementation,
                      String icon, Kind kind, BackBehavior backBehavior, String parentRoute,
                      boolean pageRoute, int drawerOrder, int bottomOrder,
                      BadgeSource badgeSource, boolean moneyVisibleToAssistant,
                      IntentFactory intentFactory, ViewFactory viewFactory) {
            this.id = id;
            this.title = title;
            this.permission = permission;
            this.implementation = implementation;
            this.icon = icon;
            this.kind = kind;
            this.backBehavior = backBehavior;
            this.parentRoute = parentRoute;
            this.pageRoute = pageRoute;
            this.drawerOrder = drawerOrder;
            this.bottomOrder = bottomOrder;
            this.badgeSource = badgeSource;
            this.moneyVisibleToAssistant = moneyVisibleToAssistant;
            this.intentFactory = intentFactory;
            this.viewFactory = viewFactory;
            if (kind == Kind.ACTIVITY && (intentFactory == null || viewFactory != null)) {
                throw new IllegalArgumentException("Activity route must have only an IntentFactory: " + id);
            }
            if (kind == Kind.VIEW && (viewFactory == null || intentFactory != null)) {
                throw new IllegalArgumentException("View route must have only a ViewFactory: " + id);
            }
        }

        public boolean needsActivity() { return kind == Kind.ACTIVITY; }
        public boolean isRoot() { return backBehavior == BackBehavior.ROOT; }
    }

    /** Exactly one destination is populated: intent for Activities, viewFactory for views. */
    public static final class RouteResolution {
        public final Route route;
        public final Intent intent;
        public final ViewFactory viewFactory;

        private RouteResolution(Route route, Intent intent, ViewFactory viewFactory) {
            if ((intent == null) == (viewFactory == null)) {
                throw new IllegalArgumentException("Resolution must contain exactly one destination");
            }
            this.route = route;
            this.intent = intent;
            this.viewFactory = viewFactory;
        }

        public boolean needsActivity() { return intent != null; }
    }

    private enum ViewTarget {
        DASHBOARD {
            @Override View build(ViewHost h, Bundle e) { return h.createDashboard(e); }
        },
        BOOKINGS {
            @Override View build(ViewHost h, Bundle e) { return h.createBookings(e); }
        },
        ACCOUNTS {
            @Override View build(ViewHost h, Bundle e) { return h.createAccounts(e); }
        },
        EXPENSES {
            @Override View build(ViewHost h, Bundle e) { return h.createExpenses(e); }
        },
        SUPPLIES {
            @Override View build(ViewHost h, Bundle e) { return h.createSupplies(e); }
        },
        PRESCRIPTIONS {
            @Override View build(ViewHost h, Bundle e) { return h.createPrescriptions(e); }
        },
        SETTINGS {
            @Override View build(ViewHost h, Bundle e) { return h.createSettings(e); }
        },
        NOTIFICATIONS {
            @Override View build(ViewHost h, Bundle e) { return h.createNotifications(e); }
        },
        PRESCRIPTION_FORM {
            @Override View build(ViewHost h, Bundle e) { return h.createPrescriptionForm(e); }
        };

        abstract View build(ViewHost host, Bundle extras);
    }

    private static ViewFactory viewFactory(final ViewTarget target) {
        return new ViewFactory() {
            @Override public View create(ViewHost host, Bundle extras) {
                return host == null ? null : target.build(host, extras);
            }
        };
    }

    private static IntentFactory activityFactory(final String className) {
        return new IntentFactory() {
            @Override public Intent create(Context context, Bundle extras) {
                if (context == null) return null;
                Intent intent = new Intent();
                intent.setClassName(context, PACKAGE_NAME + "." + className);
                if (extras != null) intent.putExtras(new Bundle(extras));
                return intent;
            }
        };
    }

    private static Route view(String id, String title, String permission, String implementation,
                              String icon, int drawerOrder, int bottomOrder, BadgeSource badge,
                              boolean moneyVisibleToAssistant, BackBehavior back, String parent,
                              ViewTarget factoryTarget) {
        return new Route(id, title, permission, implementation, icon, Kind.VIEW, back, parent,
                drawerOrder >= 0, drawerOrder, bottomOrder, badge, moneyVisibleToAssistant,
                null, viewFactory(factoryTarget));
    }

    private static Route activity(String id, String title, String permission, String implementation,
                                  String icon, int drawerOrder, int bottomOrder, BadgeSource badge,
                                  boolean moneyVisibleToAssistant, BackBehavior back, String parent,
                                  String className, boolean pageRoute) {
        return new Route(id, title, permission, implementation, icon, Kind.ACTIVITY, back, parent,
                pageRoute, drawerOrder, bottomOrder, badge, moneyVisibleToAssistant,
                activityFactory(className), null);
    }

    private static final List<Route> ROUTES;
    private static final Map<String, Route> BY_ID;
    private static final List<String> PERMISSION_KEYS;

    static {
        List<Route> routes = new ArrayList<Route>();
        // The live page's ROUTES order. Drawer order and BOTTOM membership live on these rows.
        routes.add(view(Id.DASHBOARD, "الرئيسية", null, "HomeTop + HomeCards", "home",
                0, 0, BadgeSource.NONE, false, BackBehavior.ROOT, null, ViewTarget.DASHBOARD));
        routes.add(view(Id.BOOKINGS, "الحجوزات", Permission.BOOK, "BookingsTab", "calendar",
                1, 1, BadgeSource.NONE, true, BackBehavior.ROOT, null, ViewTarget.BOOKINGS));
        routes.add(activity(Id.PATIENTS, "المرضى", Permission.PATIENTS, "PatientsActivity", "tooth",
                2, 2, BadgeSource.NONE, true, BackBehavior.ROOT, null,
                "PatientsActivity", true));
        routes.add(view(Id.ACCOUNTS, "الحسابات", Permission.ACCOUNTS, "AccountsTab", "wallet",
                3, -1, BadgeSource.OVERDUE_COUNT, false, BackBehavior.ROOT, null, ViewTarget.ACCOUNTS));
        routes.add(view(Id.EXPENSES, "المصروفات", Permission.EXPENSES, "ExpensesTab", "receipt",
                4, -1, BadgeSource.NONE, false, BackBehavior.ROOT, null, ViewTarget.EXPENSES));
        routes.add(view(Id.SUPPLIES, "مستلزمات العيادة", Permission.EXPENSES, "SuppliesTab", "box",
                5, -1, BadgeSource.SUPPLIES_COUNT, false, BackBehavior.ROOT, null, ViewTarget.SUPPLIES));
        routes.add(view(Id.PRESCRIPTIONS, "الروشتات", Permission.PRESCRIBE, "RxListTab", "pill",
                6, -1, BadgeSource.NONE, false, BackBehavior.ROOT, null, ViewTarget.PRESCRIPTIONS));
        routes.add(activity(Id.REPORTS, "التقارير", Permission.REPORTS, "ReportActivity", "chart",
                7, 3, BadgeSource.NONE, false, BackBehavior.ROOT, null,
                "ReportActivity", true));
        routes.add(view(Id.SETTINGS, "الإعدادات", Permission.SETTINGS, "SettingsRoute", "gear",
                9, -1, BadgeSource.NONE, false, BackBehavior.ROOT, null, ViewTarget.SETTINGS));
        routes.add(view(Id.NOTIFICATIONS, "الإشعارات", null, "NotificationsTab", "bell",
                8, -1, BadgeSource.NONE, false, BackBehavior.ROOT, null, ViewTarget.NOTIFICATIONS));

        // Page routes outside the drawer. Back returns to the route that actually opened them.
        routes.add(activity(Id.PATIENT, "ملف المريض", Permission.PATIENTS, "PatientActivity", null,
                -1, -1, BadgeSource.NONE, false, BackBehavior.RETURN_TO_CALLER, null,
                "PatientActivity", false));
        routes.add(view(Id.PRESCRIPTION, "الروشتة", Permission.PRESCRIBE,
                "ClinicDialogs.buildPrescriptionForm", null, -1, -1, BadgeSource.NONE,
                false, BackBehavior.RETURN_TO_CALLER, null, ViewTarget.PRESCRIPTION_FORM));

        // Authentication routes are outside the page navigation; signup is a login child.
        routes.add(activity(Id.LOGIN, "تسجيل الدخول", null, "LoginActivity", null,
                -1, -1, BadgeSource.NONE, false, BackBehavior.ROOT, null,
                "LoginActivity", false));
        routes.add(activity(Id.ASSISTANT_SIGNUP, "تسجيل مساعد جديد", null,
                "AssistantSignupActivity", null, -1, -1, BadgeSource.NONE, false,
                BackBehavior.RETURN_TO_CALLER, Id.LOGIN, "AssistantSignupActivity", false));

        ROUTES = Collections.unmodifiableList(routes);
        Map<String, Route> byId = new LinkedHashMap<String, Route>();
        for (Route route : ROUTES) {
            if (byId.put(route.id, route) != null) {
                throw new IllegalStateException("Duplicate route: " + route.id);
            }
        }
        BY_ID = Collections.unmodifiableMap(byId);

        List<String> perms = new ArrayList<String>();
        perms.add(Permission.BOOK);
        perms.add(Permission.CHECKIN);
        perms.add(Permission.PATIENTS);
        perms.add(Permission.ACCOUNTS);
        perms.add(Permission.REPORTS);
        perms.add(Permission.PRICES);
        perms.add(Permission.EXPENSES);
        perms.add(Permission.PRESCRIBE);
        perms.add(Permission.DELETE);
        perms.add(Permission.SETTINGS);
        PERMISSION_KEYS = Collections.unmodifiableList(perms);
    }

    /** All ten page routes in app.js ROUTES order, including entries hidden by permissions. */
    public static List<Route> pageRoutes() {
        List<Route> result = new ArrayList<Route>();
        for (Route route : ROUTES) if (route.pageRoute) result.add(route);
        return Collections.unmodifiableList(result);
    }

    /** All registered routes, including child and authentication routes. */
    public static List<Route> allRoutes() { return ROUTES; }

    /** Routes visible in the drawer, in the page's order and filtered through current permissions. */
    public static List<Route> drawerRoutes() {
        List<Route> result = new ArrayList<Route>();
        for (Route route : ROUTES) {
            if (route.drawerOrder >= 0 && canOpen(route)) result.add(route);
        }
        // الترتيب بقى من الرقم، مش من ترتيب السطور — عشان الإعدادات تفضل آخر حاجة
        Collections.sort(result, new java.util.Comparator<Route>() {
            @Override public int compare(Route a, Route b) { return a.drawerOrder - b.drawerOrder; }
        });
        return Collections.unmodifiableList(result);
    }

    /** The four page BOTTOM routes in their page order, filtered like the drawer. */
    public static List<Route> bottomRoutes() {
        List<Route> result = new ArrayList<Route>();
        for (Route route : ROUTES) {
            if (route.bottomOrder >= 0 && canOpen(route)) result.add(route);
        }
        return Collections.unmodifiableList(result);
    }

    /** The non-route fifth bottom-bar action. */
    public static MoreAction moreAction() { return MORE_ACTION; }

    public static List<String> permissionKeys() { return PERMISSION_KEYS; }

    public static Route get(String routeId) {
        return routeId == null ? null : BY_ID.get(routeId);
    }

    public static boolean isRoot(String routeId) {
        Route route = get(routeId);
        return route != null && route.isRoot();
    }

    /** The top-bar bell and accounts drawer badge share this route's badge source. */
    public static BadgeSource topBarBellBadgeSource() {
        Route accounts = get(Id.ACCOUNTS);
        return accounts == null ? BadgeSource.NONE : accounts.badgeSource;
    }

    public static boolean canOpen(Route route) {
        if (route == null) return false;
        if (route.permission == null) return true;
        return Store.isAdmin() || Store.can(route.permission);
    }

    /**
     * Resolve a route after applying its permission gate. Returns null for an
     * unknown route or a route the current user cannot open.
     */
    public static RouteResolution resolve(Context context, String routeId, Bundle extras) {
        if (context == null) return null;
        Route route = get(routeId);
        if (route == null || !canOpen(route)) return null;
        Bundle safeExtras = extras == null ? new Bundle() : new Bundle(extras);
        if (route.kind == Kind.ACTIVITY) {
            return new RouteResolution(route, route.intentFactory.create(context, safeExtras), null);
        }
        return new RouteResolution(route, null, route.viewFactory);
    }
}
