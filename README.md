# Fire TV Cleaner

A small Android app for a tablet or phone. It connects to your Fire TV over ADB on your own Wi-Fi
and turns off Amazon ads, ad tracking and shopping prompts. It can also install **Clean Home**, a
simple no-ad home screen for the TV, and turn on optional **DNS ad blocking**. No computer is needed,
no root, and every change can be reversed.

- Kotlin and AndroidX only. No Google Play services, no Firebase, no ads, no analytics, no background
  services in the tablet app.
- Minimum Android: 8.0 (API 26). Compile / target: API 36 (AGP 8.13.2, Gradle 8.13, Kotlin 2.2.20,
  JDK 17).
- The ADB client is [dadb](https://github.com/mobile-dev-inc/dadb) 2.0.0 (Apache 2.0). The app talks
  the ADB protocol directly on TCP port 5555.
- The app keeps its own ADB key in private app storage (`filesDir/adb/adbkey`). It is never shared.

## Repository layout

```
settings.gradle.kts             one Gradle project, modules :fire-tv-cleaner and :clean-home
build.gradle.kts                plugin versions
fire-tv-cleaner/                tablet app module (code, layout, icon, bundled clean-home.apk)
clean-home/                     Clean Home TV home screen module (no INTERNET permission)
dist/fire-tv-cleaner-debug.apk  ready-to-install tablet APK (includes Clean Home inside)
DADB-LICENSE.txt                Apache 2.0 license of the dadb library
```

`clean-home-debug.apk` is built from `:clean-home` and copied into
`fire-tv-cleaner/src/main/assets/clean-home.apk` during the build. The tablet app pushes that APK
to the TV over ADB. You do not install it by hand.

## What it does

1. You enter the Fire TV IP address (for example `192.168.1.50`). The app connects to port 5555.
2. On the first connection, the Fire TV shows an **"Allow ADB debugging?"** question. Choose
   **Always allow** with the TV remote.
3. The app shows the connected TV and lists its Amazon packages in plain words:
   - **Ads, tracking and shopping (safe to turn off)**: 12 packages with a checkbox each. All are
     checked by default. Clear a box to keep that item on.
   - **Other Amazon packages on this TV**: a read-only list of the other Amazon packages with a plain
     name and note, and whether each is On or Off.
4. Press **Turn off ads and tracking**. The app runs `pm disable-user --user 0 <package>` for each
   selected package. It then reads the package list again and reports how many turned off. A package
   that Amazon protects is reported as "Not turned off: … Amazon protects this package on your TV."
5. Press **Restore all** at any time. The app runs `pm enable --user 0 <package>` for every package
   in the safe list that is off. The TV returns to its normal state.
6. **Clean home screen**: press **Install Clean Home** to install the bundled home screen on the TV
   and turn on its Home helper. You can rearrange the apps with the TV remote and send a private
   backdrop photo from the tablet. Press **Remove Clean Home** to remove it and return to Amazon's
   home screen.
7. **DNS ad blocking (optional)**: press **Turn on DNS ad blocking** to set Private DNS on the TV to
   AdGuard DNS. Press **Turn off DNS ad blocking** to restore the previous DNS setting.

The app only disables packages for user 0 (`disable-user`). It never uninstalls Amazon packages and
it never touches the home screen package, Settings, the Appstore, account services or system
updates. A factory reset also brings every package back.

### The safe list

These 12 packages are tested safe to disable on Fire OS 7 (source:
[jannikloehr/debloatfiretv](https://github.com/jannikloehr/debloatfiretv), tested on Fire OS 7.7.1.7;
also listed by other Fire OS 7 debloat lists):

| Package | Plain-words name | What it does |
| --- | --- | --- |
| `com.amazon.tv.acr` | Screen tracker (ACR) | Recognises what is on screen to help target ads |
| `com.amazon.tv.fw.metrics` | Fire TV usage measurements | Sends Fire TV usage data to Amazon |
| `com.amazon.wirelessmetrics.service` | Wi-Fi and network measurements | Uploads Wi-Fi and Bluetooth quality data |
| `com.amazon.perfcollection` | Performance data collector | Collects app speed and performance data |
| `com.amazon.dp.logger` | Diagnostic log uploader | Sends device logs to Amazon |
| `com.amazon.logan` | Crash and log uploader | Uploads crash and diagnostic logs |
| `com.amazon.neo.minerva.logcat` | Log collector (Minerva) | Collects system logs for Amazon analytics |
| `com.amazon.connectivitydiag` | Network diagnostics | Runs network tests and sends the results |
| `com.amazon.hybridadidservice` | Advertising ID service | Gives apps an ad ID to build an ad profile |
| `com.amazon.kso.blackbird` | Home screen ads (Special Offers) | Loads Amazon's sponsored ads and offers |
| `com.amazon.sneakpeek` | Autoplay trailers on Home | Plays trailer previews on the home screen |
| `com.amazon.shoptv.client` | Shopping on TV | Amazon shopping overlays and prompts |

Other Amazon packages (Prime Video, Appstore, Silk, Amazon Music, Amazon Photos, Alexa, system
updates and others) are shown for information only. The app does not turn them off.

## Clean Home (optional)

Clean Home is a simple home screen for the TV. It is one APK with two parts:

- **Home screen**: 8 apps per row with each app name below its icon. There is no box around the
  apps: only the app logo and its name. Logos are 68dp (52dp before, about 30% larger) and names are
  15sp, so they are easier to read. Logos are see-through (80%) and the dark layer over the
  photo is light, so the backdrop photo shows through. The selected logo is bigger and solid. Every installed TV app with a launcher icon appears, plus a **Settings** tile (opens
  Fire TV Settings) and a **Profiles** tile (opens Fire TV profiles) first by default. Use the
  arrows to move, OK to open, Home to come back.
- **Your own order, for each profile**: hold OK on an app for about half a second until the hint
  says "Moving …". Use the arrows to move it to a new place. Press OK to save, or Back to cancel.
  Each Fire TV profile keeps its own order, so one profile can change it without moving apps for
  the other profiles. The Home helper reads the highlighted profile name in the Fire TV profile
  picker (after the screen has drawn) and stores the order under that name. The profile button on
  Amazon's home screen is used only until a profile name is known, so the name does not change by
  surprise. When Clean Home opens with a different profile order, it shows a
  short message: "App order for profile: <name>". In version 2.1 all saved orders were cleared
  one time, so every profile starts again with the default order: Settings, Profiles, then the
  other apps in alphabetical order. Move apps in each profile to set its own order. Apps that
  are not in the saved order (for example a newly installed app) go at the end.
- **Profiles**: the **Profiles** tile first tries to open Fire TV's profile picker page directly.
  If Fire OS refuses (it protects that page), the tile pauses the Home helper, opens Amazon's
  home screen and the helper presses the profile button there (a button with "profile" in its
  name). When the picker closes, Clean Home comes back with the chosen profile. If the button is
  not found, pick the profile on Amazon's screen yourself; Clean Home returns on the next Home
  press or after 2 minutes. Clean Home is installed and its helper is turned on for every
  Android user profile on the TV, including Kids profiles where the TV allows sideloaded apps.
- **Home button**: one Home press returns to Clean Home from any app, including Clean Home
  itself. A dark cover is ready in advance and shows at once on the Home-press broadcast, so a
  light tap does not show Amazon's home screen. Hold Home for 7 seconds to go back to Amazon's
  home screen. A single tap never goes native. A single Home press returns to Clean Home sooner;
  without a press, Clean Home returns by itself after 45 seconds. The Profiles tile works the
  same way, with up to 2 minutes to pick a profile.
- **Open apps (front of the grid)**: pressing Home on Fire TV does not close an app; it stays
  open in the background. Clean Home remembers each app you open and leave with the Home button.
  These apps move to the front of the app grid, most recent first (up to 6), and show a small
  **OPEN** badge below the name. An app that keeps playing sound shows **NOW PLAYING** instead.
  The other apps move along after them. Press **OK** on an open app to go back to it. Hold **OK** on
  an open app to stop it: Clean Home pauses the sound, sends the pause and stop media keys, asks
  the TV to close the app's background work, and removes the app from the open list. Hold **OK** on
  any other app to move it, as before. The open app list belongs to the Fire TV profile that was
  open when the app was opened: other profiles do not show it, so each profile sees only its own
  open apps. When no apps are open, the grid shows the normal order.
- **Backdrop photo (optional)**: choose a photo on the tablet and press **Send photo to TV**. The
  photo goes only to the TV's app folder
  (`/sdcard/Android/data/com.firetv.cleanhome/files/backdrop.jpg`) and Clean Home shows it behind
  the apps, with a light dark layer and see-through tiles so the names stay easy to read. The photo
  is not inside the APK and never goes to GitHub. **Remove photo from TV** restores the plain dark
  background. Removing Clean Home also removes the photo from the TV.
- **Home helper** (an Accessibility service): when Amazon's home screen comes to the front (adult
  launcher `com.amazon.tv.launcher` or Kids launcher `com.amazon.tahoe`), it opens Clean Home
  instead. It also listens for Amazon's Home-press broadcast to catch the Home button after the
  Profiles tile or after a 7 second hold. A hold is detected through the Fire TV quick settings
  panel (or the older settings HUD) that Fire OS opens while Home is held: when that panel stays
  open for the rest of the 7 seconds, Clean Home returns to Amazon's home screen. Fire TV Settings
  and other screens stay open. The helper only checks window names and, for the Profiles tile,
  looks for the profile button on Amazon's home screen. It stores no screen content and the Clean
  Home app has no   INTERNET permission. Fire OS holds back a normal app start for about 5 seconds after Home, so
  the helper also starts Clean Home through an alarm, which is not held back.
- **Per-profile order**: Fire TV adult profiles share one Android user, so they also share one
  app storage. Clean Home tells them apart by the profile name that the Home helper reads from
  the profile picker and Amazon's home screen. If a TV shows no profile name there, the profiles
  share one order. Kids profiles are separate Android users and always keep their own order.
- **Now playing listener** (optional, turned on by the tablet app): an Android notification
  listener. Clean Home uses it only to ask the system which media app is playing (its name and
  title). It does not read or keep notifications and has no INTERNET permission. The Stop button
  sends the pause and stop media keys and asks the TV to close the app's background work.

When you press **Install Clean Home**, the tablet app:
1. pushes `clean-home.apk` to `/data/local/tmp`, runs `pm install -r`, and deletes the temp file;
2. reads the Android users on the TV with `pm list users` and, for each user, runs
   `pm install-existing --user <id> com.firetv.cleanhome` (for non-owner profiles), appends
   `com.firetv.cleanhome/com.firetv.cleanhome.HomeWatcherService` to that user's
   `enabled_accessibility_services` value (other services stay in the list) and sets
   `accessibility_enabled 1` for that user. It first sets `accessibility_enabled 0` so the TV
   binds the helper again after an update. It also adds
   `com.firetv.cleanhome/com.firetv.cleanhome.MediaListenerService` to that user's
   `enabled_notification_listeners` value (other listeners stay) so an open app that is playing
   sound can show **NOW PLAYING**. This is optional: without it, open apps still move to the
   front of the grid with **OPEN**, **OK** to open and hold **OK** to stop;
3. saves the TV's `alarm_manager_constants` value and sets `min_futurity=0` so the helper's alarm
   fires at once;
4. opens Clean Home on the TV with `am start -n com.firetv.cleanhome/.HomeActivity`.

When you press **Remove Clean Home**, the tablet app:
1. removes only our service from `enabled_accessibility_services` and our media listener from
   `enabled_notification_listeners` for every Android user (deletes a setting and turns
   accessibility off for a user when nothing is left);
2. puts the saved `alarm_manager_constants` value back;
3. runs `pm uninstall com.firetv.cleanhome`;
4. sends the Home key so the TV shows Amazon's home screen again.

What does **not** change: Amazon's home screen stays installed, all apps stay installed, and all
packages stay as they are. Ads on the Amazon home screen are gone only while Clean Home opens
instead. Nothing is disabled by Clean Home.

Notes:
- Fire OS 7 ignores the default-launcher setting. That is why Clean Home uses a Home helper. If the
  helper is turned off, the Home button goes back to Amazon's home screen; Clean Home can then be
  opened from the Amazon Apps row.
- The Settings tile uses `com.amazon.tv.launcher/.ui.MainSettingsActivity`. If it does not open on
  your model, use the Amazon home screen's Settings for now and report it.
- On first use, if the TV shows an accessibility warning, it is the standard Android message for the
  Home helper. Choose to keep it on.

## DNS ad blocking (optional)

DNS ad blocking turns on Android's **Private DNS** (DNS-over-TLS) on the TV and points it at AdGuard
DNS:

```
settings put global private_dns_mode hostname
settings put global private_dns_specifier dns.adguard-dns.com
```

AdGuard DNS blocks known ad and tracker domains. This works for apps and web pages on the whole TV,
not only for the home screen. The tablet app saves the previous values on the TV before it changes
them. **Turn off DNS ad blocking** puts the previous values back (or sets normal DNS if there were
none).

Good to know:
- It needs Fire OS 7 or newer (Android 9 or newer). On Fire OS 6 the card says it is not available.
- It does not change apps, packages or TV features.
- Some ads come from the same servers as normal content and still load. Results differ by Fire TV
  model. DNS blocking is not a full ad blocker.
- Because every app on the TV uses this DNS, a rare app or service may stop loading if its domain is
  on the block list. If something does not work, press **Turn off DNS ad blocking**. The TV goes back
  to its normal DNS at once.
- After you turn it on, the app runs a quick lookup test on the TV. If the TV cannot look up names,
  the app turns the change back off and tells you.
- Do not use this together with a VPN or another custom DNS without checking the TV still has
  internet.

## Also do on the TV by hand

These are Amazon account and device settings, not Android settings, so ADB cannot change them:

- **Settings → Preferences → Featured Content**: turn **Allow Video Autoplay** and
  **Allow Audio Autoplay** OFF.
- **Settings → Preferences → Privacy Settings**: turn **Device Usage Data**,
  **Collect App Usage Data** and **Interest-Based Ads** OFF.

## What it cannot do

- Amazon's home screen package stays on the TV. Clean Home covers it while installed; the Amazon home
  screen comes back when you remove Clean Home or turn off the Home helper.
- Addressable ads in third-party apps and in some Fire TV home banner slots may remain even with DNS
  ad blocking. Results differ by model.
- Some metrics and ad packages are protected and refuse to disable. The app reports them.
- A Fire OS update can add new packages or turn some back on. Connect again and check the list.
- A factory reset brings everything back.
- New Fire TV sticks with **Vega OS** have no ADB and no sideloading. This app does not support them.

If you want more ad blocking after this, add **AdGuard Home** on a ZimaOS NAS as the DNS server for
your network and load a Fire TV blocklist.

## Install the debug APK

Use one of these methods.

### Method 1: Browser on the tablet (no computer)

1. On the tablet, open this address in the browser:

   ```
   https://github.com/CNCTrix/fire-tv-cleaner/raw/main/dist/fire-tv-cleaner-debug.apk
   ```

2. If the tablet asks, allow your browser to install unknown apps
   (Settings → Apps → your browser → Install unknown apps → Allow).
3. Open the downloaded APK and select **Install**.

### Method 2: Downloader app

1. Enter the same address in Downloader:
   `https://github.com/CNCTrix/fire-tv-cleaner/raw/main/dist/fire-tv-cleaner-debug.apk`
2. Select **Go**, then **Install**.

### Method 3: ADB from a computer

```
adb install -r fire-tv-cleaner-debug.apk
```

The APK is signed with the Android debug key. It is for sideloading, not for stores.

## Prepare the Fire TV

1. On the Fire TV: **Settings → My Fire TV → Developer Options → ADB debugging → ON**.
2. Find the Fire TV IP address: **Settings → My Fire TV → About → Network**.
3. Put the tablet on the same Wi-Fi network as the Fire TV.

## Test checklist

Run this on the tablet after the install. The app is a debug build.

1. **Start**: the app opens with the "Fire TV Cleaner" title and a dark screen. No crash.
2. **Bad address**: enter `192.168.1.222` (not a TV) and press Connect. The app shows a clear
   "did not answer in time" or "Connection refused" message. No crash.
3. **Connect**: enter the real Fire TV IP and press Connect. The TV shows the ADB key question.
   Choose **Always allow** with the TV remote. The app shows the TV model and Fire OS version and
   the message "Connected to <ip>:5555."
4. **Package lists**: the safe list shows the packages that exist on this TV, each with a plain name
   and note and a checkbox. The read-only list shows the other Amazon packages with On/Off state.
5. **Turn off**: press **Turn off ads and tracking**. The status says how many were turned off. The
   list shows those items as OFF and unchecked.
6. **TV still works**: on the TV, check the home screen, Settings and your apps. They must still work.
   Check that the screen tracker and ads are off (Settings → Apps → Manage Installed Applications
   shows them as disabled).
7. **Restore**: press **Restore all**. The status says how many were restored. The items show as ON
   again and can be checked.
8. **Reconnect**: press Disconnect, then Connect again. The TV should not ask for the key again
   (the key is remembered). The list matches the real state on the TV.
9. **Rotation and background**: rotate the tablet while idle. The app starts disconnected and
   connects again when you press Connect. No crash.
10. **Clean Home install**: press **Install Clean Home**. The status says Clean Home is installed and
    turned on (it also says if a profile user could not be turned on). If you already have Clean
    Home, press **Reinstall Clean Home** so the helper binds again with the new version. The TV
    shows the Clean Home screen with 8 apps per row, names below, no boxes around the logos, larger
    logos (30% bigger) and names, logos at 80% opacity, and Settings and Profiles tiles first. No
    ads, banners or Sponsored rows.
11. **Clean Home use**: press Home on the TV remote from another app. Clean Home comes back with
    little or no Amazon screen shown. Press the Settings tile. Fire TV Settings stays open (it must
    not bounce back to Clean Home). Open a few apps with OK. Press Back inside Clean Home; it stays
    on Clean Home.
12. **Reorder**: on an app, hold OK for about half a second until the hint says "Moving …". Use
    the arrows to move it. Press OK. Open another app and return with Home; the new order is still
    there. Hold OK on an app, move it, then press Back; the order goes back to what it was.
13. **Backdrop photo**: press **Choose photo**, pick a photo, then press **Send photo to TV**. The TV
    opens Clean Home with the photo showing through the light dark layer and the tiles; names still
    easy to read. Press **Remove photo from TV**; the plain dark background returns.
14. **Amazon home escape hatch**: hold Home on the remote for about 7 seconds. The quick settings
    panel may show while you hold. After 7 seconds Amazon's home screen shows. A light tap on Home
    must return to Clean Home, not go native. Press Home once on Amazon's screen to return to Clean
    Home (or wait 45 seconds and Clean Home returns by itself).
15. **Profiles**: press the Profiles tile. The Fire TV profile picker page should open (or, if
    Fire OS refuses, the profile button on Amazon's home screen is pressed for you). Pick another
    profile. Clean Home should come back with that profile. Do the same on a Kids profile if the
    TV allows Clean Home there.
16. **Per-profile order**: in profile A, move one app to a new place and press OK to save. Press
    the Profiles tile and pick profile B. Clean Home should show "App order for profile: …" with a
    different name. Profile B shows its own order (the default order the first time). Move a
    different app in profile B. Switch back to profile A: its order must be the same as before,
    and the message must show profile A's name.
17. **Open apps**: open Netflix, press Home, then open Hulu, press Home, and do the same with
    two or three more apps (for example HBO Max, YouTube, Stremio). Each app you left with Home
    must move to the front of the grid (top row, newest first) with an **OPEN** badge under its
    name. The other apps move along after them. This must work even when the app is paused in the
    background and makes no sound. Press **OK** on an open app to go back to it. Focus an open app
    and hold **OK** for about half a second: it must stop and its tile must go back to its normal
    place in the grid. Hold **OK** on a normal app still starts move mode. If an app keeps playing
    sound, its badge says **NOW PLAYING**. Switch to profile B: profile B must not show profile A's
    open apps. Open an app in profile B; it moves to the front only in profile B.
18. **Clean Home removal**: press **Remove Clean Home**. The TV returns to Amazon's home screen and
    the Home button opens Amazon's home screen again. Nothing else on the TV changed. The backdrop
    photo is gone with the app.
19. **DNS ad blocking**: press **Turn on DNS ad blocking**. The status shows On. Open a browser or a
    few apps on the TV and check they still load. Press **Turn off DNS ad blocking**; the status shows
    Off and the TV still loads apps. If the TV has no internet after turning it on, the app turns it
    back off by itself.

## Known limits

- The tablet app connected and worked on a Toshiba Fire TV (`TOSHIBA_50C350LU`, Fire OS 7.7.1.8) in
  version 1.0, and Clean Home 1.2 was seen working on the same TV. The Open apps list, the profile
  name reading and the Home helper were tested by the user on the same TV in versions 1.13-1.15,
  but some cases stay glitchy (a slow row update, or Amazon's home screen showing briefly). Load
  tests and long use on a physical TV are still needed. Use the checklist above.
- Clean Home shows an orange hint at the top when the Home helper is off. Press **Reinstall
  Clean Home** on the tablet app to turn it back on.
- Fire TV protects its profile picker page, so the direct start may be refused. The fallback
  presses the profile button on Amazon's home screen; if Amazon's launcher does not give that
  button a "profile" name, pick the profile by hand on Amazon's screen. Kids profiles are separate
  Android users; the tablet app tries to install and turn on Clean Home for each user, but a Kids
  profile may block sideloaded apps.
- The 7-second Home hold depends on Fire OS opening its quick settings panel (or older settings
  HUD) while Home is held. On some builds the remote's Settings button opens the same panel, so
  leaving that panel open for 7 seconds also goes to Amazon's home screen. Press Home to return.
- The open apps list remembers the apps you opened and left with the Home button. The TV does not
  tell other apps which apps are still in memory or which app was closed inside itself, so an app
  stays at the front until you hold **OK** on it to stop it. Stopping an app asks the TV to close
  the app's background work; it cannot force close another app. If a rare app keeps running, open
  it with **OK** and close it there. The list belongs to the Fire TV profile that was open when
  the app was opened. The **NOW PLAYING** badge needs the media listener that the tablet app turns
  on; press **Reinstall Clean Home** after installing a new tablet app. You must press **Reinstall
  Clean Home** after each tablet update so the TV gets the new Clean Home.
- Clean Home keeps up to 6 open apps per profile, most recent first. Hold **OK** on an open app to
  stop it; hold **OK** on other apps to move them.
- Returning from Amazon's home screen by pressing Home depends on Amazon's launcher sending its
  Home-press broadcast. If a TV does not send it, the launcher window event still brings Clean
  Home back. A 7-second hold and the Profiles tile are the only ways to stay on Amazon's home
  screen (for 45 seconds and 2 minutes).
- The Settings tile target (`MainSettingsActivity`) comes from reports for Fire OS 7 and needs a
  check on this TV.
- The backdrop photo is pushed to the TV's app folder over ADB. If a TV refuses writes to that
  folder, the tablet app shows an error and keeps the photo on the tablet.
- The GitHub repository is public. The backdrop photo is not in the repository or the APK. If you
  make the repository private later, the raw download link needs a GitHub login in the tablet
  browser.
- The ad package names can change with Fire OS updates. Packages that do not exist on the TV are
  skipped.
- DNS blocking depends on AdGuard's public block list and on the TV model. It does not remove every
  ad.
- Text in the app is English only.
- The app is a debug APK, signed with the Android debug key.
