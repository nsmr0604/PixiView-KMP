package me.matsumo.fanbox.core.repository.pop

import kotlinx.coroutines.runBlocking
import java.math.BigInteger
import java.nio.file.Files
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopPopKeyStoreTest {

    @Test
    fun createdKeyIsPersistedAndVerifiesSignature() = runBlocking {
        val directory = Files.createTempDirectory("pixiview-pop-key-test")
        val keyFile = directory.resolve("fanbox_pop_key.bin")

        try {
            val store = DesktopPopKeyStore(keyFile)
            assertNull(store.load())

            val created = store.create()
            val loaded = assertNotNull(store.load())

            assertEquals(created.publicKey.x.toList(), loaded.publicKey.x.toList())
            assertEquals(created.publicKey.y.toList(), loaded.publicKey.y.toList())

            val message = "FANBOX PoP".encodeToByteArray()
            verify(loaded.publicKey.x, loaded.publicKey.y, message, loaded.signDer(message))

            store.delete()
            assertNull(store.load())
        } finally {
            Files.deleteIfExists(directory)
        }
    }

    private fun verify(x: ByteArray, y: ByteArray, message: ByteArray, signature: ByteArray) {
        val parameters = AlgorithmParameters.getInstance("EC").apply {
            init(ECGenParameterSpec("secp256r1"))
        }
        val spec = parameters.getParameterSpec(ECParameterSpec::class.java)
        val point = ECPoint(BigInteger(1, x), BigInteger(1, y))
        val publicKey = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, spec))

        assertTrue(
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(publicKey)
                update(message)
                verify(signature)
            },
        )
    }
}
