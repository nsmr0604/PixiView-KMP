package me.matsumo.fanbox.core.repository

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import io.github.aakira.napier.Napier
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import me.matsumo.fanbox.core.datastore.SettingDataStore
import me.matsumo.fanbox.core.model.FanboxDownloadItems.Item
import me.matsumo.fanbox.core.model.FanboxDownloadItems.RequestType
import me.matsumo.fanbox.core.model.fanbox.PostDetail
import me.matsumo.fanbox.core.model.fanbox.PostId
import me.matsumo.fanbox.core.repository.download.DownloadDirectories
import java.io.File
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

/** Android のキャッシュへの追記と、指定ディレクトリまたは MediaStore への保存を担当する。 */
internal class AndroidDownloadStorage(
    private val context: Context,
    private val userDataStore: SettingDataStore,
    private val fanboxRepository: FanboxRepository,
) : DownloadStorage<File> {
    private val directories = DownloadDirectories(userDataStore)
    private val postDetails = mutableMapOf<PostId, PostDetail>()

    override suspend fun getSaveDirectory(requestType: RequestType): String = (getParentFile(requestType) ?: getOldParentFile(requestType, true))?.filePath ?: "Unknown"

    override suspend fun receive(item: Item, transfer: ChunkTransfer): File {
        val tmpFile = File(context.cacheDir, "tmp-${item.name}.${item.extension}")

        // チャンクを追記していくため、中断した前回のダウンロードが残っていると先頭に
        // 混入する。書き始める前に必ず消す。
        tmpFile.delete()

        try {
            transfer { chunk -> tmpFile.appendBytes(chunk) }
        } catch (e: Throwable) {
            // 失敗とキャンセルのどちらでも書きかけを残さない。CancellationException も
            // ここを通るため、削除してからそのまま再送出する。
            tmpFile.delete()
            throw e
        }

        return tmpFile
    }

    private fun getOldParentFile(
        requestType: RequestType,
        isDryRun: Boolean = false,
    ): UniFile? {
        val environmentDir = when (requestType) {
            is RequestType.Image -> Environment.DIRECTORY_PICTURES
            is RequestType.File -> Environment.DIRECTORY_DOWNLOADS
            is RequestType.WholePost -> Environment.DIRECTORY_DOWNLOADS
        }

        // クリエイター・投稿のディレクトリは save 側で DownloadDirectories から組み立てる。
        val dir = File("${Environment.getExternalStorageDirectory().path}/$environmentDir", "FANBOX")

        if (!isDryRun && !dir.exists() && !dir.mkdirs()) return null

        return UniFile.fromFile(dir)
    }

    private suspend fun getParentFile(requestType: RequestType): UniFile? {
        val userData = userDataStore.setting.first()

        return when (requestType) {
            is RequestType.Image -> {
                if (userData.imageSaveDirectory.isBlank()) return null
                UniFile.fromUri(context, userData.imageSaveDirectory.toUri())
            }

            is RequestType.File -> {
                if (userData.fileSaveDirectory.isBlank()) return null
                UniFile.fromUri(context, userData.fileSaveDirectory.toUri())
            }

            // クリエイター・投稿の階層は save 側で DownloadDirectories を通じて作る。
            is RequestType.WholePost -> {
                if (userData.postSaveDirectory.isBlank()) return null
                UniFile.fromUri(context, userData.postSaveDirectory.toUri())
            }
        }
    }

    override suspend fun save(
        item: Item,
        requestType: RequestType,
        data: File,
    ) {
        try {
            val detail = detailIfNeeded(item.postId, requestType)
            val creatorDirName = directories.creatorDirName(requestType, detail)
            val postDirName = directories.postDirName(item.postId, postTitle(requestType, detail))
            val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.extension)
            val root = getParentFile(requestType) ?: getOldParentFile(requestType)
            val selectedLocation = root
                ?.createDirectory(creatorDirName)
                ?.let { creatorDir -> postDirName?.let { creatorDir.createDirectory(it) } ?: creatorDir }
            val name = "${item.name}.${item.extension.ifBlank { "jpeg" }}"

            if (selectedLocation != null) {
                saveFileToSelectedLocation(
                    name = name,
                    tmpFile = data,
                    parentFile = selectedLocation,
                    mimeType = mimeType,
                )
            } else {
                requireMediaStoreSupport(Build.VERSION.SDK_INT)

                saveFileAfterSdkQ(
                    fileName = name,
                    tmpFile = data,
                    mimeType = mimeType,
                    requestType = requestType,
                    creatorDirName = creatorDirName,
                    postDirName = postDirName,
                )
            }
        } finally {
            discard(data)
        }

        delay(500.milliseconds)
    }

    override fun discard(data: File) {
        if (!data.delete() && data.exists()) {
            Napier.e { "Failed to remove temporary download" }
        }
    }

    /** クリエイター名・投稿名を使う保存では投稿詳細を取得する。取得失敗時は既定名で保存を続ける。 */
    private suspend fun detailIfNeeded(postId: PostId, requestType: RequestType): PostDetail? {
        if (requestType is RequestType.WholePost && requestType.post != null) return null
        postDetails[postId]?.let { return it }

        return runCatching { fanboxRepository.getPostDetail(postId) }
            .onFailure { Napier.w(it) { "Failed to get post detail for download directory" } }
            .getOrNull()
            ?.also { postDetails[postId] = it }
    }

    private fun postTitle(requestType: RequestType, detail: PostDetail?): String = when (requestType) {
        is RequestType.WholePost -> requestType.post?.title ?: detail?.title.orEmpty()
        is RequestType.Image, is RequestType.File -> detail?.title.orEmpty()
    }

    private suspend fun saveFileToSelectedLocation(
        name: String,
        tmpFile: File,
        parentFile: UniFile,
        mimeType: String?,
    ) = suspendCancellableCoroutine<Uri> { continuation ->
        val file = parentFile.createFile(name)

        context.contentResolver.openOutputStream(file.uri)!!.use {
            tmpFile.inputStream().use { input ->
                input.copyTo(it)
            }
        }

        MediaScannerConnection.scanFile(context, arrayOf(parentFile.filePath), arrayOf(mimeType)) { _, uri ->
            continuation.resume(uri)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun saveFileAfterSdkQ(
        fileName: String,
        tmpFile: File,
        mimeType: String?,
        requestType: RequestType,
        creatorDirName: String,
        postDirName: String?,
    ) = suspendCancellableCoroutine { continuation ->
        val uri = writeToMediaStore(
            fileName = fileName,
            tmpFile = tmpFile,
            mimeType = mimeType,
            requestType = requestType,
            creatorDirName = creatorDirName,
            postDirName = postDirName,
        )

        continuation.resume(uri)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeToMediaStore(
        fileName: String,
        tmpFile: File,
        mimeType: String?,
        requestType: RequestType,
        creatorDirName: String,
        postDirName: String?,
    ): Uri {
        val basePath = getOldParentFile(requestType, true)?.filePath
        val path = listOfNotNull(basePath, creatorDirName, postDirName).joinToString("/")
        val values = ContentValues()
        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        values.put(MediaStore.Images.Media.MIME_TYPE, mimeType)
        values.put(MediaStore.Images.Media.RELATIVE_PATH, path)
        values.put(MediaStore.Images.Media.IS_PENDING, 1)

        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val itemUri = resolver.insert(collection, values)

        checkNotNull(itemUri) { "Failed to create MediaStore item" }
        checkNotNull(resolver.openOutputStream(itemUri)) { "Failed to open MediaStore item" }.use { output ->
            tmpFile.inputStream().use { input ->
                input.copyTo(output)
            }
        }

        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        check(resolver.update(itemUri, values, null, null) > 0) { "Failed to publish MediaStore item" }

        return itemUri
    }
}

internal fun requireMediaStoreSupport(sdkInt: Int) {
    check(sdkInt >= Build.VERSION_CODES.Q) { "No download directory or MediaStore fallback available" }
}
