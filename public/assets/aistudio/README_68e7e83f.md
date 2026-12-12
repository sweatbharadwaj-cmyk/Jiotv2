# S.TV+ (Tablet) — source-only export for AI-assisted editing

This folder is a **source-only export** (no APKs, DEX, JARs, images, videos or build outputs) of the
S.TV+ tablet app, packaged so it can be dropped into AI tooling (Google AI Studio, Anti Gravity, etc.)
for reading and editing.

- **App package id:** `com.shwet.media.stvplus`
- **Java source package:** `com.jio.jioplay.jiotvplustwo`
- **Version:** 6.0.51
- **Source level:** Java 8 language level (`javac --release 8`), compiled with JDK 17
- **Platform:** Android, `minSdk 21`, `targetSdk 34`
- **UI model:** Android **WebView-based** app — most screens are HTML/JS loaded into WebView
  instances, wrapped by Java "mode" classes that build native chrome (bars, pills, overlays,
  players) around them.

## What is in here

```
README.md
build.gradle
settings.gradle
gradle.properties
package.json
src/main/AndroidManifest.xml          partial placeholder (see note below)
src/main/java/com/jio/jioplay/jiotvplustwo/*.java   73 files, the live app sources
docs/SOURCE_NOTES.md                  build flow, big files, editing warnings
```

## Important: the Gradle files are only a convenience skeleton

`build.gradle`, `settings.gradle` and `gradle.properties` are a **minimal, valid Groovy-DSL skeleton**
so that IDE/AI tooling understands the project shape. They are **not** how this app is built.

The **real build is `build_tablet.ps1`** (kept outside this bundle, in the original project root):

1. `javac -encoding UTF-8 --release 8` over all `*.java` → `.class`
2. `d8 --min-api 21` → `classes.dex`
3. dex injected into the base APK by `fast_repack.ps1`
4. signed with `uber-apk-signer` using `Base\stv_release.jks`

There is **no Gradle build** in the real pipeline. Do not add Gradle-only dependencies and expect them
to resolve — the project compiles against `android-34.jar` plus a `prebuilt_classes` folder.

## AndroidManifest.xml note

The real manifest only exists as **compiled binary AXML** (`Base\AndroidManifest_v6051.xml` and
`Base\AndroidManifest_clean.xml`). It was intentionally **not** decoded or copied. The manifest in
`src/main/AndroidManifest.xml` is a **partial placeholder** that records the known package id and SDK
levels only. Treat it as documentation, not as a buildable manifest.

## Caveat

These are **decompiled / merged sources that have been edited directly** (not reconstructed from an
original Gradle project). Formatting is irregular, some imports are unused, and there are very large
single-file classes. See `docs/SOURCE_NOTES.md` before restructuring anything.
