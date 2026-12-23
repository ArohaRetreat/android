package com.aroharetreat.app;

import static com.aroharetreat.app.MainActivity.*;
import static com.aroharetreat.app.NativeSession.*;
import static com.aroharetreat.app.NativeViews.*;

import android.animation.*;
import android.graphics.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.time.*;
import java.time.temporal.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/**
 * Session-only conversation. All writes require a visible confirmation and a server quote or
 * booking version.
 */
final class ArohaChat {
  final MainActivity a;
  LinearLayout layer, thread;
  ScrollView scroll;
  EditText field;
  boolean reopen, dirty;
  int sequence;
  String owner = "";

  static final class Session {
    final ArrayList<String> turns = new ArrayList<>();
    String draft = "";
  }

  Session guest = new Session(), staff = new Session(), session;
  View controls;
  String[] examples;
  int[] promptOrder;

  ArohaChat(MainActivity activity) {
    a = activity;
  }

  boolean open() {
    return layer != null;
  }

  void reset() {
    detach();
    guest = new Session();
    staff = new Session();
    owner = "";
    reopen = false;
  }

  void detach() {
    sequence++;
    if (layer == null) return;
    session.draft = a.val(field);
    keyboard();
    a.root.removeView(layer);
    layer = null;
    controls = null;
    thread = null;
    field = null;
    scroll = null;
    a.container.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
  }

  void keyboard() {
    a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(field.getWindowToken(), 0);
  }

  void close() {
    if (!open()) return;
    if (dirty
        && (a.route.equals(a.home())
            || Set.of("queue", "trips", "alerts", "calendar").contains(a.route))) a.render();
    dirty = false;
    int w = layer.getWidth(), h = layer.getHeight();
    if (w > 0 && h > 0 && ValueAnimator.areAnimatorsEnabled()) {
      LinearLayout exiting = layer;
      Animator hide =
          ViewAnimationUtils.createCircularReveal(
              exiting, w / 2, h - a.dp(46), (float) Math.hypot(w / 2, h), 0);
      hide.setDuration(235);
      hide.addListener(
          new AnimatorListenerAdapter() {
            public void onAnimationEnd(Animator animation) {
              if (layer == exiting) detach();
            }
          });
      hide.start();
    } else detach();
    a.monitoring.route(a.route, a.role(), a.demo != null);
  }

  void navigate(String page) {
    detach();
    a.filter = "";
    a.go(page);
  }

