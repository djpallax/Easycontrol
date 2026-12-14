package top.saymzx.easycontrol.app.nearby;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.widget.SwitchCompat;

import top.saymzx.easycontrol.app.MainActivity;
import top.saymzx.easycontrol.app.R;

/** Android 11+. Android handles network approval and can turn debugging off again. */
final class WirelessDebugging {
    private static final String KEY = "adb_wifi_enabled";
    private final MainActivity activity;
    private final SwitchCompat toggle;
    private final NearbyDiscovery discovery;
    private boolean watching;
    private int state = -1;
    private final ContentObserver observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) {
            if (watching) refresh();
        }
    };

    WirelessDebugging(MainActivity activity, LinearLayout parent, NearbyDiscovery discovery) {
        this.activity = activity;
        this.discovery = discovery;
        toggle = new SwitchCompat(activity);
        toggle.setTextColor(activity.getColor(R.color.onBackground));
        toggle.setMinimumHeight(Math.round(48 * activity.getResources().getDisplayMetrics().density));
        toggle.setFilterTouchesWhenObscured(true);
        toggle.setSaveEnabled(false);
        toggle.setOnClickListener(v -> change());
        parent.addView(toggle);
    }

    void start() {
        try {
            activity.getContentResolver().registerContentObserver(Settings.Global.getUriFor(KEY), false, observer);
            watching = true;
        } catch (SecurityException ignored) {}
        refresh();
    }

    void stop() {
        if (watching) activity.getContentResolver().unregisterContentObserver(observer);
        watching = false;
    }

    private void refresh() {
        try {
            state = Settings.Global.getInt(activity.getContentResolver(), KEY, -1);
        } catch (SecurityException ignored) {
            state = -1;
        }
        toggle.setChecked(state == 1);
        toggle.setText(state == 1 ? R.string.debug_on : state == 0 ? R.string.debug_off : R.string.debug_settings);
        discovery.setDebugState(state);
    }

    private void change() {
        boolean requested = toggle.isChecked();
        refresh();
        if (state != -1 && activity.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED) {
            try {
                if (Settings.Global.putInt(activity.getContentResolver(), KEY, requested ? 1 : 0)) {
                    refresh();
                    return;
                }
            } catch (SecurityException ignored) {}
        }
        try {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            Toast.makeText(activity, R.string.debug_settings, Toast.LENGTH_LONG).show();
        }
    }
}
