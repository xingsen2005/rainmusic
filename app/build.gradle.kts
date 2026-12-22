import java.io.File
import java.time.Instant

plugins {
    alias(libs.plugins.android.application)
    // AGP 9.0 内置 Kotlin 编译支持；仅保留 Compose 编译器插件。
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.xingsen.rainmusic"
    // Compose UI 1.13.0 的 aar-metadata 要求 compileSdk ≥ 37.1（§18.13 实测比文档写的 37 更严）
    compileSdk = 37
    compileSdkMinor = 2

    // Oboe（AAudio / OpenSL ES）需要 NDK 与 CMake；版本写死，避免换机器时行为漂移
    ndkVersion = "29.0.14206865"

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

        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
        // ABI 过滤统一在下面的 splits.abi 里声明：AGP 不允许 ndk.abiFilters 与
        // splits.abi 同时设置（会报 Conflicting configuration）
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            // T-SIZ-02：配合 R8 去掉未被引用的资源（res 本体仅 0.40MB，收益小但零风险）
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    // T-SIZ-01：arm64-v8a / armeabi-v7a 两个 ABI 的 .so 不再同时打进一个 APK，
    // 改为 ABI split（每个 ABI 一个 APK，安装包按设备收敛；APK 只有单个 ABI）。
    // 仍保留 abiFilters，避免 x86 模拟器产物混进来。
    splits {
        abi {
            isEnable = true
            reset()
            // 只打真机在用的两个 ARM ABI：x86 只是模拟器需要，多打一份 APK 大一倍
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        // 消费 Oboe AAR 里的 prefab 原生包
        prefab = true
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
    implementation(libs.oboe)
    // 液态玻璃真折射：AGSL lens() + LayerBackdrop（API 33+；低版本静默无折射，走实心磨砂）
    implementation(libs.backdrop)
    implementation(libs.shapes)

    // 逐字歌词（B5 · §23.16）：lyrics-ui 是 KMP 构件，Gradle 自动挑 android 变体；
    // lyrics-core 在 POM 里是 runtime scope，编译期要 import 解析器/模型必须显式声明。
    implementation(libs.lyrics.ui)
    implementation(libs.lyrics.core)

    // Baseline Profile 的安装器（T-RND-04）：侧载安装（adb install / 第三方商店）也应用
    // assets/dexopt/baseline.prof，否则只有 Play 商店安装才会走 AOT 编译、冷启动回退解释执行。
    implementation(libs.profileinstaller)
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

// 注：AGP 9 内置 Kotlin 编译器与 Gradle 的 `Test` 任务存在集成缺陷 ——
// 单测产物在 `build/intermediates/built_in_kotlinc/debugUnitTest/compileDebugUnitTestKotlin/classes`
// （目录、类文件、`javap` 都正常），但 test worker 仍报 `ClassNotFoundException`。
// 试过在 `doFirst` 里补 `classpath` / `testClassesDirs`（打印确认已进类路径），无效。
//
// 所以改用 `runUnitTests`：直接用 JUnitCore 跑，绕开 Test 任务。
//   ./gradlew runUnitTests
tasks.register<JavaExec>("runUnitTests") {
    group = "verification"
    description = "用 JUnitCore 直接跑 JVM 单测（绕开 AGP 9 的 Test 任务缺陷）"
    dependsOn("compileDebugUnitTestKotlin")
    // R 类是 processDebugResources 的产物，单测里要用到（枚举的 labelRes 指向它）
    dependsOn("processDebugResources")
    mainClass.set("org.junit.runner.JUnitCore")
    args = listOf(
        // 歌词链路：解码 / 解析 / 帧级时钟（旧的自绘几何与点击判定测试已随实现删除）
        "com.xingsen.rainmusic.data.LyricsTextTest",
        "com.xingsen.rainmusic.ui.player.LyricsClockTest",
        "com.xingsen.rainmusic.data.SortKeyUtilTest",
        "com.xingsen.rainmusic.util.CoverTintTest",
        // 液态玻璃专项：档位→折射判定 / 材质档存档兼容 / 果冻速度换算
        "com.xingsen.rainmusic.ui.theme.GlassTierSpecTest",
        "com.xingsen.rainmusic.data.MaterialLevelTest",
        "com.xingsen.rainmusic.ui.common.JellyMathTest",
        "com.xingsen.rainmusic.ui.common.AlphabetIndexGeometryTest",
        // 按住滑动专项：放大封顶 / 跟手偏移 / 光半径 / 弹簧过冲（参数抄自动效标准）
        "com.xingsen.rainmusic.ui.common.ButtonPressMathTest",
        // 对话框进出场专项：1.12→1 弹入 / 0.94 收场 / 透明度分段 / 刚度换算
        "com.xingsen.rainmusic.ui.common.AppDialogMotionTest",
        // 菜单开合专项：0.38s 展开 / 0.28s 收起刚度换算 / 档位缩放 / 增长原点 / 几何常量
        "com.xingsen.rainmusic.ui.common.AppMenuMotionTest",
        // 自定义排序分块存储（T-MEM-05）：顺序保真 / 尾块清理 / 只重写变化块
        "com.xingsen.rainmusic.data.CustomOrderStoreTest",
        // 播放次数分桶（T-MEM-06）：旧 CSV 迁移口径 / 脏项跳过 / 桶号切分
        "com.xingsen.rainmusic.data.PlayCountsTest"
    )
    // 类路径必须在 doFirst 里解析（写进 classpath 会被当成任务依赖边，配置期就算不出图）。
    // **不能用 `debugUnitTestRuntimeClasspath`**：AGP 9.5 下它对本项目自身
    // `debugRuntimeElements` 的那条自引用边解析不出变体（apk / android-classes-jar 等
    // 二级变体都不声明 Category，"cannot choose between variants"）。
    // 主运行时依赖改用 `debugRuntimeClasspath`（不含自身，能解析），junit 用 detached
    // 配置单独拉；单测只依赖这两个（LyricGeometry / SortKeyUtil 都是纯 JVM）。
    doFirst {
        // 生成的 R 类：枚举的 labelRes 指向 R.string.*，JVM 单测要能加载它。
        // **必须用 fileTree 展开**：R.jar 在子目录里，只把顶层目录丢进 classpath 是读不到的。
        val rJars = layout.buildDirectory.dir("intermediates/compile_and_runtime_r_class_jar")
            .get().asFileTree.matching { include("**/R.jar") }
        classpath = files(
            layout.buildDirectory.dir("intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"),
            layout.buildDirectory.dir("intermediates/built_in_kotlinc/debugUnitTest/compileDebugUnitTestKotlin/classes"),
            rJars,
            configurations.getByName("debugRuntimeClasspath").incoming.files,
            configurations.detachedConfiguration(
                dependencies.create("junit:junit:${libs.versions.junit.get()}")
            )
        )
    }
}
