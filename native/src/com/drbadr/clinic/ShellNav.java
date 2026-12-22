package com.drbadr.clinic;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * الشاشات اللي في الصفحة بتتفتح جوه #view — التوب بار والشريط اللي تحت بيفضلوا.
 * هنا بنعمل نفس الحاجة: شريط تاب تحت الشاشة، والدوسة بترجّع للشل على التاب المطلوب.
 */
public final class ShellNav {

    private static final int[] IDS = {R.id.pnavHome, R.id.pnavBookings, R.id.pnavPatients, R.id.pnavReports, R.id.pnavMore};
    private static final int[] TABS = {MainActivity.T_HOME, MainActivity.T_BOOKINGS, MainActivity.T_PATIENTS,
            MainActivity.T_REPORTS, -1};

    private ShellNav() { }

    /** active = التاب اللي الشاشة دي بتخصّه، أو -1 لو مش تاب. */
    public static void attach(final Activity a, int active) {
        View bar = a.findViewById(R.id.pnavBar);
        if (bar == null) return;
        for (int i = 0; i < IDS.length; i++) {
            final int target = TABS[i];
            final int idx = i;
            View item = a.findViewById(IDS[i]);
            if (item == null) continue;
            boolean on = target >= 0 && target == active;
            int color = on ? Skin.PRIMARY_DARK : Skin.MUTED;
            ImageView ic = a.findViewById(iconId(i));
            TextView tx = a.findViewById(labelId(i));
            if (ic != null) ic.setColorFilter(color);
            if (tx != null) {
                tx.setTextColor(color);
                tx.setTypeface(U.cairo(a, on ? 700 : 400));
            }
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (target < 0) {
                        // «المزيد» = الدرج؛ بنرجع للشل وبنفتحه
                        back(a, -1, true);
                        return;
                    }
                    back(a, target, false);
                }
            });
        }
    }

    private static void back(Activity a, int tab, boolean openDrawer) {
        Intent i = new Intent(a, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.putExtra("tab", tab);
        if (openDrawer) i.putExtra("drawer", true);
        a.startActivity(i);
        a.finish();
    }

    private static int iconId(int i) {
        switch (i) {
            case 0: return R.id.pnavHomeIc;
            case 1: return R.id.pnavBookingsIc;
            case 2: return R.id.pnavPatientsIc;
            case 3: return R.id.pnavReportsIc;
            default: return R.id.pnavMoreIc;
        }
    }

    private static int labelId(int i) {
        switch (i) {
            case 0: return R.id.pnavHomeTx;
            case 1: return R.id.pnavBookingsTx;
            case 2: return R.id.pnavPatientsTx;
            case 3: return R.id.pnavReportsTx;
            default: return R.id.pnavMoreTx;
        }
    }
}
