package app.missingwidget.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import androidx.room.Room
import app.missingwidget.core.data.BuildConfig
import app.missingwidget.core.data.api.DemoMissingApi
import app.missingwidget.core.data.api.HttpMissingApi
import app.missingwidget.core.data.api.MissingApi
import app.missingwidget.core.data.db.AppDatabase
import app.missingwidget.core.data.settings.EncryptedSettingsSerializer
import app.missingwidget.core.model.UserSettings
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.time.Clock
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun clock(): Clock = Clock.systemDefaultZone()

    @Provides
    @Singleton
    fun json(): Json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    @Singleton
    fun settingsAead(@ApplicationContext context: Context): Aead {
        AeadConfig.register()
        val handle = AndroidKeysetManager.Builder()
            .withSharedPref(context, "settings_keyset", "missing_widget_keys")
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri("android-keystore://missing_widget_settings_key")
            .build()
            .keysetHandle
        return handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    @Provides
    @Singleton
    fun settingsStore(@ApplicationContext context: Context, aead: Aead): DataStore<UserSettings> =
        DataStoreFactory.create(
            serializer = EncryptedSettingsSerializer(aead),
            corruptionHandler = ReplaceFileCorruptionHandler { UserSettings() },
            produceFile = { context.dataStoreFile("settings.enc") },
        )

    @Provides
    @Singleton
    fun okHttp(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun api(client: OkHttpClient, json: Json, clock: Clock): MissingApi =
        if (BuildConfig.API_BASE_URL.isBlank()) DemoMissingApi(clock) else HttpMissingApi(BuildConfig.API_BASE_URL, client, json)
}
