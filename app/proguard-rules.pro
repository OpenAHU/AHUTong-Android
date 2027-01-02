-keepclasseswithmembernames class * {
    native <methods>;
}
 -keepclassmembers class * extends java.lang.Enum {
     public static **[] values();
     public static ** valueOf(java.lang.String);
 }
 -keepclassmembers class * implements java.io.Serializable {
     static final long serialVersionUID;
     static final java.io.ObjectStreamField[] serialPersistentFields;
     private void writeObject(java.io.ObjectOutputStream);
     private void readObject(java.io.ObjectInputStream);
     java.lang.Object writeReplace();
     java.lang.Object readResolve();
 }
# Bugly
-dontwarn com.tencent.bugly.**
-keep public class com.tencent.bugly.**{*;}

#Jsoup
-keeppackagenames org.jsoup.nodes
-keepattributes Signature
-keepattributes *Annotation*
-keep class sun.misc.Unsafe { *; }
-keep class com.google.gson.examples.android.model.** { *; }
-keepattributes Signature, InnerClasses, EnclosingMethod
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations
-keepattributes AnnotationDefault
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn javax.annotation.**
-dontwarn kotlin.Unit
-dontwarn retrofit2.KotlinExtensions
-dontwarn retrofit2.KotlinExtensions$*
-if interface * { @retrofit2.http.* <methods>; }
-keep,allowobfuscation interface <1>
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
# These models are deserialized both from the native bridge and from local Gson caches. Field-only
# rules do not prevent vertical class merging, which is unsafe for reflection-based construction.
-keep class com.ahu.ahutong.data.model.** { *; }
-keep class com.ahu.ahutong.data.server.model.FeatureControlItemDto { *; }
-keep class com.ahu.ahutong.data.server.model.FeatureControlResponse { *; }
-keep class com.ahu.ahutong.data.server.model.AppIntegrityResponse { *; }
# Note indexes persist Gson field and enum names across app upgrades.
-keep class com.ahu.ahutong.data.notes.NoteSubject { *; }
-keep class com.ahu.ahutong.data.notes.NotePhoto { *; }
-keep enum com.ahu.ahutong.data.notes.NoteSource { *; }
# Campus-notice snapshots are encrypted Gson caches. Preserve the complete contracts, including
# generic Map/List element signatures, so cached source statuses cannot become LinkedTreeMap.
-keep class com.ahu.ahutong.data.notice.CampusNotice { *; }
-keep class com.ahu.ahutong.data.notice.CampusNoticeSnapshot { *; }
-keep class com.ahu.ahutong.data.notice.CampusNoticeSourceStatus { *; }
# AI 对话历史是本机 Gson 缓存：会话、工具卡与卡片条目的字段名即 JSON 键名，
# 在 -repackageclasses + R8 full mode 下必须整类保留，否则读档会变成空条目。
-keep class com.ahu.ahutong.ui.screen.assistant.AssistantHistorySnapshot { *; }
-keep class com.ahu.ahutong.ui.screen.assistant.AssistantHistorySession { *; }
-keep class com.ahu.ahutong.ui.screen.assistant.AssistantHistoryItem { *; }
-keep class com.ahu.ahutong.assistant.AssistantServiceEvent$ToolResult { *; }
-keep class com.ahu.ahutong.assistant.AssistantCard { *; }
-keep class com.ahu.ahutong.assistant.AssistantCardItem { *; }
-keep class com.ahu.ahutong.assistant.AssistantCardStat { *; }
-keep enum com.ahu.ahutong.assistant.AssistantCardTone { *; }
-keep enum com.ahu.ahutong.assistant.AssistantTrust { *; }
# 模型配置（Base URL/模型名/API Key）以字段名作 JSON 键存进 SecureBoxStore；
# 字段一旦被改名，升级后旧配置就读不回来，AI 会静默变成"未配置"。
-keep class com.ahu.ahutong.assistant.model.AssistantModelConfig { *; }
# 模型库列表本身也是本机 JSON，字段名即键名。
-keep class com.ahu.ahutong.assistant.model.AssistantModelProfile { *; }
-keep class com.ahu.ahutong.assistant.model.AssistantModelLibrarySnapshot { *; }

# The automatic electricity query/prompt dates must survive R8 and app upgrades as stable JSON.
-keep class com.ahu.ahutong.electricity.ElectricityAlertMarker { *; }
-keep class com.ahu.ahutong.electricity.ElectricityRoomForecast { *; }
# Desktop electricity widget per-account JSON cache (ElectricityBalanceSample is covered by data.model.**).
-keep class com.ahu.ahutong.appwidget.StoredElectricityWidgetState { *; }
-keep class com.ahu.ahutong.ui.screen.main.ElectricityDepositKt { *; }
-keep class com.ahu.ahutong.ui.screen.main.home.ElectricityPaymentKt { *; }
-keep class com.ahu.ahutong.data.dao.AHUCache { *; }

