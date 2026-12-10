package app.nova.player.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import app.nova.player.app.AppContainer

/** Builds a ViewModel that needs the [AppContainer]. */
fun <T : ViewModel> containerFactory(container: AppContainer, build: (AppContainer) -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <V : ViewModel> create(modelClass: Class<V>): V = build(container) as V
    }
