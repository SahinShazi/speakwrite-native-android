package com.speakwrite.sahinshazi;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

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
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Firebase Auth + Realtime Database REST client for the SAME project as the web app
 * (configured via local properties). No Firebase SDK / google-services.json needed, so the app builds
 * offline in Termux with plain javac. Same users/{uid}/... paths as the web app.
 */
public class FirebaseClient {
    // Generated into the temporary build tree from ignored local.properties; never commit credentials.
    static final String API_KEY = Secrets.FIREBASE_API_KEY;
    static final String RTDB = Secrets.FIREBASE_RTDB_URL;
    static final String AUTH_BASE = "https://identitytoolkit.googleapis.com/v1/accounts:";
    static final String TOKEN_URL = "https://securetoken.googleapis.com/v1/token?key=" + API_KEY;

    final Context ctx;
    final SharedPreferences sp;
    final ExecutorService ex = Executors.newSingleThreadExecutor();
    final Handler main = new Handler(Looper.getMainLooper());
    public String userName = "";

    public interface Cb<T> { void ok(T v); void err(String mapped); }

    public static class AuthResult {
        public String uid, email, displayName, idToken, refreshToken;
    }

    public FirebaseClient(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("sw_auth", Context.MODE_PRIVATE);
    }

    // ---------- session ----------
    public boolean isLoggedIn() { String r = sp.getString("refresh", null); return r != null && !r.isEmpty(); }
    public String getUid() { return sp.getString("uid", ""); }
    public String getEmail() { return sp.getString("email", ""); }
    public String getDisplayName() { return sp.getString("name", ""); }
    public void signOut() { sp.edit().clear().apply(); }

    void saveSession(AuthResult a) {
        sp.edit().putString("uid", a.uid).putString("email", a.email)
            .putString("name", a.displayName == null ? "" : a.displayName)
            .putString("idToken", a.idToken).putString("refresh", a.refreshToken)
            .putLong("expAt", System.currentTimeMillis() + 55L * 60 * 1000).apply();
        userName = a.displayName == null ? "" : a.displayName;
    }

