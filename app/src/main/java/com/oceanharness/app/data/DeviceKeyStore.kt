package com.oceanharness.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * 设备签名密钥：AndroidKeyStore 中的 EC P-256 密钥对，alias 固定。
 * 入网时用服务端 challenge 作为 attestation challenge 生成，私钥不可导出。
 */
class DeviceKeyStore {

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    }

    /** 最近一次生成是否成功带上了 attestation challenge（false 表示已回退为未验证密钥）。 */
    @Volatile
    var lastAttestationRequested: Boolean = false
        private set

    /**
     * 删除旧 alias 后用 challenge 生成新密钥；若机型不支持 attestation challenge 则回退
     * 到不设 challenge 重新生成，并返回 false 标记未验证（仍附带自签证书链）。
     */
    @Synchronized
    fun generateWithChallenge(nonce: ByteArray): Boolean {
        deleteKey()
        return try {
            generate(nonce)
            lastAttestationRequested = true
            true
        } catch (e: Exception) {
            deleteKey()
            generate(null)
            lastAttestationRequested = false
            false
        }
    }

    /** 不携带 attestation challenge 生成（仅用于不支持硬件证明的机型回退）。 */
    @Synchronized
    fun generateWithoutChallenge(): Boolean {
        deleteKey()
        generate(null)
        lastAttestationRequested = false
        return false
    }

    private fun generate(challenge: ByteArray?) {
        val builder = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
        if (challenge != null) {
            builder.setAttestationChallenge(challenge)
        }
        val generator = KeyPairGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_EC,
            ANDROID_KEYSTORE,
        )
        generator.initialize(builder.build())
        generator.generateKeyPair()
    }

    @Synchronized
    fun exists(): Boolean = runCatching {
        keyStore.containsAlias(ALIAS) && keyStore.getCertificate(ALIAS) != null
    }.getOrDefault(false)

    @Synchronized
    fun deleteKey() {
        runCatching {
            if (keyStore.containsAlias(ALIAS)) keyStore.deleteEntry(ALIAS)
        }
    }

    /** SHA256withECDSA，输出 ASN.1 DER 签名。 */
    @Synchronized
    fun sign(data: ByteArray): ByteArray {
        val privateKey = (keyStore.getKey(ALIAS, null) as? PrivateKey)
            ?: throw IllegalStateException("设备签名密钥不存在")
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(privateKey)
        signer.update(data)
        return signer.sign()
    }

    /** X.509 SubjectPublicKeyInfo DER 的 Base64（NO_WRAP）。 */
    @Synchronized
    fun publicKeyB64(): String {
        val cert = keyStore.getCertificate(ALIAS)
            ?: throw IllegalStateException("设备签名公钥不存在")
        return Base64.encodeToString(cert.publicKey.encoded, Base64.NO_WRAP)
    }

    /** 公钥指纹：sha256(SPKI DER) 小写 hex。 */
    @Synchronized
    fun publicKeyFingerprintHex(): String {
        val cert = keyStore.getCertificate(ALIAS)
            ?: throw IllegalStateException("设备签名公钥不存在")
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.publicKey.encoded)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** 证书链 Base64（leaf → root）。 */
    @Synchronized
    fun certChainB64(): List<String> {
        val chain = keyStore.getCertificateChain(ALIAS)?.toList().orEmpty()
        if (chain.isNotEmpty()) {
            return chain.map { Base64.encodeToString(it.encoded, Base64.NO_WRAP) }
        }
        val single = keyStore.getCertificate(ALIAS) ?: return emptyList()
        return listOf(Base64.encodeToString(single.encoded, Base64.NO_WRAP))
    }

    companion object {
        const val ALIAS = "oh_device_signing_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
