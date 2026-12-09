# Notch Island

A Dynamic-Island style capsule for phones with a **waterdrop notch** — built for a
Redmi 14C on HyperOS 3, but it works on any Android 8+ device with a cutout.

Instead of the odd shape HyperOS draws around the notch, this app draws **one wide
black capsule, centred on the notch, so the notch disappears inside it**. The
capsule stays hidden until something is actually happening:

| Trigger | What you see | Tap the capsule |
|---|---|---|
| Music playing | album art + animated bars | expand → title, artist, play/pause, progress |
| Flashlight on | torch glyph | expand → "Turn off" button |
| Phone charging | bolt + percentage | expand → big percentage + rising liquid animation |
| Stopwatch running | live timer | expand → pause/resume + reset |

Tap to expand, tap outside the card (or swipe down) to shrink back to the pill.
If two things are active at once, swipe left/right on the collapsed pill to switch
between them.

No root. No Xposed. No Magisk. It is a normal app that draws an overlay window
(`SYSTEM_ALERT_WINDOW`), so it works on a stock, locked-bootloader phone.

---

## How the notch is handled

This is the part that matters, and it is all in `NotchGeometry.kt` + `IslandService.kt`:

1. `WindowManager.currentWindowMetrics.windowInsets.displayCutout.boundingRects`
   gives the **real** notch rectangle in pixels (on the Redmi 14C that is the
   waterdrop at the top centre).
2. The capsule is **centred on that rectangle's centre**, and its width is
   `notch width × 1.9` (adjustable), so the notch always sits inside the black
   area instead of poking out of it.
3. The capsule's height is `max(status bar height, notch bottom) + 12dp`, so it
   covers the whole notch *and* dips a little below the status bar — that is the
   "fat" look rather than a thin hugging line.
4. The overlay window is created with
   `layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` and
   `FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS`, with `y = 0`, so it is allowed
   to sit inside the cutout area.
5. If the phone hides its cutout (developer option "Hide display cutout", or an
   OEM that reports nothing), it falls back to `screen width × 0.085` for the
   notch width — still centred, just estimated.

The window is kept **exactly as big as the capsule currently is**, and resized on
every animation frame while expanding. That is deliberate: a big fixed-size
overlay would swallow touches meant for the status bar and the app behind it.

---

## Build it

### Option A — GitHub Actions (no PC needed)

1. Create a new repository and push this folder to `main`.
2. `.github/workflows/build.yml` builds on every push.
3. Open the **Actions** tab → the latest run → **Artifacts** →
   `NotchIsland-debug-apk`. Install that APK on the phone.

### Option B — Android Studio

1. **File → Open** and pick this folder.
2. If Studio complains the Gradle wrapper JAR is missing, accept its offer to use
   the default Gradle wrapper (or run `gradle wrapper` once with Gradle 8.9).
3. Run `app` on the phone, or **Build → Build APK(s)**.

Requirements: JDK 17, Android SDK 35, AGP 8.7.2, Kotlin 2.0.21, Gradle 8.9.
There are **zero third-party dependencies** — the whole UI is platform widgets
plus a custom `Canvas`, so the build cannot break on a library version bump.

---

## First run

1. **Allow display over other apps** — Settings → Apps → Notch Island →
   *Display over other apps* (on HyperOS: Settings → Apps → Manage apps →
   Notch Island → **Other permissions** → *Display pop-up windows while
   running in background*).
2. **Allow notification access** — only needed for music. Without it the media
   pill simply never appears; torch, charging and stopwatch still work.
3. **Start capsule**, then press *Simulate music* / *charging* / *flashlight* /
   *stopwatch* to see it without waiting for a real event.

### Tuning

- **Width vs notch** — how much wider than the notch the capsule is (1.2×–3.6×).
- **Extra height below status bar** — how fat the pill is (0–30dp).
- **Expanded card width** — 280–440dp.

Changes apply live.

---

## Known behaviour on HyperOS

- The overlay is drawn **below the status bar window** in the system layer order.
  The notch area itself is covered, and the status bar icons sit to the left and
  right of the capsule, so it looks clean — but the top few pixels of the pill are
  not tappable because SystemUI owns that strip. Tap the lower half of the pill, or
  the expanded card (which is entirely below the status bar). If tapping feels
  unreliable, raise **Extra height** to 16–20dp.
- HyperOS 3 has its own live-alert / island feature. Turn it off
  (Settings → Notifications & Control centre → live notifications, or the
  "Dynamic island"-style toggle if your build has it) so you do not get two pills.
- Battery optimisation can kill the service on MIUI/HyperOS. Set the app's battery
  saver to **No restrictions**.

---

## Project map

