# 安大通插件开发指南

本文对应本分支的 **AHUP v4 / Plugin API 2**。新功能优先作为独立插件下发，不要求用户安装内测版客户端。仅新增宿主能力、权限接线或修改系统组件时才需要配合宿主发版。只展示文字和本学期课表时，优先选择声明式页面。需要自定义交互、联网、存储或相机时，可开发原生插件。

| 类型 | 包内主体 | 执行方式 | 签名要求 |
| --- | --- | --- | --- |
| 声明式 | `page.json` | 宿主渲染固定组件，不执行插件脚本 | 本地手动信任，在线须有可信签名 |
| 原生 | `plugin.apk` | 在宿主进程加载 Android View | 本地手动信任，在线须有可信签名 |

两种包都需要 `manifest.json` 和 `icon.png`。旧版 v3 / API 1 原生包遵循同一来源规则。v1、v2 裸 DEX 包不支持。

## 先跑通课程速览

在仓库根目录执行以下命令。打包工具只依赖 Python 和 `cryptography`，声明式插件无需 Android 工程。

```powershell
python -m pip install cryptography
python -B scripts/pack_ahup.py --demo dist/ahup/quickstart.ahup
```

1. 将生成的文件传到装有本分支客户端的手机，登录校园账号。
2. 在设置中搜索「插件装载」，开启「允许本地导入」，选择「安装插件包」。
3. 核对「课程速览」、插件 ID `schedule_demo` 和读取课表权限，点击「信任并安装」。
4. 在插件权限区点「打开插件」，选择「仅本次允许」。页面会读取当前账号的本地课表。没有数据时，先在宿主课表页手动刷新。
5. 退出再打开，应再次请求授权。改选「始终允许」后，可回到设置撤权并查看最近使用时间。

打包工具拒绝覆盖已有文件。每次运行 `--demo` 都会生成新的临时密钥，同 ID 的新示例无法覆盖旧示例。测试升级请使用下一节的固定签名。

## 制作自己的声明式插件

在 `my-plugin/` 下放入以下两个 UTF-8 文件和一张不超过 1 MiB 的 `icon.png`。文件直接放在目录根部。

### manifest.json

```json
{
  "id": "org.example.courses",
  "title": "我的课程",
  "summary": "查看本学期已同步的课表",
  "version": "1.0.0",
  "author": "示例作者",
  "entryClass": "declarative",
  "capabilities": ["SCHEDULE_READ"]
}
```

### page.json

```json
{
  "rows": [
    {"type": "text", "title": "数据来源", "text": "本机已同步的课程"},
    {"type": "schedule", "title": "本学期课表"}
  ]
}
```

- `rows` 支持 1 到 64 行，按数组顺序显示。页面文件上限为 128 KiB。标题和正文分别最多显示 100 和 4096 个字符。
- `text` 只显示文字。纯文字页面使用 `"capabilities": []`。出现 `schedule` 行就必须声明 `SCHEDULE_READ`。
- 面向 Dashboard 的 ID 用字母或数字开头，后续可用字母、数字、点、下划线和短横线，总长不超过 64。发布后保持不变。
- 打包工具自动填入格式、API 等级、SDK 版本、图标文件名、证书、指纹和签名。可选配色字段为 `"tint": "0xFF607D8B"`。

### 签名与更新

本地导入支持自签和未签名的包。未签名时同时省略 `signature`、`signerCert` 和 `signerFingerprint`。签名不完整、验签失败或签名与已安装版本不一致时拒绝安装。本地包不能覆盖在线插件。每次导入均须确认信任，客户端记录本次清单、载荷和图标的摘要，打开时重新校验。此确认不授予在线分发资格。

以下命令使用 OpenSSL 在仓库外创建本地开发证书。只需生成一次，已有证书时跳过生成步骤。妥善保管密钥，当前脚本读取未加密的 PEM 私钥。不要把私钥放进源码、插件包或 Dashboard。

```powershell
$keys = Join-Path $HOME ".ahup-dev"
New-Item -ItemType Directory -Path $keys -ErrorAction Stop
openssl req -x509 -newkey rsa:2048 -nodes -days 365 -subj "/CN=Local Plugin Dev" -keyout "$keys/key.pem" -out "$keys/cert.pem"
```

```powershell
$keys = Join-Path $HOME ".ahup-dev"
python -B scripts/pack_ahup.py dist/ahup/courses-1.0.0.ahup --source my-plugin --key "$keys/key.pem" --cert "$keys/cert.pem"
```

工具会输出路径、字节数和 SHA-256。升级时修改 `version` 和输出文件名，沿用同一份证书和密钥。宿主校验的是证书指纹，重新签发证书也会改变指纹。覆盖安装会重新请求授权。**卸载会清空该插件所有账号的数据和授权。**

## 权限与宿主服务

