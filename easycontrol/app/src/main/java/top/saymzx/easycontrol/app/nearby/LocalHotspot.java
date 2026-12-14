package top.saymzx.easycontrol.app.nearby;

import android.Manifest;
import android.annotation.SuppressLint;
import android.net.wifi.WifiManager;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AlertDialog;

import top.saymzx.easycontrol.app.MainActivity;
import top.saymzx.easycontrol.app.R;

@RequiresApi(33)
final class LocalHotspot extends WifiManager.LocalOnlyHotspotCallback {
    private final MainActivity activity;
    private final Button button;
    private WifiManager.LocalOnlyHotspotReservation reservation;
    private AlertDialog details;

    LocalHotspot(MainActivity activity, Button button) {
        this.activity = activity;
        this.button = button;
        ActivityResultLauncher<String> permission = activity.registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (granted) create();
                    else onFailed(ERROR_GENERIC);
                });
        button.setText(R.string.hotspot_create);
        button.setOnClickListener(v -> {
            if (reservation != null) showDetails();
            else permission.launch(Manifest.permission.NEARBY_WIFI_DEVICES);
        });
    }

    @SuppressLint("MissingPermission")
    private void create() {
        button.setEnabled(false);
        try {
            activity.getApplicationContext().getSystemService(WifiManager.class)
                    .startLocalOnlyHotspot(this, null);
        } catch (RuntimeException e) {
            onFailed(ERROR_GENERIC);
        }
    }

    @Override
    public void onStarted(WifiManager.LocalOnlyHotspotReservation network) {
        if (activity.isDestroyed() || activity.isFinishing()) {
            network.close();
            return;
        }
        reservation = network;
        button.setEnabled(true);
        button.setText(R.string.hotspot_active);
        if (activity.hasWindowFocus()) showDetails();
    }

    private void showDetails() {
        var config = reservation.getSoftApConfiguration();
        details = new AlertDialog.Builder(activity)
                .setMessage(activity.getString(R.string.hotspot_details, config.getSsid(), config.getPassphrase()))
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(R.string.hotspot_stop, (dialog, which) -> stop())
                .create();
        details.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        details.show();
    }

    void stop() {
        if (reservation != null) reservation.close();
        onStopped();
    }

    @Override
    public void onStopped() {
        reservation = null;
        if (details != null) details.dismiss();
        details = null;
        button.setEnabled(true);
        button.setText(R.string.hotspot_create);
    }

    @Override
    public void onFailed(int reason) {
        button.setEnabled(true);
        Toast.makeText(activity, R.string.hotspot_failed, Toast.LENGTH_LONG).show();
    }
}
