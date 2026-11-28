# Kitchen Kiosk – Google TV app

A full-screen app that opens your kitchen kiosk page on a Google TV / Android TV (e.g. onn.).
It shows up on the TV home screen as **Kitchen Kiosk**.

## Get the APK (no Android Studio needed)
1. Make a new private repository on GitHub (github.com/new), then click "uploading an existing file" and drag in everything from this folder, including the hidden `.github` folder. Commit.
2. Open the repo → **Actions** → **Build Kitchen TV app** → **Run workflow**.
3. When it finishes (about 3 minutes), open the run and download the **KitchenTV-apk** artifact (a zip containing `app-debug.apk`).

The address it opens is in `gradle.properties` (`kioskUrl`). Change it before building, or press MENU on the TV remote later.

## Install on the onn / Google TV
1. TV: Settings → System → About → click **Android TV OS build** 7 times. Then Settings → System → Developer options → turn on **USB debugging** (or **Wireless debugging / ADB debugging**).
2. Find the TV's IP address: Settings → Network & Internet → your Wi-Fi.
3. On your Windows PC (with Android "platform-tools" from developer.android.com/tools/releases/platform-tools):
   `adb connect TV-IP:5555`  (accept the prompt on the TV)
   `adb install app-debug.apk`
   Alternative with no PC tools: install the "Downloader" app on the TV, allow it to install unknown apps, and download the APK from a link you host.
4. Open **Kitchen Kiosk** from the TV home screen (Apps row). Allow the microphone when asked.
   Tip: say "Hey Google, open Kitchen Kiosk".

## Remote controls
* Arrow keys move around, OK selects, Back closes things / goes Home (press twice on Home to exit).
* **Hold OK for about a second** to talk to Jarvis. Any Search / voice key the remote sends does the same.
* **MENU** changes the kiosk address.
* In the kiosk's Settings → Voice turn on **voice wake** for hands-free "Hey Jarvis" (needs a TV box or USB/Bluetooth mic that can hear the room).

## About the remote's microphone button
On Google TV the remote's Assistant (mic) button is handled by Google Assistant before any app sees it,
so apps can't take it over. That is a Google TV limit, not something this app can change.
