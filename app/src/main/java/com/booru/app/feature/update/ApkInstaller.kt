package com.booru.app.feature.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File

object ApkInstaller {
    fun launchInstaller(context: Context, file: File) {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        context.startActivity(intent)
    }

    fun verifyApkSignature(context: Context, apkFile: File): Boolean {
        return try {
            val pm = context.packageManager
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } ?: return false

            if (archiveInfo.packageName != context.packageName) {
                return false
            }

            val currentInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }

            if (archiveInfo.longVersionCode < currentInfo.longVersionCode) {
                return false
            }

            val apkSigningInfo = archiveInfo.signingInfo ?: return false
            val curSigningInfo = currentInfo.signingInfo ?: return false

            if (apkSigningInfo.hasMultipleSigners() || curSigningInfo.hasMultipleSigners()) {
                if (apkSigningInfo.hasMultipleSigners() != curSigningInfo.hasMultipleSigners()) return false
                val apkSigners = apkSigningInfo.apkContentsSigners?.map { it.toByteArray() } ?: return false
                val curSigners = curSigningInfo.apkContentsSigners?.map { it.toByteArray() } ?: return false
                if (apkSigners.size != curSigners.size) return false
                apkSigners.all { apkSig -> curSigners.any { curSig -> apkSig.contentEquals(curSig) } } &&
                    curSigners.all { curSig -> apkSigners.any { apkSig -> apkSig.contentEquals(curSig) } }
            } else {
                val apkCurrent = apkSigningInfo.apkContentsSigners?.firstOrNull()?.toByteArray() ?: return false
                val curCurrent = curSigningInfo.apkContentsSigners?.firstOrNull()?.toByteArray() ?: return false

                if (apkCurrent.contentEquals(curCurrent)) {
                    true
                } else {
                    val apkHistory = apkSigningInfo.signingCertificateHistory?.map { it.toByteArray() } ?: emptyList()
                    apkHistory.any { it.contentEquals(curCurrent) }
                }
            }
        } catch (_: Exception) {
            false
        }
    }
}
