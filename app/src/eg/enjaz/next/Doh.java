package eg.enjaz.next;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * 1.53 — شبكة مستقلة عن DNS بتاع الراوتر.
 *
 * المشكلة اللي حصلت: راوتر بيوزّع DNS مش عارف يحل workers.dev، فكل نداء بيفشل
 * والتطبيق بيفتح على آخر حالة. الحل: نحل الاسم بـDNS-over-HTTPS، وبعدين نتصل
 * بالـIP على 443 مع SNI وHost صح للاسم — الشهادة بتتحقق على الاسم مش على الـIP.
 *
 * لو DoH فشل، بنرجع للمسار العادي (HttpsURLConnection على الاسم زي الأول).
 */
final class Doh {

    /** نقاط DoH — بنجربهم بالترتيب. */
    private static final String[] DOH = {
            "https://dns.google/resolve?type=A&name=",
            "https://cloudflare-dns.com/dns-query?type=A&name="
    };

    private Doh() {}

    /** GET نصي. بيرمي استثناء لو فشل — المتصل بيسجل السبب. */
    static String get(String url, int connectMs, int readMs) throws Exception {
        return exec("GET", url, null, connectMs, readMs);
    }

    static String post(String url, String body, int connectMs, int readMs) throws Exception {
        return exec("POST", url, body, connectMs, readMs);
    }

    private static String exec(String method, String urlStr, String body,
                               int connectMs, int readMs) throws Exception {
        URL u = new URL(urlStr);
        String host = u.getHost();
        boolean https = "https".equalsIgnoreCase(u.getProtocol());
        int port = u.getPort() > 0 ? u.getPort() : (https ? 443 : 80);
        String path = (u.getFile() == null || u.getFile().isEmpty()) ? "/" : u.getFile();

        java.util.List<InetAddress> ips = null;
        String dohErr = "";
        try { ips = resolve(host); } catch (Throwable t) { dohErr = t.getClass().getSimpleName(); }
        if (ips == null || ips.isEmpty()) {
            // مفيش DoH؟ المسار العادي (DNS النظام)
            android.util.Log.i("switch", "doh miss host=" + host + " " + dohErr + " → نظام");
            return plain(method, u, body, connectMs, readMs);
        }
        StringBuilder ipLog = new StringBuilder();
        for (InetAddress a : ips) ipLog.append(a.getHostAddress()).append(' ');
        android.util.Log.i("switch", "doh " + host + " → " + ipLog.toString().trim());

        // بنجرب كل الـIPs اللي رجعت — لو أول واحد مش راد، التاني بياخد دوره
        Throwable lastTry = null;
        for (InetAddress ip : ips) {
            try {
                return overIp(method, host, ip, port, path, body, connectMs, readMs, https);
            } catch (Throwable t) {
                lastTry = t;
                android.util.Log.i("switch", "ip fail " + ip.getHostAddress() + " · " + t.getClass().getSimpleName());
            }
        }
        // كل الـIPs فشلت → المسار العادي
        android.util.Log.i("switch", "كل IPs فشلت host=" + host + " → نظام");
        return plain(method, u, body, connectMs, readMs);
    }

