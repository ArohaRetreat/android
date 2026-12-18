package com.aroharetreat.app;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.*;
import android.widget.*;
import androidx.credentials.*;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;
import com.dynatrace.android.agent.Dynatrace;
import com.google.android.libraries.identity.googleid.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

abstract class NativeSession extends androidx.activity.ComponentActivity {
  static final String API =
      BuildConfig.LOCAL
          ? "http://127.0.0.1:5001/demo-aroha/asia-south2/arohaApi/api/v1/"
          : "https://aroharetreat.com/api/v1/";
  final ExecutorService requests = Executors.newFixedThreadPool(4);
  Monitoring monitoring;
  float startX, startY;
  boolean moved;

  @Override
  public boolean dispatchTouchEvent(MotionEvent e) {
    if (monitoring != null) {
      switch (e.getActionMasked()) {
        case MotionEvent.ACTION_DOWN -> {
          startX = e.getX();
          startY = e.getY();
          moved = false;
        }
        case MotionEvent.ACTION_MOVE ->
            moved |=
                Math.hypot(e.getX() - startX, e.getY() - startY)
                    > ViewConfiguration.get(this).getScaledTouchSlop();
        case MotionEvent.ACTION_POINTER_UP -> monitoring.interaction("gesture", "multi_touch");
        case MotionEvent.ACTION_UP ->
            monitoring.interaction(
                "gesture",
                moved
                    ? "swipe"
                    : e.getEventTime() - e.getDownTime() >= ViewConfiguration.getLongPressTimeout()
                        ? "hold"
                        : "tap");
        case MotionEvent.ACTION_CANCEL -> monitoring.interaction("gesture", "cancelled");
      }
    }
    return super.dispatchTouchEvent(e);
  }

  @Override
  protected void onStop() {
    if (monitoring != null && monitoring.enabled()) Dynatrace.flushEvents();
    super.onStop();
  }

  ResortAuth auth;
  boolean disposed;
  int generation, screenId, readId;
  boolean working;

  abstract void reading(boolean active);

  final CancellationSignal cancellation = new CancellationSignal();

  interface Result {
    void accept(JSONObject value);
  }

  abstract void signedIn();

  abstract void busy(boolean active);

  abstract void failure(String reason);

  abstract void forbidden();

  final String journey = UUID.randomUUID().toString();
  DemoStay demo;
  boolean host;

