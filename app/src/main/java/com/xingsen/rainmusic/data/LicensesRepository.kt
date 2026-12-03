package com.xingsen.rainmusic.data

import android.content.Context
import com.google.gson.Gson

/** 单个开源库条目（构建期从 POM 元数据生成） */
data class LicenseLibrary(
    val name: String,
    val artifact: String,
    val version: String,
    val author: String,
    val license: String,
    val licenseName: String,
    /** 项目主页：POM 的 <url>，缺失时由构建期退化为该库在 GitHub 的搜索页 */
    val projectUrl: String
)

data class LicenseBundle(
    val intro: String,
    val libraries: List<LicenseLibrary>
)

private data class RawBundle(
    val schemaVersion: Int = 2,
    val intro: String = "",
    val libraries: List<RawLibrary> = emptyList()
)

private data class RawLibrary(
    val name: String = "",
    val artifact: String = "",
    val version: String = "",
    val author: String = "",
    val license: String = "",
    val licenseName: String = "",
    val projectUrl: String = ""
)

/**
 * 开放源代码许可数据源。
 *
 * 数据文件由构建任务的脚本插件 `gradle/open-source-licenses.gradle.kts` 生成，
 * 依赖变化后重新构建即同步；App 侧只做解析与展示，不含硬编码清单。
 */
class LicensesRepository(private val context: Context) {

    fun load(): LicenseBundle {
        val raw = runCatching {
            context.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull()

        if (raw.isNullOrBlank()) {
            return LicenseBundle(intro = "", libraries = emptyList())
        }

        val parsed = runCatching { Gson().fromJson(raw, RawBundle::class.java) }.getOrNull()
            ?: return LicenseBundle("", emptyList())

        return LicenseBundle(
            intro = parsed.intro,
            libraries = parsed.libraries.map {
                LicenseLibrary(
                    name = it.name.ifBlank { it.artifact.substringAfterLast(':') },
                    artifact = it.artifact,
                    version = it.version,
                    author = it.author,
                    license = it.license,
                    licenseName = it.licenseName,
                    projectUrl = it.projectUrl
                )
            }
        )
    }

    companion object {
        private const val ASSET_NAME = "open_source_licenses.json"
    }
}
