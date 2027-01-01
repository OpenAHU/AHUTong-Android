# 宿主设计套装（可选）

让插件页面跟宿主长得一样：**Material / Miuix / LiquidGlass / RadiantUI** 四套，由用户在宿主里的设置决定，插件也可以自己固定一套。**不想要主题的插件不要引这里的任何东西**——不引就零体积、零依赖。

这是把宿主的 `core:designsystem` 原样打成 AAR，**打进插件自己的 `plugin.apk`**（不是共享宿主的类；宿主和插件的 Compose 在不同类加载器里，只能这样）。

## 1. 加依赖

两个 AAR（仓库里 `./gradlew :core:designsystem:assembleRelease :core:model:assembleRelease` 产出 `designsystem-release.aar` / `model-release.aar`，SDK 包里改名为 `ahutong-designsystem.aar` / `ahutong-model.aar`）放进 `app/libs/`，`app/build.gradle.kts` 加：

```kotlin
    implementation(files("libs/ahutong-designsystem.aar"))
    implementation(files("libs/ahutong-model.aar"))
    // 设计系统的运行时依赖，版本必须和宿主一致，不要升级
    implementation("androidx.compose.material:material-icons-extended")   // 走你已有的 compose-bom
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("top.yukonga.miuix.kmp:miuix-android:0.7.2")
    implementation("io.github.kyant0:backdrop:1.0.0")
    implementation("io.github.kyant0:capsule:2.1.1")
    implementation("com.github.Kyant0:Monet:0.1.0-alpha03")
```

Monet 在 JitPack，`settings.gradle.kts` 的 `dependencyResolutionManagement.repositories` 里加一行 `maven { url = uri("https://jitpack.io") }`。

版本对照（宿主 `libs.versions.toml`）：compose-bom 2025.10.01 · core-ktx 1.17.0 · miuix 0.7.2 · backdrop 1.0.0 · capsule 2.1.1 · monet 0.1.0-alpha03。

体积：R8 后按用量保留，实测只用了 `AppButton` + 主题根的插件比不带多 **约 260 KB**；用到 LiquidGlass 组件时 backdrop / capsule 才会被留下。

## 2. 用法

把 `PluginTheme.kt` 复制进工程（包名 `com.ahu.ahutong.pluginsdk`），入口这样写：

```kotlin
class MyPlugin : PluginComposeActivity() {
    // ...
    @Composable override fun Content() {
        PluginTheme(host) {                 // 跟随用户在宿主里选的套装、配色、明暗、触感
            MyScreen()
        }
    }
}
```

`PluginTheme` 内部就是设计系统的 `AHUTheme(AhuThemeConfig)`：`LocalAppUiTheme`、`LocalComponentPack`、`LocalTonalPalettes`、`LocalAppHapticsEnabled` 都已设好，直接用 `com.ahu.ahutong.ui.components` 里的组件——`AppButton`、`AppCard`、`AppSectionCard`、`AppTextField`、`AppSearchField`、`AppToggle`、`AppSlider`、`AppFilterChip`、`AppCircularProgressIndicator`、`AppFloatingActionButton`、`AppModalBottomSheet`、`AppDialog`、`AppHeaderIconButton`、`AppHeaderPillButton`、`AppTitleIconButton`、`AppSkeleton`，以及设置行 `SettingsActionRow` / `SettingsToggleRow` / `SettingsInfoRow`……它们会按当前套装自动切 Material / Miuix / LiquidGlass 实现。想自己写 Material3 页面只借配色，读 `MaterialTheme.colorScheme` 即可。

**固定一套不跟宿主**：`PluginTheme(host, PluginThemeStyle(uiTheme = "miuix", themeMode = "light"))`。`uiTheme` 取 `material` / `miuix` / `liquid_glass` / `radiant_ui`，未知值回退 Material。

`host.themeStyle()` 返回的就是用户设置的四个原值：`uiTheme`、`themeColorHex`（`default` 或 `#RRGGBB`）、`themeMode`（`follow_system` / `dark` / `light`）、`hapticFeedback`。

## 3. 边界

- **LiquidGlass 只糊插件自己页面里的内容**：插件是独立的 Compose 根，看不到宿主背景。要在自己的背景上做玻璃效果，照宿主的做法用 `com.kyant0.backdrop` 的 `rememberLayerBackdrop()` + `drawBackdrop`；`LocalIsLiquidGlassEnabled` 判断当前是否开启。
- `AppPageScaffold`、`AppPageHeader`、`SettingsBackdropContainer`、`SettingsPageLayout`、`SettingsPageHeader` 是宿主页面专用的（带标题栏、返回、设置页布局），插件有自己的宿主标题栏，**不要用**；`AHUTheme` 自带一个透明 `MiuixScaffold` 作为弹层宿主，这个会在。
- 不要用 XML 布局引用设计系统类（R8 会改名），全部 Compose 调用。
- 只想要颜色不想要组件的插件，用契约里的 `host.themeTokens()`（七个颜色 + 圆角 + 字号 + 深色标记）就够，不必引这两个 AAR。
