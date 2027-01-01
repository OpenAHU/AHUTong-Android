---
name: ahutong-plugin-dev
description: >-
  Guides development of AHUTong plugins under :core:plugin-api (AHUP v4 / Plugin API 2),
  :core:plugin-platform, host plugin loading (PluginRegistry/AhupInstaller/RuntimePluginLoader/
  H5Plugin/PluginDataSources), the plugin-side SDK in plugin-sdk/, and built-in plugin modules
  like :feature:circle. Use when modifying plugin contracts, ClassLoader isolation, capability
  checks, H5 bridge, packaging .ahup bundles, or plugin ProGuard rules.
---

# AHUTong Plugin Development (AHUP v4 / Plugin API 2)

Host and plugins share ONE thing: the contract. No per-plugin keep lists, no extra loader. Three plugin kinds ride the same `.ahup` container: declarative (`page.json`, rendered by the host), H5 (`h5.zip`, host WebView + `window.ahutong` bridge), native (`plugin.apk`, in-process View, plugin bundles ALL its dependencies). `scripts/pack_ahup.py` builds all three; `docs/plugins.md` is the author-facing guide.

## Binary & Contract Boundary (`:core:plugin-api`)

1. `:core:plugin-api` must have **zero third-party dependencies**. Contract signatures may only use JDK types, Android framework types (`Context`, `View`, `Bitmap`, `Uri`, `Bundle`), and `com.ahu.ahutong.core.plugin.*` types.
2. Never put Kotlin lambdas (`FunctionN`), `kotlin.Result`, Coroutines (`suspend` / `Flow`), OkHttp, Compose (`@Composable`), or `androidx.lifecycle` types in public signatures; use SAM/callback interfaces (`PluginUriCallback`, `PluginBooleanCallback`, `PluginBitmapCallback`, `PluginScheduleCallback`, ...). No default parameters either (`$default` methods are an extra cross-loader resolution surface).
3. UI boundary is `AhuPlugin.createContentView(context, host): View`. Native pages extend `PluginActivity` (system Views) or copy `plugin-sdk/PluginComposeActivity.kt` (Compose). Additive changes keep `PLUGIN_API_LEVEL = 2`; removing/renaming a public member requires a bump.
4. Keep `core/plugin-platform/build.gradle.kts` aligned with `gradle/libs.versions.toml` (Compose BOM, Kotlin stdlib, Coroutines, Coil).

## Capabilities, Data & Trust Tiers

1. `PluginCapability`: SCHEDULE_READ / EXAM_READ / GRADE_READ / CARD_READ / CHAOXING_READ / PROFILE_READ / NETWORK / PLUGIN_STORAGE / CAMERA / PICK_IMAGE. `restrictedLocalCapabilities` (EXAM, GRADE, CARD, CHAOXING, PROFILE) are **never granted to locally imported packages**, only to catalog + team-signed ones; the rule lives in one place (`PluginAccess.kt`) and applies to native and H5 alike.
2. Data reads go through `PluginDataSources` (one implementation, two doors: native `PluginHostServicesImpl.service(...)` and the H5 bridge). Cache first, fetch when stale (10 min; 2 min after an error), silent re-login only, three-state `PluginSnapshot` (data / empty / error+reason); a failed fetch may return stale cache but must be flagged `fromCache`.
3. Never expose: 学号, 宿舍, 支付码, 邮件, 短信, session cookies, clipboard reads, or any write operation. `PROFILE_READ.pluginUserId` is an HMAC(pluginId, account) pseudonym.
4. `host.storage()` is plaintext app-private storage; credentials (tokens, pickup ids, third-party passwords) go through `host.secureStorage()` — same `PluginStorage` API over a Keystore-encrypted box `SecureBoxStore.userBox("plugin:<id>:<subject>")`, key index kept in the plugin's `secure_index` prefs so `clear()` and `cleanupPluginData` can wipe it. H5: `secureGet/secureSet/secureRemove/secureClear`.
5. HTTP is a bare client: HTTPS 443 only, `domains` whitelist (mandatory with NETWORK in v4), no redirects, 8 MiB response cap, no campus cookies.

