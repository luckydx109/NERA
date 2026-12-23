package com.adshield.app.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.adshield.app.MainActivity
import com.adshield.app.R
import com.adshield.app.vpn.routing.ProtectionState
import com.adshield.app.vpn.service.AdShieldVpnService

object AdShieldNotifications {
    const val CHANNEL_VPN = "nera_vpn_status"
    const val CHANNEL_QUIET = "nera_vpn_quiet"
    const val CHANNEL_UPDATES = "nera_filter_updates"
    const val VPN_NOTIFICATION_ID = 1001
    private const val UPDATE_NOTIFICATION_ID = 1002
    private const val ERROR_NOTIFICATION_ID = 1003

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val vpnChannel = NotificationChannel(
            CHANNEL_VPN,
            context.getString(R.string.notification_channel_vpn),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_vpn_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        // Ultra-quiet minimal channel used in Background Mode.
        // Users can also turn this channel off in Android Settings to hide it completely.
        val quietChannel = NotificationChannel(
            CHANNEL_QUIET,
            context.getString(R.string.notification_channel_quiet),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = context.getString(R.string.notification_channel_quiet_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_SECRET
        }

        val updatesChannel = NotificationChannel(
            CHANNEL_UPDATES,
            context.getString(R.string.notification_channel_updates),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_updates_desc)
            setShowBadge(false)
        }

        nm.createNotificationChannel(vpnChannel)
        nm.createNotificationChannel(quietChannel)
        nm.createNotificationChannel(updatesChannel)
    }

    /**
     * Opens Android's official channel toggle for the Quiet Background Mode notification
     * so the user can hide NERA's notification completely without interrupting protection.
     */
    fun openHideNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_QUIET)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra("app_package", context.packageName)
                putExtra("app_uid", context.applicationInfo.uid)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    fun buildVpnNotification(
        context: Context,
        state: ProtectionState,
        blockedTotal: Long,
        modeLabel: String,
        quietMode: Boolean = false
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channel = if (quietMode && state == ProtectionState.ACTIVE) CHANNEL_QUIET else CHANNEL_VPN

        if (quietMode && state == ProtectionState.ACTIVE) {
            // Minimal, silent, lockscreen-hidden notification for Background Mode
            return NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_shield_notification)
                .setContentTitle(context.getString(R.string.notification_title_quiet))
                .setContentText("Tap to open NERA")
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setShowWhen(false)
                .build()
        }

        val stopIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, AdShieldVpnService::class.java).setAction(AdShieldVpnService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseOrResumeIntent = PendingIntent.getService(
            context,
            2,
            Intent(context, AdShieldVpnService::class.java).setAction(
                if (state == ProtectionState.PAUSED) AdShieldVpnService.ACTION_RESUME
                else AdShieldVpnService.ACTION_PAUSE
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (state) {
            ProtectionState.ACTIVE -> context.getString(R.string.notification_title_active)
            ProtectionState.PAUSED -> context.getString(R.string.notification_title_paused)
            ProtectionState.CONNECTING -> "Starting NERA…"
            else -> context.getString(R.string.notification_title_error)
        }

        val text = when (state) {
            ProtectionState.ACTIVE -> "$modeLabel · $blockedTotal blocked today"
            ProtectionState.PAUSED -> "Protection is paused"
            ProtectionState.CONNECTING -> "Turning on local protection…"
            else -> "Tap to check status"
        }

        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(state != ProtectionState.ERROR)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, context.getString(R.string.notification_action_open), openIntent)

        if (state == ProtectionState.ACTIVE) {
            builder.addAction(0, context.getString(R.string.notification_action_pause), pauseOrResumeIntent)
        } else if (state == ProtectionState.PAUSED) {
            builder.addAction(0, context.getString(R.string.notification_action_resume), pauseOrResumeIntent)
        }
        builder.addAction(0, context.getString(R.string.notification_action_stop), stopIntent)

        return builder.build()
    }

    fun updateVpnNotification(
        context: Context,
        state: ProtectionState,
        blockedTotal: Long,
        modeLabel: String,
        quietMode: Boolean = false
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(VPN_NOTIFICATION_ID, buildVpnNotification(context, state, blockedTotal, modeLabel, quietMode))
    }

    fun notifyFilterUpdate(context: Context, message: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle("NERA Lists Updated")
            .setContentText(message)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching { nm.notify(UPDATE_NOTIFICATION_ID, notification) }
    }

    fun notifyError(context: Context, message: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_shield_notification)
            .setContentTitle(context.getString(R.string.notification_title_error))
            .setContentText(message)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { nm.notify(ERROR_NOTIFICATION_ID, notification) }
    }
}
