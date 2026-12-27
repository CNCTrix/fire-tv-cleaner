# Fire TV Cleaner & Clean Home

This repository has two Android tools for **Fire TV** and **Fire TV Stick** devices that run
**Fire OS** (Amazon's Android-based system):

- **Fire TV Cleaner** is an Android tablet or phone app. It connects to your Fire TV over your
  home Wi-Fi and turns off Amazon ads, ad tracking and shopping prompts. It can also install
  **Clean Home**, a simple no-ad home screen, send a private backdrop photo, and turn on optional
  DNS ad blocking.
- **Clean Home** is a home screen for the TV. It makes your Fire TV or Fire TV Stick look and work
  more like an **Android phone or iPhone/iPad home screen**: a clean grid of app icons with names,
  no ads, no sponsored rows, and your open apps at the top-left.

No root. No computer is needed for the Android app. Every change is safe and can be reversed.
You can do the same work from an **Android tablet, Android phone, Windows PC, Mac, Linux computer,
Chromebook, iPhone or iPad**.

> ## It does NOT work on Vega OS
> **Only Fire OS devices work.** Vega OS is Amazon's newer, Linux-based Fire TV system. It is not
> Android. It has **no ADB debugging**, **no sideloading**, and **no Android apps**.
> Devices that run **Vega OS** include the **Fire TV Stick 4K Select (2025)**, the **Fire TV Stick
> HD (2026)**, the **Fire TV Stick 4K (3rd Gen, 2026)** and other new Fire TV Streaming Media
> Player models. Amazon says future Fire TV Sticks will use Vega OS.
>
> **How to check:** on the TV open **Settings → My Fire TV → About**. If it shows **Fire OS 7**,
> **Fire OS 8** or another **Fire OS** version, this project works. If it shows **Vega OS**, stop:
> nothing in this repository can be installed or used on it.
>
> If **Developer Options** shows **Developer Mode** and has **no ADB debugging** switch, the TV is
> on Vega OS.

## Choose your device

Pick the device you want to use. Each choice jumps to its own steps.

| Your device | What you use | What you can do |
| --- | --- | --- |
| **[Android tablet or phone](#android-tablet-or-phone-easiest)** | Fire TV Cleaner app (no computer) | Everything, with buttons |
| **[Windows PC](#windows-pc)** | ADB in PowerShell or Command Prompt | Everything, with ADB commands |
| **[Mac](#mac)** | ADB in Terminal | Everything, with ADB commands |
| **[Linux](#linux)** | ADB in Terminal | Everything, with ADB commands |
| **[Chromebook](#chromebook)** | Linux terminal on ChromeOS | Everything, with ADB commands |
| **[iPhone or iPad](#iphone-or-ipad)** | A third-party App Store ADB app | Everything, with ADB commands |

All choices use the same Fire TV features and the same safe, reversible changes. The Android app
is the easiest way. The other devices use the same ADB commands that the Android app runs.

## Step 1: Turn on ADB on your Fire TV or Fire TV Stick

Do this first, on every path.

1. **Check that the TV runs Fire OS, not Vega OS.** Go to **Settings → My Fire TV → About**.
   If it says Vega OS, stop. This project does not work there.
2. **Show Developer Options on newer models (Fire OS 8, and newer Fire OS 7 builds):**
   - Open **Settings → My Fire TV → About** (on some Fire TV smart TVs the menu is
     **Settings → Device & Software → About**).
   - Highlight the row with your **device name**, for example **Fire TV Stick 4K Max**,
     **Fire TV Stick**, **Fire TV Cube** or **Your TV**. Do not pick Network or Serial Number.
   - Press the remote's **Select (center)** button **7 times quickly**. A counter appears:
     "You are now 3 steps away from being a developer", then "You are now a developer".
   - Press **Back** one time.
3. **Open Developer Options:**
   - On newer models it now appears at **Settings → My Fire TV → Developer Options** (or
     **Device & Software → Developer Options**).
   - On older Fire OS 6 and Fire OS 7 models it is already in **Settings → My Fire TV** (or
     **Device** / **Device & Software**) without the 7 presses.
   - If Developer Options is still missing, sign in to your Amazon account on the primary profile
     and try again. Some Fire TV smart TVs need this first.
4. **Turn on ADB debugging:** open **Developer Options** and switch **ADB Debugging** to **ON**.
   If the TV asks to allow ADB on your Wi-Fi network, choose **Allow** (and turn on "Always allow"
   if it is offered). If you plan to sideload the Android app, also turn on **Apps from Unknown
   Sources** (called **Install unknown apps** on some models).
5. **Find the TV's IP address:** go to **Settings → My Fire TV → About → Network**. Write down
   the IP address, for example `192.168.1.50`. The ADB port is `5555`.
6. Keep the device you use for the steps on the **same Wi-Fi network** as the Fire TV.
7. On the first connection from any device, the TV shows an **"Allow ADB debugging?"** question.
   Choose **Always allow** and press **OK** with the TV remote.

If you see **Developer Mode** but **no ADB debugging** switch, the device is on Vega OS. It cannot
be used with this project.

## What Clean Home does on your TV (phone-style layout)

Clean Home is the part that turns your Fire TV or Fire TV Stick into a clean layout like an
**Android phone or iPhone/iPad home screen**:

- **App grid layout:** apps appear as a grid of icons with their names below, **8 apps per row**,
  like a phone's app drawer or home screen. There are no boxes around the icons, no banners and no
  "Sponsored" rows. Logos are see-through (80%) and the selected app gets bigger and solid.
- **Clock, date and profile name:** a simple clock and date sit at the top, with the current Fire TV
  profile name under the date (for example "Profile: john") and a one-line hint for the remote.
  Check this name when you switch profiles: each profile has its own saved order.
- **No ads or recommendations:** Clean Home shows only your apps, plus a **Settings** tile (opens
  Fire TV Settings) and a **Profiles** tile (opens Fire TV profiles). Every installed TV app stays
  reachable. Apps are in alphabetical order at first, and you can move them.
- **Open apps at the top-left (like recent apps):** pressing **Home** on Fire TV does not close an
  app; it keeps running in the background. Clean Home remembers the apps you open and leave with
  the Home button and moves them to the **front of the grid**, newest first, up to 6. Each shows a
  small **OPEN** badge below its name. Press **OK** on it to go back to the app. **Hold OK** for
  about half a second to stop it: Clean Home pauses the sound, sends the pause and stop media
  keys, asks the TV to close its background work, and the app goes back to its saved place in the
  grid. If an app keeps playing sound, the badge says **NOW PLAYING** instead. Open apps are kept
  separately for each Fire TV profile, so profile B does not show profile A's open apps.
- **Your own app order, for each profile:** hold **OK** on any normal app for about half a second
  until the hint says "Moving …". Use the arrows to move it, press **OK** to save, or **Back** to
  cancel. Each Fire TV profile has its own saved order and its own open apps list. There is no
  shared list between profiles, so profile B can never load or overwrite profile A's order. The
  Home helper reads the profile name from the Fire TV profile picker. The name you pick in the
  picker wins for 15 seconds, so the old name on Amazon's home screen cannot replace it. If the
  picker choice was not read, Clean Home waits up to 2.5 seconds on Amazon's home screen and reads
  the profile button there, and only accepts the new name after it changes. When the profile name
  is not known yet (for example right after an update), Clean Home keeps your order in a "not
  known yet" slot. When it first reads the real profile name, it moves that order to the profile.
  Clean Home shows the profile name at the top of the screen and shows "App order for profile:
  `<name>`" when the profile changes. After a profile switch, the focus goes to the top-left app
  (the first app), so each profile starts at the same place. In version 2.7 the stored profile name, all saved orders
  and all open app lists were cleared one time, so every profile started fresh with the default
  order: Settings, Profiles, then apps A to Z. This removes an old profile name that could make
  the first saved order go under the wrong profile. Clean Home removes label words such as
  "profile" and "picker" from the name it reads, so "Robert profile picker" becomes "robert".
  Version 2.9 repairs a saved name that ended in "_picker" and keeps that profile's order. Newly
  installed apps go at the end.
- **Reset app order to A–Z for every profile:** in the tablet app, press **Reset app order to A–Z
  for every profile**. It removes the saved order and the open apps lists for all Fire TV profiles,
  so every profile shows Settings, Profiles, then apps A to Z again. This works even when Clean
  Home is not open. Clean Home also resets all profiles one time by itself when it updates to
  version 2.7.
- **Reset the order for one profile:** open the Fire TV profile you want on the TV, then press
  **Reset app order to A–Z for the profile on the TV now** in the tablet app. Only that profile
  goes back to Settings, Profiles, then apps A to Z. Its open apps list is cleared too. Other
  profiles keep their own order.
- **Profiles tile:** opens Fire TV's profile picker page. If Fire OS refuses the direct start, the
  tile opens Amazon's home screen and the helper presses the profile button there for you. When
  the picker closes, Clean Home comes back with the chosen profile. Kids profiles are separate
  Android users; the tablet app turns Clean Home on for every user it can.
- **Home button:** one press of **Home** returns to Clean Home from any app, including Clean Home
  itself. A dark cover is ready in advance, so a light tap does not show Amazon's home screen.
  Hold **Home** for about 2 seconds and Fire TV opens its own side panel (Quick Settings) with
  **Switch Profile**, Channel Guide, Inputs and other choices. This panel is normal. Clean Home
  leaves the panel alone, so you can use its choices at once, and the panel stays open until you
  pick something or press **Back**.
- **Native home screen (escape hatch):** hold **Back** and **Menu** (the button with three
  lines) together for about 5 seconds. Clean Home closes and Amazon's home screen shows for 45
  seconds. Press **Home** once to come back to Clean Home, or Clean Home returns by itself after
  45 seconds. If you let go of either button before 5 seconds, nothing happens, so short Back and
  Menu presses work as usual. The Profiles tile works the same way, with up to 2 minutes to pick a
  profile.
- **Backdrop photo, for each profile (optional):** choose a photo on the tablet and press
  **Send photo to TV**, or push it with ADB. Each Fire TV profile can have its own photo: type the
  profile name shown at the top of Clean Home (for example `robert`) in the profile name box before
  you press **Send photo to TV**. Leave the box empty to send one photo for all profiles. Clean
  Home uses `backdrop-<name>.jpg` for that profile when it exists, and `backdrop.jpg` for other
  profiles. Photos go only to the TV's app folder
  (`/sdcard/Android/data/com.firetv.cleanhome/files/`). Clean Home shows the photo behind the apps
  with a light dark layer so the names stay easy to read. Photos are **not in the APK and never go
  to GitHub**. Remove one profile's photo by typing its name and pressing **Remove photo from
  TV**; leave the box empty to remove the all-profile photo. Removing Clean Home also removes the
  photos.
- **Why it needs a helper:** Fire OS ignores the default-launcher setting, so Clean Home cannot
  replace the launcher the normal way. Instead a small **Home helper** (an Accessibility service)
  watches for Amazon's home screen or the Home button and opens Clean Home at once. Amazon's home
  screen stays installed. That is why holding Back + Menu still works, and why removing
  Clean Home puts everything back.
- **Clean Home has no INTERNET permission.** It never uses the network. The Android cleaner app
  only talks to your TV over your own Wi-Fi.

### Ads, tracking and shopping turned off

The Android app (and the ADB commands below) can turn off **12 Amazon packages** that are safe to
disable. They cover the Fire TV home screen ads, autoplay trailers, shopping prompts, the
advertising ID, usage measurement, log uploaders and network diagnostics. The full list is in
[Safe list of packages](#safe-list-of-packages).

- All 12 are checked by default. Clear a box (or skip a command) to keep that item on.
- The app reads the TV's package list again and reports what turned off. A package that Amazon
  protects is shown as "Not turned off: … Amazon protects this package on your TV."
- Press **Restore all** (or run the `pm enable` commands) to turn them all back on.
- It **never** uninstalls Amazon packages and **never** touches the home screen package, Settings,
  the Appstore, account services or system updates.
- A factory reset also brings every package back.

### DNS ad blocking (optional)

Turns on Android's **Private DNS** (DNS-over-TLS) on the TV and points it at **AdGuard DNS**
(`dns.adguard-dns.com`). It blocks known ad and tracker domains for the whole TV, in apps and web
pages, not only on the home screen. It needs Fire OS 7 or newer (Android 9 or newer). The app saves
the old values first, and turns the change back off by itself if the TV cannot look up names.
Some ads come from the same servers as normal content and still load, so results differ by app and
model. Do not combine it with a VPN or another custom DNS without checking the TV still has
internet.

### Remove Clean Home

**Remove Clean Home** (or the commands below) turns off only our Home helper and media listener
for every Android user, puts the saved alarm setting back, uninstalls Clean Home and shows Amazon's
home screen again. Your apps, Amazon's home screen and all packages stay as they are. The backdrop
photo is removed with the app.

### Done by hand on the TV (ADB cannot change these)

These are Amazon account settings, so set them on the TV with the remote:

- **Settings → Preferences → Featured Content:** turn **Allow Video Autoplay** and
  **Allow Audio Autoplay** OFF.
- **Settings → Preferences → Privacy Settings:** turn **Device Usage Data**, **Collect App Usage
  Data** and **Interest-Based Ads** OFF.

## Android tablet or phone (easiest)

The Fire TV Cleaner app is an Android app (Android 8.0 or newer). It does all the steps with
buttons. You do **not** need a computer.

1. **Turn on ADB on the Fire TV** with [Step 1](#step-1-turn-on-adb-on-your-fire-tv-or-fire-tv-stick).
   Write down the TV's IP address.
2. **Download the app on the tablet or phone:**

   ```
   https://github.com/CNCTrix/fire-tv-cleaner/raw/main/dist/fire-tv-cleaner-debug.apk
   ```

   Open the address in the tablet's browser. If asked, allow your browser to install unknown apps
   (**Settings → Apps → your browser → Install unknown apps → Allow**). Open the downloaded APK
   and tap **Install**. The Downloader app on Fire TV also works, if you prefer.
3. **Connect:** open **Fire TV Cleaner**, enter the TV's IP address (for example `192.168.1.50`)
   and tap **Connect**. Choose **Always allow** on the TV when the ADB question appears. The app
   shows the TV model and Fire OS version and "Connected to `<ip>`:5555."
4. **Turn off ads and tracking:** the safe list shows the packages on your TV with checkboxes. Keep
   the boxes you want. Tap **Turn off ads and tracking**. The app reports how many turned off.
5. **Install Clean Home:** tap **Install Clean Home** (or **Reinstall Clean Home** after each
   tablet update; the TV does not get the new Clean Home until you press this). Press **Home** on
   the TV remote to open Clean Home.
6. **Optional backdrop photo:** tap **Choose photo**, pick a photo, then tap **Send photo to TV**.
   **Remove photo from TV** restores the plain dark background.
7. **Optional DNS ad blocking:** tap **Turn on DNS ad blocking**. **Turn off DNS ad blocking** puts
   the old DNS setting back.
8. **To undo:** tap **Restore all** to turn the safe packages back on, **Turn off DNS ad blocking**
   to undo DNS, and **Remove Clean Home** to return to Amazon's home screen.

The app keeps its own ADB key in private app storage. It has no analytics, no ads and no background
services. It only connects to the TV over your home Wi-Fi.

## Windows PC

1. **Install ADB (Android platform-tools).** Pick one:
   - Open **PowerShell** and run `winget install --id Google.PlatformTools -e`, or
   - Download the Platform-Tools zip from
     <https://developer.android.com/tools/releases/platform-tools>, unzip it, and open
     **PowerShell** or **Command Prompt** in that folder (so `adb.exe` can be found).
2. **Turn on ADB on the Fire TV** with [Step 1](#step-1-turn-on-adb-on-your-fire-tv-or-fire-tv-stick).
   Keep the PC and TV on the same Wi-Fi.
3. **Download Clean Home (only if you want the home screen):**

   ```
   https://github.com/CNCTrix/fire-tv-cleaner/raw/main/dist/clean-home-debug.apk
   ```

   Save it in the folder where you run `adb`, for example as `clean-home-debug.apk`.
4. **Connect:** in PowerShell or Command Prompt run (use your TV's IP):

   ```
   adb connect 192.168.1.50:5555
   ```

   Choose **Always allow** and **OK** on the TV when the ADB question appears. Check with
   `adb devices`; the TV must show as `device`.
5. **Use the features:** follow [ADB commands](#adb-commands-for-windows-mac-linux-chromebook-and-iphoneipad)
   below. They do the same changes as the Android app.

## Mac

1. **Install ADB:** open **Terminal** and run `brew install --cask android-platform-tools`
   (Homebrew), or download the Platform-Tools zip from
   <https://developer.android.com/tools/releases/platform-tools>, unzip it and run `./adb` from
   that folder.
2. **Turn on ADB on the Fire TV** with [Step 1](#step-1-turn-on-adb-on-your-fire-tv-or-fire-tv-stick).
   Keep the Mac and TV on the same Wi-Fi.
3. **Download Clean Home (only if you want the home screen):**

   ```
   https://github.com/CNCTrix/fire-tv-cleaner/raw/main/dist/clean-home-debug.apk
   ```

4. **Connect:** run (use your TV's IP):

   ```
   adb connect 192.168.1.50:5555
   ```

   Choose **Always allow** and **OK** on the TV. Check with `adb devices`.
5. **Use the features:** follow [ADB commands](#adb-commands-for-windows-mac-linux-chromebook-and-iphoneipad)
   below.

## Linux

1. **Install ADB:** open a terminal and run `sudo apt update && sudo apt install -y adb`
   (Debian/Ubuntu), or `sudo dnf install android-tools` (Fedora), or install `android-tools` from
   your distribution.
2. **Turn on ADB on the Fire TV** with [Step 1](#step-1-turn-on-adb-on-your-fire-tv-or-fire-tv-stick).
   Keep the Linux computer and TV on the same Wi-Fi.
3. **Download Clean Home (only if you want the home screen):**

   ```
   https://github.com/CNCTrix/fire-tv-cleaner/raw/main/dist/clean-home-debug.apk
   ```

4. **Connect:** run (use your TV's IP):

   ```
   adb connect 192.168.1.50:5555
   ```

   Choose **Always allow** and **OK** on the TV. Check with `adb devices`.
5. **Use the features:** follow [ADB commands](#adb-commands-for-windows-mac-linux-chromebook-and-iphoneipad)
   below.

## Chromebook

1. **Turn on the Linux terminal:** open **Settings → About ChromeOS → Developers → Linux
   development environment** and turn it on (if it is not on already). Open the **Terminal** app.
2. **Install ADB** in the Linux terminal:

   ```
   sudo apt update && sudo apt install -y adb
   ```

3. **Turn on ADB on the Fire TV** with [Step 1](#step-1-turn-on-adb-on-your-fire-tv-or-fire-tv-stick).
   Keep the Chromebook and TV on the same Wi-Fi.
4. **Download Clean Home (only if you want the home screen)** with Chrome from:

   ```
   https://github.com/CNCTrix/fire-tv-cleaner/raw/main/dist/clean-home-debug.apk
   ```

   In the Linux terminal, use `adb install -r /mnt/chromeos/MyFiles/Downloads/clean-home-debug.apk`
   or copy the file into the Linux files.
5. **Connect:** in the Linux terminal run (use your TV's IP):

   ```
   adb connect 192.168.1.50:5555
   ```

   Choose **Always allow** and **OK** on the TV. Check with `adb devices`.
6. **Use the features:** follow [ADB commands](#adb-commands-for-windows-mac-linux-chromebook-and-iphoneipad)
   below. If your Chromebook already sideloads Android APKs, you can also try the
   [Android tablet or phone](#android-tablet-or-phone-easiest) steps.

## iPhone or iPad

There is no iPhone or iPad version of the Fire TV Cleaner app in this repository. iOS cannot run
the `.apk` app. You can still do the same steps with a **third-party ADB app from the App Store**
that supports **ADB shell**, **APK install** and **file upload** over Wi-Fi. Examples at the time of
writing are PocketADB, atvTools and ADBox. These apps are not made or tested by this project; check
that the app supports your iOS version and Fire TV.

1. **Turn on ADB on the Fire TV** with [Step 1](#step-1-turn-on-adb-on-your-fire-tv-or-fire-tv-stick).
   Put the iPhone or iPad on the same Wi-Fi.
2. **Install an ADB app** from the App Store and open it.
3. **Add the Fire TV** by its IP address, with port `5555` (for example `192.168.1.50:5555`).
   Choose **Always allow** and **OK** on the TV.
4. **Do the features** with the app:
   - For debloat, Clean Home setup, DNS and removal: open the app's **Shell** screen and type the
     commands from [ADB commands](#adb-commands-for-windows-mac-linux-chromebook-and-iphoneipad)
     below. In an ADB app, type the part after `adb shell` (for example
     `pm disable-user --user 0 com.amazon.tv.acr`).
   - For Clean Home: use the app's **Install APK** button with
     <https://github.com/CNCTrix/fire-tv-cleaner/raw/main/dist/clean-home-debug.apk> (or download
     the APK in Safari first).
   - For the backdrop photo: use the app's file upload to put the photo at
     `/sdcard/Android/data/com.firetv.cleanhome/files/backdrop.jpg`.
5. If you cannot use an ADB app, use an Android tablet or phone with the Fire TV Cleaner app, or a
   computer with the steps above.

## ADB commands for Windows, Mac, Linux, Chromebook and iPhone/iPad

Run these after `adb connect <tv-ip>:5555` works. On a computer, run them in the terminal. On
iPhone or iPad, type the part after `adb shell` into the ADB app's shell screen. Use your real TV
IP address, for example `192.168.1.50`.

### Turn off ads, tracking and shopping

Run these 12 lines. You can remove any line to keep that package on.

```
adb shell pm disable-user --user 0 com.amazon.tv.acr
adb shell pm disable-user --user 0 com.amazon.tv.fw.metrics
adb shell pm disable-user --user 0 com.amazon.wirelessmetrics.service
adb shell pm disable-user --user 0 com.amazon.perfcollection
adb shell pm disable-user --user 0 com.amazon.dp.logger
adb shell pm disable-user --user 0 com.amazon.logan
adb shell pm disable-user --user 0 com.amazon.neo.minerva.logcat
adb shell pm disable-user --user 0 com.amazon.connectivitydiag
adb shell pm disable-user --user 0 com.amazon.hybridadidservice
adb shell pm disable-user --user 0 com.amazon.kso.blackbird
adb shell pm disable-user --user 0 com.amazon.sneakpeek
adb shell pm disable-user --user 0 com.amazon.shoptv.client
```

To turn them all back on, run the same lines with `pm enable --user 0` instead of
`pm disable-user --user 0`. The app also tries `pm enable <package>` (without `--user 0`) if the
first form fails.

### Install or reinstall Clean Home

1. Install the APK you downloaded (`clean-home-debug.apk`):

   ```
   adb install -r clean-home-debug.apk
   ```

2. **Turn on the Home helper.** First read the current accessibility list so you keep any other
   services:

   ```
   adb shell settings get secure enabled_accessibility_services
   ```

   - If the result is `null` or empty, use:
     `com.firetv.cleanhome/com.firetv.cleanhome.HomeWatcherService`
   - If it lists other services, add Clean Home after a colon, for example:
     `com.other.app/com.other.app.Service:com.firetv.cleanhome/com.firetv.cleanhome.HomeWatcherService`

   Then store that value and turn accessibility on (replace `<value>` with the text above):

   ```
   adb shell settings put secure accessibility_enabled 0
   adb shell settings put secure enabled_accessibility_services "<value>"
   adb shell settings put secure accessibility_enabled 1
   ```

   Turning accessibility off and on makes Fire OS bind the helper again after an update.

3. **Turn on the media listener** (optional, for the NOW PLAYING badge). Read the current list
   first:

   ```
   adb shell settings get secure enabled_notification_listeners
   ```

   Add `com.firetv.cleanhome/com.firetv.cleanhome.MediaListenerService` to the list with a colon,
   or use it alone if the result was `null`. Then store it:

   ```
   adb shell settings put secure enabled_notification_listeners "<value>"
   ```

4. **Let the helper's alarm fire at once.** Fire OS holds back an app start for about 5 seconds
   after the Home button. Read the current value first and write it down so you can restore it
   later:

   ```
   adb shell settings get global alarm_manager_constants
   ```

   - If the result is `null`, use `min_futurity=0`.
   - If it has other values (for example `min_futurity=5000,...`), keep them and set
     `min_futurity=0` in the same line.

   Then put that value and start Clean Home:

   ```
   adb shell settings put global alarm_manager_constants "<value>"
   adb shell am start -n com.firetv.cleanhome/.HomeActivity
   ```

5. **Kids profiles (optional):** adult profiles share Android user 0, so the steps above cover
   them. Kids profiles are separate Android users. List users with `adb shell pm list users`, then
   for each user id other than 0 run `adb shell pm install-existing --user <id>
   com.firetv.cleanhome` and repeat the accessibility and media listener steps with `--user <id>`
   after `settings`. Kids profiles may block sideloaded apps.

### Add a backdrop photo

Put a JPEG at the TV's Clean Home folder and open Clean Home. The folder is created when Clean Home
runs the first time.

```
adb shell mkdir -p /sdcard/Android/data/com.firetv.cleanhome/files
adb push my-photo.jpg /sdcard/Android/data/com.firetv.cleanhome/files/backdrop.jpg
adb shell am start -n com.firetv.cleanhome/.HomeActivity
```

To remove the photo: `adb shell rm /sdcard/Android/data/com.firetv.cleanhome/files/backdrop.jpg`
then open Clean Home again. The photo stays only on your TV.

### DNS ad blocking (optional)

1. Read and write down the current values:
   ```
   adb shell settings get global private_dns_mode
   adb shell settings get global private_dns_specifier
   ```
2. Turn on AdGuard DNS:
   ```
   adb shell settings put global private_dns_mode hostname
   adb shell settings put global private_dns_specifier dns.adguard-dns.com
   ```
3. Check that the TV can still look up names:
   ```
   adb shell ping -c 1 -w 3 example.com
   ```
   If it fails with "unknown host", "bad address" or "cannot resolve", turn it back off with the
   old values from step 1 (see below). The Android app does this check and rollback by itself.
4. To turn it off, put the old values back. If an old value was `null`, delete that setting:
   ```
   adb shell settings put global private_dns_mode <old-mode-or-opportunistic>
   adb shell settings put global private_dns_specifier <old-specifier>
   ```
   or
   ```
   adb shell settings delete global private_dns_mode
   adb shell settings delete global private_dns_specifier
   ```

### Remove Clean Home

1. Remove `com.firetv.cleanhome/com.firetv.cleanhome.HomeWatcherService` from
   `enabled_accessibility_services` (keep other services). If nothing is left, delete the setting
   and set `accessibility_enabled 0`. Repeat for each user id if you turned it on for Kids
   profiles.
2. Remove `com.firetv.cleanhome/com.firetv.cleanhome.MediaListenerService` from
   `enabled_notification_listeners` (or delete the setting if nothing is left).
3. Put the original `alarm_manager_constants` value back, or delete it if it was `null` before:
   ```
   adb shell settings put global alarm_manager_constants "<original-value>"
   ```
   or `adb shell settings delete global alarm_manager_constants`.
4. Uninstall Clean Home and show Amazon's home screen:
   ```
   adb shell pm uninstall com.firetv.cleanhome
   adb shell input keyevent 3
   ```
   The backdrop photo is removed with the app.

## Safe list of packages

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
updates and others) are shown for information only and are not turned off.

## Safety and what does not change

- **No root.** Everything uses the normal ADB debugging that you turn on in Developer Options.
- **Amazon's home screen stays installed.** Clean Home covers it while installed. Holding Back and
  Menu together for about 5 seconds, pressing Remove Clean Home, or deleting the app brings
  Amazon's home screen back.
- **Every app and package can be restored.** The safe packages turn back on with Restore all or the
  `pm enable` commands. DNS goes back to its old value. Clean Home uninstalls cleanly.
- **The Android app:** Kotlin and AndroidX only. No Google Play services, no Firebase, no ads, no
  analytics, no background services. It talks only to your TV over ADB on your own Wi-Fi.
- **Clean Home:** no INTERNET permission, no network access. It stores no screen content. The
  backdrop photo is pushed only from your device to your TV and is never in the APK or this
  repository.
- **A factory reset** also restores the TV to its normal state.
- **Vega OS devices are not supported** (see the top of this page). They have no ADB debugging and
  cannot install Android APKs.

## Install the Android app (download)

Use this link on an Android tablet or phone:

```
https://github.com/CNCTrix/fire-tv-cleaner/raw/main/dist/fire-tv-cleaner-debug.apk
```

You can also use it from the Downloader app on Fire TV, if you prefer.

Other ways to install the Android APK:

- **Downloader app:** enter the same address in Downloader, select **Go**, then **Install**.
- **ADB from a computer:** `adb install -r fire-tv-cleaner-debug.apk` (not needed for the ADB
  command steps above).

The APK is signed with the Android debug key. It is for sideloading, not for stores.

## Test checklist

Run this after the install. On Android, use the app. On other devices, the same checks work with
the ADB commands.

**Confirmed on a Fire TV (Fire OS 8, new side panel), tablet 1.25 / Clean Home 2.13:**

- Hold **Home** for about 1.5 to 2 seconds: Fire TV's side panel opens.
- Press **Back**: the side panel closes.
- Hold **Back + Menu** together for about 5 seconds: Amazon's native home screen opens.
- Press **Home** once: Clean Home returns.

1. **Start (Android app):** the app opens with the "Fire TV Cleaner" title and a dark screen. No
   crash.
2. **Bad address:** enter `192.168.1.222` (not a TV) and press Connect. The app shows a clear
   "did not answer in time" or "Connection refused" message. No crash.
3. **Connect:** enter the real Fire TV IP and press Connect. The TV shows the ADB key question.
   Choose **Always allow** with the TV remote. The app shows the TV model and Fire OS version and
   "Connected to `<ip>`:5555."
4. **Package lists:** the safe list shows the packages that exist on this TV, each with a plain name
   and note and a checkbox. The read-only list shows the other Amazon packages with On/Off state.
5. **Turn off:** press **Turn off ads and tracking**. The status says how many were turned off. The
   list shows those items as OFF and unchecked.
6. **TV still works:** on the TV, check the home screen, Settings and your apps. They must still
   work.
7. **Restore:** press **Restore all**. The status says how many were restored. The items show as ON
   again and can be checked.
8. **Reconnect:** press Disconnect, then Connect again. The TV should not ask for the key again
   (the key is remembered).
9. **Rotation and background:** rotate the tablet while idle. The app starts disconnected and
   connects again when you press Connect. No crash.
10. **Clean Home install:** press **Install Clean Home** (or **Reinstall Clean Home** after a
    tablet update). The status says Clean Home is installed and turned on. The TV shows the Clean
    Home screen with 8 apps per row, names below, no boxes around the logos, larger logos and
    names, logos at 80% opacity, and Settings and Profiles tiles first. No ads, banners or
    Sponsored rows.
11. **Clean Home use:** press Home on the TV remote from another app. Clean Home comes back with
    little or no Amazon screen shown. Press the Settings tile. Fire TV Settings stays open (it must
    not bounce back to Clean Home). Open a few apps with OK. Press Back inside Clean Home; it stays
    on Clean Home.
12. **Reorder:** on an app, hold OK for about half a second until the hint says "Moving …". Use the
    arrows to move it. Press OK. Open another app and return with Home; the new order is still
    there. Hold OK on an app, move it, then press Back; the order goes back to what it was.
    **Reset to A–Z for all profiles:** press **Reset app order to A–Z for every profile** in the
    tablet app. On each TV profile, Clean Home must show Settings, Profiles, then apps A to Z again,
    with no open apps.
    **Reset to A–Z for one profile:** open a profile that has a moved app, check its name at the top
    of Clean Home, then press **Reset app order to A–Z for the profile on the TV now** in the tablet
    app. Only that profile must show Settings, Profiles, then apps A to Z, with no open apps. The
    other profiles must keep their own order.
13. **Backdrop photo:** press **Choose photo**, pick a photo, then press **Send photo to TV**. The
    TV opens Clean Home with the photo showing through the light dark layer. Press **Remove photo
    from TV**; the plain dark background returns.
14. **Native home screen (escape hatch):** hold **Back** and **Menu** together on the remote for
    about 5 seconds. Clean Home closes and Amazon's home screen shows for 45 seconds. Press
    **Home** once on Amazon's screen to return to Clean Home (or wait 45 seconds). A light tap on
    Home must return to Clean Home, not go native. On Amazon's screen, the profile name must stay
    your name (for example "robert"), not "robert_picker". Then hold **Home** alone for about 2
    seconds: Fire TV's side panel opens and stays open. Use it as usual (for example **Switch
    Profile**), and press **Back** to close it. A short Back or Menu press must still work as
    usual.
15. **Profiles:** press the Profiles tile. The Fire TV profile picker page should open (or, if Fire
    OS refuses, the profile button on Amazon's home screen is pressed for you). Pick another
    profile. Clean Home should come back with that profile. Do the same on a Kids profile if the
    TV allows Clean Home there.
16. **Per-profile order:** press **Reset app order to A–Z for every profile** in the tablet app
    first. Check the profile name at the top of Clean Home in profile A. Move one app to a new
    place and press OK to save. Press the Profiles tile and pick profile B. Clean Home should show
    "App order for profile: …" with a different name, and the name at the top must change to
    profile B's name. Profile B shows A to Z. Move a different app in profile B. Switch back to
    profile A: the name at the top must show     profile A again, and its order must be the same as
    before. Do the same with the third profile. Each profile must keep its own order after a full
    trip through all three profiles and back to the first one. Do this one more time starting in
    the profile where you make the first change, to check that the first order also stays.
17. **Open apps:** open Netflix, press Home, then open Hulu, press Home, and do the same with two
    or three more apps (for example HBO Max, YouTube, Stremio). Each app you left with Home must
    move to the front of the grid (top row, newest first) with an **OPEN** badge under its name.
    The other apps move along after them. This must work even when the app is paused in the
    background and makes no sound. Press **OK** on an open app to go back to it. Focus an open app
    and hold **OK** for about half a second: it must stop and its tile must go back to its normal
    place in the grid. Hold **OK** on a normal app still starts move mode. If an app keeps playing
    sound, its badge says **NOW PLAYING**. Switch to profile B: profile B must not show profile A's
    open apps. Open an app in profile B; it moves to the front only in profile B.
18. **Clean Home removal:** press **Remove Clean Home**. The TV returns to Amazon's home screen and
    the Home button opens Amazon's home screen again. Nothing else on the TV changed. The backdrop
    photo is gone with the app.
19. **DNS ad blocking:** press **Turn on DNS ad blocking**. The status shows On. Open a browser or a
    few apps on the TV and check they still load. Press **Turn off DNS ad blocking**; the status
    shows Off and the TV still loads apps. If the TV has no internet after turning it on, the app
    turns it back off by itself.
20. **Vega OS check:** on a Vega OS Fire TV, confirm that **Settings → My Fire TV → About** shows
    Vega OS, and that there is no ADB debugging switch. Do not install this project on it.

## Known limits

- **Vega OS is not supported.** This includes the Fire TV Stick 4K Select (2025), Fire TV Stick
  HD (2026), Fire TV Stick 4K (3rd Gen, 2026) and other Vega OS models. There is no ADB debugging,
  no sideloading and no Android app support there.
- The Android app is the tested path.   The Windows, Mac, Linux, Chromebook and iPhone/iPad steps use
  the same ADB commands that the app runs, but those command steps were not tested on every OS and
  device in this update. The iPhone/iPad path needs a third-party App Store ADB app; it is not
  tested by this project.
- Per-profile app order depends on Fire TV showing the profile name in the accessibility text of
  the profile picker or the profile button on Amazon's home screen. Clean Home ignores generic
  labels such as "Profile picture". If a TV shows no profile name at all, a profile uses its own
  "default" slot and not another profile's order; in that rare case the name at the top says
  "Profile: default". The Android app's "App order for profile: `<name>`" message and the name at
  the top of Clean Home show the name Clean Home found. If an order looks wrong, press **Reset app
  order to A–Z for the profile on the TV now** or **Reset app order to A–Z for every profile**,
  then set the order again.
- The Home helper can be glitchy on some TVs: Amazon's home screen may show briefly while switching
  apps or profiles, and the grid can lag. To reach Amazon's home screen, hold **Back** and **Menu**
  together for about 5 seconds. Clean Home reads Back and Menu key presses through the Home
  helper (the Accessibility service). Short presses are never blocked. Fire OS handles the Home
  key itself, so holding Home (about 2 seconds) opens Fire OS's side panel and Clean Home leaves
  the panel alone. From version 2.12 Clean Home no longer closes the side panel by itself and no
  longer uses a long Home hold as the escape. Version 2.11 fixed the pause when Clean Home came
  back in front, and made sure the escape opens Amazon's home screen even when a direct start
  fails silently. If a remote has no Menu button, the escape hatch is not available; tell the
  project and another pair of buttons can be used.
- Fire TV protects its profile picker page, so the direct start may be refused. The fallback
  presses the profile button on Amazon's home screen; if Amazon's launcher does not give that
  button a "profile" name, pick the profile by hand on Amazon's screen. Kids profiles are separate
  Android users; the tablet app tries to install and turn on Clean Home for each user, but a Kids
  profile may block sideloaded apps.
- The open apps list remembers the apps you opened and left with the Home button. The TV does not
  tell other apps which apps are still in memory or which app was closed inside itself, so an app
  stays at the front until you hold **OK** on it to stop it. Stopping an app asks the TV to close
  the app's background work; it cannot force close another app. If a rare app keeps running, open
  it with **OK** and close it there. The list belongs to the Fire TV profile that was open when the
  app was opened. The **NOW PLAYING** badge needs the media listener; press **Reinstall Clean
  Home** after installing a new tablet app. You must press **Reinstall Clean Home** after each
  tablet update so the TV gets the new Clean Home.
- Clean Home keeps up to 6 open apps per profile, most recent first. Hold **OK** on an open app to
  stop it; hold **OK** on other apps to move them.
- Returning from Amazon's home screen by pressing Home depends on Amazon's launcher sending its
  Home-press broadcast. If a TV does not send it, the launcher window event still brings Clean
  Home back. The Back + Menu hold and the Profiles tile are the only ways to stay on Amazon's home
  screen (for 45 seconds and 2 minutes).
- The Settings tile target (`MainSettingsActivity`) comes from reports for Fire OS 7 and needs a
  check on some TVs.
- The backdrop photo is pushed to the TV's app folder over ADB. If a TV refuses writes to that
  folder, the tablet app shows an error and keeps the photo on the tablet. Some newer Android
  versions may also block ADB writes to `Android/data`.
- The GitHub repository is public. The backdrop photo is not in the repository or the APK. If you
  make the repository private later, the raw download link needs a GitHub login in the browser.
- The ad package names can change with Fire OS updates. Packages that do not exist on the TV are
  skipped.
- DNS blocking depends on AdGuard's public block list and on the TV model. It does not remove every
  ad.
- The tablet app connected and worked on a Toshiba Fire TV (`TOSHIBA_50C350LU`, Fire OS 7.7.1.8) in
  version 1.0. The Open apps list, profile name reading and Home helper were tested by the user on
  the same TV in versions 1.13-1.15. Long use and other models still need checks. Use the checklist
  above.
- Clean Home shows an orange hint at the top when the Home helper is off. Press **Reinstall Clean
  Home** on the tablet app to turn it back on.
- Text in the app is English only.
- The APK is a debug build, signed with the Android debug key.

## Repository layout

```
settings.gradle.kts             one Gradle project, modules :fire-tv-cleaner and :clean-home
build.gradle.kts                plugin versions
fire-tv-cleaner/                Android tablet/phone app module (code, layout, icon, bundled clean-home.apk)
clean-home/                     Clean Home TV home screen module (no INTERNET permission)
dist/fire-tv-cleaner-debug.apk  ready-to-install Android app (includes Clean Home inside)
dist/clean-home-debug.apk       Clean Home APK for ADB install from a PC, Mac, Linux, Chromebook, iPhone or iPad
DADB-LICENSE.txt                Apache 2.0 license of the dadb library
docs/fire-tv-cleaner.md         this guide (also copied to README.md)
```

`clean-home-debug.apk` is built from `:clean-home` and copied into
`fire-tv-cleaner/src/main/assets/clean-home.apk` during the build. The Android app pushes that APK
to the TV over ADB. You do not install it by hand on the Android path.

## Technical notes

- Kotlin and AndroidX only. No Google Play services, no Firebase, no ads, no analytics, no
  background services in the tablet app.
- Minimum Android: 8.0 (API 26). Compile / target: API 36 (AGP 8.13.2, Gradle 8.13, Kotlin 2.2.20,
  JDK 17).
- The ADB client is [dadb](https://github.com/mobile-dev-inc/dadb) 2.0.0 (Apache 2.0). The app talks
  the ADB protocol directly on TCP port 5555.
- The app keeps its own ADB key in private app storage (`filesDir/adb/adbkey`). It is never shared.
- Clean Home's Home helper is an Accessibility service. It watches window names and, for the
  Profiles tile, buttons with "profile" in the name. It stores no screen content. The optional
  media listener asks the system which app is playing; it does not read or keep notifications.