    // ---------- http ----------
    static class HttpRes { int code; String body; }
    static HttpRes http(String method, String url, String jsonBody) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(20000); c.setReadTimeout(30000);
        if (jsonBody != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            OutputStream os = c.getOutputStream();
            os.write(jsonBody.getBytes(StandardCharsets.UTF_8)); os.close();
        }
        int code = c.getResponseCode();
        InputStream is = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        StringBuilder sb = new StringBuilder();
        if (is != null) {
            BufferedReader r = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            String line; while ((line = r.readLine()) != null) sb.append(line);
            r.close();
        }
        HttpRes res = new HttpRes(); res.code = code; res.body = sb.toString();
        c.disconnect();
        return res;
    }
    static String authErrorCode(String body) {
        try {
            String m = new JSONObject(body).optJSONObject("error").optString("message");
            return m == null ? "" : m.split(" ")[0].split(":")[0].trim();
        } catch (Exception e) { return ""; }
    }
    /** mapAuthError port (REST codes -> same Bengali strings) */
    public static String mapAuthError(String code, String fallback) {
        switch (code == null ? "" : code) {
            case "EMAIL_EXISTS": return "এই ইমেইলে আগেই অ্যাকাউন্ট খোলা আছে";
            case "INVALID_EMAIL": return "সঠিক ইমেইল দিন";
            case "WEAK_PASSWORD": return "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে";
            case "EMAIL_NOT_FOUND": return "অ্যাকাউন্ট পাওয়া যায়নি";
            case "INVALID_PASSWORD": return "পাসওয়ার্ড ভুল হয়েছে";
            case "INVALID_LOGIN_CREDENTIALS": return "ইমেইল বা পাসওয়ার্ড সঠিক নয়";
            case "TOO_MANY_ATTEMPTS_TRY_LATER": case "TOO_MANY_REQUESTS":
                return "অনেকবার চেষ্টা হয়েছে, একটু পরে চেষ্টা করুন";
            case "NETWORK":
                return "ইন্টারনেট সংযোগ নেই";
            default: return fallback != null && !fallback.isEmpty() ? fallback : "সমস্যা হয়েছে";
        }
    }

    // ---------- auth ----------
    AuthResult parseAuth(JSONObject res, String emailFallback) {
        AuthResult a = new AuthResult();
        a.uid = res.optString("localId");
        a.email = res.optString("email", emailFallback);
        a.displayName = res.optString("displayName", "");
        a.idToken = res.optString("idToken");
        a.refreshToken = res.optString("refreshToken", sp.getString("refresh", ""));
        saveSession(a);
        return a;
    }
    void postOk(Cb<AuthResult> cb, AuthResult a) { main.post(() -> cb.ok(a)); }
    void postErr(Cb<AuthResult> cb, String m) { main.post(() -> cb.err(m)); }

    public void signIn(String email, String password, Cb<AuthResult> cb) {
        ex.execute(() -> {
            try {
                JSONObject b = new JSONObject().put("email", email).put("password", password).put("returnSecureToken", true);
                HttpRes r = http("POST", AUTH_BASE + "signInWithPassword?key=" + API_KEY, b.toString());
                if (r.code != 200) { postErr(cb, mapAuthError(authErrorCode(r.body), "")); return; }
                postOk(cb, parseAuth(new JSONObject(r.body), email));
            } catch (Exception e) { postErr(cb, mapAuthError("NETWORK", "")); }
        });
    }
    public void signUp(String email, String password, String name, Cb<AuthResult> cb) {
        ex.execute(() -> {
            try {
                JSONObject b = new JSONObject().put("email", email).put("password", password).put("returnSecureToken", true);
                HttpRes r = http("POST", AUTH_BASE + "signUp?key=" + API_KEY, b.toString());
                if (r.code != 200) { postErr(cb, mapAuthError(authErrorCode(r.body), "")); return; }
                AuthResult a = parseAuth(new JSONObject(r.body), email);
                if (name != null && !name.isEmpty()) {
                    try {
                        JSONObject ub = new JSONObject().put("idToken", a.idToken).put("displayName", name).put("returnSecureToken", true);
                        HttpRes ur = http("POST", AUTH_BASE + "update?key=" + API_KEY, ub.toString());
                        if (ur.code == 200) {
                            JSONObject u = new JSONObject(ur.body);
                            a.idToken = u.optString("idToken", a.idToken);
                            a.refreshToken = u.optString("refreshToken", a.refreshToken);
                            a.displayName = name;
                        } else a.displayName = name;
                    } catch (Exception ignored) { a.displayName = name; }
                    saveSession(a);
                }
                postOk(cb, a);
            } catch (Exception e) { postErr(cb, mapAuthError("NETWORK", "")); }
        });
    }
    public void sendReset(String email, Cb<Boolean> cb) {
        ex.execute(() -> {
            try {
                JSONObject b = new JSONObject().put("requestType", "PASSWORD_RESET").put("email", email);
                HttpRes r = http("POST", AUTH_BASE + "sendOobCode?key=" + API_KEY, b.toString());
                if (r.code != 200) { main.post(() -> cb.err(mapAuthError(authErrorCode(r.body), ""))); return; }
                main.post(() -> cb.ok(true));
            } catch (Exception e) { main.post(() -> cb.err(mapAuthError("NETWORK", ""))); }
        });
    }

    // ---------- token ----------
    /** Sync. Must be called off the main thread. */
    public synchronized String ensureTokenSync() {
        String tok = sp.getString("idToken", null);
        long expAt = sp.getLong("expAt", 0);
        if (tok != null && System.currentTimeMillis() < expAt - 60000) return tok;
        String refresh = sp.getString("refresh", null);
        if (refresh == null || refresh.isEmpty()) return null;
        try {
            JSONObject b = new JSONObject().put("grant_type", "refresh_token").put("refresh_token", refresh);
            HttpRes r = http("POST", TOKEN_URL, b.toString());
            if (r.code != 200) return tok;
            JSONObject o = new JSONObject(r.body);
            String newTok = o.optString("access_token", tok);
            String newRef = o.optString("refresh_token", refresh);
            sp.edit().putString("idToken", newTok).putString("refresh", newRef)
                .putLong("expAt", System.currentTimeMillis() + 55L * 60 * 1000).apply();
            return newTok;
        } catch (Exception e) { return tok; }
    }
    public void refreshSession(Cb<AuthResult> cb) {
        ex.execute(() -> {
            String t = ensureTokenSync();
            if (t == null) { main.post(() -> cb.err("")); return; }
            AuthResult a = new AuthResult();
            a.uid = getUid(); a.email = getEmail(); a.displayName = getDisplayName();
            a.idToken = t; a.refreshToken = sp.getString("refresh", "");
            main.post(() -> cb.ok(a));
        });
    }

    // ---------- RTDB ----------
    static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }
    String rtdbUrl(String path) { return RTDB + "/" + path + ".json"; }

    /** Sync GET. Returns JSONObject / JSONArray / String / JSONObject.NULL. Throws on http error. */
    public Object getSync(String path) throws Exception {
        String tok = ensureTokenSync();
        if (tok == null) throw new Exception("NO_TOKEN");
        HttpRes r = http("GET", rtdbUrl(path) + "?auth=" + enc(tok), null);
        if (r.code == 401 || r.code == 403) { // stale token: force refresh once
            sp.edit().putLong("expAt", 0).apply();
            tok = ensureTokenSync();
            r = http("GET", rtdbUrl(path) + "?auth=" + enc(tok == null ? "" : tok), null);
        }
        if (r.code != 200) throw new Exception("HTTP_" + r.code + ":" + r.body);
        String body = r.body.trim();
        if (body.isEmpty() || body.equals("null")) return JSONObject.NULL;
        if (body.startsWith("{")) return new JSONObject(body);
        if (body.startsWith("[")) return new JSONArray(body);
        if (body.startsWith("\"")) return new JSONArray("[" + body + "]").optString(0);
        try { return Long.parseLong(body); } catch (Exception ignored) {}
        try { return Double.parseDouble(body); } catch (Exception ignored) {}
        return body;
    }
    public Object getSyncPublic(String pathAndQuery) throws Exception {
        HttpRes r = http("GET", RTDB + "/" + pathAndQuery, null);
        if (r.code != 200) throw new Exception("HTTP_" + r.code);
        String body = r.body.trim();
        if (body.isEmpty() || body.equals("null")) return JSONObject.NULL;
        if (body.startsWith("{")) return new JSONObject(body);
        if (body.startsWith("[")) return new JSONArray(body);
        return body;
    }

    public void putSync(String path, Object val) throws Exception {
        String tok = ensureTokenSync();
        if (tok == null) return;
        String json;
        if (val instanceof String) json = JSONObject.quote((String) val);
        else if (val instanceof Number || val instanceof Boolean) json = String.valueOf(val);
        else json = String.valueOf(val);
        HttpRes r = http("PUT", rtdbUrl(path) + "?auth=" + enc(tok), json);
        if (r.code != 200) throw new Exception("HTTP_" + r.code);
    }
    public void patchSync(String path, JSONObject val) throws Exception {
        String tok = ensureTokenSync();
        if (tok == null) return;
        HttpRes r = http("PATCH", rtdbUrl(path) + "?auth=" + enc(tok), val.toString());
        if (r.code != 200) throw new Exception("HTTP_" + r.code);
    }
    public void deleteSync(String path) throws Exception {
        String tok = ensureTokenSync();
        if (tok == null) return;
        http("DELETE", rtdbUrl(path) + "?auth=" + enc(tok), null);
    }

    // ---------- async fire-and-forget writes (fbWrite semantics) ----------
    String fullPath(String path) {
        if (path.startsWith("users/")) return path;
        String uid = getUid();
        if (uid == null || uid.isEmpty()) return path;
        return "users/" + uid + "/" + path;
    }
    public void writeAsync(String path, Object val) {
        ex.execute(() -> {
            try {
                String full = fullPath(path);
                String top = path.split("/")[0];
                if ("settings".equals(top) && val instanceof JSONObject) patchSync(full, (JSONObject) val);
                else if ("apiKeys".equals(top)) {
                    // transaction substitute: GET remote, mergeById, PUT as RTDB object
                    List<JSONObject> remote = new ArrayList<>();
                    try { remote = Store.arrayLike(getSync(full)); } catch (Exception ignored) {}
                    List<JSONObject> local = Store.arrayLike(val);
                    JSONObject merged = Store.listToRtdbObject(Store.mergeById(remote, local));
                    putSync(full, merged);
                } else if (val instanceof JSONArray) {
                    putSync(full, Store.listToRtdbObject(Store.arrayLike(val)));
                } else putSync(full, val);
            } catch (Exception e) {
                main.post(() -> { if (cloudErrorListener != null) cloudErrorListener.onCloudError(); });
            }
        });
    }
    public void removeAsync(String path) {
        ex.execute(() -> { try { deleteSync(fullPath(path)); } catch (Exception ignored) {} });
    }
    /** Cloud delete of one api key (web: ref.transaction filtering the id out). */
    public void removeApiKeyAsync(String id) {
        ex.execute(() -> {
            try {
                String full = fullPath("apiKeys");
                List<JSONObject> remote = Store.arrayLike(getSync(full));
                List<JSONObject> kept = new ArrayList<>();
                for (JSONObject k : remote) if (!k.optString("id").equals(id)) kept.add(k);
                if (kept.isEmpty()) deleteSync(full);
                else putSync(full, Store.listToRtdbObject(kept));
            } catch (Exception ignored) {}
        });
    }
    public interface CloudErrorListener { void onCloudError(); }
    public CloudErrorListener cloudErrorListener;

    // ---------- async reads used by sync ----------
    public interface SaturCb { void ok(Object v); void err(); }
    public void getAsync(String path, SaturCb cb) {
        ex.execute(() -> {
            try { Object v = getSync(path); main.post(() -> cb.ok(v)); }
            catch (Exception e) { main.post(cb::err); }
        });
    }
    public void putAsync(String path, Object val, SaturCb cb) {
        ex.execute(() -> {
            try { putSync(path, val); if (cb != null) main.post(() -> cb.ok(null)); }
            catch (Exception e) { if (cb != null) main.post(cb::err); }
        });
    }
    /** notifications: last 15, sorted desc by createdAt, read-state preserved locally by caller */
    public void fetchNotifications(SaturCb cb) {
        ex.execute(() -> {
            try {
                String tok = ensureTokenSync();
                String url = RTDB + "/notifications.json?auth=" + enc(tok == null ? "" : tok)
                    + "&orderBy=%22$key%22&limitToLast=15";
                HttpRes r = http("GET", url, null);
                if (r.code != 200) throw new Exception("HTTP_" + r.code);
                Object v = r.body.trim().equals("null") ? JSONObject.NULL : new JSONObject(r.body);
                main.post(() -> cb.ok(v));
            } catch (Exception e) { main.post(cb::err); }
        });
    }
    public void execute(Runnable r) { ex.execute(r); }
    /** run on the same single-thread executor (keeps token use sequential) */
    public void postToMain(Runnable r) { main.post(r); }
    public static List<JSONObject> notifList(Object v) {
        List<JSONObject> out = new ArrayList<>();
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String id = it.next();
                JSONObject n = o.optJSONObject(id);
                if (n == null) continue;
                try { n.put("id", id); } catch (Exception ignored) {}
                out.add(n);
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.optLong("createdAt"), a.optLong("createdAt")));
        return out;
    }
}
