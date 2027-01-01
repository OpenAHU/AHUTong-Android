# plugin-sdk

给原生插件作者直接复制进工程的源码。宿主与插件之间只有 `:core:plugin-api` 这一份契约，这里的文件随插件一起打包，用插件自己的依赖编译。

- `PluginComposeActivity.kt`：Compose 页面基类。
- `designsystem/`：**可选**的宿主设计套装（`:core:designsystem` + `:core:model` 的 release AAR + `PluginTheme.kt`），让插件跟宿主用同一套 Material / Miuix / LiquidGlass / RadiantUI 组件；宿主经 `host.themeStyle()` 把用户设置的四个原值传给插件。见 `designsystem/README.md`。

## PluginComposeActivity.kt

自带 Compose 的页面基类，继承 `PluginActivity`：

- 在插件自己的根 View 上打一套 ViewTree owner（Lifecycle / ViewModelStore / SavedStateRegistry / OnBackPressedDispatcher），并给 ComposeView 一个自己的 Recomposer 和 Choreographer 帧时钟，插件的 Compose 永远不去宿主的 content root 找 Lifecycle。
- `BackHandler`、`viewModel()`、`rememberSaveable`、`collectAsStateWithLifecycle`、`Dialog` / `DropdownMenu` 都在插件内部闭合。
- 返回键先交给页面内注册的 `BackHandler`，没有消费再交给子类的 `onBackPressed()`，最后退回宿主。
- 页面自身的 Compose 保存状态按插件 ID 在进程内留存；要跨进程恢复的基础类型请自己写进 `onSaveInstanceState(outState)` 并调用 `super`。

需要的依赖（版本对齐 `core/plugin-platform/build.gradle.kts`）：`androidx.compose.ui:ui`、`androidx.core:core`、`androidx.activity:activity`、`androidx.lifecycle:lifecycle-runtime`、`lifecycle-viewmodel`、`androidx.savedstate:savedstate`、`kotlinx-coroutines-android`。

## 工程配置要点

1. 契约 AAR 用 `compileOnly(files("libs/plugin-api-release.aar"))`，由宿主在运行期提供。
2. 其余依赖全部 `implementation`，随插件打包；R8 后带 Compose 的插件约 1 MB。
3. R8 只 keep 入口类；同时把契约 AAR 里的 `classes.jar` 作为 `-libraryjars` 交给 R8，否则实现契约默认方法的 override 会被删掉。参考示例工程 `app/build.gradle.kts` 的 `pluginApiLibraryRules` 任务：

```kotlin
val ahupDir = layout.buildDirectory.dir("ahup")
val pluginApiLibraryRules by tasks.registering {
    val jar = ahupDir.map { it.file("plugin-api-classes.jar") }
    val rules = ahupDir.map { it.file("plugin-api-library.pro") }
    outputs.files(jar, rules)
    doLast {
        val aar = zipTree(layout.projectDirectory.file("libs/plugin-api-release.aar")).matching { include("classes.jar") }.singleFile
        jar.get().asFile.also { it.parentFile.mkdirs() }.writeBytes(aar.readBytes())
        rules.get().asFile.writeText("-libraryjars '${jar.get().asFile.absolutePath.replace('\\', '/')}'\n")
    }
}
android {
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro",
                ahupDir.get().file("plugin-api-library.pro").asFile.absolutePath)
        }
    }
}
tasks.matching { it.name == "minifyReleaseWithR8" }.configureEach { dependsOn(pluginApiLibraryRules) }
```

4. `proguard-rules.pro` 只需一行：`-keep class 你的入口类 { public <init>(); *; }`。
5. 不要声明 Android 权限或组件；`AndroidManifest.xml` 只留一个空的 `<application />`。