-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}

-keepclassmembers class kotlin.coroutines.SafeContinuation {
    volatile <fields>;
}
#不混淆某个包下的类
-keep class com.ahu.plugin.** {*;}

-dontwarn java.lang.instrument.ClassFileTransformer
-dontwarn sun.misc.SignalHandler
-dontwarn java.lang.instrument.Instrumentation
-dontwarn sun.misc.Signal
-keep class org.jsoup.Connection{*;}
-keep class com.ahu.ahutong.ui.widget.schedule.bean.**{*;}
-keepclassmembers class com.ahu.ahutong.data.model.* {
    private *;
}

# Crawler DTOs are Retrofit/Gson wire contracts. Keeping only their fields still allows R8 to
# merge the owning classes, which can turn a valid login response into a ClassCastException in
# minified builds. Keep the complete contracts so Review/Release authentication behaves like Debug.
-keep class com.ahu.ahutong.data.crawler.model.** { *; }

# 必吃榜（canteen）是 Gson/Retrofit 线上契约：字段名即 JSON 键名，在 -repackageclasses + R8
# full mode 下会被混淆成 a/b/c，类还会被合并（2026-10-13 主工程 release mapping 实测：
# TxnEntry.terminal -> a、WindowReportBody.terminal -> a、WindowMapResponse 无条目）。
# 结果：入站解析成空对象、出站键名全错——上传被服务端当空批吞掉、窗口名上报因缺 terminal 直接
# 422。整包保留，以后新增模型不必再逐条补规则。
-keep class com.ahu.ahutong.data.canteen.** { *; }
-keep class com.ahu.ahutong.data.wall.** { *; }

# 洗衣房（乐摇摇 + 趣智校园）DTO 是 Retrofit/Gson 线上契约，字段名即 JSON 键名。缺规则时
# -repackageclasses + R8 full mode 会把 code/items/orgName 改名，release 包解析结果全为 null：
# 趣智校园机型返回 0 台、乐摇摇占用一律取不到（debug 正常，只在正式包复现）。
-keep class com.ahu.ahutong.data.laundry.** { *; }
# 插件契约：插件按全限定名引用这些类型，宿主 R8 不得改名/裁剪。
# 只保留成员不够——类名被改成 qb:/xz6: 后，插件在 release 下会直接找不到 AhuPlugin。
-keep class com.ahu.ahutong.core.plugin.** { *; }
-keepclassmembers class com.ahu.ahutong.core.plugin.** { *; }
-keep class * implements com.ahu.ahutong.core.plugin.AhuPlugin { public <init>(); }
-dontwarn com.ahu.ahutong.core.plugin.**

# Gson records for encrypted, per-account GMIS timetable and term caches.
-keep class com.ahu.ahutong.data.schedule.gmis.GmisTerm { *; }
-keep class com.ahu.ahutong.data.schedule.gmis.GmisCourse { *; }
-keep class com.ahu.ahutong.data.schedule.gmis.GmisSection { *; }
-keep class com.ahu.ahutong.data.schedule.gmis.GmisTimetable { *; }
-keep class com.ahu.ahutong.data.crawler.gmis.GmisCacheCodec$* { *; }

# 自定义课程按账号+学期以 Gson 持久化。保留完整类与字段，尤其是 slots: List<CustomCourseSlot>
# 的泛型签名；否则 R8 会把签名退化成 raw ArrayList，Gson 只能产出 LinkedTreeMap，
# 读取时在 normalized() 里触发 ClassCastException（release 实测）。
-keep class com.ahu.ahutong.data.schedule.CustomCourse { *; }
-keep class com.ahu.ahutong.data.schedule.CustomCourseSlot { *; }

# 共享课表：分享载荷经 Retrofit(Gson) 收发并以 Gson 持久化（courses: List<ScheduleShareCourse>），
# 同样必须保住泛型签名；SharedSchedule.courses: List<Course> 同理。
-keep class com.ahu.ahutong.data.schedule.ScheduleSharePayload { *; }
-keep class com.ahu.ahutong.data.schedule.ScheduleShareCourse { *; }
-keep class com.ahu.ahutong.data.schedule.SharedSchedule { *; }
-keep class com.ahu.ahutong.data.schedule.SharedScheduleState { *; }
-keep class com.ahu.ahutong.data.schedule.ScheduleShareFetched { *; }
# 创建接口的响应体只出现在 Response<ScheduleShareCreated> 泛型里，R8 会把它当死类整体删除
# （2026-12-02 release 实测：usage.txt 列为 removed、APK 内 0 引用，生成分享码恒失败）。
-keep class com.ahu.ahutong.data.schedule.ScheduleShareCreated { *; }

