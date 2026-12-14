package top.saymzx.easycontrol.app.nearby;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.SocketException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

final class NearbyDiscovery {
    static final String LEGACY = "_adb._tcp";
    static final String CONNECT = "_adb-tls-connect._tcp";
    static final String PAIR = "_adb-tls-pairing._tcp";
    static final String PRESENCE = "_easycontrol._udp";
    private static final String LOCAL_NAME = "Easycontrol-" + UUID.randomUUID().toString();
    private static final String[] TYPES = {LEGACY, CONNECT, PAIR, PRESENCE};

    record Endpoint(String name, String type, InetAddress address, int port, boolean debuggingOff) {
        Endpoint(String name, String type, InetAddress address, int port) {
            this(name, type, address, port, false);
        }
        String host() { return address.getHostAddress(); }
        String displayAddress() {
            return (host().contains(":") ? "[" + host() + "]" : host()) + ":" + port;
        }
    }

    private record Key(String type, String name) {}
    private record Pending(Key key, NsdServiceInfo service) {}

    private final Handler main = new Handler(Looper.getMainLooper());
    private final NsdManager manager;
    private final Consumer<List<Endpoint>> changed;
    private final Map<Key, NsdServiceInfo> visible = new LinkedHashMap<>();
    private final Map<Key, Endpoint> endpoints = new LinkedHashMap<>();
    private final Map<Key, Object> trackers = new LinkedHashMap<>();
    private final List<NsdManager.DiscoveryListener> listeners = new ArrayList<>();
    private final ArrayDeque<Pending> queue = new ArrayDeque<>();
    private NsdManager.RegistrationListener registration;
    private DatagramSocket presenceSocket;
    private String registeredName = LOCAL_NAME;
    private boolean running;
    private boolean resolving;

    NearbyDiscovery(Context context, Consumer<List<Endpoint>> changed) {
        manager = (NsdManager) context.getSystemService(Context.NSD_SERVICE);
        this.changed = changed;
    }

    void start() {
        if (manager == null || running) return;
        running = true;
        for (String type : TYPES) discover(type);
        announce();
    }

