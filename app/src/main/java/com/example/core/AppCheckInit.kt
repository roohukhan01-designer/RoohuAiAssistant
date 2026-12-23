package com.example.core

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@Volatile
private var appCheckInstalled = false

@Volatile
var lastFirebaseInitError: String? = null
    private set

private fun resolveStringResource(context: Context, name: String): String? {
    val packages = listOf(context.packageName, BuildConfig.APPLICATION_ID, "com.example").distinct()
    for (pkg in packages) {
        val id = runCatching { context.resources.getIdentifier(name, "string", pkg) }.getOrDefault(0)
        if (id != 0) {
            val value = runCatching { context.getString(id) }.getOrNull()
            if (!value.isNullOrBlank()) return value
        }
    }
    return null
}

/**
 * Guarantees a valid default [FirebaseApp] instance across debug, release, OEM split APKs,
 * and devices where [FirebaseOptions.fromResource] fails to resolve google-services strings.
 */
fun ensureFirebaseInitialized(context: Context): FirebaseApp? {
    val appCtx = context.applicationContext ?: context
    try {
        val existing = FirebaseApp.getApps(appCtx)
        if (existing.isNotEmpty()) {
            lastFirebaseInitError = null
            return runCatching { FirebaseApp.getInstance() }.getOrElse { existing.first() }
        }

        // Standard google-services initialization first
        val standard = runCatching { FirebaseApp.initializeApp(appCtx) }.getOrNull()
        if (standard != null) {
            lastFirebaseInitError = null
            return standard
        }

        // Fallback: resolve generated google-services string resources directly from app package
        val appId = resolveStringResource(appCtx, "google_app_id")
        val apiKey = resolveStringResource(appCtx, "google_api_key")
        val projectId = resolveStringResource(appCtx, "project_id")
        val gcmSenderId = resolveStringResource(appCtx, "gcm_defaultSenderId")
        val storageBucket = resolveStringResource(appCtx, "google_storage_bucket")

        if (!appId.isNullOrBlank() && !apiKey.isNullOrBlank()) {
            val options = FirebaseOptions.Builder()
                .setApplicationId(appId)
                .setApiKey(apiKey)
                .apply {
                    if (!projectId.isNullOrBlank()) setProjectId(projectId)
                    if (!gcmSenderId.isNullOrBlank()) setGcmSenderId(gcmSenderId)
                    if (!storageBucket.isNullOrBlank()) setStorageBucket(storageBucket)
                }
                .build()
            val initialized = FirebaseApp.initializeApp(appCtx, options)
            if (initialized != null) {
                lastFirebaseInitError = null
                Log.d(TAG, "FirebaseApp initialized via direct resource lookup.")
                return initialized
            }
        }

        val err = "Firebase config missing in this APK build (google_app_id=${!appId.isNullOrBlank()}, google_api_key=${!apiKey.isNullOrBlank()}, project_id=${!projectId.isNullOrBlank()})."
        lastFirebaseInitError = err
        Log.e(TAG, err)
        return null
    } catch (e: Exception) {
        val err = e.localizedMessage ?: "FirebaseApp initialization failed."
        lastFirebaseInitError = err
        Log.e(TAG, "ensureFirebaseInitialized failed", e)
        return null
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val app = ensureFirebaseInitialized(context)
        if (app == null) {
            Log.e(TAG, "Skipping App Check install because FirebaseApp failed to initialize.")
            return
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = app.persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit ensures token is persisted before provider factory initializes.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured.")
            } else {
                Log.w(TAG, "No debug token found in launch intent.")
            }

            if (!appCheckInstalled) {
                FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                appCheckInstalled = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            }
        } else {
            val siteKey = resolveStringResource(context, RECAPTCHA_SITE_KEY_RES)
            if (!siteKey.isNullOrBlank()) {
                if (!appCheckInstalled) {
                    FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    appCheckInstalled = true
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found or blank.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