```
app/src/main/java/com/indra/notchisland/
├── MainActivity.kt          settings screen (permissions, sliders, test buttons)
├── IslandService.kt         foreground service, overlay window, item registry
├── IslandView.kt            the capsule: drawing, animation, touch
├── NotchGeometry.kt         reads the real cutout rect + status bar height
├── IslandItem.kt            what one live item looks like
├── Prefs.kt                 three numbers in SharedPreferences
├── IslandListenerService.kt notification access (only to unlock media sessions)
└── watchers/
    ├── MediaWatcher.kt      active MediaSession → title, artist, art, play/pause
    ├── BatteryWatcher.kt    sticky ACTION_BATTERY_CHANGED
    ├── TorchWatcher.kt      CameraManager.TorchCallback (no CAMERA permission)
    └── StopwatchWatcher.kt  the built-in timer
```

## Adding your own trigger

Three steps:

1. Add a value to `IslandKind`.
2. Write a watcher that calls back with an `IslandItem` (or `null` when idle) and
   register it in `IslandService.ensureWatchers()` — put it in the `items` map
   under its kind and call `refresh()`.
3. Draw it: add a branch in `IslandView.drawCollapsed()` and in
   `IslandView.drawExpanded()`.

Good candidates next: screen recording, hotspot on, Bluetooth connected,
volume changes, call in progress, download progress.

---

## Licence

MIT — do whatever you want with it.

---

## v1.1 — wide notch shape, stacking, live notifications

**Shape.** The outline is now welded to the top edge: square top corners, rounded
bottom corners, sized to swallow the camera. It reads as one wide notch instead of
an ellipse floating in the status bar. `Settings → Shape` has:

- **Weld to top edge** — on for the notch look, off for the old floating capsule.
- **Width vs notch** — 1.2×–3.8× of the physical cutout (default 2.6×).
- **Depth below status bar** — how far it dips (default 14dp).
- **Bottom corner radius** — 0–34dp (default 20dp).
- **Push down** — 0–48dp, for phones where SystemUI draws on top of the overlay.

**Stacking.** When more than one thing is live, the collapsed pill shows dots for
how many, and the expanded card becomes a list of up to three rows — each with its
own icon, title and action chip. Swipe the collapsed pill left/right to choose the
item; swipe down to shrink the card.

**Live notifications.** A new source mirrors any *ongoing* notification: turn-by-turn
navigation, screen recorders, downloads, calls, timers posted by other apps. It is
the same trick the big island apps use, which is why they appear to support
everything. Toggle it off in `Settings → Sources` if it gets noisy.

### Xiaomi's own island drawing on top

On HyperOS 3 the system feature is called **Focus notifications** (also "Featured
notifications"); on HyperOS 4 it is **HyperIsland**. It is granted per app and it
renders from SystemUI, which is a layer above any overlay — so no overlay app can
draw over it. Turn it off for the app that keeps appearing:

`Settings → Notifications & Control center → App notifications → [that app] →`
turn off **Focus notifications** / **Featured notifications**.

If you would rather keep both, use **Push down** to separate them.

---

## v1.2 — content clear of the camera, calmer UI

- **Nothing is drawn under the lens any more.** The island reads the physical
  cutout width and lays every glyph and label out in the two lanes either side of
  it. The camera always sits in an empty black gap in the middle.
- **Width ceiling.** The island is capped at 46% of the screen width and stays
  inside that band, so it can never reach the clock on the left or the
  signal/battery cluster on the right. The width slider still works inside the cap.
- **Media card got transport controls.** Previous / play-pause / next, not just
  play-pause.
- **Settings screen rebuilt** with cards, spacing and readable type.
- **Simulation buttons removed** — the app now only shows real events.

---

## v1.3 — melts into the frame, slabs, themes

- **New outline.** The bottom boundary now leaves the top edge horizontally,
  eases down to the deepest point under the camera and comes back up the same
  way. There is no corner anywhere, so it reads as part of the bezel rather than
  a box stuck to it. Because the ends taper to zero height, the shape cannot
  cover the clock or the signal cluster — the width is also capped at 46% of the
  screen. `Curve into the edge` controls how long it hugs the top before dipping.
- **Collapsed state is icon-only.** Just the glyph (album art for music), plus a
  waveform or a percentage where it helps. No titles, nothing to clip.
- **Separate slabs.** With more than one item live, the expanded view is now
  individual rounded slabs with gaps between them, not rows inside one card.
  Tap a slab to run its action.
- **Themes.** Dark (pure black), Light (off-white) and Glass (translucent with a
  hairline border). Every glyph, chip and text colour follows the theme.
- **No network noise.** The notification mirror is **off by default**, and when
  you turn it on it filters out network speed, VoLTE, VPN, hotspot and Wi-Fi
  notifications.
