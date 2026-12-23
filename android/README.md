# Arlecchino Home for Android

An independently implemented, minimalist Android launcher with the Arlecchino curtain wallpaper. No Niagara code, assets, branding, purchase checks, or modified APKs are used. The Niagara-Issues ZIP supplied during development contains release documentation and issue templates, not launcher source.

## Install and setup

Current source builds **Android 1.98** with `./scripts/build-android.sh`, producing `outputs/Arlecchino-Home-Android-1.98.apk`. Published APKs are available in [GitHub releases](https://github.com/tobyyu913/Arlecchino-Wallpaper/releases) and may be older than this branch. Requires Android 9 or later. The launcher home screen stays in portrait orientation; other apps control their own orientation.

Reorder favorites from **Arlecchino settings → Reorder favorites**, or long-press a favorite and choose **Reorder favorites**. Drag a handle or use the arrows; changes are saved immediately.

1. Install the APK and open **Arlecchino Home**.
2. Tap **Choose favorites** and select your home-screen apps.
3. Tap **Make this your home screen** and confirm Arlecchino Home in Android's home-app picker.
4. Tap **Enable curtain wallpaper** if the wallpaper is not already active, then confirm it in the system wallpaper picker.

Version 1.98 updates the existing Arlecchino Wallpaper package using the same signing key. The old wallpaper-only APKs remain available in earlier releases. Installing this version does not automatically change the default launcher or grant notification access.

The Duo status glyph uses artwork from [Apple Support's iPhone status icon guide](https://support.apple.com/guide/iphone/learn-the-meaning-of-iphone-status-icons-iphef7bb57dc/ios). The battery arc reflects the live battery percentage. The four lower dots show Android media volume. On mobile data, the upper bars show the data SIM. Choose Dual SIM signal access in launcher settings to enable readings for the lower row. Dim segments indicate unavailable or inactive signal.

## Home-screen workflow

- Favorites appear on Home; long-press to remove or move them up/down.
- Slide along the right alphabet rail to browse all apps at a letter. The star snaps to favorites while held; the gear below Z previews settings and opens them on release. Leaving favorites uses one synchronized slide-and-fade into the selected app group. The rebuilt list stays hidden until the departure completes, including on a quick release.
- Drag either screen edge to scrub the alphabet. The wave updates on display frames, with one stable track per gesture. During dragging, a filled crimson letter bubble and the selected app group float over a dimmed wallpaper; releasing transitions into the full app list. Tap the star, press Home, or press Back to return to favorites.
- Use the Home search box or swipe up to search by app name, package, or phonetic spelling. Search starts with recent apps. Chinese phonetic grouping uses Android ICU on Android 10+; Android 9 falls back to character grouping.
- Tap an app to launch it. Long-press an app to open its pop-up. Choose **Manage app** for favorites, renaming, hiding and other app actions.
- Tap the clock to open alarms.
- Long-press the clock or use Arlecchino settings at the end of the app list for setup and appearance controls.
- Swipe right on an app for its pop-up. Long-press for favorite, rename, hide, info and uninstall actions.
- Create pop-up folders from Edit favorites or settings.
- Arlecchino Outline is a built-in original minimalist icon style. Theme controls also support system icons, standard separately installed icon packs, dimming, label sizes, and resetting renamed app labels.
- App installation/removal and clock/date changes refresh the launcher.

This is an independent implementation of the free-version workflow, with additional Arlecchino styling. See [reference checks](REFERENCE-CHECKS.md) for observed surfaces, matching behavior and test limits. It does not claim exhaustive or pixel-for-pixel Niagara parity. Pro-only widget/calendar/weather integrations and work-profile support are not implemented.

## Duo-style status column

Enabled by default on the launcher: a small clock above a circular battery ring, Wi-Fi arcs and cellular dots. Long-press it for launcher settings. On mobile data the center displays 5G, 4G, 3G or 2G from the reported radio/display information. Unknown generations show DATA, and disconnected radios show a dash instead of empty Wi-Fi arcs. Use **Arlecchino settings → Duo status bar** to restore the normal Android status bar.

The built-in Duo status display uses artwork from Apple's published iPhone Duo guide. It lives inside the launcher window and does not require root, an accessibility service, or draw-over-other-apps permission. The normal status bar is hidden while this launcher is visible; other apps keep their own normal system bars. Android can temporarily reveal its bar for a top-edge swipe or system alert. This does not replace the lock-screen status bar or system Quick Settings.

Battery, charging, battery-saver, Wi-Fi and cellular readings update while Home is visible. Network/Wi-Fi and Android 13+ basic cellular-state access use normal install-time permissions. No dangerous phone-state or location permission is requested, and the status display sends no network requests. Android's display-info callback handles 5G NSA branding over LTE where available. The active data SIM is selected when Home resumes. Unknown/unsupported readings stay unavailable rather than inventing a generation. Listeners stop when Home goes into the background.

The status column is read-only. The expanded control panel and Shizuku integration were removed in version 1.19. Long-press the status column to open launcher settings. Tap the status display to open Android’s native Quick Settings panel. Android requires Arlecchino’s optional Accessibility Service for that global system action. The same service handles the full-screen navigation strips described below. It receives foreground package changes only to avoid covering the keyboard; it cannot read window contents or typed text.

## Android navigation gestures

**Arlecchino full-screen gestures** are on by default. On Home, swipe up from the bottom edge for Home or hold for 220 ms for Recents. In other apps, the launcher shows its gesture strip while the system navigation bar or keyboard is visible. Swipe up for Home or hold for Recents. Swipe inward from either side for Back. Arlecchino's Accessibility Service watches narrow touch strips and does not read window contents. On Xiaomi/HyperOS it keeps the system in Gestures mode and provides its own actions in other apps as well as Home. With the keyboard open, start Home and Recents swipes at the very bottom of the screen. The strip narrows to 5 dp to keep the bottom keys accessible. The alphabet rail remains visible just inside the narrow edge strips.

Enable **Arlecchino system actions** in Android Accessibility settings when prompted. To track the system navigation bar in other apps, grant the diagnostic permission over ADB with `adb shell pm grant com.tobyyu.arlecchinowallpaper android.permission.DUMP`. The launcher inspects system window visibility locally and does not read or store app contents. Without that permission, keyboard and navigation bar detection may be unavailable outside Home. To keep HyperOS's three-button bar hidden, grant the optional `WRITE_SECURE_SETTINGS` permission once over ADB (no root): `adb shell pm grant com.tobyyu.arlecchinowallpaper android.permission.WRITE_SECURE_SETTINGS`. While the gesture option and Accessibility Service are on, a persistent Android job rechecks navigation about once an hour and reapplies the gesture mode if HyperOS resets it. Android may defer the check during battery-saving periods. Arlecchino saves the previous navigation values and restores them when the setting is turned off or the service is disabled. If the service is force-stopped, restore navigation with `adb shell settings put secure navigation_mode 0` and `adb shell settings put global force_fsg_nav_bar 0`, then reopen Arlecchino. The service sees only foreground package changes needed to avoid covering the keyboard; it does not read screen contents or typed text.

Xiaomi documents native gesture navigation as swipe up for Home, swipe up and pause for Recents, side swipe for Back, and horizontal swipe along the bottom for app switching. Arlecchino invokes Android's Home/Recents/Back actions from its strips across Home and other apps. It does not currently implement Xiaomi's horizontal quick-switch between recent apps. See [Xiaomi's full-screen gesture guide](https://www.mi.com/global/support/article/KA-33137/) and [Niagara's explanation of system gesture restrictions](https://help.niagaralauncher.app/article/7-gesture-navigation).

## Home widgets and clock layout

Open **Arlecchino settings → Home widgets → Add widget** to choose from installed widget apps, including [Minimal Widgets](https://play.google.com/store/apps/details?id=com.jndapp.minimal.widgets). Android asks you to allow binding; a provider's configuration screen opens when supplied. Widgets use the normal Android AppWidgetHost API, with live updates and saved widget IDs/order/shapes. No root or Shizuku is needed. Apps may also send the launcher a standard pin-widget request, which requires your confirmation. Version 1.22.1 binds that widget to its provider before accepting the pin request. If a widget added by 1.22 shows an unavailable placeholder, tap it and choose **Choose widget again**; that old widget ID had no provider saved and must be added again.

Widgets use compact rows: **two squares side by side**, or **one rectangle across the row**. A rectangle has the same height as a square cell. Defaults follow the provider's advertised proportions. Long-press a widget and choose **Shape** to select square or rectangle, or return to Automatic. The old manual height setting is superseded by these row presets. Oversized provider content is rendered at a usable logical size and scaled down to its tile; its ordinary taps and long-press menu remain available.

Long-press a widget directly on Home to open **Shape**, **Move up**, **Move down**, **Configure** and **Remove**. Dragging to scroll cancels the hold. The same options are available through **Home widgets**. Widget IDs and provider configuration are preserved when changing shape or reordering. The grid uses gesture-safe edge margins independently of the narrower favorites app column, and scrolls with Home. Provider artwork, purchases, permissions and content remain controlled by the widget app. Install that app separately; its private widgets from another launcher are not imported.

Open **Arlecchino settings → Clock & home layout**, or long-press the large clock. Choose left/center/right alignment, move it above/below widgets, or adjust the top spacing (0–60% of screen height). **Remove clock and date** hides the built-in clock/date group; the same settings entry becomes **Add clock and date back**. **Reset clock layout** restores the default. The compact Duo status clock is controlled separately by the Duo status setting.

## Notification previews

Tap notification text under an app to expand the full text directly in its list row, including on favorites. The apps below move down; there is no separate reader popup. Expanded text, conversation messages and inbox lines supplied by the app scroll with the favorites list. Tap **Collapse** or the text again to fold it back. Expanding or collapsing never opens another app. Use the inline **Open [app]** button to follow the notification, **Reply** when supported, or **Dismiss** to remove it. Expired notification links report that they are unavailable rather than launching an unrelated app screen.

## Music on favorites

The favorites view uses a transparent, artwork-led media row rather than a permanent card. The row appears only for an active playing, buffering or paused media session with a title, and gently collapses when playback stops or the session disappears. Artwork is supplied by the session or its media notification; an original player icon is the fallback. It keeps the whitespace above the clock and pushes favorites down.

The layout was checked against Niagara's built-in player on the same Xiaomi phone: 88 dp artwork at the left, title and artist alongside it, and previous/play-pause/next underneath with a larger outlined play button. The earlier heading, background, idle text and progress bar have been removed. Tapping the artwork or track opens the session's player screen when supplied by the media app.

Use **Arlecchino settings → Music player** to show/hide the adaptive row or open notification-access settings. Access uses the same optional listener as notification previews and is never granted automatically on your phone. The player requires no storage or audio recording permission. Track details and artwork remain in memory. Controls follow each session's supported actions, and listeners reconnect on returning Home.

## Optional notification previews

Use **Arlecchino settings → Notification previews & replies** to read the explanation and open Android's notification-access settings. Access is off until the user explicitly enables it. With access, the latest available notification appears beneath its app; tapping it opens the notification action. App pop-ups can dismiss it or invoke an available direct-reply action. No message is sent until the user explicitly submits a reply.

Preview contents stay in process memory, are cleared when the listener disconnects, and are not written to disk or sent anywhere. This permission can expose message contents, so it is optional. The updater sends no notification data. Notification access was not enabled automatically during testing, and real notification preview rendering has not yet been tested.

## Wallpaper

The three-second curtain opening plays once each time the screen turns on and the wallpaper becomes visible, then holds the open frame. No middle loop or close action is added on Android. Surface/visibility transitions, display-state notifications, and power state are reconciled; deadlines recover stalled decoding or completion callbacks. Returning from an app does not normally restart a successfully presented opening. Android may recreate the whole wallpaper process, which starts with an initial opening.

The launcher displays the system wallpaper underneath its transparent layout. Android controls lock-screen placement. The bundled animation is a portrait-framed 30 fps animated WebP decoded by Android, with a pixel-matched final PNG. There is no continuous idle animation; a visible-only health check runs while interactive and stops while hidden or asleep.

## Build

Install JDK 17, Android SDK platform 35, and build-tools 34.0.0, then run:

```sh
./scripts/build-android.sh
```

The script uses Android SDK tools directly without Gradle. The launcher connects to GitHub only for user-initiated updates. Set `ANDROID_HOME` for another SDK path, `JAVA_HOME` for JDK 17, or `ANDROID_BUILD_TOOLS` / `ANDROID_PLATFORM_JAR` to override SDK versions.

A private signing key is generated in ignored `work/android-signing/` on the first build. Back that directory up privately; do not publish it. Compatible updates must use the same signing key. A build with a different key cannot update an existing installation without uninstalling it.

## Tests

```sh
mkdir -p work/android-tests
javac -d work/android-tests android/src/com/tobyyu/arlecchinowallpaper/WakeCycle.java android/tests/WakeCycleTest.java android/src/com/tobyyu/arlecchinowallpaper/AppIndex.java android/tests/AppIndexTest.java
java -cp work/android-tests com.tobyyu.arlecchinowallpaper.WakeCycleTest
java -cp work/android-tests com.tobyyu.arlecchinowallpaper.AppIndexTest
```

Run `./scripts/test-android-music.sh EMULATOR_SERIAL [ADB_PORT]` on a disposable emulator for real MediaSession callback/transport tests. It refuses physical devices because it grants notification access for synthetic test sessions. Pass `TransitionTests` as a third argument to check intermediate departure frames, synchronized fades, quick-release settling and canceling back to favorites. The music tests cover title/artist updates, play/pause, previous/next, resume, active-player changes and destroyed sessions. `NavigationTests` checks edge reservations, native Back, search dismissal, cancellation, Home and Recents. `DuoStatusTests` checks live battery data, read-only status, native-bar hiding/restoration, background cleanup and returning Home. These suites are emulator-only; the status suite temporarily sets and then resets an emulator battery fixture.

The Duo clock and battery number use [Nunito](https://github.com/google/fonts/tree/main/ofl/nunito), distributed under the SIL Open Font License; see [NUNITO-OFL.txt](NUNITO-OFL.txt).

### Xiaomi Dual Apps

When HyperOS exposes both copies, tap the shared app icon and choose **Original** or **Dual app**. Arlecchino requests the selected profile directly without Shizuku. Both choices were tested with WeChat on a Xiaomi 17 Pro Max. Other HyperOS versions may handle profile selection differently.

In Favorites, notifications from both copies appear under the same icon, newest first. Tap a preview to use the notification’s own action, or tap **More** for details, dismissal and supported replies. Tapping the app icon still opens the profile chooser.


### Updating Arlecchino Home

Install 1.96 or later once from GitHub. At the bottom of the app list, open **Arlecchino settings → Check for updates**. This downloads a newer stable launcher APK from GitHub and checks the package name, signing certificate and Android version code. Choose **Install** and confirm in Android. On first use, Android may ask you to allow installs from Arlecchino Home. You can revoke that permission afterwards.

The updater does not run on a schedule or install silently. It ignores Mac and standalone Duo releases.

### Importing a curtain video

Open **Arlecchino settings → Curtain wallpaper → Import curtain video**. Choose a local video and scrub to the frame you want to hold. Select **Use video** and confirm the Android wallpaper preview. Playback is muted and center-cropped. Keep the file on your device. Importing another video replaces the previous selection. Choose **Arlecchino** to restore the built-in wallpaper. Select **Blue-eyed Girl** for the second built-in opening, adapted from [Girl Behind Curtains](https://motionbgs.com/girl-behind-curtains).

The launcher automatically uses a blue palette with Blue-eyed Girl and returns to rose with Arlecchino.
