package app.missingwidget.core.data.photo

import android.content.Context
import app.missingwidget.core.model.PhotoSize
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 사진 파일 캐시: noBackupFilesDir/photos/{건}/{크기}.webp, 받은 사진의 토큰은 {건}/token.
 * 건이 해제되거나 사진 토큰이 바뀌거나 없어지면 폴더째 지운다(예전 사진으로 돌아가지 않게).
 * 사진에는 공유·저장 기능을 두지 않는다.
 */
@Singleton
class PhotoStore @Inject constructor(@ApplicationContext context: Context) {
    private val root = File(context.noBackupFilesDir, "photos")

    fun file(caseId: String, size: PhotoSize): File = File(dir(caseId), "${size.pathSegment}.webp")

    fun existing(caseId: String, size: PhotoSize): File? = file(caseId, size).takeIf { it.exists() }

    /** 원하는 크기가 없으면 가까운 다른 크기로 대신한다. */
    fun best(caseId: String, preferred: PhotoSize): File? =
        existing(caseId, preferred)
            ?: PhotoSize.entries.sortedBy { kotlin.math.abs(it.px - preferred.px) }.firstNotNullOfOrNull { existing(caseId, it) }

    suspend fun write(caseId: String, size: PhotoSize, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val target = file(caseId, size)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(target)) {
            tmp.delete()
            error("사진 저장 실패")
        }
    }

    /** 이 폴더의 사진을 받은 토큰. 예전 버전이 받은 사진에는 없다. */
    fun token(caseId: String): String? = runCatching { File(dir(caseId), TOKEN_FILE).readText() }.getOrNull()

    /**
     * 카드의 사진 토큰과 저장한 사진이 다르면(사진 교체·철회) 모든 크기를 지운다.
     * 새 토큰을 적어 두므로 이후 받는 사진은 새 토큰의 것이다. 지웠으면 true.
     */
    suspend fun matchToken(caseId: String, token: String?): Boolean = withContext(Dispatchers.IO) {
        val folder = dir(caseId)
        if (token == null) {
            // 사진이 철회됐거나 없는 건: 남은 사진을 모두 지운다.
            val existed = folder.exists()
            folder.deleteRecursively()
            return@withContext existed
        }
        val stored = token(caseId)
        val stale = folder.exists() && stored != token
        if (stale) folder.deleteRecursively()
        if (stale || stored == null) {
            folder.mkdirs()
            File(folder, TOKEN_FILE).writeText(token)
        }
        stale
    }

    suspend fun delete(caseId: String) = withContext(Dispatchers.IO) { dir(caseId).deleteRecursively() }

    suspend fun deleteAll() = withContext(Dispatchers.IO) { root.deleteRecursively() }

    private fun dir(caseId: String) = File(root, caseId.replace(Regex("[^A-Za-z0-9_-]"), "_"))

    private companion object {
        const val TOKEN_FILE = "token"
    }
}
