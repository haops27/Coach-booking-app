package com.veque.android.app

import android.content.Context
import androidx.room.Room
import com.veque.android.BuildConfig
import com.veque.android.core.local.AppDatabase
import com.veque.android.core.network.ApiClient
import com.veque.android.core.session.SessionStore
import com.veque.android.feature.auth.AuthGateway
import com.veque.android.feature.auth.AuthRepository
import com.veque.android.feature.booking.BookingGateway
import com.veque.android.feature.booking.FakeBookingGateway
import com.veque.android.feature.staff_trips.StaffTripGateway
import com.veque.android.feature.staff_trips.StaffTripRepository
import com.veque.android.feature.trips.TripGateway
import com.veque.android.feature.trips.TripRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "veque-local.db").build()

    @Provides
    fun dao(database: AppDatabase) = database.localDao()

    @Provides
    @Singleton
    fun httpClient(): HttpClient = HttpClient(OkHttp) {
        expectSuccess = false
        followRedirects = false
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = true }) }
        install(HttpTimeout) { requestTimeoutMillis = 15_000; connectTimeoutMillis = 10_000; socketTimeoutMillis = 15_000 }
        // Do not install a body/header logging plugin: these requests may carry private data.
        engine { config { followRedirects(false); followSslRedirects(false); retryOnConnectionFailure(false) } }
    }

    @Provides
    @Singleton
    fun api(client: HttpClient, session: SessionStore) = ApiClient(client, session, BuildConfig.API_BASE_URL)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AuthBindingsModule {
    @Binds
    @Singleton
    abstract fun bindAuthGateway(impl: AuthRepository): AuthGateway

    @Binds
    @Singleton
    abstract fun bindTripGateway(impl: TripRepository): TripGateway

    @Binds
    @Singleton
    abstract fun bindStaffTripGateway(impl: StaffTripRepository): StaffTripGateway

    // TODO(Phase 2.2 - Dev B): replace with real BookingRepository via Phase2DataModule
    @Binds
    @Singleton
    abstract fun bindBookingGateway(impl: FakeBookingGateway): BookingGateway
}
