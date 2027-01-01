package com.lion.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Ask Lion on the viewer's own ChatGPT plan ("Sign in with ChatGPT", plan usage for open-source apps:
 * developers.openai.com/siwc). No API key: the viewer signs in on the phone page, and requests count against their plan.
 *
 * Sign-in: OpenAI only sends the browser back to http://127.0.0.1:1455 on the device that signed in, and there is no
 * TV (device-code) flow. So the phone page opens the sign-in on the phone; the phone then shows a page that can't load,
 * and the viewer pastes that page's address back into the phone page. It carries the code (PKCE: useless without the
 * verifier, which never leaves this TV).
 *
 * Ask Lion keeps speaking Gemini's request format (index.html cgRun); this class turns it into a Responses API request
 * and the answer back into Gemini's shape. route() tries ChatGPT first and hands over to Gemini when the plan's limit is
 * reached or ChatGPT fails.
 *
 * Everything lives in this TV's prefs and is never copied to other TVs (refresh tokens rotate: two TVs sharing one would
 * sign each other out). Tokens are sent only to auth.openai.com and api.openai.com, and are never logged.
 */
class Gpt {
    static final String TAG = "LionHome";
    static final String AUTH = "https://auth.openai.com/api/accounts/";
    static final String API = "https://api.openai.com/v1/";
    static final String REDIRECT = "http://127.0.0.1:1455/auth/callback";
    static final String SCOPE = "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct";
    static final String RESOURCE = "https://api.openai.com/v1";
    static final String NAME = "Lion Home";

    /** ChatGPT is skipped until then (plan limit reached, or it was failing): Gemini answers meanwhile */
    private static volatile long skipUntil = 0;
    private static volatile String skipWhy = "";
    /** request fields OpenAI said it doesn't take here (e.g. reasoning): left out from then on */
    private static final java.util.Set<String> dropped = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private static final Object refreshLock = new Object();

    static SharedPreferences prefs(Context c) { return Gemini.prefs(c); }
    static boolean has(Context c) { return !prefs(c).getString("gptRefresh", "").isEmpty(); }

    // ---------------------------------------------------------------- sign-in

    private static String rnd(int bytes) {
        byte[] b = new byte[bytes]; new SecureRandom().nextBytes(b);
        return Base64.encodeToString(b, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
    }
    private static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }

    /** this TV's host id for OpenAI (made once, kept even after signing out) */
    private static String hostId(Context c) {
        String h = prefs(c).getString("gptHost", "");
        if (h.isEmpty()) { h = "urn:uuid:" + java.util.UUID.randomUUID(); prefs(c).edit().putString("gptHost", h).apply(); }
        return h;
    }