## Isolation & Loading

1. `PluginClassLoader` delegates `com.ahu.ahutong.core.plugin.*` and boot packages parent-first, everything else child-first, never falls back to the host for library namespaces (`androidx.*`, `kotlin.*`, `kotlinx.*`, `com.google.*`, `org.jetbrains.*`, `org.intellij.*` → `ClassNotFoundException`), and serves `META-INF/services/` from the plugin only (the host's R8-rewritten providers must never leak into a plugin's ServiceLoader).
2. `PluginContextWrapper` isolates files/prefs per plugin + account (`ahup_plugins/<id>/<subject>/`, prefs `ahup.<len>.<id>.<subject>.<name>`); its **base must be the host Activity** so plugin dialogs/popups get a window token. `getApplicationContext()` returns the wrapper itself.
3. `PluginResources` uses `PackageManager.getResourcesForApplication`; hidden `AssetManager.addAssetPath` is only a fallback.
4. Discovery (`RuntimePluginLoader.loadAll`) never loads plugin classes or runs constructors; `open()` re-verifies the payload (`AhupInstaller.verifiedContent`) and checks the entry's meta/capabilities against the manifest.
5. H5 packages: `H5Package.validate/extract` (root `index.html`, relative paths only, zip ≤25 MB, expanded ≤64 MB, file ≤16 MB, ≤2000 entries). `H5PluginShell` loads `file://`, blocks remote and sub-frame navigations, confirms external links, pauses media on ON_STOP, injects the Promise shim with `WebViewCompat.addDocumentStartJavaScript`, and gates every bridge call through `PluginHostServicesImpl.readSnapshot`/`granted`. Bridge rules learned on device: `@JavascriptInterface` parameters must be non-null `String`/primitives (JS `null` and Kotlin `String?` never match → "Method not found"); all async calls go through the single `call(json)` entry (`{"m","id","o"}`) and come back via `__resolve(id, json)`; the shim probes the bridge with `apiLevel()` before setting `__ready`. The `H5Plugin` logcat tag carries the whole page/bridge trace.

## Packaging & R8

1. `AhupInstaller` requires format 3–4; `readZip` accepts exactly `manifest.json` + (`page.json` | `h5.zip` | `plugin.apk`) + `icon.png`. Local imports may be self-signed or unsigned (per-package digest trust); online packages must be TRUSTED (pinned fingerprint or the host APK's own signer).
2. Host `app/proguard-rules.pro` keeps ONLY `com.ahu.ahutong.core.plugin.**` and `AhuPlugin` zero-arg constructors. Do not add Compose/Kotlin keep lists for individual plugins — plugins bundle their own copies.
3. Plugin authors must pass the contract's `classes.jar` to R8 as `-libraryjars` (AGP does not hand `compileOnly` deps to R8; overrides of contract defaults get stripped → `AbstractMethodError`). See `plugin-sdk/README.md`.
4. Never hardcode personal SDK/JDK paths or keystore secrets in packaging scripts or Gradle tasks.

## Verification

```powershell
.\gradlew.bat --no-daemon :app:testDebugUnitTest --tests "com.ahu.ahutong.ui.plugin.*"
.\gradlew.bat --no-daemon :feature:circle:testDebugUnitTest
python -B scripts/pack_ahup.py --demo-h5 dist/ahup/quickstart-h5.ahup   # then import on a device
.\gradlew.bat --no-daemon :app:assembleRelease -x lintVitalAnalyzeRelease -x lintVitalReportRelease -x lintVitalRelease
```

If contract keep rules in `app/proguard-rules.pro` changed, confirm in `mapping.txt` that every `com.ahu.ahutong.core.plugin.*` class maps to itself and that `H5PluginBridge`'s `@JavascriptInterface` methods keep their names.
