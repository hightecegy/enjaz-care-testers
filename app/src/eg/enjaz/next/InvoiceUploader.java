package eg.enjaz.next;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * رفع فاتورة نفقة الدولة على Firestore (مشروع enjaz-care-naf-inv).
 * الحفظ على الجهاز بيحصل الأول، وده بيشتغل بعده. مفيش أي حذف هنا خالص.
 * الدخول مجهول (anonymous) والتوكن بيتبعت مع كل كتابة.
 */
final class InvoiceUploader {

    private static final String API_KEY = "AIzaSyDBrvH97KpgLub53H75fmemJ0m03rA4I80";
    private static final String PROJECT = "enjaz-care-naf-inv";
    private static final String PREFS = "enjaz_upload";
    private static final String SIGN_UP = "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=" + API_KEY;
    private static final String SIGN_IN = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + API_KEY;
    private static final String REFRESH = "https://securetoken.googleapis.com/v1/token?key=" + API_KEY;
    private static final String BASE =
            "https://firestore.googleapis.com/v1/projects/" + PROJECT + "/databases/(default)/documents";
    private static final String COLLECTION = BASE + "/invoices";
    private static final String BY_DECREE = BASE + "/byDecree";
    /* حساب المالك: القايمة والكتابة عليه بس. القواعد على السيرفر هي اللي بتنفّذ ده فعليًا. */
    private static final String OWNER_UID = "T7qANJOiuMbvCQTAAxiGmq8EXhk1";
    static final String OWNER_EMAIL = "hightecegy@gmail.com";

    private InvoiceUploader() {
    }

    /** بيرجع {"ok":true,"id":...} أو {"ok":false,"error":"..."} */
    static String uploadJson(Context ctx, String localId, String docJson) {
        JSONObject out = new JSONObject();
        try {
            String token = token(ctx);
            String id = safeId(localId);
            Res first = send("POST", COLLECTION + "?documentId=" + id + "&key=" + API_KEY, docJson, token);
            if (first.code == 409) {
                // الفاتورة دي اترفعت قبل كده: بنحدّث نفس المستند بدل ما نعمل نسخة تانية
                first = send("PATCH", COLLECTION + "/" + id + "?key=" + API_KEY, docJson, token);
            }
            if (first.code >= 200 && first.code < 300) {
                out.put("ok", true);
                out.put("id", id);
                // فهرس برقم القرار: عشان اللي معاه الرقم يستدعي فاتورة واحدة من غير قايمة
                String dec = decreeOfDoc(docJson);
                if (dec.length() > 0) {
                    try {
                        send("PATCH", BY_DECREE + "/" + dec + "?key=" + API_KEY, docJson, token);
                    } catch (Throwable ignored) {
                    }
                }
            } else {
                out.put("ok", false);
                out.put("error", errorOf(first));
            }
        } catch (Throwable t) {
            try {
                out.put("ok", false);
                out.put("error", String.valueOf(t.getMessage()));
            } catch (Exception ignored) {
            }
        }
        return out.toString();
    }


    /** قراءة الفواتير المرفوعة (قراءة فقط) — بيرجع {"ok":true,"items":[...],"at":"..."} */
    static String listJson(Context ctx) {
        JSONObject out = new JSONObject();
        try {
            if (!isOwner(ctx)) {
                out.put("ok", false);
                out.put("error", "القايمة بتظهر على حساب المالك بس");
                return out.toString();
            }
            String token = token(ctx);
            Res r = send("GET", COLLECTION + "?pageSize=300&key=" + API_KEY, null, token);
            if (r.code < 200 || r.code >= 300) {
                out.put("ok", false);
                out.put("error", errorOf(r));
                return out.toString();
            }
            JSONObject body = new JSONObject(r.body);
            JSONArray docs = body.optJSONArray("documents");
            JSONArray items = new JSONArray();
            for (int i = 0; docs != null && i < docs.length(); i++) {
                JSONObject o = itemOf(docs.optJSONObject(i));
                if (o != null) items.put(o);
            }
            out.put("ok", true);
            out.put("items", items);
            out.put("at", String.valueOf(System.currentTimeMillis()));
        } catch (Throwable t) {
            try {
                out.put("ok", false);
                out.put("error", String.valueOf(t.getMessage()));
            } catch (Exception ignored) {
            }
        }
        return out.toString();
    }

