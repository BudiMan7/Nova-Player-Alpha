package app.nova.player.domain

enum class MediaAccess { FULL, PARTIAL, DENIED }

/** Which permission name Android wants for reading videos depends on the Android version. */
object MediaPermissions {
    const val READ_MEDIA_VIDEO = "android.permission.READ_MEDIA_VIDEO"
    const val READ_MEDIA_VISUAL_USER_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
    const val READ_EXTERNAL_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"

    /** Permissions to request on this Android version (sdk = Build.VERSION.SDK_INT). */
    fun required(sdk: Int): List<String> = when {
        sdk >= 34 -> listOf(READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED)
        sdk >= 33 -> listOf(READ_MEDIA_VIDEO)
        else -> listOf(READ_EXTERNAL_STORAGE)
    }

    fun access(sdk: Int, granted: Set<String>): MediaAccess = when {
        sdk >= 33 && READ_MEDIA_VIDEO in granted -> MediaAccess.FULL
        sdk >= 34 && READ_MEDIA_VISUAL_USER_SELECTED in granted -> MediaAccess.PARTIAL
        sdk < 33 && READ_EXTERNAL_STORAGE in granted -> MediaAccess.FULL
        else -> MediaAccess.DENIED
    }
}
