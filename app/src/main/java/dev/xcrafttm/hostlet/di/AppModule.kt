package dev.xcrafttm.hostlet.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.xcrafttm.hostlet.data.HostletDatabase
import dev.xcrafttm.hostlet.mcjars.BuildInstaller
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.runtime.JavaLauncher
import dev.xcrafttm.hostlet.runtime.JavaRuntimes
import dev.xcrafttm.hostlet.runtime.NetworkSetup
import dev.xcrafttm.hostlet.tunnel.Gateway
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import javax.inject.Qualifier
import javax.inject.Singleton

/** A scope that lives as long as the app process (installations, server processes). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppScope

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun httpClient(): HttpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }) }
        // Long timeout: server and runtime downloads are large.
        install(HttpTimeout) { requestTimeoutMillis = 15 * 60_000; connectTimeoutMillis = 15_000; socketTimeoutMillis = 60_000 }
        defaultRequest { header("User-Agent", "XC-Hostlet") }
    }

    @Provides @Singleton @AppScope
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @Singleton fun database(@ApplicationContext c: Context) = HostletDatabase.create(c)
    @Provides fun serverDao(db: HostletDatabase) = db.servers()
    @Provides fun scheduleDao(db: HostletDatabase) = db.schedules()
    @Provides fun statDao(db: HostletDatabase) = db.stats()

    @Provides @Singleton fun mcJars(http: HttpClient) = McJarsClient(http)
    @Provides @Singleton fun modrinth(http: HttpClient) = dev.xcrafttm.hostlet.content.Modrinth(http)
    @Provides @Singleton fun modpacks(@ApplicationContext c: Context, m: dev.xcrafttm.hostlet.content.Modrinth) = dev.xcrafttm.hostlet.content.Modpacks(c, m)
    @Provides @Singleton fun installer(http: HttpClient) = BuildInstaller(http)
    @Provides @Singleton fun runtimes(@ApplicationContext c: Context) = JavaRuntimes(c)
    @Provides @Singleton fun packaged(@ApplicationContext c: Context) = dev.xcrafttm.hostlet.runtime.PackagedRuntimes(java.io.File(c.filesDir, "packages"), c.cacheDir)
    @Provides @Singleton fun launcher(@ApplicationContext c: Context) = JavaLauncher(c)
    @Provides @Singleton fun network(@ApplicationContext c: Context, l: JavaLauncher) = NetworkSetup(c, l)
    @Provides @Singleton fun compat(@ApplicationContext c: Context) = dev.xcrafttm.hostlet.runtime.AndroidCompat(c)
    @Provides @Singleton fun gateway(@ApplicationContext c: Context, @AppScope scope: CoroutineScope) = Gateway(c, scope)
}
