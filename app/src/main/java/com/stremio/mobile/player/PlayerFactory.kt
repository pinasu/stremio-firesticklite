package com.stremio.mobile.player

import android.content.Context

object PlayerFactory {
    /**
     * The Fire TV build ships only ExoPlayer: MPV and its native libraries are not in the APK, so
     * every engine (including a legacy "mpv" profile value) gets an [ExoStreamPlayer].
     */
    @Suppress("UNUSED_PARAMETER")
    fun create(
        context: Context,
        engine: PlayerEngine,
        settings: com.stremio.core.types.profile.Profile.Settings? = null
    ): Player = ExoStreamPlayer(context, settings)
}
