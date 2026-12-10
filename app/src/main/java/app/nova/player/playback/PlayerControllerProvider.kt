package app.nova.player.playback

/** Implemented by the Application so that the media service can reach the one controller. */
interface PlayerControllerProvider {
    val playerController: PlayerController
}
