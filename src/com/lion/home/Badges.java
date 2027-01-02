package com.lion.home;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Clubs' designed white badges ("White Monochrome") from football-logos.cc, for the Blocks screensaver. The site has no API: a country's page lists
 * its clubs (name and page), a club's page names its white version's file. Found once and kept (the address, 60 days; "none", 7 days); the picture
 * itself is an ordinary immutable image the WebView keeps. The site asks for a credit where its files are used (Settings shows it).
 */
final class Badges {
    private static final String TAG = "LionBadges", SITE = "https://football-logos.cc/", CDN = "https://assets.football-logos.cc/logos/";
    private static final long KEEP = 60L * 86400000L, MISS = 7L * 86400000L, PAGE = 30L * 86400000L;
    private static final Pattern CARD = Pattern.compile("data-category-id=\"([a-z0-9-]+)\" data-logo-id=\"([a-z0-9-]+)\"[\\s\\S]{0,700}?<h3>([^<]+)</h3>");
    private static final Pattern WHITE = Pattern.compile("\"id\":\"([a-z0-9-]+--white-monochrome)\",\"name\":\"White Monochrome\",\"h\":\"([0-9a-f]{32,})\"");
    // ESPN's country codes -> the site's countries (continental and world cups: the big leagues in turn)
    private static final Map<String, String> CC = new LinkedHashMap<>();
    static {
        String[] m = { "eng","england", "esp","spain", "ita","italy", "ger","germany", "fra","france", "por","portugal", "ned","netherlands", "sco","scotland",
            "tur","turkey", "bel","belgium", "mar","morocco", "ksa","saudi-arabia", "usa","usa", "mex","mexico", "bra","brazil", "arg","argentina", "gre","greece",
            "aut","austria", "sui","switzerland", "den","denmark", "nor","norway", "swe","sweden", "rus","russia", "jpn","japan", "chn","china", "aus","australia",
            "egy","egypt", "rsa","south-africa", "alg","algeria", "tun","tunisia", "col","colombia", "chi","chile", "uru","uruguay", "per","peru", "ecu","ecuador" };
        for (int i = 0; i < m.length; i += 2) CC.put(m[i], m[i + 1]);
    }
    private static final String[] BIG = { "england", "spain", "italy", "germany", "france", "portugal", "netherlands", "scotland", "turkey", "belgium", "morocco", "saudi-arabia" };
    // how ESPN and the site name some clubs differently
    private static final Map<String, String> ALIAS = new LinkedHashMap<>();
    static {
        String[] a = { "wolverhampton wanderers","wolves", "paris saint germain","psg", "internazionale","inter", "bayern munich","bayern", "borussia monchengladbach","gladbach",
            "tottenham hotspur","tottenham", "brighton hove albion","brighton", "afc bournemouth","bournemouth", "sporting cp","sporting", "atletico madrid","atletico" };
        for (int i = 0; i < a.length; i += 2) ALIAS.put(a[i], a[i + 1]);
    }

    private final File dir; private JSONObject found;
    Badges(Context c) { dir = new File(c.getCacheDir(), "wbadge"); dir.mkdirs(); }

    /** the white badge's address, or "" (then the page shows ESPN's badge in grey) */
    synchronized String white(String name, String league) {
        try {
            JSONObject f = found(); String key = norm(name);
            JSONObject had = f.optJSONObject(key);
            if (had != null && System.currentTimeMillis() - had.optLong("at") < (had.optString("u").isEmpty() ? MISS : KEEP)) return had.optString("u");
            String u = "";
            for (String country : order(league)) {
                String slug = pick(key, clubs(country)); if (slug == null) continue;
                String page = new String(Eclipse.get(SITE + country + "/" + slug + "/", 8000), "UTF-8").replace("\\&quot;", "\"").replace("&quot;", "\"").replace("\\\"", "\"");
                Matcher m = WHITE.matcher(page);
                if (m.find()) u = CDN + country + "/512x512/" + m.group(1) + "." + m.group(2).substring(24, 32) + ".png";   // the hash: 8 letters a size, 512 is the 4th
                Log.i(TAG, name + " -> " + country + "/" + slug + (u.isEmpty() ? " (no white version)" : " white"));
                break;
            }
            f.put(key, new JSONObject().put("u", u).put("at", System.currentTimeMillis()));
            Eclipse.write(new File(dir, "found.json"), f.toString().getBytes("UTF-8"));
            return u;
        } catch (Throwable t) { Log.w(TAG, "white " + name + ": " + t); return ""; }
    }

    private JSONObject found() {
        if (found == null) { try { found = new JSONObject(new String(Eclipse.bytes(new java.io.FileInputStream(new File(dir, "found.json"))), "UTF-8")); } catch (Throwable t) { found = new JSONObject(); } }
        return found;
    }

    private static List<String> order(String league) {
        List<String> o = new ArrayList<>(); String cc = league == null ? "" : league.replaceAll("\\..*", "");
        if (CC.containsKey(cc)) o.add(CC.get(cc));
        if (cc.equals("fifa") || league != null && league.startsWith("uefa.nations")) o.add(0, "national-teams");
        for (String b : BIG) if (!o.contains(b)) o.add(b);
        return o;
    }

    /** a country's clubs: normalised name -> page (kept 30 days) */
    private Map<String, String> clubs(String country) throws Exception {
        File f = new File(dir, country + ".json"); Map<String, String> out = new LinkedHashMap<>();
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < PAGE) {
            try { JSONObject o = new JSONObject(new String(Eclipse.bytes(new java.io.FileInputStream(f)), "UTF-8")); for (java.util.Iterator<String> i = o.keys(); i.hasNext(); ) { String k = i.next(); out.put(k, o.getString(k)); } return out; } catch (Throwable ignored) {}
        }
        String h = new String(Eclipse.get(SITE + country + "/", 8000), "UTF-8"); Matcher m = CARD.matcher(h); JSONObject o = new JSONObject();
        while (m.find()) if (m.group(1).equals(country)) { String k = norm(m.group(3).replace("&amp;", "&")); if (!out.containsKey(k)) { out.put(k, m.group(2)); o.put(k, m.group(2)); } }
        if (!out.isEmpty()) Eclipse.write(f, o.toString().getBytes("UTF-8"));
        return out;
    }

    /** the club: the same name, else the alias, else the site's name inside ESPN's ("Newcastle" in "Newcastle United"), the longest */
    private static String pick(String key, Map<String, String> clubs) {
        if (clubs.containsKey(key)) return clubs.get(key);
        String al = ALIAS.get(key); if (al != null && clubs.containsKey(al)) return clubs.get(al);
        String dash = key.replace(' ', '-'); for (String v : clubs.values()) if (v.equals(dash)) return v;
        String best = null; int len = 0; String[] kt = key.split(" ");
        for (Map.Entry<String, String> e : clubs.entrySet()) {
            String n = e.getKey(); if (n.length() < 4 || n.length() <= len) continue;
            if ((" " + key + " ").contains(" " + n + " ") && n.split(" ")[0].equals(kt[0])) { best = e.getValue(); len = n.length(); }   // starts the same: "Manchester" never picks "Manchester City" for United
        }
        return best;
    }

    static String norm(String s) {
        String n = Normalizer.normalize(String.valueOf(s), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
            .replace("&", " ").replaceAll("[^a-z0-9 ]", " ").replaceAll("\\b(fc|afc|cf|sc|ac|club|cd|sd|ud|the|de|of)\\b", " ").trim().replaceAll(" +", " ");
        return n.isEmpty() ? String.valueOf(s).toLowerCase(Locale.ROOT) : n;
    }
}
