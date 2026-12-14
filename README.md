# WakeStop

Rings an alarm when you are getting close to your stop on a bus, train, tuk or car.

The APK has not been built or tested on a phone yet.

## Build the APK (GitHub Actions, no Android Studio needed)
1. Create a new repository on github.com.
2. Upload all files. Also add `.github/workflows/build-apk.yml`; the workflow sorts the other files into folders.
3. Open the **Actions** tab > **Build APK** > **Run workflow**.
4. Download **WakeStop-APK** from **Artifacts** (it contains app-debug.apk).
5. Install it on your phone (allow "Install unknown apps").

## How to use
1. Tap the map or search to mark your destination.
2. Choose Bus / Train / Tuk / Car. Tap the route you will travel on. In Train mode the app shows which station to get off at.
3. Choose how far before your stop to wake you.
4. Choose the alarm sound: phone default, a phone tone, or your own audio file.
5. Press **Start trip**. You get a soft warning first, then the alarm and vibration.
6. Use **Test alarm** to check the sound.

## Limitations
- Keeps working with the screen off (a notification shows while a trip is on). Allow location, notifications and the battery optimisation request. Some phones also need Autostart / no battery restrictions set in Settings.
- Do not force-stop the app or swipe it away during a trip on phones that kill swiped apps.
- The alarm uses the phone's **alarm volume**, so turn that up.
- Bus routes are road routes, which may differ from the actual bus line. If you leave the route by more than 500 m, straight-line distance is used.
- Train routes follow OpenStreetMap railway data. It is downloaded the first time you choose Train.
- Routes need internet. Free public servers are used, so they can be slow or unavailable.
