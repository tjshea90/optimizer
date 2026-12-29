package com.tj.optimized.lab;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/** Stands in for the launcher's own accessibility service: it must stay switched on and connected through every cleanup. */
public final class Helper extends AccessibilityService {
    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {}

    @Override
    public void onInterrupt() {}
}
