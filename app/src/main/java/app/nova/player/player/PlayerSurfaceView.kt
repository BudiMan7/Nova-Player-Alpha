package app.nova.player.player

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView
import app.nova.player.playback.PlayerController

/**
 * Gives the Surface to the controller. [surfaceDestroyed] blocks on purpose: once it returns
 * Android may free the Surface, so the player has to be done with it by then. The attach itself is
 * asynchronous and the controller drops it if the surface was destroyed again before it ran.
 */
class PlayerSurfaceView(context: Context, private val controller: PlayerController) : SurfaceView(context), SurfaceHolder.Callback {
    init {
        holder.addCallback(this)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val frame = holder.surfaceFrame
        controller.attachSurface(holder.surface, frame.width(), frame.height())
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        controller.surfaceSizeChanged(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        controller.detachSurfaceBlocking()
    }
}
