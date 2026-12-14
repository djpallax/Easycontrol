package top.saymzx.easycontrol.app;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import top.saymzx.easycontrol.app.entity.AppData;

public class UsbActivity extends AppCompatActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (AppData.mainActivity == null) startActivity(new Intent(this, MainActivity.class));
        else if (AppData.myBroadcastReceiver != null) AppData.myBroadcastReceiver.checkConnectedUsb();
        finish();
    }
}