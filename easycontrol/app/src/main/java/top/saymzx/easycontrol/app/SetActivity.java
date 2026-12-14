package top.saymzx.easycontrol.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import top.saymzx.easycontrol.app.databinding.ActivitySetBinding;
import top.saymzx.easycontrol.app.entity.AppData;
import top.saymzx.easycontrol.app.helper.PublicTools;
import top.saymzx.easycontrol.app.helper.ViewTools;

public class SetActivity extends AppCompatActivity {
    private ActivitySetBinding activitySetBinding;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ViewTools.setStatusAndNavBar(this);
        ViewTools.setLocale(this);
        activitySetBinding = ActivitySetBinding.inflate(this.getLayoutInflater());
        setContentView(activitySetBinding.getRoot());
        // 设置页面
        drawUi();
        setButtonListener();
    }

    // 设置默认值
    private void drawUi() {
        // 通用设置入口
        activitySetBinding.setDisplay.addView(ViewTools.createTextCard(this, getString(R.string.set_general), () -> startActivity(new Intent(this, GeneralSetActivity.class))).getRoot());
        // 其他
        activitySetBinding.setOther.addView(ViewTools.createTextCard(this, getString(R.string.set_other_ip), () -> startActivity(new Intent(this, IpActivity.class))).getRoot());
        activitySetBinding.setOther.addView(ViewTools.createTextCard(this, getString(R.string.set_other_custom_key), () -> startActivity(new Intent(this, AdbKeyActivity.class))).getRoot());
        activitySetBinding.setOther.addView(ViewTools.createTextCard(this, getString(R.string.set_other_reset_key), () -> {
            AppData.keyPair = PublicTools.reGenerateAdbKeyPair();
            Toast.makeText(this, getString(R.string.toast_success), Toast.LENGTH_SHORT).show();
        }).getRoot());
        activitySetBinding.setOther.addView(ViewTools.createTextCard(this, getString(R.string.set_other_locale), () -> {
            String[] locales = {"", "es", "en", "zh"};
            String[] names = {getString(R.string.locale_system), "Español", "English", "中文"};
            new AlertDialog.Builder(this)
                    .setTitle(R.string.set_other_locale)
                    .setSingleChoiceItems(names, java.util.Arrays.asList(locales).indexOf(AppData.setting.getLocale()),
                            (choice, selected) -> {
                                AppData.setting.setLocale(locales[selected]);
                                choice.dismiss();
                                ViewTools.setLocale(this);
                                if (AppData.mainActivity != null) AppData.mainActivity.recreate();
                                recreate();
                            })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        }).getRoot());
    }

    // 设置按钮监听
    private void setButtonListener() {
        activitySetBinding.backButton.setOnClickListener(v -> finish());
    }
}
