package com.drbadr.clinic;

import android.graphics.Path;

/** قارئ مسارات SVG صغير: بيحوّل d بتاع أيقونات الصفحة لـ Path من غير أي مكتبة زيادة. */
public final class SvgPath {
    private final String d;
    private int i;
    private final Path path = new Path();
    private double cx;
    private double cy;
    private double sx;
    private double sy;
    private char cmd;
    private double lastCtrlX;
    private double lastCtrlY;
    private boolean hasCtrl;

    private SvgPath(String d) {
        this.d = d;
    }

    public static Path parse(String d) {
        SvgPath p = new SvgPath(d);
        p.run();
        return p.path;
    }

    private void skip() {
        while (i < d.length()) {
            char ch = d.charAt(i);
            if (ch == ' ' || ch == ',' || ch == '\n' || ch == '\r' || ch == '\t') {
                i++;
            } else {
                return;
            }
        }
    }

    private boolean atCommand() {
        skip();
        if (i >= d.length()) {
            return false;
        }
        return "MmLlHhVvCcSsQqTtAaZz".indexOf(d.charAt(i)) >= 0;
    }

    private double num() {
        skip();
        int start = i;
        if (i < d.length() && (d.charAt(i) == '+' || d.charAt(i) == '-')) {
            i++;
        }
        while (i < d.length() && Character.isDigit(d.charAt(i))) {
            i++;
        }
        if (i < d.length() && d.charAt(i) == '.') {
            i++;
            while (i < d.length() && Character.isDigit(d.charAt(i))) {
                i++;
            }
        }
        if (i < d.length() && (d.charAt(i) == 'e' || d.charAt(i) == 'E')) {
            int save = i;
            i++;
            if (i < d.length() && (d.charAt(i) == '+' || d.charAt(i) == '-')) {
                i++;
            }
            int ds = i;
            while (i < d.length() && Character.isDigit(d.charAt(i))) {
                i++;
            }
            if (i == ds) {
                i = save;
            }
        }
        if (i == start) {
            throw new IllegalArgumentException("bad number at " + start);
        }
        return Double.parseDouble(d.substring(start, i));
    }

    private void run() {
        int guard = 0;
        try {
            while (guard++ < 5000) {
                if (atCommand()) {
                    cmd = d.charAt(i++);
                } else if (i >= d.length()) {
                    break;
                }
                char c = Character.toUpperCase(cmd);
                boolean rel = Character.isLowerCase(cmd);
                if (c == 'M') {
                    double x = num();
                    double y = num();
                    if (rel) {
                        x += cx;
                        y += cy;
                    }
                    cx = x;
                    cy = y;
                    sx = x;
                    sy = y;
                    path.moveTo((float) cx, (float) cy);
                    cmd = rel ? 'l' : 'L';
                    hasCtrl = false;
                } else if (c == 'L') {
                    double x = num();
                    double y = num();
                    if (rel) {
                        x += cx;
                        y += cy;
                    }
                    cx = x;
                    cy = y;
                    path.lineTo((float) cx, (float) cy);
                    hasCtrl = false;
                } else if (c == 'H') {
                    double x = num();
                    if (rel) {
                        x += cx;
                    }
                    cx = x;
                    path.lineTo((float) cx, (float) cy);
                    hasCtrl = false;
                } else if (c == 'V') {
                    double y = num();
                    if (rel) {
                        y += cy;
                    }
                    cy = y;
                    path.lineTo((float) cx, (float) cy);
                    hasCtrl = false;
                } else if (c == 'C') {
                    double x1 = num();
                    double y1 = num();
                    double x2 = num();
                    double y2 = num();
                    double x = num();
                    double y = num();
                    if (rel) {
                        x1 += cx;
                        y1 += cy;
                        x2 += cx;
                        y2 += cy;
                        x += cx;
                        y += cy;
                    }
                    path.cubicTo((float) x1, (float) y1, (float) x2, (float) y2,
                            (float) x, (float) y);
                    lastCtrlX = x2;
                    lastCtrlY = y2;
                    hasCtrl = true;
                    cx = x;
                    cy = y;
                } else if (c == 'S') {
                    double x2 = num();
                    double y2 = num();
                    double x = num();
                    double y = num();
                    if (rel) {
                        x2 += cx;
                        y2 += cy;
                        x += cx;
                        y += cy;
                    }
                    double x1 = hasCtrl ? 2 * cx - lastCtrlX : cx;
                    double y1 = hasCtrl ? 2 * cy - lastCtrlY : cy;
                    path.cubicTo((float) x1, (float) y1, (float) x2, (float) y2,
                            (float) x, (float) y);
                    lastCtrlX = x2;
                    lastCtrlY = y2;
                    hasCtrl = true;
                    cx = x;
                    cy = y;
                } else if (c == 'Q') {
                    double x1 = num();
                    double y1 = num();
                    double x = num();
                    double y = num();
                    if (rel) {
                        x1 += cx;
                        y1 += cy;
                        x += cx;
                        y += cy;
                    }
                    path.quadTo((float) x1, (float) y1, (float) x, (float) y);
                    lastCtrlX = x1;
                    lastCtrlY = y1;
                    hasCtrl = true;
                    cx = x;
                    cy = y;
                } else if (c == 'T') {
                    double x = num();
                    double y = num();
                    if (rel) {
                        x += cx;
                        y += cy;
                    }
                    double x1 = hasCtrl ? 2 * cx - lastCtrlX : cx;
                    double y1 = hasCtrl ? 2 * cy - lastCtrlY : cy;
                    path.quadTo((float) x1, (float) y1, (float) x, (float) y);
                    lastCtrlX = x1;
                    lastCtrlY = y1;
                    hasCtrl = true;
                    cx = x;
                    cy = y;
                } else if (c == 'A') {
                    double rx = num();
                    double ry = num();
                    double rot = num();
                    boolean large = num() != 0;
                    boolean sweep = num() != 0;
                    double x = num();
                    double y = num();
                    if (rel) {
                        x += cx;
                        y += cy;
                    }
                    arcTo(rx, ry, rot, large, sweep, x, y);
                    cx = x;
                    cy = y;
                    hasCtrl = false;
                } else if (c == 'Z') {
                    path.close();
                    cx = sx;
                    cy = sy;
                    hasCtrl = false;
                } else {
                    return;
                }
            }
        } catch (RuntimeException ignored) {
            // مسار مش مفهوم، بنرسم اللي اتقرأ لحد هنا بدل ما نكسر الشاشة
        }
    }

