package io.github.dismasau.alchemy101.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.dismasau.alchemy101.data.off.OffApi
import io.github.dismasau.alchemy101.data.off.OpenFoodFacts
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun okHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", OpenFoodFacts.USER_AGENT).build())
        }
        // A scan should fall through to "add from label" quickly on a poor connection.
        .callTimeout(12, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun offApi(client: OkHttpClient): OffApi = Retrofit.Builder()
        .baseUrl(OpenFoodFacts.BASE_URL)
        .client(client)
        .addConverterFactory(Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(OffApi::class.java)
}
