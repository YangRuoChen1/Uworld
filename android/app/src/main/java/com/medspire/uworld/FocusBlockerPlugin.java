package com.medspire.uworld;

import android.app.AppOpsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Base64;
import android.view.WindowManager;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@CapacitorPlugin(name = "FocusBlocker")
public class FocusBlockerPlugin extends Plugin {

    @PluginMethod
    public void getInstalledApps(PluginCall call) {
        new Thread(() -> {
            try {
                Context ctx = getContext();
                PackageManager pm = ctx.getPackageManager();
                String selfPkg = ctx.getPackageName();
                List<ApplicationInfo> all = pm.getInstalledApplications(0);
                List<JSObject> items = new ArrayList<>();
                for (ApplicationInfo ai : all) {
                    if (ai == null || selfPkg.equals(ai.packageName)) continue;
                    Intent launch = pm.getLaunchIntentForPackage(ai.packageName);
                    if (launch == null) continue;
                    CharSequence labelCs = pm.getApplicationLabel(ai);
                    String appName = labelCs != null ? labelCs.toString() : ai.packageName;
                    String iconBase64 = "";
                    try {
                        Drawable icon = pm.getApplicationIcon(ai);
                        Bitmap bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
                        Canvas canvas = new Canvas(bmp);
                        icon.setBounds(0, 0, 48, 48);
                        icon.draw(canvas);
                        ByteArrayOutputStream baos = new ByteArrayOutputStream();
                        bmp.compress(Bitmap.CompressFormat.PNG, 85, baos);
                        iconBase64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                        bmp.recycle();
                    } catch (Exception ignored) {
                    }
                    JSObject obj = new JSObject();
                    obj.put("packageName", ai.packageName);
                    obj.put("appName", appName);
                    obj.put("iconBase64", iconBase64);
                    items.add(obj);
                }
                Collections.sort(items, Comparator.comparing(o -> o.optString("appName", "").toLowerCase()));
                JSArray arr = new JSArray();
                for (JSObject it : items) arr.put(it);
                JSObject ret = new JSObject();
                ret.put("apps", arr);
                call.resolve(ret);
            } catch (Exception e) {
                call.reject("Failed to list installed apps: " + e.getMessage());
            }
        }).start();
    }

    @PluginMethod
    public void getPermissionStatus(PluginCall call) {
        Context ctx = getContext();
        JSObject ret = new JSObject();
        ret.put("usageStats", hasUsageStatsPermission(ctx));
        ret.put("overlay", Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(ctx));
        ret.put("accessibility", isAccessibilityEnabled(ctx));
        call.resolve(ret);
    }

    @PluginMethod
    public void openPermissionSettings(PluginCall call) {
        String type = call.getString("type", "");
        Context ctx = getContext();
        try {
            Intent intent;
            if ("usageStats".equals(type)) {
                intent = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            } else if ("overlay".equals(type)) {
                intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + ctx.getPackageName()));
            } else if ("accessibility".equals(type)) {
                intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            } else {
                intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + ctx.getPackageName()));
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            call.resolve();
        } catch (Exception e) {
            call.reject("Cannot open settings: " + e.getMessage());
        }
    }

    @PluginMethod
    public void setBlockingState(PluginCall call) {
        boolean active = Boolean.TRUE.equals(call.getBoolean("active", false));
        String subject = call.getString("subject", "专注学习");
        long endAt = call.getLong("endAt", 0L);

        Set<String> pkgs = new HashSet<>();
        JSArray pkgArr = call.getArray("packages");
        if (pkgArr != null) {
            for (int i = 0; i < pkgArr.length(); i++) {
                try {
                    String p = pkgArr.getString(i);
                    if (p != null && !p.trim().isEmpty()) pkgs.add(p.trim().toLowerCase());
                } catch (JSONException ignored) {
                }
            }
        }

        Set<String> domains = new HashSet<>();
        JSArray domArr = call.getArray("domains");
        if (domArr != null) {
            for (int i = 0; i < domArr.length(); i++) {
                try {
                    String d = domArr.getString(i);
                    if (d != null && !d.trim().isEmpty()) domains.add(d.trim().toLowerCase());
                } catch (JSONException ignored) {
                }
            }
        }

        FocusBlockerService.updateConfig(active, pkgs, domains, subject, endAt);
        Context ctx = getContext();
        Intent svc = new Intent(ctx, FocusBlockerService.class);
        try {
            if (active) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ctx.startForegroundService(svc);
                } else {
                    ctx.startService(svc);
                }
            } else {
                ctx.stopService(svc);
            }
        } catch (Exception ignored) {
        }
        call.resolve();
    }

    @PluginMethod
    public void setKeepScreenOn(PluginCall call) {
        boolean keepOn = Boolean.TRUE.equals(call.getBoolean("keepOn", false));
        if (getActivity() != null) {
            getActivity().runOnUiThread(() -> {
                if (keepOn) {
                    getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                } else {
                    getActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
            });
        }
        call.resolve();
    }

    private boolean hasUsageStatsPermission(Context ctx) {
        try {
            AppOpsManager appOps = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            int mode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName())
                    : appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isAccessibilityEnabled(Context ctx) {
        try {
            String enabled = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (TextUtils.isEmpty(enabled)) return false;
            String target = new ComponentName(ctx, FocusAccessibilityService.class).flattenToString();
            return enabled.toLowerCase().contains(target.toLowerCase());
        } catch (Exception e) {
            return false;
        }
    }
}
