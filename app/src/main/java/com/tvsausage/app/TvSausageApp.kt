package com.tvsausage.app

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.tvsausage.app.data.MediaRepository
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.epg.EpgRepository
import com.tvsausage.app.player.LiveController
import com.tvsausage.app.player.TvPlayer
import kotlinx.coroutines.Dispatchers
import com.tvsausage.app.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Conteneur de dépendances minimal (pas de framework d'injection : démarrage plus rapide). */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    val database: AppDatabase = AppDatabase.create(context)

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val epg = EpgRepository(database, http, context.cacheDir)

    val playlists = PlaylistRepository(
        db = database,
        http = http,
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE),
        epg = epg,
        scope = scope,
    )

    val media = MediaRepository(database, http)

    /** Lecteur TV partagé entre l'aperçu de la liste et le plein écran. */
    val livePlayer: TvPlayer by lazy { TvPlayer(context, http, live = true) }

    val liveController: LiveController by lazy { LiveController(livePlayer) }
}

private const val HOUR = 60 * 60 * 1000L

class TvSausageApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Actualisation automatique : playlist (TV, films, séries) au-delà de 24 h, guide TV
        // au-delà de 12 h. Vérifié au lancement puis toutes les 30 min tant que l'app tourne.
        container.scope.launch {
            while (true) {
                runCatching {
                    container.playlists.refreshStale(playlistMaxAgeMs = 24 * HOUR, epgMaxAgeMs = 12 * HOUR)
                }
                delay(30 * 60 * 1000L)
            }
        }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(container.http)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("logos")).maxSizeBytes(100L * 1024 * 1024).build() }
        .crossfade(false)
        .respectCacheHeaders(false)
        .build()
}

val Context.appContainer: AppContainer get() = (applicationContext as TvSausageApp).container