  void show() {
    if (a.model == null || a.working || open()) return;
    String user = (a.demo != null ? "demo/" : "live/") + a.uid;
    if (!user.equals(owner)) {
      reset();
      owner = user;
    }
    session = a.host ? staff : guest;
    examples =
        a.host
            ? new String[] {
              "Review pending requests", "Who’s arriving today?", "Show room readiness"
            }
            : new String[] {
              "Find a stay for two this weekend",
              "Show my upcoming stays",
              "How many credits do I have?"
            };
    // Keep the next suggestion relevant to the screen underneath the conversation.
    int first = switch (a.route) {
      case "calendar", "trips", "alerts" -> 1;
      case "tools", "rooms", "loyalty" -> 2;
      default -> 0;
    };
    if (!a.host && a.route.equals("profile")) examples[0] = "Help me with quick check-in";
    if (a.host && a.route.equals("alerts")) first = 0;
    promptOrder = new int[] {first, (first + 1) % 3, (first + 2) % 3};
    a.monitoring.route("assistant", a.role(), a.demo != null);
    a.container.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    layer = a.column();
    layer.setBackgroundColor(a.base);
    layer.setTag("data-dtrum-mask");
    layer.setClickable(true);
    LinearLayout top = a.add(layer, a.row(), 0);
    a.pad(top, 12, 6);
    TextView normal = a.strong("Normal", 14, a.accent);
    normal.setContentDescription("Return to normal mode");
    normal.setGravity(Gravity.CENTER);
    normal.setBackground(a.shape(a.tint, 22, false));
    a.pad(normal, 14, 0);
    a.action(normal, "chat_back", this::close);
    top.addView(normal, WRAP, a.dp(48));
    LinearLayout titles = a.column();
    a.share(top, titles);
    a.add(titles, a.heading("Agent", 22), 0).setGravity(Gravity.CENTER);
    a.add(titles, a.text(a.host ? "Host assistant" : "Guest concierge", 13, a.sub), 3)
        .setGravity(Gravity.CENTER);
    top.addView(
        a.icon(R.drawable.ic_settings_2, "Conversation options", "chat_options", this::options),
        a.dp(48),
        a.dp(48));
    scroll = new ScrollView(a);
    scroll.setFillViewport(true);
    layer.addView(scroll, new LinearLayout.LayoutParams(FULL, 0, 1));
    thread = a.column();
    a.pad(thread, 19, 12);
    scroll.addView(thread);
    LinearLayout footer = a.add(layer, a.column(), 0);
    a.pad(footer, 16, 10);
    LinearLayout input = a.add(footer, a.row(), 0);
    input.setBackground(a.shape(a.card, 28, true));
    a.pad(input, 7, 7);
    TextView plus = a.strong("+", 24, a.accent);
    plus.setGravity(Gravity.CENTER);
    plus.setBackground(a.shape(a.tint, 24, false));
    plus.setContentDescription("Chat suggestions");
    a.action(plus, "chat_suggestions", this::shortcuts);
    input.addView(plus, a.dp(44), a.dp(44));
    field = new EditText(a);
    field.setHint(a.host ? "Ask about bookings…" : "Ask about your stay…");
    field.setTextColor(a.ink);
    field.setHintTextColor(a.sub);
    field.setBackground(null);
    field.setTypeface(a.sans);
    field.setTextSize(16);
    field.setSaveEnabled(false);
    field.setTag("data-dtrum-mask");
    field.setInputType(
        InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    field.setFilters(
        new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(360)});
    field.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    field.setSingleLine();
    field.setText(session.draft);
    field.setSelection(field.length());
    a.share(input, field);
    TextView send = a.strong("↑", 23, a.onAccent);
    send.setGravity(Gravity.CENTER);
    send.setContentDescription("Send message");
    send.setBackground(a.shape(a.accent, 24, false));
    input.addView(send, a.dp(44), a.dp(44));
    a.action(send, "chat_send", this::send);
    field.setOnEditorActionListener(
        (v, id, event) -> {
          if (id == EditorInfo.IME_ACTION_SEND) {
            send.performClick();
            return true;
          }
          return false;
        });
    a.add(
            footer,
            a.text(
                a.demo != null
                    ? "Demo workspace  ·  Sample data only"
                    : "On-device commands  ·  Review before confirming",
                12,
                a.sub),
            9)
        .setGravity(Gravity.CENTER);
    layer.setFocusableInTouchMode(true);
    layer.requestFocus();
    a.root.addView(layer, 1, new FrameLayout.LayoutParams(FULL, FULL));
    if (session.turns.isEmpty()) welcome();
    else {
      for (String t : session.turns) bubble(t.substring(1), t.charAt(0) == 'u');
      shortcutsInline();
      bottom();
    }
    LinearLayout view = layer;
    view.addOnLayoutChangeListener(
        new View.OnLayoutChangeListener() {
          @Override
          public void onLayoutChange(
              View child,
              int left,
              int top,
              int right,
              int bottom,
              int oldL,
              int oldT,
              int oldR,
              int oldB) {
            child.removeOnLayoutChangeListener(this);
            if (view != layer || !view.isAttachedToWindow() || !ValueAnimator.areAnimatorsEnabled())
              return;
            int w = view.getWidth(), h = view.getHeight();
            Animator anim =
                ViewAnimationUtils.createCircularReveal(
                    view, w / 2, h - a.dp(46), 0, (float) Math.hypot(w / 2, h));
            anim.setInterpolator(EASE);
            anim.setDuration(400);
            anim.start();
          }
        });
  }

  void options() {
    String[] names = {
      a.host ? "Switch to guest" : "Switch to host",
      "Appearance",
      "New conversation",
      "Normal mode"
    };
    android.app.AlertDialog dialog =
        new android.app.AlertDialog.Builder(
                a,
                a.dark
                    ? android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK
                    : android.app.AlertDialog.THEME_DEVICE_DEFAULT_LIGHT)
            .setTitle("Aroha Agent")
            .setItems(
                names,
                (d, i) -> {
                  a.monitoring.interaction("click", "chat_menu_" + i);
                  if (i == 0) {
                    detach();
                    reopen = true;
                    a.enter(!a.host);
                  }
                  if (i == 1) navigate("account");
                  if (i == 2) {
                    session.turns.clear();
                    field.setText("");
                    detach();
                    show();
                  }
                  if (i == 3) close();
                })
            .create();
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.show();
  }

