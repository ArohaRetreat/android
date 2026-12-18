package com.aroharetreat.app;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.io.InputStream;
import java.time.*;
import java.time.format.*;
import java.util.*;
import org.json.*;

abstract class NativeViews extends NativeSession {
  static final int FULL = -1, WRAP = -2;
  FrameLayout root, container;
  LinearLayout body;
  ProgressBar progress;
  boolean dark, loadingRead;
  int base, card, ink, sub, accent, onAccent, tint, line;
  Accent color;
  Typeface serif, sans, semibold;
  float density;

  SharedPreferences prefs;
  final android.util.LruCache<String, Bitmap> photos = new android.util.LruCache<>(6);

  int dp(int n) {
    return Math.round(n * density);
  }

  void palette() {
    String mode = prefs.getString("theme", "system");
    dark =
        mode.equals("dark")
            || mode.equals("system") && (getResources().getConfiguration().uiMode & 48) == 32;
    color = Accent.read(prefs.getString("accent", "Plum"));
    base = dark ? 0xff1e171d : 0xfffcf9f5;
    card = dark ? 0xff2d242b : Color.WHITE;
    ink = dark ? 0xfffff8f3 : 0xff261d23;
    sub = dark ? 0xffd5c4ca : 0xff695e65;
    accent = dark ? color.light : color.main;
    onAccent = dark ? color.shade : Color.WHITE;
    tint = dark ? color.deep : color.soft;
    line = dark ? 0xff51424a : 0xffe5dcd6;
    if (progress != null) progress.setIndeterminateTintList(ColorStateList.valueOf(accent));
    root.setBackgroundColor(base);
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            dark
                ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
  }