    private void discover(String type) {
        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override public void onDiscoveryStarted(String ignored) {}
            @Override public void onDiscoveryStopped(String ignored) {}

            @Override public void onStartDiscoveryFailed(String ignored, int error) {
                main.post(() -> stopListener(this));
            }

            @Override public void onStopDiscoveryFailed(String ignored, int error) {}

            @Override public void onServiceFound(NsdServiceInfo service) {
                main.post(() -> {
                    if (!listeners.contains(this)) return;
                    if (type.equals(PRESENCE) && (LOCAL_NAME.equals(service.getServiceName())
                            || registeredName.equals(service.getServiceName()))) return;
                    Key key = new Key(type, service.getServiceName());
                    if (visible.putIfAbsent(key, service) == null) {
                        if (Build.VERSION.SDK_INT >= 34 && track(key, service)) return;
                        queue.add(new Pending(key, service));
                        resolveNext();
                    }
                });
            }

            @Override public void onServiceLost(NsdServiceInfo service) {
                main.post(() -> {
                    if (!listeners.contains(this)) return;
                    Key key = new Key(type, service.getServiceName());
                    visible.remove(key);
                    if (Build.VERSION.SDK_INT >= 34) untrack(key);
                    if (endpoints.remove(key) != null) publish();
                });
            }
        };
        listeners.add(listener);
        try {
            manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener);
        } catch (IllegalArgumentException | IllegalStateException | SecurityException ignored) {
            listeners.remove(listener);
        }
    }

    @androidx.annotation.RequiresApi(34)
    private boolean track(Key key, NsdServiceInfo service) {
        NsdManager.ServiceInfoCallback callback = new NsdManager.ServiceInfoCallback() {
            @Override public void onServiceInfoCallbackRegistrationFailed(int error) {
                if (trackers.remove(key, this) && visible.get(key) == service) {
                    queue.add(new Pending(key, service));
                    resolveNext();
                }
            }

            @Override public void onServiceUpdated(NsdServiceInfo current) {
                if (trackers.get(key) != this) return;
                List<InetAddress> addresses = current.getHostAddresses();
                InetAddress address = addresses.stream().filter(Inet4Address.class::isInstance)
                        .findFirst().orElse(addresses.isEmpty() ? null : addresses.get(0));
                updateEndpoint(key, current, address);
            }

            @Override public void onServiceLost() {
                if (trackers.get(key) == this && endpoints.remove(key) != null) publish();
            }

            @Override public void onServiceInfoCallbackUnregistered() {}
        };
        trackers.put(key, callback);
        try {
            manager.registerServiceInfoCallback(service, main::post, callback);
            return true;
        } catch (IllegalArgumentException | IllegalStateException | SecurityException ignored) {
            trackers.remove(key);
            return false;
        }
    }

    @androidx.annotation.RequiresApi(34)
    private void untrack(Key key) {
        Object callback = trackers.remove(key);
        if (callback == null) return;
        try {
            manager.unregisterServiceInfoCallback((NsdManager.ServiceInfoCallback) callback);
        } catch (IllegalArgumentException | IllegalStateException ignored) {
        }
    }

    private void updateEndpoint(Key key, NsdServiceInfo service, InetAddress address) {
        if (address == null || address.isAnyLocalAddress() || address.isMulticastAddress()
                || service.getPort() <= 0) return;
        try {
            if (java.net.NetworkInterface.getByInetAddress(address) != null) return;
        } catch (SocketException ignored) {
            return;
        }
        byte[] model = service.getAttributes().get("model");
        String label = PRESENCE.equals(key.type()) && model != null
                ? new String(model, java.nio.charset.StandardCharsets.UTF_8) : key.name();
        byte[] debugging = service.getAttributes().get("debug");
        boolean off = PRESENCE.equals(key.type()) && debugging != null && debugging.length == 1 && debugging[0] == '0';
        Endpoint endpoint = new Endpoint(label, key.type(), address, service.getPort(), off);
        if (!endpoint.equals(endpoints.put(key, endpoint))) publish();
    }

    @SuppressWarnings("deprecation")
    private void resolveNext() {
        if (resolving || !running) return;
        while (!queue.isEmpty()) {
            Pending pending = queue.remove();
            if (visible.get(pending.key()) != pending.service()) continue;
            resolving = true;
            try {
                manager.resolveService(pending.service(), new NsdManager.ResolveListener() {
                    @Override public void onResolveFailed(NsdServiceInfo service, int error) {
                        main.post(() -> {
                            if (visible.get(pending.key()) == pending.service()) visible.remove(pending.key());
                            resolving = false;
                            resolveNext();
                        });
                    }

                    @Override public void onServiceResolved(NsdServiceInfo service) {
                        main.post(() -> {
                            resolving = false;
                            if (visible.get(pending.key()) == pending.service()) {
                                updateEndpoint(pending.key(), service, service.getHost());
                            }
                            resolveNext();
                        });
                    }
                });
                return;
            } catch (IllegalArgumentException | IllegalStateException | SecurityException ignored) {
                resolving = false;
                visible.remove(pending.key());
            }
        }
    }

    private void publish() {
        changed.accept(new ArrayList<>(endpoints.values()));
    }

    private int debugState = -1;

    void setDebugState(int state) {
        if (debugState == state) return;
        debugState = state;
        if (running) {
            stopAnnouncing();
            announce();
        }
    }

    private void announce() {
        try {
            // DNS-SD presence beacon. There is no request handler on this UDP port.
            presenceSocket = new DatagramSocket(0);
            NsdServiceInfo service = new NsdServiceInfo();
            service.setServiceType(PRESENCE);
            service.setServiceName(LOCAL_NAME);
            service.setPort(presenceSocket.getLocalPort());
            service.setAttribute("model", android.os.Build.MODEL);
            if (debugState >= 0) service.setAttribute("debug", String.valueOf(debugState));
            NsdManager.RegistrationListener listener = new NsdManager.RegistrationListener() {
                @Override public void onRegistrationFailed(NsdServiceInfo service, int error) {
                    main.post(() -> {
                        if (registration == this) stopAnnouncing();
                    });
                }

                @Override public void onUnregistrationFailed(NsdServiceInfo service, int error) {}
                @Override public void onServiceUnregistered(NsdServiceInfo service) {}
                @Override public void onServiceRegistered(NsdServiceInfo service) {
                    main.post(() -> {
                        if (registration != this) return;
                        registeredName = service.getServiceName();
                        Key key = new Key(PRESENCE, registeredName);
                        visible.remove(key);
                        if (Build.VERSION.SDK_INT >= 34) untrack(key);
                        if (endpoints.remove(key) != null) publish();
                    });
                }
            };
            registration = listener;
            manager.registerService(service, NsdManager.PROTOCOL_DNS_SD, listener);
        } catch (SocketException | IllegalArgumentException | IllegalStateException | SecurityException ignored) {
            stopAnnouncing();
        }
    }

    void stop() {
        running = false;
        for (NsdManager.DiscoveryListener listener : new ArrayList<>(listeners)) stopListener(listener);
        stopAnnouncing();
        if (Build.VERSION.SDK_INT >= 34) {
            for (Key key : new ArrayList<>(trackers.keySet())) untrack(key);
        }
        queue.clear();
        visible.clear();
        endpoints.clear();
        publish();
    }

    private void stopListener(NsdManager.DiscoveryListener listener) {
        if (!listeners.remove(listener)) return;
        try {
            manager.stopServiceDiscovery(listener);
        } catch (IllegalArgumentException | IllegalStateException ignored) {
        }
    }

    private void stopAnnouncing() {
        if (registration != null) {
            try {
                manager.unregisterService(registration);
            } catch (IllegalArgumentException | IllegalStateException ignored) {
            }
            registration = null;
        }
        if (presenceSocket != null) {
            presenceSocket.close();
            presenceSocket = null;
        }
    }
}
