package com.example

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/**
 * Tracks how Firebase App Check is configured at runtime and allows optional
 * manual debug token configuration for devices without Google Play Services / reCAPTCHA.
 */
object AppCheckConfig {
    private const val PREFS_NAME = "dualdex_appcheck"
    private const val KEY_DEBUG_SOURCE = "explicit_debug_source" // "harness" | "custom"
    private const val KEY_CUSTOM_TOKEN = "custom_debug_token"

    @Volatile
    var activeMode: String = "Initializing..."
        internal set

    fun getCustomDebugToken(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CUSTOM_TOKEN, null)
            ?.takeIf { it.isNotBlank() }
    }

    fun hasExplicitDebugToken(context: Context): Boolean {
        val source = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DEBUG_SOURCE, null)
        return source == "harness" || source == "custom"
    }

    fun markHarnessDebugToken(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DEBUG_SOURCE, "harness")
            .commit()
    }

    fun saveCustomDebugToken(context: Context, token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) {
            clearDebugToken(context)
            return
        }
        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            context.getSharedPreferences("$DEBUG_STORE_PREFIX$persistenceKey", Context.MODE_PRIVATE)
                .edit()
                .putString(DEBUG_SECRET_KEY, trimmed)
                .commit()
        }.onFailure {
            Log.e(TAG, "Failed to write custom App Check token to Firebase store", it)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_DEBUG_SOURCE, "custom")
            .putString(KEY_CUSTOM_TOKEN, trimmed)
            .commit()
    }

    fun clearDebugToken(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_DEBUG_SOURCE)
            .remove(KEY_CUSTOM_TOKEN)
            .commit()
        runCatching {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
            }
            val persistenceKey = FirebaseApp.getInstance().persistenceKey
            context.getSharedPreferences("$DEBUG_STORE_PREFIX$persistenceKey", Context.MODE_PRIVATE)
                .edit()
                .remove(DEBUG_SECRET_KEY)
                .commit()
        }
    }
}

private fun installRecaptchaProvider(context: Context): Boolean {
    val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
    if (resId == 0) {
        Log.e(TAG, "recaptcha_site_key string resource not found in package.")
        return false
    }
    val siteKey = context.getString(resId)
    if (siteKey.isBlank()) {
        Log.e(TAG, "recaptcha_site_key resource string is blank.")
        return false
    }
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
    )
    AppCheckConfig.activeMode = "reCAPTCHA Enterprise"
    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
    return true
}

/**
 * Configures Firebase App Check before any Firebase AI Logic calls.
 * Must be called from MainActivity.onCreate() with the launch intent.
 *
 * - In AI Studio cloud emulators (Intent carries FIREBASE_APPCHECK_DEBUG_TOKEN), uses
 *   DebugAppCheckProviderFactory with synchronous .commit() persistence.
 * - On sideloaded real devices where no debug token Intent extra is injected (even in
 *   debug APK builds), falls back to RecaptchaAppCheckProviderFactory instead of generating
 *   an unregistered random debug UUID that Firebase rejects with "token is invalid".
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val debugPrefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val customToken = AppCheckConfig.getCustomDebugToken(context)

        if (BuildConfig.DEBUG) {
            val intentToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!intentToken.isNullOrEmpty()) {
                // Must use commit() synchronously before DebugAppCheckProviderFactory initializes.
                debugPrefs.edit()
                    .putString(DEBUG_SECRET_KEY, intentToken)
                    .commit()
                AppCheckConfig.markHarnessDebugToken(context)
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckConfig.activeMode = "Debug Token (Cloud)"
                Log.d(TAG, "App Check debug secret configured from Intent extra.")
            } else if (!customToken.isNullOrEmpty()) {
                debugPrefs.edit()
                    .putString(DEBUG_SECRET_KEY, customToken)
                    .commit()
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckConfig.activeMode = "Debug Token (Custom)"
                Log.d(TAG, "DebugAppCheckProviderFactory installed from custom token.")
            } else if (
                AppCheckConfig.hasExplicitDebugToken(context) &&
                !debugPrefs.getString(DEBUG_SECRET_KEY, null).isNullOrEmpty()
            ) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckConfig.activeMode = "Debug Token (Cloud)"
                Log.d(TAG, "DebugAppCheckProviderFactory installed from saved harness token.")
            } else {
                // Sideloaded debug APK with no harness token: use reCAPTCHA Enterprise so
                // real Android phones obtain a valid App Check token automatically.
                val recaptchaInstalled = installRecaptchaProvider(context)
                if (!recaptchaInstalled) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                    AppCheckConfig.activeMode = "Debug (Unregistered)"
                    Log.w(TAG, "No debug token and no reCAPTCHA site key; using DebugAppCheckProviderFactory.")
                }
            }
        } else {
            if (!customToken.isNullOrEmpty()) {
                debugPrefs.edit()
                    .putString(DEBUG_SECRET_KEY, customToken)
                    .commit()
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckConfig.activeMode = "Debug Token (Custom)"
                Log.d(TAG, "DebugAppCheckProviderFactory installed from custom token (release).")
            } else if (!installRecaptchaProvider(context)) {
                AppCheckConfig.activeMode = "Missing reCAPTCHA Key"
            }
        }
    } catch (e: Exception) {
        AppCheckConfig.activeMode = "Error: ${e.message ?: "init failed"}"
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
