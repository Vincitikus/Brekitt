package com.vincitikus.emulationstore.data.updates

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Where an app's releases are published: a project on GitHub, or on a Forgejo or Gitea site such
 * as the one Eden uses. Both answer in the same form.
 */
@Serializable
data class ReleaseSource(
    val owner: String, val project: String, val site: String = GitHub,
    /**
     * For a project that announces versions here but keeps its installer on its own site: the
     * installer's address, with {version} where the version goes, or {version_} for one written like 2_0_2.
     */
    val template: String? = null,
    /** The same for devices without a 64-bit chip, when they need another file. */
    val template32: String? = null,
    /** For a project that only marks its versions with tags: what a version's tag looks like. */
    val tags: String? = null,
) {
    val address: String get() = if (site == GitHub) "https://api.github.com/repos/$owner/$project/" + if (tags != null) "tags?per_page=30" else "releases?per_page=10"
    else "${site.trimEnd('/')}/api/v1/repos/$owner/$project/releases?limit=10"

    /** The page a person can look at in a browser. */
    val page: String get() = (if (site == GitHub) "https://$GitHub" else site.trimEnd('/')) + "/$owner/$project/releases"

    val label: String get() = "$owner/$project"

    companion object {
        const val GitHub = "github.com"

        /**
         * Reads what a person types or pastes: "owner/project", a GitHub address, or the address
         * of a project on another site. Null when it is none of these.
         */
        fun parse(text: String): ReleaseSource? {
            val trimmed = text.trim().removeSuffix("/").removeSuffix(".git")
            val parts = trimmed.substringAfter("://", trimmed).split('/').filter { it.isNotBlank() }
            return when {
                "://" !in trimmed && parts.size == 2 -> ReleaseSource(parts[0], parts[1])
                parts.size >= 3 && parts[0].removePrefix("www.") == GitHub -> ReleaseSource(parts[1], parts[2])
                "://" in trimmed && parts.size >= 3 -> ReleaseSource(parts[1], parts[2], trimmed.substringBefore("://") + "://" + parts[0])
                else -> null
            }?.takeIf { it.owner.matches(Name) && it.project.matches(Name) }
        }

        private val Name = Regex("[A-Za-z0-9._-]+")
    }
}

/** An installer file of a release. */
data class ReleaseFile(val name: String, val url: String, val size: Long)

data class Release(
    val tag: String, val beta: Boolean, val files: List<ReleaseFile>,
    /** The release's title, which can hold the version when the tag does not. */
    val name: String = "",
    /** When it was published, in milliseconds; 0 when the site does not say. */
    val publishedAt: Long = 0,
) {
    /**
     * True when this release is later than the [installed] version, put on the device or last
     * updated at [installedAt]. Some projects number their releases in another way than the app
     * inside them ("v12" for 0.2.1), and then the dates are compared.
     */
    fun isNewerThan(installed: String, installedAt: Long): Boolean {
        if ('.' !in Versions.version(installed)) return Versions.isNewer(tag, installed)
        val version = listOf(tag, name).firstOrNull { '.' in Versions.version(it) }
        if (version != null) return Versions.isNewer(version, installed)
        return if (publishedAt > 0 && installedAt > 0) publishedAt > installedAt else Versions.isNewer(tag, installed)
    }

    /**
     * The installer for this device, or null when the release has several and none stands out;
     * then the person picks. [remembered] is the kind picked before (see [kindOf]).
     */
    fun installer(remembered: String? = null): ReleaseFile? {
        if (files.size <= 1) return files.firstOrNull()
        remembered?.let { kind -> files.firstOrNull { kindOf(it.name) == kind && runs(it) } }?.let { return it }
        val scored = files.groupBy(::score).toSortedMap(compareByDescending { it })
        return scored.entries.first().value.singleOrNull()
    }

    companion object {
        /** A file name without its version, so the same kind of installer is found again in the next release. */
        fun kindOf(name: String): String = name.lowercase().replace(Regex("v?\\d+(\\.\\d+)*"), "").replace(Regex("[^a-z]+"), "-").trim('-')

        /** The chips this device runs programs for, the best one first. */
        val deviceChips: List<String> get() = Build.SUPPORTED_ABIS?.toList().orEmpty().ifEmpty { listOf("arm64-v8a") }

        /** The chips a file is made for by its name; empty when the name doesn't say. */
        private fun chips(name: String): Set<String> = buildSet {
            val text = name.lowercase()
            if (listOf("arm64", "aarch64", "armv8").any { it in text }) add("arm64-v8a")
            if (listOf("armeabi", "armv7", "arm32").any { it in text }) add("armeabi-v7a")
            if (listOf("x86_64", "x86-64", "x64").any { it in text }) add("x86_64")
            if ("x86" in text.replace("x86_64", "").replace("x86-64", "")) add("x86")
        }

        private fun runs(file: ReleaseFile): Boolean = chips(file.name).let { made -> made.isEmpty() || deviceChips.any { it in made } }

        /** Higher is a better fit for this device. */
        fun score(file: ReleaseFile): Int {
            val name = file.name.lowercase()
            val made = chips(name)
            var score = when {
                made.isEmpty() -> 0
                deviceChips.first() in made -> 3
                runs(file) -> -1
                else -> -5
            }
            if ("universal" in name) score += 1
            if ("chromeos" in name) score -= 5
            if (listOf("debug", "legacy").any { it in name }) score -= 2
            return score
        }
    }
}

