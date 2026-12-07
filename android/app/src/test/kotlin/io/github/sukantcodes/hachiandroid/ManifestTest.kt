package io.github.sukantcodes.hachiandroid

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Guards permissions that no compile step checks but that break the app at runtime on a real device. */
class ManifestTest {
    private val manifest = File("src/main/AndroidManifest.xml").readText()

    private fun declares(permission: String) = manifest.contains("<uses-permission android:name=\"$permission\"")

    @Test fun internetIsDeclaredSoLoopbackSocketsWork() {
        assertTrue("INTERNET missing: ServerSocket/HttpURLConnection fail with EPERM", declares("android.permission.INTERNET"))
    }

    @Test fun foregroundServicePermissionsAndTermuxPermissionDeclared() {
        listOf(
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
            "android.permission.POST_NOTIFICATIONS",
            "com.termux.permission.RUN_COMMAND",
        ).forEach { assertTrue("$it missing", declares(it)) }
    }

    @Test fun appDoesNotAllowBackupOfKeystoreBoundData() {
        assertTrue(manifest.contains("android:allowBackup=\"false\""))
    }

    @Test fun termuxResultReceiverRegisteredAndNotExported() {
        assertTrue(manifest.contains("android:name=\".TermuxResultReceiver\""))
        assertTrue(Regex("TermuxResultReceiver\"\\s+android:exported=\"false\"").containsMatchIn(manifest))
    }
}
