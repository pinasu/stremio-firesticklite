package com.stremio.mobile.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.stremio.mobile.BuildConfig
import com.stremio.mobile.core.extensions.use
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class UpdateInfo(
    val versionName: String,
    val tagName: String,
    val apkName: String,
    val apkUrl: String,
    val sha256Url: String,
    val releaseNotes: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(
        val bytesRead: Long,
        val totalBytes: Long?,
        val progress: Float?,
    ) : UpdateState
    data class ReadyToInstall(
        val file: File,
        val needsUnknownSourcesPermission: Boolean = false,
    ) : UpdateState
    data class Error(val message: String) : UpdateState
}

class UpdateRepository(private val context: Context) {
    /** Name of the APK being downloaded, so [deleteStaleDownloads] never removes it. */
    @Volatile
    private var inProgressApkName: String? = null

    // Internal storage only: the APK is verified and then handed to the installer, and on API 28
    // the external app directory can be rewritten by other apps in between.
    private val updatesDir: File
        get() = File(context.filesDir, UPDATES_DIR)

    // Where earlier versions stored downloads; only cleaned up.
    private val legacyUpdatesDir: File?
        get() = context.getExternalFilesDir(null)?.let { File(it, UPDATES_DIR) }

    /**
     * Deletes leftover update APKs (and partial downloads) from previous runs: on a device with
     * 8 GB of storage a stale 60+ MB APK per update adds up. The download in progress, if any, is kept.
     */
    suspend fun deleteStaleDownloads() = withContext(Dispatchers.IO) {
        val keep = inProgressApkName
        legacyUpdatesDir?.listFiles()?.forEach { file ->
            if (file.isFile && !file.delete()) {
                Timber.w("Could not delete legacy update file %s", file.name)
            }
        }
        updatesDir.listFiles()?.forEach { file ->
            val isUpdateFile = file.name.endsWith(".apk", ignoreCase = true) ||
                file.name.endsWith(".part", ignoreCase = true)
            val isInProgress = keep != null && (file.name == keep || file.name == "$keep.part")
            if (file.isFile && isUpdateFile && !isInProgress && !file.delete()) {
                Timber.w("Could not delete stale update file %s", file.name)
            }
        }
    }

