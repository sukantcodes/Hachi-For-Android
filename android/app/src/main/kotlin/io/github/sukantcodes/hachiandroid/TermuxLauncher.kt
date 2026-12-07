package io.github.sukantcodes.hachiandroid

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

sealed class LaunchResult {
    object Sent : LaunchResult()
    object NotInstalled : LaunchResult()
    object PermissionDenied : LaunchResult()
    data class Failed(val reason: String) : LaunchResult()
}

/**
 * Starts the engine through Termux's RUN_COMMAND intent API.
 * Requires: Termux (F-Droid/GitHub build), `allow-external-apps=true` in ~/.termux/termux.properties,
 * and the com.termux.permission.RUN_COMMAND runtime permission. NOT yet verified on a device.
 */
object TermuxLauncher {
    const val PACKAGE = "com.termux"
    const val HOME = "/data/data/com.termux/files/home"
    const val DEFAULT_LAUNCHER = "$HOME/Hachi-For-Android/scripts/hachi-android"
    private const val SERVICE = "com.termux.app.RunCommandService"

    fun buildArguments(bridgeUrl: String, bridgeToken: String): Array<String> =
        arrayOf("--bridge-url", bridgeUrl, "--bridge-token", bridgeToken)

    fun isInstalled(pm: PackageManager): Boolean = try {
        pm.getPackageInfo(PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun launch(ctx: Context, bridgeUrl: String, bridgeToken: String, launcherPath: String = DEFAULT_LAUNCHER): LaunchResult {
        if (!isInstalled(ctx.packageManager)) return LaunchResult.NotInstalled
        val intent = Intent("com.termux.RUN_COMMAND").apply {
            setClassName(PACKAGE, SERVICE)
            putExtra("com.termux.RUN_COMMAND_PATH", launcherPath)
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", buildArguments(bridgeUrl, bridgeToken))
            putExtra("com.termux.RUN_COMMAND_WORKDIR", HOME)
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            // Termux calls this when the command ends, with stdout/stderr/exitCode; shown in the app for diagnosis.
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val cb = Intent(ctx, TermuxResultReceiver::class.java)
            putExtra(
                "com.termux.RUN_COMMAND_PENDING_INTENT",
                PendingIntent.getBroadcast(ctx, 0, cb, PendingIntent.FLAG_UPDATE_CURRENT or mutable),
            )
        }
        return try {
            ctx.startForegroundService(intent)
            LaunchResult.Sent
        } catch (e: SecurityException) {
            LaunchResult.PermissionDenied
        } catch (e: Exception) {
            LaunchResult.Failed(e.javaClass.simpleName + ": " + (e.message ?: ""))
        }
    }
}
