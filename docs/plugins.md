# 安大通插件开发指南

本文对应本分支的 **AHUP v4 / Plugin API 2**。新功能优先作为独立插件下发，不要求用户安装内测版客户端；仅新增宿主能力、权限接线或修改系统组件时才需要配合宿主发版。

宿主与插件之间只有一份契约（`:core:plugin-api`），其余什么都不共享：不维护按插件手扫的 keep 列表，不引入新的加载器。三条路子任选：

| 类型 | 包内主体 | 执行方式 | 适合 |
| --- | --- | --- | --- |
| 声明式 | `page.json` | 宿主渲染固定组件，不执行插件代码 | 只放一页文字 / 课表 |
| H5 | `h5.zip` | 宿主 WebView，只能经桥取数据 | 会写网页就能做；需要联网、存储、多页交互 |
| 原生 | `plugin.apk` | 宿主进程加载 Android View，**插件自带全部依赖** | 原生控件、动画、相机取景 |

三种包都需要 `manifest.json` 和 `icon.png`。旧版 v3 / API 1 原生包仍可本地导入；v1、v2 裸 DEX 包不支持。

## 先跑通示例

在仓库根目录执行，打包工具只依赖 Python 和 `cryptography`，两种示例都不需要 Android 工程：

```powershell
python -m pip install cryptography
python -B scripts/pack_ahup.py --demo dist/ahup/quickstart.ahup          # 声明式：课程速览
python -B scripts/pack_ahup.py --demo-h5 dist/ahup/quickstart-h5.ahup    # H5：经桥读课表
```

1. 把文件传到装有本分支客户端的手机，登录校园账号。
2. 设置中搜索「插件装载」，开启「允许本地导入」，选择「安装插件包」。
3. 核对标题、ID 和权限，点「信任并安装」；在插件权限区点「打开插件」，选「仅本次允许」。
4. 退出再打开会再次请求授权；改选「始终允许」后可回到设置逐项撤权并查看最近使用时间。

每次 `--demo` 都会生成新的临时密钥，同 ID 的新示例无法覆盖旧示例；测试升级请用下一节的固定签名。打包工具拒绝覆盖已有文件。

## 包格式

`manifest.json` 字段（打包工具会自动填入格式、API 等级、SDK 版本、证书、指纹和签名）：

```json
{
  "id": "org.example.courses",
  "title": "我的课程",
  "summary": "查看本学期已同步的课表",
  "version": "1.0.0",
  "author": "示例作者",
  "entryClass": "declarative",
  "capabilities": ["SCHEDULE_READ"],
  "tint": "0xFF607D8B"
}
```

- `entryClass`：声明式写 `"declarative"`，H5 写 `"h5"`，原生写入口类全名。
- `icon.png`：透明底的彩色字形，128×128 左右即可；小组件列表按 20dp 原样显示、不做着色，所以不要用整块色块，原生插件代码里的 `PluginIcon.Resource` 不会显示在列表里。
- `id`：字母或数字开头，后续可用字母、数字、点、下划线和短横线，总长不超过 64，发布后保持不变。
- `capabilities`：见下文能力表；声明 `NETWORK` 时必须同时给 `"domains"`：裸主机名（小写、精确匹配）只放行 HTTPS 443；只有明文接口的校园系统可以写成 `"http://ykt.example.edu.cn:8020"`，精确到主机和端口，权限抽屉会标「明文 HTTP」——明文来源还必须在宿主 `network_security_config` 里放行（静态配置，随宿主发版），所以只有官方插件能走这条路。

### 签名与更新

本地导入支持自签和未签名的包；未签名时同时省略 `signature`、`signerCert` 和 `signerFingerprint`。签名不完整、验签失败或与已安装版本指纹不一致时拒绝安装；本地包不能覆盖在线插件；每次导入均须确认信任，客户端记录本次清单、载荷和图标的摘要，打开时重新校验。

