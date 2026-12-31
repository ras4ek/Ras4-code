package com.ras4ek.ras4code.phone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.ras4ek.ras4code.tr

/** Receives the outcome of an APK install started by phone_install_apk. */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)

        // Android is showing its own confirmation dialog; wait for the person's answer.
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent
            }
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(confirm) }
                lastResult = tr(
                    "Android спрашивает подтверждение установки. Нажмите «Установить» в открывшемся окне.",
                    "Android is asking to confirm the install. Tap \"Install\" in the window that opened.",
                )
            } else {
                lastResult = tr("Android не смог показать окно установки.", "Android couldn't show the install window.")
            }
            return
        }

        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME).orEmpty()
        val suffix = if (pkg.isNotEmpty()) " ($pkg)" else ""
        lastResult = when (status) {
            PackageInstaller.STATUS_SUCCESS -> tr("Установлено", "Installed") + suffix
            PackageInstaller.STATUS_FAILURE_ABORTED -> tr("Установка отменена", "Install cancelled")
            PackageInstaller.STATUS_FAILURE_CONFLICT ->
                tr("Конфликт подписи или версии: сначала удалите старую версию", "Signature or version conflict: remove the old version first") + suffix
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                tr("Несовместимо с этим телефоном", "Incompatible with this phone") + suffix
            PackageInstaller.STATUS_FAILURE_STORAGE -> tr("Не хватает места для установки", "Not enough space to install")
            PackageInstaller.STATUS_FAILURE_BLOCKED -> tr("Система заблокировала установку", "The system blocked the install")
            PackageInstaller.STATUS_FAILURE_INVALID -> tr("Файл APK повреждён", "The APK file is damaged")
            else -> tr("Установка не удалась", "Install failed") + " ($status)" +
                if (message.isNotEmpty()) ": $message" else ""
        }
    }

    companion object {
        /** The latest result, readable by the phone_* tools after the broadcast arrives. */
        @Volatile
        var lastResult: String? = null
    }
}