    suspend fun check(): UpdateState = withContext(Dispatchers.IO) {
        if (!BuildConfig.UPDATER_ENABLED) {
            return@withContext UpdateState.Error("In-app updates are disabled in this build.")
        }
        val connection = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "StremioMobile/${BuildConfig.VERSION_NAME}")
        }

        connection.use {
            if (it.responseCode !in 200..299) {
                return@withContext UpdateState.Error("GitHub returned HTTP ${it.responseCode}.")
            }

            val release = JSONObject(it.inputStream.bufferedReader().use { reader -> reader.readText() })
            val tagName = release.optString("tag_name").takeIf { tag -> tag.isNotBlank() }
                ?: return@withContext UpdateState.Error("Latest release has no tag.")
            // Tags are "firetv-vX.Y.Z": take the X.Y.Z triple wherever it is in the tag.
            val remoteVersion = UpdateVersion.extract(tagName)
                ?: return@withContext UpdateState.Error("Latest release tag \"$tagName\" has no X.Y.Z version.")
            if (!UpdateVersion.isNewer(tagName, BuildConfig.VERSION_NAME)) {
                return@withContext UpdateState.UpToDate
            }

            val assets = release.optJSONArray("assets")
                ?: return@withContext UpdateState.Error("Latest release has no assets.")
            val parsedAssets = buildList {
                for (index in 0 until assets.length()) {
                    val item = assets.optJSONObject(index) ?: continue
                    val name = item.optString("name")
                    val url = item.optString("browser_download_url")
                    if (name.isNotBlank() && url.isNotBlank()) {
                        add(ReleaseAsset(name = name, url = url))
                    }
                }
            }

            val apkAsset = selectApkAsset(parsedAssets)
                ?: return@withContext UpdateState.Error("No compatible APK found for this device.")
            // An update is never installed without a checksum to verify it against.
            val checksumAsset = parsedAssets.firstOrNull { asset ->
                asset.name.endsWith("-SHA256SUMS.txt", ignoreCase = true)
            } ?: return@withContext UpdateState.Error("Latest release has no SHA256SUMS file.")

            UpdateState.Available(
                UpdateInfo(
                    versionName = remoteVersion,
                    tagName = tagName,
                    apkName = apkAsset.name,
                    apkUrl = apkAsset.url,
                    sha256Url = checksumAsset.url,
                    releaseNotes = release.optString("body").takeIf { body -> body.isNotBlank() }.orEmpty(),
                )
            )
        }
    }

    suspend fun download(
        info: UpdateInfo,
        onProgress: (bytesRead: Long, totalBytes: Long?) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        require(!info.apkName.contains('/') && !info.apkName.contains("..")) { "Invalid APK name." }
        require(info.apkUrl.startsWith("https://")) { "Update APK URL must use HTTPS." }
        require(info.sha256Url.startsWith("https://")) { "Update checksum URL must use HTTPS." }
        inProgressApkName = info.apkName
        try {
            downloadVerified(info, onProgress)
        } finally {
            inProgressApkName = null
        }
    }

    private fun downloadVerified(
        info: UpdateInfo,
        onProgress: (bytesRead: Long, totalBytes: Long?) -> Unit,
    ): File {
        val dir = updatesDir.apply { mkdirs() }
        val destination = File(dir, info.apkName)
        val partial = File(dir, "${info.apkName}.part")
        if (destination.canonicalFile.parentFile != dir.canonicalFile) {
            throw IllegalStateException("Invalid APK name.")
        }
        if (partial.exists()) {
            partial.delete()
        }
        // Fetch the expected checksum first: a release without it is rejected before downloading.
        val expected = fetchExpectedSha256(info.sha256Url, info.apkName)

        val connection = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/vnd.android.package-archive")
            setRequestProperty("User-Agent", "StremioMobile/${BuildConfig.VERSION_NAME}")
        }

        connection.use {
            if (it.responseCode !in 200..299) {
                throw IllegalStateException("APK download failed with HTTP ${it.responseCode}.")
            }
            val total = it.contentLengthLong.takeIf { length -> length > 0L }
            var bytesRead = 0L
            it.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        bytesRead += read
                        onProgress(bytesRead, total)
                    }
                }
            }
        }

        val actual = partial.sha256()
        if (!actual.equals(expected, ignoreCase = true)) {
            partial.delete()
            throw IllegalStateException("Downloaded APK checksum did not match the release checksum.")
        }
        try {
            verifySameSigner(partial)
        } catch (error: Exception) {
            partial.delete()
            throw error
        }

        if (destination.exists()) {
            destination.delete()
        }
        if (!partial.renameTo(destination)) {
            partial.copyTo(destination, overwrite = true)
            partial.delete()
        }
        return destination
    }

    /**
     * Android refuses to install an update signed with another key, so check it before opening the
     * installer: the downloaded APK must be this app and share its signing certificate(s).
     */
    private fun verifySameSigner(apk: File) {
        val packageManager = context.packageManager
        val archive = packageManager.getPackageArchiveInfo(apk.absolutePath, signatureFlags())
            ?: throw IllegalStateException("The downloaded file is not a valid APK.")
        if (archive.packageName != context.packageName) {
            throw IllegalStateException("The downloaded APK is for another app (${archive.packageName}).")
        }
        val installed = packageManager.getPackageInfo(context.packageName, signatureFlags())
        val installedSigners = installed.signers(includeHistory = false)
        val archiveSigners = archive.signers(includeHistory = false)
        // Same current signer(s), or a rotated key whose lineage includes the installed signer.
        val sameSigner = archiveSigners.isNotEmpty() && (
            archiveSigners == installedSigners ||
                (installedSigners.size == 1 && archive.signers(includeHistory = true).containsAll(installedSigners))
            )
        if (!sameSigner) {
            throw IllegalStateException(
                "The downloaded APK is signed with a different key than the installed app, so it cannot update it.",
            )
        }
    }

    // On API 28 getPackageArchiveInfo() only reads the certificates when GET_SIGNATURES is set, so
    // it is always requested; GET_SIGNING_CERTIFICATES adds the rotation-aware SigningInfo.
    @Suppress("DEPRECATION")
    private fun signatureFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }

    /** SHA-256 digests of the signing certificates (current ones, plus past ones if [includeHistory]). */
    @Suppress("DEPRECATION")
    private fun PackageInfo.signers(includeHistory: Boolean): Set<String> {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) signingInfo else null
        val certificates = when {
            info == null -> signatures
            info.hasMultipleSigners() -> info.apkContentsSigners
            includeHistory -> info.signingCertificateHistory
            else -> info.apkContentsSigners
        }
        return certificates.orEmpty().map { certificate -> certificate.toByteArray().sha256() }.toSet()
    }

    private fun selectApkAsset(assets: List<ReleaseAsset>): ReleaseAsset? {
        Build.SUPPORTED_ABIS.forEach { abi ->
            assets.firstOrNull { asset ->
                asset.name.endsWith("-$abi-release.apk", ignoreCase = true)
            }?.let { return it }
        }
        return assets.firstOrNull { asset ->
            asset.name.endsWith("-universal-release.apk", ignoreCase = true)
        }
    }

    private fun fetchExpectedSha256(checksumUrl: String, apkName: String): String {
        val connection = (URL(checksumUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "text/plain")
            setRequestProperty("User-Agent", "StremioMobile/${BuildConfig.VERSION_NAME}")
        }

        val sums = connection.use {
            if (it.responseCode !in 200..299) {
                throw IllegalStateException("Could not download the release checksum (HTTP ${it.responseCode}).")
            }
            it.inputStream.bufferedReader().use { reader -> reader.readText() }
        }
        return UpdateChecksum.find(sums, apkName)
            ?: throw IllegalStateException("The release checksum file does not list $apkName.")
    }

    private fun File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256").digest(this).toHex()

    private fun ByteArray.toHex(): String =
        joinToString("") { byte -> "%02x".format(Locale.US, byte.toInt() and 0xff) }

    private data class ReleaseAsset(
        val name: String,
        val url: String,
    )

    companion object {
        // Set with -PUPDATE_REPOSITORY=owner/repo (the Fire TV workflow uses this fork). When it is
        // not set BuildConfig.UPDATER_ENABLED is false and no request is ever made.
        private val LATEST_RELEASE_URL = "https://api.github.com/repos/${BuildConfig.UPDATE_REPOSITORY}/releases/latest"
        private const val UPDATES_DIR = "updates"
    }
}
