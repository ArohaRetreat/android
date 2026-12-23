package com.aroharetreat.app;

import static com.aroharetreat.app.NativeSession.*;
import android.app.NotificationManager;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Base64;
import com.google.android.gms.tasks.Tasks;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.json.*;

/** Native client and real website Functions, restricted to a disposable demo-aroha project. */
final class BackendFlow {
  final NativeSmoke test;
  final MainActivity app;
  BackendFlow(NativeSmoke test) {
    this.test = test;
    app = test.app;
  }

  static void check(boolean ok, String label) {
    if (!ok) throw new AssertionError(label);
  }

  void until(String label, BooleanSupplier predicate) {
    long end = SystemClock.elapsedRealtime() + 60000;
    AtomicBoolean ok = new AtomicBoolean();
    while (SystemClock.elapsedRealtime() < end) {
      test.runOnMainSync(() -> ok.set(predicate.getAsBoolean()));
      if (ok.get()) return;
      SystemClock.sleep(200);
    }
    throw new AssertionError(label + " timed out on " + app.route);
  }

  String login(boolean host) throws Throwable {
    test.onUi(() -> test.click(host ? "Local host" : "Local guest"));
    until(host ? "host login" : "guest login",
        () -> app.demo == null && app.model != null && app.host == host
            && app.route.equals(host ? "desk" : "explore") && !app.working);
    test.onUi(() -> {
      app.prefs.edit().putBoolean("alerts_" + app.uid, true).apply();
      app.watch();
    });
    return Tasks.await(app.auth.getCurrentUser().getIdToken(), 30, TimeUnit.SECONDS);
  }

  void logout() throws Throwable {
    test.onUi(() -> app.go("account"));
    test.onUi(() -> test.click("Sign out"));
    test.onUi(() -> {
      test.require("Local guest");
      check(app.model == null && app.auth.getCurrentUser() == null && app.uid.isEmpty()
          && !app.host && !app.chat.open(), "Sign-out left workspace state");
    });
    until("clear alerts", () -> !notified());
  }

  boolean notified() {
    for (var item : app.getSystemService(NotificationManager.class).getActiveNotifications())
      if (item.getId() == 7 && "bookings".equals(item.getNotification().getChannelId())) return true;
    return false;
  }

  JSONObject call(String token, String path, JSONObject input, String expected) throws Exception {
    JSONObject req = obj("path", path, "journey", app.journey, "key", UUID.randomUUID().toString());
    if (input != null) req.put("body", input);
    JSONObject reply = NativeSession.request(req, token);
    String code = child(reply, "error").optString("code", reply.has("error") ? "ERROR" : "");
    check(expected.equals(code), path + " expected " + expected + " got " + code);
    return reply;
  }

  JSONObject post(String token, String path, JSONObject input) throws Exception {
    return call(token, path, input, "");
  }

  String create(String guest, int days) throws Exception {
    LocalDate day = NativeViews.today().plusDays(days);
    JSONObject quote = post(guest, "booking/quote", obj("arrival", day.toString(),
        "departure", day.plusDays(1).toString(), "guests", 2,
        "units", new JSONArray().put("cottage-1"), "promo", ""));
    JSONObject created = post(guest, "booking/create", obj("quoteId", quote.getString("id"),
        "contact", obj("name", "Synthetic Guest", "phone", "+12025550123"), "note", ""));
    check("pending_approval".equals(created.optString("status")), "pending request");
    return created.getString("id");
  }

  void alert(String booking, String status) throws Throwable {
    test.onUi(() -> app.refresh(true, null));
    until(status + " alert", () -> {
      if (!notified()) return false;
      for (JSONObject row : rows(app.model, "bookings"))
        if (booking.equals(id(row)) && status.equals(row.optString("status"))) return true;
      return false;
    });
    test.onUi(() -> app.go("alerts"));
    test.onUi(() -> test.require(MainActivity.label(status)));
    app.getSystemService(NotificationManager.class).cancel(7);
    until("dismiss alert", () -> !notified());
  }

  void run() throws Throwable {
    check(BuildConfig.LOCAL && API.startsWith("http://127.0.0.1:5001/demo-aroha/"), "local only");
    String guest = login(false);
    call(guest, "booking/state?admin=1", null, "FORBIDDEN");
    Bitmap tile = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
    tile.eraseColor(0xff785883);
    ByteArrayOutputStream data = new ByteArrayOutputStream();
    tile.compress(Bitmap.CompressFormat.PNG, 100, data);
    JSONObject upload = app.consent(obj("version", JSONObject.NULL, "contentType", "image/png",
        "contentBase64", Base64.encodeToString(data.toByteArray(), Base64.NO_WRAP)));
    call(guest, "guest-identity/upload", new JSONObject(upload.toString()).put("consent", false),
        "IDENTITY_CONSENT_REQUIRED");
    String version = post(guest, "guest-identity/upload", upload)
        .getJSONObject("document").getString("version");
    logout();
    String host = login(true);
    String first = create(guest, 8);
    alert(first, "pending_approval");
    test.onUi(() -> app.chat.show());
    test.onUi(() -> app.chat.ask("Review pending requests"));
    test.onUi(() -> {
      test.require("Review a pending request");
      test.click("Normal");
    });
    test.awaitNormal();
    JSONObject access = obj("bookingId", first, "version", version);
    call(host, "guest-identity/preview", access, "FORBIDDEN");
    JSONObject approve = obj("id", first, "action", "approve", "expectedVersion", 1);
    call(guest, "booking/booking-action", approve, "FORBIDDEN");
    String second = create(guest, 12);
    alert(second, "pending_approval");
    logout();
    login(false);
    post(host, "booking/booking-action?admin=1", approve);
    alert(first, "confirmed");
    test.onUi(() -> app.chat.show());
    test.onUi(() -> app.chat.ask("Show my upcoming stays"));
    test.onUi(() -> {
      test.require("Confirmed");
      test.click("Normal");
    });
    test.awaitNormal();
    check(post(host, "guest-identity/preview", access).getString("contentBase64").length() > 10,
        "host preview after confirmation");
    post(host, "booking/booking-action?admin=1",
        obj("id", second, "action", "decline", "expectedVersion", 1));
    alert(second, "declined");
    post(guest, "guest-identity/remove", obj("version", version));
    check(post(guest, "guest-identity/status", obj()).isNull("document"), "remove image");
    logout();
  }
}