    /** طلب HTTP فوق IP محدد، مع SNI/Host للاسم الأصلي. */
    private static String overIp(String method, String host, InetAddress ip, int port, String path,
                                 String body, int connectMs, int readMs, boolean https) throws Exception {
        Socket raw = new Socket();
        try {
            raw.connect(new InetSocketAddress(ip, port), connectMs);
            raw.setSoTimeout(readMs);
            Socket sock = raw;
            if (https) {
                SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
                SSLSocket ssl = (SSLSocket) f.createSocket(raw, host, port, true);
                ssl.setSoTimeout(readMs);
                ssl.startHandshake();
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, ssl.getSession())) {
                    throw new IOException("cert host mismatch " + host);
                }
                sock = ssl;
            }
            OutputStream out = sock.getOutputStream();
            byte[] bodyBytes = body == null ? new byte[0] : body.getBytes("UTF-8");
            StringBuilder req = new StringBuilder();
            req.append(method).append(' ').append(path).append(" HTTP/1.1\r\n");
            req.append("Host: ").append(host).append("\r\n");
            req.append("accept: application/json\r\n");
            req.append("user-agent: fastscan-trial\r\n");
            req.append("connection: close\r\n");
            if (bodyBytes.length > 0) {
                req.append("content-type: application/json\r\n");
                req.append("content-length: ").append(bodyBytes.length).append("\r\n");
            }
            req.append("\r\n");
            out.write(req.toString().getBytes("UTF-8"));
            if (bodyBytes.length > 0) out.write(bodyBytes);
            out.flush();
            String resp = readAll(sock.getInputStream());
            return resp;
        } finally {
            try { raw.close(); } catch (Throwable ignored) {}
        }
    }

    /** يحل الاسم بـDoH — بيرجع كل الـIPv4 (بحد أقصى 4). */
    private static java.util.List<InetAddress> resolve(String host) throws Exception {
        String last = "";
        for (String base : DOH) {
            try {
                String body = plain("GET", new URL(base + java.net.URLEncoder.encode(host, "UTF-8")),
                        null, 2500, 2500);
                String json = body.substring(body.indexOf('{'));
                JSONObject o = new JSONObject(json);
                JSONArray ans = o.optJSONArray("Answer");
                if (ans == null) { last = "no-answer"; continue; }
                java.util.List<InetAddress> out = new java.util.ArrayList<InetAddress>();
                for (int i = 0; i < ans.length() && out.size() < 4; i++) {
                    JSONObject a = ans.optJSONObject(i);
                    if (a == null) continue;
                    if (a.optInt("type", 0) != 1) continue;
                    String data = a.optString("data", "");
                    if (data.matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) {
                        out.add(InetAddress.getByName(data));
                    }
                }
                if (!out.isEmpty()) return out;
                last = "no-a-record";
            } catch (Throwable t) {
                last = t.getClass().getSimpleName();
            }
        }
        throw new IOException("doh " + last);
    }

    /** المسار العادي: HttpsURLConnection على الاسم. */
    private static String plain(String method, URL u, String body, int connectMs, int readMs)
            throws Exception {
        java.net.HttpURLConnection cn = (java.net.HttpURLConnection) u.openConnection();
        try {
            cn.setConnectTimeout(connectMs);
            cn.setReadTimeout(readMs);
            cn.setRequestMethod(method);
            cn.setRequestProperty("accept", "application/json");
            if (body != null) {
                cn.setDoOutput(true);
                cn.setRequestProperty("content-type", "application/json");
                OutputStream os = cn.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.flush();
                os.close();
            }
            int code = cn.getResponseCode();
            InputStream in = code >= 400 ? cn.getErrorStream() : cn.getInputStream();
            if (in == null) throw new IOException("http " + code);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            return new String(bos.toByteArray(), "UTF-8");
        } finally {
            try { cn.disconnect(); } catch (Throwable ignored) {}
        }
    }

    /** يقرا الرد كامل ويشيل الهيدرز، وبيفك chunked لو موجود. */
    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        String all = new String(bos.toByteArray(), "UTF-8");
        int sep = all.indexOf("\r\n\r\n");
        if (sep < 0) throw new IOException("bad response");
        String head = all.substring(0, sep);
        String body = all.substring(sep + 4);
        String lower = head.toLowerCase(Locale.US);
        int status = 0;
        try { status = Integer.parseInt(head.split("\\s+")[1]); } catch (Throwable ignored) {}
        if (lower.contains("transfer-encoding: chunked")) {
            body = dechunk(body);
        }
        if (status >= 400) throw new IOException("http " + status);
        return body;
    }

    private static String dechunk(String s) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            int nl = s.indexOf("\r\n", i);
            if (nl < 0) break;
            String lenHex = s.substring(i, nl).trim();
            int len;
            try { len = Integer.parseInt(lenHex, 16); } catch (Throwable t) { break; }
            if (len <= 0) break;
            int start = nl + 2;
            int end = Math.min(s.length(), start + len);
            out.append(s, start, end);
            i = end + 2;
        }
        return out.toString();
    }
}
