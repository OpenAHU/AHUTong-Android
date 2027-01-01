<p align="center">
  <img src="pic/logo.png" alt="安大通图标" width="128" height="128" />
</p>

<h1 align="center">安大通 · AHUTong</h1>

<p align="center">
  <img src="https://img.shields.io/badge/version-3.5.2-blue" alt="Version 3.5.2" />
  <img src="https://img.shields.io/badge/Android-8.0%2B-brightgreen" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/ABI-arm64--v8a-lightgrey" alt="arm64-v8a" />
  <img src="https://img.shields.io/badge/license-GPL--3.0-orange" alt="GPL-3.0" />
</p>

安大通（AHUTong）是一款立足于安徽大学、由 OpenAHU 学生开发者团队自发开发维护的开源校园服务客户端。应用将校园一卡通、课表、成绩、考试、智慧安大、学习通与校园生活服务整合到一个应用中，并提供 AHUTong Intelligence AI 助手、桌面小组件和可独立分发的插件扩展。

本应用**免费开源、不收取任何使用费用**。它是学生团队开发的**非官方应用**，并非安徽大学官方客户端；课程、成绩、考试、余额等信息请以学校教务、一卡通等官方系统记录为准。

[全部 Release](https://github.com/OpenAHU/AHUTong-Android/releases) · [插件开发指南](https://github.com/OpenAHU/AHUTong-Android/blob/master/docs/plugins.md) · [问题反馈](https://github.com/OpenAHU/AHUTong-Android/issues)

---

## 目录

- [安装与运行要求](#安装与运行要求)
- [界面与功能预览](#界面与功能预览)
- [功能概览](#功能概览)
- [插件扩展](#插件扩展)
- [技术栈与架构](#技术栈与架构)
- [本地构建与开发](#本地构建与开发)
- [参与贡献](#参与贡献)
- [隐私、账号与安全](#隐私账号与安全)
- [许可证](#许可证)

---

## 安装与运行要求

| 项目     | 要求与说明                                         |
| ------ | --------------------------------------------- |
| 操作系统   | Android 8.0（API 26）及以上，推荐较新版本 Android 系统      |
| CPU 架构 | 仅打包 `arm64-v8a`（64 位 ARM 设备；不支持 32 位或 x86 设备） |
| 学校账号   | 使用**智慧安大统一身份认证**登录后，可查询课表、成绩、一卡通等学校业务数据       |
| 存储空间   | apk约20MB，建议预留100MB可用空间                        |

1. 直接从 GitHub Releases 下载官方发布的正式签名安装包 [`ahutong.apk`](https://github.com/OpenAHU/AHUTong-Android/releases/download/v3.5.2/ahutong.apk)；也可在 [Releases 列表](https://github.com/OpenAHU/AHUTong-Android/releases) 选择历史正式版。
2. 应用内提供更新检查服务，支持稳定版与预览版（内测）更新通道；正式版与预览版分发相互独立。

---

## 界面与功能预览

以下预览图基于 3.5.2 版本界面与演示数据整理。点击任意图片可查看原尺寸大图。

### 一级页面速览

<p align="center">
  <a href="pic/preview_primary_pages.webp"><img src="pic/preview_primary_pages.webp" alt="一级页面速览：主页、课表、设置" width="100%" /></a>
</p>

主页聚合当前课程、下课倒计时、校园卡余额/支付码与常用快捷入口；课表页以彩色网格展示每周课程与教室；设置页集中管理账号、主题外观与 AI 智能体验等设置项。

### 内置小工具全景

<p align="center">
  <a href="pic/widgets_overview.webp"><img src="pic/widgets_overview.webp" alt="3.5.2 内置小工具全景（24 项）" width="100%" /></a>
</p>

四大类共 24 项内置小工具，覆盖缴费充值、学业教务、校园生活与第三方快捷服务；此外主页还设有校园卡充值、年度报告、AI 助手等直达入口，安装插件后还会继续扩充工具列表。

### 学业典型工具：考试安排 / 成绩单 / 培养方案

<p align="center">
  <a href="pic/showcase_academic.webp"><img src="pic/showcase_academic.webp" alt="学业典型工具：考试安排、成绩单、培养方案" width="100%" /></a>
</p>

从考试时间与考场座位、各学期成绩与绩点排名，到专业培养方案的学分完成进度查询，覆盖学期关键节点。注：图中为功能演示环境数据。

### 缴费典型工具：校园卡充值 / 电控缴费 / 浴室缴费

<p align="center">
  <a href="pic/showcase_payment.webp"><img src="pic/showcase_payment.webp" alt="缴费典型工具：校园卡充值、电控缴费、浴室缴费" width="100%" /></a>
</p>

校园卡、宿舍电控与浴室水费集中在一个入口办理。支付环节唤起学校一卡通系统或第三方支付渠道完成，应用本身不收集支付密码。注：图中为功能演示环境数据。

### AI 校园助手：AHUTong Intelligence

<p align="center">
  <a href="pic/showcase_ai_assistant.webp"><img src="pic/showcase_ai_assistant.webp" alt="AHUTong Intelligence AI 助手" width="100%" /></a>
</p>

支持自然语言查课表、查成绩、找空教室、查校园信息并调用本机工具，也能联网搜索与解答学习问题。涉及资金、邮件、评教等写操作时，会明确交由用户确认后才会执行。

---

## 功能概览

除底部导航直达的主页、课表、日程（课表子页）/ 课程与学习通、设置外，主要功能按场景整理如下：

| 场景       | 主要功能                                                                                |
| -------- | ----------------------------------------------------------------------------------- |
| 学业教务     | 学期课表、成绩与 GPA/排名查询、考试安排、网上评教与问卷、校历、培养方案进度、空闲教室查询、教务考勤记录与异常申诉、学习资料仓库、体测成绩计算器          |
| 一卡通与缴费   | 校园卡余额/付款码、消费账单与收支统计、校园卡充值、宿舍电控缴费与用电明细、浴室缴费、校园网费充值、电费提醒                              |
| 校园生活与资讯  | 校园通知公告、失物招领浏览与发布、校内办公电话本（一键拨号）、校车时刻与线路、食堂必吃榜与个人干饭足迹、原生学生邮箱（收发邮件、草稿、附件）、课表桌面小组件、年度报告 |
| 第三方与快捷服务 | 天气与逐日预报、逛逛校园圈、快递取件码（自动识别短信）、洗衣房设备状态、淘身份码、多身份码                                       |
| 学习通与日程   | 学习通课程列表、作业与截止时间提醒、课程任务完成进度、自定义日程、后台同步与提醒（自动同步以约 72 小时为目标，受网络、后台调度与登录态影响）            |
| AI 与个性化  | AHUTong Intelligence 对话与校园工具调用、写操作确认卡、联网搜索、官方试用模型或自定义 OpenAI 兼容模型接口、个性化快捷动作与首页智能推荐  |

**内置小工具分类明细（与工具总览图对应）**

- **缴费充值（3）**：浴室缴费、电控缴费、网费充值
- **学业教务（9）**：成绩单、考试安排、教评、校历、培养方案、空闲教室、教务考勤、学习资料、体测计算器
- **校园生活（6）**：失物招领、校园通知、必吃榜、学生邮箱、电话本、校车
- **第三方服务（6）**：天气、逛逛校园圈、快递取件码、洗衣房、淘身份码、多身份码

> 说明：部分学业工具会根据账号类型（如是否本科教务账号）调整可见性；第三方快捷入口的实际可用性取决于对应外部 App、平台接口或系统权限（如读取短信用于识别取件码）。

---

## 插件扩展

安大通支持通过 `.ahup` 插件包扩展功能，一个包体三种形态：声明式页面（一份 JSON，宿主渲染）、H5 插件（网页 + 宿主桥）、原生插件（Android View，插件自带依赖）。新功能优先作为独立插件下发，无需用户为了体验新工具而升级或安装内测版客户端。仅新增宿主能力、权限接线或修改系统组件时才需要配合宿主发版。

### 插件装载（安装与使用插件）

**方式一：本地导入 `.ahup` 插件包**

1. 将 `.ahup` 文件传到手机，并登录你的校园账号。
2. 在「设置」中搜索「插件装载」（或从「设置 → 插件装载」进入），开启「**允许本地导入**」，然后选择「**安装插件包**」。

**方式二：在线插件**

- 接受隐私政策后，客户端会自动同步并安装目录中标为自动安装、兼容当前宿主版本且签名可信的插件，**不受「允许本地导入」开关影响**。自动安装不会执行插件代码，也不会预授予权限。
- 只进插件市场的组件（手动安装、社区来源）在「**插件装载 → 插件市场**」里由用户自己安装；卸载过的插件不会再自动装回，需要时从市场重装。
- 如需立即同步，可手动进入「**插件装载 → 自动安装与更新 → 检查更新**」。

### 插件开发

完整细节请阅读主分支[《安大通插件开发指南》](https://github.com/OpenAHU/AHUTong-Android/blob/master/docs/plugins.md)。

---

## 技术栈与架构

- **语言与构建**：Kotlin 2.2.21、JDK 17、AGP 8.13.2、Gradle 9.2.0；Release 开启 R8 混淆与资源压缩。
- **界面与异步**：以 Jetpack Compose 为主，结合 Miuix、Material 3、Kyant0 Backdrop 与部分 View 桥接；Hilt 依赖注入，Coroutines / Flow 处理异步。
- **网络与存储**：OkHttp 5 / Retrofit、Room、DataStore、MMKV（按账号分箱缓存）；敏感凭据通过 Android Keystore + AES-GCM 本地加密。
- **Rust 网络内核**：原生库 `libahutong_rs.so`（`arm64-v8a`）由 `core:network` 统一装配，优先走本地 loopback HTTP 调用 Rust 内核，必要时回退 JNI 或 Kotlin 数据源。其他组件包括 Jetpack Glance 桌面小组件、WorkManager 和 Sentry / Bugly 异常监控。

工程在 `settings.gradle.kts` 中声明了 **26 个 Gradle 子项目**（`:app`、`:background`、8 个 `core`、9 个 `data`、7 个 `feature`），正处于多模块迁移阶段：`:app` 承担应用入口、Hilt 组合根与存量业务，已拆出的模块按 `feature` → `data` → `core` 的依赖方向收敛（如 `core:plugin-api` 插件契约、`core:network` 网络层及各 `data:*` / `feature:*` 领域模块）。数据层统一返回 `AhuResult` / `AhuError`（ADR 0001），登录会话由 `AhuSession` 集中管理（ADR 0002），存储按 MMKV / DataStore / Keystore 分级（ADR 0003）；模块边界由 `ModuleBoundaryTest` 等测试门禁约束。

---

## 本地构建与开发

**环境要求**：JDK 17、Android SDK 36（`minSdk = 26`，`targetSdk = 36`）、Rust 工具链与 `cargo-ndk`（`arm64-v8a` / platform 26）。**必须初始化两个 Git 子模块**（`sdk` 与 `GuiXu-Rust`，后者跟踪 `rust-rewrite` 分支），否则原生库编译与许可证/NOTICE 打包会失败。

```bash
# 克隆并拉取子模块（已克隆过可执行 git submodule update --init --recursive）
git clone --recurse-submodules https://github.com/OpenAHU/AHUTong-Android.git
cd AHUTong-Android

# 编译 Debug 包（Windows 下将 ./gradlew 换成 .\gradlew.bat）
./gradlew :app:assembleDebug
```

- **Debug 包**：输出在 `app/build/outputs/apk/debug/`，包名为 `com.ahu.ahutong.debug`（带 `.debug` 后缀、默认不混淆），可与正式版共存安装，日常调试推荐用它。
- **重编原生库（可选）**：如需像 CI（`.github/workflows/build.yml`）一样重新编译 `.so`，在 `sdk/` 目录执行 `cargo ndk -t arm64-v8a --platform 26 -o "$GITHUB_WORKSPACE/app/src/main/jniLibs" build --release`（将 `$GITHUB_WORKSPACE` 换为仓库根路径，或直接用该绝对输出目录）。
- **Release 签名**：只有根目录存在 `keystore.properties` 时才会配置 `release` 签名；没有该文件时打出的 Release APK **未签名、不能直接安装**（CI 自动构建产物也是 `*-unsigned.apk`）。
- **可选构建参数**：Sentry DSN（`-Psentry.dsn` / `SENTRY_DSN`）与 Bugly AppID（`-Pbugly.appId` / `BUGLY_APP_ID`）有仓库默认值可覆盖；必吃榜共建写入密钥 `canteen.writeKey` 无仓库默认值，本地留空不影响其他功能编译运行。
- **常用检查**：`./gradlew :app:testDebugUnitTest`（含 `ModuleBoundaryTest`、`FeatureTestOwnershipTest` 等架构/归属测试）与 `:app:lintRelease`；Rust 子模块内运行 `cargo test` 和 `cargo clippy`。开启 R8 的 Release 中，反射序列化、JNI 与插件桥接类需在 `app/proguard-rules.pro` 保留。

---

## 参与贡献

欢迎提交 Issue 反馈问题或提出新功能建议，也欢迎提交 Pull Request。提交代码前请务必阅读仓库根目录的 [`AGENTS.md`](AGENTS.md)（其中包含面向人类开发者与 AI Agent 的统一协作契约）。

---

## 隐私、账号与安全

安大通重视账号凭据与校园数据的处理透明度。以下是核心摘要（完整条款以应用内及仓库中的正式政策文本为准）：

- **凭据本地加密**：学校统一身份认证密码、Cookie 以及学习通账号与密码，均在设备本地使用 **Android Keystore** 保护密钥并通过 **AES-GCM** 加密后保存在应用私有空间；升级时会清理旧版本遗留的明文 Cookie。**我们不将学校统一认证密码或学习通密码上传至安大通服务器。**
- **业务数据留在本地**：课表、成绩、账单流水等来自你本人账号对应学校业务系统的数据，在设备本地展示与缓存；除你主动发起的学校业务请求和明确开启的数据共建外，安大通服务器不接收或保存你的课表、成绩与账单流水。
- **需要知悉的例外与第三方处理**（如实说明，避免误解为“所有数据绝不出本机”）：
  - **图形验证码识别**：登录部分学校系统需要识别验证码时，验证码图片可能上传至安大通服务器（`openahu.org`）识别，服务器返回结果后即删除图片。
  - **支付渠道**：缴费与充值由学校一卡通系统或支付宝等第三方支付机构完成，应用只负责跳转，不接触支付密码。
  - **必吃榜数据共建**：需你明确开启后才会上传用于榜单聚合的数据；榜单由全校同学匿名消费计数聚合而成，不含个人信息。
  - **学生邮箱**：原生邮箱功能直接连接学校使用的网易企业邮箱服务，邮件内容不上传安大通服务器（外部图片加载默认匿名请求，可在设置中关闭）。
  - **AI 模型请求**：使用 AI 服务时，对话内容与工具结果会发送至所选模型提供方（详见 AI 服务隐私政策）。
  - **崩溃与异常监控**：应用集成了 **Sentry**（默认上报至境外端点）与**腾讯 Bugly** 用于异常与崩溃监控，具体收集字段与跨境处理说明见隐私政策原文。
- **第三方开源与二次分发提示**：本项目开源，任何人可依据许可证修改并重新编译。非官方渠道获取或二次打包的 APK 其行为不受 OpenAHU 控制，请优先从本仓库 [Releases](https://github.com/OpenAHU/AHUTong-Android/releases) 下载核对来源。

完整政策原文（随仓库版本管理，应用内「设置 → 隐私政策」也可查看）：

- [《安大通隐私政策》](app/src/main/res/raw/privacy_policy.md)
- [《安大通 AI 服务隐私政策》](app/src/main/res/raw/ai_privacy_policy.md)

---

## 许可证

本项目采用 [GPL-3.0 开源许可证](LICENSE)。第三方开源组件及其许可证声明见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。

感谢 OpenAHU 团队所有开发者、贡献者以及反馈问题的同学，也感谢支撑校园服务运行的学校各信息化平台与开源社区（AndroidX / Compose、Miuix、OkHttp、Rust 生态等）。如果安大通帮到了你，欢迎给仓库点一个 Star ⭐。

---

## A Historic Moment

An era has ended — **2025-11-01**.
![772f0c1d-bc2a-4d27-a317-9b0ee1ae2a13](https://github.com/user-attachments/assets/07512859-7523-490a-a985-c93554c67a5f)
