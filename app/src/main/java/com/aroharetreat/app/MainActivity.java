package com.aroharetreat.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.util.Base64;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.json.*;

public final class MainActivity extends NativeViews {
  final ArohaChat chat = new ArohaChat(this);
  String previewVersion = "";
  String route = "welcome", uid = "", filter = "";
  JSONObject model, selected, quote, plan, customer;
  LocalDate focus = today();
  boolean entering, alerts, manual, started;
  long lastStop;
  final Deque<String> stack = new ArrayDeque<>();
  final Handler handler = new Handler(Looper.getMainLooper());
  int revision;
  // Cache only synchronous tab roots for this account and data revision.
  final Map<String, FrameLayout> tabs = new HashMap<>();

  private static final Set<String> CACHEABLE =
      Set.of("desk", "explore", "trips", "queue", "tools", "calendar", "profile");

  boolean idleTab() {
    return stack.isEmpty() && filter.isEmpty() && CACHEABLE.contains(route);
  }

  static final android.view.animation.Interpolator EASE =
      new android.view.animation.PathInterpolator(.20f, 0, .12f, 1);
  String visibleRoute = "";
  boolean reverse;
  int visitType;

  void showPage(FrameLayout page) {
    String previous = visibleRoute;
    boolean animate = !visibleRoute.equals(route);
    visibleRoute = route;
    ScrollView content = (ScrollView) page.getTag();
    body = (LinearLayout) content.getChildAt(0);
    for (int i = container.getChildCount() - 1; i >= 0; i--) {
      View old = container.getChildAt(i);
      if (old == page) continue;
      ScrollView outgoing = (ScrollView) old.getTag();
      outgoing.animate().cancel();
      if (tabs.containsValue(old)) {
        old.setVisibility(View.INVISIBLE);
        old.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
      } else container.removeViewAt(i);
    }
    if (page.getParent() == null) container.addView(page);
    page.setVisibility(View.VISIBLE);
    page.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);