    /** مستند فاتورة واحدة → JSON اللي الواجهة بتقراه */
    private static JSONObject itemOf(JSONObject d) throws Exception {
        if (d == null) return null;
        JSONObject f = d.optJSONObject("fields");
        if (f == null) return null;
        JSONObject o = new JSONObject();
        String name = d.optString("name", "");
        o.put("id", name.substring(name.lastIndexOf('/') + 1));
        o.put("decree", sv(f, "decree"));
        o.put("department", sv(f, "department"));
        o.put("opDate", sv(f, "opDate"));
        o.put("itemCount", iv(f, "itemCount"));
        o.put("total", dv(f, "total"));
        o.put("savedAt", sv(f, "savedAt"));
        JSONObject pat = mv(f, "patient");
        o.put("patient", pat == null ? "" : sv(pat, "name"));
        JSONArray its = new JSONArray();
        JSONArray vals = av(f, "items");
        for (int j = 0; vals != null && j < vals.length(); j++) {
            JSONObject it = vals.optJSONObject(j);
            JSONObject m = it == null ? null : it.optJSONObject("mapValue");
            JSONObject mf = m == null ? null : m.optJSONObject("fields");
            if (mf == null) continue;
            JSONObject row = new JSONObject();
            row.put("name", sv(mf, "name"));
            row.put("code", sv(mf, "code"));
            row.put("qty", dv(mf, "qty"));
            row.put("unit", sv(mf, "unit"));
            row.put("price", dv(mf, "price"));
            row.put("amount", dv(mf, "amount"));
            its.put(row);
        }
        o.put("items", its);
        return o;
    }

    /* ---------- حساب المالك: دخول مرة واحدة، وبعدها التوكن بيتجدد لوحده ---------- */

    static boolean isOwner(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String r = p.getString("orefresh", null);
        return r != null && r.length() > 0;
    }