```powershell
$keys = Join-Path $HOME ".ahup-dev"
New-Item -ItemType Directory -Path $keys -ErrorAction Stop
openssl req -x509 -newkey rsa:2048 -nodes -days 365 -subj "/CN=Local Plugin Dev" -keyout "$keys/key.pem" -out "$keys/cert.pem"

python -B scripts/pack_ahup.py dist/ahup/courses-1.0.0.ahup --source my-plugin --key "$keys/key.pem" --cert "$keys/cert.pem"
```

私钥不要放进源码、插件包或 Dashboard。升级时修改 `version` 和输出文件名，沿用同一份证书。**卸载会清空该插件所有账号的数据和授权。**

## 能力与数据（三种类型一致）

安装确认和运行授权分开：打开插件时宿主只请求它声明的权限，「仅本次允许」/「始终允许」/「拒绝」。授权按账号、插件、签名和安装实例区分，设置中可逐项撤权、停用单个插件。

| 能力 | 数据 | 本地导入 | 官方下发 |
| --- | --- | --- | --- |
| `SCHEDULE_READ` | 课程 / 教师 / 教室 / 星期 / 节次 / 周次 | ✓ | ✓ |
| `EXAM_READ` | 科目 / 时间 / 地点，全历史 | ✗ | ✓ |
| `GRADE_READ` | 学年 / 学期 / 课程 / 成绩 / 学分 / 绩点 | ✗ | ✓ |
| `CARD_READ` | 校园卡余额 + 近 90 天流水，商户名为学生侧展示名 | ✗ | ✓ |
| `CHAOXING_READ` | 学习通课程 / 作业 / 截止时间 / 完成状态 | ✗ | ✓ |
| `PROFILE_READ` | 姓名 / 校区 / 本科或研究生 + 每插件伪匿名 ID（不含学号、宿舍） | ✗ | ✓ |
| `NETWORK` | 宿主裸 HTTP 客户端：HTTPS 443（或清单里显式声明的 `http://host:port` 明文来源）、`domains` 白名单、禁重定向、响应 ≤8 MiB、无校园会话 | ✓ | ✓ |
| `PLUGIN_STORAGE` | 按插件 + 账号隔离的键值与文件存储；`secureStorage` 同一套键值接口但由宿主用 Keystore 加密，令牌、取餐号、第三方账密只能放这里 | ✓ | ✓ |
| `CAMERA` / `PICK_IMAGE` | 宿主授权的相机取景拍照 / 系统选图（H5 用 `<input capture>`） | ✓ | ✓ |

任何来源都拿不到：学号、宿舍、支付码、邮件、短信、会话 Cookie、剪贴板读取、任何写操作。

数据读取是**活数据**：先返回缓存，过期才走宿主的拉取链（含静默续登）；续登失败只返回「需要重新登录」，不会弹登录框。结果固定三态：有数据 / 空 / 不可用（带原因）；失败时若有过期缓存会一并带回并标注，页面必须如实展示原因或「数据截至」时间。声明式页面只支持 `SCHEDULE_READ`。

## 声明式插件

目录根部放 `manifest.json`（`entryClass: "declarative"`）、`page.json` 和不超过 1 MiB 的 `icon.png`：

```json
{ "rows": [
  { "type": "text", "title": "数据来源", "text": "本机已同步的课程" },
  { "type": "schedule", "title": "本学期课表" } ] }
```

`rows` 1 到 64 行，页面文件上限 128 KiB，标题和正文分别最多 100 和 4096 个字符；出现 `schedule` 行必须声明 `SCHEDULE_READ`。

## H5 插件

目录根部放 `manifest.json`（`entryClass: "h5"`）、入口 `index.html` 和其余静态文件、`icon.png`。打包时整个目录打成 `h5.zip`（≤25 MB，解压后 ≤64 MB，单文件 ≤16 MB，最多 2000 个文件，路径只能用字母数字 `_ . / -` 和空格）。不需要 Android 工程。

```powershell
python -B scripts/pack_ahup.py dist/ahup/tool-1.0.0.ahup --source my-h5 --key "$keys/key.pem" --cert "$keys/cert.pem"
```

### 运行环境

