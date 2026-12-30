package cat.narezany.margycode.phone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import cat.narezany.margycode.tr

/** Gets the result of an apk installation started by phone_install_apk. */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(PackageInstaller.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(PackageInstaller.EXTRA_INTENT)
            }
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(confirm) }
            }
            lastResult = tr("Android ждёт подтверждения установки.", "Android is waiting for the person to confirm the install.")
            return
        }
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        val pkg = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME).orEmpty()
        lastResult = when (status) {
            PackageInstaller.STATUS_SUCCESS -> tr("Установлено", "Installed") + if (pkg.isNotEmpty()) " $pkg" else ""
            PackageInstaller.STATUS_FAILURE_ABORTED -> tr("Установка отменена", "Install cancelled")
            PackageInstaller.STATUS_FAILURE_CONFLICT -> tr("Конфликт подписи или версии", "Signature or version conflict")
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> tr("Несовместимо с телефоном", "Incompatible with the phone")
            PackageInstaller.STATUS_FAILURE_STORAGE -> tr("Не хватает места", "Not enough space")
            else -> tr("Установка не удалась", "Install failed") + " ($status)" + if (message.isNotEmpty()) ": $message" else ""
        }
    }

    companion object {
        @Volatile
        var lastResult: String? = null
    }
}