    content.animate().cancel();
    content.setTranslationY(0);
    if (animate
        && !previous.isEmpty()
        && intro == null
        && android.animation.ValueAnimator.areAnimatorsEnabled()) {
      content.setTranslationY(dp(reverse ? -10 : 14));
      content.animate().translationY(0).setDuration(225).setInterpolator(EASE).start();
      if (page.getChildCount() > 1 && page.getChildAt(1) instanceof Dock dock)
        dock.slideFrom(previous);
    }
    reverse = false;
  }

  // Create a single safe root at a time after the current animation, never during a gesture.
  void prepareTab(String key, int stamp, int delay) {
    container.postDelayed(
        () -> {
          if (disposed
              || !started
              || screenId != stamp
              || working
              || model == null
              || !idleTab()
              || tabs.containsKey(key)) return;
          Looper.myQueue()
              .addIdleHandler(
                  () -> {
                    if (disposed
                        || !started
                        || screenId != stamp
                        || working
                        || model == null
                        || !idleTab()
                        || tabs.containsKey(key)) return false;
                    String active = route;
                    LinearLayout current = body;
                    try {
                      route = key;
                      FrameLayout tab = createPage();
                      int w = container.getWidth(), h = container.getHeight();
                      if (w > 0 && h > 0) {
                        tab.measure(
                            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                        tab.layout(0, 0, w, h);
                      }
                      tab.setVisibility(View.INVISIBLE);
                      tab.setImportantForAccessibility(
                          View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                      container.addView(tab);
                      tabs.put(key, tab);
                    } finally {
                      route = active;
                      body = current;
                    }
                    return false;
                  });
        },
        delay);
  }

  void prepareTabs() {
    if (!idleTab()) return;
    int delay = 285;
    for (String key :
        host ? new String[] {"queue", "tools", "calendar"} : new String[] {"trips", "profile"}) {
      if (!tabs.containsKey(key)) {
        prepareTab(key, screenId, delay);
        delay += 155;
      }
    }
  }

  final Runnable poll =
      new Runnable() {
        public void run() {
          if (started) {
            if (model != null && demo == null && !working) refresh(true, null);
            handler.postDelayed(this, 45000);
          }
        }
      };

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    if (Build.VERSION.SDK_INT >= 31)
      getSplashScreen()
          .setOnExitAnimationListener(
              splash -> {
                splash.animate().alpha(0f).setDuration(140).withEndAction(splash::remove).start();
              });
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    initViews();
    auth = ResortAuth.get(this);
    monitoring = new Monitoring(this, auth.getCurrentUser());
    getSystemService(NotificationManager.class)
        .createNotificationChannel(
            new NotificationChannel(
                "bookings", "Booking updates", NotificationManager.IMPORTANCE_DEFAULT));
    getOnBackPressedDispatcher()
        .addCallback(
            this,
            new androidx.activity.OnBackPressedCallback(true) {
              @Override
              public void handleOnBackPressed() {
                if (intro != null) dismissIntro();
                else if (!working) back();
              }
            });
    alerts = getIntent().getBooleanExtra("alerts", false);
    if (auth.needsRestore()) {
      entering = true;
      busy(true);
      root("loading");
      auth.restore()
          .addOnCompleteListener(
              getMainExecutor(),
              t -> {
                if (disposed) return;
                busy(false);
                entering = false;
                if (t.isSuccessful() && t.getResult() != null) {
                  monitoring.identify(t.getResult());
                  enter(prefs.getBoolean("host", false));
                } else root("welcome");
              });
    } else if (auth.getCurrentUser() != null) enter(prefs.getBoolean("host", false));
    else render();
    if (state == null && !getIntent().getBooleanExtra("alerts", false)) arrival();
    root.postDelayed(
        () -> {
          if (disposed) return;
          loadPhoto("cottage", null);
          loadPhoto("grove", null);
          loadPhoto("blueCottage", null);
        },
        350);
  }

  @Override
  protected void onStart() {
    super.onStart();
    started = true;
    if (lastStop > 0
        && SystemClock.elapsedRealtime() - lastStop > 15000
        && demo == null
        && model != null
        && !working) refresh(true, null);
    handler.postDelayed(poll, 45000);
  }

  @Override
  protected void onStop() {
    started = false;
    lastStop = SystemClock.elapsedRealtime();
    handler.removeCallbacks(poll);
    super.onStop();
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    if (intent.getBooleanExtra("alerts", false)) {
      chat.detach();
      dismissIntro();
      if (model != null && !working) refresh(false, () -> go("alerts"));
      else alerts = true;
    }
  }

  String home() {
    return host ? "desk" : "explore";
  }

  String role() {
    return model == null ? "anonymous" : host ? "host" : "guest";
  }

  void signedIn() {
    enter(host);
  }

  void clear() {
    chat.detach();
    generation++;
    revision++;
    tabs.clear();
    busy(false);
    entering = false;
    uid = "";
    stack.clear();
    model = selected = quote = plan = customer = null;
    visibleRoute = "";
    filter = "";
    focus = today();
    plannedArrival = plannedDeparture = null;
    plannedAdults = 2;
    visitType = 0;
    manual = false;
    preview = null;
    pick = null;
    synchronized (pending) {
      pending.clear();
    }
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] names, int[] results) {
    super.onRequestPermissionsResult(code, names, results);
    if (code == 2
        && (results.length == 0
            || results[0] != android.content.pm.PackageManager.PERMISSION_GRANTED)) {
      prefs.edit().putBoolean("alerts_" + uid, false).apply();
      BookingUpdates.disable(this);
      render();
    }
  }

  void logout() {
    chat.reset();
    if (demo == null) {
      BookingUpdates.disable(this);
      monitoring.logout();
      auth.signOut();
      prefs.edit().remove("host").apply();
    }
    clear();
    host = false;
    demo = null;
    alerts = false;
    root("welcome");
  }

  void forbidden() {
    chat.reset();
    clear();
    host = false;
    root("welcome");
    toast("Host access is unavailable. Open the guest workspace instead.");
  }

  void failure(String code) {
    busy(false);
    if (chat.open())
      chat.answer("I couldn’t verify the result. Check Bookings before repeating a change.");
    if (entering) {
      chat.reset();
      clear();
      root("welcome");
    }
    toast(
        switch (code) {
          case "CONNECTION_FAILED" -> "Connection lost. Refresh before repeating a change.";
          case "REQUEST_LIMIT" -> "You have three active reservations. Manage them in Bookings.";
          case "INVALID_CONTACT" ->
              "Enter your full name and a phone number beginning with + and the country code.";
          case "SIGN_IN_AGAIN" -> "Please sign in again.";
          default -> code.replace('_', ' ').toLowerCase(Locale.ENGLISH);
        });
  }

  void enter(boolean staff) {
    clear();
    host = staff;
    entering = true;
    uid = demo != null ? "demo" : auth.getCurrentUser().getUid();
    if (demo == null) root("loading");
    Result ready =
        ignored ->
            refresh(
                false,
                () -> {
                  entering = false;
                  if (demo == null) prefs.edit().putBoolean("host", host).apply();
                  root(alerts ? "alerts" : home());
                  alerts = false;
                  if (chat.reopen) {
                    chat.reopen = false;
                    chat.show();
                  }
                });
    if (demo != null) ready.accept(obj());
    else if (host) api("session", obj(), ready);
    else platform("claimMyCustomer", obj(), ready);
  }

  boolean watching() {
    return demo == null ? prefs.getBoolean("alerts_" + uid, false) : demo.alerts;
  }

  void watch() {
    if (demo != null || !watching()) return;
    try {
      BookingUpdates.watch(this, uid, host, array(model, "bookings"));
    } catch (Exception e) {
      toast("Unable to schedule notifications.");
    }
  }

  void refresh(boolean quiet, Runnable next) {
    int stamp = ++revision;
    fetch(
        "booking/state" + (host ? "?admin=1&start=" + focus : ""),
        null,
        value -> {
          if (stamp != revision) return;
          JSONObject actor = child(value, "actor");
          if (!uid.equals(id(actor))
              || !(host ? "host" : "guest").equals(actor.optString("role"))) {
            forbidden();
            return;
          }
          boolean changed = false;
          if (model != null)
            try {
              changed =
                  !BookingUpdates.snapshot(array(model, "bookings"), host)
                      .equals(BookingUpdates.snapshot(array(value, "bookings"), host));
            } catch (Exception ignored) {
            }
          if (quiet && working) return;
          model = value;
          tabs.clear();
          watch();
          if (quiet && changed && watching()) BookingUpdates.notifyUser(this);
          if (next != null) next.run();
          else if (!quiet
              || changed && Set.of("desk", "explore", "queue", "trips", "alerts").contains(route))
            render();
        },
        quiet);
  }

  void root(String name) {
    stack.clear();
    filter = "";
    route = name;
    render();
  }

  void go(String name) {
    if (!name.equals(route)) stack.push(route);
    route = name;
    render();
  }

  void back() {
    if (chat.open()) {
      chat.close();
      return;
    }
    monitoring.interaction("native", "back");
    reverse = true;
    if (!stack.isEmpty()) {
      route = stack.pop();
      render();
    } else if (model != null && !route.equals(home())) root(home());
    else moveTaskToBack(true);
  }

  void render() {
    View focused = getCurrentFocus();
    if (focused instanceof EditText)
      getSystemService(android.view.inputmethod.InputMethodManager.class)
          .hideSoftInputFromWindow(focused.getWindowToken(), 0);
    screenId++;
    reading(false);
    if (!route.equals("identity")) preview = null;
    monitoring.route(chat.open() ? "assistant" : route, role(), demo != null);
    if (idleTab() && tabs.containsKey(route)) {
      showPage(tabs.get(route));
      prepareTabs();
      return;
    }
    FrameLayout page = createPage();
    showPage(page);
    if (idleTab()) tabs.put(route, page);
    prepareTabs();
  }

  FrameLayout createPage() {
    FrameLayout page = new FrameLayout(this);
    LinearLayout main = column();
    page.addView(main);
    LinearLayout top = row();
    top.setPadding(dp(18), dp(5), dp(10), dp(5));

    add(main, top, 0);
    if (!stack.isEmpty())
      top.addView(icon(R.drawable.ic_arrow_left, "Back", "back", this::back), dp(48), dp(48));
    top.addView(logo(ink), dp(stack.isEmpty() ? 102 : 81), dp(35));
    share(top, new Space(this));
    if (model != null
        && (route.equals(home())
            || route.equals("queue")
            || route.equals("trips")
            || route.equals("calendar")
            || route.equals("alerts")))
      top.addView(
          icon(R.drawable.ic_refresh_cw, "Refresh", "refresh", () -> refresh(false, null)),
          dp(44),
          dp(48));
    if (model != null && !route.equals("alerts"))
      top.addView(
          icon(R.drawable.ic_bell, "Notifications", "alerts", () -> go("alerts")), dp(48), dp(48));
    if (!entering && !route.equals("account"))
      top.addView(
          icon(R.drawable.ic_settings_2, "Settings", "account", () -> go("account")),
          dp(48),
          dp(48));
    if (demo != null && model != null) {
      LinearLayout bar = add(main, row(), 0);
      pad(bar, 15, 0);
      bar.setBackgroundColor(tint);
      share(bar, strong("Demo · " + role(), 13, sub));
      TextView swap = strong(host ? "View as guest" : "View as host", 14, accent);
      pad(swap, 10, 8);
      action(swap, "swap", () -> enter(!host));
      bar.addView(swap);
      TextView exit = strong("Exit", 14, accent);
      pad(exit, 9, 8);
      action(exit, "exit_demo", this::logout);
      bar.addView(exit);
    }
    ScrollView scroll = new ScrollView(this);
    page.setTag(scroll);
    main.addView(scroll, new LinearLayout.LayoutParams(FULL, 0, 1));
    scroll.setClipToPadding(false);
    body = column();
    scroll.addView(body);
    body.setPadding(dp(20), 0, dp(20), dp(model == null ? 32 : 114));
    body.setFocusableInTouchMode(true);
    body.requestFocus();
    if (model != null) dock(page);
    switch (route) {
      case "welcome", "loading" -> welcome();
      case "account" -> settings();
      case "explore", "desk" -> overview();
      case "profile" -> profile();
      case "trips", "queue", "calendar", "alerts" -> bookings();
      case "plan" -> dates();
      case "review" -> review();
      case "detail" -> detail();
      case "payment" -> payment();
      case "change" -> change();
      case "loyalty" -> wallet();
      case "identity" -> identity();
      case "rooms", "block" -> inventory();
      case "tools" -> tools();
      case "guests" -> customers();
      case "feedback", "payments", "documents", "reservations" -> ledger();
    }
    return page;
  }

  // Move only the highlighted pill. Labels and icons remain crisp and stationary.
  final class Dock extends FrameLayout {
    final View pill;
    final LinearLayout labels;
    final List<String> keys;
    final int active;

    Dock(String[] routes, LinearLayout bar) {
      super(MainActivity.this);
      labels = bar;
      keys = Arrays.asList(routes);
      active = keys.indexOf(route);
      pill = new View(MainActivity.this);
      pill.setBackground(shape(tint, 18, false));
      pill.setVisibility(active < 0 ? INVISIBLE : VISIBLE);
      addView(pill, new LayoutParams(0, 0));
      addView(labels, new LayoutParams(FULL, WRAP));
    }

    int from = -1;

    void slideFrom(String previous) {
      pill.animate().cancel();
      pill.setTranslationX(0);
      from = keys.indexOf(previous);
      if (isLaidOut() && !isLayoutRequested()) position();
    }

    void position() {
      if (active < 0) return;
      View item = labels.getChildAt(active);
      pill.layout(item.getLeft(), item.getTop(), item.getRight(), item.getBottom());
      if (from >= 0 && from != active) {
        pill.setTranslationX(labels.getChildAt(from).getLeft() - item.getLeft());
        pill.animate().translationX(0).setDuration(270).setInterpolator(EASE).start();
      }
      from = -1;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
      super.onLayout(changed, l, t, r, b);
      position();
    }
  }

  void dock(FrameLayout page) {
    String[] keys =
        host
            ? new String[] {"desk", "queue", "assistant", "calendar", "tools"}
            : new String[] {"explore", "trips", "assistant", "loyalty", "profile"};
    String[] labels =
        host
            ? new String[] {"Today", "Bookings", "Ask AI", "Calendar", "Tools"}
            : new String[] {"Explore", "Bookings", "Ask AI", "Credits", "Profile"};
    int[] icons =
        host
            ? new int[] {
              R.drawable.ic_panels_top_left,
              R.drawable.ic_notebook_tabs,
              R.drawable.ic_ask,
              R.drawable.ic_calendar_days,
              R.drawable.ic_layout_grid
            }
            : new int[] {
              R.drawable.ic_compass,
              R.drawable.ic_tickets,
              R.drawable.ic_ask,
              R.drawable.ic_wallet_cards,
              R.drawable.ic_circle_user_round
            };
    LinearLayout bar = row();
    pad(bar, 6, 5);

    Dock surface = new Dock(keys, bar);
    surface.setBackground(shape((card & 0xffffff) | 0xf2000000, 24, true));

    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FULL, WRAP, Gravity.BOTTOM);
    lp.setMargins(dp(14), 0, dp(14), dp(12));
    page.addView(surface, lp);
    for (int i = 0; i < keys.length; i++) {
      String key = keys[i];
      boolean active = key.equals(route);
      TextView item =
          strong(
              labels[i],
              getResources().getConfiguration().screenWidthDp >= 390 ? 12 : 11,
              active ? accent : sub);
      item.setGravity(Gravity.CENTER);
      Drawable d = androidx.core.content.ContextCompat.getDrawable(this, icons[i]);
      d.setTint(active ? accent : sub);
      item.setCompoundDrawablesWithIntrinsicBounds(null, d, null, null);
      item.setCompoundDrawablePadding(dp(4));
      pad(item, 0, 8);

      if (i == 2) {
        item.setBackground(shape(color.main, 21, false));
        item.setTextColor(Color.WHITE);
        d.setTint(Color.WHITE);
        action(item, "assistant", chat::show);
        share(bar, item);
        continue;
      }
      item.setSelected(active);
      action(
          item,
          key,
          () -> {
            if (key.equals(route) && stack.isEmpty() && filter.isEmpty()) {
              ScrollView scroll = (ScrollView) body.getParent();
              if (scroll.getScrollY() != 0) scroll.smoothScrollTo(0, 0);
              return;
            }
            customer = null;
            root(key);
          });
      share(bar, item);
    }
  }

  void welcome() {
    hero(
        scene(),
        "Hrudhi Farms",
        "Kanakapura, Karnataka",
        Math.min(326, getResources().getConfiguration().screenHeightDp * 38 / 100));
    if (entering) {
      title("Welcome back");
      note("Finding your stays…");
      return;
    }
    title("A stay at Aroha");
    note("Reserve a cottage, prepare for arrival or open the host desk.");
    if (auth.getCurrentUser() != null) {
      primary("Open guest workspace", "guest", () -> enter(false));
      button("Sign out", "logout", this::logout);
      return;
    }
    primary(
        BuildConfig.LOCAL ? "Local guest" : "Continue with Google",
        "login",
        () -> {
          host = false;
          busy(true);
          login("guest");
        });
    if (BuildConfig.LOCAL)
      button(
          "Local host",
          "login_host",
          () -> {
            host = true;
            busy(true);
            login("host");
          });
    LinearLayout bar = add(body, row(), 12);
    for (boolean staff : new boolean[] {false, true})
      share(
          bar,
          btn(
              staff ? "Try host demo" : "Try guest demo",
              staff ? "demo_host" : "demo_guest",
              false,
              () -> {
                demo = new DemoStay();
                enter(staff);
              }));
    legal();
  }

  void legal() {
    LinearLayout bar = add(body, row(), 14);
    for (String url : new String[] {"privacy", "delete-account"}) {
      TextView v = text(url.equals("privacy") ? "Privacy policy" : "Delete account", 13, sub);
      v.setGravity(Gravity.CENTER);
      pad(v, 0, 12);
      action(
          v,
          "open_policy",
          () -> {
            try {
              startActivity(
                  new Intent(
                      Intent.ACTION_VIEW, Uri.parse("https://aroharetreat.com/" + url + ".html")));
            } catch (ActivityNotFoundException e) {
              toast("No browser installed.");
            }
          });
      share(bar, v);
    }
  }

  void settings() {
    title("Settings");
    if (model != null) {
      note(demo == null ? auth.getCurrentUser().getEmail() : "Fictional demo workspace");
      link(host ? "Switch to guest" : "Open Host Studio", "workspace", () -> enter(!host));
      link("Notifications", "alerts", () -> go("alerts"));
    }
    section("Appearance");
    LinearLayout bar = add(body, row(), 11);
    for (String mode : new String[] {"system", "light", "dark"})
      share(
          bar,
          btn(
              label(mode),
              "theme_" + mode,
              prefs.getString("theme", "system").equals(mode),
              () -> {
                prefs.edit().putString("theme", mode).apply();
                tabs.clear();
                palette();
                render();
              }));
    LinearLayout lineRow = add(body, row(), 21);
    share(lineRow, heading("Accent color", 21));
    lineRow.addView(strong("✓  " + color.name(), 15, accent));
    LinearLayout paletteRow = null;
    for (Accent candidate : Accent.values()) {
      if (candidate.ordinal() % 3 == 0) paletteRow = add(body, row(), 10);
      boolean activeColor = color == candidate;
      LinearLayout tile = column();
      tile.setGravity(Gravity.CENTER);
      pad(tile, 2, 12);
      tile.setBackground(shape(activeColor ? tint : card, 16, true));
      if (activeColor) ((GradientDrawable) tile.getBackground()).setStroke(dp(2), accent);
      TextView mark = strong(activeColor ? "✓" : "", 21, dark ? candidate.shade : Color.WHITE);
      mark.setBackground(shape(dark ? candidate.light : candidate.main, 22, false));
      mark.setGravity(Gravity.CENTER);
      tile.addView(mark, dp(41), dp(41));
      TextView label = add(tile, strong(candidate.name(), 14, activeColor ? accent : ink), 7);
      label.setGravity(Gravity.CENTER);
      tile.setSelected(activeColor);
      action(
          tile,
          "accent_" + candidate.name().toLowerCase(Locale.ROOT),
          () -> {
            if (candidate == color && prefs.contains("accent")) return;
            int y = ((ScrollView) body.getParent()).getScrollY();
            prefs.edit().putString("accent", candidate.name()).apply();
            tabs.clear();
            palette();
            render();
            ScrollView scroll = (ScrollView) body.getParent();
            scroll.post(() -> scroll.scrollTo(0, y));
          });
      share(paletteRow, tile);
    }
    note("Applies to guest, host and chat. Your launcher icon stays the same.");
    link("Replay welcome animation", "replay_intro", this::arrival);
    section("App icon");
    LauncherIcon launcher = new LauncherIcon(this);
    String[] names = {"auto", "midnight", "porcelain", "grove", "lagoon", "orchid", "clay"};
    int[] ids = {
      R.drawable.retreat,
      R.drawable.retreat_midnight,
      R.drawable.retreat_porcelain,
      R.drawable.retreat_grove,
      R.drawable.retreat_lagoon,
      R.drawable.retreat_orchid,
      R.drawable.retreat_clay
    };
    String active = launcher.current();
    for (int i = 0; i < names.length; i++) {
      if (i % 3 == 0) bar = add(body, row(), 10);
      String k = names[i];
      TextView tile =
          btn(
              label(k),
              "icon_" + k,
              k.equals(active),
              () -> {
                try {
                  launcher.select(k);
                  render();
                } catch (RuntimeException e) {
                  toast("Icon unavailable.");
                }
              });
      Drawable d = androidx.core.content.ContextCompat.getDrawable(this, ids[i]);
      d.setBounds(0, 0, dp(40), dp(40));
      tile.setCompoundDrawables(null, d, null, null);
      tile.setCompoundDrawablePadding(dp(6));
      share(bar, tile);
    }
    section("Privacy");
    note(
        "Google Analytics measures visits and booking activity. Dynatrace collects performance,"
            + " crashes and masked replay and uses your signed-in email as its user tag.");
    button(
        monitoring.enabled() ? "Disable monitoring" : "Enable monitoring",
        "monitor",
        () -> {
          monitoring.configure(!monitoring.enabled(), auth.getCurrentUser());
          render();
        });
    legal();
    if (model != null) button(demo == null ? "Sign out" : "Exit demo", "logout", this::logout);
  }

  static String label(String s) {
    return s.isEmpty()
        ? ""
        : s.substring(0, 1).toUpperCase(Locale.ENGLISH) + s.substring(1).replace('_', ' ');
  }

  static String money(long n) {
    return n < 0
        ? "On request"
        : "₹"
            + java.text.NumberFormat.getNumberInstance(new Locale("en", "IN"))
                .format(BigDecimal.valueOf(n, 2));
  }

  static long paise(TextView t) {
    try {
      return new BigDecimal(t.getText().toString().trim()).movePointRight(2).longValueExact();
    } catch (Exception e) {
      throw new IllegalArgumentException();
    }
  }

  static int number(TextView t) {
    return Integer.parseInt(t.getText().toString().trim());
  }

  boolean manager() {
    return "manager".equals(child(model, "actor").optString("bookingAccess"));
  }

  void sectionAction(String title, String label, String tag, Runnable run) {
    LinearLayout r = add(body, row(), 18);
    share(r, heading(title, 20));
    TextView t = strong(label, 13, accent);
    pad(t, 4, 14);
    action(t, tag, run);
    r.addView(t);
  }

  void visitSelector() {
    LinearLayout group = add(body, row(), 13);
    pad(group, 3, 3);
    group.setBackground(shape(card, 17, true));
    int[] types = {0, 2, 3};
    Runnable select =
        () -> {
          for (int i = 0; i < types.length; i++) {
            TextView t = (TextView) group.getChildAt(i);
            boolean active = types[i] == visitType;
            t.setSelected(active);
            t.setTextColor(active ? accent : sub);
            t.setBackground(active ? shape(tint, 14, false) : null);
            glyph(
                t,
                new int[] {R.drawable.ic_bed_double, R.drawable.ic_sun, R.drawable.ic_trees}[i],
                t.getCurrentTextColor());
          }
        };
    for (int i = 0; i < types.length; i++) {
      int value = types[i];
      TextView t = strong(new String[] {"Overnight", "Day visit", "Exclusive"}[i], 12, sub);
      t.setMinHeight(dp(43));
      t.setGravity(Gravity.CENTER);
      pad(t, 5, 5);
      action(
          t,
          "visit_type_" + value,
          () -> {
            visitType = value;
            select.run();
          });
      share(group, t);
    }
    select.run();
  }

  void overview() {
    List<JSONObject> all = rows(model, "bookings");
    String date = today().toString();
    if (host) {
      FrameLayout banner = add(body, new FrameLayout(this), 5);
      banner.getLayoutParams().height = dp(226);
      banner.setBackground(shape(dark ? 0xff211a3c : 0xffeaac9d, 22, false));
      banner.setClipToOutline(true);
      ImageView landscape = photo(dark ? "farmHostNight" : "farmHost");
      landscape.setScaleType(ImageView.ScaleType.FIT_XY);
      banner.addView(landscape);
      LinearLayout copy = column();
      pad(copy, 16, 15);
      int tone = dark ? Color.WHITE : 0xff32172a;
      add(
          copy,
          strong(
              today()
                  .format(
                      java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)),
              14,
              tone),
          0);
      add(copy, text("Front desk", 32, tone), 4);
      banner.addView(copy);
      TextView walk =
          btn(
              "Add walk-in",
              "walk_in",
              false,
              () -> {
                manual = true;
                go("plan");
              });
      walk.setBackground(shape(card, 20, false));
      walk.setTextSize(13);
      walk.setMinHeight(dp(44));
      pad(walk, 12, 10);
      FrameLayout.LayoutParams walkLP =
          new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.END | Gravity.BOTTOM);
      walkLP.setMargins(0, 0, dp(12), dp(12));
      banner.addView(walk, walkLP);
      int count = 0, arrive = 0, leave = 0;
      for (JSONObject b : all) {
        String state = b.optString("status");
        if (state.equals("pending_approval")) count++;
        if (state.equals("confirmed") && date.equals(b.optString("arrival"))) arrive++;
        if ((state.equals("checked_in") || state.equals("confirmed"))
            && date.equals(b.optString("departure"))) leave++;
      }
      LinearLayout summary = add(body, row(), 16);
      summary.setBackground(shape(color.shade, 18, false));
      summary.setClipToOutline(true);
      LinearLayout detail = column();
      pad(detail, 18, 17);
      add(
          detail,
          text(count + (count == 1 ? " pending request" : " pending requests"), 25, Color.WHITE),
          0);
      add(detail, strong("Review requests  →", 14, 0xffffebe6), 7);
      summary.addView(detail, new LinearLayout.LayoutParams(0, WRAP, 1.25f));
      TextView arrow = strong("→", 24, Color.WHITE);
      pad(arrow, 20, 0);
      summary.addView(arrow);
      action(
          summary,
          "pending",
          () -> {
            filter = "pending_approval";
            go("queue");
          });
      int staying = 0;
      for (JSONObject b : all) if (b.optString("status").equals("checked_in")) staying++;
      LinearLayout stats = row();
      LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(FULL, WRAP);
      slp.topMargin = dp(12);
      body.addView(stats, body.indexOfChild(summary), slp);
      stats.setBackground(shape(card, 18, true));
      pad(stats, 6, 13);
      int index = 0;
      for (String lbl : new String[] {"Arrivals", "Departures", "In house"}) {
        LinearLayout col = column();
        share(stats, col);
        add(col, strong(String.valueOf(new int[] {arrive, leave, staying}[index++]), 23, ink), 0)
            .setGravity(Gravity.CENTER);
        add(col, text(lbl, 13, sub), 3).setGravity(Gravity.CENTER);
      }
      sectionAction(
          "Today’s movements",
          "Calendar",
          "calendar",
          () -> {
            if (!focus.equals(today())) {
              focus = today();
              refresh(false, () -> root("calendar"));
            } else root("calendar");
          });
      for (JSONObject b : all) {
        String state = b.optString("status");
        boolean arrival = state.equals("confirmed") && date.equals(b.optString("arrival"));
        boolean departure =
            (state.equals("confirmed") || state.equals("checked_in"))
                && date.equals(b.optString("departure"));
        if (!arrival && !departure) continue;
        LinearLayout lineRow = add(body, row(), 4);
        pad(lineRow, 0, 10);
        TextView icon = strong(arrival ? "↘" : "↗", 17, accent);
        icon.setBackground(shape(tint, 10, false));
        pad(icon, 10, 8);
        lineRow.addView(icon);
        LinearLayout name = column();
        share(lineRow, name);
        add(name, strong(b.optString("guestName", "Guest"), 15, ink), 0);
        add(name, text(b.optString("reference"), 13, sub), 4);
        lineRow.addView(
            text(arrival && departure ? "Day visit" : arrival ? "Arrival" : "Departure", 13, sub));
        action(lineRow, "booking_detail", () -> open(id(b)));
        View divider = add(body, new View(this), 3);
        divider.setBackgroundColor(line);
        divider.getLayoutParams().height = dp(1);
      }
      if (arrive + leave == 0) note("No arrivals or departures today.");
      if (count > 0) {
        section("Needs a decision");
        int n = 0;
        for (JSONObject b : all)
          if (b.optString("status").equals("pending_approval")) {
            bookingCard(b);
            if (++n == 3) break;
          }
      }
      link("Room readiness", "rooms", () -> go("rooms"));
      link(
          "All bookings",
          "bookings",
          () -> {
            filter = "";
            go("queue");
          });
    } else {
      hero(
          "hero",
          "Hrudhi Farms",
          "Kanakapura, Karnataka",
          Math.min(244, getResources().getConfiguration().screenHeightDp * 29 / 100));
      visitSelector();
      LinearLayout options = add(body, row(), 12);
      options.setBackground(shape(card, 18, true));
      pad(options, 15, 14);
      LinearLayout range = column();
      share(options, range);
      TextView rangeLabel = add(range, text("Dates", 14, sub), 0);
      glyph(rangeLabel, R.drawable.ic_calendar_days, sub);
      add(range, strong(shortDay(arrivalDate()) + " – " + shortDay(departureDate()), 15, ink), 6);
      LinearLayout guests = column();
      add(guests, text("Guests", 14, sub), 0);
      add(guests, strong(plannedAdults + (plannedAdults == 1 ? " adult" : " adults"), 15, ink), 6);
      options.addView(guests, dp(98), WRAP);
      action(
          options,
          "choose_dates",
          () -> {
            manual = false;
            go("plan");
          });
      TextView dates =
          btn(
              "Choose dates",
              "plan",
              true,
              () -> {
                manual = false;
                go("plan");
              });
      dates.setGravity(Gravity.CENTER_VERTICAL);
      pad(dates, 17, 14);
      Drawable arrow = getDrawable(R.drawable.ic_arrow_right).mutate();
      arrow.setTint(onAccent);
      dates.setCompoundDrawablesWithIntrinsicBounds(null, null, arrow, null);
      add(body, dates, 10);
      sectionAction(
          "Your next visit",
          "All bookings  ↗",
          "bookings",
          () -> {
            filter = "";
            go("trips");
          });
      JSONObject upcoming = null;
      for (JSONObject b : all) {
        if (!Set.of("confirmed", "checked_in", "pending_approval").contains(b.optString("status"))
            || b.optString("departure").compareTo(date) < 0) continue;
        if (upcoming == null || b.optString("arrival").compareTo(upcoming.optString("arrival")) < 0)
          upcoming = b;
      }
      if (upcoming != null) bookingCard(upcoming);
      else note("Your next reservation will appear here.");
      link("Quick check-in", "identity", () -> go("identity"));
    }
  }

  void bookingCard(JSONObject b) {
    LinearLayout box = add(body, row(), 9);
    pad(box, 12, 13);
    box.setBackground(shape(card, 17, true));
    if (!host) {
      ImageView img = photo("grove");
      img.setBackground(shape(tint, 12, false));
      img.setClipToOutline(true);
      box.addView(img, dp(60), dp(80));
    }
    LinearLayout copy = column();
    share(box, copy);
    pad(copy, 5, 0);
    TextView badge =
        strong(label(b.optString("status")) + "   ·   " + b.optString("reference"), 12, accent);
    badge.setBackground(shape(tint, 10, false));
    pad(badge, 8, 4);
    copy.addView(badge, new LinearLayout.LayoutParams(WRAP, WRAP));
    if (host) add(copy, strong(b.optString("guestName", "Guest"), 16, ink), 8);
    add(
        copy,
        strong(day(b.optString("arrival")) + "  →  " + day(b.optString("departure")), 14, ink),
        8);
    add(
        copy,
        text(b.optInt("guests") + " guests   ·   " + money(b.optLong("total", -1)), 13, sub),
        5);
    if (!b.isNull("changeRequest")) add(copy, strong("Change requested", 13, accent), 8);
    box.addView(text("›", 20, sub));
    action(box, "booking_detail", () -> open(id(b)));
  }

  void open(String key) {
    booking(
        "reservation-detail",
        obj("id", key),
        b -> {
          selected = b;
          go("detail");
        });
  }

  void bookings() {
    boolean calendar = route.equals("calendar"), notifications = route.equals("alerts");
    title(
        calendar
            ? "Calendar"
            : notifications ? "Notifications" : host ? "Bookings" : "My bookings");
    if (notifications) {
      button(
          watching() ? "Turn off alerts" : "Enable booking alerts",
          "notify",
          () -> {
            if (demo != null) demo.alerts = !demo.alerts;
            else {
              boolean enable = !watching();
              prefs.edit().putBoolean("alerts_" + uid, enable).apply();
              if (enable) {
                if (Build.VERSION.SDK_INT >= 33)
                  requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 2);
                watch();
              } else BookingUpdates.disable(this);
            }
            render();
          });
      note("Recent booking activity");
    } else if (calendar) {
      CalendarView c =
          add(
              body,
              new CalendarView(
                  new android.view.ContextThemeWrapper(
                      this,
                      dark
                          ? android.R.style.Theme_Material
                          : android.R.style.Theme_Material_Light)),
              8);
      c.setDate(focus.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
      c.setOnDateChangeListener(
          (v, y, m, d) -> {
            if (!route.equals("calendar") || !c.isShown() || working) return;
            focus = LocalDate.of(y, m + 1, d);
            refresh(false, null);
          });
      section(day(focus.toString()));
    } else {
      LinearLayout bar = add(body, row(), 12);
      for (String s : new String[] {"", "pending_approval", "confirmed"})
        share(
            bar,
            btn(
                s.isEmpty() ? "All" : s.startsWith("pending") ? "Pending" : "Confirmed",
                "filter",
                filter.equals(s),
                () -> {
                  filter = s;
                  render();
                }));
    }
    int n = 0;
    for (JSONObject b : rows(model, "bookings")) {
      if (calendar
          && (focus.toString().compareTo(b.optString("arrival")) < 0
              || focus.toString().compareTo(b.optString("departure")) > 0)) continue;
      if (!calendar && !notifications && !filter.isEmpty() && !filter.equals(b.optString("status")))
        continue;
      if (notifications) {
        String key = "seen_" + uid + "_" + id(b);
        if (demo == null ? prefs.getInt(key, -1) != b.optInt("version") : !demo.read)
          eyebrow("New update");
      }
      bookingCard(b);
      n++;
    }
    if (notifications && n > 0)
      button(
          "Mark all read",
          "mark_read",
          () -> {
            SharedPreferences.Editor edit = prefs.edit();
            for (JSONObject b : rows(model, "bookings"))
              edit.putInt("seen_" + uid + "_" + id(b), b.optInt("version"));
            if (demo == null) edit.apply();
            else demo.read = true;
            render();
          });
    if (n == 0) note("No bookings here yet.");
    if (!model.isNull("nextCursor"))
      button(
          "Load more",
          "more",
          () ->
              api(
                  "booking/state?"
                      + (host ? "admin=1&" : "")
                      + "cursor="
                      + Uri.encode(model.optString("nextCursor")),
                  null,
                  p -> {
                    for (JSONObject b : rows(p, "bookings")) array(model, "bookings").put(b);
                    merge(model, obj("nextCursor", p.opt("nextCursor")));
                    tabs.clear();
                    render();
                  }));
  }

  static final int NUM = InputType.TYPE_CLASS_NUMBER,
      PRICE = NUM | InputType.TYPE_NUMBER_FLAG_DECIMAL;
  LocalDate plannedArrival, plannedDeparture;
  int plannedAdults = 2;

  LocalDate arrivalDate() {
    return plannedArrival == null || plannedArrival.isBefore(today())
        ? today().plusDays(3)
        : plannedArrival;
  }

  LocalDate departureDate() {
    return plannedDeparture == null || !plannedDeparture.isAfter(arrivalDate())
        ? arrivalDate().plusDays(1)
        : plannedDeparture;
  }

  String shortDay(LocalDate d) {
    return d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH));
  }

  void dates() {
    title(manual ? "Add walk-in" : "Dates & guests");
    TextView kind =
        choice(
            "Visit type",
            new String[] {"Private rooms", "Individual stay", "Day visit", "Exclusive retreat"});
    if (!manual && visitType != 0) {
      kind.setTag(visitType);
      kind.setText((visitType == 2 ? "Day visit" : "Exclusive retreat") + "  ▾");
    }
    TextView start = date("Arrival", manual ? today() : arrivalDate()),
        end = date("Departure", manual ? today().plusDays(1) : departureDate());
    EditText adults = field("Adults", manual ? "2" : String.valueOf(plannedAdults), NUM),
        ages = field("Child ages under 10, separated by commas", "");
    note("Day visits use the arrival date only.");
    EditText promo = field("Invitation code (optional)", ""),
        credits = field("Credits to use on overnight stays", "0", NUM);
    EditText name = manual ? field("Guest name", "") : null,
        email = manual ? field("Guest email", "") : null,
        phone = manual ? field("Guest phone", "", 3) : null;
    Map<String, CheckBox> rooms = new LinkedHashMap<>();
    if (manual) {
      section("Private rooms");
      for (JSONObject u : rows(model, "units"))
        if (u.optBoolean("active")) rooms.put(id(u), check(u.optString("name"), false));
    }
    primary(
        "See visit options",
        "check_price",
        () -> {
          String type = new String[] {"private", "individual", "day", "event"}[(int) kind.getTag()];
          LocalDate a = (LocalDate) start.getTag(),
              d = type.equals("day") ? a.plusDays(1) : (LocalDate) end.getTag();
          if (a.isBefore(today()) || !d.isAfter(a)) {
            toast("Check your arrival and departure dates.");
            return;
          }
          JSONArray children = new JSONArray();
          if (!val(ages).isEmpty())
            for (String v : val(ages).split(",", -1)) {
              if (!v.trim().matches("[0-9]")) {
                toast("Enter ages from 0 to 9.");
                return;
              }
              children.put(Integer.parseInt(v.trim()));
            }
          int n = number(adults);
          if (n < 1 || n > 100) {
            toast("Choose 1 to 100 adults.");
            return;
          }
          if (!manual) {
            plannedArrival = a;
            plannedDeparture = d;
            plannedAdults = n;
            tabs.remove("explore");
          }
          boolean overnight = type.equals("individual") || type.equals("private");
          JSONArray units = new JSONArray();
          plan =
              obj(
                  "kind",
                  type,
                  "arrival",
                  a.toString(),
                  "departure",
                  d.toString(),
                  "adults",
                  n,
                  "childrenAges",
                  children,
                  "units",
                  units);
          JSONObject offers =
              obj(
                  "promo",
                  val(promo),
                  "redeemCredits",
                  overnight && !val(credits).isEmpty() ? number(credits) : 0);
          Result review =
              q -> {
                quote = q;
                go("review");
              };
          if (manual) {
            if (type.equals("private"))
              rooms.forEach(
                  (k, v) -> {
                    if (v.isChecked()) units.put(k);
                  });
            merge(plan, offers);
            merge(
                plan,
                obj("customer", obj("name", val(name), "phone", val(phone), "email", val(email))));
            platform("quoteManualBooking", plan, review);
          } else {
            merge(plan, obj("guests", n + children.length()));
            booking(
                "availability",
                plan,
                availability -> {
                  if (type.equals("private")) {
                    JSONArray fit =
                        RoomChoice.best(
                            rows(availability, "units"),
                            n,
                            children.length(),
                            child(child(model, "settings"), "products").optLong("extraChildRate"));
                    if (fit.length() == 0) {
                      toast("No private rooms fit this party on these dates.");
                      return;
                    }
                    merge(plan, obj("units", fit));
                  } else if (!availability.optBoolean("available")) {
                    toast("No availability on these dates.");
                    return;
                  }
                  booking("quote", merge(plan, offers), review);
                });
          }
        });
  }

  void review() {
    title("Review your visit");
    info("Arrival", day(plan.optString("arrival")));
    info("Departure", day(plan.optString("departure")));
    info("Guests", "" + (plan.optInt("adults") + array(plan, "childrenAges").length()));
    JSONArray names = array(quote, "unitNames");
    for (int i = 0; i < names.length(); i++) info("Room", names.optString(i));
    section(money(quote.optLong(manual ? "totalPaise" : "total", -1)));
    if (manual) {
      note(
          child(plan, "customer").optString("name")
              + "  ·  "
              + child(plan, "customer").optString("email"));
      CheckBox agreed = check("The guest agreed to this booking and email.", false);
      primary(
          "Confirm walk-in",
          "create_walk_in",
          () -> {
            if (!agreed.isChecked()) {
              toast("Confirm guest consent first.");
              return;
            }
            platform("createManualBooking", obj("quoteId", id(quote)), this::created);
          });
    } else {
      JSONObject p = child(model, "profile");
      EditText name = field("Full name", p.optString("name")),
          phone = field("Phone with country code", p.optString("phone"), 3),
          note = field("Message for the host", "");
      primary(
          "Request stay",
          "request_stay",
          () -> {
            if (val(name).length() < 2
                || !val(phone).replaceAll("[ ()-]", "").matches("[+][1-9][0-9]{7,14}")) {
              toast("Enter a name and phone with country code, such as +91.");
              return;
            }
            booking(
                "create",
                obj(
                    "quoteId",
                    id(quote),
                    "contact",
                    obj("name", val(name), "phone", val(phone)),
                    "note",
                    val(note)),
                this::created);
          });
    }
  }

  void created(JSONObject b) {
    tabs.clear();
    selected = b;
    stack.clear();
    stack.push(home());
    route = "detail";
    render();
    refresh(true, null);
  }

  void updated() {
    String key = id(selected);
    refresh(
        false,
        () -> {
          for (JSONObject fresh : rows(model, "bookings"))
            if (key.equals(id(fresh))) {
              selected = fresh;
              go("detail");
              return;
            }
          open(key);
        });
  }

  void decision(String code, String caption, EditText price, boolean main) {
    JSONObject b = selected;
    Runnable submit =
        () -> {
          JSONObject input = merge(version(b), obj("action", code));
          String extra = "";
          if (price != null) {
            long amount = paise(price);
            if (amount < 10000) {
              toast("Enter at least ₹100.");
              return;
            }
            merge(input, obj("amount", amount));
            extra = " for " + money(amount);
          }
          if (code.equals("accept_event") || code.equals("withdraw_offer"))
            merge(input, obj("offerId", id(child(b, "currentOffer"))));
          boolean early =
              code.equals("complete") && System.currentTimeMillis() < b.optLong("endsAt");
          if (early) merge(input, obj("earlyCheckout", true));
          confirm(
              (early ? "Check out early" : caption)
                  + extra
                  + " · "
                  + b.optString("reference")
                  + "?",
              () -> booking("booking-action", input, r -> updated()));
        };
    if (main) primary(caption, code, submit);
    else button(caption, code, submit);
  }

  void detail() {
    JSONObject b = selected;
    String status = b.optString("status");
    hero("sceneDay", label(status), b.optString("reference"), 145);
    info("Arrival", day(b.optString("arrival")));
    info("Departure", day(b.optString("departure")));
    info("Guests", "" + b.optInt("guests"));
    info("Visit total", money(b.optLong("total", -1)));
    if (!b.optString("note").isBlank()) note(b.optString("note"));
    boolean offer = child(b, "currentOffer").optString("status").equals("pending");
    if (offer) info("Event price", money(child(b, "currentOffer").optLong("amount")));
    if (!b.isNull("changeRequest")) {
      JSONObject change = child(b, "changeRequest");
      note(
          "Requested dates · "
              + day(change.optString("arrival"))
              + " – "
              + day(change.optString("departure")));
      if (host) {
        decision("approve_change", "Approve date change", null, true);
        decision("decline_change", "Decline date change", null, false);
      }
    }
    if (host) {
      if (status.equals("pending_approval")) {
        if ("event".equals(b.optString("kind"))
            && b.optInt("pricingVersion") == 0
            && !b.optBoolean("quoteAccepted")) {
          decision(
              "offer_event", "Send event price", field("Event total in rupees", "", PRICE), true);
          if (offer) decision("withdraw_offer", "Withdraw offer", null, false);
        } else decision("approve", "Approve request", null, true);
        decision("decline", "Decline request", null, false);
      }
      if (status.equals("confirmed")) {
        decision("checkin", "Check in", null, true);
        decision("no_show", "Mark no-show", null, false);
      }
      if (status.equals("checked_in")) decision("complete", "Check out", null, true);
      link(
          "Booking contact",
          "contact",
          () ->
              booking(
                  "guest-contact",
                  obj("id", id(b)),
                  c -> {
                    LinearLayout box = panel();
                    add(
                        box,
                        text(
                            c.optString("name")
                                + "\n"
                                + c.optString("phone")
                                + "\n"
                                + c.optString("email"),
                            15,
                            ink),
                        0);
                  }));
      link("Record payment", "payment", () -> go("payment"));
    } else if (offer) decision("accept_event", "Accept event price", null, true);
    else if (status.equals("confirmed") && b.isNull("changeRequest"))
      link("Request new dates", "change", () -> go("change"));
    link(host ? "Guest ID review" : "Quick check-in", "identity", () -> go("identity"));
    if (Set.of("pending_approval", "confirmed").contains(status))
      decision("cancel", "Cancel booking", null, false);
    button("Refresh status", "refresh", () -> open(id(b)));
  }

  void change() {
    title("Change dates");
    TextView a = date("Arrival", LocalDate.parse(selected.optString("arrival"))),
        d = date("Departure", LocalDate.parse(selected.optString("departure")));
    primary(
        "Review new price",
        "change_quote",
        () -> {
          JSONObject b = selected;
          booking(
              "change-quote",
              merge(
                  version(b),
                  obj(
                      "arrival",
                      a.getTag().toString(),
                      "departure",
                      d.getTag().toString(),
                      "guests",
                      b.optInt("guests"),
                      "kind",
                      b.optString("kind"),
                      "adults",
                      b.optInt("adults"),
                      "childrenAges",
                      array(b, "childrenAges"))),
              q ->
                  confirm(
                      "Request new dates for " + money(q.optLong("total", -1)) + "?",
                      () ->
                          booking(
                              "change-request",
                              merge(version(b), obj("quoteId", id(q))),
                              r -> {
                                stack.pop();
                                updated();
                              })));
        });
  }

  void payment() {
    title("Record payment");
    platform(
        "getFinancialSummary",
        obj("id", id(selected)),
        f -> {
          info("Balance due", money(f.optLong("balanceDuePaise")));
          EditText amount = field("Amount in rupees", "", PRICE), ref = field("Reference", "");
          TextView method = choice("Method", new String[] {"Cash", "UPI", "Bank transfer"});
          primary(
              "Record verified payment",
              "record_payment",
              () -> {
                long n = paise(amount);
                if (n < 1) {
                  toast("Enter an amount.");
                  return;
                }
                JSONObject input =
                    obj(
                        "id",
                        id(selected),
                        "expectedVersion",
                        f.opt("version"),
                        "method",
                        new String[] {"cash", "upi", "bank"}[(int) method.getTag()],
                        "amountPaise",
                        n,
                        "receivedAt",
                        System.currentTimeMillis(),
                        "verified",
                        true);
                if (!val(ref).isEmpty()) merge(input, obj("reference", val(ref)));
                confirm(
                    "Have you verified receipt of " + money(n) + "?",
                    () ->
                        platform(
                            "recordPayment",
                            input,
                            r -> {
                              stack.pop();
                              updated();
                            }));
              });
        });
  }

  void profile() {
    title("Your profile");
    JSONObject p = child(model, "profile");
    EditText n = field("Full name", p.optString("name")),
        ph = field("Phone", p.optString("phone"), 3);
    primary(
        "Save changes",
        "save_profile",
        () ->
            booking(
                "profile",
                obj("name", val(n), "phone", val(ph), "expectedVersion", p.opt("version")),
                r -> refresh(false, null)));
    link("Quick check-in", "identity", () -> go("identity"));
    link("Invoices and receipts", "documents", () -> go("documents"));
    link("Settings and host access", "account", () -> go("account"));
  }

  void tools() {
    title("Studio tools");
    primary(
        "Add walk-in",
        "walk_in",
        () -> {
          manual = true;
          go("plan");
        });
    String[][] tools = {
      {"reservations", "Find a reservation"},
      {"guests", "Guests and loyalty"},
      {"rooms", "Room inventory"},
      {"block", "Availability blocks"},
      {"payments", "Payment ledger"},
      {"documents", "Booking documents"},
      {"feedback", "Private feedback"},
      {"account", "Account and appearance"}
    };
    for (String[] t : tools)
      if (!t[0].equals("feedback") || manager()) link(t[1], t[0], () -> go(t[0]));
  }

  void inventory() {
    List<JSONObject> rooms = rows(model, "units");
    if (route.equals("block")) {
      title("Availability blocks");
      if (!rooms.isEmpty()) {
        TextView unit =
            choice("Room", rooms.stream().map(u -> u.optString("name")).toArray(String[]::new));
        TextView start = date("From", focus), end = date("Until", focus.plusDays(1));
        EditText reason = field("Reason", "");
        primary(
            "Block dates",
            "block",
            () ->
                booking(
                    "block",
                    obj(
                        "unitId",
                        id(rooms.get((int) unit.getTag())),
                        "arrival",
                        start.getTag().toString(),
                        "departure",
                        end.getTag().toString(),
                        "reason",
                        val(reason)),
                    r -> refresh(false, null)));
      }
      for (JSONObject b : rows(model, "blocks")) {
        section(b.optString("reason"));
        note(day(b.optString("arrival")) + " – " + day(b.optString("departure")));
        button(
            "Release block",
            "unblock",
            () ->
                confirm(
                    "Release these dates?",
                    () -> booking("unblock", obj("id", id(b)), r -> refresh(false, null))));
      }
      return;
    }
    title("Room inventory");
    link("Block room dates", "block", () -> go("block"));
    for (JSONObject u : rooms) {
      section(u.optString("name"));
      boolean ready = u.optBoolean("ready", true);
      button(
          ready ? "Ready · Mark for cleaning" : "Cleaning · Mark ready",
          "readiness",
          () ->
              booking(
                  "readiness", merge(version(u), obj("ready", !ready)), r -> refresh(false, null)));
      if (manager()) {
        EditText capacity = field("Capacity", "" + u.optInt("capacity"), NUM),
            rate =
                field(
                    "Nightly rate in rupees",
                    u.isNull("rate")
                        ? ""
                        : BigDecimal.valueOf(u.optLong("rate"), 2).toPlainString(),
                    PRICE);
        CheckBox active = check("Available to book", u.optBoolean("active"));
        button(
            "Save room",
            "room_save",
            () -> {
              JSONObject input =
                  merge(
                      version(u),
                      obj(
                          "capacity",
                          number(capacity),
                          "rate",
                          val(rate).isEmpty() ? null : paise(rate),
                          "active",
                          active.isChecked()));
              confirm(
                  "Update " + u.optString("name") + "?",
                  () -> booking("unit", input, r -> refresh(false, null)));
            });
      }
    }
  }

  void customers() {
    title("Guests");
    TextView mode = choice("Find by", new String[] {"Name", "Email", "Phone", "Booking reference"});
    EditText search = field("Search", "");
    LinearLayout list = column();
    primary(
        "Find customer",
        "find_customer",
        () ->
            platform(
                "lookupCustomers",
                obj(
                    "mode",
                    new String[] {"name", "email", "phone", "reference"}[(int) mode.getTag()],
                    "search",
                    val(search),
                    "limit",
                    10),
                p -> {
                  list.removeAllViews();
                  if (array(p, "items").length() == 0)
                    add(list, text("No guests found.", 15, sub), 10);
                  for (JSONObject c : rows(p, "items"))
                    add(
                        list,
                        btn(
                            c.optString("name") + "  ·  " + c.optString("email"),
                            "customer",
                            false,
                            () -> {
                              customer = c;
                              go("loyalty");
                            }),
                        10);
                }));
    add(body, list, 10);
  }

  void wallet() {
    title(host ? customer.optString("name") : "Loyalty wallet");
    JSONObject params = host ? obj("id", id(customer)) : obj();
    String scope = host ? "Customer" : "My";
    platform(
        "get" + scope + "Loyalty",
        params,
        w -> {
          LinearLayout c = panel();
          c.setBackground(shape(color.shade, 19, false));
          pad(c, 21, 24);
          add(c, strong("AVAILABLE BALANCE", 12, 0xffffebe6), 0);
          add(c, text(w.optInt("creditsAvailable") + " credits", 29, Color.WHITE), 8);
          add(
              c,
              text(
                  w.optString("name") + "  ·  " + w.optInt("completedStays") + " completed stays",
                  14,
                  0xfffff7f4),
              6);
          info("Reserved", w.optInt("creditsReserved") + " credits");
          if (host && manager()) {
            EditText
                amount =
                    field("Credits to add or remove", "", NUM | InputType.TYPE_NUMBER_FLAG_SIGNED),
                reason = field("Reason", "");
            button(
                "Review adjustment",
                "adjust",
                () -> {
                  int n = number(amount);
                  String why = val(reason);
                  if (n == 0 || why.length() < 5) {
                    toast("Enter a change and reason.");
                    return;
                  }
                  confirm(
                      "Adjust by " + n + " credits for " + customer.optString("name") + "?",
                      () ->
                          platform(
                              "adjustCustomerCredits",
                              obj(
                                  "id",
                                  id(customer),
                                  "credits",
                                  n,
                                  "reason",
                                  why,
                                  "expectedVersion",
                                  w.opt("version")),
                              r -> render()));
                });
          }
          section("Credit activity");
          listPage(
              "list" + scope + "LoyaltyEntries",
              merge(obj("limit", 20), params),
              null,
              () -> {
                if (host) {
                  section("Customer bookings");
                  listPage(
                      "listCustomerReservations", obj("id", id(customer), "limit", 20), null, null);
                }
              });
        });
  }

  void ledger() {
    String op =
        switch (route) {
          case "documents" -> host ? "listStudioDocuments" : "listMyDocuments";
          case "feedback" -> "reviewPrivateFeedback";
          case "payments" -> "listPaymentLedger";
          default -> "listHostReservations";
        };
    title(
        switch (route) {
          case "documents" -> "Invoices and receipts";
          case "feedback" -> "Private feedback";
          case "payments" -> "Payment ledger";
          default -> "Reservations";
        });
    if (!route.equals("documents")) {
      EditText reference = field("Booking reference", "");
      button(
          "Search",
          "find_reservation",
          () -> {
            String value = val(reference);
            while (body.getChildCount() > 4) body.removeViewAt(4);
            JSONObject q = obj("limit", 25);
            if (!value.isEmpty()) merge(q, obj("reference", value));
            listPage(op, q, null, null);
          });
    }
    listPage(op, obj("limit", route.equals("documents") ? 12 : 25), null, null);
  }

  void listPage(String op, JSONObject params, View previous, Runnable after) {
    platform(
        op,
        params,
        p -> {
          if (previous != null) body.removeView(previous);
          if (array(p, "items").length() == 0) note("No records to show.");
          for (JSONObject item : rows(p, "items")) {
            if (op.endsWith("Reservations")) bookingCard(item);
            else if (op.endsWith("Documents")) {
              String name =
                  item.optString("number") + "  ·  " + money(item.optLong("totalPaise", -1));
              if (Set.of("void", "superseded").contains(item.optString("status")))
                note(name + " · " + item.optString("status"));
              else
                link(
                    name + "  ↓",
                    "download",
                    () ->
                        platform(
                            "downloadDocument",
                            obj("id", item.optString("bookingId"), "documentId", id(item)),
                            data -> {
                              busy(true);
                              requests.execute(
                                  () -> {
                                    try {
                                      savePdf(
                                          obj(
                                              "filename",
                                              data.optString("filename", "Aroha.pdf"),
                                              "content",
                                              data.opt("contentBase64")));
                                      runOnUiThread(
                                          () -> {
                                            busy(false);
                                            toast("PDF saved to Downloads");
                                          });
                                    } catch (Exception e) {
                                      runOnUiThread(() -> failure("PDF_SAVE_FAILED"));
                                    }
                                  });
                            }));
            } else if (op.endsWith("Entries"))
              info(
                  label(item.optString("kind")) + "  " + item.optString("bookingReference"),
                  item.optInt("creditsDelta") + " credits");
            else {
              LinearLayout c = panel();
              add(c, strong(item.optString("bookingReference"), 15, accent), 0);
              add(
                  c,
                  text(
                      op.equals("reviewPrivateFeedback")
                          ? item.optInt("rating") + " / 5   " + item.optString("comment")
                          : label(item.optString("method"))
                              + "  ·  "
                              + money(item.optLong("amountPaise")),
                      15,
                      ink),
                  8);
              if (!item.isNull("bookingId"))
                action(c, "open_booking", () -> open(item.optString("bookingId")));
            }
          }
          if (!p.isNull("nextCursor")) {
            TextView more = add(body, strong("Load more", 16, accent), 10);
            pad(more, 8, 15);
            action(
                more,
                "more_records",
                () -> listPage(op, merge(params, obj("cursor", p.opt("nextCursor"))), more, after));
          } else if (after != null) after.run();
        });
  }

  JSONObject pick;
  Bitmap preview;

  void identity() {
    title(host ? "Guest ID review" : "Quick check-in");
    JSONObject args = host ? obj("bookingId", id(selected)) : obj();
    api(
        "guest-identity/status",
        args,
        s -> {
          if (!s.isNull("guestNumber")) info("Guest number", s.optString("guestNumber"));
          if (!s.optBoolean("canInspect")) {
            note("ID review is available once the booking is confirmed.");
            return;
          }
          JSONObject doc = child(s, "document");
          JSONObject input = merge(obj("version", doc.opt("version")), args);
          note(
              "Optional · Use an adult’s ID with the document number covered. No Aadhaar or"
                  + " children’s documents. JPG or PNG, up to 1 MB.");
          if (demo != null) note("Demo only. Choose a fictional image.");
          if (!previewVersion.equals(doc.optString("version"))) preview = null;
          if (doc.has("version")) {
            info("Status", label(doc.optString("status")));
            if (!doc.isNull("expiresAt"))
              note(
                  "Expires "
                      + day(
                          Instant.ofEpochMilli(doc.optLong("expiresAt"))
                              .atZone(ZoneId.systemDefault())
                              .toLocalDate()
                              .toString()));
            if (preview == null)
              button(
                  "View ID photo",
                  "preview_id",
                  () ->
                      api(
                          "guest-identity/preview",
                          input,
                          p -> {
                            busy(true);
                            requests.execute(
                                () -> {
                                  try {
                                    byte[] bytes =
                                        Base64.decode(p.optString("contentBase64"), Base64.DEFAULT);
                                    android.graphics.BitmapFactory.Options opts =
                                        new android.graphics.BitmapFactory.Options();
                                    opts.inJustDecodeBounds = true;
                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
                                    opts.inJustDecodeBounds = false;
                                    while (Math.max(opts.outWidth, opts.outHeight)
                                            / opts.inSampleSize
                                        > 1800) opts.inSampleSize *= 2;
                                    Bitmap b =
                                        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
                                    runOnUiThread(
                                        () -> {
                                          busy(false);
                                          if (b == null) failure("INVALID_IMAGE");
                                          else {
                                            previewVersion = doc.optString("version");
                                            preview = b;
                                            render();
                                          }
                                        });
                                  } catch (Exception e) {
                                    runOnUiThread(() -> failure("INVALID_IMAGE"));
                                  }
                                });
                          }));
            else {
              ImageView photo = add(body, new ImageView(this), 14);
              photo.setImageBitmap(preview);
              photo.setAdjustViewBounds(true);
              photo.setTag("data-dtrum-mask");
              photo.setMaxHeight(dp(380));
              button(
                  "Hide photo",
                  "hide_id",
                  () -> {
                    preview = null;
                    render();
                  });
              if (host && !"verified".equals(doc.optString("status")))
                primary(
                    "Verify ID",
                    "verify_id",
                    () ->
                        confirm(
                            "Did you check the photo against the guest and booking?",
                            () -> identityWrite("verify", input)));
            }
            if (!host && !doc.isNull("expiresAt"))
              button(
                  "Keep for future check-ins",
                  "retain_id",
                  () ->
                      confirm(
                          "Keep this ID in private storage until removed?",
                          () -> identityWrite("retain", consent(input))));
            if (!host)
              button(
                  "Remove photo",
                  "remove_id",
                  () -> confirm("Remove this ID photo?", () -> identityWrite("remove", input)));
          }
          if (!s.optBoolean("canUpload") || host && doc.has("version")) return;
          CheckBox agreed =
              check(
                  host
                      ? "The guest agreed to private storage for future check-ins."
                      : "I agree to private storage for future check-ins. Booking managers can"
                          + " review this photo during a stay. I can remove it at any time.",
                  false);
          primary(
              "Select ID photo",
              "choose_id",
              () -> {
                if (!agreed.isChecked()) {
                  toast("Confirm consent first.");
                  return;
                }
                pick = consent(input);
                try {
                  startActivityForResult(
                      new Intent(Intent.ACTION_OPEN_DOCUMENT)
                          .addCategory(Intent.CATEGORY_OPENABLE)
                          .setType("image/*")
                          .putExtra(
                              Intent.EXTRA_MIME_TYPES, new String[] {"image/png", "image/jpeg"}),
                      41);
                } catch (ActivityNotFoundException e) {
                  pick = null;
                  toast("No file picker available.");
                }
              });
        });
  }

  JSONObject consent(JSONObject data) {
    return merge(obj("consent", true, "consentPolicy", "guest-id-v2"), data);
  }

  void identityWrite(String op, JSONObject input) {
    api(
        "guest-identity/" + op,
        input,
        r -> {
          preview = null;
          render();
        });
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != 41 || pick == null) return;
    JSONObject args = pick;
    pick = null;
    Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
    if (uri == null || !"content".equals(uri.getScheme())) return;
    busy(true);
    requests.execute(
        () -> {
          try (InputStream in = getContentResolver().openInputStream(uri)) {
            String type = getContentResolver().getType(uri);
            if (!"image/jpeg".equals(type) && !"image/png".equals(type)) throw new IOException();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
              if (out.size() + count > 1048576) throw new IOException();
              out.write(buffer, 0, count);
            }
            JSONObject upload =
                merge(
                    args,
                    obj(
                        "contentType",
                        type,
                        "contentBase64",
                        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)));
            runOnUiThread(
                () -> {
                  if (!disposed) {
                    busy(false);
                    identityWrite("upload", upload);
                  }
                });
          } catch (Exception e) {
            runOnUiThread(() -> failure("CHOOSE_JPG_OR_PNG_UNDER_1_MB"));
          }
        });
  }
}