  static JSONObject obj(Object... pairs) {
    JSONObject result = new JSONObject();
    try {
      for (int i = 0; i < pairs.length; i += 2)
        result.put((String) pairs[i], pairs[i + 1] == null ? JSONObject.NULL : pairs[i + 1]);
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
    return result;
  }

  static JSONObject child(JSONObject o, String key) {
    JSONObject v = o.optJSONObject(key);
    return v == null ? obj() : v;
  }

  static JSONArray array(JSONObject o, String key) {
    JSONArray v = o.optJSONArray(key);
    return v == null ? new JSONArray() : v;
  }

  static List<JSONObject> rows(JSONObject o, String key) {
    JSONArray a = array(o, key);
    ArrayList<JSONObject> out = new ArrayList<>();
    for (int i = 0; i < a.length(); i++)
      if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
    return out;
  }

  static String id(JSONObject b) {
    return b.optString("id");
  }

  static JSONObject version(JSONObject b) {
    return obj("id", id(b), "expectedVersion", b.opt("version"));
  }

  static JSONObject merge(JSONObject into, JSONObject from) {
    try {
      for (Iterator<String> it = from.keys(); it.hasNext(); ) {
        String k = it.next();
        into.put(k, from.opt(k));
      }
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
    return into;
  }

  // Reuse the same key if a write timed out and its outcome is unknown.
  final Map<String, String> pending = new HashMap<>();

  void api(String path, JSONObject body, Result done) {
    fetch(path, body, done, false);
  }

  void fetch(String path, JSONObject body, Result done, boolean quiet) {
    if (demo != null) {
      JSONObject value = demo.respond(path, body, host);
      if (value == null) failure("UNAVAILABLE_IN_DEMO");
      else done.accept(value);
      return;
    }
    ResortAuth.User user = auth.getCurrentUser();
    if (user == null) {
      failure("SIGN_IN_AGAIN");
      return;
    }
    // Navigation can proceed during reads. Obsolete results cannot replace the current page.
    boolean read =
        !quiet
            && (path.startsWith("guest-identity/status")
                || path.startsWith("booking/reservation-detail")
                || path.equals("platform")
                    && body.optString("operation")
                        .matches("get.*|list.*|reviewPrivateFeedback|lookupCustomers"));
    int screen = screenId;
    int serial = read ? ++readId : readId;
    if (read) reading(true);
    int epoch = generation;
    if (!quiet && !read) busy(true);
    long started = SystemClock.elapsedRealtime();
    user.getIdToken()
        .addOnCompleteListener(
            getMainExecutor(),
            t -> {
              if (disposed
                  || epoch != generation
                  || read && (screen != screenId || readId != serial)) return;
              if (!t.isSuccessful()) {
                if (read) reading(false);
                if (!quiet && (!read || !working)) failure("SIGN_IN_AGAIN");
                return;
              }
              String token = t.getResult();
              requests.execute(
                  () -> {
                    JSONObject req = obj("path", path, "journey", journey);
                    String signature = path;
                    JSONObject result = null;
                    try {
                      if (body != null) {
                        signature +=
                            Base64.encodeToString(
                                java.security.MessageDigest.getInstance("SHA-256")
                                    .digest(body.toString().getBytes(StandardCharsets.UTF_8)),
                                Base64.NO_WRAP);
                        synchronized (pending) {
                          req.put(
                              "key",
                              pending.computeIfAbsent(
                                  signature, k -> UUID.randomUUID().toString()));
                        }
                        req.put("body", body);
                      }
                      result = request(req, token);
                      synchronized (pending) {
                        pending.remove(signature);
                      }
                    } catch (Exception ignored) {
                    }
                    JSONObject response = result;
                    runOnUiThread(
                        () -> {
                          if (disposed
                              || epoch != generation
                              || read && (screen != screenId || readId != serial)) return;
                          if (read) {
                            reading(false);
                            if (working) return;
                          }
                          if (!quiet && !read) busy(false);
                          monitoring.result(req, response, SystemClock.elapsedRealtime() - started);
                          if (response == null) {
                            if (!quiet) failure("CONNECTION_FAILED");
                            return;
                          }
                          if (response.has("error")) {
                            String code = child(response, "error").optString("code", "TRY_AGAIN");
                            if (path.equals("platform")
                                && "claimMyCustomer".equals(body.optString("operation"))
                                && (code.equals("CUSTOMER_LINK_REVIEW_REQUIRED")
                                    || code.equals("PROFILE_RECREATE_REQUIRED"))) {
                              done.accept(obj());
                              return;
                            }
                            if (code.equals("FORBIDDEN") && host) forbidden();
                            else if (!quiet) failure(code);
                            return;
                          }
                          done.accept(response);
                        });
                  });
            });
  }

  void platform(String operation, JSONObject input, Result done) {
    api("platform", obj("operation", operation, "input", input), done);
  }

  void booking(String op, JSONObject body, Result done) {
    api("booking/" + op + (host ? "?admin=1" : ""), body, done);
  }

  @Override
  protected void onDestroy() {
    disposed = true;
    generation++;
    cancellation.cancel();
    requests.shutdownNow();
    super.onDestroy();
  }

  void savePdf(JSONObject req) throws Exception {
    byte[] pdf = Base64.decode(req.getString("content"), Base64.DEFAULT);
    if (pdf.length < 5 || !new String(pdf, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-"))
      throw new IOException();
    String name = req.optString("filename", "Aroha").replaceAll("[^A-Za-z0-9_.-]", "_");
    ContentResolver resolver = getContentResolver();
    ContentValues values = new ContentValues();
    values.put(MediaStore.Downloads.DISPLAY_NAME, name.endsWith(".pdf") ? name : name + ".pdf");
    values.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
    values.put(MediaStore.Downloads.IS_PENDING, 1);
    Uri file = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
    if (file == null) throw new IOException();
    try {
      try (OutputStream stream = resolver.openOutputStream(file)) {
        stream.write(pdf);
      }
      values.clear();
      values.put(MediaStore.Downloads.IS_PENDING, 0);
      if (resolver.update(file, values, null, null) != 1) throw new IOException();
    } catch (Exception e) {
      resolver.delete(file, null, null);
      throw e;
    }
  }

  static JSONObject request(JSONObject req, String token) throws Exception {
    String path = req.getString("path");
    if (!path.matches(
        "(session|platform|guest-identity/[a-z]+|studio/accounts|booking/[a-z-]+)(\\?[a-zA-Z0-9%_&=+.-]+)?"))
      throw new IOException();
    HttpURLConnection c = (HttpURLConnection) new URL(API + path).openConnection();
    try {
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(12000);
      c.setReadTimeout(30000);
      c.setUseCaches(false);
      c.setRequestProperty("Authorization", "Bearer " + token);
      c.setRequestProperty("X-Aroha-Journey", req.getString("journey"));
      if (req.has("body")) {
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Idempotency-Key", UUID.fromString(req.getString("key")).toString());
        try (OutputStream out = c.getOutputStream()) {
          out.write(req.getJSONObject("body").toString().getBytes(StandardCharsets.UTF_8));
        }
      }
      int code = c.getResponseCode();
      try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
        if (in == null) throw new IOException();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int n;
        while ((n = in.read(buffer)) != -1) {
          if (bytes.size() + n > 10000000) throw new IOException();
          bytes.write(buffer, 0, n);
        }
        JSONObject value = new JSONObject(bytes.toString("UTF-8"));
        if (code >= 300 && !value.has("error")) throw new IOException();
        return value;
      }
    } finally {
      c.disconnect();
    }
  }

  void login(String role) {
    if (BuildConfig.LOCAL) {
      String email = "host".equals(role) ? "owner@example.test" : "native-guest@example.test";
      String payload =
          "{\"sub\":\""
              + email
              + "\",\"email\":\""
              + email
              + "\",\"email_verified\":true,\"iss\":\"https://accounts.google.com\",\"aud\":\"demo-aroha\"}";
      String jwt =
          "eyJhbGciOiJub25lIiwidHlwIjoiSldUIn0."
              + Base64.encodeToString(
                  payload.getBytes(StandardCharsets.UTF_8),
                  Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP)
              + ".";
      exchange(jwt);
      return;
    }
    GetSignInWithGoogleOption option =
        new GetSignInWithGoogleOption.Builder(BuildConfig.WEB_CLIENT).build();
    GetCredentialRequest request =
        new GetCredentialRequest.Builder().addCredentialOption(option).build();
    CredentialManager.create(this)
        .getCredentialAsync(
            this,
            request,
            cancellation,
            getMainExecutor(),
            new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
              public void onResult(GetCredentialResponse result) {
                try {
                  exchange(
                      GoogleIdTokenCredential.createFrom(result.getCredential().getData())
                          .getIdToken());
                } catch (Exception e) {
                  failure("GOOGLE_ACCOUNT_UNAVAILABLE");
                }
              }

              public void onError(GetCredentialException e) {
                failure(
                    e instanceof NoCredentialException
                        ? "NO_GOOGLE_ACCOUNT"
                        : "GOOGLE_SIGN_IN_UNAVAILABLE");
              }
            });
  }

  private void exchange(String token) {
    auth.signIn(token)
        .addOnCompleteListener(
            getMainExecutor(),
            t -> {
              if (disposed) return;
              if (t.isSuccessful()) {
                generation++;
                monitoring.identify(auth.getCurrentUser());
                monitoring.business("sign_in", "success", null, null, 0);
                signedIn();
              } else {
                monitoring.business("sign_in", "rejected", null, null, 0);
                failure("FIREBASE_SIGN_IN_FAILED");
              }
            });
  }
}
