package com.pieceofsheit.watchremote.wear

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import com.pieceofsheit.watchremote.shared.BeamKind
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ApkDetails(
    val valid: Boolean,
    val appName: String?,
    val packageName: String?,
    val versionName: String?,
    val installedVersion: String?,
    val launchable: Boolean,
)

/** Opens watch files with other apps and installs received APKs through PackageInstaller. */
object BeamInstaller {
    private const val EXTRA_ID = "com.pieceofsheit.watchremote.wear.BEAM_INSTALL_ID"
    private const val APK_MIME = "application/vnd.android.package-archive"

    @Suppress("DEPRECATION")
    suspend fun inspectApk(context: Context, item: StoredBeam): ApkDetails = withContext(Dispatchers.IO) {
        val file = BeamRepository.fileFor(context, item)
        if (!file.isFile) {
            return@withContext ApkDetails(false, null, null, null, null, false)
        }
        val pm = context.packageManager
        val archive = runCatching { pm.getPackageArchiveInfo(file.absolutePath, 0) }.getOrNull()
            ?: return@withContext ApkDetails(false, null, null, null, null, false)
        val appInfo = archive.applicationInfo?.apply {
            sourceDir = file.absolutePath
            publicSourceDir = file.absolutePath
        }
        val appName = appInfo?.let {
            runCatching { it.loadLabel(pm).toString().trim() }.getOrNull()?.takeIf { label -> label.isNotEmpty() }
        }
        val pkg = archive.packageName.takeIf { it.isNotBlank() }
        val installed = pkg?.let { runCatching { pm.getPackageInfo(it, 0) }.getOrNull() }
        val launchable = pkg?.let { runCatching { pm.getLaunchIntentForPackage(it) != null }.getOrDefault(false) } ?: false
        ApkDetails(
            valid = true,
            appName = appName,
            packageName = pkg,
            versionName = archive.versionName?.trim()?.takeIf { it.isNotEmpty() },
            installedVersion = installed?.let { it.versionName?.trim()?.takeIf { v -> v.isNotEmpty() } ?: "installed" },
            launchable = launchable,
        )
    }

    fun launchApp(context: Context, packageName: String): Boolean {
        val launch = runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launch)
            true
        }.getOrDefault(false)
    }

    fun canInstall(context: Context): Boolean =
        runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    /** Opens the system "install unknown apps" screen, when this watch build has one. */
    fun openInstallSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun fileUri(context: Context, item: StoredBeam): Uri =
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.beamfiles",
            BeamRepository.fileFor(context, item),
        )

    fun openFile(context: Context, item: StoredBeam): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(fileUri(context, item), if (item.kind == BeamKind.APK) APK_MIME else item.mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Validates a stored APK and opens the normal PackageInstaller consent flow.
     * Never installs silently; the user still confirms on the watch.
     */
    suspend fun promptInstall(context: Context, item: StoredBeam): Result<Unit> {
        val appContext = context.applicationContext
        if (item.kind != BeamKind.APK || !item.name.endsWith(".apk", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Not an APK"))
        }
        val file = BeamRepository.fileFor(appContext, item)
        if (!file.isFile) {
            return Result.failure(IOException("APK not found on watch"))
        }
        val details = inspectApk(appContext, item)
        if (!details.valid) {
            BeamRepository.recordInstall(appContext, item.id, InstallPhase.FAILED, "Not a valid APK")
            return Result.failure(IOException("Not a valid APK"))
        }
        if (!canInstall(appContext)) {
            BeamRepository.recordInstall(appContext, item.id, InstallPhase.NEEDS_PERMISSION, "Allow app installs for Orbit")
            return Result.failure(IllegalStateException("Allow app installs for Orbit"))
        }
        install(appContext, item)
        return Result.success(Unit)
    }

    suspend fun install(context: Context, item: StoredBeam) {
        val appContext = context.applicationContext
        if (item.kind != BeamKind.APK || !item.storedName.endsWith(".apk", ignoreCase = true)) {
            BeamRepository.recordInstall(appContext, item.id, InstallPhase.FAILED, "Not an APK file")
            return
        }
        if (!canInstall(appContext)) {
            BeamRepository.recordInstall(
                appContext,
                item.id,
                InstallPhase.NEEDS_PERMISSION,
                "Allow app installs for Orbit",
            )
            return
        }
        BeamRepository.recordInstall(appContext, item.id, InstallPhase.INSTALLING)
        try {
            withContext(Dispatchers.IO) {
                val source = BeamRepository.fileFor(appContext, item)
                if (!source.isFile) throw IOException("APK is no longer on the watch")
                val installer = appContext.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL,
                ).apply {
                    setSize(source.length())
                }
                val sessionId = installer.createSession(params)
                try {
                    val session = installer.openSession(sessionId)
                    try {
                        session.openWrite("base.apk", 0L, source.length()).use { output ->
                            source.inputStream().use { input -> input.copyTo(output) }
                            output.flush()
                            session.fsync(output)
                        }
                    } finally {
                        session.close()
                    }
                    val statusIntent = Intent(appContext, BeamInstallReceiver::class.java)
                        .putExtra(EXTRA_ID, item.id)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                    val pending = PendingIntent.getBroadcast(
                        appContext,
                        item.id.hashCode(),
                        statusIntent,
                        flags,
                    )
                    session.commit(pending.intentSender)
                } catch (e: Exception) {
                    runCatching { installer.abandonSession(sessionId) }
                    throw e
                }
            }
        } catch (e: SecurityException) {
            BeamRepository.recordInstall(
                appContext,
                item.id,
                InstallPhase.NEEDS_PERMISSION,
                "Allow app installs for Orbit",
            )
        } catch (e: Exception) {
            BeamRepository.recordInstall(
                appContext,
                item.id,
                InstallPhase.FAILED,
                e.message?.takeIf { it.isNotBlank() }?.take(120) ?: "Install failed",
            )
        }
    }
}

class BeamInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("com.pieceofsheit.watchremote.wear.BEAM_INSTALL_ID") ?: return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }.onFailure {
                        BeamRepository.recordInstall(
                            context,
                            id,
                            InstallPhase.FAILED,
                            "Could not open the installer",
                        )
                    }
                } else {
                    BeamRepository.recordInstall(context, id, InstallPhase.FAILED, "Installer did not open")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                BeamRepository.recordInstall(context, id, InstallPhase.INSTALLED, "Installed")
            }
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?.takeIf { it.isNotBlank() }
                    ?.take(120)
                    ?: "Install failed"
                BeamRepository.recordInstall(context, id, InstallPhase.FAILED, message)
            }
        }
    }
}
