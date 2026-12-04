package com.folio.files.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

class UpdateInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != GitHubAppUpdater.ACTION_INSTALL_RESULT) return

        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE
        )
        val statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    GitHubAppUpdater.notifyInstallEvent(UpdateInstallEvent.AwaitingUserConfirmation)
                    context.startActivity(confirmIntent)
                } else {
                    GitHubAppUpdater.notifyInstallEvent(
                        UpdateInstallEvent.Failed("Unable to launch update confirmation.")
                    )
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                GitHubAppUpdater.clearPendingApkCache(context)
                GitHubAppUpdater.notifyInstallEvent(UpdateInstallEvent.Succeeded)
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                GitHubAppUpdater.notifyInstallEvent(
                    UpdateInstallEvent.Failed("Update was cancelled.")
                )
            }

            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                GitHubAppUpdater.notifyInstallEvent(
                    UpdateInstallEvent.Failed(
                        "Package signature conflicts with an older build. Uninstall the previous version once and install this release so future updates apply cleanly."
                    )
                )
            }

            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                GitHubAppUpdater.notifyInstallEvent(
                    UpdateInstallEvent.Failed("Not enough storage space to apply this update.")
                )
            }

            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                GitHubAppUpdater.notifyInstallEvent(
                    UpdateInstallEvent.Failed("This update package is not compatible with this device.")
                )
            }

            else -> {
                GitHubAppUpdater.notifyInstallEvent(
                    UpdateInstallEvent.Failed(
                        statusMessage?.takeIf { it.isNotBlank() }
                            ?: "Update failed (error code $status)."
                    )
                )
            }
        }
    }
}