  void initViews() {
    density = getResources().getDisplayMetrics().density;
    prefs = getSharedPreferences("native", MODE_PRIVATE);
    root = new FrameLayout(this);
    container = new FrameLayout(this);
    root.addView(container);
    progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    progress.setIndeterminate(true);
    progress.setVisibility(View.GONE);
    root.addView(progress, new FrameLayout.LayoutParams(FULL, dp(5)));
    palette();
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              i.getSystemWindowInsetLeft(),
              i.getSystemWindowInsetTop(),
              i.getSystemWindowInsetRight(),
              i.getSystemWindowInsetBottom());
          return i;
        });
    setContentView(root);
    // The opaque root supplies the entire window background after launch.
    getWindow().setBackgroundDrawable(null);
    sans = Typeface.createFromAsset(getAssets(), "inter.ttf");
    semibold = Typeface.create(sans, 600, false);
    serif =
        new Typeface.Builder(getAssets(), "fraunces.ttf")
            .setFontVariationSettings("'wght' 510")
            .build();
    if (serif == null) serif = Typeface.SERIF;
  }

  void reading(boolean active) {
    loadingRead = active;
    if (!active && !working) progress.setVisibility(View.GONE);
    if (active)
      progress.postDelayed(
          () -> {
            if (loadingRead) progress.setVisibility(View.VISIBLE);
          },
          180);
  }

  void busy(boolean active) {
    working = active;
    progress.setVisibility(active || loadingRead ? View.VISIBLE : View.GONE);
  }

  GradientDrawable shape(int color, int radius, boolean border) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(radius));
    if (border) g.setStroke(dp(1), line);
    return g;
  }

  void pad(View v, int x, int y) {
    v.setPadding(dp(x), dp(y), dp(x), dp(y));
  }

  LinearLayout column() {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(LinearLayout.VERTICAL);
    return v;
  }

  LinearLayout row() {
    LinearLayout v = new LinearLayout(this);
    v.setGravity(Gravity.CENTER_VERTICAL);
    return v;
  }

  <T extends View> T add(LinearLayout p, T v, int gap) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(FULL, WRAP);
    lp.topMargin = dp(gap);
    p.addView(v, lp);
    return v;
  }

  void share(LinearLayout p, View v) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1);
    if (p.getChildCount() > 0) lp.leftMargin = dp(6);
    p.addView(v, lp);
  }

  TextView text(String s, int size, int color) {
    TextView v = new TextView(this);
    v.setText(s);
    v.setTextSize(size);
    v.setTypeface(size >= 23 ? serif : sans);
    v.setLetterSpacing(size >= 23 ? -.027f : -.012f);
    v.setTextColor(color);
    v.setIncludeFontPadding(false);
    v.setLineSpacing(dp(2), 1);
    return v;
  }

  TextView strong(String s, int size, int color) {
    TextView v = text(s, size, color);
    v.setTypeface(semibold);
    return v;
  }

  void title(String s) {
    TextView v = add(body, text(s, 34, ink), 16);
    v.setAccessibilityHeading(true);
  }

  void section(String s) {
    add(body, heading(s, 23), 26).setAccessibilityHeading(true);
  }

  void note(String s) {
    add(body, text(s, 14, sub), 9);
  }

  void eyebrow(String s) {
    TextView v = add(body, strong(s.toUpperCase(Locale.ROOT), 11, accent), 18);
    v.setLetterSpacing(.11f);
  }

  LinearLayout panel() {
    LinearLayout c = add(body, column(), 12);
    c.setBackground(shape(card, 18, true));
    pad(c, 16, 16);
    return c;
  }

  void info(String label, String value) {
    LinearLayout r = add(body, row(), 13);
    share(r, text(label, 14, sub));
    TextView t = strong(value, 15, ink);
    t.setGravity(Gravity.END);
    share(r, t);
  }

  void action(View v, String tag, Runnable run) {
    v.setFocusable(true);
    v.setOnClickListener(
        x -> {
          if (working) return;
          monitoring.interaction("click", tag);
          try {
            run.run();
          } catch (IllegalArgumentException e) {
            toast("Please check the values and try again.");
          }
        });
  }

  TextView btn(String label, String tag, boolean primary, Runnable run) {
    TextView t = strong(label, 15, primary ? onAccent : accent);
    t.setGravity(Gravity.CENTER);
    t.setMinHeight(dp(50));
    t.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf((accent & 0xffffff) | 0x33000000),
            shape(primary ? accent : tint, 17, false),
            null));
    pad(t, 10, 13);
    action(t, tag, run);
    return t;
  }

  void primary(String s, String tag, Runnable r) {
    add(body, btn(s, tag, true, r), 17);
  }

  void button(String s, String tag, Runnable r) {
    add(body, btn(s, tag, false, r), 10);
  }

  void link(String s, String tag, Runnable run) {
    TextView t = btn(s, tag, false, run);
    t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    pad(t, 16, 15);
    t.setBackground(new RippleDrawable(ColorStateList.valueOf(tint), shape(card, 15, true), null));
    Drawable arrow =
        androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_arrow_right);
    arrow.setTint(sub);
    int symbol =
        switch (tag) {
          case "identity" -> R.drawable.ic_id_card;
          case "account" -> R.drawable.ic_settings_2;
          case "rooms" -> R.drawable.ic_bed_double;
          case "documents", "reservations", "bookings" -> R.drawable.ic_tickets;
          case "alerts" -> R.drawable.ic_bell;
          case "payments" -> R.drawable.ic_wallet_cards;
          case "block" -> R.drawable.ic_calendar_days;
          case "guests", "workspace" -> R.drawable.ic_circle_user_round;
          default -> 0;
        };
    Drawable start = symbol == 0 ? null : getDrawable(symbol).mutate();
    if (start != null) {
      start.setTint(accent);
      start.setBounds(0, 0, dp(20), dp(20));
    }
    arrow.setBounds(0, 0, dp(18), dp(18));
    t.setTextColor(ink);
    t.setCompoundDrawablePadding(dp(12));
    t.setCompoundDrawables(start, null, arrow, null);
    add(body, t, 9);
  }

  ImageButton icon(int res, String label, String tag, Runnable run) {
    ImageButton b = new ImageButton(this);
    b.setImageResource(res);
    b.setColorFilter(ink);
    b.setContentDescription(label);
    b.setBackground(new RippleDrawable(ColorStateList.valueOf(tint), null, shape(card, 24, false)));
    action(b, tag, run);
    return b;
  }

  EditText field(String label, String value, int type) {
    TextView caption = add(body, strong(label, 13, sub), 14);
    EditText f = add(body, new EditText(this), 6);
    f.setId(View.generateViewId());
    caption.setLabelFor(f.getId());
    f.setTag("data-dtrum-mask");
    f.setSaveEnabled(false);
    f.setInputType(type);
    f.setSingleLine(true);
    f.setTextSize(16);
    f.setTypeface(sans);
    f.setTextColor(ink);
    f.setBackground(shape(card, 14, true));
    pad(f, 14, 13);
    f.setText(value);
    f.setMinHeight(dp(50));
    f.setOnFocusChangeListener(
        (v, focused) -> {
          if (focused) monitoring.interaction("native", "edit_field");
        });
    return f;
  }

  EditText field(String label, String value) {
    return field(label, value, InputType.TYPE_CLASS_TEXT);
  }

  String val(TextView v) {
    return v.getText().toString().trim();
  }

  CheckBox check(String s, boolean initial) {
    CheckBox c = add(body, new CheckBox(this), 10);
    c.setText(s);
    c.setChecked(initial);
    c.setTextColor(ink);
    c.setTypeface(sans);
    c.setButtonTintList(ColorStateList.valueOf(accent));
    c.setMinHeight(dp(48));
    c.setOnCheckedChangeListener((v, b) -> monitoring.interaction("change", "checkbox"));
    return c;
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  void confirm(String message, Runnable run) {
    AlertDialog d =
        new AlertDialog.Builder(
                this,
                dark
                    ? AlertDialog.THEME_DEVICE_DEFAULT_DARK
                    : AlertDialog.THEME_DEVICE_DEFAULT_LIGHT)
            .setTitle("Aroha Retreat")
            .setMessage(message)
            .setNegativeButton("Cancel", null)
            .setPositiveButton(
                "Confirm",
                (dialog, i) -> {
                  monitoring.interaction("native", "confirm");
                  run.run();
                })
            .create();
    d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    d.show();
  }

  static LocalDate today() {
    return LocalDate.now(ZoneId.of("Asia/Kolkata"));
  }

  static String day(String value) {
    try {
      return LocalDate.parse(value)
          .format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH));
    } catch (Exception e) {
      return value;
    }
  }

  TextView date(String label, LocalDate date) {
    add(body, strong(label, 13, sub), 14);
    TextView t = add(body, text(day(date.toString()), 16, ink), 6);
    t.setTag(date);
    t.setBackground(shape(card, 14, true));
    pad(t, 14, 14);
    action(
        t,
        "select_date",
        () -> {
          LocalDate a = (LocalDate) t.getTag();
          DatePickerDialog d =
              new DatePickerDialog(
                  this,
                  (v, y, m, n) -> {
                    LocalDate next = LocalDate.of(y, m + 1, n);
                    t.setTag(next);
                    t.setText(day(next.toString()));
                  },
                  a.getYear(),
                  a.getMonthValue() - 1,
                  a.getDayOfMonth());
          d.show();
        });
    return t;
  }

  TextView choice(String label, String[] options) {
    add(body, strong(label, 13, sub), 14);
    TextView t = add(body, text(options[0] + "  ▾", 16, ink), 6);
    t.setTag(0);
    pad(t, 14, 14);
    t.setBackground(shape(card, 14, true));
    action(
        t,
        "choose_option",
        () ->
            new AlertDialog.Builder(this)
                .setTitle(label)
                .setItems(
                    options,
                    (dialog, i) -> {
                      t.setTag(i);
                      t.setText(options[i] + "  ▾");
                    })
                .show());
    return t;
  }

  String scene() {
    return sceneForHour(LocalTime.now(ZoneId.of("Asia/Kolkata")).getHour());
  }

  static String sceneForHour(int h) {
    return "scene" + (h < 5 || h >= 20 ? "Night" : h < 9 ? "Dawn" : h < 17 ? "Day" : "Dusk");
  }

  void hero(String image, String heading, String caption, int height) {
    FrameLayout box = add(body, new FrameLayout(this), 14);
    box.getLayoutParams().height = dp(height);
    box.setBackground(shape(accent, 23, false));
    box.setClipToOutline(true);
    box.addView(photo(image));
    LinearLayout copy = column();
    copy.setGravity(Gravity.BOTTOM);
    pad(copy, 19, 19);
    copy.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0x00000000, 0x170e0309, 0xe5220c16}));
    add(copy, text(heading, 33, Color.WHITE), 0);
    TextView detail = text(caption, 13, 0xfffff7f4);
    glyph(detail, R.drawable.ic_map_pin, Color.WHITE);
    add(copy, detail, 5);
    box.addView(copy);
  }

  TextView heading(String name, int size) {
    TextView t = text(name, size, ink);
    t.setTypeface(serif);
    t.setLetterSpacing(-.025f);
    return t;
  }

  void glyph(TextView t, int id, int color) {
    Drawable d = getDrawable(id).mutate();
    d.setTint(color);
    t.setCompoundDrawablePadding(dp(5));
    t.setCompoundDrawablesWithIntrinsicBounds(d, null, null, null);
  }

  ImageView logo(int color) {
    ImageView v = new ImageView(this);
    v.setImageResource(R.drawable.natura_wordmark);
    v.setColorFilter(color);
    v.setContentDescription("Aroha Retreat");
    return v;
  }

  // Multiple cards and the welcome layer may request the same asset in one traversal.
  final Map<String, List<ImageView>> awaiting = new HashMap<>();

  ImageView photo(String image) {
    ImageView photo = new ImageView(this);
    photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
    loadPhoto(image, photo);
    return photo;
  }

  void loadPhoto(String image, ImageView target) {
    Bitmap cached = photos.get(image);
    if (cached != null) {
      if (target != null) target.setImageBitmap(cached);
      return;
    }
    List<ImageView> waiting = awaiting.get(image);
    if (waiting != null) {
      if (target != null) waiting.add(target);
      return;
    }
    List<ImageView> list = new ArrayList<>();
    if (target != null) list.add(target);
    awaiting.put(image, list);
    requests.execute(
        () -> {
          try (InputStream in =
              getAssets().open(image + (image.startsWith("farm") ? ".png" : ".webp"))) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = image.equals("grove") ? 4 : image.equals("blueCottage") ? 2 : 1;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            if (b != null) b.prepareToDraw();
            runOnUiThread(
                () -> {
                  awaiting.remove(image);
                  if (disposed || b == null) return;
                  photos.put(image, b);
                  for (ImageView v : list) v.setImageBitmap(b);
                });
          } catch (IOException ignored) {
            runOnUiThread(() -> awaiting.remove(image));
          }
        });
  }

  FrameLayout intro;

  void dismissIntro() {
    if (intro == null) return;
    FrameLayout layer = intro;
    intro = null;
    layer.animate().cancel();
    layer
        .animate()
        .alpha(0)
        .setDuration(180)
        .withEndAction(
            () -> {
              if (layer.getParent() instanceof ViewGroup parent) parent.removeView(layer);
              if (disposed || intro != null) return;
              root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
              palette();
            })
        .start();
  }

  void arrival() {
    if (intro != null) return;
    String asset = scene();
    int i =
        switch (asset) {
          case "sceneDawn" -> 0;
          case "sceneDay" -> 1;
          case "sceneDusk" -> 2;
          default -> 3;
        };
    FrameLayout layer = new FrameLayout(this);
    intro = layer;
    root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    layer.setClickable(true);
    layer.setBackgroundColor(new int[] {0xff402031, 0xff182f32, 0xff401b34, 0xff170f2a}[i]);
    ImageView art = photo(asset.replace("scene", "farm"));
    art.setScaleType(ImageView.ScaleType.FIT_XY);
    layer.addView(
        art,
        new FrameLayout.LayoutParams(
            FULL, (int) (getResources().getDisplayMetrics().heightPixels * .61f)));
    LinearLayout overlay = column();
    overlay.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0x650c0213, 0x00000000, 0x00000000, 0x30160516}));
    layer.addView(overlay);
    overlay.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          v.setPadding(
              dp(24) + insets.getSystemWindowInsetLeft(),
              dp(10) + insets.getSystemWindowInsetTop(),
              dp(24) + insets.getSystemWindowInsetRight(),
              dp(8) + insets.getSystemWindowInsetBottom());
          return insets;
        });
    LinearLayout top = add(overlay, row(), 0);
    top.addView(logo(Color.WHITE), dp(110), dp(40));
    top.addView(new Space(this), new LinearLayout.LayoutParams(0, 1, 1));
    TextView phase = text(new String[] {"Dawn", "Daylight", "Dusk", "Night"}[i], 13, Color.WHITE);
    glyph(
        phase,
        new int[] {
              R.drawable.ic_sunrise, R.drawable.ic_sun, R.drawable.ic_sunset, R.drawable.ic_moon
            }
            [i],
        Color.WHITE);
    top.addView(phase);
    overlay.addView(new Space(this), new LinearLayout.LayoutParams(FULL, 0, 1));
    add(
        overlay,
        text(
            new String[] {
                  "Good morning.", "Welcome to the farm.", "Good evening.", "After the sun sets."
                }
                [i],
            35,
            Color.WHITE),
        0);
    add(
        overlay,
        text(
            "The "
                + new String[] {"valley", "cottages", "pavilion", "cottages"}[i]
                + " at Hrudhi Farms",
            16,
            0xffdeebfa),
        10);
    Trail trail = add(overlay, new Trail(), 6);
    trail.getLayoutParams().height = dp(46);
    View line = add(overlay, new View(this), 0);
    line.setBackgroundColor(0x55ffffff);
    line.getLayoutParams().height = dp(1);
    LinearLayout foot = add(overlay, row(), 6);
    String time =
        LocalTime.now(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("HH:mm"));
    share(foot, strong("KANAKAPURA    " + time + " local", 12, Color.WHITE));
    TextView skip = strong("Skip  →", 15, Color.WHITE);
    skip.setMinHeight(dp(48));
    skip.setMinWidth(dp(62));
    skip.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    skip.setOnClickListener(
        v -> {
          monitoring.interaction("click", "skip_intro");
          dismissIntro();
        });
    foot.addView(skip);
    addContentView(layer, new ViewGroup.LayoutParams(FULL, FULL));
    getWindow().getDecorView().setSystemUiVisibility(0);
    layer.postDelayed(
        () -> {
          if (!disposed && intro == layer) dismissIntro();
        },
        android.animation.ValueAnimator.areAnimatorsEnabled() ? 2350 : 700);
  }

  final class Trail extends View {
    final Rect src = new Rect(), dst = new Rect();
    final Paint brush = new Paint(Paint.FILTER_BITMAP_FLAG);
    Bitmap sprite;
    long start;

    Trail() {
      super(NativeViews.this);
      requests.execute(
          () -> {
            try (InputStream in = getAssets().open("hrudhiStride.webp")) {
              Bitmap b = BitmapFactory.decodeStream(in);
              b.prepareToDraw();
              post(
                  () -> {
                    sprite = b;
                    start = android.os.SystemClock.uptimeMillis();
                    invalidate();
                  });
            } catch (IOException ignored) {
            }
          });
    }

    @Override
    protected void onDraw(Canvas c) {
      if (sprite == null) return;
      long t =
          android.animation.ValueAnimator.areAnimatorsEnabled()
              ? android.os.SystemClock.uptimeMillis() - start
              : 2100;
      int w = sprite.getWidth() / 8,
          h = sprite.getHeight(),
          f = (int) (t / 83 % 8),
          width = w * getHeight() / h;
      int x = (int) ((getWidth() - width) * Math.min(1, t / 2100f));
      src.set(w * f, 0, w * (f + 1), h);
      dst.set(x, 0, x + width, getHeight());
      c.drawBitmap(sprite, src, dst, brush);
      if (t < 2100 && intro != null) postInvalidateOnAnimation();
    }
  }
}
