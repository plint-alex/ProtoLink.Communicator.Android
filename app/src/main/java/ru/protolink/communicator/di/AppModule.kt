package ru.protolink.communicator.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import ru.protolink.communicator.BuildConfig
import ru.protolink.communicator.data.CloudListingDiskCache
import ru.protolink.communicator.data.SettingsStore
import ru.protolink.communicator.data.TokenAuthenticator
import ru.protolink.communicator.data.TokenStore
import java.io.File
import ru.protolink.communicator.data.api.ProtoLinkApi
import ru.protolink.communicator.data.db.AppDatabase
import ru.protolink.communicator.data.db.MIGRATION_1_2
import ru.protolink.communicator.data.db.MIGRATION_2_3
import ru.protolink.communicator.data.db.MIGRATION_3_4
import ru.protolink.communicator.data.db.RoomMetadataStore
import ru.protolink.communicator.data.db.SyncMetaDao
import ru.protolink.communicator.data.db.SyncTombstoneDao
import ru.protolink.communicator.sync.ports.MetadataStore
import ru.protolink.communicator.syncadapt.ApiRemoteCloud
import ru.protolink.communicator.syncadapt.SafLocalFileSystem
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun db(@ApplicationContext ctx: Context): AppDatabase =
        Room.databaseBuilder(ctx, AppDatabase::class.java, "protolink.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun dao(db: AppDatabase): SyncMetaDao = db.syncMetaDao()

    @Provides fun tombstoneDao(db: AppDatabase): SyncTombstoneDao = db.syncTombstoneDao()

    @Provides @Singleton
    fun listingCache(@ApplicationContext ctx: Context): CloudListingDiskCache =
        CloudListingDiskCache(File(ctx.filesDir, "cloud-listing-cache"))

    @Provides @Singleton
    fun metadataStore(
        dao: SyncMetaDao,
        tombstoneDao: SyncTombstoneDao,
        listingCache: CloudListingDiskCache
    ): MetadataStore = RoomMetadataStore(dao, tombstoneDao, listingCache)

    @Provides @Singleton
    fun okHttp(
        tokenStore: TokenStore,
        authenticator: TokenAuthenticator
    ): OkHttpClient {
        val auth = Interceptor { chain ->
            val token = tokenStore.load()?.accessToken
            val req = if (token.isNullOrBlank()) chain.request()
            else chain.request().newBuilder().header("Authorization", "Bearer $token").build()
            chain.proceed(req)
        }
        // Do NOT body-log GetEntities: WalkRemote floods ~3.5k folder listings (Win DevTools
        // hang class). Path-only BASIC interceptor still counts requests.
        val messengerLog = Interceptor { chain ->
            val req = chain.request()
            val path = req.url.encodedPath
            val isGetEntities = path.contains("GetEntities", true) && req.method.equals("POST", true)
            val watch = !isGetEntities && (
                path.contains("AddEntity", true) ||
                    path.contains("AddEntities", true) ||
                    path.contains("AddPermission", true) ||
                    path.contains("commands", true)
                )
            if (watch) {
                val copy = req.newBuilder().build()
                val buffer = okio.Buffer()
                copy.body?.writeTo(buffer)
                val reqBody = buffer.readUtf8().take(2000)
                android.util.Log.i("ProtoLinkHttp", "--> ${req.method} $path body=$reqBody")
            }
            val resp = chain.proceed(req)
            if (watch) {
                val peek = resp.peekBody(2000)
                android.util.Log.i("ProtoLinkHttp", "<-- ${resp.code} $path body=${peek.string()}")
            }
            resp
        }
        // Default maxRequestsPerHost=5 capped Force walkRemote Semaphore(24) to ~5 in-flight
        // GetEntities — live ~140–180 GE/min on 898c1453 (≈ concurrency-8 band). Match walk.
        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequestsPerHost = ru.protolink.communicator.sync.engine.SyncEngine.WALK_REMOTE_CONCURRENCY
        }
        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .addInterceptor(auth)
            .addInterceptor(messengerLog)
            .addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
            .authenticator(authenticator)
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .build()
    }

    @Provides @Singleton
    fun api(client: OkHttpClient, settingsStore: SettingsStore): ProtoLinkApi {
        val base = settingsStore.load().apiBaseAddress.ifBlank { BuildConfig.API_BASE_URL }
            .let { if (it.endsWith("/")) it else "$it/" }
        return Retrofit.Builder()
            .baseUrl(base)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ProtoLinkApi::class.java)
    }

    @Provides @Singleton
    fun remoteCloud(api: ProtoLinkApi) = ApiRemoteCloud(api)

    @Provides @Singleton
    fun localFs(@ApplicationContext ctx: Context) = SafLocalFileSystem(ctx)
}
