# Alchemy 101

A personal calorie and macro tracker for Android. One user, no accounts, no ads, and all
data stays on the phone. Built for Australian food labels, so energy is stored in kJ and
can be shown as kJ or Calories.

It is sideloaded as an APK and is not on the Play Store.

## Status

Built in slices. Done so far:

1. Project setup, Room database, daily diary with manual food add, goals, kJ/Calorie toggle.

Still to come: food search with the bundled Australian database (AFCD), barcode scanning
with Open Food Facts, recipes and saved meals, weight log and chart, steps, CSV export and
backup/restore, and an optional USDA online fallback.

## Requirements

- JDK 17 or newer (JDK 21 works)
- Android SDK with platform 36 and build-tools 36
- A `local.properties` file in the project root pointing at the SDK:

  ```properties
  sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
  ```

Gradle itself comes from the wrapper (`gradlew`), so nothing else needs installing.

## Build and install

All commands run from the project root. On Windows PowerShell use `.\gradlew`.

| Task | Command |
|---|---|
| Run all unit tests | `./gradlew :app:testDebugUnitTest` |
| Build the signed release APK | `./gradlew :app:assembleRelease` |
| Build the debug APK | `./gradlew :app:assembleDebug` |

The release APK is written to `app/build/outputs/apk/release/app-release.apk`. Install it
over USB with:

```
adb install -r app/build/outputs/apk/release/app-release.apk
```

`-r` updates the app in place and keeps its data. With two phones plugged in, add
`-s <serial>` (serials are listed by `adb devices`).

The debug build has the id `io.github.dismasau.alchemy101.debug`, so it installs next to
the release build with its own separate data.

## Signing

Release builds are signed with a key kept outside the repository. The build reads
`keystore.properties` in the project root (git-ignored):

```properties
storeFile=C:/path/to/alchemy101-release.jks
storePassword=...
keyAlias=alchemy101
keyPassword=...
```

To create a key from scratch:

```
keytool -genkeypair -keystore alchemy101-release.jks -storetype PKCS12 -alias alchemy101 -keyalg RSA -keysize 4096 -validity 36500
```

**Back up the keystore and its password.** Android only accepts an update signed with the
same key. If the key is lost, the app must be uninstalled before a new build can be
installed, and uninstalling deletes its data.

Without `keystore.properties` the release build still assembles but is unsigned and
cannot be installed.

## Releasing an update

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. If the database schema changed, add a migration (see below).
3. `./gradlew :app:testDebugUnitTest :app:assembleRelease`
4. `adb install -r app/build/outputs/apk/release/app-release.apk`

## Project layout

```
app/src/main/java/io/github/dismasau/alchemy101/
  domain/        Pure Kotlin: nutrition maths, enums. No Android imports.
  data/local/    Room entities, DAOs and the database.
  data/repo/     Repositories used by the view models.
  di/            Hilt modules.
  ui/            One package per feature: diary, food, goals, more.
app/schemas/     Exported Room schema, one JSON file per database version.
app/src/test/    Unit tests, including Room DAO tests run on the JVM with Robolectric.
```

Stack: Kotlin, Jetpack Compose (Material 3, dark only), MVVM with repositories, Hilt,
coroutines and Flow, Room. Minimum Android 8.0 (API 26).

## Data rules

- Nutrients are stored per 100 g, or per 100 ml for liquids. Energy is stored in kJ only;
  Calories are calculated for display (1 Cal = 4.184 kJ).
- Each diary entry stores a snapshot of its name, weight and nutrients. Editing or
  removing a food later never changes past days.
- Goals apply from the day they are saved. Earlier days keep the goals they had.

## Database migrations

The database must never be wiped by an update. When an entity changes:

1. Raise `version` in `AppDatabase`.
2. Add a `Migration(old, new)` to `AppDatabase.MIGRATIONS`.
3. Build once so Room writes the new schema JSON to `app/schemas/`, and commit it.
4. Add a migration test using `MigrationTestHelper`.

Destructive fallback is not enabled, so a missing migration crashes on launch rather than
deleting data.

## Data sources and attribution

None are bundled yet. As each is added, its licence and attribution will be recorded here
and on the in-app About screen:

- Open Food Facts (barcode lookups), Open Database Licence
- FSANZ Australian Food Composition Database (generic Australian foods)
- USDA FoodData Central (optional online fallback)
