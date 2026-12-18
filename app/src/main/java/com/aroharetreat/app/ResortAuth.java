package com.aroharetreat.app;

import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.security.keystore.*;
import android.util.Base64;
import com.google.android.gms.tasks.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

/**
 * Native Credential Manager supplies the Google credential. Firebase issues the resort session.
 * Only the encrypted refresh credential is persisted. All crypto and HTTP run on one worker.
 */
final class ResortAuth {
  private static final String KEY = "aroha.firebase.v1";
  private static ResortAuth shared;

  static synchronized ResortAuth get(Context c) {
    if (shared == null) shared = new ResortAuth(c.getApplicationContext());
    return shared;
  }

  private final android.app.Application context;
  private final SharedPreferences store;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private volatile User current;
  private volatile boolean restored;

  private ResortAuth(Context c) {
    context = (android.app.Application) c;
    store = c.getSharedPreferences("native_auth", Context.MODE_PRIVATE);
  }

  User getCurrentUser() {
    return current;
  }

  boolean needsRestore() {
    return current == null && !restored && store.contains("session");
  }

  final class User {
    final String uid, email;
    final boolean verified;
    private String refresh, token;
    private long expires;

    User(String uid, String email, boolean verified, String refresh) {
      this.uid = uid;
      this.email = email;
      this.verified = verified;
      this.refresh = refresh;
    }

    String getUid() {
      return uid;
    }

    String getEmail() {
      return email;
    }

    boolean isEmailVerified() {
      return verified;
    }

    Task<String> getIdToken() {
      return Tasks.call(
          worker,
          () -> {
            if (current != this) throw new IOException();
            if (token == null || System.currentTimeMillis() + 120000 >= expires) {
              JSONObject reply =
                  post(
                      "securetoken.googleapis.com/v1/token",
                      "application/x-www-form-urlencoded",
                      "grant_type=refresh_token&refresh_token=" + Uri.encode(refresh));
              if (!uid.equals(reply.getString("user_id"))) throw new IOException();
              token = reply.getString("id_token");
              expires = System.currentTimeMillis() + reply.getLong("expires_in") * 1000;
              String rotated = reply.optString("refresh_token", refresh);
              if (!rotated.equals(refresh) && current == this) {
                refresh = rotated;
                save(this);
              }
            }
            if (current != this) throw new IOException();
            return token;
          });
    }
  }

  Task<User> signIn(String googleId) {
    return Tasks.call(
        worker,
        () -> {
          JSONObject body =
              new JSONObject()
                  .put("requestUri", "http://localhost")
                  .put("returnSecureToken", true)
                  .put("postBody", "id_token=" + Uri.encode(googleId) + "&providerId=google.com");
          JSONObject reply =
              post(
                  "identitytoolkit.googleapis.com/v1/accounts:signInWithIdp",
                  "application/json",
                  body.toString());
          if (reply.optBoolean("needConfirmation") || reply.has("mfaPendingCredential"))
            throw new IOException();
          User user =
              new User(
                  reply.getString("localId"),
                  reply.getString("email"),
                  reply.optBoolean("emailVerified"),
                  reply.getString("refreshToken"));
          user.token = reply.getString("idToken");
          user.expires = System.currentTimeMillis() + reply.getLong("expiresIn") * 1000;
          save(user);
          current = user;
          return user;
        });
  }

  void signOut() {
    current = null;
    restored = true;
    store.edit().remove("session").apply();
    worker.execute(() -> store.edit().remove("session").commit());
  }

  Task<User> restore() {
    return Tasks.call(
        worker,
        () -> {
          if (current != null) return current;
          try {
            String data = store.getString("session", null);
            if (data == null) return null;
            byte[] bytes = Base64.decode(data, Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, bytes, 0, 12));
            JSONObject o =
                new JSONObject(
                    new String(
                        cipher.doFinal(bytes, 12, bytes.length - 12), StandardCharsets.UTF_8));
            current =
                new User(
                    o.getString("uid"),
                    o.getString("email"),
                    o.optBoolean("verified"),
                    o.getString("refresh"));
            return current;
          } finally {
            restored = true;
          }
        });
  }

  private SecretKey key() throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (ks.containsAlias(KEY)) return (SecretKey) ks.getKey(KEY, null);
    KeyGenerator gen = KeyGenerator.getInstance("AES", "AndroidKeyStore");
    gen.init(
        new KeyGenParameterSpec.Builder(
                KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build());
    return gen.generateKey();
  }

  private void save(User user) throws Exception {
    JSONObject o =
        new JSONObject()
            .put("uid", user.uid)
            .put("email", user.email)
            .put("verified", user.verified)
            .put("refresh", user.refresh);
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE, key());
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    bytes.write(cipher.getIV());
    bytes.write(cipher.doFinal(o.toString().getBytes(StandardCharsets.UTF_8)));
    if (!store
        .edit()
        .putString("session", Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP))
        .commit()) throw new IOException();
  }

  private JSONObject post(String path, String type, String payload) throws Exception {
    String base = BuildConfig.LOCAL ? "http://127.0.0.1:9099/" : "https://";
    String apiKey =
        BuildConfig.LOCAL ? "demo-api-key" : context.getString(R.string.firebase_api_key);
    HttpURLConnection conn =
        (HttpURLConnection) new URL(base + path + "?key=" + Uri.encode(apiKey)).openConnection();
    try {
      conn.setInstanceFollowRedirects(false);
      conn.setUseCaches(false);
      conn.setReadTimeout(15000);
      conn.setConnectTimeout(10000);
      conn.setRequestMethod("POST");
      conn.setDoOutput(true);
      conn.setRequestProperty("Content-Type", type);
      if (!BuildConfig.LOCAL) {
        String pkg = context.getPackageName();
        byte[] cert =
            context
                .getPackageManager()
                .getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo
                .getApkContentsSigners()[0]
                .toByteArray();
        StringBuilder hex = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-1").digest(cert))
          hex.append(String.format(Locale.ROOT, "%02X", b & 255));
        conn.setRequestProperty("X-Android-Package", pkg);
        conn.setRequestProperty("X-Android-Cert", hex.toString());
      }
      try (OutputStream out = conn.getOutputStream()) {
        out.write(payload.getBytes(StandardCharsets.UTF_8));
      }
      if (conn.getResponseCode() != 200) throw new IOException("Sign-in request unsuccessful");
      try (InputStream in = conn.getInputStream();
          ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
          if (bytes.size() + n > 262144) throw new IOException();
          bytes.write(buf, 0, n);
        }
        return new JSONObject(bytes.toString("UTF-8"));
      }
    } finally {
      conn.disconnect();
    }
  }
}
