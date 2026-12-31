package me.matsumo.fanbox.core.repository.pop

import io.github.aakira.napier.Napier
import me.matsumo.fankt.fanbox.pop.FanboxPopKey
import me.matsumo.fankt.fanbox.pop.FanboxPopKeyStore
import me.matsumo.fankt.fanbox.pop.FanboxPopPublicKey
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/**
 * FANBOX の PoP の鍵をデスクトップのユーザーディレクトリに保存する。
 *
 * Android Keystore や iOS Keychain に相当する保護はないため、秘密鍵は PKCS#8 のまま
 * `~/.pixiview/fanbox_pop_key.bin` に保存する。Unix では所有者だけが読める権限にする。
 */
internal class DesktopPopKeyStore(
    private val keyFile: Path = Path.of(System.getProperty("user.home"), ".pixiview", "fanbox_pop_key.bin"),
) : FanboxPopKeyStore {
    private val lock = Any()

    override suspend fun load(): FanboxPopKey? = synchronized(lock) {
        if (!Files.exists(keyFile)) return null

        val (privateBytes, publicBytes) = readKey()
        val privateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privateBytes))
        val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(publicBytes)) as ECPublicKey

        JvmPopKey(
            privateKey = privateKey,
            publicKey = publicKey,
        )
    }

    override suspend fun create(): FanboxPopKey = synchronized(lock) {
        // 壊れたファイルを消せなくても、読み込みで失敗するだけなので鍵の生成は続ける。
        runCatching { deleteLocked() }.onFailure { failure ->
            Napier.w(failure) { "Failed to delete the FANBOX PoP key before creating one." }
        }

        val generator = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }
        val keyPair = generator.generateKeyPair()

        writeKey(
            privateKey = keyPair.private.encoded,
            publicKey = keyPair.public.encoded,
        )

        JvmPopKey(
            privateKey = keyPair.private,
            publicKey = keyPair.public as ECPublicKey,
        )
    }

    override suspend fun delete() {
        synchronized(lock) { deleteLocked() }
    }

    private fun deleteLocked() {
        Files.deleteIfExists(keyFile)
    }

    private fun writeKey(privateKey: ByteArray, publicKey: ByteArray) {
        keyFile.parent?.let(Files::createDirectories)

        val buffer = ByteBuffer.allocate(Int.SIZE_BYTES * 2 + privateKey.size + publicKey.size)
        buffer.putInt(privateKey.size)
        buffer.put(privateKey)
        buffer.putInt(publicKey.size)
        buffer.put(publicKey)
        Files.write(keyFile, buffer.array())

        // POSIX 以外の環境ではこの呼び出しが失敗するため、権限制限は最善努力にとどめる。
        runCatching {
            Files.setPosixFilePermissions(keyFile, PosixFilePermissions.fromString("rw-------"))
        }
    }

    private fun readKey(): Pair<ByteArray, ByteArray> {
        val buffer = ByteBuffer.wrap(Files.readAllBytes(keyFile))

        val privateLength = buffer.int
        check(privateLength in 0..buffer.remaining()) { "Corrupt FANBOX PoP key file" }
        val privateKey = ByteArray(privateLength).also(buffer::get)

        val publicLength = buffer.int
        check(publicLength in 0..buffer.remaining()) { "Corrupt FANBOX PoP key file" }
        val publicKey = ByteArray(publicLength).also(buffer::get)

        return privateKey to publicKey
    }
}

private class JvmPopKey(
    private val privateKey: PrivateKey,
    publicKey: ECPublicKey,
) : FanboxPopKey {

    override val publicKey = FanboxPopPublicKey(
        x = publicKey.w.affineX.toFixedBytes(),
        y = publicKey.w.affineY.toFixedBytes(),
    )

    override suspend fun signDer(message: ByteArray): ByteArray {
        val signature = Signature.getInstance("SHA256withECDSA")

        signature.initSign(privateKey)
        signature.update(message)

        return signature.sign()
    }
}

// BigInteger は符号のための 0 を先頭に付け、上位の 0 を省くため、32 バイトに揃える。
private fun BigInteger.toFixedBytes(): ByteArray {
    val bytes = toByteArray().takeLast(32).toByteArray()

    return ByteArray(32 - bytes.size) + bytes
}
