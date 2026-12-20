package com.medspire.uworld;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

public class FocusAccessibilityService extends AccessibilityService {
    private static final String[] URL_BAR_IDS = new String[]{
            "com.android.chrome:id/url_bar",
            "com.microsoft.emmx:id/url_bar",
            "com.quark.browser:id/url_bar",
            "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
            "com.android.browser:id/url",
            "com.sec.android.app.sbrowser:id/location_bar_edit_text"
    };

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!FocusBlockerService.blockingActive) return;
        if (event == null || event.getPackageName() == null) return;
        String pkg = event.getPackageName().toString().toLowerCase();
        if (!FocusBlockerService.isBrowserPackage(pkg)) return;
        if (FocusBlockerService.allowedPackages.contains(pkg)) {
            FocusBlockerService.hideOverlayFromAccessibility();
            return;
        }
        if (FocusBlockerService.allowedDomains.isEmpty()) {
            FocusBlockerService.triggerOverlayFromAccessibility();
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            String urlText = null;
            for (String viewId : URL_BAR_IDS) {
                List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByViewId(viewId);
                if (nodes != null && !nodes.isEmpty()) {
                    CharSequence cs = nodes.get(0).getText();
                    if (cs != null && cs.length() > 0) {
                        urlText = cs.toString().toLowerCase();
                        break;
                    }
                }
            }
            if (urlText != null) {
                boolean allowed = false;
                for (String dom : FocusBlockerService.allowedDomains) {
                    if (dom != null && !dom.isEmpty() && urlText.contains(dom.toLowerCase())) {
                        allowed = true;
                        break;
                    }
                }
                if (allowed) {
                    FocusBlockerService.hideOverlayFromAccessibility();
                } else {
                    FocusBlockerService.triggerOverlayFromAccessibility();
                }
            }
        } catch (Exception ignored) {
        } finally {
            root.recycle();
        }
    }

    @Override
    public void onInterrupt() {
    }
}
