package com.speakwrite.sahinshazi;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/** Local storage + cloud sync, ported 1:1 from the web Store module (same keys, same shapes). */
public class Store {
    public static final String[] DEFAULT_FREE_MODELS = {
        "gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-3.1-flash-lite",
        "gemini-4-hydrogen", "gemini-helium", "gemini-4-live", "gemini-live-1"
    };
    public static final String[][] WORLD_LANGUAGES = {
        {"bn-BD","BN","Bangla (বাংলা)"}, {"en-US","EN","English (US)"}, {"en-GB","EN","English (UK)"},
        {"ar-SA","AR","Arabic (العربية)"}, {"hi-IN","HI","Hindi (हिन्दी)"}, {"ur-PK","UR","Urdu (اردو)"},
        {"es-ES","ES","Spanish (Español)"}, {"fr-FR","FR","French (Français)"}, {"de-DE","DE","German (Deutsch)"},
        {"it-IT","IT","Italian (Italiano)"}, {"pt-PT","PT","Portuguese (Português)"}, {"ru-RU","RU","Russian (Русский)"},
        {"tr-TR","TR","Turkish (Türkçe)"}, {"ja-JP","JA","Japanese (日本語)"}, {"ko-KR","KO","Korean (한국어)"},
        {"zh-CN","ZH","Chinese (中文)"}, {"ms-MY","MS","Malay (Bahasa Melayu)"}, {"id-ID","ID","Indonesian (Bahasa)"},
        {"th-TH","TH","Thai (ไทย)"}, {"vi-VN","VI","Vietnamese (Tiếng Việt)"}
    };
    public static String[] langMeta(String code) {
        for (String[] l : WORLD_LANGUAGES) if (l[0].equals(code)) return l;
        String s = (code == null || code.length() < 2) ? "BN" : code.substring(0, 2).toUpperCase();
        return new String[]{code, s, code};
    }

    private final SharedPreferences sp;
    private final Context ctx;
    public FirebaseClient fb; // set by activity; may be null
    public boolean cloudReady = false;
    public String cloudReadyUid = "";

    public Store(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("sw", Context.MODE_PRIVATE);
    }
    public SharedPreferences prefs() { return sp; }

    // ---------- low level ----------
    public String lsGet(String k) { return sp.getString(k, null); }
    public void lsSet(String k, String v) { sp.edit().putString(k, v).apply(); }
    public void lsDel(String k) { sp.edit().remove(k).apply(); }

    public static final String K_LEGACY = "sw_api_key", K_KEYS = "sw_api_keys", K_ACTIVE = "sw_active_api_id",
        K_SETTINGS = "sw_settings", K_ONBOARDED = "sw_onboarded", K_DRAFT = "sw_draft",
        K_NOTIF = "sw_admin_notifications", K_LASTUID = "sw_last_uid", K_HIST = "sw_hist_backup",
        K_VLOGS = "sw_voice_logs", K_INTRO = "sw_intro_v1";

    public static JSONObject defaultSettings() {
        JSONObject o = new JSONObject();
        try {
            o.put("langSlot1", "bn-BD"); o.put("langSlot2", "en-US"); o.put("activeSlot", 1);
            o.put("micInputLang", "auto"); o.put("defaultMode", "professional"); o.put("captureMode", "live");
            o.put("voiceMethod", "live"); o.put("theme", "light"); o.put("autoSave", true);
            o.put("soundMuted", false); o.put("geminiModel", "gemini-3.5-flash-lite");
        } catch (JSONException ignored) {}
        return o;
    }

    // ---------- cloud write (fbWrite / fbRemove port) ----------
    void fbWrite(String path, Object val) {
        if (fb == null || !fb.isLoggedIn()) return;
        if (val == null || val == JSONObject.NULL) return;
        if (val instanceof String && ((String) val).isEmpty()) return;
        if (val instanceof JSONObject && ((JSONObject) val).length() == 0) return;
        if (val instanceof JSONArray && ((JSONArray) val).length() == 0) return;
        String top = path.split("/")[0];
        if (("settings".equals(top) || "apiKeys".equals(top) || "activeApiId".equals(top) || "draft".equals(top))
                && !cloudReady) return;
        fb.writeAsync(path, val);
    }
    void fbRemove(String path) {
        if (fb == null || !fb.isLoggedIn()) return;
        fb.removeAsync(path);
    }
    public void cloudErrorToastsDisabled() {}

