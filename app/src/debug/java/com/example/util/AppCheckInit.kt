package com.example.util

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
private const val TOKEN_STORE_PREFIX = "com.google.firebase.appcheck.store."
private const val DEBUG_INTENT_MARKER_KEY = "com.example.appcheck.INTENT_TOKEN_CONFIGURED"
private const val RECAPTCHA_MIGRATED_KEY = "com.example.appcheck.RECAPTCHA_TOKEN_STORE_CLEARED_V2"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return context.getString(resId).trim().takeIf { it.isNotBlank() }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val siteKey = resolveRecaptchaSiteKey(context)
        val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )

        if (!debugToken.isNullOrEmpty()) {
            // CRITICAL: MUST use commit() instead of apply() so the secret is written
            // synchronously before DebugAppCheckProviderFactory reads it.
            prefs.edit()
                .putString(DEBUG_SECRET_KEY, debugToken)
                .putBoolean(DEBUG_INTENT_MARKER_KEY, true)
                .commit()
            Log.d(TAG, "App Check debug secret configured successfully from launch intent.")
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
        } else if (prefs.getBoolean(DEBUG_INTENT_MARKER_KEY, false) &&
            !prefs.getString(DEBUG_SECRET_KEY, null).isNullOrBlank()
        ) {
            Log.d(TAG, "Using persisted intent-configured App Check debug secret.")
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
        } else if (siteKey != null) {
            // Physical device running a shared/exported debug APK without harness debug token:
            // clear any self-generated unregistered debug secret, stale marker, and one-time
            // cached App Check token store synchronously so reCAPTCHA Enterprise mints a fresh token.
            val hadDebugState = prefs.contains(DEBUG_SECRET_KEY) || prefs.contains(DEBUG_INTENT_MARKER_KEY)
            val needsOneTimeTokenClear = !prefs.getBoolean(RECAPTCHA_MIGRATED_KEY, false)
            if (hadDebugState || needsOneTimeTokenClear) {
                prefs.edit()
                    .remove(DEBUG_SECRET_KEY)
                    .remove(DEBUG_INTENT_MARKER_KEY)
                    .putBoolean(RECAPTCHA_MIGRATED_KEY, true)
                    .commit()
                val tokenStore = context.getSharedPreferences(
                    "$TOKEN_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                tokenStore.edit().clear().commit()
                Log.d(TAG, "Cleared stale App Check debug/token store before installing reCAPTCHA provider.")
            }
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(siteKey)
            )
            Log.d(TAG, "RecaptchaAppCheckProviderFactory installed for physical device.")
        } else {
            Log.w(TAG, "No debug token or recaptcha_site_key found; falling back to DebugAppCheckProviderFactory.")
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
