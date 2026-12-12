# SOURCE_NOTES — S.TV+ tablet app

## Identity

| Field | Value |
|---|---|
| App package id | `com.shwet.media.stvplus` |
| Java source package | `com.jio.jioplay.jiotvplustwo` |
| App label | S.TV+ (tablet/touch variant) |
| Version | 6.0.51 (versionCode 6051) |
| minSdk / targetSdk | 21 / 34 |
| Source level | Java 8 (`javac --release 8`), compiled with JDK 17 |

## What kind of app this is

A single-Activity Android app built around **WebView**: the screens are HTML/CSS/JS rendered inside
`android.webkit.WebView` instances, and the Java code supplies the native shell around them —
navigation bars, pills/side bars, overlays, dialogs, offline download UI, and the media player
surface. Media playback (ExoPlayer / MediaPlayer / Jio player objects) is driven through reflection
against prebuilt classes shipped in the base APK.

### "Mode" classes

Every `Claude*.java` file is a feature module — internally called a *mode*. They are **not** Android
components: they are `final` classes of `static` methods that build and attach views to a host
`Activity` (obtained via `ClaudeHome.getActivity()`), and each mode is identified by an integer id
(`ClaudeMode.modeColor(int)`, `ClaudeMode.modeName(int)`).

Rough groupings:

- **Shell / navigation:** `ClaudeHome`, `ClaudeMode`, `ClaudeSideBar`, `ClaudeSidePill`, `ClaudePills`,
  `ClaudeCornerFrame`, `ClaudeCornerGear`, `ClaudeJioBar`, `ClaudeKeyNav`, `ClaudeSwipe`
- **Content modes:** `ClaudeIptv`, `ClaudeJioPad`, `ClaudeOtt`, `ClaudeCinema`, `ClaudeSports`,
  `ClaudeTv`, `ClaudeFeed`, `ClaudeGrid`, `ClaudeWebHub`, `ClaudeWebNav`
- **YouTube / music:** `ClaudeYt`, `ClaudeYtWeb`, `ClaudeYtNative`, `ClaudeOnlineMusic`,
  `ClaudeOfflineMusic`, `ClaudeOfflineVideo`, `ClaudeImPlayer`, `ClaudeVideo`, `ClaudeVideoData`,
  `ClaudeAudioService`
- **Chromium/Cobalt hosting:** `ClaudeCobaltServer`, `ClaudeInbuiltEngine`, `ClaudeApkProvider`
- **Visual layer:** `ClaudeGlass`, `ClaudeGloss`, `ClaudeAdaptive`, `ClaudeBrand`, `ClaudeIcon`,
  `ClaudeIcons`, `ClaudeImg`, `ClaudeLogo`, `ClaudeOrb`, `ClaudeDomeDrawable`, `ClaudeWarm`,
  `ClaudeCosmos`, `ClaudeWheel`, `ClaudeForm`, `ClaudeDialog`, `ClaudeJustText`, `ClaudeHand`
- **Data / system:** `ClaudeData`, `ClaudeMem`, `ClaudeFileOps`, `ClaudeStats`, `ClaudeSecurity`,
  `ClaudePathParser`, `ClaudePluginManager`, `ClaudeHookInstrumentation`, `ClaudeHwCheck`,
  `ClaudeLevel`, `ClaudeLife`, `ClaudeIntro`, `ClaudeVoice`, `ClaudeWeather`, `ClaudeAirtel`,
  `ClaudeJioDbg`, `ClaudeJioGuide`, `ClaudeHowTo`, `ClaudeAutoTest`, `TestHiddenApi`

## How the real build works (`build_tablet.ps1`)

The project root is `E:\APP\STVPlus\Tablet_Touch\`. The script is **not** Gradle-based:

1. **javac** — all sources under `Source\claude_java` are compiled:
   `javac -encoding UTF-8 --release 8 -nowarn -cp "<tools>\android-34.jar;<root>\prebuilt_classes" -d _work\classes @sources.txt`
   (JDK 17 from `C:\Program Files\Microsoft\jdk-17.0.21.21-hotspot`.)
2. **prebuilt classes** — `prebuilt_classes\*` is copied into the output tree (reflection targets /
   helper classes that are not part of this source export).
3. **d8** — `classes.jar` is dexed with `com.android.tools.r8.D8 --min-api 21`; output must be a
   single `classes.dex` (multidex is treated as an error).
4. **repack** — `classes.dex` becomes `classes7.dex` and `fast_repack.ps1` swaps it into
   `Base\Tablet_Release.apk.bak`, bundling runtime APKs/assets.
5. **sign** — `uber-apk-signer.jar` with `Base\stv_release.jks` (alias `stvplus`), then optionally
   `adb install` and `cmd package compile -m speed -f com.shwet.media.stvplus`.

Tools live in `E:\APP\STVPlus\TV_Remote\Tools` (`android-34.jar`, `d8.jar`, `uber-apk-signer.jar`).
Because step 1 compiles only `*.java` and step 2 supplies the rest, **any new code must compile
against the android-34 stub plus `prebuilt_classes`** — adding modern libraries will break the build.

## Largest sources (this bundle)

| File | Size |
|---|---|
| `ClaudeMode.java` | ~592 KB (about 607,000 bytes) |
| `ClaudeYtWeb.java` | ~332 KB |
| `ClaudeX.java` | ~303 KB |
| `ClaudeSet.java` | ~298 KB |
| `ClaudePills.java` | ~296 KB |
| `ClaudeYtNative.java` | ~230 KB |
| `ClaudeVideoData.java` | ~206 KB |
| `ClaudeHome.java` | ~205 KB |
| `ClaudeData.java` | ~197 KB |
| `ClaudeWebHub.java` | ~171 KB |

## Warnings for AI editors

- These are **decompiled / merged sources that were edited directly in place** (mostly by AI agents).
  There was never an original Gradle project. Formatting, import order and blank-line runs are
  irregular; large blocks of the big files are generated/duplicated UI code.
- **`ClaudeMode.java` is enormous** (~600 KB). Never rewrite or reformat it wholesale; edit small,
  targeted regions. Many other classes call into it (`modeColor`, `modeName`, player helpers).
- Class names and method signatures are load-bearing: the code is reached from the APK's original
  manifest/activities and via **reflection** (`Class.forName`, method lookup on ExoPlayer/Jio player
  objects). Renaming classes or public/package-private static methods will break runtime behaviour
  without any compile error.
- Keep the **Java 8 language level**. No records, `var`, switch expressions, text blocks, or APIs
  newer than the Android 21 framework unless guarded by reflection.
- Some `R.*` references exist; resource ids come from the base APK's resources, not from this folder.
- The manifest here is a placeholder — do not regenerate activities/services from it.

## Excluded from this bundle

`.bak*` backups, `.apk` / `.idsig` files, `.dex`, `.class`, `.jar` / `.aar`, `.jks`, images, videos,
`_work` build output, prebuilt runtime APKs, and JS asset bundles. Everything here is text.
