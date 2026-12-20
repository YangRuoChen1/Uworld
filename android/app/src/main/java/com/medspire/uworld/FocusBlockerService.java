package com.medspire.uworld;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class FocusBlockerService extends Service {
    private static final String CHANNEL_ID = "medspire_focus_channel";
    private static final int NOTIF_ID = 1510;

    public static volatile boolean blockingActive = false;
    public static volatile Set<String> allowedPackages = new HashSet<>();
    public static volatile Set<String> allowedDomains = new HashSet<>();
    public static volatile String currentSubject = "专注学习";
    public static volatile long focusEndAt = 0L;

    private static FocusBlockerService instance;

    private Handler handler;
    private Runnable pollRunnable;
    private WindowManager windowManager;
    private View overlayView;
    private TextView overlaySubView;
    private TextView overlayTimeView;
    private boolean overlayShown = false;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        handler = new Handler(Looper.getMainLooper());
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createNotificationChannel();
        startForeground(NOTIF_ID, buildNotification());
        startPolling();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!blockingActive) {
            hideOverlay();
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (handler != null && pollRunnable != null) {
            handler.removeCallbacks(pollRunnable);
        }
        hideOverlay();
        instance = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "MedSpire 专注守护",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            piFlags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent, piFlags);

        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setContentTitle("MedSpire 专注模式运行中")
                .setContentText("当前科目：" + currentSubject)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentIntent(pi)
                .setOngoing(true);
        return b.build();
    }

    private void startPolling() {
        pollRunnable = new Runnable() {
            @Override
            public void run() {
                if (!blockingActive) {
                    hideOverlay();
                    stopSelf();
                    return;
                }
                String topPkg = queryTopPackageName();
                if (topPkg != null && !topPkg.isEmpty()) {
                    if (isSafetyPackage(topPkg) || allowedPackages.contains(topPkg.toLowerCase())) {
                        hideOverlay();
                    } else if (isBrowserPackage(topPkg) && !allowedDomains.isEmpty()) {
                        // Browser domain checking is handled by FocusAccessibilityService
                        // If accessibility isn't allowing it right now, keep overlay state updated
                    } else {
                        showOverlay();
                    }
                }
                handler.postDelayed(this, 1000);
            }
        };
        handler.post(pollRunnable);
    }

    private String queryTopPackageName() {
        try {
            UsageStatsManager usm = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return null;
            long now = System.currentTimeMillis();
            UsageEvents events = usm.queryEvents(now - 5000, now);
            UsageEvents.Event ev = new UsageEvents.Event();
            String lastPkg = null;
            while (events.hasNextEvent()) {
                events.getNextEvent(ev);
                if (ev.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND
                        || ev.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) {
                    lastPkg = ev.getPackageName();
                }
            }
            if (lastPkg != null) return lastPkg;
            List<UsageStats> stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 60000, now);
            if (stats != null && !stats.isEmpty()) {
                UsageStats latest = null;
                for (UsageStats s : stats) {
                    if (latest == null || s.getLastTimeUsed() > latest.getLastTimeUsed()) {
                        latest = s;
                    }
                }
                return latest != null ? latest.getPackageName() : null;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public boolean isSafetyPackage(String pkg) {
        if (pkg == null) return true;
        String lower = pkg.toLowerCase();
        if (lower.equals("com.medspire.uworld")) return true;
        if (lower.equals("com.android.settings") || lower.equals("com.android.systemui")) return true;
        if (lower.contains("telecom") || lower.contains("dialer") || lower.contains("incallui")) return true;
        if (lower.contains("mms") || lower.contains("messaging") || lower.contains("contacts")) return true;
        // Current default input method
        try {
            String ime = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
            if (ime != null && ime.toLowerCase().startsWith(lower + "/")) return true;
        } catch (Exception ignored) {
        }
        // Dynamic home launcher
        try {
            Intent homeIntent = new Intent(Intent.ACTION_MAIN);
            homeIntent.addCategory(Intent.CATEGORY_HOME);
            PackageManager pm = getPackageManager();
            List<ResolveInfo> homes = pm.queryIntentActivities(homeIntent, 0);
            for (ResolveInfo ri : homes) {
                if (ri.activityInfo != null && lower.equals(ri.activityInfo.packageName.toLowerCase())) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static boolean isBrowserPackage(String pkg) {
        if (pkg == null) return false;
        String l = pkg.toLowerCase();
        return l.equals("com.android.chrome")
                || l.equals("com.microsoft.emmx")
                || l.equals("com.quark.browser")
                || l.equals("org.mozilla.firefox")
                || l.equals("com.android.browser")
                || l.equals("com.sec.android.app.sbrowser");
    }

    public static void triggerOverlayFromAccessibility() {
        if (instance != null && blockingActive) {
            instance.handler.post(() -> instance.showOverlay());
        }
    }

    public static void hideOverlayFromAccessibility() {
        if (instance != null) {
            instance.handler.post(() -> instance.hideOverlay());
        }
    }

    private void showOverlay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            return;
        }
        if (overlayShown && overlayView != null) {
            updateOverlayText();
            return;
        }
        try {
            LinearLayout root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER);
            root.setBackgroundColor(Color.parseColor("#E6020617"));
            root.setPadding(64, 64, 64, 64);

            TextView badge = new TextView(this);
            badge.setText("MEDSPIRE 专注守护中");
            badge.setTextColor(Color.parseColor("#38BDF8"));
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            badge.setGravity(Gravity.CENTER);
            root.addView(badge);

            overlaySubView = new TextView(this);
            overlaySubView.setTextColor(Color.WHITE);
            overlaySubView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            overlaySubView.setGravity(Gravity.CENTER);
            overlaySubView.setPadding(0, 28, 0, 12);
            root.addView(overlaySubView);

            overlayTimeView = new TextView(this);
            overlayTimeView.setTextColor(Color.parseColor("#FBBF24"));
            overlayTimeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            overlayTimeView.setGravity(Gravity.CENTER);
            overlayTimeView.setPadding(0, 0, 0, 48);
            root.addView(overlayTimeView);

            Button backBtn = new Button(this);
            backBtn.setText("返回 MedSpire 继续专注");
            backBtn.setTextColor(Color.WHITE);
            backBtn.setBackgroundColor(Color.parseColor("#0284C7"));
            backBtn.setPadding(48, 24, 48, 24);
            backBtn.setOnClickListener(v -> {
                hideOverlay();
                Intent i = new Intent(FocusBlockerService.this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
            });
            root.addView(backBtn);

            int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    type,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT
            );
            overlayView = root;
            updateOverlayText();
            windowManager.addView(overlayView, lp);
            overlayShown = true;
        } catch (Exception ignored) {
        }
    }

    private void updateOverlayText() {
        if (overlaySubView != null) {
            overlaySubView.setText("正在专注：" + currentSubject);
        }
        if (overlayTimeView != null) {
            if (focusEndAt > 0) {
                long rem = Math.max(0L, (focusEndAt - System.currentTimeMillis()) / 1000L);
                long m = rem / 60L;
                long s = rem % 60L;
                overlayTimeView.setText(String.format("剩余 %02d:%02d", m, s));
            } else {
                overlayTimeView.setText("自由正计时专注中");
            }
        }
    }

    private void hideOverlay() {
        if (!overlayShown || overlayView == null) return;
        try {
            windowManager.removeView(overlayView);
        } catch (Exception ignored) {
        }
        overlayView = null;
        overlayShown = false;
    }

    public static void updateConfig(boolean active, Set<String> pkgs, Set<String> domains, String subject, long endAt) {
        blockingActive = active;
        allowedPackages = pkgs != null ? pkgs : Collections.emptySet();
        allowedDomains = domains != null ? domains : Collections.emptySet();
        currentSubject = (subject != null && !subject.isEmpty()) ? subject : "专注学习";
        focusEndAt = endAt;
        if (!active && instance != null) {
            instance.handler.post(() -> {
                instance.hideOverlay();
                instance.stopSelf();
            });
        }
    }
}
