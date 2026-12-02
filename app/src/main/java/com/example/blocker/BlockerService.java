package com.example.blocker;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class BlockerService extends AccessibilityService {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, String> labelCache = new HashMap<>();
    private SharedPreferences prefs;
    private WindowManager wm;
    private TelephonyManager tm;
    private PhoneStateListener phoneListener;
    private Set<String> launchers;
    private View overlay;
    private TextView countdownView;
    private boolean inCall = false;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateCountdown();
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        prefs = getSharedPreferences(Util.PREFS, MODE_PRIVATE);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        startCallListener();
        if (isFrozen()) {
            showOverlay();
            startTicker();
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (prefs == null || event == null || event.getPackageName() == null) {
            return;
        }
        String pkg = event.getPackageName().toString();
        if (pkg.equals(getPackageName())) {
            return;
        }
        Set<String> blocked = blocked();
        if (blocked.isEmpty()) {
            return;
        }
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (blocked.contains(pkg)) {
                onAttempt();
            }
        } else if (type == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            if (launcherPackages().contains(pkg) && clickedBlockedLabel(event, blocked)) {
                onAttempt();
            }
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(Intent intent) {
        handler.removeCallbacksAndMessages(null);
        hideOverlay();
        if (tm != null && phoneListener != null) {
            tm.listen(phoneListener, PhoneStateListener.LISTEN_NONE);
        }
        return super.onUnbind(intent);
    }

    // ---------- logic ----------

    private Set<String> blocked() {
        return prefs.getStringSet("blocked", Collections.<String>emptySet());
    }

    private boolean isFrozen() {
        return prefs.getLong("freeze_end", 0L) > System.currentTimeMillis();
    }

    private void onAttempt() {
        if (isFrozen()) {
            // already being punished: just kick out again, no new penalty
            performGlobalAction(GLOBAL_ACTION_HOME);
            return;
        }
        int minutes = nextMinutes();
        prefs.edit().putLong("freeze_end", System.currentTimeMillis() + minutes * 60000L).apply();
        showOverlay();
        startTicker();
        performGlobalAction(GLOBAL_ACTION_HOME);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFrozen()) {
                    performGlobalAction(GLOBAL_ACTION_HOME);
                }
            }
        }, 250);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isFrozen()) {
                    performGlobalAction(GLOBAL_ACTION_HOME);
                }
            }
        }, 700);
    }

    private int nextMinutes() {
        String today = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        String day = prefs.getString("att_day", "");
        int count = prefs.getInt("att_count", 0);
        if (!today.equals(day)) {
            count = 0;
        }
        count++;
        prefs.edit().putString("att_day", today).putInt("att_count", count).apply();
        String[] parts = prefs.getString("durations", "15").split(",");
        int idx = Math.min(count - 1, parts.length - 1);
        int minutes = 15;
        try {
            minutes = Integer.parseInt(parts[idx].trim());
        } catch (Exception ignored) {
        }
        return Math.max(1, minutes);
    }

    private Set<String> launcherPackages() {
        if (launchers == null) {
            Set<String> s = new HashSet<>();
            s.add("com.sec.android.app.launcher");
            try {
                Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
                for (ResolveInfo ri : getPackageManager().queryIntentActivities(home, 0)) {
                    s.add(ri.activityInfo.packageName);
                }
            } catch (Exception ignored) {
            }
            launchers = s;
        }
        return launchers;
    }

    private String labelOf(String pkg) {
        String cached = labelCache.get(pkg);
        if (cached != null) {
            return cached;
        }
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            String label = pm.getApplicationLabel(ai).toString().trim().toLowerCase(Locale.ROOT);
            labelCache.put(pkg, label);
            return label;
        } catch (Exception e) {
            return "";
        }
    }

    private boolean clickedBlockedLabel(AccessibilityEvent event, Set<String> blocked) {
        List<String> texts = new ArrayList<>();
        if (event.getContentDescription() != null) {
            texts.add(event.getContentDescription().toString());
        }
        for (CharSequence cs : event.getText()) {
            if (cs != null) {
                texts.add(cs.toString());
            }
        }
        AccessibilityNodeInfo src = event.getSource();
        if (src != null) {
            addNodeTexts(src, texts);
            for (int i = 0; i < src.getChildCount() && i < 6; i++) {
                AccessibilityNodeInfo child = src.getChild(i);
                if (child != null) {
                    addNodeTexts(child, texts);
                }
            }
        }
        for (String pkg : blocked) {
            String label = labelOf(pkg);
            if (label.isEmpty()) {
                continue;
            }
            for (String t : texts) {
                String tl = t.trim().toLowerCase(Locale.ROOT);
                if (tl.equals(label) || tl.startsWith(label + ",")) {
                    return true;
                }
            }
        }
        return false;
    }

    private void addNodeTexts(AccessibilityNodeInfo n, List<String> out) {
        if (n.getContentDescription() != null) {
            out.add(n.getContentDescription().toString());
        }
        if (n.getText() != null) {
            out.add(n.getText().toString());
        }
    }

    // ---------- calls ----------

    private void startCallListener() {
        try {
            tm = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
            phoneListener = new PhoneStateListener() {
                @Override
                public void onCallStateChanged(int state, String phoneNumber) {
                    boolean nowInCall = state != TelephonyManager.CALL_STATE_IDLE;
                    if (nowInCall == inCall) {
                        return;
                    }
                    inCall = nowInCall;
                    if (inCall) {
                        hideOverlay();
                    } else if (isFrozen()) {
                        showOverlay();
                    }
                }
            };
            tm.listen(phoneListener, PhoneStateListener.LISTEN_CALL_STATE);
        } catch (Exception ignored) {
        }
    }

    // ---------- overlay ----------

    private void startTicker() {
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    private void updateCountdown() {
        long remaining = prefs.getLong("freeze_end", 0L) - System.currentTimeMillis();
        if (remaining <= 0) {
            prefs.edit().putLong("freeze_end", 0L).apply();
            hideOverlay();
            return;
        }
        if (countdownView != null) {
            long s = remaining / 1000;
            countdownView.setText(String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60));
        }
        handler.postDelayed(tick, 1000);
    }

    private void showOverlay() {
        if (overlay != null || inCall || wm == null) {
            return;
        }
        View v = buildOverlayView();
        int type = Settings.canDrawOverlays(this)
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        try {
            wm.addView(v, lp);
            overlay = v;
        } catch (Exception e) {
            overlay = null;
            countdownView = null;
        }
    }

    private void hideOverlay() {
        if (overlay != null) {
            try {
                wm.removeView(overlay);
            } catch (Exception ignored) {
            }
            overlay = null;
            countdownView = null;
        }
    }

    private View buildOverlayView() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Util.parseColor(prefs.getString("bg_color", "#000000"), Color.BLACK));
        root.setClickable(true);
        root.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, android.view.MotionEvent motionEvent) {
                return true;
            }
        });

        File img = new File(getFilesDir(), Util.IMAGE);
        if (img.exists()) {
            Bitmap bm = BitmapFactory.decodeFile(img.getPath());
            if (bm != null) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(bm);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                root.addView(iv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
        }

        int textColor = Util.parseColor(prefs.getString("text_color", "#FFFFFF"), Color.WHITE);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(pad, pad, pad, pad);

        TextView msg = new TextView(this);
        msg.setText(prefs.getString("message", "الحظر شغال"));
        msg.setTextColor(textColor);
        msg.setTextSize(26);
        msg.setGravity(Gravity.CENTER);
        msg.setShadowLayer(6f, 0f, 0f, Color.BLACK);
        col.addView(msg);

        if (prefs.getBoolean("show_countdown", true)) {
            TextView cd = new TextView(this);
            cd.setTextColor(textColor);
            cd.setTextSize(40);
            cd.setGravity(Gravity.CENTER);
            cd.setShadowLayer(6f, 0f, 0f, Color.BLACK);
            col.addView(cd);
            countdownView = cd;
        } else {
            countdownView = null;
        }

        root.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return root;
    }
}