  void shortcuts() {
    new android.app.AlertDialog.Builder(
            a,
            a.dark
                ? android.app.AlertDialog.THEME_DEVICE_DEFAULT_DARK
                : android.app.AlertDialog.THEME_DEVICE_DEFAULT_LIGHT)
        .setTitle("Ask about…")
        .setItems(examples, (d, i) -> ask(examples[i]))
        .show();
  }

  void welcome() {
    thread.setGravity(Gravity.CENTER);
    ImageView orb = a.photo("farmOrb");
    int side = a.dp(a.getResources().getConfiguration().screenHeightDp > 755 ? 136 : 96);
    orb.setBackground(a.shape(a.base, 96, false));
    orb.setClipToOutline(true);
    thread.addView(orb, side, side);
    if (ValueAnimator.areAnimatorsEnabled()) {
      orb.setScaleX(.76f);
      orb.setScaleY(.76f);
      orb.animate().scaleX(1).scaleY(1).setDuration(760).setInterpolator(EASE).start();
    }
    String name = child(a.model, "profile").optString("name", "").trim().split(" ")[0];
    a.add(
            thread,
            a.heading(
                a.host ? "Welcome back." : name.isEmpty() ? "Hello." : "Hello, " + name + ".", 34),
            22)
        .setGravity(Gravity.CENTER);
    a.add(
            thread,
            a.text(
                a.host ? "What needs your attention today?" : "What can I plan for you?",
                16,
                a.sub),
            8)
        .setGravity(Gravity.CENTER);
    shortcutsInline();
  }

  void shortcutsInline() {
    LinearLayout prompts = actions();
    int[] ids =
        a.host
            ? new int[] {
              R.drawable.ic_notebook_tabs, R.drawable.ic_calendar_days, R.drawable.ic_bed_double
            }
            : new int[] {
              R.drawable.ic_bed_double, R.drawable.ic_tickets, R.drawable.ic_wallet_cards
            };
    for (int i : promptOrder) {
      String prompt = examples[i];
      TextView t = a.add(prompts, a.strong(prompt, 15, a.ink), 10);
      t.setBackground(a.shape(a.card, 18, true));
      a.pad(t, 15, 18);
      a.glyph(t, ids[i], a.accent);
      t.setCompoundDrawablePadding(a.dp(12));
      t.setGravity(Gravity.CENTER_VERTICAL);
      a.action(t, "chat_prompt_" + i, () -> ask(prompt));
    }
  }

  LinearLayout actions() {
    LinearLayout box = a.add(thread, a.column(), 12);
    controls = box;
    return box;
  }

  void clearActions() {
    if (controls != null) thread.removeView(controls);
    controls = null;
  }

