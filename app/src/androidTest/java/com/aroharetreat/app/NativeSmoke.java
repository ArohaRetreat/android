package com.aroharetreat.app;

import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.concurrent.atomic.AtomicReference;

/** Run on a signed-out local test device. Never touches the resort backend. */
public final class NativeSmoke extends Instrumentation {
  MainActivity app;
  boolean routes, appearance;
  volatile boolean introCreated;

  @Override
  public void callActivityOnCreate(Activity activity, Bundle state) {
    super.callActivityOnCreate(activity, state);
    if (activity instanceof MainActivity main && state == null)
      introCreated = main.intro != null;
  }

  String suite;

  @Override
  public void onCreate(Bundle args) {
    super.onCreate(args);
    suite = args.getString("suite", "");
    routes = "routes".equals(args.getString("suite"));
    appearance = "appearance".equals(args.getString("suite"));
    start();
  }

  @Override
  public void onStart() {
    Bundle result = new Bundle();
    try {
      for (int h = 0; h < 24; h++) {
        String phase = "NNNNNMMMMDDDDDDDDEEENNNN".substring(h, h + 1);
        String expected =
            switch (phase) {
              case "N" -> "sceneNight";
              case "M" -> "sceneDawn";
              case "E" -> "sceneDusk";
              default -> "sceneDay";
            };
        if (!NativeViews.sceneForHour(h).equals(expected))
          throw new AssertionError("Unexpected splash at " + h);
      }
      if (!BuildConfig.LOCAL) throw new AssertionError("Only run with emulatorDebug");
      app =
          (MainActivity)
              startActivitySync(
                  new Intent(getTargetContext(), MainActivity.class)
                      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      onUi(
          () -> {
            if (!introCreated) throw new AssertionError("Missing cold launch animation");
            // First draw can take longer than the intro on a software-rendered emulator.
            if (app.intro == null) app.arrival();
            checkNative(app.intro);
            View skip = find(app.intro, "Skip");
            if (skip == null || !skip.performClick() || app.intro != null)
              throw new AssertionError("Skip failed");
          });
      android.os.SystemClock.sleep(220);
      if ("backend".equals(suite)) {
        new BackendFlow(this).run();
        result.putString("stream", "Backend guest and host passed");
        finish(Activity.RESULT_OK, result);
        return;
      }
      if ("setAccent".equals(suite) || "verifyAccent".equals(suite)) {
        boolean reading = "verifyAccent".equals(suite);
        onUi(
            () -> {
              if (app.auth.getCurrentUser() != null) throw new AssertionError("Sign out first");
              if (reading && app.color != Accent.Indigo)
                throw new AssertionError("Color lost after restart");
              app.go("account");
              click(reading ? "Plum" : "Indigo");
              if (app.color != (reading ? Accent.Plum : Accent.Indigo))
                throw new AssertionError("Accent change failed");
            });
        result.putString(
            "stream",
            reading ? "Indigo persisted after restart and Plum restored" : "Indigo selected");
        finish(Activity.RESULT_OK, result);
        return;
      }
      if (appearance) {
        appearanceSuite();
        result.putString(
            "stream",
            "All six accents in light and dark, chat request, host approval, guest status and"
                + " isolation passed");
        finish(Activity.RESULT_OK, result);
        return;
      }
      if (routes) {
        routeSuite(result);
        finish(Activity.RESULT_OK, result);
        return;
      }
      AtomicReference<Throwable> error = new AtomicReference<>();
      runOnMainSync(
          () -> {
            try {
              if (app.auth.getCurrentUser() != null)
                throw new AssertionError("Use a signed-out emulator");
              click("Try guest demo");
              click("Choose dates");
              click("See visit options");
              click("Request stay");
              require("Pending approval");
              click("View as host");
              click("Review requests");
              click("Pending approval");
              click("Approve request");
            } catch (Throwable e) {
              error.set(e);
            }
          });
      if (error.get() != null) throw error.get();
      waitForIdleSync();
      // Use the actual positive button regardless of platform keyboard focus order.
      onUi(
          () -> {
            for (View root : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
              View positive = root.findViewById(android.R.id.button1);
              if (positive instanceof Button button && "Confirm".contentEquals(button.getText())
                  && button.isShown() && button.performClick()) return;
            }
            throw new AssertionError("Approval confirmation dialog missing");
          });
      waitForIdleSync();
      runOnMainSync(
          () -> {
            try {
              require("Confirmed");
              click("View as guest");
              click("Bookings");
              require("Confirmed   ·   DEMO-103");
              click("Credits");
              require("Loyalty wallet");
              click("Profile");
              click("Quick check-in");
              require("Select ID photo");
              click("Exit");
              click("Try host demo");
              click("Bookings");
              if (find(app.root, "Confirmed   ·   DEMO-103") != null)
                throw new AssertionError("Demo did not reset");
              click("Calendar");
              require("Calendar");
              click("Tools");
              click("Room inventory");
              require("Tree house");
              click("Exit");
              require("Try guest demo");
            } catch (Throwable e) {
              error.set(e);
            }
          });
      if (error.get() != null) throw error.get();
      result.putString(
          "stream",
          "Native guest request, host approval, wallet, ID, calendar, inventory and reset passed");
      finish(Activity.RESULT_OK, result);
    } catch (Throwable e) {
      result.putString("stream", e.toString());
      finish(Activity.RESULT_CANCELED, result);
    }
  }

  void onUi(Runnable task) throws Throwable {
    AtomicReference<Throwable> error = new AtomicReference<>();
    runOnMainSync(
        () -> {
          try {
            task.run();
            checkNative(app.root);
          } catch (Throwable e) {
            error.set(e);
          }
        });
    if (error.get() != null) throw error.get();
    android.os.SystemClock.sleep(500);
  }

  void awaitNormal() {
    long limit = android.os.SystemClock.elapsedRealtime() + 10000;
    java.util.concurrent.atomic.AtomicBoolean open = new java.util.concurrent.atomic.AtomicBoolean();
    do {
      runOnMainSync(() -> open.set(app.chat.open()));
      if (!open.get()) return;
      android.os.SystemClock.sleep(50);
    } while (android.os.SystemClock.elapsedRealtime() < limit);
    throw new AssertionError("Agent did not return to normal mode");
  }

  void appearanceSuite() throws Throwable {
    if (app.auth.getCurrentUser() != null) throw new AssertionError("Sign out first");
    onUi(() -> click("Try guest demo"));
    onUi(() -> click("Agent"));
    onUi(() -> {
      app.chat.field.setText("Weekend draft");
      click("Normal");
    });
    awaitNormal();
    onUi(() -> {
      if (app.chat.open() || !"explore".equals(app.route)) throw new AssertionError("Lost guest page");
      click("Agent");
    });
    onUi(() -> {
      if (!"Weekend draft".equals(app.val(app.chat.field))) throw new AssertionError("Lost draft");
      app.chat.field.setText("");
      app.chat.ask("help");
    });
    onUi(() -> click("Find a stay"));
    onUi(() -> click("Cottage"));
    onUi(() -> click("Send booking request"));
    onUi(
        () -> {
          require("Request sent");
          app.chat.field.setText("Private guest draft");
          app.back();
        });
    awaitNormal();
    onUi(() -> click("View as host"));
    onUi(() -> click("Agent"));
    onUi(
        () -> {
          if (app.chat.field.length() > 0) throw new AssertionError("Guest draft in host");
          click("Review pending requests");
        });
    onUi(() -> click("Anu Rao"));
    onUi(() -> click("Approve request"));
    onUi(() -> click("Cancel"));
    onUi(
        () -> {
          if (!app.demo.find("demo-3").optString("status").equals("pending_approval"))
            throw new AssertionError("Premature write");
          app.chat.ask("Review pending requests");
        });
    onUi(() -> click("Anu Rao"));
    onUi(() -> click("Approve request"));
    onUi(() -> click("Confirm approval"));
    onUi(
        () -> {
          require("Approved DEMO-103");
          app.back();
        });
    awaitNormal();
    onUi(() -> click("View as guest"));
    onUi(() -> click("Agent"));
    onUi(
        () -> {
          if (!app.val(app.chat.field).equals("Private guest draft"))
            throw new AssertionError("Guest draft lost");
          app.chat.ask("Show my upcoming stays");
        });
    onUi(
        () -> {
          require("Confirmed  ·  DEMO-103");
          app.back();
        });
    awaitNormal();
    onUi(() -> app.go("account"));
    for (String theme : new String[] {"Light", "Dark"}) {
      onUi(() -> click(theme));
      for (Accent accent : Accent.values())
        onUi(
            () -> {
              click(accent.name());
              if (app.color != accent
                  || app.accent != (app.dark ? accent.light : accent.main)
                  || !app.prefs.getString("accent", "").equals(accent.name()))
                throw new AssertionError(accent);
            });
      onUi(() -> click("Grove"));
    }
    onUi(() -> click("Agent"));
    onUi(() -> app.back());
    awaitNormal();
    onUi(
        () -> {
          click("Plum");
          click("System");
          click("Exit");
        });
    onUi(
        () -> {
          if (!app.chat.staff.turns.isEmpty() || !app.chat.guest.turns.isEmpty())
            throw new AssertionError("Conversation retained after sign out");
        });
  }

  View find(View v, String name) {
    if (v.getVisibility() != View.VISIBLE) return null;
    if (v.getClass().getName().equals("android.webkit.WebView"))
      throw new AssertionError("Unexpected web content");
    if (v instanceof TextView t && t.getText().toString().startsWith(name)) return v;
    if (v instanceof ViewGroup g)
      for (int i = 0; i < g.getChildCount(); i++) {
        View found = find(g.getChildAt(i), name);
        if (found != null) return found;
      }
    return null;
  }

  View require(String name) {
    View v = find(app.chat.open() ? app.chat.layer : app.root, name);
    if (v == null) throw new AssertionError(app.route + " missing " + name);
    return v;
  }

  void click(String name) {
    View v = app.chat.open() && app.chat.controls != null ? find(app.chat.controls, name) : null;
    if (v == null) v = require(name);
    while (!v.isClickable() && v.getParent() instanceof View p) v = p;
    if (!v.performClick()) throw new AssertionError("Cannot activate " + name);
  }

  // Exercise fresh layout and interrupted animations against the fictional in-memory resort.
  final java.util.Set<String> visited = new java.util.TreeSet<>();
  final java.util.List<Long> timings = new java.util.ArrayList<>();
  final java.util.List<Long> budgets = new java.util.ArrayList<>();

  void routeSuite(Bundle output) throws Exception {
    if (app.auth.getCurrentUser() != null) throw new AssertionError("Use a signed-out emulator");
    android.os.HandlerThread thread = new android.os.HandlerThread("frame-samples");
    thread.start();
    Window.OnFrameMetricsAvailableListener listener =
        (w, f, dropped) -> {
          long time = f.getMetric(FrameMetrics.TOTAL_DURATION);
          if (time > 0) {
            synchronized (timings) {
              timings.add(time);
              budgets.add(
                  android.os.Build.VERSION.SDK_INT >= 31
                      ? f.getMetric(FrameMetrics.DEADLINE)
                      : 16666667L);
            }
          }
        };
    app.getWindow()
        .addOnFrameMetricsAvailableListener(listener, new android.os.Handler(thread.getLooper()));
    try {
      step("welcome", () -> {});
      step("explore", () -> click("Try guest demo"));
      step("explore", () -> click("Day visit"));
      step(
          "plan",
          () -> {
            click("Choose dates");
            require("Day visit  ▾");
          });
      step("explore", app::back);
      step("explore", () -> click("Exclusive"));
      step(
          "plan",
          () -> {
            click("Choose dates");
            require("Exclusive retreat  ▾");
          });
      step("explore", app::back);
      step("explore", () -> click("Overnight"));
      step("plan", () -> click("Choose dates"));
      step("review", () -> click("See visit options"));
      step("trips", () -> click("Bookings"));
      step("detail", () -> click("Confirmed   ·   DEMO-101"));
      step("change", () -> click("Request new dates"));
      step("detail", app::back);
      step("identity", () -> click("Quick check-in"));
      step("loyalty", () -> click("Credits"));
      step("profile", () -> click("Profile"));
      step("documents", () -> click("Invoices and receipts"));
      step("account", () -> app.go("account"));
      step("alerts", () -> click("Notifications"));
      step("desk", () -> click("View as host"));
      step("queue", () -> click("Review requests"));
      step("calendar", () -> click("Calendar"));
      step("tools", () -> click("Tools"));
      String[][] pairs = {
        {"reservations", "Find a reservation"},
        {"guests", "Guests and loyalty"},
        {"rooms", "Room inventory"},
        {"block", "Availability blocks"},
        {"payments", "Payment ledger"},
        {"documents", "Booking documents"},
        {"feedback", "Private feedback"},
        {"plan", "Add walk-in"}
      };
      for (String[] pair : pairs) {
        step(pair[0], () -> click(pair[1]));
        step("tools", app::back);
      }
      step("queue", () -> click("Bookings"));
      step("detail", () -> click("Confirmed   ·   DEMO-101"));
      step("payment", () -> click("Record payment"));
      step("detail", app::back);
      step("identity", () -> click("Guest ID review"));
      step("alerts", () -> app.go("alerts"));
      step("account", () -> app.go("account"));
      step("account", () -> click("Dark"));
      step("account", () -> click("Replay welcome animation"), 2850);
      step(
          "account",
          () -> {
            if (app.intro != null) throw new AssertionError("Welcome did not finish");
          });
      step("desk", () -> click("Today"));
      step("explore", () -> click("View as guest"));
      for (int i = 0; i < 3; i++) {
        step("trips", () -> click("Bookings"), 65);
        step("loyalty", () -> click("Credits"), 65);
        step("profile", () -> click("Profile"), 65);
        step("explore", () -> click("Explore"), 65);
      }
      step("account", () -> app.go("account"));
      step("account", () -> click("System"));
      step("welcome", () -> click("Exit"));
      if (visited.size() != 24) throw new AssertionError("Missing route: " + visited);
      synchronized (timings) {
        long late = 0;
        for (int i = 0; i < timings.size(); i++) if (timings.get(i) > budgets.get(i)) late++;
        java.util.Collections.sort(timings);
        output.putString(
            "stream",
            "All "
                + visited.size()
                + " routes: "
                + visited
                + "; frames="
                + timings.size()
                + " overBudget="
                + late
                + " medianUs="
                + timings.get(timings.size() / 2) / 1000
                + " p95Us="
                + timings.get(timings.size() * 95 / 100) / 1000);
      }
    } finally {
      app.getWindow().removeOnFrameMetricsAvailableListener(listener);
      thread.quitSafely();
    }
  }

  void step(String route, Runnable action) {
    step(route, action, 370);
  }

  void step(String route, Runnable action, int delay) {
    AtomicReference<Throwable> error = new AtomicReference<>();
    runOnMainSync(
        () -> {
          try {
            action.run();
            if (!app.route.equals(route))
              throw new AssertionError("Expected " + route + " found " + app.route);
            checkNative(app.root);
            visited.add(route);
          } catch (Throwable e) {
            error.set(e);
          }
        });
    if (error.get() != null) throw new AssertionError(error.get());
    android.os.SystemClock.sleep(delay);
  }

  void checkNative(View v) {
    if (v instanceof android.webkit.WebView) throw new AssertionError("Unexpected web renderer");
    if (v instanceof ViewGroup g)
      for (int i = 0; i < g.getChildCount(); i++) checkNative(g.getChildAt(i));
  }
}