安装确认和运行授权分开。本地导入的插件无法通过宿主读取考试和成绩，即使清单声明这些权限或曾经获得授权，对应服务仍返回 `null`。打开时，宿主只请求可用的声明权限。拒绝会退出打开流程。只声明插件正常工作所必需的能力。

| 清单值 | API 2 服务 | 范围 |
| --- | --- | --- |
| `SCHEDULE_READ` | `PluginScheduleService` | 只读本地课程名称、教室、星期和起始节次，不触发登录或同步 |
| `EXAM_READ` | `PluginExamService` | 原生入口按需申请；只读本地考试科目、时间和地点，不含学籍与座位号 |
| `GRADE_READ` | `PluginGradeService` | 原生入口单独申请；只读本地学年、学期、课程、成绩、学分和绩点，不含学号或原始成绩明细 |
| `NETWORK` | `PluginHttpClient` | 无校园会话，HTTPS 443，禁止重定向，响应体上限 8 MiB |
| `PLUGIN_STORAGE` | `PluginStorage`、`host.filesDir()` | 按插件 ID 和账号隔离的键值与文件存储 |
| `CAMERA` | `PluginCameraService` | 另需 Android 相机权限，使用宿主提供的授权流程 |
| `PICK_IMAGE` | `PluginImagePicker` | 通过系统选择器读取用户选中的单张图片 |

声明式页面只支持 `SCHEDULE_READ`。v4 原生插件声明 `NETWORK` 时必须同时填写例如 `"domains": ["api.example.org"]`，域名小写、精确匹配，不含协议、端口或路径。未申请网络时省略此字段。旧版 v3 网络权限没有域名白名单。

授权按账号、插件、签名和安装实例区分。每次打开时同一能力的使用记录最多增加一次。设置中可以逐项撤权或停用单个插件；停用选择按账号保留，在线更新不会自动启用或继承旧授权。**关闭「允许本地导入」只卸载本地导入的包并清空其数据和授权，不影响在线及内置插件**。旧版未分账号的存储不会自动迁移。

## 开发原生插件

原生代码与宿主同进程，宿主服务的权限检查不能提供进程级隔离。只安装来源可信的原生插件。

1. 在宿主仓库运行 `./gradlew :core:plugin-api:assembleRelease`，将 `core/plugin-api/build/outputs/aar/plugin-api-release.aar` 复制到插件模块的 `libs/`。
2. 在插件模块的 Gradle Kotlin DSL 中加入 `dependencies { compileOnly(files("libs/plugin-api-release.aar")) }`。契约类由宿主提供。插件自行携带其余必要依赖，优先使用系统 View 控制包体。
3. 实现 [AhuPlugin](../core/plugin-api/src/main/java/com/ahu/ahutong/core/plugin/AhuPlugin.kt)，保留公开无参构造。将清单的 `entryClass` 改为入口类全名，确保代码中的 ID 和能力集合与清单完全一致。启用 R8 时保留入口类名和构造器。
4. 将插件 APK 命名为 `plugin.apk`，替换源目录中的 `page.json`，按前述签名命令打包。APK 上限 32 MiB，线上下发另有更小的整包限制。插件不要自行声明 Android 权限或组件。

下面的入口可复用上面的课程清单，将 `entryClass` 改为 `org.example.courses.CoursePlugin`。插件工程需提供 `R.drawable.icon`。

```kotlin
package org.example.courses

import android.os.Bundle
import android.widget.TextView
import com.ahu.ahutong.core.plugin.*

class CoursePlugin : PluginActivity() {
    override val meta = PluginMeta(
        "org.example.courses", "我的课程", "本学期课表",
        PluginIcon.Resource(R.drawable.icon), 0xFF607D8BL, "1.0.0", "示例作者"
    )
    override val capabilities = setOf(PluginCapability.SCHEDULE_READ)

    override fun onCreate(savedInstanceState: Bundle?) {
        val view = TextView(context)
        setContentView(view)
        val schedule = service(PluginScheduleService::class.java)
        if (schedule == null) {
            view.text = "课表服务不可用"
            return
        }
        schedule.read { courses ->
            view.text = courses?.let { "本学期共 ${it.size} 条课程记录" } ?: "暂无课表缓存"
        }
    }
}
```

服务查询可能返回 `null`。课表回调中的 `null` 表示没有可访问的快照，空列表表示已取得空课表。请求网络要切到后台线程。页面销毁时关闭相机会话、取消任务、移除监听，勿跨页面缓存服务对象。完整签名见 [PluginServices](../core/plugin-api/src/main/java/com/ahu/ahutong/core/plugin/PluginServices.kt) 和 [PluginHostServices](../core/plugin-api/src/main/java/com/ahu/ahutong/core/plugin/PluginHostServices.kt)。

### Android 页面迁移与内置

[PluginActivity](../core/plugin-api/src/main/java/com/ahu/ahutong/core/plugin/PluginActivity.kt) 是可选的页面基类，不是 Android 系统组件。旧的 `AhuPlugin.createContentView` 入口继续可用。

