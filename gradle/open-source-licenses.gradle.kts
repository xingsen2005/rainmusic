import java.io.File
import java.time.Instant

/**
 * 开放源代码许可数据生成（T05）。
 *
 * 数据来源：
 * 1. `releaseRuntimeClasspath` 的解析结果 —— 只含 implementation/api 运行时依赖，
 *    不含 test/androidTest/构建插件，满足「仅展示实际随包发布的依赖」。
 * 2. 本地 Gradle 缓存中的 POM —— 取项目名、版本、开发者、许可证名称与链接。
 * 3. `tools/licenses/<SPDX>.txt` —— 许可证英文全文（按 SPDX 去重后内嵌一次）。
 *
 * 不引入 AboutLibraries 插件：避免联网拉取插件依赖，且本项目只需要数据不需要其 UI。
 */

data class LicenseEntry(
    val artifact: String,
    val name: String,
    val version: String,
    val author: String,
    val licenseId: String?,
    val licenseName: String,
    val licenseUrl: String,
    val projectUrl: String
)

private fun findPom(cacheRoot: File, group: String, module: String, version: String): File? {
    val dir = File(cacheRoot, "$group/$module/$version")
    if (!dir.isDirectory) return null
    return dir.walkTopDown().firstOrNull { it.isFile && it.name == "$module-$version.pom" }
}

/** 把 POM 里的自由文本许可证名归一化为 SPDX 标识；无法识别时返回 null */
private fun normalizeLicense(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val r = raw.lowercase()
    return when {
        r.contains("apache") -> "Apache-2.0"
        r.contains("mit") -> "MIT"
        r.contains("bsd") && (r.contains("3") || r.contains("three")) -> "BSD-3-Clause"
        r.contains("bsd") -> "BSD-2-Clause"
        r.contains("eclipse public license") && r.contains("2") -> "EPL-2.0"
        r.contains("eclipse public license") -> "EPL-1.0"
        r.contains("gnu lesser") -> "LGPL-2.1"
        r.contains("gnu general public") -> "GPL-2.0"
        r.contains("mozilla") -> "MPL-2.0"
        else -> null
    }
}

/**
 * POM 未声明许可证时的补录表（仅收录已确认的少数库）。
 * Guava 系列 POM 无 <licenses> 块，项目主页明确为 Apache-2.0。
 */
private val knownLicensesByGroup = mapOf(
    "com.google.guava" to "Apache-2.0"
)

private fun jsonEscape(raw: String): String {
    val sb = StringBuilder(raw.length + 16)
    for (c in raw) {
        when (c) {
            '\\' -> sb.append("\\\\")
            '"' -> sb.append("\\\"")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (c.code < 0x20) sb.append(' ') else sb.append(c)
        }
    }
    return sb.toString()
}

private fun parsePom(pom: File): List<String> {
    val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
    }
    val doc = factory.newDocumentBuilder().parse(pom)

    val projectName = doc.getElementsByTagName("name").item(0)?.textContent?.trim().orEmpty()

    var author = ""
    val developers = doc.getElementsByTagName("developer")
    if (developers.length > 0) {
        val dev = developers.item(0) as org.w3c.dom.Element
        author = dev.getElementsByTagName("name").item(0)?.textContent?.trim().orEmpty()
    }
    if (author.isEmpty()) {
        val orgs = doc.getElementsByTagName("organization")
        if (orgs.length > 0) {
            val org = orgs.item(0) as org.w3c.dom.Element
            author = org.getElementsByTagName("name").item(0)?.textContent?.trim().orEmpty()
        }
    }

    var licenseName = ""
    var licenseUrl = ""
    val licenses = doc.getElementsByTagName("license")
    if (licenses.length > 0) {
        val lic = licenses.item(0) as org.w3c.dom.Element
        licenseName = lic.getElementsByTagName("name").item(0)?.textContent?.trim().orEmpty()
        licenseUrl = lic.getElementsByTagName("url").item(0)?.textContent?.trim().orEmpty()
    }

    // 项目主页：<project><url>，缺失时退到 <scm><url>
    fun childText(parent: org.w3c.dom.Element?, tag: String): String {
        if (parent == null) return ""
        val nodes = parent.childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is org.w3c.dom.Element && node.nodeName == tag) {
                return node.textContent?.trim().orEmpty()
            }
        }
        return ""
    }

    val root = doc.documentElement
    var projectUrl = childText(root, "url")
    if (projectUrl.isEmpty()) {
        val scm = root.getElementsByTagName("scm").item(0) as? org.w3c.dom.Element
        projectUrl = childText(scm, "url")
    }

    return listOf(projectName, author, licenseName, licenseUrl, projectUrl)
}

