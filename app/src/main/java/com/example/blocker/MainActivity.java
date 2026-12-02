package com.example.blocker;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {

    private static final int REQ_IMAGE = 1;

    private static class AppItem {
        final String pkg;
        final String label;

        AppItem(String pkg, String label) {
            this.pkg = pkg;
            this.label = label;
        }
    }

    private SharedPreferences prefs;
    private LinearLayout root;
    private ImageView preview;
    private boolean picking = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(Util.PREFS, MODE_PRIVATE);
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(32));
        scroll.addView(root);
        setContentView(scroll);
        showEntry();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!picking && !isFinishing()) {
            showEntry();
        }
    }

    // ---------- helpers ----------

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private TextView label(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(16);
        tv.setPadding(0, dp(14), 0, dp(4));
        return tv;
    }

    private EditText input(String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setInputType(type);
        return e;
    }

    private Button button(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        if (l != null) {
            b.setOnClickListener(l);
        }
        return b;
    }

    private void toast(String t) {
        Toast.makeText(this, t, Toast.LENGTH_SHORT).show();
    }

    // ---------- password ----------

    private void showEntry() {
        if (prefs.contains("pw_hash")) {
            showLogin();
        } else {
            showSetPassword();
        }
    }

    private void showSetPassword() {
        root.removeAllViews();
        preview = null;
        root.addView(label("اعمل باسورد (هتحتاجه لفتح الإعدادات دي)"));
        final EditText p1 = input("الباسورد", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText p2 = input("أعد كتابة الباسورد", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(p1);
        root.addView(p2);
        root.addView(button("حفظ", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String a = p1.getText().toString();
                String c = p2.getText().toString();
                if (a.length() < 4) {
                    toast("الباسورد لازم 4 حروف على الأقل");
                    return;
                }
                if (!a.equals(c)) {
                    toast("الباسوردين مش متطابقين");
                    return;
                }
                String salt = Util.randomSalt();
                prefs.edit().putString("pw_salt", salt).putString("pw_hash", Util.hash(salt, a)).apply();
                showSettings();
            }
        }));
    }

    private void showLogin() {
        root.removeAllViews();
        preview = null;
        root.addView(label("ادخل الباسورد"));
        final EditText p = input("الباسورد", "",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(p);
        root.addView(button("دخول", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String salt = prefs.getString("pw_salt", "");
                String expected = prefs.getString("pw_hash", "");
                if (Util.hash(salt, p.getText().toString()).equals(expected)) {
                    showSettings();
                } else {
                    toast("الباسورد غلط");
                }
            }
        }));
    }

    // ---------- settings ----------

    private String statusText() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        boolean acc = enabled != null && enabled.contains(getPackageName() + "/");
        boolean overlay = Settings.canDrawOverlays(this);
        boolean phone = checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
                == PackageManager.PERMISSION_GRANTED;
        return "خدمة إمكانية الوصول: " + (acc ? "شغالة" : "مقفولة")
                + "\nالعرض فوق التطبيقات: " + (overlay ? "تمام" : "غير مفعّل")
                + "\nإذن حالة الهاتف: " + (phone ? "تمام" : "غير مفعّل");
    }

    private void refreshPreview() {
        if (preview == null) {
            return;
        }
        File f = new File(getFilesDir(), Util.IMAGE);
        Bitmap bm = f.exists() ? BitmapFactory.decodeFile(f.getPath()) : null;
        preview.setImageBitmap(bm);
    }

    private String cleanDurations(String raw) {
        StringBuilder sb = new StringBuilder();
        for (String part : raw.split(",")) {
            try {
                int m = Integer.parseInt(part.trim());
                if (m > 0 && m <= 1440) {
                    if (sb.length() > 0) {
                        sb.append(',');
                    }
                    sb.append(m);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return sb.length() == 0 ? "15" : sb.toString();
    }

    private void showSettings() {
        root.removeAllViews();
        preview = null;

        TextView title = label("إعدادات الحظر");
        title.setTextSize(22);
        root.addView(title);

        Button saveTop = button("حفظ", null);
        root.addView(saveTop);

        root.addView(label("الحالة"));
        TextView status = new TextView(this);
        status.setText(statusText());
        root.addView(status);

        root.addView(label("أوامر التفعيل (من LADB، مرة واحدة):"));
        TextView cmds = new TextView(this);
        cmds.setTextIsSelectable(true);
        cmds.setTextDirection(View.TEXT_DIRECTION_LTR);
        cmds.setTextSize(12);
        cmds.setText("settings put secure enabled_accessibility_services "
                + getPackageName() + "/" + getPackageName() + ".BlockerService\n"
                + "settings put secure accessibility_enabled 1\n"
                + "appops set " + getPackageName() + " SYSTEM_ALERT_WINDOW allow\n"
                + "pm grant " + getPackageName() + " android.permission.READ_PHONE_STATE");
        root.addView(cmds);

        root.addView(label("مدة العقوبة بالدقايق (رقم، أو أرقام بفاصلة: المحاولة الأولى ثم التالية في نفس اليوم)"));
        final EditText dur = input("15 أو 15,30,60", prefs.getString("durations", "15"),
                InputType.TYPE_CLASS_TEXT);
        root.addView(dur);

        root.addView(label("رسالة نافذة الحظر"));
        final EditText msg = input("الرسالة", prefs.getString("message", "الحظر شغال"),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        root.addView(msg);

        root.addView(label("لون الخلفية (مثلًا #000000)"));
        final EditText bg = input("#000000", prefs.getString("bg_color", "#000000"),
                InputType.TYPE_CLASS_TEXT);
        root.addView(bg);

        root.addView(label("لون النص (مثلًا #FFFFFF)"));
        final EditText fg = input("#FFFFFF", prefs.getString("text_color", "#FFFFFF"),
                InputType.TYPE_CLASS_TEXT);
        root.addView(fg);

        final CheckBox cd = new CheckBox(this);
        cd.setText("إظهار العدّاد");
        cd.setChecked(prefs.getBoolean("show_countdown", true));
        root.addView(cd);

        root.addView(label("صورة نافذة الحظر"));
        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight(dp(160));
        root.addView(preview);
        refreshPreview();
        root.addView(button("اختيار صورة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                picking = true;
                startActivityForResult(i, REQ_IMAGE);
            }
        }));
        root.addView(button("حذف الصورة", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new File(getFilesDir(), Util.IMAGE).delete();
                refreshPreview();
            }
        }));

        root.addView(label("التطبيقات المحظورة"));
        PackageManager pm = getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<AppItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : pm.queryIntentActivities(launcher, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)) {
                continue;
            }
            items.add(new AppItem(pkg, ri.loadLabel(pm).toString()));
        }
        Collections.sort(items, new java.util.Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        Set<String> blocked = new HashSet<>(prefs.getStringSet("blocked", new HashSet<String>()));
        final Map<String, CheckBox> boxes = new LinkedHashMap<>();
        for (AppItem it : items) {
            CheckBox box = new CheckBox(this);
            box.setText(it.label);
            box.setChecked(blocked.contains(it.pkg));
            root.addView(box);
            boxes.put(it.pkg, box);
        }

        View.OnClickListener save = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String durations = cleanDurations(dur.getText().toString());
                Set<String> sel = new HashSet<>();
                for (Map.Entry<String, CheckBox> en : boxes.entrySet()) {
                    if (en.getValue().isChecked()) {
                        sel.add(en.getKey());
                    }
                }
                prefs.edit()
                        .putString("durations", durations)
                        .putString("message", msg.getText().toString())
                        .putString("bg_color", bg.getText().toString().trim())
                        .putString("text_color", fg.getText().toString().trim())
                        .putBoolean("show_countdown", cd.isChecked())
                        .putStringSet("blocked", sel)
                        .apply();
                dur.setText(durations);
                toast("تم الحفظ");
            }
        };
        saveTop.setOnClickListener(save);
        root.addView(button("حفظ", save));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        picking = false;
        if (requestCode == REQ_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            try {
                Util.saveImage(this, data.getData());
            } catch (Exception e) {
                toast("مقدرتش أحمّل الصورة");
            }
            refreshPreview();
        }
    }
}