    /** قوس SVG (A) → منحنيات cubic، تحويل نقطة-لنقطة لمركز-لنقطة. */
    private void arcTo(double rx, double ry, double rotDeg, boolean large, boolean sweep,
                       double x2, double y2) {
        if (rx == 0 || ry == 0) {
            path.lineTo((float) x2, (float) y2);
            return;
        }
        double phi = Math.toRadians(rotDeg);
        double cosP = Math.cos(phi);
        double sinP = Math.sin(phi);
        double dx2 = (cx - x2) / 2d;
        double dy2 = (cy - y2) / 2d;
        double x1p = cosP * dx2 + sinP * dy2;
        double y1p = -sinP * dx2 + cosP * dy2;
        double rxAbs = Math.abs(rx);
        double ryAbs = Math.abs(ry);
        double lam = (x1p * x1p) / (rxAbs * rxAbs) + (y1p * y1p) / (ryAbs * ryAbs);
        if (lam > 1d) {
            double k = Math.sqrt(lam);
            rxAbs *= k;
            ryAbs *= k;
        }
        double num = rxAbs * rxAbs * ryAbs * ryAbs
                - rxAbs * rxAbs * y1p * y1p - ryAbs * ryAbs * x1p * x1p;
        double den = rxAbs * rxAbs * y1p * y1p + ryAbs * ryAbs * x1p * x1p;
        double co = den == 0d ? 0d
                : (large != sweep ? 1d : -1d) * Math.sqrt(Math.max(0d, num / den));
        double cxp = co * rxAbs * y1p / ryAbs;
        double cyp = -co * ryAbs * x1p / rxAbs;
        double cxx = cosP * cxp - sinP * cyp + (cx + x2) / 2d;
        double cyy = sinP * cxp + cosP * cyp + (cy + y2) / 2d;
        double ux = (x1p - cxp) / rxAbs;
        double uy = (y1p - cyp) / ryAbs;
        double vx = (-x1p - cxp) / rxAbs;
        double vy = (-y1p - cyp) / ryAbs;
        double t1 = Math.atan2(uy, ux);
        double dt = Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy);
        if (!sweep && dt > 0) {
            dt -= 2 * Math.PI;
        } else if (sweep && dt < 0) {
            dt += 2 * Math.PI;
        }
        int n = Math.max(1, (int) Math.ceil(Math.abs(dt) / (Math.PI / 2)));
        double step = dt / n;
        double k = 4d / 3d * Math.tan(step / 4d);
        double t = t1;
        double px = cx;
        double py = cy;
        for (int seg = 0; seg < n; seg++) {
            double c1x = px - k * rxAbs * Math.sin(t) * cosP - k * ryAbs * Math.cos(t) * sinP;
            double c1y = py - k * rxAbs * Math.sin(t) * sinP + k * ryAbs * Math.cos(t) * cosP;
            double t2 = t + step;
            double ex = cxx + rxAbs * Math.cos(t2) * cosP - ryAbs * Math.sin(t2) * sinP;
            double ey = cyy + rxAbs * Math.cos(t2) * sinP + ryAbs * Math.sin(t2) * cosP;
            double c2x = ex + k * rxAbs * Math.sin(t2) * cosP + k * ryAbs * Math.cos(t2) * sinP;
            double c2y = ey + k * rxAbs * Math.sin(t2) * sinP - k * ryAbs * Math.cos(t2) * cosP;
            path.cubicTo((float) c1x, (float) c1y, (float) c2x, (float) c2y,
                    (float) ex, (float) ey);
            t = t2;
            px = ex;
            py = ey;
        }
    }
}
