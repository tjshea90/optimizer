package com.tj.optimized.probe;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

/** On, listens to nothing, and stays on Android's list of enabled services. What Optimized 1.0 does between two cleanups. */
public class Loud extends AccessibilityService {
    int feedback() {
        return AccessibilityServiceInfo.FEEDBACK_GENERIC;
    }

    @Override
    protected void onServiceConnected() {
        AccessibilityServiceInfo i = getServiceInfo();
        i.eventTypes = 0;
        i.flags = 0;
        i.feedbackType = feedback();
        setServiceInfo(i);
        Log.i("SPROBE", getClass().getSimpleName() + " on, feedback " + i.feedbackType);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {}

    @Override
    public void onInterrupt() {}
}