/**
 * 项目主页兜底：POM 无 <url> 时指向该库在 GitHub 的搜索页，
 * 保证「点击跳转至项目页面」永远有落地页，而不是点了没反应。
 */
private fun resolveProjectUrl(raw: String, module: String): String {
    val url = raw.trim().removeSuffix("/")
    if (url.startsWith("http://") || url.startsWith("https://")) return url
    return "https://github.com/search?q=${java.net.URLEncoder.encode(module, "UTF-8")}&type=repositories"
}

/**
 * AOSP / AndroidX 过滤。
 *
 * 这些依赖（androidx.* / com.android.*，作者为 The Android Open Source Project）
 * 是 Android 平台的一部分，随包发布的 AAR 自身已携带 NOTICE；
 * 列在这里只会用 100 多行框架依赖把真正的第三方库淹没掉，对用户没有信息价值。
 */
private val aospAuthor = "the android open source project"

/**
 * POM 里 <name> 写错的依赖（Maven Central 上确有此情况）。
 * io.github.biezhi:TinyPinyin 的 POM <name> 是 "redis-dqueue"，
 * 直接展示会让用户以为引入了 Redis 客户端，这里按实际项目名纠正。
 */
private val displayNameOverrides = mapOf(
    "io.github.biezhi:TinyPinyin" to "TinyPinyin"
)

private fun isAosp(group: String, author: String): Boolean {
    if (author.trim().equals(aospAuthor, ignoreCase = true)) return true
    if (group.startsWith("androidx.")) return true
    if (group.startsWith("com.android.")) return true
    return false
}

val licensesOutputFile = layout.projectDirectory.file("src/main/assets/open_source_licenses.json")
val licensesTextsDir = rootProject.layout.projectDirectory.dir("tools/licenses")

// AGP 在 afterEvaluate 才创建 variant 配置，必须惰性求值
val licensesRuntimeProvider = provider { configurations.getByName("releaseRuntimeClasspath") }

