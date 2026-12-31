package eg.enjaz.next;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import org.json.JSONObject;

import java.security.SecureRandom;

/**
 * مفتاح الإيقاف عن بُعد — 1.54.
 *
 * القرار من السيرفر لكل جهاز (allowed)، ومفيش أي مقارنة sid محلي.
 *
 * 1.53:
 *  - شبكة بـDNS-over-HTTPS (Doh) — مش بنعتمد على DNS الراوتر.
 *  - سيرفرين: الأساسي هو الحكم، والاحتياطي بيتسأل بس لو الأساسي مش راد.
 *      الاثنان مش رادين → آخر رد محفوظ، ولو مفيش → بنفتح.
 *  - أول فحص بيخلص قبل الشاشة الرئيسية (3 ثواني سقف، ولو مفيش رد محفوظ).
 *
 * 1.54:
 *  - القرار بيتطبّق **فورًا** لما يوصل: مستمعين (Watch) بيتنادوا على الخيط الرئيسي
 *    بعد أي رد جديد، فالبوابة تتقفل والتطبيق يكمّل من غير إعادة تشغيل، ولو
 *    القرار اتغيّر لـمتوقف والتطبيق مفتوح البوابة تظهر على طول.
 *  - refreshNow() بيتجاوز فاصل الـ15 ثانية (البوابة بتستخدمه كل 3 ثواني).
 *  - رد بدأ قبل آخر تفعيل ناجح بيتجاهل (مايقلبش القرار الجديد لقديم).
 */
final class Switch {

    /** السيرفر الأساسي (Cloudflare Worker). */
    static final String HOST_PRIMARY = "https://hightec-switch.hightecegy.workers.dev";
    /** السيرفر الاحتياطي — بيتحدد لما يوصله اللينك. فاضي = مش مستخدم. */
    static final String HOST_BACKUP = "https://hightec-switch.pages.dev";

    static final String APP = "enjazcare";
    static final String UPDATE_URL = "https://drive.google.com/drive/folders/1Ar9Vsy17P34g1CNpR9-PGaoRuED6ksnm";

    static final int OK = 0;
    static final int STOPPED = 1;
    static final int UPDATE = 2;

    private static final Object LOCK = new Object();
    private static boolean refreshing = false;
    private static long lastTryAt = 0;
    private static final long MIN_GAP_MS = 15000;
    private static long lastFetchOkAt = 0;
    private static String lastDiag = "";
    /** آخر لحظة اتقبل فيها كود تفعيل — أي رد بدأ قبلها يبقى قديم ويتجاهل. */
    private static volatile long lastActivateAt = 0;

    /** مستمع لتغيّر القرار — بيتنادى على الخيط الرئيسي بعد أي رد جديد. */
    interface Watch { void onVerdict(int state); }

