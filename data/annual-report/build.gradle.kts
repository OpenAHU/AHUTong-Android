plugins {
    // 版本由根 build.gradle.kts 的插件别名统一提供。
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/*
 * 年度报告的数据层：payload 模型 + 聚合。纯 Kotlin，不碰 Android、不碰网络。
 * 爬虫/课表/考试/考勤到聚合输入的适配留在 :app，这里只认本模块定义的纯数据类，
 * 避免把爬虫类型漏进 data 层。
 */
android {
    namespace = "com.ahu.ahutong.data.annualreport"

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
    implementation(libs.kotlinx.serialization.json)

    testImplementation(kotlin("test-junit"))
}
