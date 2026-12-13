# Bus Tracker – simple bus observation app (Android)

An offline data-collection app. It records **where and when buses were seen** (Bus Stop mode) and
**where and when a bus reached each stop** (Inside Bus mode), stores everything locally, and shares it as CSV.
It is *not* a live tracker: no accounts, no cloud, no internet permission.

> **Build status:** the code was written without an Android SDK available, so it has **not been compiled or run yet**.
> Open it in Android Studio and do a first Gradle sync/build; if the compiler reports anything, it should be small.

## 1. Architecture

Single-module native app: **Kotlin + Jetpack Compose (Material 3) + Room (SQLite) + Fused Location (Play Services)**.
No other stack was considered simpler or more reliable for these requirements.

```
app/src/main/java/app/bustracker/
  MainActivity.kt        entry point
  BusTrackerApp.kt       navigation (7 destinations)
  AppViewModel.kt        all app logic: recording, GPS capture, import/export, sharing
  data/
    Entities.kt          Room tables
    Database.kt          DAO + database
    Csv.kt               CSV reader/writer, export builders, import validator/planner
    TimeFmt.kt           timestamp formatting/parsing
    ShareUtil.kt         FileProvider + Android share sheet + ZIP
  location/LocationHelper.kt   one-shot GPS fixes + status
  ui/                    Home, BusStop, InsideBus, Journey, Data, Lists, Import screens + dialogs
```

CSV is **not** the live database. Room/SQLite holds the data; CSV is generated for sharing/backup and parsed on import.

## 2. Database

| Table | Columns |
|---|---|
| `buses` | id, regNo, name, description |
| `bus_stops` | id, name, latitude?, longitude? |
| `routes` | id, routeName, origin, destination (direction = "origin → destination") |
| `observations` | id, busStopId?, busStopName, latitude?, longitude?, accuracy?, busId, routeId, **observedAt** (editable event time), capturedAt (GPS fix time), **recordedAt** (save time, never edited) |
| `journeys` | id, busId, routeId, startedAt, endedAt?, start/end lat, lon, accuracy, recordedAt |
| `journey_stops` | id, journeyId (cascade delete), name, busStopId?, latitude?, longitude?, accuracy?, **eventTime** (editable), recordedAt |

All ids are UUIDs. Timestamps are epoch milliseconds. Renaming a stop only changes `name`; GPS columns are never rewritten.
Routes are stored per direction, so the default **Mangaluru → Karkala** and its reverse are two rows (seeded on first launch, editable, not hard-coded). Adding a route offers to add the reverse too.

## 3. GPS handling

* One-shot `getCurrentLocation(HIGH_ACCURACY)` with a 15 s timeout; falls back to a last-known fix if under 2 minutes old; otherwise the record is saved **without** GPS. A record is never discarded for lack of GPS.
* **+ ADD STOP**: the timestamp is read and the GPS request is started *before* the database write and before the name dialog opens. Typing the name later cannot move the time or location. The location is written to the row when the fix arrives (shown as "Getting location…" until then).
* Indicator: green "GPS available (±n m)", amber "Getting location…", red "GPS unavailable – you can still save".
* No continuous tracking, no background service.

**Permissions:** `ACCESS_FINE_LOCATION` and `ACCESS_COARSE_LOCATION` (Android requires asking for both), requested only when the user taps *Bus Stop* or *Inside Bus*. No internet, no background location, no storage permission (sharing uses a FileProvider; import/export use the system file picker).

**Background limitation:** because there is no background tracking, stops are only located while the app is open and the phone is awake. Automatic background tracking would need a foreground service and `ACCESS_BACKGROUND_LOCATION`; it is left out of v1 as specified.
Fused Location needs Google Play Services (present on nearly all phones; not on some de-Googled ROMs, where GPS would show "unavailable" but recording still works).

## 4. Screens

1. **Home** – clock, big *Bus Stop* and *Inside Bus* buttons, *Send / Share* (all data as ZIP), *My data*, and *Resume journey* if one is unfinished.
2. **Bus Stop wizard** – stop (nearest suggestions + search + add new) → bus (search/add) → direction (search/add) → time (defaults to now, editable) → **SAVE** → *Record another bus* / *Share* / *Done*.
3. **Inside Bus** – bus → direction → **START JOURNEY**.
4. **Journey** – chronological stop cards (name, time, GPS), **+ ADD STOP**, edit name/time, remove, **END JOURNEY**; afterwards a review view with *Send / Share journey*.
5. **My data** – share all, view observations/journeys, manage buses/stops/routes, import CSV, export ZIP to phone.
6. **Lists** – edit/delete with confirmation; share a single observation or journey.
7. **Import** – pick files, preview (new / duplicates / errors per file), confirm.