val generateLicenses = tasks.register("generateLicenses") {
    description = "从 releaseRuntimeClasspath 生成开放源代码许可数据（POM 元数据 + 许可证全文）"
    group = "rainmusic"

    val outputFile = licensesOutputFile.asFile
    val textsDir = licensesTextsDir.asFile
    val cacheRoot = gradle.gradleUserHomeDir.resolve("caches/modules-2/files-2.1")

    inputs.files(licensesRuntimeProvider)
    inputs.dir(textsDir)
    outputs.file(outputFile)

    doLast {
        val bomPattern = Regex("(?i)(^|[-.])bom($|[-.])")
        val entries = mutableListOf<LicenseEntry>()
        var missingTextCount = 0

        val runtimeConf = configurations.getByName("releaseRuntimeClasspath")
        val components = runtimeConf.incoming.resolutionResult.allComponents
        for (component in components) {
            val id = component.id as? ModuleComponentIdentifier ?: continue
            if (id.group == "com.xingsen.rainmusic") continue
            if (bomPattern.containsMatchIn(id.module)) continue
            if (entries.any { it.artifact == "${id.group}:${id.module}" }) continue

            var name = id.module
            var author = ""
            var licenseName = ""
            var licenseUrl = ""
            var projectUrlRaw = ""

            val pom = findPom(cacheRoot, id.group, id.module, id.version)
            if (pom != null) {
                try {
                    val parsed = parsePom(pom)
                    if (parsed[0].isNotEmpty()) name = parsed[0]
                    author = parsed[1]
                    licenseName = parsed[2]
                    licenseUrl = parsed[3]
                    projectUrlRaw = parsed[4]
                } catch (e: Exception) {
                    logger.warn("POM 解析失败 ${id.group}:${id.module}:${id.version} — ${e.message}")
                }
            } else {
                logger.warn("缺少 POM 元数据 ${id.group}:${id.module}:${id.version}")
            }

            if (isAosp(id.group, author)) continue

            var licenseId = normalizeLicense(licenseName)
            var effectiveLicenseName = licenseName
            if (licenseId == null) {
                val known = knownLicensesByGroup[id.group]
                if (known != null) {
                    licenseId = known
                    effectiveLicenseName = "Apache License, Version 2.0（POM 未标注，按官方仓库补录）"
                }
            }
            if (licenseId == null || !File(textsDir, "$licenseId.txt").isFile) {
                missingTextCount++
            }

            entries += LicenseEntry(
                artifact = "${id.group}:${id.module}",
                name = displayNameOverrides["${id.group}:${id.module}"] ?: name,
                version = id.version,
                author = author,
                licenseId = licenseId,
                licenseName = effectiveLicenseName.ifBlank { "未标注许可证" },
                licenseUrl = licenseUrl,
                projectUrl = resolveProjectUrl(projectUrlRaw, id.module)
            )
        }

        // 同一项目常按平台拆成多个产物（haze-android / haze-jvm、okio / okio-jvm），
        // 展示层面按「项目名 + 版本」去重，避免列表里出现两行一模一样的名字
        val sorted = entries
            .sortedBy { it.name.lowercase() }
            .distinctBy { it.name.lowercase() to it.version }
        val usedIds = sorted.mapNotNull { it.licenseId }.distinct().sorted()
        val texts = LinkedHashMap<String, String>()
        for (licenseId in usedIds) {
            val f = File(textsDir, "$licenseId.txt")
            if (f.isFile) texts[licenseId] = f.readText()
        }

        val json = StringBuilder(1 shl 20)
        json.append("{\n")
        json.append("  \"schemaVersion\": 2,\n")
        json.append("  \"generatedAt\": \"${Instant.now()}\",\n")
        json.append("  \"variant\": \"release\",\n")
        json.append("  \"intro\": \"雨滴音乐引入了以下开源项目，感谢每一位开源作者为开源社区做出的贡献。\",\n")
        json.append("  \"licenseTexts\": {")
        if (texts.isEmpty()) {
            json.append("},\n")
        } else {
            json.append("\n")
            val textKeys = texts.keys.toList()
            for ((index, key) in textKeys.withIndex()) {
                val comma = if (index == textKeys.lastIndex) "" else ","
                json.append("    \"${jsonEscape(key)}\": \"${jsonEscape(texts.getValue(key))}\"$comma\n")
            }
            json.append("  },\n")
        }
        json.append("  \"libraries\": [\n")
        for ((index, e) in sorted.withIndex()) {
            val comma = if (index == sorted.lastIndex) "" else ","
            val hasText = e.licenseId != null && texts.containsKey(e.licenseId)
            json.append("    {")
            json.append("\"name\": \"${jsonEscape(e.name)}\", ")
            json.append("\"artifact\": \"${jsonEscape(e.artifact)}\", ")
            json.append("\"version\": \"${jsonEscape(e.version)}\", ")
            json.append("\"author\": \"${jsonEscape(e.author)}\", ")
            json.append("\"license\": \"${jsonEscape(e.licenseId ?: e.licenseName)}\", ")
            json.append("\"licenseName\": \"${jsonEscape(e.licenseName)}\", ")
            json.append("\"licenseUrl\": \"${jsonEscape(e.licenseUrl)}\", ")
            json.append("\"projectUrl\": \"${jsonEscape(e.projectUrl)}\", ")
            json.append("\"hasFullText\": $hasText")
            json.append("}$comma\n")
        }
        json.append("  ]\n}\n")

        outputFile.parentFile.mkdirs()
        outputFile.writeText(json.toString(), Charsets.UTF_8)

        logger.lifecycle(
            "生成许可证数据：${sorted.size} 个依赖，${texts.size} 种许可证全文，" +
                "$missingTextCount 项缺全文（页面显示兜底链接）-> ${outputFile.absolutePath}"
        )
    }
}