    /** the address the phone opens to sign in: {ok, url} */
    static JSONObject start(Context c) {
        JSONObject out = new JSONObject();
        try {
            String verifier = rnd(48), state = rnd(24), nonce = rnd(24);
            byte[] sha = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            String challenge = Base64.encodeToString(sha, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
            SharedPreferences p = prefs(c);
            String client = p.getString("gptClient", "");
            StringBuilder u = new StringBuilder(AUTH).append("authorize?response_type=code");
            u.append("&client_id=").append(enc(client.isEmpty() ? "dynamic_agent_client" : client));
            if (client.isEmpty()) u.append("&agent_name_hint=").append(enc(NAME));                 // first registration only
            else {
                String idt = p.getString("gptIdToken", ""), mail = p.getString("gptEmail", "");
                if (!idt.isEmpty()) u.append("&id_token_hint=").append(enc(idt));
                if (!mail.isEmpty()) u.append("&login_hint=").append(enc(mail));
            }
            u.append("&ext_agent_host_id=").append(enc(hostId(c)));
            u.append("&redirect_uri=").append(enc(REDIRECT));
            u.append("&scope=").append(enc(SCOPE));
            u.append("&resource=").append(enc(RESOURCE));
            u.append("&state=").append(enc(state)).append("&nonce=").append(enc(nonce));
            u.append("&code_challenge_method=S256&code_challenge=").append(enc(challenge));
            p.edit().putString("gptPending", new JSONObject().put("v", verifier).put("s", state).put("n", nonce)
                    .put("c", client).put("t", System.currentTimeMillis()).toString()).apply();
            Log.i(TAG, "gpt: sign-in started (" + (client.isEmpty() ? "first registration" : "returning") + ")");
            return out.put("ok", true).put("url", u.toString());
        } catch (Throwable t) {
            try { out.put("ok", false).put("error", "Couldn't start the sign-in: " + t.getMessage()); } catch (Throwable ignored) {}
            return out;
        }
    }

    /** the phone pasted the address it landed on after signing in: exchange its code. {ok, email, model} or {ok:false, error} */
    static JSONObject finish(Context c, String pasted) {
        JSONObject out = new JSONObject();
        try {
            SharedPreferences p = prefs(c);
            JSONObject pend = new JSONObject(p.getString("gptPending", "{}"));
            if (pend.optString("v").isEmpty() || System.currentTimeMillis() - pend.optLong("t") > 30 * 60_000L)
                return out.put("ok", false).put("error", "The sign-in expired. Press Sign in with ChatGPT again.");
            String s = pasted == null ? "" : pasted.trim();
            int q = s.indexOf('?');
            if (q < 0) return out.put("ok", false).put("error", "Paste the whole address (it starts with http://127.0.0.1:1455/auth/callback?code=…)");
            Uri u = Uri.parse("http://x/" + s.substring(q));
            String err = u.getQueryParameter("error"), code = u.getQueryParameter("code"), state = u.getQueryParameter("state");
            if (!pend.optString("s").equals(state)) return out.put("ok", false).put("error", "That address is from another sign-in. Press Sign in with ChatGPT again.");
            if (err != null) { p.edit().remove("gptPending").apply(); return out.put("ok", false).put("error", "access_denied".equals(err) ? "The sign-in was cancelled" : "OpenAI said: " + err); }
            if (code == null || code.isEmpty()) return out.put("ok", false).put("error", "No code in that address");
            String client = pend.optString("c"), back = u.getQueryParameter("client_id");
            if (client.isEmpty()) client = back == null ? "" : back;
            else if (back != null && !back.isEmpty() && !back.equals(client)) return out.put("ok", false).put("error", "OpenAI answered for another app. Press Sign in with ChatGPT again.");
            if (client.isEmpty()) return out.put("ok", false).put("error", "No app id in that address. Paste the whole address.");

            Object[] r = form(AUTH + "oauth/token", "grant_type=authorization_code&client_id=" + enc(client) + "&code=" + enc(code)
                    + "&code_verifier=" + enc(pend.optString("v")) + "&redirect_uri=" + enc(REDIRECT) + "&resource=" + enc(RESOURCE));
            p.edit().remove("gptPending").apply();   // a code works once
            if ((Integer) r[0] != 200) { Log.w(TAG, "gpt: code exchange " + r[0] + " " + oauthErr(r)); return out.put("ok", false).put("error", "OpenAI refused the sign-in (" + oauthErr(r) + "). Press Sign in with ChatGPT again."); }
            JSONObject t = new JSONObject((String) r[1]);
            JSONObject id = jwt(t.optString("id_token"));
            if (!pend.optString("n").equals(id.optString("nonce"))) return out.put("ok", false).put("error", "The sign-in didn't check out (nonce). Try again.");
            String scope = t.optString("scope");
            if (!(" " + scope + " ").contains(" chatgpt.tokens.use.direct ")) {
                return out.put("ok", false).put("error", "Signed in, but using your ChatGPT plan in Lion wasn't allowed. Sign in again and allow it (needs Plus or Pro).");
            }
            p.edit().putString("gptClient", client).putString("gptIdToken", t.optString("id_token"))
                    .putString("gptEmail", id.optString("email")).putString("gptRefresh", t.optString("refresh_token"))
                    .putString("gptAccess", t.optString("access_token"))
                    .putLong("gptExp", System.currentTimeMillis() + t.optLong("expires_in", 3600) * 1000L)
                    .putString("gptModels", "").putString("gptErr", "").apply();
            skipUntil = 0; skipWhy = "";
            Log.i(TAG, "gpt: signed in (" + client + ")");
            JSONArray ms = models(c, true);
            out.put("ok", true).put("email", id.optString("email")).put("model", model(c));
            if (ms == null || ms.length() == 0) out.put("warn", "Signed in, but no models came back yet");
            return out;
        } catch (Throwable t) {
            Log.w(TAG, "gpt: finish " + t);
            try { out.put("ok", false).put("error", "Sign-in failed: " + t.getMessage()); } catch (Throwable ignored) {}
            return out;
        }
    }

    /** sign out: revoke the refresh token at OpenAI, forget the tokens (the app registration and host id stay) */
    static JSONObject signOut(Context c) {
        SharedPreferences p = prefs(c);
        String rt = p.getString("gptRefresh", ""), client = p.getString("gptClient", "");
        if (!rt.isEmpty()) {
            try {
                Object[] d = get("https://auth.openai.com/.well-known/openid-configuration", null, 15000);
                String ep = (Integer) d[0] == 200 ? new JSONObject((String) d[1]).optString("revocation_endpoint") : "";
                if (!ep.isEmpty()) { Object[] r = form(ep, "token=" + enc(rt) + "&token_type_hint=refresh_token&client_id=" + enc(client)); Log.i(TAG, "gpt: revoke " + r[0]); }
            } catch (Throwable t) { Log.w(TAG, "gpt: revoke " + t); }
        }
        clearTokens(c, "");
        JSONObject o = new JSONObject();
        try { o.put("ok", true); } catch (Throwable ignored) {}
        return o;
    }

    private static void clearTokens(Context c, String why) {
        prefs(c).edit().remove("gptRefresh").remove("gptAccess").remove("gptExp").putString("gptErr", why).apply();
    }

    /** a valid access token (refreshed when it's within 2 minutes of running out), or null */
    static String token(Context c, boolean force) {
        synchronized (refreshLock) {   // refresh tokens rotate: never two refreshes at once
            SharedPreferences p = prefs(c);
            String rt = p.getString("gptRefresh", "");
            if (rt.isEmpty()) return null;
            if (!force && System.currentTimeMillis() < p.getLong("gptExp", 0) - 120_000L) return p.getString("gptAccess", "");
            Object[] r = form(AUTH + "oauth/token", "grant_type=refresh_token&client_id=" + enc(p.getString("gptClient", ""))
                    + "&refresh_token=" + enc(rt) + "&resource=" + enc(RESOURCE));
            int code = (Integer) r[0];
            if (code == 200) {
                try {
                    JSONObject t = new JSONObject((String) r[1]);
                    SharedPreferences.Editor e = p.edit().putString("gptAccess", t.optString("access_token"))
                            .putLong("gptExp", System.currentTimeMillis() + t.optLong("expires_in", 3600) * 1000L);
                    if (!t.optString("refresh_token").isEmpty()) e.putString("gptRefresh", t.optString("refresh_token"));
                    if (!t.optString("id_token").isEmpty()) e.putString("gptIdToken", t.optString("id_token"));
                    e.commit();   // the old refresh token is spent: save the new one before anything else
                    Log.i(TAG, "gpt: token refreshed");
                    return t.optString("access_token");
                } catch (Throwable t) { Log.w(TAG, "gpt: refresh answer " + t); return null; }
            }
            String e = oauthErr(r);
            Log.w(TAG, "gpt: refresh " + code + " " + e);
            if (e.matches("invalid_grant|invalid_refresh_token|token_expired|refresh_token_expired|refresh_token_invalidated|refresh_token_reused"))
                clearTokens(c, "Signed out by OpenAI (" + e + "). Sign in again.");   // unusable for good: sign in again
            return null;   // a network hiccup keeps the tokens
        }
    }

    // ---------------------------------------------------------------- models

    /** the plan's models (slug, name), in OpenAI's order; cached for a day */
    static JSONArray models(Context c, boolean fresh) {
        SharedPreferences p = prefs(c);
        try {
            if (!fresh && !p.getString("gptModels", "").isEmpty() && System.currentTimeMillis() - p.getLong("gptModelsAt", 0) < 86_400_000L)
                return new JSONArray(p.getString("gptModels", ""));
            String tk = token(c, false);
            if (tk == null) return new JSONArray(p.getString("gptModels", "[]"));
            Object[] r = get(API + "models", tk, 20000);
            if ((Integer) r[0] != 200) { Log.w(TAG, "gpt: models " + r[0]); return new JSONArray(p.getString("gptModels", "[]")); }
            JSONObject o = new JSONObject((String) r[1]);
            JSONArray in = o.optJSONArray("models"); if (in == null) in = o.optJSONArray("data");
            JSONArray out = new JSONArray();
            for (int i = 0; in != null && i < in.length(); i++) {
                JSONObject m = in.optJSONObject(i); if (m == null) continue;
                String v = m.optString("visibility", "list");
                if (!"list".equals(v)) continue;
                String slug = m.optString("slug", m.optString("id"));
                if (!slug.isEmpty()) out.put(new JSONObject().put("slug", slug).put("name", m.optString("display_name", slug)));
            }
            p.edit().putString("gptModels", out.toString()).putLong("gptModelsAt", System.currentTimeMillis()).apply();
            Log.i(TAG, "gpt: models " + out);
            return out;
        } catch (Throwable t) { Log.w(TAG, "gpt: models " + t); return new JSONArray(); }
    }

    /** the model Ask Lion uses: the one picked on the phone page if the plan still has it, else OpenAI's first */
    static String model(Context c) {
        JSONArray ms = models(c, false);
        String want = prefs(c).getString("gptModel", "");
        for (int i = 0; i < ms.length(); i++) if (ms.optJSONObject(i).optString("slug").equals(want)) return want;
        return ms.length() > 0 ? ms.optJSONObject(0).optString("slug") : "";
    }

    /** how hard ChatGPT thinks (phone page, this TV only): low = quick, medium = balanced (default), high = deep */
    static String effort(Context c) {
        String e = prefs(c).getString("gptEffort", "");
        return e.equals("low") || e.equals("high") ? e : "medium";
    }

    /** for the phone page */
    static JSONObject status(Context c) {
        JSONObject o = new JSONObject();
        try {
            SharedPreferences p = prefs(c);
            o.put("on", has(c)).put("effort", effort(c)).put("email", p.getString("gptEmail", "")).put("err", p.getString("gptErr", ""));
            if (has(c)) { o.put("model", model(c)).put("models", models(c, false)); }
            if (skipUntil > System.currentTimeMillis()) o.put("paused", skipWhy).put("pausedUntil", skipUntil);
        } catch (Throwable ignored) {}
        return o;
    }

    // ---------------------------------------------------------------- Ask Lion

    /**
     * One Ask Lion turn (Gemini's request format in, Gemini's answer shape out): ChatGPT first, Gemini when the plan's limit
     * is reached or ChatGPT fails. Adds "via":"gpt"|"gemini" and, after a hand-over, "fell":"limit"|"error".
     */
    static JSONObject route(Context c, String body) {
        String fell = "";
        JSONObject g = null;
        if (has(c) && System.currentTimeMillis() >= skipUntil) {
            g = generate(c, body);
            if (g.optBoolean("ok")) { try { g.put("via", "gpt"); } catch (Throwable ignored) {} return g; }
            fell = g.optBoolean("limit") ? "limit" : "error";
        } else if (has(c)) fell = skipWhy;
        if (!Gemini.has(c)) return g != null ? g : Gemini.generate(c, body);   // no Gemini key: ChatGPT's own error
        JSONObject r = Gemini.generate(c, geminiSafe(body));
        try {
            r.put("via", "gemini");
            if (!fell.isEmpty()) r.put("fell", fell);
            if (!r.optBoolean("ok") && g != null) r.put("error", g.optString("error") + " · Gemini: " + r.optString("error"));
        } catch (Throwable ignored) {}
        return r;
    }

    /** a conversation ChatGPT started, continued by Gemini: its function calls have no thought signature (Gemini 3 wants one) */
    static String geminiSafe(String body) {
        try {
            JSONObject b = new JSONObject(body);
            JSONArray cs = b.optJSONArray("contents");
            for (int i = 0; cs != null && i < cs.length(); i++) {
                JSONArray ps = cs.optJSONObject(i).optJSONArray("parts");
                for (int j = 0; ps != null && j < ps.length(); j++) {
                    JSONObject pt = ps.optJSONObject(j);
                    if (pt != null && pt.has("functionCall") && !pt.has("thoughtSignature")) pt.put("thoughtSignature", "skip_thought_signature_validator");
                }
            }
            return b.toString();
        } catch (Throwable t) { return body; }
    }

    private static void pause(long ms, String why) {
        skipUntil = System.currentTimeMillis() + ms; skipWhy = why;
        Log.i(TAG, "gpt: paused " + (ms / 60000) + " min (" + why + "), Gemini answers meanwhile");
    }

    /** one ChatGPT turn: {ok, model, data (Gemini shape)} or {ok:false, error, limit?} */
    static JSONObject generate(Context c, String geminiBody) {
        JSONObject out = new JSONObject();
        try {
            String tk = token(c, false);
            if (tk == null) return out.put("ok", false).put("error", has(c) ? "Couldn't renew the ChatGPT sign-in" : prefs(c).getString("gptErr", "Not signed in to ChatGPT"));
            String m = model(c);
            if (m.isEmpty()) return out.put("ok", false).put("error", "No ChatGPT model for this plan");
            String effort = effort(c);
            JSONObject req = toResponses(new JSONObject(geminiBody), m, effort);
            long t0 = System.currentTimeMillis();
            for (int attempt = 0; attempt < 3; attempt++) {
                for (String f : dropped) req.remove(f);
                Object[] r = stream(tk, req.toString());
                int code = (Integer) r[0];
                JSONObject err = (JSONObject) r[2];
                String ecode = err == null ? "" : err.optString("code");
                if (code == 200 && r[1] != null) {
                    Log.i(TAG, "gpt: " + m + " (" + (req.has("reasoning") ? effort : "no reasoning setting") + ") answered in " + (System.currentTimeMillis() - t0) + " ms");
                    return out.put("ok", true).put("model", m).put("data", toGemini((JSONObject) r[1]));
                }
                Log.w(TAG, "gpt: " + m + " " + code + " " + ecode + " " + (err == null ? "" : err.optString("message")));
                if (ecode.equals("subscription_sharing_unsupported_capability") && !err.optString("param").isEmpty() && attempt < 2) {
                    String prm = err.optString("param").replaceAll("[.\\[].*", "");
                    if (req.has(prm) && !prm.equals("model") && !prm.equals("input") && !prm.equals("tools")) { dropped.add(prm); continue; }   // try again without it
                }
                if (code == 401 && attempt == 0) { tk = token(c, true); if (tk != null) continue; }
                if (ecode.equals("subscription_sharing_usage_limit_exceeded") || code == 429) {
                    pause(30 * 60_000L, "limit");
                    return out.put("ok", false).put("limit", true).put("error", "Your ChatGPT plan's limit is reached for now");
                }
                if (ecode.equals("subscription_sharing_user_not_eligible")) {
                    pause(6 * 3600_000L, "plan");
                    return out.put("ok", false).put("error", "ChatGPT says this account can't use its plan in Lion");
                }
                pause(code == -2 ? 3 * 60_000L : 5 * 60_000L, "error");
                return out.put("ok", false).put("error", code == -2 ? "ChatGPT took too long to answer" : code == -1 ? "No connection to OpenAI"
                        : "ChatGPT error " + code + (ecode.isEmpty() ? "" : " (" + ecode + ")"));
            }
            return out.put("ok", false).put("error", "ChatGPT refused the request");
        } catch (Throwable t) {
            Log.w(TAG, "gpt: " + t);
            try { out.put("ok", false).put("error", "ChatGPT: " + t.getMessage()); } catch (Throwable ignored) {}
            return out;
        }
    }

    /** Gemini request -> Responses API request (store:false, stream:true, the whole history each turn) */
    static JSONObject toResponses(JSONObject g, String model, String effort) throws Exception {
        JSONObject r = new JSONObject().put("model", model).put("store", false).put("stream", true);
        JSONObject si = g.optJSONObject("systemInstruction");
        if (si != null) r.put("instructions", text(si.optJSONArray("parts")));
        JSONArray in = new JSONArray();
        java.util.ArrayDeque<String> open = new java.util.ArrayDeque<>();   // call ids still waiting for their result (calls without an id)
        int n = 0;
        JSONArray cs = g.optJSONArray("contents");
        for (int i = 0; cs != null && i < cs.length(); i++) {
            JSONObject ct = cs.getJSONObject(i);
            boolean user = !"model".equals(ct.optString("role"));
            JSONArray ps = ct.optJSONArray("parts");
            StringBuilder txt = new StringBuilder();
            for (int j = 0; ps != null && j < ps.length(); j++) {
                JSONObject p = ps.getJSONObject(j);
                if (p.has("text") && !p.optBoolean("thought")) txt.append(p.optString("text"));
                else if (p.has("functionCall")) {
                    JSONObject fc = p.getJSONObject("functionCall");
                    String id = fc.optString("id");
                    if (id.isEmpty()) { id = "lion_" + i + "_" + (n++); open.add(id); }
                    in.put(new JSONObject().put("type", "function_call").put("call_id", id).put("name", fc.optString("name"))
                            .put("arguments", (fc.optJSONObject("args") == null ? new JSONObject() : fc.getJSONObject("args")).toString()));
                } else if (p.has("functionResponse")) {
                    JSONObject fr = p.getJSONObject("functionResponse");
                    String id = fr.optString("id");
                    if (id.isEmpty()) id = open.isEmpty() ? "lion_x" + (n++) : open.poll();
                    else open.remove(id);
                    Object res = fr.opt("response");
                    if (res instanceof JSONObject && ((JSONObject) res).has("result") && ((JSONObject) res).length() == 1) res = ((JSONObject) res).opt("result");
                    in.put(new JSONObject().put("type", "function_call_output").put("call_id", id).put("output", String.valueOf(res)));
                }
            }
            if (txt.length() > 0) {
                JSONObject msg = new JSONObject().put("role", user ? "user" : "assistant");
                msg.put("content", new JSONArray().put(new JSONObject().put("type", user ? "input_text" : "output_text").put("text", txt.toString())));
                // a model's words come before its calls in the same turn
                if (!user && ps != null && in.length() > 0) insertBeforeCalls(in, msg, ps); else in.put(msg);
            }
        }
        r.put("input", in);
        JSONArray tools = new JSONArray();
        JSONArray gt = g.optJSONArray("tools");
        for (int i = 0; gt != null && i < gt.length(); i++) {
            JSONArray fd = gt.getJSONObject(i).optJSONArray("functionDeclarations");
            for (int j = 0; fd != null && j < fd.length(); j++) {
                JSONObject f = fd.getJSONObject(j);
                JSONObject t = new JSONObject().put("type", "function").put("name", f.optString("name")).put("description", f.optString("description"));
                t.put("parameters", f.optJSONObject("parameters") == null ? new JSONObject().put("type", "object").put("properties", new JSONObject()) : f.getJSONObject("parameters"));
                t.put("strict", false);
                tools.put(t);
            }
        }
        if (tools.length() > 0) {
            r.put("tools", tools);
            JSONObject tc = g.optJSONObject("toolConfig");
            String mode = tc == null || tc.optJSONObject("functionCallingConfig") == null ? "" : tc.getJSONObject("functionCallingConfig").optString("mode");
            r.put("tool_choice", "ANY".equals(mode) ? "required" : "auto");
            r.put("parallel_tool_calls", true);
        }
        r.put("reasoning", new JSONObject().put("effort", effort));   // chosen on the phone page; dropped if the plan won't take it
        return r;
    }

    /** put a model message in front of the function calls that were just added for the same turn */
    private static void insertBeforeCalls(JSONArray in, JSONObject msg, JSONArray ps) throws Exception {
        int calls = 0;
        for (int j = 0; j < ps.length(); j++) if (ps.getJSONObject(j).has("functionCall")) calls++;
        int at = in.length() - calls;
        JSONArray copy = new JSONArray();
        for (int k = 0; k < in.length(); k++) { if (k == at) copy.put(msg); copy.put(in.get(k)); }
        if (at >= in.length()) copy.put(msg);
        for (int k = in.length() - 1; k >= 0; k--) in.remove(k);
        for (int k = 0; k < copy.length(); k++) in.put(copy.get(k));
    }

    private static String text(JSONArray parts) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; parts != null && i < parts.length(); i++) b.append(parts.optJSONObject(i) == null ? "" : parts.optJSONObject(i).optString("text"));
        return b.toString();
    }

    /** Responses API output -> Gemini's {candidates:[{content:{parts}}]} (text parts and functionCall parts with the call id) */
    static JSONObject toGemini(JSONObject resp) throws Exception {
        JSONArray parts = new JSONArray();
        JSONArray outp = resp.optJSONArray("output");
        for (int i = 0; outp != null && i < outp.length(); i++) {
            JSONObject it = outp.getJSONObject(i);
            String ty = it.optString("type");
            if ("function_call".equals(ty)) {
                JSONObject args;
                try { args = new JSONObject(it.optString("arguments", "{}")); } catch (Throwable t) { args = new JSONObject(); }
                parts.put(new JSONObject().put("functionCall", new JSONObject().put("id", it.optString("call_id")).put("name", it.optString("name")).put("args", args)));
            } else if ("message".equals(ty)) {
                JSONArray ct = it.optJSONArray("content");
                StringBuilder b = new StringBuilder();
                for (int j = 0; ct != null && j < ct.length(); j++) {
                    JSONObject x = ct.getJSONObject(j);
                    if ("output_text".equals(x.optString("type"))) b.append(x.optString("text"));
                    else if ("refusal".equals(x.optString("type"))) b.append(x.optString("refusal"));
                }
                if (b.length() > 0) parts.put(new JSONObject().put("text", b.toString()));
            }
        }
        return new JSONObject().put("candidates", new JSONArray().put(new JSONObject()
                .put("content", new JSONObject().put("role", "model").put("parts", parts)).put("finishReason", "STOP")));
    }

    // ---------------------------------------------------------------- HTTP

    /** POST /v1/responses as a stream: {code, finished response or null, error object or null}. Success only on response.completed. */
    private static Object[] stream(String token, String body) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(API + "responses").openConnection();
            c.setConnectTimeout(10000); c.setReadTimeout(25000);
            c.setRequestMethod("POST");
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "text/event-stream");
            c.setDoOutput(true);
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            if (code != 200) {
                InputStream es = c.getErrorStream();
                String s = es == null ? "" : AlertService.read(es);
                JSONObject err = new JSONObject();
                try {
                    JSONObject o = new JSONObject(s);
                    if (o.optJSONObject("error") != null) err = o.getJSONObject("error");
                    else err.put("message", o.optString("detail", s));
                } catch (Throwable t) { err.put("message", s.length() > 200 ? s.substring(0, 200) : s); }
                return new Object[]{code, null, err};
            }
            BufferedReader rd = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder data = new StringBuilder();
            long deadline = System.currentTimeMillis() + 45000;
            for (String line; (line = rd.readLine()) != null; ) {
                if (System.currentTimeMillis() > deadline) return new Object[]{-2, null, null};
                if (line.startsWith("data:")) { data.append(line.substring(5).trim()); continue; }
                if (!line.isEmpty() || data.length() == 0) continue;
                String d = data.toString(); data.setLength(0);
                if (d.equals("[DONE]")) break;
                JSONObject ev;
                try { ev = new JSONObject(d); } catch (Throwable t) { continue; }
                String ty = ev.optString("type");
                if ("response.completed".equals(ty)) return new Object[]{200, ev.optJSONObject("response"), null};
                if ("response.failed".equals(ty) || "response.incomplete".equals(ty)) {
                    JSONObject rs = ev.optJSONObject("response");
                    JSONObject err = rs == null ? null : rs.optJSONObject("error");
                    if (err == null) err = new JSONObject().put("code", ty).put("message", rs == null ? "" : String.valueOf(rs.optJSONObject("incomplete_details")));
                    return new Object[]{err.optString("code").contains("usage_limit") ? 429 : 502, null, err};
                }
                if ("error".equals(ty)) {
                    JSONObject err = ev.optJSONObject("error") != null ? ev.getJSONObject("error") : new JSONObject().put("code", ev.optString("code")).put("message", ev.optString("message")).put("param", ev.optString("param"));
                    return new Object[]{err.optString("code").contains("usage_limit") ? 429 : 502, null, err};
                }
            }
            return new Object[]{502, null, new JSONObject().put("code", "stream_ended").put("message", "the answer stopped before it finished")};
        } catch (java.net.SocketTimeoutException t) {
            return new Object[]{-2, null, null};
        } catch (Throwable t) {
            Log.w(TAG, "gpt: responses " + t);
            return new Object[]{-1, null, null};
        } finally { if (c != null) c.disconnect(); }
    }

    private static Object[] form(String url, String body) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(20000);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            c.setRequestProperty("Accept", "application/json");
            c.setDoOutput(true);
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            return new Object[]{code, in == null ? "" : AlertService.read(in)};
        } catch (Throwable t) {
            Log.w(TAG, "gpt: " + url.replaceAll("\\?.*", "") + " " + t);
            return new Object[]{-1, ""};
        } finally { if (c != null) c.disconnect(); }
    }

    private static Object[] get(String url, String token, int timeoutMs) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(timeoutMs);
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", "application/json");
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            return new Object[]{code, in == null ? "" : AlertService.read(in)};
        } catch (Throwable t) {
            return new Object[]{-1, ""};
        } finally { if (c != null) c.disconnect(); }
    }

    /** the OAuth error code of a failed token call */
    private static String oauthErr(Object[] r) {
        try {
            JSONObject o = new JSONObject((String) r[1]);
            Object e = o.opt("error");
            if (e instanceof JSONObject) return ((JSONObject) e).optString("code", ((JSONObject) e).optString("message"));
            if (e != null) return String.valueOf(e);
            return o.optString("detail", "HTTP " + r[0]);
        } catch (Throwable t) { return "HTTP " + r[0]; }
    }

    /** the claims of an ID token (it came straight from auth.openai.com over HTTPS; nonce is checked by the caller) */
    private static JSONObject jwt(String t) {
        try {
            String[] p = t.split("\\.");
            return new JSONObject(new String(Base64.decode(p[1], Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP), StandardCharsets.UTF_8));
        } catch (Throwable e) { return new JSONObject(); }
    }
}
