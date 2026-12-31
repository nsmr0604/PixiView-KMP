package me.matsumo.fanbox.core.repository

import io.github.aakira.napier.Napier
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.matsumo.fanbox.core.datastore.SettingDataStore
import me.matsumo.fanbox.core.model.FanboxDownloadItems.Item
import me.matsumo.fanbox.core.model.FanboxDownloadItems.Item.Type
import me.matsumo.fanbox.core.model.FanboxDownloadItems.RequestType
import me.matsumo.fanbox.core.model.fanbox.PostDetail
import me.matsumo.fanbox.core.model.fanbox.PostId
import me.matsumo.fanbox.core.repository.download.DownloadDirectories as DownloadLayoutDirectories
import me.matsumo.fanbox.core.repository.download.ios.PhotosAlbumSaver
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIImage
import kotlin.uuid.Uuid

/**
 * 画像と添付をそれぞれの選択先に保存する。既定は写真ライブラリと Documents/FANBOX。
 * フォルダへの保存は単体を images または files、投稿一括を投稿者別に分類する。同名のファイルは保存済みとして扱い、上書きしない。
 */
internal class IosDownloadStorage(
    private val selection: DownloadDirectories? = null,
    private val documents: String = NSHomeDirectory() + "/Documents",
    private val temporaryDirectory: String? = null,
    private val savePhoto: suspend (String) -> Unit = ::savePhotoResource,
    private val userDataStore: SettingDataStore? = null,
    private val fanboxRepository: FanboxRepository? = null,
    private val albumSaver: PhotosAlbumSaver = PhotosAlbumSaver(),
) : DownloadStorage<String> {
    private val layoutDirectories = userDataStore?.let { DownloadLayoutDirectories(it) }
    private val postDetails = mutableMapOf<PostId, PostDetail>()

    override suspend fun getSaveDirectory(requestType: RequestType): String = when (requestType) {
        RequestType.Image -> selection?.images?.displayName?.first() ?: "Photos"
        else -> selection?.files?.displayName?.first() ?: "Documents/FANBOX"
    }

    override suspend fun receive(item: Item, transfer: ChunkTransfer): String {
        val name = item.downloadFileName(
            baseName = Uuid.random().toHexString(),
        )
        val directory = temporaryDirectory ?: DownloadTemporaryFiles.current()
        val path = "${directory.trimEnd('/')}/$name"

        writeDownload(path, transfer)

        return path
    }

    override suspend fun shouldAwaitForeground(item: Item): Boolean {
        // 設定を読み取れない場合は save で項目単位の失敗として扱う。
        val token = folderResult { selection?.directory(item.type)?.current() }.getOrElse { return false }
        val target = item.type.downloadTarget(
            hasSelection = token != null,
        )

        return target.needsPermissionPrompt(::isPhotoPermissionUndetermined) && !preparePhotoPermission()
    }

    override suspend fun save(
        item: Item,
        requestType: RequestType,
        data: String,
    ) {
        try {
            currentCoroutineContext().ensureActive()

            val directory = selection?.directory(item.type)
            val token = directory?.current()
            val target = item.type.downloadTarget(
                hasSelection = token != null,
            )

            when (target) {
                DownloadTarget.Photos -> {
                    val albumName = creatorAlbumName(item, requestType)

                    if (albumName != null) savePhotoToAlbum(data, albumName) else savePhoto(data)
                }

                DownloadTarget.Selected -> requireNotNull(directory).save(
                    token = requireNotNull(token),
                    source = data,
                    directory = requestType.directoryName(),
                    fileName = item.downloadFileName(item.name),
                )

                DownloadTarget.Default -> moveDownload(
                    path = data,
                    documents = documents,
                    directory = customDirectory(item, requestType),
                    fileName = item.downloadFileName(item.name),
                )
            }
        } finally {
            discard(data)
        }
    }

    override fun discard(data: String) = removeDownload(data)

    /** クリエイター別アルバムへ保存する場合のアルバム名。対象外または無効時は null。 */
    private suspend fun creatorAlbumName(item: Item, requestType: RequestType): String? {
        val directories = layoutDirectories ?: return null
        if (item.type != Type.Image) return null
        if (!directories.isUseCreatorAlbum()) return null

        return directories.creatorDirName(
            requestType = requestType,
            postDetail = detailFor(item.postId, requestType),
        )
    }

    /** ファイル保存先のディレクトリ。投稿IDディレクトリのオプションが有効なら投稿名の階層を足す。 */
    private suspend fun customDirectory(item: Item, requestType: RequestType): String {
        val directories = layoutDirectories ?: return requestType.directoryName()
        val detail = detailFor(item.postId, requestType)
        val baseDirectory = when (requestType) {
            is RequestType.WholePost -> directories.creatorDirName(requestType, detail)
            is RequestType.File, is RequestType.Image -> requestType.directoryName()
        }
        val postDirName = directories.postDirName(item.postId, postTitle(requestType, detail))

        return if (postDirName == null) baseDirectory else "$baseDirectory/$postDirName"
    }

    private suspend fun detailFor(postId: PostId, requestType: RequestType): PostDetail? {
        // 投稿一括なら Post の情報だけで名前とタイトルを解決できる。
        if (requestType is RequestType.WholePost && requestType.post != null) return null

        postDetails[postId]?.let { return it }

        val repository = fanboxRepository ?: return null

        return runCatching { repository.getPostDetail(postId) }
            .onFailure { Napier.w(it) { "Failed to get post detail for download directory" } }
            .getOrNull()
            ?.also { postDetails[postId] = it }
    }

    private fun postTitle(requestType: RequestType, detail: PostDetail?): String = when (requestType) {
        is RequestType.WholePost -> requestType.post?.title ?: detail?.title.orEmpty()
        is RequestType.File, is RequestType.Image -> detail?.title.orEmpty()
    }

    private fun savePhotoToAlbum(path: String, albumName: String) {
        val status = PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelAddOnly)

        check(status == PHAuthorizationStatusAuthorized) { "Photo library add access denied: $status" }

        val data = NSFileManager.defaultManager.contentsAtPath(path) ?: error("Missing temporary download")
        val image = UIImage.imageWithData(data) ?: error("Failed to decode temporary image")

        albumSaver.save(image, albumName)
    }
}
