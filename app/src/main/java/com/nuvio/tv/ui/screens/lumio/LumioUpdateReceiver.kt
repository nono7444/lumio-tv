package com.nuvio.tv.ui.screens.lumio

// Lumio TV : suite de la mise à jour dans l'appli.
// — État de la session d'installation : Android demande une confirmation → on l'affiche ; refus → message dans la fenêtre.
// — Appli remplacée (MY_PACKAGE_REPLACED) : Lumio TV se rouvre toute seule, à jour. Code original Lumio.

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

class LumioUpdateReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_STATUS = "com.nuvio.tv.LUMIO_UPDATE_STATUS"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            // Pas de CLEAR_TASK : si Lumio TV a déjà été rouvert (par toi ou par Android), on le ramène devant
            // au lieu de le fermer et de le relancer une 2e fois (double écran noir).
            Intent.ACTION_MY_PACKAGE_REPLACED -> runCatching {
                context.packageManager.getLaunchIntentForPackage(context.packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    ?.let { context.startActivity(it) }
            }
            ACTION_STATUS -> when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { context.startActivity(it) } }
                }
                PackageInstaller.STATUS_SUCCESS -> Unit
                else -> LumioUpdates.installError = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "erreur inconnue"
            }
        }
    }
}
