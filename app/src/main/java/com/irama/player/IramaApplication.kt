package com.irama.player

import android.app.Application
import com.irama.player.audio.AudioFx
import com.irama.player.data.CustomOrder
import com.irama.player.data.FolderStore
import com.irama.player.data.PlayStats
import com.irama.player.data.PlaylistStore
import com.irama.player.download.YtDownloader

class IramaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AudioFx.init(this)
        PlaylistStore.init(this)
        PlayStats.init(this)
        CustomOrder.init(this)
        FolderStore.init(this)
        YtDownloader.init(this)
    }
}