Deliberate choice: the Inside Bus journey start time and GPS are captured when **START JOURNEY** is pressed (not when the mode is opened), so the start time matches when the trip really began. A GPS warm-up starts when the mode opens.

## 5. CSV

Export produces `buses.csv`, `bus_stops.csv`, `routes.csv`, `observations.csv`, `journeys.csv`, `journey_stops.csv` (UTF-8 with BOM so Excel shows non-English names). Times are ISO-8601 with offset, e.g. `2026-12-09T13:11:05+05:30`.

* observations: `observation_id, date, bus_stop_id, bus_stop, latitude, longitude, gps_accuracy, bus_id, bus_label, route_id, route, direction, observed_time, gps_captured_at, recorded_at`
* journeys: `journey_id, date, bus_id, bus_label, route_id, route, direction, start_time, end_time, start_latitude, start_longitude, start_gps_accuracy, end_latitude, end_longitude, end_gps_accuracy, recorded_at`
* journey_stops: `stop_id, journey_id, sequence, stop_name, bus_stop_id, latitude, longitude, gps_accuracy, recorded_time, saved_at`

**Import** accepts CSVs (several at once) or a ZIP from this app. File type is detected from headers (or file name for simple hand-made lists). It validates headers and every row, skips duplicates (by id; by name for bus/stop/route lists), reports each bad row with its row number, and shows a preview before saving. Files are imported in dependency order (buses, stops, routes, observations, journeys, journey stops), all in one database transaction.

## 6. Sharing

Standard Android share sheet (WhatsApp, Gmail, Bluetooth, Drive…) with files served through a FileProvider. Single observation → one CSV. A journey → two CSVs (journey + its stops). All data → one ZIP. Nothing is deleted after sharing.

## 7. Build and APK

Requirements: Android Studio Koala (2024.1) or newer (JDK 17 is bundled), Android SDK 34, internet for the first Gradle sync.

1. Open the `BusTracker` folder in Android Studio and let Gradle sync. If it asks for a Gradle wrapper, run `gradle wrapper --gradle-version 8.9` in the project folder (the wrapper properties file is already included; the wrapper jar could not be generated offline).
2. **Run on a phone:** enable USB debugging, press ▶.
3. **APK:** `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`, or `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk` (signed with the debug key so it installs directly; use your own keystore for Play Store distribution). In Android Studio: *Build ▸ Build Bundle(s) / APK(s) ▸ Build APK(s)*.
4. Copy the APK to the phone and open it (allow "install unknown apps" for the file manager or WhatsApp).

Dependencies: AGP 8.5.2, Kotlin 2.0.20 (+ Compose compiler plugin, KSP 2.0.20-1.0.25), Compose BOM 2024.09.00, Room 2.6.1, Navigation 2.8.0, Play Services Location 21.3.0. minSdk 26 (Android 8.0), targetSdk 34.

## 8. Version 1.1 additions

* **Duplicate warning (Bus Stop):** on SAVE, if the same bus, direction and stop already has a sighting within ±N minutes (Settings: Off / 2 / 5 / 10, default 5), a popup offers *Add anyway* or *Cancel*. Adding a bus whose registration (or name, when there is no registration) already exists also asks first.
* **Import and merging:** records are matched by id, so re-importing the same file adds nothing. Another person's sightings are added as new rows and appear in time order. Sightings that look like duplicates of existing ones (same bus, direction, stop within the window) are **kept by default** and counted in the preview. *Review them now* lets you skip individual imported rows; *Observations ▸ Check possible duplicates* does the same later on the whole database.
* **Observations are grouped by stop** (collapsible, most recent stop first).
* **Settings:** name, AMOLED black mode, auto stop detection, duplicate window.
* **Greeting:** the app asks for your name on first launch; Home shows "Good evening, <name>" and a one-second hello screen opens the app.
* **Auto stop detection (Inside Bus, off by default):** while a journey is open and the screen is on, GPS is read every ~3 s and the live speed is shown. After the bus has gone above ~15 km/h and then stays under ~5 km/h for 8 s, a banner offers **Add stop**, using the time and GPS from when it stopped. No repeat prompt until it moves again; skipped if you added a stop within a minute of that moment. The screen is kept on during the journey. It stops when the screen is left or the journey ends. A background version would need a foreground service and background-location permission (not included).

## 9. Known limits / next steps

* Not yet compiled or tested on a device (see top).
* Observation edit supports time only; to change the stop/bus/direction, delete and re-record.
* A stop added in Inside Bus before its GPS fix arrives is added to the stop list without coordinates until a later fix fills them.
* Light theme only; English UI only.
