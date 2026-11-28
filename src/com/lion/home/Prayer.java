package com.lion.home;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Prayer times worked out on the TV (no internet). Moroccan Ministry of Habous method:
 * Fajr at the sun 19 deg below the horizon, Isha at 17 deg, Asr when a shadow equals its object plus its noon shadow (Shafi'i),
 * Dhuhr and Maghrib 5 minutes after noon and sunset, as the Ministry's timetables do. Per-prayer adjustments in minutes on top.
 */
final class Prayer {
    static final String[] NAMES = {"Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha"};
    static final String[] AR = {"الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"};

    // cities the phone page offers: name, latitude, longitude, elevation (m)
    static final Object[][] CITIES = {
        {"Marrakech", 31.6295, -7.9811, 460}, {"Casablanca", 33.5731, -7.5898, 50}, {"Rabat", 34.0209, -6.8416, 50},
        {"Fès", 34.0181, -5.0078, 410}, {"Tanger", 35.7595, -5.8340, 20}, {"Agadir", 30.4278, -9.5981, 30},
        {"Meknès", 33.8935, -5.5473, 550}, {"Oujda", 34.6814, -1.9086, 470}, {"Kénitra", 34.2610, -6.5802, 20},
        {"Tétouan", 35.5785, -5.3684, 90}, {"Safi", 32.2994, -9.2372, 20}, {"El Jadida", 33.2316, -8.5007, 20},
        {"Béni Mellal", 32.3373, -6.3498, 620}, {"Nador", 35.1681, -2.9335, 10}, {"Laâyoune", 27.1253, -13.1625, 60},
        {"Essaouira", 31.5085, -9.7595, 10}, {"Ouarzazate", 30.9189, -6.8934, 1150}, {"Errachidia", 31.9314, -4.4249, 1040},
        {"Dakhla", 23.6848, -15.9580, 10}, {"Taza", 34.2100, -4.0100, 510}, {"Khouribga", 32.8811, -6.9063, 790},
        {"Settat", 33.0010, -7.6166, 370}, {"Larache", 35.1932, -6.1557, 20}, {"Al Hoceïma", 35.2517, -3.9372, 30},
        {"Guelmim", 28.9870, -10.0574, 300}, {"Taroudant", 30.4703, -8.8770, 230}, {"Ifrane", 33.5228, -5.1106, 1650},
    };

    static double[] city(String name) {
        for (Object[] c : CITIES) if (((String) c[0]).equalsIgnoreCase(name))
            return new double[]{(Double) c[1], (Double) c[2], ((Integer) c[3]).doubleValue()};
        return new double[]{31.6295, -7.9811, 460};   // Marrakech
    }

    private static double rad(double d) { return Math.toRadians(d); }
    private static double deg(double r) { return Math.toDegrees(r); }
    private static double fix(double a, double b) { a = a - b * Math.floor(a / b); return a < 0 ? a + b : a; }

    /** sun declination (deg) and equation of time (hours) for a Julian day */
    private static double[] sun(double jd) {
        double D = jd - 2451545.0;
        double g = fix(357.529 + 0.98560028 * D, 360), q = fix(280.459 + 0.98564736 * D, 360);
        double L = fix(q + 1.915 * Math.sin(rad(g)) + 0.020 * Math.sin(rad(2 * g)), 360);
        double e = 23.439 - 0.00000036 * D;
        double RA = deg(Math.atan2(Math.cos(rad(e)) * Math.sin(rad(L)), Math.cos(rad(L)))) / 15;
        double eqt = q / 15 - fix(RA, 24);
        if (eqt > 12) eqt -= 24; if (eqt < -12) eqt += 24;
        double decl = deg(Math.asin(Math.sin(rad(e)) * Math.sin(rad(L))));
        return new double[]{decl, eqt};
    }

    /**
     * Minutes after local midnight for Fajr, Sunrise, Dhuhr, Asr, Maghrib, Isha on that calendar day.
     * adj: six per-prayer adjustments in minutes (may be null).
     */
    static int[] times(int y, int mo, int d, double lat, double lng, double elev, TimeZone tz, int[] adj) {
        // Julian day at local noon
        int Y = y, M = mo; if (M <= 2) { Y -= 1; M += 12; }
        double A = Math.floor(Y / 100.0), B = 2 - A + Math.floor(A / 4);
        double jd = Math.floor(365.25 * (Y + 4716)) + Math.floor(30.6001 * (M + 1)) + d + B - 1524.5;
        Calendar c = Calendar.getInstance(tz); c.clear(); c.set(y, mo - 1, d, 12, 0);
        double off = tz.getOffset(c.getTimeInMillis()) / 3600000.0;
        double base = jd - lng / 360.0;
        // iterate a few times with the sun's position at each event
        double[] t = {5, 6, 12, 13, 18, 18};
        for (int it = 0; it < 3; it++) {
            double[] r = new double[6];
            double riseAngle = 0.833;   // sea-level horizon, as the Ministry's tables (no altitude correction)
            r[2] = noon(base + t[2] / 24);
            r[3] = noon(base + t[3] / 24) + asrT(base + t[3] / 24, lat);
            // rise/set and twilight measured from noon
            double n0 = noon(base + t[0] / 24), n1 = noon(base + t[1] / 24), n4 = noon(base + t[4] / 24), n5 = noon(base + t[5] / 24);
            r[0] = n0 - angleT(base + t[0] / 24, 19, lat, true);
            r[1] = n1 - angleT(base + t[1] / 24, riseAngle, lat, true);
            r[4] = n4 + angleT(base + t[4] / 24, riseAngle, lat, false);
            r[5] = n5 + angleT(base + t[5] / 24, 17, lat, false);
            t = r;
        }
        int[] out = new int[6];
        int[] habous = {0, 0, 5, 0, 5, 0};   // Dhuhr and Maghrib: 5 min after noon / sunset
        for (int i = 0; i < 6; i++) {
            double h = t[i] + off - lng / 15;   // UT -> local clock
            double m = h * 60 + habous[i] + (adj != null && adj.length > i ? adj[i] : 0);
            out[i] = (int) Math.round(m);
        }
        return out;
    }

    /** solar noon in hours of "local mean time at longitude 0" (corrected later by -lng/15) */
    private static double noon(double jd) { return fix(12 - sun(jd)[1], 24); }

    /** hours from noon until the sun is `angle` deg below the horizon */
    private static double angleT(double jd, double angle, double lat, boolean before) {
        double decl = sun(jd)[0];
        double v = (-Math.sin(rad(angle)) - Math.sin(rad(decl)) * Math.sin(rad(lat))) / (Math.cos(rad(decl)) * Math.cos(rad(lat)));
        v = Math.max(-1, Math.min(1, v));
        return deg(Math.acos(v)) / 15;
    }

    /** hours from noon to Asr (shadow factor 1) */
    private static double asrT(double jd, double lat) {
        double decl = sun(jd)[0];
        double a = -deg(Math.atan(1 / (1 + Math.tan(rad(Math.abs(lat - decl))))));
        return angleT(jd, a, lat, false);
    }

    static String hm(int min) { min = ((min % 1440) + 1440) % 1440; return String.format(java.util.Locale.US, "%02d:%02d", min / 60, min % 60); }
}