- 页面以 `file://` 从插件目录加载，只能引用包内相对路径；远程脚本、远程子框架一律拦截，点外链会弹确认再交给系统浏览器。
- 数据只能经桥获取；`fetch` / XHR 到 `file://` 被禁用，联网走桥的 `http`。
- 返回键先交给页面历史（`canGoBack`），到页面根再退出插件；多级页面请用 `history.pushState` 或框架路由。
- 切后台时页面内 `<audio>` / `<video>` 会被暂停，不会自动恢复。
- 相机和选图用 `<input type="file" accept="image/*" capture="environment">`，由宿主接系统选择器，需声明 `CAMERA` / `PICK_IMAGE`。

### 桥 `window.ahutong`

宿主在文档开始时注入 Promise 外壳；页面脚本执行时 `window.ahutong.__ready === true`，也可监听 `ahutongready` 事件。

```js
const me = ahutong.ready();            // { api: 1, id, title, version }
const r = await ahutong.schedule();    // { state: 'ok'|'empty'|'error', data, error?, fromCache, fetchedAt }
```

| 方法 | 返回 / 说明 |
| --- | --- |
| `schedule({ refresh? })` | `[{ name, room, weekday, section }]` |
| `exams({ refresh? })` | `[{ course, time, room }]` |
| `grades({ refresh? })` | `[{ schoolYear, term, course, score, credit, gradePoint }]` |
| `card({ refresh? })` | `{ balance, transactions: [{ time, merchant, amount, balance }] }`，金额为「元」字符串，支出为负 |
| `chaoxing({ refresh? })` | `{ courses: [{ name }], works: [{ course, title, deadline, status }] }` |
| `profile()` | `{ displayName, campus, undergraduate, pluginUserId }` |
| `http({ method, url, headers?, body?, bodyBase64?, responseBase64?, connectTimeoutMs?, readTimeoutMs? })` | `{ code, headers, body, bodyBase64? }`，受 `domains` 白名单约束 |
| `storageGet(key)` / `storageSet(key, value)` / `storageRemove(key)` / `storageClear()` | 同步；字符串键值，明文，按插件 + 账号隔离 |
| `secureGet(key)` / `secureSet(key, value)` / `secureRemove(key)` / `secureClear()` | 同步；同上但加密，卸载时随插件一起清除 |
| `shareImage(base64, fileName?)` / `shareText(text)` | 系统分享面板 |
| `openUrl(url)` | 确认后用系统浏览器打开，仅 http(s) |
| `setLoading(text 或 null)` | 显示 / 隐藏宿主的加载遮罩，页面上来默认显示「加载中…」到页面加载完成 |
| `close()` | 退出插件 |

`refresh: true` 跳过缓存强制拉取。未声明或未授权的能力返回 `{ state: 'error', error: '无权使用 …' }`，`http` 同理会报 `denied`。原生插件经 `service(PluginXxxService::class.java)` 读到的是同一份数据，回调里的 `null` 对应「不可用」。

## 原生插件

原生代码与宿主同进程，宿主的能力检查是告知与审计，不是进程隔离：只安装来源可信的原生插件。宿主与插件之间只有契约，**其余依赖全部由插件自带**，用普通 Android 工程的写法即可，不需要知道宿主内部的任何类名或混淆规则。插件类加载器对 `androidx.*`、`kotlin.*`、`kotlinx.*` 等库命名空间**不回退到宿主**：插件没带的类会直接 `ClassNotFoundException`，绝不会绑到宿主的同名类上；所以不要用 XML 或反射去引用被 R8 改名的库类，需要 XML 布局就自己 keep。宿主自己的类同样对插件不可见（只放行契约包 `com.ahu.ahutong.core.plugin.*`）：反射 `Class.forName("com.ahu.ahutong.…")` 一律 `ClassNotFoundException`，插件能碰到的只有契约、自己带的类和 framework 类。