  void bubble(String msg, boolean user) {
    if (user) {
      TextView t = a.add(thread, a.text(msg, 16, a.ink), 16);
      t.setMaxWidth(a.dp(298));
      t.setBackground(a.shape(a.tint, 20, false));
      a.pad(t, 15, 13);
      LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) t.getLayoutParams();
      lp.width = WRAP;
      lp.gravity = Gravity.END;
    } else {
      TextView name = a.add(thread, a.strong("Aroha Agent", 14, a.accent), 19);
      a.glyph(name, R.drawable.ic_ask, a.accent);
      a.add(thread, a.text(msg, 17, a.ink), 8);
    }
  }

  void message(String msg, boolean user) {
    if (session.turns.isEmpty()) {
      thread.removeAllViews();
      thread.setGravity(Gravity.TOP);
      controls = null;
    }
    clearActions();
    session.turns.add((user ? "u" : "a") + msg);
    if (session.turns.size() > 40) {
      session.turns.remove(0);
      session.turns.remove(0);
      thread.removeAllViews();
      for (String item : session.turns) bubble(item.substring(1), item.charAt(0) == 'u');
      bottom();
      return;
    }
    bubble(msg, user);
    bottom();
  }

  void bottom() {
    ScrollView v = scroll;
    v.getViewTreeObserver()
        .addOnPreDrawListener(
            new ViewTreeObserver.OnPreDrawListener() {
              public boolean onPreDraw() {
                v.getViewTreeObserver().removeOnPreDrawListener(this);
                if (v == scroll) v.scrollTo(0, Math.max(0, thread.getHeight() - v.getHeight()));
                return true;
              }
            });
  }

  void answer(String msg) {
    message(msg, false);
  }

  void button(String text, String tag, Runnable click) {
    LinearLayout box = controls == null ? actions() : (LinearLayout) controls;
    int stamp = sequence;
    if (tag.equals("select_room") || tag.equals("review")) {
      LinearLayout card = a.add(box, a.row(), 9);
      a.pad(card, 13, 13);
      card.setBackground(a.shape(a.card, 17, true));
      if (tag.equals("select_room")) {
        String pic = text.toLowerCase(Locale.ENGLISH).contains("tree") ? "canopyHouse" : "cottage";
        ImageView thumb = a.photo(pic);
        thumb.setBackground(a.shape(a.tint, 12, false));
        thumb.setClipToOutline(true);
        card.addView(thumb, a.dp(59), a.dp(58));
      } else {
        TextView symbol = a.strong(text.substring(0, 1).toUpperCase(Locale.ENGLISH), 17, a.accent);
        symbol.setGravity(Gravity.CENTER);
        symbol.setBackground(a.shape(a.tint, 25, false));
        card.addView(symbol, a.dp(42), a.dp(42));
      }
      LinearLayout labels = a.column();
      a.share(card, labels);
      a.pad(labels, 5, 0);
      String[] parts = text.replace("→", "").trim().split("\n", 2);
      a.add(labels, a.strong(parts[0], 15, a.ink), 0);
      a.add(labels, a.text(parts.length > 1 ? parts[1] : "View price", 13, a.sub), 4);
      card.addView(a.strong("›", 21, a.accent));
      a.action(
          card,
          "chat_" + tag,
          () -> {
            if (open() && stamp == sequence) {
              sequence++;
              click.run();
            }
          });
      bottom();
      return;
    }
    a.add(
        box,
        a.btn(
            text,
            "chat_" + tag,
            box.getChildCount() == 0 || tag.equals("create"),
            () -> {
              if (open() && stamp == sequence) {
                sequence++;
                click.run();
              }
            }),
        9);
    bottom();
  }

  void cancel() {
    button("Cancel", "cancel", () -> answer("Nothing was changed."));
  }

  void send() {
    if (a.working || a.val(field).isEmpty()) return;
    String text = a.val(field);
    field.setText("");
    keyboard();
    ask(text);
  }

  void ask(String raw) {
    if (a.working || !open()) return;
    String command = raw.trim().toLowerCase(Locale.ENGLISH);
    if (Set.of("normal", "normal mode", "back to app", "exit agent").contains(command)) {
      close();
      return;
    }
    sequence++;
    message(raw, true);
    if (Set.of("alerts", "notifications", "show updates", "booking updates").contains(command)) {
      answer("Review recent changes in your booking inbox.");
      button("Open notifications", "alerts", () -> navigate("alerts"));
      return;
    }
    if (Set.of("help", "what can you do?", "commands").contains(command)) {
      answer(a.host ? "Review requests, see today’s arrivals or check room readiness."
          : "Find a stay, track a booking or get ready for check-in.");
      shortcutsInline();
      bottom();
      return;
    }
    String t = raw.toLowerCase(Locale.ENGLISH);
    if (t.matches(".*\\b(cancel|delete|refund|not|never|don.t)\\b.*")) {
      answer("No changes made. Open Bookings to review your stays.");
      button("Bookings", "bookings", () -> navigate(a.host ? "queue" : "trips"));
      return;
    }
    if (a.host) host(t);
    else guest(t);
  }

  void guest(String t) {
    if (t.matches(".*(credit|wallet|loyalty|balance).*")) {
      a.platform(
          "getMyLoyalty",
          obj(),
          v -> {
            if (open()) {
              answer(
                  "You have "
                      + v.optInt("creditsAvailable")
                      + " credits from "
                      + v.optInt("completedStays")
                      + " completed stays.");
              button("View credits", "credits", () -> navigate("loyalty"));
            }
          });
      return;
    }
    if (t.matches(".*(check.in|document|identity|upload|photo id).*")) {
      answer("Use Quick check-in for ID photos. Keep personal documents out of chat.");
      button("Quick check-in", "identity", () -> navigate("identity"));
      return;
    }
    if (t.matches(".*(upcoming|my booking|my stay|status|track|my request|reservation).*")) {
      list(false);
      return;
    }
    if (t.matches(
        ".*(weekend|stay|date|room|cottage|book|available|availability|night|guest|adult).*")) {
      findStay(t);
      return;
    }
    fallback();
  }

  void fallback() {
    answer("I understand the requests below. Choose one or open the app for other tasks.");
    shortcutsInline();
    bottom();
  }

  void list(boolean pending) {
    ArrayList<JSONObject> found = new ArrayList<>();
    for (JSONObject b : rows(a.model, "bookings")) {
      if (pending
          ? b.optString("status").equals("pending_approval")
          : Set.of("confirmed", "checked_in", "pending_approval").contains(b.optString("status"))
              && b.optString("departure").compareTo(today().toString()) >= 0) found.add(b);
    }
    answer(
        found.isEmpty()
            ? "No matching bookings in your workspace."
            : pending ? "Review a pending request." : "Here are your upcoming stays.");
    for (JSONObject b : found.subList(0, Math.min(5, found.size()))) {
      String caption =
          (pending ? b.optString("guestName", "Guest") : label(b.optString("status")))
              + "  ·  "
              + b.optString("reference")
              + "\n"
              + a.shortDay(LocalDate.parse(b.optString("arrival")))
              + " – "
              + a.shortDay(LocalDate.parse(b.optString("departure")))
              + "  ·  "
              + money(b.optLong("total", -1));
      button(
          caption,
          "review",
          () -> {
            if (pending) review(b);
            else {
              detach();
              a.open(id(b));
            }
          });
    }
    button("All bookings", "list", () -> navigate(pending ? "queue" : "trips"));
  }

  void host(String t) {
    if (t.matches(".*(walk.in).*")) {
      answer("Add the guest’s details in the walk-in form.");
      button(
          "Add walk-in",
          "walk",
          () -> {
            a.manual = true;
            navigate("plan");
          });
      return;
    }
    if (t.matches(".*(room|readiness|inventory).*")) {
      answer("Check room availability and housekeeping in your live inventory.");
      button("Room readiness", "rooms", () -> navigate("rooms"));
      return;
    }
    if (t.matches(".*(request|approve|decline|pending|booking).*")) {
      for (JSONObject b : rows(a.model, "bookings"))
        if (!b.optString("reference").isEmpty()
            && t.contains(b.optString("reference").toLowerCase(Locale.ENGLISH))
            && "pending_approval".equals(b.optString("status"))) {
          review(b);
          return;
        }
      list(true);
      return;
    }
    if (t.matches(".*(arriv|depart|today|schedule|calendar).*")) {
      StringBuilder s = new StringBuilder();
      for (JSONObject b : rows(a.model, "bookings")) {
        String date = today().toString();
        boolean in =
            date.equals(b.optString("arrival")) && b.optString("status").equals("confirmed");
        boolean out =
            date.equals(b.optString("departure"))
                && Set.of("confirmed", "checked_in").contains(b.optString("status"));
        if (in || out)
          s.append(in ? "Arrival" : "Departure")
              .append("  ·  ")
              .append(b.optString("guestName", "Guest"))
              .append("  ·  ")
              .append(b.optString("reference"))
              .append("\n");
      }
      answer(
          s.length() == 0
              ? "No movements today in the loaded schedule."
              : "Today at the farm\n\n" + s.toString().trim());
      button("View calendar", "calendar", () -> navigate("calendar"));
      return;
    }
    fallback();
  }

  void review(JSONObject source) {
    int stamp = sequence;
    a.booking(
        "reservation-detail",
        obj("id", id(source)),
        b -> {
          if (!open() || sequence != stamp || !a.host) return;
          if (!"pending_approval".equals(b.optString("status"))
              || "event".equals(b.optString("kind"))
              || !b.isNull("changeRequest")) {
            answer("This request needs a closer look in Bookings.");
            button(
                "View details",
                "detail",
                () -> {
                  detach();
                  a.open(id(b));
                });
            return;
          }
          answer(
              b.optString("guestName", "Guest")
                  + "  ·  "
                  + b.optString("reference")
                  + "\n"
                  + day(b.optString("arrival"))
                  + " – "
                  + day(b.optString("departure"))
                  + "\n"
                  + b.optInt("guests")
                  + " guests  ·  "
                  + money(b.optLong("total", -1)));
          for (String action : new String[] {"approve", "decline"}) {
            String verb = action.equals("approve") ? "Approve" : "Decline";
            button(
                verb + " request",
                action,
                () -> {
                  answer(
                      verb
                          + " "
                          + b.optString("reference")
                          + " for "
                          + b.optString("guestName", "Guest")
                          + "?");
                  button(
                      action.equals("approve") ? "Confirm approval" : "Confirm decline",
                      "confirm_" + action,
                      () ->
                          a.booking(
                              "booking-action",
                              merge(version(b), obj("action", action)),
                              r ->
                                  finish(
                                      (action.equals("approve") ? "Approved " : "Declined ")
                                          + b.optString("reference"))));
                  cancel();
                });
          }
          cancel();
        });
  }

  void finish(String msg) {
    if (!open()) return;
    dirty = true;
    a.tabs.clear();
    answer(msg);
    button("View bookings", "done", () -> navigate(a.host ? "queue" : "trips"));
    a.refresh(false, null);
  }

  static final Pattern PARTY =
      Pattern.compile(
          "(?:for|party of) +(one|two|three|four|five|six|seven|eight|[0-9]{1,3})\\b(?!"
              + " *(?:night|day|jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec|[-–]))|([0-9]{1,3})"
              + " +(?:guests|adults|people)");
  static final Pattern RANGE =
      Pattern.compile("(\\d{4}-\\d{2}-\\d{2}) +(?:to|through|until|-) +(\\d{4}-\\d{2}-\\d{2})");
  static final Pattern SHORT =
      Pattern.compile("(\\d{1,2}) *(?:-|–|to) *(\\d{1,2}) +([a-z]{3,9})(?: +(\\d{4}))?");

  void findStay(String t) {
    int people = 2;
    Matcher party = PARTY.matcher(t);
    if (party.find()) {
      String s = party.group(1) == null ? party.group(2) : party.group(1);
      people =
          s.matches("[0-9]+")
              ? Integer.parseInt(s)
              : Arrays.asList("", "one", "two", "three", "four", "five", "six", "seven", "eight")
                  .indexOf(s);
    }
    int n = people;
    LocalDate start, end;
    Matcher range = RANGE.matcher(t), shortRange = SHORT.matcher(t);
    try {
      if (range.find()) {
        start = LocalDate.parse(range.group(1));
        end = LocalDate.parse(range.group(2));
      } else if (shortRange.find()) {
        String m = shortRange.group(3);
        Month month =
            Arrays.stream(Month.values())
                .filter(x -> x.name().toLowerCase(Locale.ENGLISH).startsWith(m))
                .findFirst()
                .orElseThrow();
        int y =
            shortRange.group(4) == null ? today().getYear() : Integer.parseInt(shortRange.group(4));
        start = LocalDate.of(y, month, Integer.parseInt(shortRange.group(1)));
        end = LocalDate.of(y, month, Integer.parseInt(shortRange.group(2)));
        if (start.isBefore(today()) && shortRange.group(4) == null) {
          start = start.plusYears(1);
          end = end.plusYears(1);
        }
      } else if (t.contains("weekend")) {
        start = today().with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY));
        if (t.contains("this weekend") && today().getDayOfWeek() == DayOfWeek.SATURDAY)
          start = today();
        end = start.with(TemporalAdjusters.next(DayOfWeek.SUNDAY));
      } else {
        planner(n);
        return;
      }
    } catch (DateTimeException | NoSuchElementException e) {
      planner(n);
      return;
    }
    if (n < 1
        || n > 100
        || start.isBefore(today())
        || !end.isAfter(start)
        || t.matches(".*(child|kid|baby|day visit|exclusive).*")) {
      planner(n);
      return;
    }
    lookup(start, end, n);
  }

  void planner(int n) {
    answer(
        "Choose dates in the planner or try “Find a stay for two this weekend”. You can include"
            + " children in the planner.");
    button(
        "Choose dates",
        "dates",
        () -> {
          a.manual = false;
          if (n >= 1 && n <= 100) a.plannedAdults = n;
          a.tabs.remove("explore");
          navigate("plan");
        });
  }

  void lookup(LocalDate start, LocalDate end, int n) {
    JSONObject data =
        obj(
            "kind",
            "private",
            "arrival",
            start.toString(),
            "departure",
            end.toString(),
            "adults",
            n,
            "guests",
            n,
            "childrenAges",
            new JSONArray(),
            "units",
            new JSONArray());
    int stamp = sequence;
    a.booking(
        "availability",
        data,
        availability -> {
          if (!open() || stamp != sequence) return;
          List<JSONObject> units = rows(availability, "units");
          JSONArray best = RoomChoice.best(new ArrayList<>(units), n, 0, 0);
          if (best.length() == 0) {
            answer("No private rooms fit those dates and guest count.");
            button(
                "Change dates",
                "change",
                () -> {
                  a.manual = false;
                  navigate("plan");
                });
            return;
          }
          answer(
              day(start.toString())
                  + " – "
                  + day(end.toString())
                  + "\n"
                  + n
                  + (n == 1 ? " adult" : " adults")
                  + " · Choose a room for a price quote.");
          if (n <= 2) {
            for (JSONObject u : units) {
              if (!u.optBoolean("available")
                  || !u.optBoolean("active")
                  || u.optInt("capacity") < n
                  || u.optLong("rate", -1) < 0) continue;
              String name = u.optString("name", "Private room");
              button(
                  name + "   →",
                  "select_room",
                  () -> quote(data, new JSONArray().put(id(u)), name));
            }
          } else
            button(
                "Check " + best.length() + " rooms",
                "select_group",
                () -> quote(data, best, "Private rooms"));
          button(
              "Other dates",
              "dates",
              () -> {
                a.manual = false;
                navigate("plan");
              });
        });
  }

  void quote(JSONObject data, JSONArray units, String name) {
    int stamp = sequence;
    a.booking(
        "quote",
        merge(data, obj("units", units, "promo", "", "redeemCredits", 0)),
        q -> {
          if (!open() || stamp != sequence) return;
          if (id(q).isEmpty() || q.optLong("total", -1) < 0) {
            answer("I couldn’t confirm this rate. Please use the booking form.");
            return;
          }
          answer(
              name
                  + "\n"
                  + day(data.optString("arrival"))
                  + " – "
                  + day(data.optString("departure"))
                  + "\n"
                  + data.optInt("adults")
                  + " guests  ·  "
                  + money(q.optLong("total"))
                  + " total\n\nSend this booking request to the host?");
          LinearLayout box = actions();
          String photo = name.toLowerCase(Locale.ROOT).contains("tree") ? "canopyHouse" : "cottage";
          ImageView picture = a.photo(photo);
          picture.setBackground(a.shape(a.tint, 16, false));
          picture.setClipToOutline(true);
          box.addView(picture, FULL, a.dp(126));
          JSONObject profile = child(a.model, "profile");
          String full = profile.optString("name"), phone = profile.optString("phone");
          if (full.length() < 2 || !phone.replaceAll("[ ()-]", "").matches("[+][1-9][0-9]{7,14}")) {
            answer("Add a name and phone number with country code before sending the request.");
            button("Complete profile", "profile", () -> navigate("profile"));
            return;
          }
          button(
              "Send booking request",
              "create",
              () ->
                  a.booking(
                      "create",
                      obj(
                          "quoteId",
                          id(q),
                          "contact",
                          obj("name", full, "phone", phone),
                          "note",
                          ""),
                      b ->
                          finish(
                              "Request sent · "
                                  + b.optString("reference")
                                  + "\nWaiting for host approval.")));
          cancel();
        });
  }
}