- 将原 Activity 的界面初始化移至 `onCreate(Bundle?)`，用 `context` 代替 Activity 的 `this`。支持 `setContentView(R.layout.page)`、`findViewById<T>(id)` 或直接传入未挂载的 `View`。运行期使用 APK 的布局、主题、类加载器和资源表。Compose 页面使用 `ComposeView(context)`，不要跨插件边界传递 Composable、ViewModel 或协程类型。独立打包的 AndroidX/Compose 与宿主的 ViewTree owner 不能假定是同一类；使用兼容依赖并在混淆构建上验证，或优先用系统 View。
- 以 `onStart/onResume/onPause/onStop/onDestroy` 管理前后台资源。标题栏与系统返回键均先调用 `onBackPressed()`，返回 `true` 表示内部已处理，否则由宿主退出。主动关闭用 `finish()`。需要自带标题栏时设置 `override val fullScreen = true` 并自行处理系统栏边距。
- 在 `onSaveInstanceState(outState: Bundle)` 保存选中项、页签等非敏感界面状态。仅支持 `String/Boolean/Int/Long/Float/Double`，总计最多 32 KiB，超限或类型不符则整个快照丢弃。按账号、安装实例及导航项恢复，另一次打开不共享实例。不要保存凭据、业务数据或自定义 Parcelable。
- 内置时将相同类放进 Android Library，在 `src/main/resources/META-INF/services/com.ahu.ahutong.core.plugin.AhuPlugin` 写一行入口全名，宿主添加该模块依赖。服务发现时只构造元数据原型；构造器不能访问服务或创建 UI。参见 [校园圈子入口](../feature/circle/src/main/java/com/ahu/ahutong/feature/circle/CirclePlugin.kt) 和 [接线测试](../feature/circle/src/test/java/com/ahu/ahutong/feature/circle/CirclePluginTest.kt)。示例模块默认不打入客户端。
- 独立分发时用 Android Application 壳打包同一份代码和资源，保持插件 ID、入口全名稳定。内置入口保留优先权，外部包不能覆盖同 ID 内置入口。迁移为独立包时，从目标宿主移除该模块依赖，再在 Dashboard 配置对应的最低宿主版本。

## 通过 Dashboard 下发

1. 在 Dashboard 组件管理中上传已签名的完整包，大小不超过 **25,000,000 字节**。面板保留原始字节，上传后核对打包工具输出的 SHA-256。
2. 组件 `id` 对应清单 `id`，`versionName` 必须与清单 `version` 逐字一致。`versionCode` 使用组件自己的正整数版本号。设置兼容的宿主版本范围，先发布到 `preview`，验证后再发布到 `stable`。
3. 接受隐私政策后，客户端自动同步并安装目录内兼容且签名可信的插件，不受「允许本地导入」影响。也可进入「插件装载 → 在线插件 → 检查更新」立即同步。自动安装不执行插件代码，不预授予任何权限。测试切换账号、退出内测和服务端停用后，不再匹配目录的包应无法打开。

客户端通过 `GET /api/check_components` 提交宿主 `versionCode`。仅当前账号已在本机参与内测时附带 `subject` 摘要并接受 `preview` 组件，未参与或已退出的账号只接受 `stable`。Dashboard 决定渠道资格。

只能从 `https://openahu.muxyang.com/components/` 下载，核对长度、整包 SHA-256、包内 ID、版本与可信签名，拒绝新自签或仅有历史信任记录的声明式包。客户端不会覆盖同 ID 的内置、本地包或更高组件版本。相同摘要复用已安装包，同版本号换包则按新摘要验签更新。建议预览转正式时使用同一包并保持版本号，或提高版本号。旧在线包缺少组件版本号时，须先用相同摘要的清单补齐版本。

单包失败不影响其他插件。清单请求失败会保留安装文件，冷启动时在线包仍需取得有效清单。有效清单移除组件、变更版本或变更摘要后，不再匹配的在线包停止加载。手动导入的本地包不受在线清单上下架控制。

## 排查问题

| 现象 | 检查项 |
| --- | --- |
| 提示签名不一致 | 核对原证书，检查是否重复生成了临时示例密钥 |
| 原生插件不可安装 | 检查签名是否损坏、是否与已装版本冲突。线上分发还需宿主信任的证书 |
| 安装成功但加载失败 | 检查入口类全名、无参构造、R8 保留规则、ID 和权限集合 |
| 在线列表为空 | 核对发布状态、渠道资格和宿主版本区间 |
| 课表没有更新 | 先在宿主手动刷新。自动同步以 72 小时为目标，受网络、后台调度和会话状态影响 |

实现参考：[打包工具](../scripts/pack_ahup.py) · [安装与验签](../app/src/main/java/com/ahu/ahutong/ui/plugin/AhupInstaller.kt) · [下发协议](../app/src/main/java/com/ahu/ahutong/ui/plugin/ComponentCatalog.kt)