    private static final java.util.concurrent.CopyOnWriteArrayList<Watch> WATCHERS =
            new java.util.concurrent.CopyOnWriteArrayList<Watch>();
    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());

    static void addWatcher(Watch w) {
        if (w != null && !WATCHERS.contains(w)) WATCHERS.add(w);
    }

    static void removeWatcher(Watch w) {
        if (w != null) WATCHERS.remove(w);
    }

    /** بينادي كل المستمعين بالحالة الحالية — من غير ما يعطّل خيط الشبكة. */
    private static void notifyWatchers(Context c) {
        if (WATCHERS.isEmpty() || c == null) return;
        final Context app = c.getApplicationContext();
        MAIN.post(new Runnable() {
            @Override public void run() {
                int st = state(app);
                for (Watch w : WATCHERS) {
                    try { w.onVerdict(st); } catch (Throwable ignored) {}
                }
            }
        });
    }

    private Switch() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("hs_switch", Context.MODE_PRIVATE);
    }

    static String[] hosts() {
        if (HOST_BACKUP == null || HOST_BACKUP.trim().isEmpty()) {
            return new String[]{HOST_PRIMARY};
        }
        return new String[]{HOST_PRIMARY, HOST_BACKUP.trim()};
    }

    /** معرّف ثابت للتطبيق على الجهاز — عشوائي ومحلي، مش IMEI ولا أي بيانات شخصية. */
    static String deviceCode(Context c) {
        SharedPreferences p = prefs(c);
        String d = p.getString("device", "");
        if (d != null && d.length() >= 10) return d;
        final String A = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) sb.append(A.charAt(r.nextInt(A.length())));
        d = sb.toString();
        p.edit().putString("device", d).apply();
        return d;
    }

    /** اسم الجهاز للعرض في صفحة التحكم — الشركة + الموديل (مثال: Samsung SM-A556E). */
    static String deviceModel() {
        try {
            String man = android.os.Build.MANUFACTURER == null ? "" : android.os.Build.MANUFACTURER.trim();
            String mod = android.os.Build.MODEL == null ? "" : android.os.Build.MODEL.trim();
            if (!man.isEmpty()) {
                man = Character.toUpperCase(man.charAt(0)) + man.substring(1);
                if (!mod.isEmpty() && mod.toLowerCase().startsWith(man.toLowerCase())) return mod;
            }
            if (man.isEmpty()) return mod;
            if (mod.isEmpty()) return man;
            return man + " " + mod;
        } catch (Throwable t) {
            return "";
        }
    }

    static String versionName(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            if (pi.versionName != null && !pi.versionName.isEmpty()) return pi.versionName;
            return String.valueOf(pi.versionCode);
        } catch (Throwable t) {
            return "";
        }
    }

    static int versionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    private static String enc(String s) {
        try { return java.net.URLEncoder.encode(s == null ? "" : s, "UTF-8"); }
        catch (Throwable t) { return ""; }
    }

    /** الوقت المعتمد: أقصى ساعة الجهاز وآخر وقت موثوق من السيرفر. */
    static long now(Context c) {
        long dev = System.currentTimeMillis();
        long srv = prefs(c).getLong("serverNow", 0);
        return Math.max(dev, srv);
    }

    /** القرار النهائي من آخر رد محفوظ + الحد الأدنى للنسخة. */
    static int state(Context c) {
        try {
            SharedPreferences p = prefs(c);
            int vc = versionCode(c);
            int minV = p.getInt("minVersion", 0);
            if (minV > 0 && minV > vc) {
                diag(c, false, "minVersion=" + minV + " > versionCode=" + vc);
                return UPDATE;
            }
            if (!p.getBoolean("hasVerdict", false)) {
                diag(c, true, "no-verdict(fail-open)");
                return OK;
            }
            boolean allowed = p.getBoolean("allowed", true);
            diag(c, allowed, "");
            return allowed ? OK : STOPPED;
        } catch (Throwable t) {
            diag(c, true, "state fail " + t);
            return OK;
        }
    }

    private static void diag(Context c, boolean allowed, String extra) {
        try {
            SharedPreferences p = prefs(c);
            long until = p.getLong("allowedUntil", 0);
            String src = lastFetchOkAt > 0 ? "server" : "cache";
            String line = "allowed=" + allowed + " enabled=" + p.getBoolean("enabled", true)
                    + " until=" + (until == 0 ? "null" : String.valueOf(until))
                    + " source=" + src + (extra.isEmpty() ? "" : " " + extra);
            if (line.equals(lastDiag)) return;
            lastDiag = line;
            android.util.Log.i("switch", line);
        } catch (Throwable ignored) {}
    }

    static String message(Context c) {
        return prefs(c).getString("message", "");
    }

    /** قراءة القرار من السيرفر في الخلفية (بفاصل 15 ثانية). */
    static void refresh(final Context c) { refresh(c, false); }

    /** نفس الفحص بس من غير فاصل الـ15 ثانية — البوابة بتستخدمه كل 3 ثواني. */
    static void refreshNow(final Context c) { refresh(c, true); }

    private static void refresh(final Context c, boolean force) {
        if (c == null) return;
        synchronized (LOCK) {
            if (refreshing) return;
            long t = System.currentTimeMillis();
            if (!force && t - lastTryAt < MIN_GAP_MS) return;
            lastTryAt = t;
            refreshing = true;
        }
        final Context app = c.getApplicationContext();
        Thread th = new Thread(new Runnable() {
            @Override public void run() {
                try { fetchAndStore(app); }
                finally { synchronized (LOCK) { refreshing = false; } }
            }
        }, "hs-refresh");
        th.setDaemon(true);
        th.start();
    }

    /**
     * أول فحص قبل الشاشة الرئيسية: بيتنفذ **متزامن** بس لو مفيش أي رد محفوظ،
     * وبسقف 3 ثواني. لو فيه رد محفوظ، بيرجع فورًا من غير شبكة.
     */
    static void firstCheckBlocking(Context c) {
        try {
            if (c == null) return;
            if (prefs(c).getBoolean("hasVerdict", false)) return;
            final Context app = c.getApplicationContext();
            Thread th = new Thread(new Runnable() {
                @Override public void run() { fetchAndStore(app); }
            }, "hs-first");
            th.setDaemon(true);
            long t0 = System.currentTimeMillis();
            th.start();
            th.join(3000);
            if (th.isAlive()) {
                android.util.Log.i("switch", "أول فحص عدّى 3000ms — كمّلنا بـ" +
                        (prefs(app).getBoolean("hasVerdict", false) ? "رد وصل" : "مفيش رد (fail-open)"));
            } else {
                android.util.Log.i("switch", "أول فحص خلص في " + (System.currentTimeMillis() - t0) + "ms"
                        + " verdict=" + prefs(app).getBoolean("hasVerdict", false));
            }
        } catch (Throwable t) {
            android.util.Log.i("switch", "أول فحص فشل " + t);
        }
    }

    /**
     * بياخد القرار من **الأساسي** طول ما بيرد. الاحتياطي بيتسأل بس لو الأساسي مش راد
     * (مش راد = استثناء أو عدّى المهلة). لو الاتنين مش رادين → آخر رد محفوظ، ولو مفيش → بنفتح.
     */
    private static void fetchAndStore(Context app) {
        final long reqStart = System.currentTimeMillis();
        String[] hosts = hosts();
        JSONObject verdict = null;
        String usedHost = "";
        for (String host : hosts) {
            try {
                String url = host + "/v1/flags?app=" + APP
                        + "&device=" + deviceCode(app)
                        + "&model=" + enc(deviceModel())
                        + "&ver=" + enc(versionName(app));
                long t0 = System.currentTimeMillis();
                verdict = new JSONObject(Doh.get(url, 4000, 5000));
                usedHost = host;
                android.util.Log.i("switch", "flags ok host=" + host + " in " + (System.currentTimeMillis() - t0)
                        + "ms allowed=" + verdict.optBoolean("allowed", true)
                        + " enabled=" + verdict.optBoolean("enabled", true));
                break;
            } catch (Throwable t) {
                // 1.53: بنسجل السبب بدل ما نبلعه — عشان نعرف من جهازه ليه النداء فشل
                android.util.Log.i("switch", "flags FAIL host=" + host + " · " + t.getClass().getSimpleName()
                        + (t.getMessage() == null ? "" : ":" + t.getMessage()));
            }
        }
        if (verdict == null) {
            android.util.Log.i("switch", "مفيش أي سيرفر رد — آخر رد محفوظ هو اللي بيمشي");
            return;
        }
        boolean allowed = verdict.optBoolean("allowed", true);
        boolean enabled = verdict.optBoolean("enabled", true);
        int minV = verdict.optInt("minVersion", 0);
        long until = verdict.optLong("until", 0);
        long srvNow = verdict.optLong("now", 0);
        String msg = verdict.optString("message", "");
        SharedPreferences p = prefs(app);
        // 1.54: رد بدأ قبل ما التفعيل ينجح مايقلبش القرار الجديد لقديم
        if (lastActivateAt > reqStart) {
            android.util.Log.i("switch", "رد قديم اتجاهل (بدأ قبل التفعيل) allowed=" + allowed + " from=" + usedHost);
            return;
        }
        boolean had = p.getBoolean("hasVerdict", false);
        boolean prevAllowed = p.getBoolean("allowed", true);
        int prevMin = p.getInt("minVersion", 0);
        SharedPreferences.Editor e = p.edit();
        e.putBoolean("enabled", enabled);
        e.putBoolean("allowed", allowed);
        e.putBoolean("allowedPresent", true);
        e.putLong("allowedUntil", until);
        e.putString("message", msg);
        e.putInt("minVersion", minV);
        if (srvNow > 0) e.putLong("serverNow", Math.max(srvNow, p.getLong("serverNow", 0)));
        e.putBoolean("hasVerdict", true);
        e.putLong("checkedAt", System.currentTimeMillis());
        e.apply();
        lastFetchOkAt = System.currentTimeMillis();
        boolean changed = !had || prevAllowed != allowed || prevMin != minV;
        android.util.Log.i("switch", "verdict allowed=" + allowed + " enabled=" + enabled
                + " minVersion=" + minV + " until=" + until + " from=" + usedHost
                + (changed ? " CHANGED" : " (same)"));
        // 1.54: القرار الجديد بيتطبّق فورًا على الواجهة (البوابة تتقفل / تظهر) بدل ما نستنى الفحص الدوري
        if (changed) notifyWatchers(app);
    }

    interface Cb {
        void done(boolean ok, String msg);
    }

    /** تفعيل أونلاين — بيجرب السيرفرات بالترتيب لحد ما واحد يقبل. */
    static void activate(final Context c, final String code, final Cb cb) {
        final Context app = c.getApplicationContext();
        final String clean = code == null ? "" : code.trim().toUpperCase();
        Thread th = new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = false;
                String msg = "مفيش اتصال — جرّب تاني";
                String lastErr = "";
                for (String host : hosts()) {
                    try {
                        JSONObject req = new JSONObject();
                        req.put("app", APP);
                        req.put("device", deviceCode(app));
                        req.put("code", clean);
                        req.put("model", deviceModel());
                        req.put("ver", versionName(app));
                        JSONObject o = new JSONObject(Doh.post(host + "/v1/activate", req.toString(), 4000, 6000));
                        ok = o.optBoolean("ok", false);
                        if (ok) {
                            long until = o.optLong("until", 0);
                            long srvNow = o.optLong("now", 0);
                            // 1.54: التفعيل بيغلب أي رد كان في الطريق
                            lastActivateAt = System.currentTimeMillis();
                            SharedPreferences p = prefs(app);
                            SharedPreferences.Editor e = p.edit();
                            e.putString("actCode", clean);
                            e.putLong("actUntil", until);
                            e.putBoolean("allowed", true);
                            e.putBoolean("allowedPresent", true);
                            e.putLong("allowedUntil", until);
                            e.putBoolean("hasVerdict", true);
                            if (srvNow > 0) e.putLong("serverNow", Math.max(srvNow, p.getLong("serverNow", 0)));
                            e.apply();
                            lastFetchOkAt = System.currentTimeMillis();
                            android.util.Log.i("switch", "activate ok host=" + host + " until=" + until
                                    + " device=" + deviceCode(app));
                            msg = "اتفعّل ✓";
                            notifyWatchers(app);
                            break;
                        } else {
                            String r = o.optString("reason", "");
                            if ("used".equals(r)) msg = "الكود ده مستخدم على جهاز تاني";
                            else if ("wrong code".equals(r)) msg = "الكود مش صح";
                            else if ("no code".equals(r)) msg = "الكود مش موجود";
                            else msg = "الكود مش صح";
                        }
                    } catch (Throwable t) {
                        lastErr = t.getClass().getSimpleName();
                        android.util.Log.i("switch", "activate FAIL host=" + host + " · " + lastErr);
                    }
                }
                if (!ok && !lastErr.isEmpty() && "مفيش اتصال — جرّب تاني".equals(msg)) {
                    msg = "مفيش اتصال — جرّب تاني";
                }
                cb.done(ok, msg);
            }
        }, "hs-activate");
        th.setDaemon(true);
        th.start();
    }
}
