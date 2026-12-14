# Alchemy 101

A personal calorie and macro tracker for Android. One user, no accounts, no ads, and all
data stays on the phone. Built for Australian food labels, so energy is stored in kJ and
can be shown as kJ or Calories.

It is sideloaded as an APK and is not on the Play Store.

## Summary

Version 0.4.1. What the app does today:

- **Diary.** One page per day, split into Breakfast, Lunch, Dinner and Snacks. A ring shows
  the energy left against the day's goal, with protein, carbs and fat bars beside it. Swipe
  or use the arrows to change day; tap the date to return to today.
- **Bottom bar.** Diary and More at the ends, with **Scan** and **Add** in the middle. Both
  log to the day on screen and guess the meal from the time.
- **Food search.** My own foods first, then about 1,600 generic foods from the bundled
  Australian Food Composition Database, both offline. Open Food Facts is searched only
  when asked.
- **Barcode scan.** The camera reads the barcode, the app looks it up on the phone and
  then on Open Food Facts, and the product opens ready to log. Unknown products are added
  from the label and scan straight in next time.
- **Servings.** Log by grams or millilitres, or by a named serving such as "1 slice".
- **Recipes and saved meals.** Recipes are built from ingredients and logged by the
  serving or by weight. A saved meal logs several foods with one tap.
- **Copying.** Copy a meal from the day before, any recent meal, or a whole day, with Undo.
- **Goals.** Daily energy and protein targets, with optional carbs and fat.
- **kJ or Calories.** One switch changes every screen.

Not built yet: weight log with a trend chart, steps, CSV export, backup and restore, and
an optional USDA online fallback. Until backup exists, the only copy of the data is the
one on the phone.

Left out on purpose, but designed so they can be added: Health Connect sync, a home screen
widget, photo or voice logging, recipe import from a link, fasting timer, water tracking,
adaptive targets, cloud sync and micronutrient dashboards.

## Install on a phone

1. Download `alchemy101-<version>.apk` from the repository's **Releases** page onto the
   phone.
2. Open it and allow the browser or file manager to install unknown apps when asked.
3. To update later, install the newer APK over the top. The data is kept.

The APK is built for 64-bit ARM phones (`arm64-v8a`) on Android 8.0 or newer. Every
release must be signed with the same key (see Signing), or Android refuses the update.

## Build history

| Version | What it added |
|---|---|
| 0.1.0 | Project setup, Room database, diary with manual food add, goals, kJ/Calorie switch |
| 0.2.0 | Food search and the bundled Australian Food Composition Database |
| 0.3.0 | Barcode scanning, Open Food Facts lookups and search, add-from-label form |
| 0.4.0 | Recipes, saved meals, copying a previous day or meal |
| 0.4.1 | Scan and add moved into the bottom bar; restyled diary, search and More screens |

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
5. Commit, tag the commit `v<versionName>`, and attach the APK to a GitHub release:

   ```
   git tag v0.4.1
   git push origin main --tags
   gh release create v0.4.1 app/build/outputs/apk/release/app-release.apk#alchemy101-0.4.1.apk --title "Alchemy 101 0.4.1" --notes "..."
   ```

## Project layout

```
app/src/main/java/io/github/dismasau/alchemy101/
  domain/        Pure Kotlin: nutrition maths, enums. No Android imports.
  data/local/    Room entities, DAOs and the database holding the user's data.
  data/afcd/     The bundled, read-only AFCD database.
  data/off/      Open Food Facts client and the mapping from its JSON.
  data/repo/     Repositories used by the view models.
  di/            Hilt modules.
  ui/            One package per feature: diary, food, scan, recipe, meal, goals, more.
app/schemas/     Exported Room schemas, one JSON file per database version.
app/src/main/assets/afcd.db   Bundled AFCD foods, built by tools/afcd/convert_afcd.py.
tools/afcd/      The AFCD conversion script.
app/src/test/    Unit tests, including Room DAO tests run on the JVM with Robolectric.
```

