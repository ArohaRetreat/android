package com.aroharetreat.app;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.*;
import com.google.android.gms.tasks.Tasks;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.*;

/** Periodic fallback for the website API, which has no mobile push endpoint. */
public final class BookingUpdates extends JobService {
  private static final int JOB = 1707;

  private static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences("booking_updates", MODE_PRIVATE);
  }

  static void disable(Context c) {
    prefs(c).edit().clear().apply();
    c.getSystemService(JobScheduler.class).cancel(JOB);
    c.getSystemService(NotificationManager.class).cancelAll();
  }

  static String snapshot(JSONArray list, boolean host) throws JSONException {
    TreeMap<String, String> entries = new TreeMap<>();
    for (int i = 0; i < list.length(); i++) {
      JSONObject b = list.getJSONObject(i);
      if (host && !"pending_approval".equals(b.optString("status")) && b.isNull("changeRequest"))
        continue;
      entries.put(b.getString("id"), b.getString("status") + "-" + b.optInt("version"));
    }
    return entries.toString();
  }

  static void watch(Context c, String uid, boolean host, JSONArray rows) throws JSONException {
    prefs(c)
        .edit()
        .putString("uid", uid)
        .putBoolean("host", host)
        .putString("last", snapshot(rows, host))
        .apply();
    JobScheduler scheduler = c.getSystemService(JobScheduler.class);
    if (scheduler.getPendingJob(JOB) == null)
      scheduler.schedule(
          new JobInfo.Builder(JOB, new ComponentName(c, BookingUpdates.class))
              .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
              .setPeriodic(15 * 60 * 1000L)
              .setPersisted(true)
              .build());
  }

  static void notifyUser(Context c) {
    NotificationManager nm = c.getSystemService(NotificationManager.class);
    if (!nm.areNotificationsEnabled()) return;
    PendingIntent open =
        PendingIntent.getActivity(
            c,
            0,
            new Intent(c, MainActivity.class).putExtra("alerts", true),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    nm.notify(
        7,
        new Notification.Builder(c, "bookings")
            .setSmallIcon(R.drawable.aroha_notification)
            .setContentTitle("Aroha Retreat")
            .setContentText("Open your booking updates")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build());
  }

  private volatile Thread worker;

  @Override
  public boolean onStartJob(JobParameters params) {
    worker =
        new Thread(
            () -> {
              try {
                ResortAuth.User u =
                    Tasks.await(ResortAuth.get(this).restore(), 10, TimeUnit.SECONDS);
                SharedPreferences p = prefs(this);
                if (u == null || !u.getUid().equals(p.getString("uid", ""))) return;
                boolean host = p.getBoolean("host", false);
                String old = p.getString("last", "");
                String token = Tasks.await(u.getIdToken(), 30, TimeUnit.SECONDS);
                JSONObject request =
                    new JSONObject()
                        .put("journey", UUID.randomUUID().toString())
                        .put("path", host ? "booking/state?admin=1" : "booking/state");
                JSONObject state = NativeSession.request(request, token);
                if (!u.getUid().equals(state.getJSONObject("actor").getString("id"))) return;
                String next = snapshot(state.getJSONArray("bookings"), host);
                if (!old.equals(next))
                  getMainExecutor()
                      .execute(
                          () -> {
                            if (u.getUid().equals(p.getString("uid", ""))
                                && host == p.getBoolean("host", false)
                                && old.equals(p.getString("last", ""))) {
                              p.edit().putString("last", next).apply();
                              notifyUser(this);
                            }
                          });
              } catch (Exception ignored) {
                /* A later periodic run will retry. */
              } finally {
                if (Thread.currentThread() == worker) jobFinished(params, false);
              }
            });
    worker.start();
    return true;
  }

  @Override
  public boolean onStopJob(JobParameters params) {
    Thread running = worker;
    worker = null;
    if (running != null) running.interrupt();
    return false;
  }
}
