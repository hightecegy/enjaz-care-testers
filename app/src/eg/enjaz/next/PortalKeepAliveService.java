package eg.enjaz.next;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * خدمة خفيفة بتخلي النظام ما يقتلش الويب فيو وقت الرفع.
 * إشعار هادي ودائم، وبتتقفل أول ما التشغيل يخلص.
 */
public class PortalKeepAliveService extends Service {

    private static final String CHANNEL = "portal_keepalive";
    private static final int NOTIF_ID = 7711;

    public static void start(Context c) {
        try {
            c.startService(new Intent(c, PortalKeepAliveService.class));
        } catch (Throwable ignored) {
        }
    }

    public static void stop(Context c) {
        try {
            c.stopService(new Intent(c, PortalKeepAliveService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                NotificationChannel ch = new NotificationChannel(CHANNEL, "رفع الفاتورة",
                        NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                ch.enableVibration(false);
                ch.setSound(null, null);
                nm.createNotificationChannel(ch);
            }
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CHANNEL)
                    : new Notification.Builder(this);
            b.setContentTitle("إنجاز — رفع الفاتورة شغال")
                    .setContentText("سيب التطبيق في الخلفية، الإدخال مكمّل")
                    .setSmallIcon(android.R.drawable.stat_sys_upload)
                    .setOngoing(true)
                    .setPriority(Notification.PRIORITY_LOW);
            startForeground(NOTIF_ID, b.build());
        } catch (Throwable t) {
            try {
                stopSelf();
            } catch (Throwable ignored) {
            }
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
