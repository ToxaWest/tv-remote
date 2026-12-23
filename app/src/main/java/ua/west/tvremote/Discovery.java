package ua.west.tvremote;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

/** Finds Android TVs advertising the remote service (_androidtvremote2._tcp) on the local network. */
final class Discovery {

    static final String TYPE = "_androidtvremote2._tcp";

    interface Listener {
        void onFound(String name, String host);
    }

    private final NsdManager nsd;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<NsdManager.ServiceInfoCallback> callbacks = new ArrayList<>();
    private NsdManager.DiscoveryListener discovery;

    Discovery(Context context, Listener listener) {
        this.nsd = context.getSystemService(NsdManager.class);
        this.listener = listener;
    }

    void start() {
        if (discovery != null) return;
        discovery = new NsdManager.DiscoveryListener() {
            @Override public void onStartDiscoveryFailed(String t, int e) { }
            @Override public void onStopDiscoveryFailed(String t, int e) { }
            @Override public void onDiscoveryStarted(String t) { }
            @Override public void onDiscoveryStopped(String t) { }
            @Override public void onServiceLost(NsdServiceInfo info) { }

            @Override
            public void onServiceFound(NsdServiceInfo info) {
                resolve(info);
            }
        };
        nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, discovery);
    }

    private void resolve(NsdServiceInfo info) {
        NsdManager.ServiceInfoCallback cb = new NsdManager.ServiceInfoCallback() {
            @Override public void onServiceInfoCallbackRegistrationFailed(int e) { }
            @Override public void onServiceLost() { }
            @Override public void onServiceInfoCallbackUnregistered() { }

            @Override
            public void onServiceUpdated(NsdServiceInfo s) {
                String host = pickHost(s.getHostAddresses());
                if (host != null) {
                    String name = s.getServiceName();
                    main.post(() -> {
                        if (discovery != null) listener.onFound(name, host);
                    });
                }
            }
        };
        synchronized (callbacks) {
            callbacks.add(cb);
        }
        try {
            nsd.registerServiceInfoCallback(info, Runnable::run, cb);
        } catch (IllegalArgumentException ignored) {
            // already registered for this service
        }
    }

    private static String pickHost(List<InetAddress> addresses) {
        String fallback = null;
        for (InetAddress a : addresses) {
            if (a instanceof Inet4Address) return a.getHostAddress();
            if (fallback == null) fallback = a.getHostAddress();
        }
        return fallback;
    }

    void stop() {
        if (discovery != null) {
            try { nsd.stopServiceDiscovery(discovery); } catch (IllegalArgumentException ignored) { }
            discovery = null;
        }
        synchronized (callbacks) {
            for (NsdManager.ServiceInfoCallback cb : callbacks) {
                try { nsd.unregisterServiceInfoCallback(cb); } catch (IllegalArgumentException ignored) { }
            }
            callbacks.clear();
        }
    }
}