    // ---------- settings ----------
    public JSONObject getSettings() {
        JSONObject out = defaultSettings();
        try {
            String raw = lsGet(K_SETTINGS);
            if (raw != null) {
                JSONObject p = new JSONObject(raw);
                Iterator<String> it = p.keys();
                while (it.hasNext()) { String k = it.next(); out.put(k, p.get(k)); }
            }
        } catch (Exception ignored) {}
        return out;
    }
    public String sStr(JSONObject s, String k, String dflt) { return s.optString(k, dflt); }
    public boolean sBool(JSONObject s, String k, boolean dflt) { return s.optBoolean(k, dflt); }
    public int sInt(JSONObject s, String k, int dflt) { return s.optInt(k, dflt); }

    public JSONObject saveSettings(JSONObject patch) { return saveSettings(patch, false); }
    public JSONObject saveSettings(JSONObject patch, boolean skipCloud) {
        JSONObject next = getSettings();
        try {
            Iterator<String> it = patch.keys();
            while (it.hasNext()) { String k = it.next(); next.put(k, patch.get(k)); }
        } catch (JSONException ignored) {}
        lsSet(K_SETTINGS, next.toString());
        if (!skipCloud) fbWrite("settings", next);
        return next;
    }
    public JSONObject patch(String k, Object v) {
        JSONObject p = new JSONObject();
        try { p.put(k, v); } catch (JSONException ignored) {}
        return p;
    }
    public JSONObject getModeCustomizations() {
        JSONObject raw = getSettings().optJSONObject("modeCustomizations");
        return raw == null ? new JSONObject() : raw;
    }
    public String getModeName(String mode, String fallback) {
        JSONObject entry = getModeCustomizations().optJSONObject(mode);
        String name = entry == null ? "" : entry.optString("name", "").trim();
        return name.isEmpty() ? fallback : name;
    }
    public String getModePrompt(String mode) {
        JSONObject entry = getModeCustomizations().optJSONObject(mode);
        return entry == null ? "" : entry.optString("prompt", "").trim();
    }
    public void saveModeCustomization(String mode, String name, String prompt) {
        JSONObject all = getModeCustomizations();
        JSONObject entry = new JSONObject();
        try { entry.put("name", name == null ? "" : name.trim()); entry.put("prompt", prompt == null ? "" : prompt.trim()); all.put(mode, entry); }
        catch (JSONException ignored) {}
        saveSettings(patch("modeCustomizations", all));
    }

