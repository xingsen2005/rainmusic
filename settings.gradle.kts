// 国内镜像：Google 仓库走官方（含内容过滤），其余走阿里云镜像 + Maven Central 兜底。
// 2026-12-09 加：kotlin-compiler-embeddable 走 repo.maven.apache.org 只有 ~60KB/s，
// 60MB 要 17 分钟，编译期就直接卡在那（§18.13 升级时实测）。
pluginManagement {
    repositories {
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/central")
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven.aliyun.com/repository/central") {
            // KMP 构件（metadata jar + 平台变体）在阿里云镜像上会返回残缺的目录内容，
            // Gradle 拿着它去找 `lyrics-ui-2.0.1.jar` 却根本没有这个文件 →
            // `Could not find lyrics-ui-2.0.1.jar`（B5 引入 lyrics-ui 时踩到）。
            // 该 group 全部走 Maven Central 官方源。
            content { excludeGroupByRegex("com\\.mocharealm.*") }
        }
        mavenCentral()
        maven("https://jitpack.io")
    }
}

rootProject.name = "RainMusic"
include(":app")