Stack: Kotlin, Jetpack Compose (Material 3, dark only), MVVM with repositories, Hilt,
coroutines and Flow, Room, Retrofit with kotlinx.serialization, CameraX and ML Kit barcode
scanning. Minimum Android 8.0 (API 26).

## Data rules

- Nutrients are stored per 100 g, or per 100 ml for liquids. Energy is stored in kJ only;
  Calories are calculated for display (1 Cal = 4.184 kJ).
- Each diary entry stores a snapshot of its name, weight and nutrients. Editing or
  removing a food later never changes past days.
- Goals apply from the day they are saved. Earlier days keep the goals they had.
- Recipes and saved meals are the opposite of the diary: they hold links to foods, not
  snapshots, so their totals always use each food's current values.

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

Those two are searched as you type and work offline. A third source is only used when
asked for, by tapping **Search Open Food Facts** at the end of the results:

3. **Open Food Facts**: packaged products, Australian ones first, then worldwide if none
   match. Picking one saves it to my foods.

## Recipes, saved meals and copying

The add-food screen switches between **Foods**, **Recipes** and **Meals**.

- **Recipes** are built from ingredients, each an amount of one of my foods. The editor
  shows whole-recipe and per-serving totals as ingredients are added. A recipe is logged by
  the serving, or by grams too when its optional cooked weight has been entered. Deleting a
  recipe archives it, so diary entries and saved meals that use it keep working.
- **Saved meals** are named combinations of foods and recipes. Create one from the diary:
  the menu on a meal has **Save as a meal**. Tapping a saved meal logs everything in it at
  once. The pencil opens it to rename it, change amounts, add foods or delete it.
- **Copying**: the menu on each diary meal copies the same meal from the day before, or
  any recent meal from a list. An empty day offers to copy the whole day before. Every copy
  can be undone from the message that follows it.

Copies and saved meals are worked out again from the food or recipe as it is at that
moment, so a correction made since then carries through. If the food, recipe or serving is
gone, a copy falls back to the old entry's own numbers or weight.

## Barcode scanning

The barcode button in the bottom bar (and on the add-food screen) opens the camera. EAN-13,
EAN-8, UPC-A and UPC-E are read on the phone by ML Kit, whose model is bundled in the APK.

1. The barcode is looked up in my foods first. This works offline, so anything scanned
   before logs without a connection.
2. Otherwise it is looked up on Open Food Facts. A product found there is saved to my
   foods, marked unverified, and opened ready to log with its per-100 g numbers shown for a
   check against the label. Editing a food marks it verified.
3. If Open Food Facts does not have it, or lists it without nutrition, **Add from label**
   opens the new-food form with the barcode filled in, so it scans straight in next time.

A barcode can also be typed. UPC-A codes are stored with a leading zero so they match
their EAN-13 form.

### Permissions and privacy

The app declares two permissions: `INTERNET`, used only for Open Food Facts, and `CAMERA`,
requested the first time the scanner is opened. Requests to Open Food Facts carry the
barcode or the search words and a `User-Agent` of `Alchemy101/<version> (Android; personal
app)`; it holds no contact details. To add one, as Open Food Facts prefers, edit
`USER_AGENT` in `data/off/OpenFoodFacts.kt`.

ML Kit would otherwise add the `ACCESS_NETWORK_STATE` permission and upload usage
statistics to Google. `AndroidManifest.xml` removes that permission and the upload
backend, so nothing is sent.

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
- **Open Food Facts** (online barcode lookups and search), [openfoodfacts.org](https://world.openfoodfacts.org).
  The database is made available under the [Open Database Licence (ODbL) v1.0](https://opendatacommons.org/licenses/odbl/1-0/)
  and its individual contents under the [Database Contents Licence](https://opendatacommons.org/licenses/dbcl/1-0/).
  Products looked up are stored in the app's own database on the phone. The data is
  crowd-sourced and is treated as unverified until checked against the label. The
  attribution is shown on the in-app About screen.
- **Google ML Kit Barcode Scanning** reads barcodes on the device.

Still to be added, with its attribution:

- USDA FoodData Central (optional online fallback)
