# Fire TV Cleaner

A small Android app for a tablet or phone. It connects to your Fire TV over ADB on your own Wi-Fi
and turns off Amazon ads, ad tracking and shopping prompts. No computer is needed, no root, and every
change can be reversed.

- Kotlin and AndroidX only. No Google Play services, no Firebase, no ads, no analytics, no background
  services.
- Minimum Android: 8.0 (API 26). Compile / target: API 36 (AGP 8.13.2, Gradle 8.13, Kotlin 2.2.20,
  JDK 17).
- The ADB client is [dadb](https://github.com/mobile-dev-inc/dadb) 2.0.0 (Apache 2.0). The app talks
  the ADB protocol directly on TCP port 5555.
- The app keeps its own ADB key in private app storage (`filesDir/adb/adbkey`). It is never shared.

## Repository layout

```
settings.gradle.kts             one Gradle project, module :fire-tv-cleaner
build.gradle.kts                plugin versions
fire-tv-cleaner/                app module (code, layout, icon)
dist/fire-tv-cleaner-debug.apk  ready-to-install debug APK
DADB-LICENSE.txt                Apache 2.0 license of the dadb library
```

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

The app only disables packages for user 0 (`disable-user`). It never uninstalls them and it never
touches the home screen, Settings, the Appstore, account services or system updates. A factory reset
also brings every package back.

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

### Also do on the TV by hand

These are Amazon account and device settings, not Android settings, so ADB cannot change them:

- **Settings → Preferences → Featured Content**: turn **Allow Video Autoplay** and
  **Allow Audio Autoplay** OFF.
- **Settings → Preferences → Privacy Settings**: turn **Device Usage Data**,
  **Collect App Usage Data** and **Interest-Based Ads** OFF.

## What it cannot do

- The Amazon home screen, its large banner and the "Sponsored" row stay. They are part of Fire OS.
- Custom launchers can be installed, but the Home button still goes to Amazon's home screen on
  Fire OS 7.6 and newer.
- Some metrics and ad packages are protected and refuse to disable. The app reports them.
- A Fire OS update can add new packages or turn some back on. Connect again and check the list.
- A factory reset brings everything back.
- New Fire TV sticks with **Vega OS** have no ADB and no sideloading. This app does not support them.

If you want more ad blocking after this, add **AdGuard Home** on a ZimaOS NAS as the DNS server for
your network and load a Fire TV blocklist. That blocks the ad and tracking domains that remain.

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

## Known limits

- Not yet run on a physical Fire TV in this workspace. The package list and commands come from
  published Fire OS 7 debloat tools; the app must be checked on the TV with the checklist above.
- The ad package names can change with Fire OS updates. Packages that do not exist on the TV are
  skipped.
- Text in the app is English only.
- The app is a debug APK, signed with the Android debug key.
