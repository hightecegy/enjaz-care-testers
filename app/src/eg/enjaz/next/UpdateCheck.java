package eg.enjaz.next;

import android.content.Context;
import android.content.pm.PackageInfo;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** فحص التحديث: بيقرا رقم آخر نسخة منشورة على السيرفر ويقارنه بالنسخة المثبتة. */
final class UpdateCheck {

    private static final String MANIFEST = "https://enjaz-care.pages.dev/version.json";
    private static final String FALLBACK_URL = "https://enjaz-care.pages.dev/get/mobi";

    private UpdateCheck() {
    }

    static String checkJson(Context ctx) {
        JSONObject out = new JSONObject();
        try {
            int cur = 0;
            String curName = "";
            try {
                PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
                cur = pi.versionCode;
                curName = String.valueOf(pi.versionName);
            } catch (Throwable ignored) {
            }
            // مقارنة أرقام النسخ فقط. أي قيمة مش سليمة = مفيش إشعار خالص.
            if (cur <= 0) {
                out.put("ok", false);
                out.put("error", "no_local_version");
                return out.toString();
            }
            String body = get(MANIFEST + "?t=" + System.currentTimeMillis());
            JSONObject v = new JSONObject(body);
            String app = v.optString("app", "");
            if (app.length() > 0 && !app.equals(ctx.getPackageName())) {
                out.put("ok", false);
                out.put("error", "other_app");
                return out.toString();
            }
            int latest = v.optInt("versionCode", 0);
            if (latest <= 0) {
                out.put("ok", false);
                out.put("error", "no_server_version");
                return out.toString();
            }
            out.put("ok", true);
            out.put("current", cur);
            out.put("currentName", curName);
            out.put("versionCode", latest);
            out.put("versionName", v.optString("versionName", ""));
            out.put("url", v.optString("url", FALLBACK_URL));
            out.put("notes", v.optString("notes", ""));
            out.put("newer", latest > cur);
            try {
                CrashLog.write(ctx, "update-check", "installed=" + cur + " server=" + latest + " newer=" + (latest > cur));
            } catch (Throwable ignored) {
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

    private static String get(String url) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setRequestProperty("Cache-Control", "no-cache");
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
            InputStream in = c.getInputStream();
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
            return sb.toString();
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