/** Compares version names by their numbers: "v0.10.1" is newer than "0.9". */
object Versions {
    fun numbers(text: String): List<Int> = version(text).split('.').mapNotNull { it.toIntOrNull() }

    /** The version in [text], without what is around it: "0.6.0" of "App 0.6.0-beta". Empty when there is none. */
    fun version(text: String): String = Regex("\\d+(\\.\\d+)*").find(text)?.value.orEmpty()

    /** True when [candidate] is a later version than [current]. Names without numbers are newer only when they differ. */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = numbers(candidate)
        val b = numbers(current)
        if (a.isEmpty() || b.isEmpty()) return candidate.trim() != current.trim()
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        val x = testStage(candidate)
        val y = testStage(current)
        if (x.first != y.first) return x.first > y.first
        if (x.second != y.second) return x.second > y.second
        return fix(candidate) > fix(current)
    }

    /** The letter of a small fix after the number, as in "2609b"; empty for none. */
    private fun fix(text: String): String = Regex("""^\D*\d+(?:\.\d+)*([a-z])(?![a-z0-9])""").find(text.lowercase())?.groupValues?.get(1).orEmpty()

    /** How far along a test version is (alpha, beta, rc, and its number); a finished version comes after all of them. */
    private fun testStage(text: String): Pair<Int, Int> {
        val found = Stage.find(text.lowercase()) ?: return Finished to 0
        return listOf("alpha", "beta", "rc").indexOf(found.groupValues[1]) to (found.groupValues[2].toIntOrNull() ?: 0)
    }

    private const val Finished = 3
    private val Stage = Regex("""^\D*\d+(?:\.\d+)*[-_. ]?(alpha|beta|rc)[-_. ]?(\d*)""")
}

/** Asks a project's site for its releases. */
open class ReleaseFeed(private val client: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    /** The newest release with an Android installer; test versions count only with [betas]. Null when there is none. */
    open suspend fun latest(source: ReleaseSource, betas: Boolean): Release? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(source.address).header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val template = source.template32?.takeIf { Release.deviceChips.none { chip -> "64" in chip } } ?: source.template
            val answer = response.body.string()
            if (source.tags != null) newestTag(answer, source.tags, template.orEmpty()) else parse(answer, betas, template)
        }
    }

    /** The latest version among a project's tags that look like [pattern], with its installer at [template]. */
    fun newestTag(answer: String, pattern: String, template: String): Release? =
        (json.parseToJsonElement(answer) as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.text("name") }.filter(Regex(pattern)::matches)
            .reduceOrNull { best, tag -> if (Versions.isNewer(tag, best)) tag else best }
            ?.let { tag -> Release(tag, false, listOf(elsewhere(template, tag))) }

    private fun elsewhere(template: String, tag: String): ReleaseFile =
        template.replace("{version}", tag.removePrefix("v")).replace("{version_}", tag.removePrefix("v").replace('.', '_')).let { ReleaseFile(it.substringAfterLast('/'), it, 0) }

    fun parse(answer: String, betas: Boolean, template: String? = null): Release? =
        (json.parseToJsonElement(answer) as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .filter { it.flag("draft") != true && (betas || it.flag("prerelease") != true) }
            .firstNotNullOfOrNull { release ->
                val files = release["assets"]?.let { it as? JsonArray }.orEmpty().mapNotNull { asset ->
                    val file = asset as? JsonObject ?: return@mapNotNull null
                    val name = file.text("name")?.takeIf { it.endsWith(".apk", ignoreCase = true) } ?: return@mapNotNull null
                    ReleaseFile(name, file.text("browser_download_url") ?: return@mapNotNull null, file["size"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0)
                }
                val tag = release.text("tag_name") ?: return@firstNotNullOfOrNull null
                val all = files.ifEmpty { listOfNotNull(template?.let { elsewhere(it, tag) }) }
                val published = runCatching { java.time.OffsetDateTime.parse(release.text("published_at")).toInstant().toEpochMilli() }.getOrDefault(0)
                if (all.isEmpty()) null else Release(tag, release.flag("prerelease") == true, all, release.text("name").orEmpty(), published)
            }

    private fun JsonObject.text(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.flag(key: String): Boolean? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull()
}
