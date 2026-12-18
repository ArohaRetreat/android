package com.aroharetreat.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import com.dynatrace.agent.api.EventData;
import com.dynatrace.agent.api.UserAction;
import com.dynatrace.agent.api.UserActionConfiguration;
import com.dynatrace.android.agent.Dynatrace;
import com.dynatrace.android.agent.conf.DataCollectionLevel;
import com.dynatrace.android.agent.conf.UserPrivacyOptions;
import com.dynatrace.android.api.Configuration;
import com.dynatrace.android.api.DynatraceSessionReplay;
import com.dynatrace.android.api.privacy.MaskingConfiguration;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.json.JSONObject;

/** Main-thread telemetry. Never serialize a visible label, URL, full request or full response. */
final class Monitoring {
  private static final java.util.regex.Pattern CONTROL =
      java.util.regex.Pattern.compile("[a-z0-9_]{1,56}");
  private static final java.util.Set<String> KINDS =
      java.util.Set.of("click", "submit", "change", "view", "gesture", "native");
  private static final java.util.regex.Pattern PAGE =
      java.util.regex.Pattern.compile("[a-z_]{1,30}");
  private final SharedPreferences prefs;
  private final AppAnalytics analytics;
  private boolean demo;
  private static final String ENV = BuildConfig.LOCAL ? "emulator" : "production";
  private String run = UUID.randomUUID().toString();
  private String screen = "launch", role = "anonymous", tag = "";
  private int sequence;
  private boolean enabled;

  Monitoring(Context context, ResortAuth.User user) {
    analytics = new AppAnalytics(context);
    prefs = context.getSharedPreferences("monitoring", Context.MODE_PRIVATE);
    configure(prefs.getBoolean("enabled", true), user);
  }

  boolean enabled() {
    return enabled;
  }

  void configure(boolean value, ResortAuth.User user) {
    enabled = value;
    analytics.configure(value);
    prefs.edit().putBoolean("enabled", value).apply();
    try {
      // Apply the restrictive policy before giving the SDK permission to record.
      DynatraceSessionReplay.setConfiguration(
          Configuration.builder()
              .withMaskingConfiguration(new MaskingConfiguration.Safest())
              .build());
      Dynatrace.applyUserPrivacyOptions(
          UserPrivacyOptions.builder()
              .withDataCollectionLevel(
                  value ? DataCollectionLevel.USER_BEHAVIOR : DataCollectionLevel.OFF)
              .withCrashReportingOptedIn(value)
              .withScreenRecordOptedIn(value)
              .build());
      if (value) identify(user);
      else {
        tag = "";
        run = UUID.randomUUID().toString();
        sequence = 0;
      }
    } catch (RuntimeException ignored) {
      enabled = false;
    }
  }

