package com.adshield.app.vpn.lifecycle

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.adshield.app.AdShieldApp
import com.adshield.app.vpn.service.AdShieldVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Starts AdShield automatically after device reboot ONLY when the user has
 * explicitly enabled auto-start in Settings AND Android VPN consent is still granted.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? AdShieldApp ?: return@launch
                val settings = app.container.settingsRepository.settings.first()
                if (settings.autoStartOnBoot && VpnService.prepare(context) == null) {
                    AdShieldVpnService.start(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