1. 在宿主仓库运行 `./gradlew :core:plugin-api:assembleRelease`，把 `core/plugin-api/build/outputs/aar/plugin-api-release.aar` 复制到插件模块的 `libs/`，`compileOnly(files("libs/plugin-api-release.aar"))`。
2. Compose / AndroidX / Kotlin / 协程等全部 `implementation`，版本对齐 `core/plugin-platform/build.gradle.kts` 的 BOM（compose-bom 2025.10.01、kotlin 2.2.21、coroutines 1.10.2）。开启 R8 后带 Compose 的插件约 2–3 MB；纯系统 View 的插件只有 ~100 KB。
3. 把 [`plugin-sdk/PluginComposeActivity.kt`](../plugin-sdk/PluginComposeActivity.kt) 复制进工程，继承它写 `@Composable Content()`；想复用宿主设计套装的再按 [`plugin-sdk/designsystem/README.md`](../plugin-sdk/designsystem/README.md) 打进两个 AAR 并用 `PluginTheme` 包一层（可选）；纯 View 页面可直接继承 `PluginActivity`。这个基类在插件自己的根 View 上打一套 ViewTree owner 并给 ComposeView 一个自己的 Recomposer，`BackHandler`、`viewModel()`、`rememberSaveable`、`collectAsStateWithLifecycle` 都在插件内部闭合。
4. 入口类保留公开无参构造，R8 只需 keep 入口类本身；**同时必须把契约的 `classes.jar` 作为 `-libraryjars` 喂给 R8**（AGP 不会把 `compileOnly` 交给 R8，否则实现契约默认方法的 override 会被当无用代码删掉，运行时 `AbstractMethodError`）。照抄示例工程 `app/build.gradle.kts` 里的 `pluginApiLibraryRules` 任务即可。
5. 将插件 APK 命名为 `plugin.apk` 放在源目录根部（上限 32 MiB），`entryClass` 改为入口类全名，确保代码中的 ID 和能力集合与清单完全一致，按前述命令打包。插件不要声明 Android 权限或组件。

### 页面能做什么

- **多级页面**：插件内部自己导航（Compose 用自己的 NavHost，View 用容器切子 View），和单 Activity 应用一样；不能开自己的 Activity。
- **返回键**：宿主先调插件的 `onBackPressed()`（`PluginComposeActivity` 会先交给页面内注册的 `BackHandler`），返回 `true` 表示已消费，返回 `false` 才退出插件。
- **弹窗 / 菜单 / 弹出页**：宿主创建插件时给的 Context 以宿主 Activity 为 base，`Dialog`、`Popup`、`DropdownMenu`、底部弹层都能直接用，用自己的样式；不要静态持有这个 Context。
- **标题栏**：默认宿主画标题栏和返回；`override val fullScreen = true` 则连标题栏一起自绘，系统栏边距自己处理。
- **凭据存储**：令牌、取餐号、第三方账密用 `host.secureStorage()`（Keystore 加密，按插件 + 账号分箱，卸载即清）；`host.storage()` 和 `filesDir()` 是明文的应用私有目录，只放普通偏好。
- **状态保存**：`onSaveInstanceState(outState)` 只支持 `String/Boolean/Int/Long/Float/Double`，总计 ≤32 KiB；需要时记得调用 `super`，页面自身的 Compose 保存状态靠它在进程内留存。
- **主题**：`host.themeTokens()` 给一组色板 / 圆角 / 字号 / 深色标记；`host.themeStyle()` 给用户设置的四个原值（`uiTheme` / `themeColorHex` / `themeMode` / `hapticFeedback`）。想跟宿主用同一套组件的，把 `:core:designsystem` 与 `:core:model` 的 release AAR 打进插件并用 `plugin-sdk/designsystem/PluginTheme.kt` 包一层（可选，R8 后约 +260 KB）。用不用都自愿。

### 内置为编译期模块

将相同类放进 Android Library，在 `src/main/resources/META-INF/services/com.ahu.ahutong.core.plugin.AhuPlugin` 写一行入口全名，宿主添加该模块依赖；内置入口优先，外部包不能覆盖同 ID。参考 [`feature/circle`](../feature/circle/src/main/java/com/ahu/ahutong/feature/circle/CirclePlugin.kt)（示范模块，默认不打入客户端）。

