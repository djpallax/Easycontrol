package top.saymzx.easycontrol.app.nearby;

import android.content.SharedPreferences;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import top.saymzx.easycontrol.app.MainActivity;
import top.saymzx.easycontrol.app.R;
import top.saymzx.easycontrol.app.adb.Adb;
import top.saymzx.easycontrol.app.adb.WirelessIdentity;
import top.saymzx.easycontrol.app.client.Client;
import top.saymzx.easycontrol.app.entity.Device;
import top.saymzx.easycontrol.app.nearby.NearbyDiscovery.Endpoint;

public final class NearbyPanel {
    private final MainActivity activity;
    private final NearbyDiscovery discovery;
    private final SharedPreferences linked;
    private final LinearLayout rows;
    private List<Endpoint> endpoints = Collections.emptyList();
    private LocalHotspot hotspot;
    private final WirelessDebugging debugging;
    private boolean busy;
    private boolean active;

    public NearbyPanel(MainActivity activity, ListView list) {
        this.activity = activity;
        linked = activity.getSharedPreferences("wireless_devices", 0);
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(0, 0, 0, activity.getResources().getDimensionPixelSize(R.dimen.spaceMd));
        TextView title = new TextView(activity);
        title.setText(R.string.nearby_title);
        title.setTextAppearance(android.R.style.TextAppearance_Material_Title);
        title.setTextColor(activity.getColor(R.color.onBackground));
        discovery = new NearbyDiscovery(activity, results -> {
            endpoints = results;
            render();
        });
        debugging = Build.VERSION.SDK_INT >= 30 ? new WirelessDebugging(activity, header, discovery) : null;
        header.addView(title);
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        header.addView(rows);
        if (Build.VERSION.SDK_INT >= 33) {
            Button button = new Button(activity);
            button.setAllCaps(false);
            header.addView(button);
            hotspot = new LocalHotspot(activity, button);
        }
        list.addHeaderView(header, null, false);
        render();
    }

    public void start() {
        active = true;
        if (debugging != null) debugging.start();
        discovery.start();
        render();
    }

    public void destroy() {
        if (Build.VERSION.SDK_INT >= 33 && hotspot != null) hotspot.stop();
    }

    public void stop() {
        active = false;
        if (debugging != null) debugging.stop();
        discovery.stop();
    }

