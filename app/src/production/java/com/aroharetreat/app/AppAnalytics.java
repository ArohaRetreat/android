package com.aroharetreat.app;

import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import com.google.firebase.analytics.FirebaseAnalytics;
import java.util.Set;

/** Only fixed screen, workspace and event names go to Analytics. Never forward a
 * Dynatrace payload, account identifier, document, form value or booking reference. */
final class AppAnalytics {
    private static final Set<String> SCREENS = Set.of(
            "welcome", "account", "explore", "plan", "review", "trips", "queue", "detail",
            "desk", "calendar", "profile", "tools", "alerts", "rooms", "block", "identity",
            "loyalty", "payment", "change", "documents", "payments", "guests", "feedback", "reservations");
    private final Context app;
    private FirebaseAnalytics analytics;
    private boolean enabled;

    AppAnalytics(Context context) {
        app = context.getApplicationContext();
    }

    void configure(boolean value) {
        enabled = false;
        try {
            if (analytics == null) analytics = FirebaseAnalytics.getInstance(app);
            analytics.setAnalyticsCollectionEnabled(value);
            enabled = value;
        } catch (RuntimeException error) {
            Log.w("ArohaAnalytics", "Analytics configuration unavailable");
        }
    }

    void screen(String page, String role, boolean demo) {
        if (!enabled || !SCREENS.contains(page)) return;
        Bundle fields = new Bundle();
        fields.putString(FirebaseAnalytics.Param.SCREEN_NAME, page);
        fields.putString(FirebaseAnalytics.Param.SCREEN_CLASS, "Aroha");
        fields.putString("workspace", role);
        fields.putString("app_mode", demo ? "demo" : "live");
        log(FirebaseAnalytics.Event.SCREEN_VIEW, fields);
    }

    void result(String event, String role, String outcome) {
        if (!enabled || !Set.of("success", "unknown", "rejected").contains(outcome)) return;
        Bundle fields = new Bundle();
        fields.putString("workspace", role);
        fields.putString("outcome", outcome);
        if ("sign_in".equals(event) && "success".equals(outcome)) {
            fields.putString(FirebaseAnalytics.Param.METHOD, "Google");
            log(FirebaseAnalytics.Event.LOGIN, fields);
        } else {
            // Monitoring creates these names from a static operation/action switch.
            // A booking request isn't a purchase. Keep revenue out of this stream.
            log("aroha_" + event, fields);
        }
    }

    private void log(String event, Bundle fields) {
        try {
            analytics.logEvent(event, fields);
        } catch (RuntimeException error) {
            Log.w("ArohaAnalytics", "Could not record analytics event");
        }
    }
}
