# ShuttleSpot

An Android app that helps Universitas Multimedia Nusantara (UMN) students follow their campus shuttle, and gives drivers the tools to run each trip. It is built with Kotlin and Jetpack Compose, and backed by Supabase.

Passengers pick a route and stop, follow the bus on a map and confirm that they plan to board. Drivers run the trip stop by stop, see how many passengers are waiting, and post announcements to their route.

> Student team project. The app's interface is in Indonesian.

## Screenshots

| Choose a route | Track the bus | Driver home | Driver trip |
| --- | --- | --- | --- |
| <img src="docs/demo/screenshots-hki/08_route.png" width="200" alt="List of shuttle routes to choose from"> | <img src="docs/demo/screenshots-hki/13_tracker.png" width="200" alt="Map with the route, its stops and the trip status"> | <img src="docs/demo/screenshots-hki/27_driver_home.png" width="200" alt="Driver home with announcements, trip status and stop progress"> | <img src="docs/demo/screenshots-hki/30_driver_sheet.png" width="200" alt="Driver trip screen with waiting and boarded passenger counts"> |

[Watch the live tracking demo](docs/demo/ShuttleSpot-realtime-tracker-demo.mp4)

## Features

**Passengers**

- Sign up and sign in with a `@student.umn.ac.id` email, including email confirmation and password reset
- Choose a route, a pickup stop and a destination, with timetables and a map preview
- Follow the bus on a live map with stop progress and trip status
- Confirm that you plan to board, even while offline, then confirm once you are on the bus
- Get push notifications for announcements on your route

**Drivers**

- Sign in with a phone number and password, and change the temporary password on first sign-in
- Start a trip, move through the stops and finish with a trip summary
- Share location through a foreground service during a trip
- See waiting and boarded passenger counts for each stop
- Send announcements to passengers on the route

## Tech stack

| Area | Tools |
| --- | --- |
| UI | Kotlin, Jetpack Compose, Material 3, Navigation Compose |
| State | ViewModel, coroutines, `StateFlow` |
| Dependency injection | Hilt |
| Local data and sync | Room, WorkManager |
| Backend | Supabase Auth, Postgres, Realtime, Edge Functions |
| Maps and location | MapLibre with OpenStreetMap, Fused Location Provider |
| Push notifications | Firebase Cloud Messaging |
| Tests | JUnit, coroutines test, Compose UI test, pgTAP |

## Architecture

```text
Compose screen -> ViewModel -> Repository -> Room (local) + Supabase (remote)
```

The app is a single Gradle module, organised by package:

```text
app/src/main/java/com/beg/shuttlespot/
├── core/         Models, shared UI components, theme, notifications
├── data/         Room, Supabase, location, repositories, sync
├── di/           Hilt modules
├── feature/      Auth, passenger, driver and shared shell screens
└── navigation/   Navigation graphs and role checks
supabase/         Migrations, seed data, Edge Function, database tests
```

Some design choices:

- **Offline outbox:** route choices, boarding confirmations and GPS samples are saved in Room first. WorkManager sends them when there is a connection, with a limit on retries.
- **Safe retries:** boarding confirmations and GPS samples carry an idempotency key, so sending one twice does not create a duplicate.
- **Live tracking:** passengers receive trip and location changes through Supabase Realtime. The app writes them to Room, and the screens read from there.
- **Server-side rules:** Row Level Security limits what each role can read. Trip, boarding and location changes go through Postgres functions that identify the user from their session.

See [docs/architecture.md](docs/architecture.md) for more detail.

## Getting started

### Requirements

- A recent version of Android Studio that supports Android Gradle Plugin 9.4
- JDK 17
- Android SDK 37, and a device or emulator running Android 8.1 (API 27) or later
- A Firebase project, because the build needs its config file

### 1. Clone the project

```bash
git clone https://github.com/jesselynevy/ShuttleSpot.git
cd ShuttleSpot
```

### 2. Add `google-services.json`

This file is not in the repository, and the build fails without it.

1. In the [Firebase console](https://console.firebase.google.com/), create a project.
2. Add an Android app with the package name `com.beg.shuttlespot.debug`.
3. Download `google-services.json` and put it in the `app/` folder.

To build the `secondary` flavor as well, also register `com.beg.shuttlespot.alt.debug`. That flavor lets you install a second copy of the app on one device, for example to use a passenger and a driver account side by side when connected to Supabase.

### 3. Create `local.properties`

Create this file in the project root. Android Studio may have already added it with your `sdk.dir`, in which case keep that line. To run with demo data and no backend, add:

```properties
USE_DEMO_DATA=true
USE_DEMO_GPS=true
```

### 4. Run the app

Select the `primaryDebug` build variant in Android Studio and press Run, or install it from a terminal:

```bash
./gradlew installPrimaryDebug
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

In demo mode, sign in with one of these sample accounts:

| Role | Sign-in | Password |
| --- | --- | --- |
| Passenger | `jimmy.donaldson@student.umn.ac.id` | `enterpassword` |
| Driver | `081234567890` | `driverpassword1` |

### Connect to Supabase (optional)

1. Create a Supabase project and apply the migrations in `supabase/migrations`.
2. Update `local.properties`:

   ```properties
   SUPABASE_URL=https://your-project.supabase.co
   SUPABASE_ANON_KEY=your-publishable-key
   USE_DEMO_DATA=false
   USE_DEMO_GPS=true
   ```

   `USE_DEMO_GPS=true` simulates the bus moving along its route. Set it to `false` to use the driver's real location.
3. Create driver accounts with `scripts/provision-driver.ps1`.
4. For push notifications, follow the [Edge Function setup](supabase/functions/send-announcement-push/README.md).

Never put a Supabase service-role key in the app or commit it.

## Tests

```bash
./gradlew testPrimaryDebugUnitTest          # Unit tests
./gradlew connectedPrimaryDebugAndroidTest  # Needs a device or emulator
```

The unit tests cover ViewModels, repositories, input validation, authentication errors and outbox retries. Database tests for access rules and driver trips are in `supabase/tests`.

## Current limitations

- The ETA is a simple estimate based on progress between two stops. It does not use traffic or bus speed.
- Location sharing does not resume by itself if the driver's app restarts during a trip.
- Trip duration and punctuality are not recorded yet, so the trip summary shows them as unavailable.
- There are no screens for operations staff.

## My contribution

This was a team project. I ([@jesselynevy](https://github.com/jesselynevy)) wrote most of the commits and a large share of the tests. A teammate built most of the live GPS tracking.
