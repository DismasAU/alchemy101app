# Alchemy 101

A personal calorie and macro tracker for Android. One user, no accounts, no ads, and all
data stays on the phone. Built for Australian food labels, so energy is stored in kJ and
can be shown as kJ or Calories.

It is sideloaded as an APK and is not on the Play Store.

## Status

Built in slices. Done so far:

1. Project setup, Room database, daily diary with manual food add, goals, kJ/Calorie toggle.
2. Food search across my foods and the bundled Australian Food Composition Database.

Still to come: barcode scanning with Open Food Facts, recipes and saved meals, weight log
and chart, steps, CSV export and backup/restore, and an optional USDA online fallback.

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
  data/local/    Room entities, DAOs and the database holding the user's data.
  data/afcd/     The bundled, read-only AFCD database.
  data/repo/     Repositories used by the view models.
  di/            Hilt modules.
  ui/            One package per feature: diary, food, goals, more.
app/schemas/     Exported Room schemas, one JSON file per database version.
app/src/main/assets/afcd.db   Bundled AFCD foods, built by tools/afcd/convert_afcd.py.
tools/afcd/      The AFCD conversion script.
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

## Food search

Typing in the search box looks in two places, in this order:

1. **My foods**: foods I created or checked first, then foods used before, latest first.
2. **Australian food database**: generic foods from AFCD, bundled with the app.

Every word typed must match the start of a word in the name, in any order, so
`chick brea` finds "Chicken, breast, lean flesh, raw". Picking an AFCD food copies it into
my foods, where it can be edited and given servings.

## Converting and bundling AFCD

Generic Australian foods ship inside the APK as `app/src/main/assets/afcd.db`, a
read-only SQLite database kept separate from the user's data. The file is committed, so a
normal build needs no extra steps. To rebuild it:

```
pip install openpyxl
python tools/afcd/convert_afcd.py
```

The script downloads the AFCD "Nutrient profiles" Excel file to `tools/afcd/source/`
(git-ignored) if it is not already there, then writes the asset. Use `--source <file>` or
`--url <link>` for a different file. What it does:

- Takes energy (including dietary fibre, as labels do), protein, available carbohydrate
  including sugar alcohols, total fat, fibre, total sugars and sodium.
- Uses the per-100 ml values for foods on AFCD's "Liquids only" sheet and marks them as
  liquids; everything else is per 100 g.
- Creates the tables from Room's exported schema in `app/schemas/`, so the asset always
  matches the `AfcdDatabase` entities. `AfcdAssetTest` opens the asset through Room and
  fails if they drift apart.

For a new AFCD release:

1. Raise `version` and `RELEASE` in `AfcdDatabase`.
2. `./gradlew :app:kspDebugKotlin` to export the new schema.
3. Run the script with the new file, then run the tests.

On the phone, the old copy is replaced automatically when the version rises. Foods
already copied into my foods are not changed.

## Data sources and attribution

- **Australian Food Composition Database, Release 3** (bundled). Food Standards Australia
  New Zealand, [foodstandards.gov.au](https://www.foodstandards.gov.au/science-data/food-nutrient-databases/afcd).
  FSANZ's Release 3 documentation is reported to license it under Creative Commons
  Attribution 3.0 Australia, while an older FSANZ licence page names an
  Attribution-ShareAlike licence; confirm the terms in the "About the Australian Food
  Composition Database" PDF before distributing the app beyond personal use. The data was
  converted as described above. FSANZ does not endorse this app. The same attribution is
  shown on the in-app About screen.

Still to be added, with their attributions:

- Open Food Facts (barcode lookups), Open Database Licence
- USDA FoodData Central (optional online fallback)
