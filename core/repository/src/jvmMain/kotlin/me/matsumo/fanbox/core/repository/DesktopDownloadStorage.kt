package me.matsumo.fanbox.core.repository

import io.github.aakira.napier.Napier
import me.matsumo.fanbox.core.datastore.SettingDataStore
import me.matsumo.fanbox.core.model.FanboxDownloadItems
import me.matsumo.fanbox.core.model.FanboxDownloadItems.Item
import me.matsumo.fanbox.core.model.FanboxDownloadItems.RequestType
import me.matsumo.fanbox.core.model.fanbox.PostDetail
import me.matsumo.fanbox.core.model.fanbox.PostId
import me.matsumo.fanbox.core.repository.download.DownloadDirectories
import me.matsumo.fanbox.core.repository.download.desktop.DesktopSaveDirectoryProvider
import me.matsumo.fanbox.core.repository.download.desktop.createDesktopSaveDirectoryProvider
import me.matsumo.fanbox.core.repository.download.toPlainText
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.time.Duration.Companion.milliseconds

/**
 * デスクトップ（Windows / macOS / Linux）向けのダウンロード保存実装。
 *
 * 受信したデータをメモリ上のバイト列で保持し、標準画像フォルダ配下の FANBOX ディレクトリへ
 * クリエイター・投稿の階層で書き込む。記事本文の保存もこのクラスで行う。
 */
internal class DesktopDownloadStorage(
    private val fanboxRepository: FanboxRepository,
    private val userDataStore: SettingDataStore,
    private val saveDirectoryProvider: DesktopSaveDirectoryProvider = createDesktopSaveDirectoryProvider(),
) : DownloadStorage<ByteArray> {
    private val directories = DownloadDirectories(userDataStore)
    private val postDetails = mutableMapOf<PostId, PostDetail>()

    override suspend fun receive(item: Item, transfer: ChunkTransfer): ByteArray {
        val chunks = mutableListOf<ByteArray>()

        transfer { chunk -> chunks += chunk }

        val bytes = ByteArray(chunks.sumOf { it.size })
        var offset = 0

        for (chunk in chunks) {
            chunk.copyInto(bytes, offset)
            offset += chunk.size
        }

        return bytes
    }

    override suspend fun save(
        item: Item,
        requestType: RequestType,
        data: ByteArray,
    ) {
        val detail = detailIfNeeded(item.postId, requestType)
        val creatorDirName = directories.creatorDirName(requestType, detail)
        val postDirName = directories.postDirName(item.postId, postTitle(requestType, detail))
        val parentDir = directoryOf(creatorDirName, postDirName)

        Files.createDirectories(parentDir)
        parentDir.resolve("${item.name}.${item.extension}").writeBytes(data)
    }

    override fun discard(data: ByteArray) = Unit

    override suspend fun getSaveDirectory(requestType: RequestType): String = downloadRoot().toString()

    override suspend fun completeRequest(request: FanboxDownloadItems) {
        if (!directories.isSavePostBody()) return

        val detail = loadDetail(request.postId)
        val text = detail?.body?.toPlainText() ?: return
        val creatorDirName = directories.creatorDirName(request.requestType, detail)
        val postDirName = directories.postDirName(
            postId = request.postId,
            title = postTitle(request.requestType, detail, request.title),
        )
        val fileName = if (postDirName != null) "本文.txt" else "${request.postId.value}.txt"

        try {
            val parentDir = directoryOf(creatorDirName, postDirName)

            Files.createDirectories(parentDir)
            parentDir.resolve(fileName).writeText(text)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (exception: Throwable) {
            Napier.w(exception) { "Failed to save post body" }
        }
    }

    /** ダウンロードの保存先。プラットフォーム標準の画像フォルダ配下の FANBOX ディレクトリを使う。 */
    private fun downloadRoot(): Path = saveDirectoryProvider.picturesDirectory().resolve("FANBOX")

    private fun directoryOf(creatorDirName: String, postDirName: String?): Path = postDirName
        ?.let { downloadRoot().resolve(creatorDirName).resolve(it) }
        ?: downloadRoot().resolve(creatorDirName)

    /** クリエイター名・投稿名を使う保存では投稿詳細を取得する。取得失敗時は既定名で保存を続ける。 */
    private suspend fun detailIfNeeded(postId: PostId, requestType: RequestType): PostDetail? {
        if (requestType is RequestType.WholePost && requestType.post != null) return null

        return loadDetail(postId)
    }

    private suspend fun loadDetail(postId: PostId): PostDetail? {
        postDetails[postId]?.let { return it }

        return runCatching { fanboxRepository.getPostDetail(postId) }
            .onFailure { Napier.w(it) { "Failed to get post detail for download directory" } }
            .getOrNull()
            ?.also { postDetails[postId] = it }
    }

    private fun postTitle(
        requestType: RequestType,
        detail: PostDetail?,
        fallbackTitle: String? = null,
    ): String = when (requestType) {
        is RequestType.WholePost -> requestType.post?.title ?: fallbackTitle ?: detail?.title.orEmpty()
        is RequestType.Image, is RequestType.File -> fallbackTitle ?: detail?.title.orEmpty()
    }
}

/** デスクトップでは実行権の制約がないため、キューの処理をそのまま続ける。 */
internal object DesktopDownloadExecution : DownloadExecution {
    override val requestInterval = 500.milliseconds

    override suspend fun begin(window: DownloadWindow): DownloadLease = DownloadLease { }
}
