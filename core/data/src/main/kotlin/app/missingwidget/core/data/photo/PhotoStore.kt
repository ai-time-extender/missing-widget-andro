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
 * 사진 파일 캐시: noBackupFilesDir/photos/{건}/{크기}.webp
 * 건이 해제되면 폴더째 지운다. 사진에는 공유·저장 기능을 두지 않는다.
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

    suspend fun delete(caseId: String) = withContext(Dispatchers.IO) { dir(caseId).deleteRecursively() }

    suspend fun deleteAll() = withContext(Dispatchers.IO) { root.deleteRecursively() }

    private fun dir(caseId: String) = File(root, caseId.replace(Regex("[^A-Za-z0-9_-]"), "_"))
}