# 考试预测（服务端静态 JSON）是 Gson 契约：字段名即键名，且只出现在 Response<T> 泛型里；
# 缺规则时 R8 会改名或整类删除（与 ScheduleShareCreated 同类事故）。
-keep class com.ahu.ahutong.data.exam.** { *; }
-keep class com.ahu.ahutong.data.grade.ExamPredictionSnapshot { *; }
-keep class com.ahu.ahutong.data.grade.ExamPredictionSnapshot$Window { *; }
-keep class com.ahu.ahutong.data.grade.PredictedExam { *; }

# 开发者公告（/api/announcements）是 Retrofit/Gson 线上契约：字段名即 JSON 键名，
# 响应类型只出现在 Retrofit 方法签名里；类上虽有 @Keep，按仓库约定仍显式整类保留。
-keep class com.ahu.ahutong.data.announcement.Announcement { *; }
-keep class com.ahu.ahutong.data.announcement.AnnouncementsResponse { *; }

# Payment view models contain a small number of file-local wire DTOs. Keep only the DTO naming
# families rather than the ViewModels themselves, so R8 can still optimize the screen logic while
# Gson retains concrete constructors and field contracts in Review/Release builds.
-keep class com.ahu.ahutong.ui.state.*Response { *; }
-keep class com.ahu.ahutong.ui.state.*Map { *; }
-keep class com.ahu.ahutong.ui.state.*Data { *; }
-keep class com.ahu.ahutong.ui.state.*DataItem { *; }
-keep class com.ahu.ahutong.ui.state.*Details { *; }
-keep class com.ahu.ahutong.ui.state.*Payload { *; }
-keep class com.ahu.ahutong.ui.state.*FeeItem { *; }

# Native campus-card WebView bridge messages are also Gson contracts.
-keep class com.ahu.ahutong.ui.screen.main.CmbRechargeBridgePayload { *; }
-keep class com.ahu.ahutong.ui.screen.main.CmbRechargeBridgePaymentMethod { *; }
-keep class com.ahu.ahutong.ui.screen.main.CmbPaymentUiPayload { *; }

-renamesourcefileattribute AHUTong
#开启深度重载
# -overloadaggressively
# 把重命名之后的类名放到根目录
-repackageclasses

-printmapping map.txt

 #使用GSON、fastjson等框架时，所写的JSON对象类不混淆，否则无法将JSON解析成对应的对象
-keepclassmembers class * {
    public <init>(org.json.JSONObject);
}

-assumenosideeffects class java.io.PrintStream {
      public *** println(...);
      public *** print(...);
  }

-keep class com.ahu.ahutong.sdk.RustSDK { *; }
-keep class com.ahu.ahutong.sdk.RustCampusBridge { *; }
-keep class com.ahu.ahutong.sdk.UpdateConfig { *; }
-keep class com.ahu.ahutong.sdk.ProgressCallback { *; }
-keep class com.ahu.ahutong.sdk.LocalServiceClient { *; }
-keep class com.ahu.ahutong.data.schedule.ScheduleSemester { *; }
-keep class com.ahu.ahutong.data.crawler.model.jwxt.CurrentTeachWeek { *; }
-keep class com.ahu.ahutong.data.server.model.** { *; }

# On-device prediction snapshots use a stable explicit codec. Keep the runtime snapshot model and
# its enum types as defense in depth against accidental reflection-based serialization regressions.
-keep class com.ahu.ahutong.personalization.context.ContextSnapshot { *; }
-keep enum com.ahu.ahutong.personalization.context.DayType { *; }
-keep enum com.ahu.ahutong.personalization.context.BalanceBucket { *; }
-keep enum com.ahu.ahutong.personalization.context.ExamDistanceBucket { *; }
-keep enum com.ahu.ahutong.personalization.action.AppActionId { *; }
-keep enum com.ahu.ahutong.personalization.action.ActionSource { *; }

