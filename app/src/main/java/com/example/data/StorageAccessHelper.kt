package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings

/**
 * Helper for Android 11+ (API 30+) All Files Access (`MANAGE_EXTERNAL_STORAGE`),
 * required for dual-pane file managers to read, copy, move, rename, and delete files
 * directly inside Internal Storage (`/storage/emulated/0`).
 */
object StorageAccessHelper {

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun openAllFilesAccessSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appIntent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launchedApp = runCatching {
                context.startActivity(appIntent)
                true
            }.getOrDefault(false)
            if (launchedApp) return

            val fallbackIntent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallbackIntent) }
        }
    }

    fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun openUnknownSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val appIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launched = runCatching {
                context.startActivity(appIntent)
                true
            }.getOrDefault(false)
            if (!launched) {
                val fallback = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(fallback) }
            }
        }
    }

    fun buildAndroidFolderSafUri(subPath: String = "Android/data"): Uri {
        val clean = subPath.trim('/')
        val encoded = Uri.encode("primary:$clean")
        return Uri.parse("content://com.android.externalstorage.documents/document/$encoded")
    }

    fun openDeveloperOptions(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun isScopedAndroidRestrictedPath(path: String): Boolean {
        val norm = path.replace('\\', '/')
        return norm.startsWith("/storage/emulated/0/Android/data") ||
            norm.startsWith("/storage/emulated/0/Android/obb") ||
            norm.startsWith("/sdcard/Android/data") ||
            norm.startsWith("/sdcard/Android/obb")
    }
}