    static String ownerStatus(Context ctx) {
        JSONObject out = new JSONObject();
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            out.put("owner", isOwner(ctx));
            out.put("email", p.getString("oemail", ""));
        } catch (Throwable t) {
            try {
                out.put("owner", false);
            } catch (Exception ignored) {
            }
        }
        return out.toString();
    }

    static String ownerSignIn(Context ctx, String email, String password) {
        JSONObject out = new JSONObject();
        try {
            JSONObject body = new JSONObject();
            body.put("email", String.valueOf(email == null ? "" : email).trim());
            body.put("password", String.valueOf(password == null ? "" : password));
            body.put("returnSecureToken", true);
            Res r = send("POST", SIGN_IN, body.toString(), null);
            if (r.code < 200 || r.code >= 300) {
                out.put("ok", false);
                out.put("error", authError(r));
                return out.toString();
            }
            JSONObject o = new JSONObject(r.body);
            String uid = o.optString("localId", "");
            if (!OWNER_UID.equals(uid)) {
                out.put("ok", false);
                out.put("error", "الحساب ده مش حساب المالك");
                return out.toString();
            }
            SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            p.edit()
                    .putString("orefresh", o.optString("refreshToken", ""))
                    .putString("otoken", o.optString("idToken", ""))
                    .putLong("oexp", System.currentTimeMillis() + o.optLong("expiresIn", 3600L) * 1000L)
                    .putString("oemail", o.optString("email", ""))
                    .apply();
            out.put("ok", true);
            out.put("email", o.optString("email", ""));
        } catch (Throwable t) {
            try {
                out.put("ok", false);
                out.put("error", String.valueOf(t.getMessage()));
            } catch (Exception ignored) {
            }
        }
        return out.toString();
    }

    static void ownerSignOut(Context ctx) {
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .remove("orefresh").remove("otoken").remove("oexp").remove("oemail").apply();
        } catch (Throwable ignored) {
        }
    }

    private static String authError(Res r) {
        String m = "";
        try {
            m = new JSONObject(r.body).optJSONObject("error").optString("message", "");
        } catch (Exception ignored) {
        }
        if (m.contains("EMAIL_NOT_FOUND") || m.contains("INVALID_PASSWORD") || m.contains("INVALID_LOGIN_CREDENTIALS")
                || m.contains("INVALID_EMAIL")) {
            return "الإيميل أو كلمة السر غلط";
        }
        if (m.contains("TOO_MANY_ATTEMPTS")) return "محاولات كتير — استنى شوية وجرب تاني";
        if (m.contains("USER_DISABLED")) return "الحساب مقفول";
        return m.length() > 0 ? m : ("HTTP " + r.code);
    }

    /** استدعاء فاتورة واحدة برقم القرار بالظبط (بدون قايمة) */
    static String lookupJson(Context ctx, String decree) {
        JSONObject out = new JSONObject();
        try {
            String dec = onlyDigits(decree);
            if (dec.length() == 0) {
                out.put("ok", false);
                out.put("error", "اكتب رقم القرار بالأرقام");
                return out.toString();
            }
            String token = token(ctx);
            Res r = send("GET", BY_DECREE + "/" + dec + "?key=" + API_KEY, null, token);
            if (r.code == 404) {
                out.put("ok", false);
                out.put("error", "notfound");
                return out.toString();
            }
            if (r.code < 200 || r.code >= 300) {
                out.put("ok", false);
                out.put("error", errorOf(r));
                return out.toString();
            }
            JSONObject item = itemOf(new JSONObject(r.body));
            if (item == null) {
                out.put("ok", false);
                out.put("error", "notfound");
                return out.toString();
            }
            out.put("ok", true);
            out.put("item", item);
        } catch (Throwable t) {
            try {
                out.put("ok", false);
                out.put("error", String.valueOf(t.getMessage()));
            } catch (Exception ignored) {
            }
        }
        return out.toString();
    }

    /** حذف فاتورة من السيرفر: المستند + فهرس رقم القرار — للمالك بس */
    static String deleteJson(Context ctx, String id, String decree) {
        JSONObject out = new JSONObject();
        try {
            if (!isOwner(ctx)) {
                out.put("ok", false);
                out.put("error", "الحذف من السيرفر على حساب المالك بس");
                return out.toString();
            }
            String token = token(ctx);
            String sid = safeId(id);
            String dec = onlyDigits(decree);
            Res a = send("DELETE", COLLECTION + "/" + sid + "?key=" + API_KEY, null, token);
            boolean okA = a.code >= 200 && a.code < 300;
            if (!okA) {
                out.put("ok", false);
                out.put("error", errorOf(a));
                return out.toString();
            }
            if (dec.length() > 0) {
                Res b = send("DELETE", BY_DECREE + "/" + dec + "?key=" + API_KEY, null, token);
                boolean okB = (b.code >= 200 && b.code < 300) || b.code == 404;
                if (!okB) {
                    out.put("ok", false);
                    out.put("error", "الفاتورة اتشالت بس الفهرس مالوش: " + errorOf(b));
                    return out.toString();
                }
            }
            out.put("ok", true);
            out.put("id", String.valueOf(id == null ? "" : id));
            out.put("decree", dec);
        } catch (Throwable t) {
            try {
                out.put("ok", false);
                out.put("error", String.valueOf(t.getMessage()));
            } catch (Exception ignored) {
            }
        }
        return out.toString();
    }

    /** مرة واحدة لحساب المالك: يكتب فهرس byDecree لكل فاتورة قديمة */
    static String syncDecreeJson(Context ctx) {
        JSONObject out = new JSONObject();
        try {
            if (!isOwner(ctx)) {
                out.put("ok", false);
                out.put("error", "owner_only");
                return out.toString();
            }
            String token = token(ctx);
            Res r = send("GET", COLLECTION + "?pageSize=300&key=" + API_KEY, null, token);
            if (r.code < 200 || r.code >= 300) {
                out.put("ok", false);
                out.put("error", errorOf(r));
                return out.toString();
            }
            JSONArray docs = new JSONObject(r.body).optJSONArray("documents");
            int n = 0, written = 0;
            for (int i = 0; docs != null && i < docs.length(); i++) {
                JSONObject d = docs.optJSONObject(i);
                JSONObject f = d == null ? null : d.optJSONObject("fields");
                if (f == null) continue;
                String dec = onlyDigits(sv(f, "decree"));
                if (dec.length() == 0) continue;
                n++;
                JSONObject doc = new JSONObject();
                doc.put("fields", f);
                Res w = send("PATCH", BY_DECREE + "/" + dec + "?key=" + API_KEY, doc.toString(), token);
                if (w.code >= 200 && w.code < 300) written++;
            }
            out.put("ok", true);
            out.put("count", n);
            out.put("written", written);
        } catch (Throwable t) {
            try {
                out.put("ok", false);
                out.put("error", String.valueOf(t.getMessage()));
            } catch (Exception ignored) {
            }
        }
        return out.toString();
    }

    private static String onlyDigits(String v) {
        String s = String.valueOf(v == null ? "" : v);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') b.append(c);
            else if (c >= 0x0660 && c <= 0x0669) b.append((char) (c - 0x0660 + '0'));
            else if (c >= 0x06F0 && c <= 0x06F9) b.append((char) (c - 0x06F0 + '0'));
        }
        return b.toString();
    }

    private static String decreeOfDoc(String docJson) {
        try {
            JSONObject f = new JSONObject(docJson).optJSONObject("fields");
            return f == null ? "" : onlyDigits(sv(f, "decree"));
        } catch (Exception e) {
            return "";
        }
    }

    private static String sv(JSONObject f, String k) {
        JSONObject v = f.optJSONObject(k);
        return v == null ? "" : v.optString("stringValue", "");
    }

    private static double dv(JSONObject f, String k) {
        JSONObject v = f.optJSONObject(k);
        if (v == null) return 0;
        if (v.has("doubleValue")) return v.optDouble("doubleValue", 0);
        if (v.has("integerValue")) {
            try {
                return Double.parseDouble(v.optString("integerValue", "0"));
            } catch (Exception e) {
                return 0;
            }
        }
        return 0;
    }

    private static int iv(JSONObject f, String k) {
        JSONObject v = f.optJSONObject(k);
        if (v == null) return 0;
        try {
            return Integer.parseInt(v.optString("integerValue", "0"));
        } catch (Exception e) {
            return (int) dv(f, k);
        }
    }

    private static JSONObject mv(JSONObject f, String k) {
        JSONObject v = f.optJSONObject(k);
        JSONObject m = v == null ? null : v.optJSONObject("mapValue");
        return m == null ? null : m.optJSONObject("fields");
    }

    private static JSONArray av(JSONObject f, String k) {
        JSONObject v = f.optJSONObject(k);
        JSONObject a = v == null ? null : v.optJSONObject("arrayValue");
        return a == null ? null : a.optJSONArray("values");
    }

    private static String errorOf(Res r) {
        try {
            JSONObject o = new JSONObject(r.body);
            JSONObject e = o.optJSONObject("error");
            if (e != null) {
                String m = e.optString("message", "");
                if (m.length() > 0) return m + " (" + r.code + ")";
            }
        } catch (Exception ignored) {
        }
        return "HTTP " + r.code;
    }

    private static String safeId(String id) {
        String s = String.valueOf(id == null ? "" : id).trim();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < 120; i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '_') {
                b.append(c);
            } else {
                b.append('-');
            }
        }
        if (b.length() == 0) b.append("inv-").append(System.currentTimeMillis());
        return b.toString();
    }

    private static String token(Context ctx) throws Exception {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean owner = isOwner(ctx);
        String tk = owner ? "otoken" : "token";
        String rk = owner ? "orefresh" : "refresh";
        String ek = owner ? "oexp" : "exp";

        String tok = p.getString(tk, null);
        long exp = p.getLong(ek, 0L);
        if (tok != null && tok.length() > 0 && System.currentTimeMillis() < exp - 60000L) return tok;

        String refresh = p.getString(rk, null);
        if (refresh != null && refresh.length() > 0) {
            Res r = send("POST", REFRESH,
                    "{\"grant_type\":\"refresh_token\",\"refresh_token\":" + JSONObject.quote(refresh) + "}", null);
            if (r.code >= 200 && r.code < 300) {
                JSONObject o = new JSONObject(r.body);
                String t = o.optString("id_token", "");
                if (t.length() > 0) {
                    save(p, owner, t, o.optString("refresh_token", refresh), o.optLong("expires_in", 3600L));
                    return t;
                }
            }
            if (owner) throw new Exception("جلسة المالك خلصت — سجّل دخول تاني");
        }
        if (owner) throw new Exception("سجّل دخول بحساب المالك الأول");

        Res s = send("POST", SIGN_UP, "{\"returnSecureToken\":true}", null);
        if (s.code < 200 || s.code >= 300) throw new Exception("sign-in failed: HTTP " + s.code);
        JSONObject o = new JSONObject(s.body);
        String t = o.optString("idToken", "");
        if (t.length() == 0) throw new Exception("sign-in failed: no token");
        save(p, false, t, o.optString("refreshToken", ""), o.optLong("expiresIn", 3600L));
        return t;
    }

    private static void save(SharedPreferences p, boolean owner, String token, String refresh, long expiresInSeconds) {
        p.edit()
                .putString(owner ? "otoken" : "token", token)
                .putString(owner ? "orefresh" : "refresh", refresh)
                .putLong(owner ? "oexp" : "exp", System.currentTimeMillis() + expiresInSeconds * 1000L)
                .apply();
    }

    private static final class Res {
        final int code;
        final String body;

        Res(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static Res send(String method, String url, String body, String bearer) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
            if (body != null) {
                c.setDoOutput(true);
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(bytes.length);
                OutputStream os = c.getOutputStream();
                os.write(bytes);
                os.flush();
                os.close();
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            return new Res(code, readAll(in));
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) sb.append(line);
        r.close();
        return sb.toString();
    }
}
