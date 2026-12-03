// 根构建脚本：插件版本集中声明，子模块按需 apply。
// 版本目录见 gradle/libs.versions.toml（单一事实源）。
plugins {
    id("com.android.application") version "9.0.1" apply false
    // AGP 9.0 起内置 Kotlin 支持，不再应用 org.jetbrains.kotlin.android。
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20" apply false
    id("com.mikepenz.aboutlibraries.plugin") version "12.2.1" apply false
}
