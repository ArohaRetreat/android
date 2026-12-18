package com.aroharetreat.app;

import android.content.Context;

// Keep the local Firebase emulator build out of the live Analytics property.
final class AppAnalytics {
    AppAnalytics(Context context) {}
    void configure(boolean enabled) {}
    void screen(String page, String role, boolean demo) {}
    void result(String event, String role, String outcome) {}
}
