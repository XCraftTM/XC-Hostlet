package dev.xcrafttm.hostlet.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.runtime.JavaLauncher
import dev.xcrafttm.hostlet.runtime.JavaRuntimes
import dev.xcrafttm.hostlet.runtime.NetworkSetup
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun httpClient(): HttpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = false }) }
        install(HttpTimeout) { requestTimeoutMillis = 30_000; connectTimeoutMillis = 15_000 }
        defaultRequest { header("User-Agent", "XC-Hostlet") }
    }

    @Provides @Singleton fun mcJars(http: HttpClient) = McJarsClient(http)
    @Provides @Singleton fun runtimes(@ApplicationContext c: Context) = JavaRuntimes(c)
    @Provides @Singleton fun launcher(@ApplicationContext c: Context) = JavaLauncher(c)
    @Provides @Singleton fun network(@ApplicationContext c: Context, l: JavaLauncher) = NetworkSetup(c, l)
}