## 通过 Dashboard 下发

1. 在 Dashboard 组件管理上传已签名的完整包（≤25,000,000 字节）。面板读取包内 `manifest.json` 和 `icon.png` 填名称、版本和图标，`id` / `versionCode` 可以不填。
2. 填了 `id`、`versionName` 时必须与包内清单一致；设置兼容的宿主版本范围，先发 `preview` 再发 `stable`。
3. 清单条目可带可选字段：`install`（`auto` 预装 / `manual` 只进市场，缺省 `auto`；`manual` 必须填 `minAppVersion`，否则老客户端会把它当普通插件全部自动装上）、`source`（`official` / `community`，上传时在面板里选）、`icon`（同主机 `/components/<id>/` 下的 PNG）、`signerFingerprint`（社区组件的作者指纹，客户端要求下载到的包由它签名）与 `attestation`（面板对条目身份字段的 RSA 签名，客户端验过就信任 `install` / `source`）。
4. 接受隐私政策后客户端自动同步并安装 `auto`、非社区且未被用户卸载的组件，不受「允许本地导入」影响；自动安装不执行插件代码、不预授权。客户端只从 `https://openahu.muxyang.com/components/` 下载，核对长度、整包 SHA-256、包内 ID、版本与签名：`community` 条目和 `attestation` 验签通过的 `official` 条目认作者自己的合法签名（首次记录指纹，更新必须同一作者）；没有背书的 `official` 条目只认宿主可信密钥。本地导入的包和社区组件拿不到上表中标 ✗ 的能力，与是否声明、是否曾授权无关。

## 插件市场

目录里的全部组件（不分 `auto` / `manual`、官方 / 社区）都在「插件装载 → 插件市场」里，每个组件三态：未安装 / 已安装 / 已卸载。所有包都由安大通侧从 Dashboard 上传，上传时手选官方或社区：社区插件是开发者交来、我们核验过的；核验不过的不进市场，用户只能本地导入。像手机预装应用：

- `auto` 的会被自动装上，但任何已安装插件都能卸载（删包、清数据、清授权），卸载后目录同步不再自动装回，新版本也不会；
- 市场里点「安装」走和自动安装相同的下载、校验、安装链路，装完出现在「已安装的插件」，首次打开才弹权限抽屉；
- 非官方来源（本地导入、社区）首次运行前的授权抽屉会说明作者、签名方式、指纹和是否含原生库；原生插件与宿主同进程，`.so` 不受能力检查约束，社区原生插件的审核要把这一条看住。

单包失败不影响其他插件；清单请求失败会保留安装文件；有效清单移除组件后不再匹配的在线包停止加载；手动导入的本地包不受上下架控制。**关闭「允许本地导入」只卸载本地导入的包并清空其数据和授权。**

## 排查问题

| 现象 | 检查项 |
| --- | --- |
| 提示签名不一致 | 核对原证书，检查是否重复生成了临时示例密钥 |
| 原生插件安装成功但加载失败 | 入口类全名、无参构造、R8 保留入口类、ID 与能力集合是否与清单一致 |
| 原生插件打开报 `AbstractMethodError` | 没把契约 `classes.jar` 作为 `-libraryjars` 交给 R8 |
| H5 页面空白或提示桥不可用 | 资源是否用了绝对路径或远程脚本；是否等 `window.ahutong.__ready` |
| H5 读取返回 `error` | 看文案：需要重新登录 → 宿主里续登；无权使用 → 未声明或未授权 |
| 在线列表为空 | 发布状态、渠道资格和宿主版本区间 |

实现参考：[打包工具](../scripts/pack_ahup.py) · [安装与验签](../app/src/main/java/com/ahu/ahutong/ui/plugin/AhupInstaller.kt) · [数据源](../app/src/main/java/com/ahu/ahutong/ui/plugin/PluginDataSources.kt) · [H5 桥](../app/src/main/java/com/ahu/ahutong/ui/plugin/H5PluginBridge.kt) · [下发协议](../app/src/main/java/com/ahu/ahutong/ui/plugin/ComponentCatalog.kt)
