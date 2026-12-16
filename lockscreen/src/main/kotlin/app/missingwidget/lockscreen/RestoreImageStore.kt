package app.missingwidget.lockscreen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "원래 배경으로 쓸 사진"의 복사본. 고른 사진의 권한이 사라져도 되돌릴 수 있게 앱 안에 둔다.
 * 백업 대상이 아닌 폴더에 저장한다.
 */
@Singleton
class RestoreImageStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val file get() = File(context.noBackupFilesDir, "lockscreen/restore.img")

    fun exists(): Boolean = file.exists()

    suspend fun save(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val target = file
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "restore.tmp")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } } != null
        }.getOrDefault(false)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (copied) BitmapFactory.decodeFile(tmp.path, bounds)
        if (copied && bounds.outWidth > 0) {
            tmp.renameTo(target)
        } else {
            tmp.delete()
            false
        }
    }

    suspend fun load(maxPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    suspend fun delete() = withContext(Dispatchers.IO) { file.parentFile?.deleteRecursively() }
}
