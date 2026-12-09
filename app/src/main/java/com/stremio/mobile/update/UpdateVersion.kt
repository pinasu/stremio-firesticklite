package com.stremio.mobile.update

/**
 * Version helpers for the in-app updater. Release tags look like `firetv-v1.2.3` (or `v1.2.3`
 * upstream), so the X.Y.Z triple is extracted from anywhere in the tag instead of stripping a
 * fixed prefix.
 */
internal object UpdateVersion {
    private val SEMVER_REGEX = Regex("""\d+\.\d+\.\d+""")

    /** The first `X.Y.Z` found in [text] (e.g. `1.2.3` from `firetv-v1.2.3`), or null. */
    fun extract(text: String): String? = SEMVER_REGEX.find(text)?.value

    /** Compares two versions; a version that cannot be parsed sorts lowest. */
    fun compare(remote: String, current: String): Int {
        val remoteParts = parts(remote)
        val currentParts = parts(current)
        if (remoteParts == null) return if (currentParts == null) 0 else -1
        if (currentParts == null) return 1
        for (index in 0..2) {
            val diff = remoteParts[index].compareTo(currentParts[index])
            if (diff != 0) return diff
        }
        return 0
    }

    /** True when the release [tagName] carries a version newer than [currentVersion]. */
    fun isNewer(tagName: String, currentVersion: String): Boolean {
        val remote = extract(tagName) ?: return false
        return compare(remote, currentVersion) > 0
    }

    private fun parts(version: String): List<Long>? {
        val parts = extract(version)?.split('.')?.map { it.toLongOrNull() } ?: return null
        return if (parts.any { it == null }) null else parts.filterNotNull()
    }
}

internal object UpdateChecksum {
    private val SHA256_REGEX = Regex("""[0-9a-fA-F]{64}""")

    /**
     * Finds the SHA-256 of [apkName] in a `sha256sum` output ("<hash>  <name>" or "<hash> *<name>"),
     * or null when the file has no valid line for it.
     */
    fun find(sha256Sums: String, apkName: String): String? =
        sha256Sums.lineSequence()
            .map { it.trim() }
            .mapNotNull { line ->
                val hash = line.substringBefore(' ')
                val name = line.substringAfter(' ', missingDelimiterValue = "").trimStart().removePrefix("*")
                hash.takeIf { name == apkName && SHA256_REGEX.matches(it) }
            }
            .firstOrNull()
            ?.lowercase()
}