  private static String hash(String raw) throws Exception {
    byte[] digest =
        MessageDigest.getInstance("SHA-256")
            .digest(("aroha.android." + ENV + "." + raw).getBytes(StandardCharsets.UTF_8));
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < 16; i++) out.append(String.format("%02x", digest[i] & 255));
    return out.toString();
  }

  void identify(ResortAuth.User user) {
    if (!enabled) return;
    try {
      tag = user == null ? "" : "aroha-" + hash(user.getUid());
      // Only RUM gets the authenticated email. Business events retain a pseudonymous actor key.
      if (user != null
          && user.isEmailVerified()
          && user.getEmail() != null
          && !user.getEmail().isBlank()) Dynatrace.identifyUser(user.getEmail().trim());
    } catch (Exception ignored) {
      tag = "";
    }
  }

  void logout() {
    try {
      if (enabled) {
        business("sign_out", "success", null, null, 0);
        Dynatrace.endVisit();
      }
    } catch (RuntimeException ignored) {
    }
    role = "anonymous";
    tag = "";
    sequence = 0;
    run = UUID.randomUUID().toString();
  }

  void route(String page, String workspace, boolean preview) {
    if (!PAGE.matcher(page).matches()) return;
    String next = ("host".equals(workspace) || "guest".equals(workspace)) ? workspace : "anonymous";
    if (screen.equals(page) && role.equals(next) && demo == preview) return;
    demo = preview;
    screen = page;
    role = next;
    interaction("view", page);
    if (enabled) analytics.screen(page, role, demo);
    if (enabled)
      try {
        DynatraceSessionReplay.trackCustomEvent("Screen " + page);
      } catch (RuntimeException ignored) {
      }
  }

  void interaction(String kind, String name) {
    if (!enabled || !CONTROL.matcher(name).matches() || !KINDS.contains(kind)) return;
    try {
      String id = run + "." + (++sequence);
      if (kind.equals("gesture") || kind.equals("view")) {
        Dynatrace.sendEvent(
            new EventData()
                .addEventProperty("event_properties.aroha_name", "aroha." + kind + "." + name)
                .addEventProperty("event_properties.aroha_id", id)
                .addEventProperty("event_properties.aroha_env", ENV)
                .addEventProperty("event_properties.aroha_role", role)
                .addEventProperty("event_properties.aroha_screen", screen)
                .addEventProperty("event_properties.aroha_kind", kind)
                .addEventProperty("event_properties.aroha_control", name));
      } else {
        UserAction a =
            Dynatrace.createUserAction(
                new UserActionConfiguration("Aroha " + screen + " " + kind + " " + name)
                    .withCompleteAutomatically(false));
        a.addEventProperty("event_properties.aroha_id", id);
        a.addEventProperty("event_properties.aroha_env", ENV);
        a.addEventProperty("event_properties.aroha_role", role);
        a.addEventProperty("event_properties.aroha_screen", screen);
        a.addEventProperty("event_properties.aroha_kind", kind);
        a.addEventProperty("event_properties.aroha_control", name);
        a.complete();
      }
      if (BuildConfig.LOCAL && BuildConfig.DEBUG) Log.i("ArohaAudit", id + " " + kind + " " + name);
    } catch (RuntimeException ignored) {
    }
  }

  void result(JSONObject req, JSONObject response, long elapsed) {
    if (!enabled) return;
    try {
      JSONObject body = req.optJSONObject("body");
      if (body == null) body = new JSONObject();
      String name =
          switch (req.optString("path").split("[?]")[0]) {
            case "booking/availability" -> "availability_search";
            case "booking/quote" -> "quote";
            case "booking/create" -> "booking_requested";
            case "booking/change-request" -> "change_requested";
            case "booking/block" -> "inventory_blocked";
            case "booking/unblock" -> "inventory_released";
            case "booking/readiness" -> "room_readiness";
            case "booking/unit" -> "room_updated";
            case "booking/booking-action" ->
                switch (body.optString("action")) {
                  case "approve",
                      "decline",
                      "cancel",
                      "approve_change",
                      "decline_change",
                      "checkin",
                      "complete",
                      "no_show",
                      "offer_event",
                      "accept_event",
                      "withdraw_offer",
                      "assign_rooms" ->
                      "booking_" + body.optString("action");
                  default -> null;
                };
            case "guest-identity/upload" -> "checkin_document_uploaded";
            case "guest-identity/verify" -> "checkin_document_verified";
            case "guest-identity/remove" -> "checkin_document_removed";
            case "platform" ->
                switch (body.optString("operation")) {
                  case "recordPayment" -> "payment_recorded";
                  case "createManualBooking" -> "walk_in_created";
                  case "adjustCustomerCredits" -> "loyalty_adjusted";
                  case "downloadDocument" -> "document_downloaded";
                  default -> null;
                };
            default -> null;
          };
      if (name != null)
        business(
            name,
            response == null ? "unknown" : response.has("error") ? "rejected" : "success",
            req,
            response,
            elapsed);
    } catch (Exception ignored) {
    }
  }

  void business(String name, String outcome, JSONObject req, JSONObject result, long elapsed) {
    if (!enabled) return;
    analytics.result(name, role, outcome);
    try {
      JSONObject data =
          new JSONObject()
              .put("aroha_env", ENV)
              .put("aroha_role", role)
              .put("aroha_run", run)
              .put("aroha_screen", screen)
              .put("outcome", outcome)
              .put("duration_ms", elapsed)
              .put(
                  "transaction_key",
                  req == null ? UUID.randomUUID().toString() : hash(req.getString("key")));
      if (!tag.isEmpty()) data.put("actor_key", tag);
      if (req != null) {
        JSONObject body = req.optJSONObject("body");
        if (body != null) {
          JSONObject input = body.optJSONObject("input");
          if (input == null) input = body;
          String booking = input.optString("bookingId", "");
          if (name.startsWith("booking_")
              || name.equals("payment_recorded")
              || name.equals("change_requested")) booking = input.optString("id", booking);
          if (result != null
              && ("booking_requested".equals(name) || "walk_in_created".equals(name)))
            booking = result.optString("id", booking);
          if (!booking.isEmpty()) data.put("booking_key", hash(booking));
          String kind = input.optString("kind", "");
          if (kind.matches("private|individual|event|day")) data.put("visit_kind", kind);
          if (input.has("guests")) data.put("guest_count", input.optInt("guests"));
          if (input.has("redeemCredits"))
            data.put("credits_requested", input.optInt("redeemCredits"));
          if (result != null && "success".equals(outcome)) {
            if (("quote".equals(name) || "booking_requested".equals(name))
                && result.optLong("total", -1) >= 0)
              data.put("total_paise", result.getLong("total")).put("currency", "INR");
            if ("booking_complete".equals(name) && result.has("loyaltyEarnedCredits"))
              data.put("credits_earned", result.optInt("loyaltyEarnedCredits"));
          }
        }
      }
      Dynatrace.sendBizEvent("aroha.android." + name, data);
      if (BuildConfig.LOCAL && BuildConfig.DEBUG)
        Log.i("ArohaBiz", run + " " + name + " " + outcome);
    } catch (Exception ignored) {
    }
  }
}