    // ---------- api keys ----------
    void migrateLegacyKey() {
        try {
            String existing = lsGet(K_KEYS), legacy = lsGet(K_LEGACY);
            if (existing == null && legacy != null && !legacy.isEmpty()) {
                JSONObject e = new JSONObject();
                e.put("id", "k_" + Long.toString(System.currentTimeMillis(), 36));
                e.put("name", "Default Key"); e.put("key", legacy);
                e.put("model", "gemini-3.5-flash-lite"); e.put("createdAt", System.currentTimeMillis());
                JSONArray a = new JSONArray(); a.put(e);
                lsSet(K_KEYS, a.toString()); lsSet(K_ACTIVE, e.optString("id"));
            }
        } catch (Exception ignored) {}
    }
    public List<JSONObject> getApiKeys() {
        migrateLegacyKey();
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(lsGet(K_KEYS) == null ? "[]" : lsGet(K_KEYS));
            for (int i = 0; i < a.length(); i++) out.add(a.optJSONObject(i));
        } catch (Exception ignored) {}
        return out;
    }
    public void saveApiKeys(List<JSONObject> list) { saveApiKeys(list, false); }
    public void saveApiKeys(List<JSONObject> list, boolean skipCloud) {
        JSONArray a = new JSONArray();
        for (JSONObject o : list) if (o != null) a.put(o);
        lsSet(K_KEYS, a.toString());
        if (!skipCloud) fbWrite("apiKeys", a);
    }
    public String getActiveApiId() { String v = lsGet(K_ACTIVE); return v == null ? "" : v; }
    public JSONObject setActiveApiKey(String id) { return setActiveApiKey(id, false); }
    public JSONObject setActiveApiKey(String id, boolean skipCloud) {
        List<JSONObject> list = getApiKeys();
        JSONObject found = null;
        for (JSONObject k : list) if (k.optString("id").equals(id)) { found = k; break; }
        if (found == null && !list.isEmpty()) found = list.get(0);
        if (found != null) {
            lsSet(K_ACTIVE, found.optString("id")); lsSet(K_LEGACY, found.optString("key"));
            if (!skipCloud) fbWrite("activeApiId", found.optString("id"));
            if (!found.optString("model").isEmpty()) saveSettings(patch("geminiModel", found.optString("model")), skipCloud);
        } else {
            lsDel(K_ACTIVE); lsDel(K_LEGACY);
            if (!skipCloud) fbRemove("activeApiId");
        }
        return found;
    }
    public JSONObject getActiveApiKeyObj() {
        List<JSONObject> list = getApiKeys();
        if (list.isEmpty()) return null;
        String aid = getActiveApiId();
        for (JSONObject k : list) if (k.optString("id").equals(aid)) return k;
        return list.get(0);
    }
    public String getApiKey() { JSONObject o = getActiveApiKeyObj(); return o == null ? "" : o.optString("key"); }
    public boolean hasApiKey() { return !getApiKey().isEmpty(); }

    public JSONObject addOrUpdateApiKey(String id, String name, String key, String model) {
        List<JSONObject> list = getApiKeys();
        String cleanKey = key == null ? "" : key.trim();
        String cleanName = (name == null || name.trim().isEmpty()) ? ("API Key " + (list.size() + 1)) : name.trim();
        String cleanModel = (model == null || model.trim().isEmpty()) ? DEFAULT_FREE_MODELS[0] : model.trim();
        if (id != null && !id.isEmpty()) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).optString("id").equals(id)) {
                    try { list.get(i).put("name", cleanName); list.get(i).put("key", cleanKey); list.get(i).put("model", cleanModel); } catch (JSONException ignored) {}
                    saveApiKeys(list); setActiveApiKey(list.get(i).optString("id"));
                    return list.get(i);
                }
            }
        }
        JSONObject item = new JSONObject();
        try {
            item.put("id", "k_" + Long.toString(System.currentTimeMillis(), 36) + "_" + Integer.toString((int)(Math.random()*46656),36));
            item.put("name", cleanName); item.put("key", cleanKey); item.put("model", cleanModel);
            item.put("createdAt", System.currentTimeMillis());
        } catch (JSONException ignored) {}
        list.add(0, item); saveApiKeys(list); setActiveApiKey(item.optString("id"));
        return item;
    }
    public void deleteApiKeyById(String id) {
        List<JSONObject> list = new ArrayList<>();
        for (JSONObject k : getApiKeys()) if (!k.optString("id").equals(id)) list.add(k);
        saveApiKeys(list);
        if (fb != null && fb.isLoggedIn() && cloudReady) fb.removeApiKeyAsync(id);
        if (getActiveApiId().equals(id)) setActiveApiKey(list.isEmpty() ? "" : list.get(0).optString("id"));
        else if (list.isEmpty()) setActiveApiKey("");
    }

    public boolean getOnboarded() { return "1".equals(lsGet(K_ONBOARDED)); }
    public void setOnboarded(boolean v) { lsSet(K_ONBOARDED, v ? "1" : "0"); }
    public String getLastUid() { String v = lsGet(K_LASTUID); return v == null ? "" : v; }
    public void setLastUid(String u) { if (u != null && !u.isEmpty()) lsSet(K_LASTUID, u); else lsDel(K_LASTUID); }

    // ---------- draft ----------
    public void saveDraft(JSONObject d) { lsSet(K_DRAFT, d.toString()); fbWrite("draft", d); }
    /** Local-only draft write (cloud write is debounced by the caller to avoid a PUT per keystroke/partial). */
    public void saveDraftLocal(JSONObject d) { lsSet(K_DRAFT, d.toString()); }
    public void fbWriteDraft(JSONObject d) { fbWrite("draft", d); }
    public JSONObject getDraft() {
        try { String r = lsGet(K_DRAFT); return r == null ? new JSONObject() : new JSONObject(r); }
        catch (Exception e) { return new JSONObject(); }
    }

    // ---------- notifications ----------
    public List<JSONObject> getNotifications() {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(lsGet(K_NOTIF) == null ? "[]" : lsGet(K_NOTIF));
            for (int i = 0; i < a.length(); i++) out.add(a.optJSONObject(i));
        } catch (Exception ignored) {}
        return out;
    }
    public void setNotifications(List<JSONObject> arr) {
        JSONArray a = new JSONArray();
        for (JSONObject o : arr) if (o != null) a.put(o);
        lsSet(K_NOTIF, a.toString());
    }
    public void markAllNotificationsRead() {
        List<JSONObject> l = getNotifications();
        for (JSONObject n : l) try { n.put("read", true); } catch (JSONException ignored) {}
        setNotifications(l);
    }

    // ---------- history (in-memory cache: avoids re-parsing the whole JSON on every put/get) ----------
    private List<JSONObject> histCache = null;
    private synchronized List<JSONObject> histInternal() {
        if (histCache == null) {
            histCache = new ArrayList<>();
            try {
                JSONArray a = new JSONArray(lsGet(K_HIST) == null ? "[]" : lsGet(K_HIST));
                for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) histCache.add(o); }
            } catch (Exception ignored) {}
        }
        return histCache;
    }
    public List<JSONObject> dbGetAll() {
        List<JSONObject> out;
        synchronized (this) { out = new ArrayList<>(histInternal()); }
        Collections.sort(out, new Comparator<JSONObject>() {
            public int compare(JSONObject a, JSONObject b) {
                return Long.compare(b.optLong("createdAt"), a.optLong("createdAt"));
            }
        });
        return out;
    }
    void saveHistList(List<JSONObject> list) {
        JSONArray a = new JSONArray();
        for (JSONObject o : list) a.put(o);
        lsSet(K_HIST, a.toString());
    }
    public static final int HIST_KEEP = 100;
    public static final int VLOG_KEEP = 10;
    private void histPutLocal(JSONObject item) { // caller must hold lock via synchronized methods below
        List<JSONObject> c = histInternal();
        for (int i = 0; i < c.size(); i++) if (c.get(i).optString("id").equals(item.optString("id"))) { c.set(i, item); return; }
        c.add(0, item);
    }
    /** Retention: keep only the newest HIST_KEEP history items; delete older ones locally and in Firebase. Caller must hold lock. */
    private List<String> trimHistoryLocked() {
        List<JSONObject> sorted = new ArrayList<>(histInternal());
        Collections.sort(sorted, new Comparator<JSONObject>() {
            public int compare(JSONObject a, JSONObject b) {
                return Long.compare(b.optLong("createdAt"), a.optLong("createdAt"));
            }
        });
        List<String> excess = new ArrayList<>();
        if (sorted.size() <= HIST_KEEP) return excess;
        java.util.Set<String> keep = new java.util.HashSet<>();
        for (int i = 0; i < HIST_KEEP; i++) keep.add(sorted.get(i).optString("id"));
        Iterator<JSONObject> it = histInternal().iterator();
        while (it.hasNext()) {
            String id = it.next().optString("id");
            if (!keep.contains(id)) { it.remove(); if (!id.isEmpty()) excess.add(id); }
        }
        saveHistList(new ArrayList<>(histInternal()));
        return excess;
    }
    void deleteHistoryCloud(List<String> ids) {
        if (ids == null) return;
        for (String id : ids) fbRemove("history/" + id);
    }
    /** Enforce the 100-item history cap now (local + Firebase). Safe to call on tab open / sync. */
    public void trimHistory() {
        List<String> excess;
        synchronized (this) { excess = trimHistoryLocked(); }
        deleteHistoryCloud(excess);
    }
    public JSONObject dbPut(JSONObject item) { return dbPut(item, false); }
    public JSONObject dbPut(JSONObject item, boolean skipCloud) {
        if (!skipCloud) fbWrite("history/" + item.optString("id"), item);
        List<String> excess;
        synchronized (this) { histPutLocal(item); excess = trimHistoryLocked(); saveHistList(new ArrayList<>(histInternal())); }
        deleteHistoryCloud(excess);
        return item;
    }
    public void dbPutAll(List<JSONObject> items, boolean skipCloud) {
        if (items == null) return;
        for (JSONObject it : items) {
            if (it == null || it.optString("id").isEmpty()) continue;
            if (!skipCloud) fbWrite("history/" + it.optString("id"), it);
        }
        List<String> excess;
        synchronized (this) {
            for (JSONObject it : items) if (it != null && !it.optString("id").isEmpty()) histPutLocal(it);
            excess = trimHistoryLocked();
            saveHistList(new ArrayList<>(histInternal()));
        }
        deleteHistoryCloud(excess);
    }
    public void dbDelete(String id) { dbDelete(id, false); }
    public void dbDelete(String id, boolean skipCloud) {
        synchronized (this) {
            List<JSONObject> c = histInternal();
            for (int i = c.size() - 1; i >= 0; i--) if (c.get(i).optString("id").equals(id)) c.remove(i);
            saveHistList(new ArrayList<>(c));
        }
        if (!skipCloud) fbRemove("history/" + id);
    }
    public void dbClear() { dbClear(false); }
    public void dbClear(boolean skipCloud) {
        List<String> ids = new ArrayList<>();
        if (!skipCloud) for (JSONObject x : dbGetAll()) ids.add(x.optString("id"));
        synchronized (this) { histInternal().clear(); }
        lsDel(K_HIST);
        if (!skipCloud) for (String id : ids) fbRemove("history/" + id);
    }
    public static String makeId() {
        return "h_" + Long.toString(System.currentTimeMillis(), 36) + "_" + Integer.toString((int)(Math.random()*1679616),36);
    }

    // ---------- voice logs ----------
    public File vlogDir() {
        File d = new File(ctx.getFilesDir(), "voice_logs");
        if (!d.exists()) d.mkdirs();
        return d;
    }
    public List<JSONObject> voiceLogGetAll() {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(lsGet(K_VLOGS) == null ? "[]" : lsGet(K_VLOGS));
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) out.add(o); }
        } catch (Exception ignored) {}
        Collections.sort(out, new Comparator<JSONObject>() {
            public int compare(JSONObject a, JSONObject b) { return Long.compare(b.optLong("createdAt"), a.optLong("createdAt")); }
        });
        return out;
    }
    void saveVlogList(List<JSONObject> list) {
        JSONArray a = new JSONArray();
        for (JSONObject o : list) a.put(o);
        lsSet(K_VLOGS, a.toString());
    }
    static byte[] readFile(File f) {
        try {
            FileInputStream in = new FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int off = 0, n;
            while (off < buf.length && (n = in.read(buf, off, buf.length - off)) > 0) off += n;
            in.close();
            return buf;
        } catch (Exception e) { return null; }
    }
    static void writeFile(File f, byte[] data) {
        try {
            FileOutputStream out = new FileOutputStream(f);
            out.write(data); out.close();
        } catch (Exception ignored) {}
    }
    /** entry: id,duration,text,mode,createdAt ; srcFile may be null. Returns saved entry or null if no audio. */
    public JSONObject voiceLogSave(JSONObject entry, File srcFile) { return voiceLogSave(entry, srcFile, false); }
    public JSONObject voiceLogSave(JSONObject entry, File srcFile, boolean skipCloud) {
        boolean hasAudio = srcFile != null && srcFile.exists() && srcFile.length() > 0;
        if (!hasAudio && entry.optString("text").trim().isEmpty()) return null;
        String id = entry.optString("id");
        byte[] data = null;
        if (hasAudio) {
            String ext = srcFile.getName().contains(".") ? srcFile.getName().substring(srcFile.getName().lastIndexOf('.')) : ".m4a";
            String fname = id + ext;
            File dest = new File(vlogDir(), fname);
            data = readFile(srcFile);
            if (data == null) return null;
            writeFile(dest, data);
            try { entry.put("audioFile", fname); } catch (JSONException ignored) {}
        } else {
            // Live dictation has recognized text but no recorded audio file on mobile:
            // keep a text-only voice-log entry so Recent Voice (last 10) still works.
            entry.remove("audioFile");
        }
        List<JSONObject> all = new ArrayList<>();
        all.add(entry);
        for (JSONObject x : voiceLogGetAll()) if (!x.optString("id").equals(id)) all.add(x);
        // trim to newest VLOG_KEEP (10): delete older audio files locally and nodes in Firebase
        List<JSONObject> trimmed = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            JSONObject x = all.get(i);
            if (i < VLOG_KEEP) trimmed.add(x);
            else {
                String f = x.optString("audioFile");
                if (!f.isEmpty()) new File(vlogDir(), f).delete();
                if (!skipCloud) fbRemove("voiceLogs/" + x.optString("id"));
            }
        }
        saveVlogList(trimmed);
        if (!skipCloud && fb != null && fb.isLoggedIn()) {
            try {
                JSONObject cloud = new JSONObject();
                cloud.put("id", id); cloud.put("duration", entry.optString("duration"));
                cloud.put("text", entry.optString("text")); cloud.put("mode", entry.optString("mode", "live"));
                cloud.put("createdAt", entry.optLong("createdAt", System.currentTimeMillis()));
                cloud.put("audioDataUrl", (hasAudio && data != null && data.length <= 300 * 1024) ?
                    "data:audio/mp4;base64," + Base64.encodeToString(data, Base64.NO_WRAP) : "");
                fbWrite("voiceLogs/" + id, cloud);
            } catch (JSONException ignored) {}
        }
        return entry;
    }
    /** save a remote voice log (audio already decoded to a temp file) without cloud echo */
    public JSONObject voiceLogSaveRemote(JSONObject entry, File srcFile) { return voiceLogSave(entry, srcFile, true); }

    public void voiceLogUpdateText(String id, String text, String mode) {
        List<JSONObject> all = voiceLogGetAll();
        for (JSONObject x : all) {
            if (x.optString("id").equals(id)) {
                try { x.put("text", text); if (mode != null) x.put("mode", mode); } catch (JSONException ignored) {}
            }
        }
        saveVlogList(all);
        fbWrite("voiceLogs/" + id + "/text", text);
        if (mode != null) fbWrite("voiceLogs/" + id + "/mode", mode);
    }
    public void voiceLogClear() { voiceLogClear(false); }
    public void voiceLogClear(boolean skipCloud) {
        List<JSONObject> all = voiceLogGetAll();
        List<String> ids = new ArrayList<>();
        for (JSONObject x : all) {
            ids.add(x.optString("id"));
            String f = x.optString("audioFile");
            if (!f.isEmpty()) new File(vlogDir(), f).delete();
        }
        lsDel(K_VLOGS);
        if (!skipCloud) for (String id : ids) fbRemove("voiceLogs/" + id);
    }
    public static byte[] decodeDataUrl(String dataUrl) {
        if (dataUrl == null || !dataUrl.contains(",")) return null;
        try { return Base64.decode(dataUrl.substring(dataUrl.indexOf(',') + 1), Base64.DEFAULT); }
        catch (Exception e) { return null; }
    }

    // ---------- merge helpers (RTDB array-as-object safe) ----------
    public static List<JSONObject> mergeById(List<JSONObject> a, List<JSONObject> b) {
        List<JSONObject> out = new ArrayList<>();
        java.util.Map<String, JSONObject> m = new java.util.LinkedHashMap<>();
        for (JSONObject x : a) if (x != null && !x.optString("id").isEmpty()) m.put(x.optString("id"), x);
        for (JSONObject x : b) if (x != null && !x.optString("id").isEmpty()) m.put(x.optString("id"), x);
        out.addAll(m.values());
        return out;
    }
    /** RTDB may return arrays as {"0":{...},"1":{...}} objects. Normalize to list. */
    public static List<JSONObject> arrayLike(Object v) {
        List<JSONObject> out = new ArrayList<>();
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o != null) out.add(o); }
        } else if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            // numeric keys first in numeric order, then others
            List<String> keys = new ArrayList<>();
            Iterator<String> kit = o.keys();
            while (kit.hasNext()) keys.add(kit.next());
            Collections.sort(keys, new Comparator<String>() {
                public int compare(String a, String b) {
                    try { return Integer.compare(Integer.parseInt(a), Integer.parseInt(b)); }
                    catch (Exception e) { return a.compareTo(b); }
                }
            });
            for (String k : keys) { JSONObject it = o.optJSONObject(k); if (it != null) out.add(it); }
        }
        return out;
    }
    /** Encode a list as RTDB object {"0":...} (how the web SDK stores arrays) */
    public static JSONObject listToRtdbObject(List<JSONObject> list) {
        JSONObject o = new JSONObject();
        for (int i = 0; i < list.size(); i++) try { o.put(String.valueOf(i), list.get(i)); } catch (JSONException ignored) {}
        return o;
    }
}
