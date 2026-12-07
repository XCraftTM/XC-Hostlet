package dev.xcrafttm.hostlet.tunnel

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * This device's identity towards the gateway: an EC key in the Android Keystore (secure hardware
 * on real devices) with a Key Attestation certificate chain. The chain proves to the gateway that
 * the key lives in real hardware and was created by this app (package + signing certificate);
 * the key never leaves the device.
 */
object DeviceKey {
    private const val ALIAS = "hostlet-gateway-device"

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun ensure(): KeyStore {
        val ks = store()
        if (!ks.containsAlias(ALIAS)) {
            val challenge = ByteArray(32).also { SecureRandom().nextBytes(it) }
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                initialize(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setAttestationChallenge(challenge)
                        .build(),
                )
            }.generateKeyPair()
        }
        return ks
    }

    /** The public key (SubjectPublicKeyInfo, base64). */
    fun publicKey(): String = b64(ensure().getCertificate(ALIAS).publicKey.encoded)

    /** The attestation certificate chain, leaf first (base64 DER). */
    fun chain(): List<String> = ensure().getCertificateChain(ALIAS).orEmpty().map { b64(it.encoded) }

    /** ECDSA/SHA-256 signature (ASN.1, base64) over [message]. */
    fun sign(message: String): String {
        val key = ensure().getKey(ALIAS, null) as PrivateKey
        return b64(Signature.getInstance("SHA256withECDSA").apply { initSign(key); update(message.toByteArray()) }.sign())
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
