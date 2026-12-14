package top.saymzx.easycontrol.app;

import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import top.saymzx.easycontrol.app.entity.AppData;

public class UsbActivity extends AppCompatActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
            UsbDevice requested = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            UsbManager usb = getSystemService(UsbManager.class);
            if (requested != null && usb != null) {
                UsbDevice attached = usb.getDeviceList().get(requested.getDeviceName());
                if (attached != null && usb.hasPermission(attached)) {
                    if (AppData.mainActivity == null) startActivity(new Intent(this, MainActivity.class));
                    else if (AppData.myBroadcastReceiver != null) AppData.myBroadcastReceiver.checkConnectedUsb();
                }
            }
        }
        finish();
    }
}