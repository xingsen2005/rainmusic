// 根构建脚本：插件版本集中声明，子模块按需 apply。
// 版本目录见 gradle/libs.versions.toml（单一事实源）。
// AGP 9.0–9.5 把内置 Kotlin（KGP）锁在 2.2.10，而 backdrop / lyrics-ui / haze 2.x 的
// kotlin-stdlib 都要求 2.4.21；AGP 9.6 才放宽，但仓库里没有 9.6 ——
// 所以走 §18.13 S3 的另一条路：在顶层 buildscript 显式把 KGP 抬到 2.4.21。
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.5.1" apply false
    // AGP 9.0 起内置 Kotlin 支持，不再应用 org.jetbrains.kotlin.android。
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("com.mikepenz.aboutlibraries.plugin") version "12.2.1" apply false
}
