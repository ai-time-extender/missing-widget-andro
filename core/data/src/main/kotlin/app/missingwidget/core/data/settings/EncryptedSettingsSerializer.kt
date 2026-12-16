package app.missingwidget.core.data.settings

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import app.missingwidget.core.model.UserSettings
import com.google.crypto.tink.Aead
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException

/**
 * 동네 좌표와 마지막 대략 위치가 들어 있으므로 Android Keystore 키로 암호화해 저장한다.
 * 파일은 백업에서 제외된다(data_extraction_rules).
 */
class EncryptedSettingsSerializer(private val aead: Aead) : Serializer<UserSettings> {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override val defaultValue: UserSettings = UserSettings()

    override suspend fun readFrom(input: InputStream): UserSettings {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return defaultValue
        return try {
            val plain = aead.decrypt(bytes, ASSOCIATED_DATA)
            json.decodeFromString(UserSettings.serializer(), plain.decodeToString())
        } catch (e: GeneralSecurityException) {
            throw CorruptionException("설정을 복호화할 수 없습니다", e)
        } catch (e: SerializationException) {
            throw CorruptionException("설정 형식이 올바르지 않습니다", e)
        }
    }

    override suspend fun writeTo(t: UserSettings, output: OutputStream) {
        val plain = json.encodeToString(UserSettings.serializer(), t).encodeToByteArray()
        output.write(aead.encrypt(plain, ASSOCIATED_DATA))
    }

    private companion object {
        val ASSOCIATED_DATA = "missing-widget/settings/v1".encodeToByteArray()
    }
}
