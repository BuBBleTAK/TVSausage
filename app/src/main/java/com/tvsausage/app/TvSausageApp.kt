package com.tvsausage.app

import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Conteneur de dépendances minimal (pas de framework d'injection : démarrage plus rapide). */
class AppContainer(context: Context) {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    val database: AppDatabase = AppDatabase.create(context)

    val playlists = PlaylistRepository(
        db = database,
        http = http,
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE),
    )
}

class TvSausageApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    val appScope = CoroutineScope(SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch { container.playlists.refreshStale(maxAgeMs = 12 * 60 * 60 * 1000L) }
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
