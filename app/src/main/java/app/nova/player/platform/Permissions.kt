package app.nova.player.platform

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import app.nova.player.domain.MediaAccess
import app.nova.player.domain.MediaPermissions

object Permissions {
    /** What the app may read right now (can change while the app runs, on Android 14 especially). */
    fun mediaAccess(context: Context): MediaAccess {
        val granted = MediaPermissions.required(Build.VERSION.SDK_INT)
            .filter { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
            .toSet()
        return MediaPermissions.access(Build.VERSION.SDK_INT, granted)
    }

    fun toRequest(): Array<String> = MediaPermissions.required(Build.VERSION.SDK_INT).toTypedArray()

    /** Android 13+ asks before showing a notification; without it the media notification stays hidden. */
    fun needsNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    const val NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
}