    private void render() {
        rows.removeAllViews();
        Map<String, ?> stored = linked.getAll();
        for (String guid : stored.keySet()) {
            Endpoint endpoint = findConnect(guid);
            int label = endpoint == null ? R.string.nearby_offline : R.string.nearby_linked;
            Button button = row(activity.getString(label, guid), endpoint == null
                    ? () -> manual(guid) : () -> connect(endpoint, guid));
            button.setOnLongClickListener(v -> {
                new AlertDialog.Builder(activity)
                        .setMessage(R.string.nearby_forget)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                            linked.edit().remove(guid).apply();
                            render();
                        }).show();
                return true;
            });
        }
        for (Endpoint endpoint : endpoints) {
            switch (endpoint.type()) {
                case NearbyDiscovery.CONNECT:
                    if (isOff(endpoint)) break;
                    if (stored.keySet().stream().noneMatch(guid -> matchesGuid(endpoint, guid))) {
                        row(activity.getString(R.string.nearby_wireless, endpoint.displayAddress()),
                                () -> toast(R.string.nearby_pair_hint));
                    }
                    break;
                case NearbyDiscovery.PAIR:
                    row(activity.getString(R.string.nearby_pair, endpoint.displayAddress()), () -> pair(endpoint));
                    break;
                case NearbyDiscovery.LEGACY:
                    row(activity.getString(R.string.nearby_legacy, endpoint.displayAddress()),
                            () -> confirmLegacy(endpoint));
                    break;
                case NearbyDiscovery.PRESENCE:
                    row(activity.getString(endpoint.debuggingOff() ? R.string.peer_off : R.string.nearby_peer,
                                    endpoint.name(), endpoint.host()),
                            () -> selectPeer(endpoint));
                    break;
            }
        }
        if (stored.isEmpty() && endpoints.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText(R.string.nearby_empty);
            empty.setTextColor(activity.getColor(R.color.onBackgroundSecond));
            rows.addView(empty);
        }
    }

    private Button row(String text, Runnable action) {
        Button button = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        button.setText(text);
        button.setTextColor(activity.getColor(R.color.onBackground));
        button.setAllCaps(false);
        button.setGravity(android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.START);
        button.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (action != null) button.setOnClickListener(v -> {
            if (!busy) action.run();
        });
        rows.addView(button);
        return button;
    }

    private void manual(String guid) {
        String pin = linked.getString(guid, null);
        if (Build.VERSION.SDK_INT < 30 || pin == null || pin.startsWith("pending:")) {
            toast(R.string.nearby_pair_hint);
            return;
        }
        EditText address = new EditText(activity);
        address.setHint("192.168.1.2:34567");
        address.setSingleLine();
        address.setSaveEnabled(false);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setMessage(R.string.nearby_manual)
                .setView(address)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.nearby_connect, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                String[] parts = address.getText().toString().trim().split(":", -1);
                if (parts.length != 2 || !android.util.Patterns.IP_ADDRESS.matcher(parts[0]).matches())
                    throw new IllegalArgumentException();
                java.net.InetAddress ip = android.net.InetAddresses.parseNumericAddress(parts[0]);
                int port = Integer.parseInt(parts[1]);
                if (port < 1 || port > 65535 || !ip.isSiteLocalAddress()) throw new IllegalArgumentException();
                dialog.dismiss();
                if (pin.equals(linked.getString(guid, null)))
                    launch(new Endpoint(guid, NearbyDiscovery.CONNECT, ip, port), guid, pin);
            } catch (IllegalArgumentException e) {
                address.setError(activity.getString(R.string.nearby_invalid));
            }
        });
    }

    private boolean isOff(Endpoint service) {
        for (Endpoint peer : endpoints) {
            if (peer.debuggingOff() && peer.address().equals(service.address())) return true;
        }
        return false;
    }

    private void selectPeer(Endpoint peer) {
        if (peer.debuggingOff()) {
            toast(R.string.peer_enable);
            return;
        }
        for (Endpoint endpoint : endpoints) {
            if (!peer.address().equals(endpoint.address())) continue;
            if (NearbyDiscovery.PAIR.equals(endpoint.type())) {
                pair(endpoint);
                return;
            }
            if (NearbyDiscovery.CONNECT.equals(endpoint.type())) {
                for (String guid : linked.getAll().keySet()) {
                    if (matchesGuid(endpoint, guid)) {
                        connect(endpoint, guid);
                        return;
                    }
                }
            }
        }
        toast(R.string.peer_enable);
    }

    private void confirmLegacy(Endpoint endpoint) {
        new AlertDialog.Builder(activity)
                .setMessage(R.string.nearby_legacy_warning)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.nearby_connect, (dialog, which) -> {
                    Device device = new Device("legacy:" + endpoint.name(), Device.TYPE_NETWORK);
                    device.name = endpoint.name();
                    // Legacy manual addresses use the existing ADB and media connection paths.
                    device.address = endpoint.host().contains(":") ? "[" + endpoint.host() + "]" : endpoint.host();
                    device.adbPort = endpoint.port();
                    Client.startDevice(device);
                }).show();
    }

    private static boolean matchesGuid(Endpoint endpoint, String guid) {
        // DNS-SD disambiguates duplicate instance names while an older record expires.
        return endpoint.name().equals(guid)
                || (endpoint.name().startsWith(guid + " (")
                && endpoint.name().substring(guid.length()).matches(" [(][0-9]+[)]"));
    }

    private Endpoint findConnect(String guid) {
        for (Endpoint endpoint : endpoints) {
            if (NearbyDiscovery.CONNECT.equals(endpoint.type()) && matchesGuid(endpoint, guid) && !isOff(endpoint)) return endpoint;
        }
        return null;
    }

    private void pair(Endpoint endpoint) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            toast(R.string.nearby_android_version);
            return;
        }
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setSaveEnabled(false);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        if (Build.VERSION.SDK_INT >= 26) input.setImportantForAutofill(EditText.IMPORTANT_FOR_AUTOFILL_NO);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.nearby_pair_title)
                .setMessage(R.string.nearby_pair_code)
                .setView(input)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.nearby_pair_title, null)
                .create();
        dialog.setOnDismissListener(ignored -> input.getText().clear());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (busy) return;
            if (!endpoints.contains(endpoint)) {
                dialog.dismiss();
                toast(R.string.nearby_pair_hint);
                return;
            }
            byte[] code = new byte[6];
            if (input.length() != code.length) {
                input.setError(activity.getString(R.string.nearby_pair_code));
                return;
            }
            for (int i = 0; i < code.length; i++) {
                int digit = Character.digit(input.getText().charAt(i), 10);
                if (digit < 0) {
                    Arrays.fill(code, (byte) 0);
                    input.setError(activity.getString(R.string.nearby_pair_code));
                    return;
                }
                code[i] = (byte) ('0' + digit);
            }
            dialog.dismiss();
            busy = true;
            new Thread(() -> {
                String guid;
                try {
                    guid = WirelessIdentity.pair(endpoint.host(), endpoint.port(), code);
                    linked.edit().putString(guid, "pending:" + endpoint.host()).apply();
                } catch (Exception error) {
                    android.util.Log.w("EasycontrolNearby", "ADB pairing failed", error);
                    guid = null;
                }
                boolean succeeded = guid != null;
                activity.runOnUiThread(() -> {
                    busy = false;
                    if (!active) return;
                    toast(succeeded ? R.string.nearby_pair_success : R.string.nearby_pair_failed);
                    render();
                });
            }, "adb-pair").start();
        });
    }

    private void connect(Endpoint endpoint, String guid) {
        String savedPin = linked.getString(guid, null);
        if (savedPin == null || !endpoints.contains(endpoint)) return;
        boolean firstConnection = savedPin.startsWith("pending:");
        List<Endpoint> candidates = new java.util.ArrayList<>();
        for (Endpoint candidate : endpoints) {
            if (!NearbyDiscovery.CONNECT.equals(candidate.type()) || !matchesGuid(candidate, guid) || isOff(candidate)) continue;
            if (!firstConnection || savedPin.equals("pending:" + candidate.host())) candidates.add(0, candidate);
        }
        if (candidates.isEmpty()) {
            toast(R.string.nearby_peer_changed);
            return;
        }
        if (!firstConnection && candidates.size() == 1) {
            launch(candidates.get(0), guid, savedPin);
            return;
        }
        busy = true;
        new Thread(() -> {
            boolean unreachable = false;
            boolean changedKey = false;
            for (Endpoint candidate : candidates) {
                try {
                    Adb probe = Adb.connectSecure(candidate.host(), candidate.port(), firstConnection ? null : savedPin);
                    String pin = probe.getPeerPin();
                    probe.close();
                    activity.runOnUiThread(() -> {
                        busy = false;
                        if (!savedPin.equals(linked.getString(guid, null))) return;
                        if (firstConnection) linked.edit().putString(guid, pin).apply();
                        if (active) launch(candidate, guid, pin);
                    });
                    return;
                } catch (Exception error) {
                    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                        if (cause instanceof java.security.cert.CertificateException) changedKey = true;
                        if (cause instanceof java.net.SocketTimeoutException
                                || cause instanceof java.net.NoRouteToHostException) unreachable = true;
                    }
                }
            }
            int failure = changedKey ? R.string.nearby_peer_changed
                    : unreachable ? R.string.toast_connect_network_error : R.string.nearby_connect_failed;
            activity.runOnUiThread(() -> {
                busy = false;
                if (active) toast(failure);
            });
        }, "adb-check-peer").start();
    }

    private void launch(Endpoint endpoint, String guid, String pin) {
        Device device = new Device("wireless:" + guid, Device.TYPE_NETWORK);
        device.name = guid;
        device.address = endpoint.host();
        device.adbPort = endpoint.port();
        device.wirelessGuid = guid;
        device.wirelessPin = pin;
        Client.startDevice(device);
    }

    private void toast(int message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }
}
