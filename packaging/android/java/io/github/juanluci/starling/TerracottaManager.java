package io.github.juanluci.starling;

import android.app.Activity;
import android.content.Intent;
import android.net.VpnService;
import android.util.Log;
import net.burningtnt.terracotta.TerracottaAndroidAPI;

/* loaded from: classes.dex */
public final class TerracottaManager {
    private static Activity appActivity;
    private static boolean initialized;

    private TerracottaManager() {
    }

    public static synchronized String initialize(Activity activity) {
        synchronized (TerracottaManager.class) {
            if (initialized) {
                return null;
            }
            appActivity = activity;
            try {
                TerracottaAndroidAPI.Metadata initialize = TerracottaAndroidAPI.initialize(activity, new TerracottaAndroidAPI.VpnServiceCallback() {                     @Override // net.burningtnt.terracotta.TerracottaAndroidAPI.VpnServiceCallback
                    public final void onStartVpnService() {
                        TerracottaManager.onVpnRequested();
                    }
                });
                Log.i("StarlingTC", "terracotta " + initialize.getTerracottaVersion() + " / EasyTier " + initialize.getEasyTierVersion());
                initialized = true;
                return null;
            } catch (Throwable th) {
                return String.valueOf(th);
            }
        }
    }

    public static String state() {
        if (!initialized) {
            return "{\"state\":\"idle\"}";
        }
        try {
            return TerracottaAndroidAPI.getState();
        } catch (Throwable th) {
            return "{\"state\":\"error\",\"message\":\"" + th + "\"}";
        }
    }

    public static synchronized String startHosting(Activity activity) {
        synchronized (TerracottaManager.class) {
            String initialize = initialize(activity);
            if (initialize != null) {
                return initialize;
            }
            try {
                String ensureConsent = ensureConsent(activity);
                if (ensureConsent != null) {
                    return ensureConsent;
                }
                vpnWatchdog(activity);
                TerracottaAndroidAPI.setScanning(null, "Starling");
                return null;
            } catch (Throwable th) {
                return String.valueOf(th);
            }
        }
    }

    public static synchronized String join(Activity activity, String str, String str2) {
        synchronized (TerracottaManager.class) {
            String initialize = initialize(activity);
            if (initialize != null) {
                return initialize;
            }
            try {
                if (TerracottaAndroidAPI.parseRoomCode(str) == null) {
                    return "房间号不对";
                }
                String ensureConsent = ensureConsent(activity);
                if (ensureConsent != null) {
                    return ensureConsent;
                }
                try {
                    TerracottaAndroidAPI.setWaiting();
                    Thread.sleep(200L);
                } catch (Throwable unused) {
                }
                if (!TerracottaAndroidAPI.setGuesting(str, str2)) {
                    return "加入失败";
                }
                vpnWatchdog(activity);
                return null;
            } catch (Throwable th) {
                return String.valueOf(th);
            }
        }
    }

    public static void stop() {
        if (initialized) {
            try {
                TerracottaAndroidAPI.setWaiting();
            } catch (Throwable th) {
                Log.w("StarlingTC", "setWaiting failed", th);
            }
            try {
                Activity activity = appActivity;
                if (activity != null) {
                    activity.stopService(new Intent(activity, (Class<?>) TerracottaVpnService.class));
                }
            } catch (Throwable th2) {
                Log.w("StarlingTC", "stop vpn service failed", th2);
            }
        }
    }

    private static void watchVpnRequest(Activity activity) {
        new Thread(new Runnable() {             @Override // java.lang.Runnable
            public final void run() {
                TerracottaManager.lambda$watchVpnRequest$0();
            }
        }, "starling-terracotta-vpn-watch").start();
    }
    public static /* synthetic */ void lambda$watchVpnRequest$0() {
        for (int i = 0; i < 40; i++) {
            try {
                Thread.sleep(500L);
                if (TerracottaAndroidAPI.getPendingVpnServiceRequest() != null) {
                    onVpnRequested();
                    return;
                }
            } catch (InterruptedException unused) {
                return;
            }
        }
    }

    private static String ensureConsent(final Activity activity) {
        try {
            if (VpnService.prepare(activity) == null) {
                prepareVpnService(activity);
                return null;
            }
            boolean[] zArr = {false};
            activity.runOnUiThread(new Runnable() {                 @Override // java.lang.Runnable
                public final void run() {
                    TerracottaManager.lambda$ensureConsent$0(activity);
                }
            });
            int i = 0;
            while (true) {
                if (i >= 240) {
                    break;
                }
                try {
                    Thread.sleep(250L);
                    if (VpnService.prepare(activity) == null) {
                        zArr[0] = true;
                        break;
                    }
                    i++;
                } catch (InterruptedException unused) {
                }
            }
            if (zArr[0]) {
                prepareVpnService(activity);
                return null;
            }
            return "需要允许 VPN 连接才能联机";
        } catch (Throwable th) {
            return "授权检查失败：" + th;
        }
    }
    public static /* synthetic */ void lambda$ensureConsent$0(Activity activity) {
        try {
            Intent prepare = VpnService.prepare(activity);
            if (prepare != null) {
                activity.startActivityForResult(prepare, 7101);
            }
        } catch (Throwable th) {
        }
    }

    private static void prepareVpnService(Activity activity) {
        try {
            Intent intent = new Intent(activity, (Class<?>) TerracottaVpnService.class);
            intent.setAction(TerracottaVpnService.ACTION_PREPARE);
            activity.startForegroundService(intent);
        } catch (Throwable th) {
            Log.w("StarlingTC", "prepare service failed", th);
        }
    }

    private static void vpnWatchdog(final Activity activity) {
        new Thread(new Runnable() {             @Override // java.lang.Runnable
            public final void run() {
                TerracottaManager.lambda$vpnWatchdog$0(activity);
            }
        }, "starling-terracotta-vpn-watchdog").start();
    }
    public static /* synthetic */ void lambda$vpnWatchdog$0(Activity activity) {
        for (int i = 0; i < 50; i++) {
            try {
                Thread.sleep(500L);
                try {
                    if (TerracottaAndroidAPI.getPendingVpnServiceRequest() != null) {
                        startVpnService(activity);
                    }
                } catch (Throwable unused) {
                }
            } catch (InterruptedException unused2) {
                return;
            }
        }
    }

    private static void startVpnService(Activity activity) {
        Intent intent = new Intent(activity, (Class<?>) TerracottaVpnService.class);
        intent.setAction(TerracottaVpnService.ACTION_START);
        try {
            activity.getClass();
        } catch (Throwable th) {
            try {
                activity.startForegroundService(intent);
            } catch (Throwable unused) {
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static void onVpnRequested() {
        try {
            final Activity activity = appActivity;
            if (activity == null) {
                Log.w("StarlingTC", "vpn requested with no activity");
            } else {
                activity.runOnUiThread(new Runnable() {                     @Override // java.lang.Runnable
                    public final void run() {
                        TerracottaManager.lambda$onVpnRequested$0(activity);
                    }
                });
            }
        } catch (Throwable th) {
        }
    }
    public static /* synthetic */ void lambda$onVpnRequested$0(Activity activity) {
        try {
            startVpnService(activity);
        } catch (Throwable th) {
        }
    }
}
