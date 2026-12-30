package com.yeshandev.kinematv.phone

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.yeshandev.kinematv.data.Catalog
import com.yeshandev.kinematv.data.Http
import com.yeshandev.kinematv.data.Library
import com.yeshandev.kinematv.data.Playback
import com.yeshandev.kinematv.data.RecentSearches
import com.yeshandev.kinematv.data.Releases
import com.yeshandev.kinematv.data.Secret
import com.yeshandev.kinematv.data.SecretStore
import com.yeshandev.kinematv.data.Settings
import com.yeshandev.kinematv.data.Updater
import com.yeshandev.kinematv.data.UpdaterHost
import com.yeshandev.kinematv.providers.IntroDb
import com.yeshandev.kinematv.providers.OpenSubtitles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Holds the app's single instances, as the TV app does; there is no DI framework. */
class PhoneApp : Application(), SingletonImageLoader.Factory, UpdaterHost {
    lateinit var secrets: SecretStore
    lateinit var settings: Settings
    lateinit var library: Library
    lateinit var catalog: Catalog
    lateinit var recentSearches: RecentSearches
    lateinit var playback: Playback
    lateinit var openSubtitles: OpenSubtitles
    override lateinit var updater: Updater
    lateinit var update: AppUpdate
    val introDb = IntroDb()

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        secrets = SecretStore(this)
        // The Keystore and the HTTP clients are slow to start; get them ready off the main thread.
        appScope.launch {
            secrets.warm()
            Http.client
        }
        settings = Settings(this)
        library = Library(filesDir)
        catalog = Catalog(settings, secrets)
        recentSearches = RecentSearches(this)
        updater = Updater(this, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong(), Releases.PHONE_APK_NAME, device = "phone")
        update = AppUpdate(updater, appScope)
        playback = Playback(settings, secrets)
        openSubtitles = OpenSubtitles(
            apiKey = { secrets.get(Secret.OpenSubtitlesKey) },
            login = {
                val user = secrets.get(Secret.OpenSubtitlesUser)?.takeIf { it.isNotBlank() }
                val password = secrets.get(Secret.OpenSubtitlesPassword)?.takeIf { it.isNotBlank() }
                if (user != null && password != null) user to password else null
            },
            userAgent = "KinemaTV v${BuildConfig.VERSION_NAME}",
        )
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { Http.media })) }
            .crossfade(true)
            .build()
}
