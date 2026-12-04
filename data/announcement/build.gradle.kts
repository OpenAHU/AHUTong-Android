plugins {
    // 版本由根 build.gradle.kts 的插件别名统一提供。
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

/*
 * 公告的数据与端口：服务端已经按发布状态、时间窗、版本区间、渠道过滤过一遍，
 * 这里的 Policy 是第二道；拉取与已读存储的实现在 :app。不认识页面。
 */
android {
    namespace = "com.ahu.ahutong.data.announcement"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {
    // 端口用 AhuResult 表达失败。
    api(project(":core:common"))
    api(libs.kotlinx.coroutines.core)
    implementation(libs.javax.inject)
    // Gson 反射序列化的 DTO 要 @Keep 过 R8（AGENTS.md §3.1）
    implementation(libs.androidx.annotation)

    testImplementation(kotlin("test-junit"))
}
