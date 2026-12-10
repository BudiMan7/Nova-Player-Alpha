package app.nova.player.app

import android.app.Application
import app.nova.player.playback.PlayerController
import app.nova.player.playback.PlayerControllerProvider

class NovaApplication : Application(), PlayerControllerProvider {
    lateinit var container: AppContainer
        private set

    override val playerController: PlayerController get() = container.player

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.library.refresh()
    }
}
