# Proximity Alarm (Android)

Rings a loud alarm when you get within a chosen distance of a saved place, even with the phone locked in
your pocket. No account, no server: alarms are stored on the phone.

Version 0.1.0, built in Phase 3. The alarm logic is unit-tested (14 tests, passing). The Android app as a
whole is being verified by cloud builds and device tests; Phase 4 below is how we verify it.

## 1. Setup (once)

1. Install Android Studio (Ladybug 2024.2 or newer). Open this folder with File > Open.
2. Get a Google Maps key (the Maps SDK for Android has no per-map-load charge, but Google requires a
   billing account on the project):
   - console.cloud.google.com > create a project > enable "Maps SDK for Android".
   - APIs & Services > Credentials > Create credentials > API key.
   - Restrict the key: Android apps, package `app.proximityalarm`, SHA-1
     `D5:33:13:94:62:54:9F:37:E3:5F:B2:8C:EF:4F:18:9A:50:C4:D2:F5`. That is the project's shared test key
     (`app/debug.keystore.b64`, unpacked automatically on the first build), used by both Android Studio and
     the cloud builds.
3. Local builds: add `MAPS_API_KEY=your_key` to `local.properties` (see `local.properties.example`).
   Cloud builds: add a Bitrise secret named `MAPS_API_KEY` (Workflow Editor > Secrets).
   Without a key the app still builds and runs, but the map is blank; search and "use my location" still
   place a pin.

## 2. Build and install

- Phone: Settings > About phone > tap Build number 7 times > Developer options > USB debugging on.
- Plug in, accept the prompt, press Run in Android Studio.
- Or Build > Build App Bundle(s) / APK(s) > Build APK(s), then copy `app/build/outputs/apk/debug/app-debug.apk`
  to the phone and open it (allow "install unknown apps" for your file manager).
- Unit tests: right-click `app/src/test` > Run tests. (The command-line `gradlew` script is not kept in the
  repo; Android Studio does not need it and the cloud build downloads it.)

## 2b. Cloud builds (Bitrise)

`bitrise.yml` (validated against Bitrise) runs on every push to `main`: Java 17, unit tests, debug APK,
and uploads the APK to the build's Artifacts page, where a public install page can be switched on to
install it straight from the phone. The copy in this repo is for reference; the live copy is stored on
bitrise.io. Test builds are signed with the shared test key, so each new build installs over the last one
and your saved alarms are kept.

## 3. How it works

```
UI (Compose)  ──►  AlarmController  ──►  Room database (alarms + status)
                                              │  observed
                                              ▼
                               LocationAlarmService (foreground, type=location)
                               │  FusedLocationProvider, adaptive interval (UpdatePolicy)
                               │  every fix ─► ProximityEvaluator ─► ARM / WAIT / TRIGGER
                               └─► AlarmRinger (alarm stream + vibration) + full-screen notification
BootReceiver ─► restarts the service after reboot/app update (needs "Allow all the time")
```

Key decisions:

- Foreground service instead of the Geofencing API. Geofence events can arrive minutes late; a bus covers
  500 m in about 35 s. A foreground service gets steady fixes with the screen off. Android requires its
  notification, which also tells the user tracking is on.
- Adaptive sampling (`UpdatePolicy`): 60 s intervals when far, down to 2 s near the zone edge, assuming at
  least bus speed. Far away, the user can let Wi-Fi/cell positioning replace GPS.
- False-alarm control (`ProximityEvaluator`): ignore stale or inaccurate fixes; ring at once when clearly
  inside; need two fixes when borderline and slow (GPS drift); one fix at vehicle speed.
- Missed-alarm control: if the straight line between two good fixes crosses the zone (fast train, tunnel,
  signal gap), it rings.
- Hysteresis: an alarm turned on while already inside its zone arms only after you leave it.
- No duplicate alarms: a rung alarm stays "Arrived" until you tap "Use again".
- The service, not the screen, plays the sound, so the alarm rings even if the lock-screen UI is blocked.

## 4. Project layout

```
app/src/main/java/app/proximityalarm/
  ProximityAlarmApp.kt, MainActivity.kt
  domain/     AlarmStatus, GeoMath (Haversine), ProximityEvaluator, UpdatePolicy, DistanceFormat  (pure Kotlin)
  data/       LocationAlarm (Room entity), AlarmDao, AppDatabase, SettingsStore, AlarmController
  tracking/   LocationAlarmService, TrackingState, BootReceiver
  alarm/      AlarmRinger, Notifications, AlarmRingingActivity
  util/       Permissions, GeocoderHelper
  ui/         theme/, components/, home/, edit/, active/, settings/, AppNavHost, PermissionGate
app/src/test/ ProximityEvaluatorTest (14 tests)
```

## 5. Phase 4 test plan

Run each on a real phone. Use the Settings > "Test the alarm" button first to check sound, vibration and
the lock-screen alarm without travelling.

| Scenario | How | Expected |
|---|---|---|
| App open | Alarm 250 m from where you'll walk; walk toward it | Distance counts down; rings inside zone |
| App minimised | Same, press Home | Rings; full-screen alarm or heads-up if phone unlocked |
| Screen locked | Same, phone in pocket | Screen turns on with alarm over lock screen |
| Battery Saver on | Turn on Battery Saver, repeat locked test | App warns; result depends on phone (record it) |
| GPS lost | Start indoors far from windows | "No GPS signal" shown; recovers outside, no false alarm |
| No internet | Airplane mode + location on, alarm already set | Tracking and alarm still work (search/map tiles won't) |
| Restart | Alarm on, reboot phone | With "Allow all the time": resumes alone. Without: "Alarms paused" notification |
| Enter and leave | Turn on inside zone, walk out, walk back | No ring at start; arms after leaving; rings on return |
| Swipe app away | Alarm on, swipe from recents | Keeps tracking (on some brands only with battery Unrestricted) |
| Force stop | Settings > Force stop | Tracking stops (Android rule); opening the app resumes it |

## 6. Known Android limits (not fixable by any app)

- Force stop kills everything until the user opens the app again.
- After a reboot, automatic restart needs "Allow all the time" location access.
- Some brands (Xiaomi, Oppo, Huawei, some Samsung modes) kill background apps; users must set battery to
  Unrestricted. The Settings screen links to dontkillmyapp.com.
- Battery Saver on some phones switches GPS off with the screen off. The app detects and warns.
- On Android 14+, full-screen alarms can be turned off per app. The app checks and links to the setting.
- GPS inside a vehicle is typically 10–50 m off; very small zones (under ~150 m) can ring late.

## 7. Before Google Play (Phase 5)

- Raise compileSdk/targetSdk to the level Play currently requires and update AGP/Kotlin.
- Release signing key and an AAB (Build > Generate Signed App Bundle).
- Play Console declarations: background location (with a short video), foreground service type
  "location" (with video), full-screen intent use (alarm), and Data safety.
- A privacy policy URL (address search and map tiles go to Google; tracking stays on the phone).