# These DTOs are both Gson payload contracts and locally persisted aggregate records. Their JSON
# field names and nested generic signatures must remain stable in minified builds.
-keep class com.ahu.ahutong.personalization.telemetry.StoredActionMetric { *; }
-keep class com.ahu.ahutong.personalization.telemetry.StoredPerActionMetrics { *; }
-keep class com.ahu.ahutong.personalization.telemetry.ModelMetricSums { *; }
-keep class com.ahu.ahutong.personalization.telemetry.ModelAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.PairwiseAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.ActionMetricSums { *; }
-keep class com.ahu.ahutong.personalization.telemetry.ModelQualityEvaluationReport { *; }
-keep class com.ahu.ahutong.personalization.telemetry.ModelQualityBatchRequest { *; }
-keep class com.ahu.ahutong.personalization.telemetry.TelemetryCredentialRequest { *; }
-keep class com.ahu.ahutong.personalization.telemetry.TelemetryCredentialResponse { *; }
-keep class com.ahu.ahutong.personalization.telemetry.TelemetryDeletionRequest { *; }

# V3 telemetry aggregates are persisted as Gson JSON and later uploaded as a generic-list payload.
# Keep every nested DTO and the task enum so release builds retain stable field names and generic
# element types. Without this, Gson materializes nested lists as LinkedTreeMap after R8 minification.
-keep enum com.ahu.ahutong.personalization.telemetry.TelemetryV3Task { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3CalibrationBin { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3ModelMetricAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3PairwiseAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3NamedCount { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3ClassificationAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3PromotionHoldoutAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3BinaryScoreAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3RankingAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3CandidateShadowAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3DeliveryLaneAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.V3DeliveryAggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.StoredTelemetryV3Aggregate { *; }
-keep class com.ahu.ahutong.personalization.telemetry.ModelQualityV3TaskReport { *; }
-keep class com.ahu.ahutong.personalization.telemetry.ModelQualityV3BatchRequest { *; }

# Bootstrap-training payloads are an immutable Gson/Retrofit wire contract. Preserve both JSON
# field names and generic list signatures in release builds.
-keep class com.ahu.ahutong.personalization.bootstrap.BootstrapTrainingExamplePayload { *; }
-keep class com.ahu.ahutong.personalization.bootstrap.BootstrapTrainingBatchRequest { *; }
-keep class com.ahu.ahutong.personalization.bootstrap.BootstrapTrainingCredentialRequest { *; }
-keep class com.ahu.ahutong.personalization.bootstrap.BootstrapTrainingCredentialResponse { *; }
-keep class com.ahu.ahutong.personalization.bootstrap.BootstrapTrainingDeletionRequest { *; }

# Weather responses are constructed and populated reflectively by Gson. Field-only rules with
# allowoptimization let R8 remove fields that are only read through reflection, which leaves the
# release weather widget with an incomplete response model.
-keep class com.ahu.ahutong.data.weather.** { *; }
-keep interface com.ahu.ahutong.data.weather.WeatherApi { *; }

# 必吃榜 canteen 的 keep 规则见文件上方（包级 `data.canteen.**`），此处不再重复列举。

# Repository index and local download records are read by Gson reflection. Keep their concrete
# classes and fields so R8 cannot merge the index entries or discard fields used only by Gson.
-keep class com.ahu.ahutong.data.repository.StorageUpdateResponse { *; }
-keep class com.ahu.ahutong.data.repository.StorageIndexResponse { *; }
-keep class com.ahu.ahutong.data.repository.StorageRepository { *; }
-keep class com.ahu.ahutong.data.repository.StorageFileEntry { *; }
-keep class com.ahu.ahutong.data.repository.StorageDirEntry { *; }
-keep class com.ahu.ahutong.data.repository.StorageLinkResponse { *; }
-keep class com.ahu.ahutong.data.repository.GitHubContentItem { *; }
-keep class com.ahu.ahutong.data.repository.DownloadedFile { *; }
-keep class com.ahu.ahutong.data.repository.RepositoryManager$DownloadRecord { *; }

# Evaluation
-keep interface com.ahu.ahutong.data.crawler.api.jwxt.EvaluationApi { *; }

# 插件 ServiceLoader 发现：保留实现类的无参构造与服务索引（实现类保留规则见上方插件契约区）
-keepclassmembers class * implements com.ahu.ahutong.core.plugin.AhuPlugin { public <init>(); }

# JLaTeXMath：TeX 命令与字体映射由 XML 资源反射解析，混淆后会丢类/丢方法。
-keep class org.scilab.forge.jlatexmath.** { *; }
-keep class ru.noties.jlatexmath.** { *; }

# 年度报告 H5 桥：@JavascriptInterface 方法靠反射调用，release 下不能被剥。
-keep class com.ahu.ahutong.ui.screen.annualreport.AnnualReportBridge { *; }

# Uptime Kuma status page DTOs and Retrofit interface read reflectively by Gson/Retrofit.
-keep class com.ahu.ahutong.data.network.StatusPage* { *; }
-keep class com.ahu.ahutong.data.network.StatusHeartbeat* { *; }
-keep interface com.ahu.ahutong.data.network.StatusPageRetrofitApi { *; }
