package com.example.auth

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

@SuppressLint("ApplySharedPref")
fun configureAppCheck(context: Context, intent: Intent?) {
    val debugToken = intent?.getStringExtra("firebase_app_check_debug_token")

    if (!debugToken.isNullOrEmpty()) {
        Log.i("FirebaseAppCheck", "Debug token found in intent, configuring DebugAppCheckProviderFactory.")
        val prefs = context.getSharedPreferences(
            "com.google.firebase.appcheck.debug.store.[DEFAULT]",
            Context.MODE_PRIVATE
        )
        prefs.edit()
            .putString("com.google.firebase.appcheck.debug.DEBUG_SECRET", debugToken)
            .commit()

        Firebase.appCheck.installAppCheckProviderFactory(
            DebugAppCheckProviderFactory.getInstance()
        )
    } else {
        Log.i("FirebaseAppCheck", "No debug token in intent, configuring PlayIntegrityAppCheckProviderFactory.")
        Firebase.appCheck.installAppCheckProviderFactory(
            PlayIntegrityAppCheckProviderFactory.getInstance()
        )
    }
}
