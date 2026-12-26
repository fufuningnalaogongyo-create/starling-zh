package io.github.juanluci.starling;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import android.util.Log;
import net.burningtnt.terracotta.TerracottaAndroidAPI;

/* loaded from: classes.dex */
public class TerracottaVpnService extends VpnService {
    public static final String ACTION_PREPARE = "io.github.juanluci.starling.TERRACOTTA_PREPARE";
    public static final String ACTION_START = "io.github.juanluci.starling.TERRACOTTA_START";
    private static final String CHANNEL = "terracotta";
    private static final int NOTIFICATION_ID = 7101;
    private static volatile TerracottaVpnService instance;
    private ParcelFileDescriptor tun;

    public static int tunFd() {
        ParcelFileDescriptor parcelFileDescriptor;
        TerracottaVpnService terracottaVpnService = instance;
        if (terracottaVpnService == null || (parcelFileDescriptor = terracottaVpnService.tun) == null) {
            return -1;
        }
        return parcelFileDescriptor.getFd();
    }

    @Override // android.app.Service
    public int onStartCommand(Intent intent, int i, int i2) {
        instance = this;
        // A foreground service the system refuses ends here instead of taking the process down:
        // the room still runs, only the notification is missing.
        if (!startInForeground()) {
            stopSelf();
            return 2;
        }
        try {
            return onCommand(intent);
        } catch (Throwable th) {
            Log.w("StarlingTC", "vpn start failed", th);
            stopSelf();
            return 2;
        }
    }

    private int onCommand(Intent intent) {
        if (intent != null && ACTION_PREPARE.equals(intent.getAction())) {
            new Thread(new Runnable() {                 @Override // java.lang.Runnable
                public final void run() {
                    TerracottaVpnService.this.m21xa9bc14bb();
                }
            }, "starling-terracotta-prepare-timeout").start();
            return 1;
        }
        if (intent == null || !ACTION_START.equals(intent.getAction())) {
            stopSelf();
            return 2;
        }
        final VpnService.Builder session = new Builder().setSession("Starling 联机");
        try {
            session.addDisallowedApplication(getPackageName());
        } catch (PackageManager.NameNotFoundException unused) {
        }
        // The request can still be on its way when this service starts: wait off the main thread
        // for it (Terracotta gives it 30 seconds), then take the tunnel it asks for.
        new Thread(new Runnable() {                 @Override // java.lang.Runnable
            public final void run() {
                TerracottaVpnService.this.establish(session);
            }
        }, "starling-terracotta-establish").start();
        return 1;
    }

    private void establish(VpnService.Builder session) {
        for (int i = 0; i < 80; i++) {
            try {
                TerracottaAndroidAPI.VpnServiceRequest request = TerracottaAndroidAPI.getPendingVpnServiceRequest();
                this.tun = request.startVpnService(session);
                Log.i("StarlingTC", "vpn established fd=" + tunFd());
                return;
            } catch (IllegalStateException waiting) {
                try {
                    Thread.sleep(250L);
                } catch (InterruptedException stop) {
                    stopSelf();
                    return;
                }
            } catch (Throwable th) {
                Log.w("StarlingTC", "vpn establish failed", th);
                stopSelf();
                return;
            }
        }
        Log.w("StarlingTC", "no vpn request arrived");
        stopSelf();
    }
    /* renamed from: lambda$onStartCommand$0$io-github-juanluci-starling-TerracottaVpnService, reason: not valid java name */
    public /* synthetic */ void m21xa9bc14bb() {
        try {
            Thread.sleep(90000L);
            if (tunFd() < 0) {
                stopSelf();
            }
        } catch (InterruptedException unused) {
        }
    }

    private boolean startInForeground() {
        try {
            NotificationManager notificationManager = (NotificationManager) getSystemService(NotificationManager.class);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(new NotificationChannel(CHANNEL, "联机", 2));
            }
            startForeground(NOTIFICATION_ID, new Notification.Builder(this, CHANNEL).setContentTitle("Starling 联机").setContentText("正在通过陶瓦联机连接").setSmallIcon(android.R.drawable.stat_sys_warning).setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, (Class<?>) GameActivity.class), 67108864)).build());
            return true;
        } catch (Throwable th) {
            Log.w("StarlingTC", "foreground refused", th);
            return false;
        }
    }

    @Override // android.net.VpnService
    public void onRevoke() {
        closeTun();
        stopSelf();
        super.onRevoke();
    }

    @Override // android.app.Service
    public void onDestroy() {
        closeTun();
        instance = null;
    }

    private void closeTun() {
        ParcelFileDescriptor fd = this.tun;
        if (fd != null) {
            try {
                fd.close();
            } catch (Exception unused) {
            }
            this.tun = null;
        }
    }
}
