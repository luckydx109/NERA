package com.adshield.app.skipper

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Whether the two opt-in helpers are switched on, and how to get the user to those switches. */
object SkipperAccess {

    fun isYouTubeSkipperOn(context: Context): Boolean =
        isListed(context, "enabled_accessibility_services", AdSkipperService::class.java)

    fun isMusicMuterOn(context: Context): Boolean =
        isListed(context, "enabled_notification_listeners", MusicAdMuteService::class.java)

    fun openAccessibilitySettings(context: Context) = open(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun openNotificationAccess(context: Context) =
        open(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))

    /** Where Android 13+ hides "Allow restricted settings" for apps installed from a file. */
    fun openAppInfo(context: Context) = open(
        context,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    )

    private fun isListed(context: Context, setting: String, service: Class<*>): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, setting) ?: return false
        val wanted = ComponentName(context, service)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == wanted }
    }

    private fun open(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
