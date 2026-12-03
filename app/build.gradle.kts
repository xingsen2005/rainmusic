import java.io.File
import java.time.Instant

plugins {
    alias(libs.plugins.android.application)
    // AGP 9.0 内置 Kotlin 编译支持；仅保留 Compose 编译器插件。
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.xingsen.rainmusic"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.xingsen.rainmusic"
        // minSdk Android 7；targetSdk Android 17（API 37）
        minSdk = 24
        targetSdk = 37
        versionCode = providers.gradleProperty("appVersionCode").get().toInt()
        versionName = providers.gradleProperty("appVersionName").get()

        buildConfigField("String", "BUILD_TIME", "\"${Instant.now().toString()}\"")
        buildConfigField("String", "DEVELOPER", "\"邢森\"")
        buildConfigField("String", "DEVELOPER_EMAIL", "\"xingsenfirst@gmail.com\"")
        buildConfigField("String", "PROJECT_URL", "\"https://github.com/xingsen2005\"")
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // AGP 9 内置 Kotlin 编译，jvmTarget 由 compileOptions 推导。
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.haze)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)

    implementation(libs.coil.compose)
    implementation(libs.accompanist.permissions)
    implementation(libs.datastore.preferences)
    implementation(libs.gson)
    implementation(libs.tinypinyin)

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
}

// 许可数据生成：逻辑见 gradle/open-source-licenses.gradle.kts（脚本插件，
// 避免 Kotlin DSL 对超大 doLast lambda 的代码生成缺陷）。
apply(from = rootProject.file("gradle/open-source-licenses.gradle.kts"))

tasks.named("preBuild") {
    dependsOn(tasks.named("generateLicenses"))
}

// 注：AGP 9 内置 Kotlin 编译器与 Gradle Test 任务存在集成缺陷，
// testDebugUnitTest 暂时无法加载 Kotlin 测试类（ClassNotFoundException）。
// 单测源码保留，待 AGP 9.x 修复或切换到独立 Kotlin 编译插件后启用。
// T02 的功能验证改由真机扫描日志完成。
