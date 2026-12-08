package com.zeronmodz.githubtools.data

import com.goterl.lazysodium.LazySodiumAndroid
import com.goterl.lazysodium.SodiumAndroid
import com.goterl.lazysodium.utils.Key

/**
 * GitHub Actions secrets encryption (v1.6).
 *
 * GitHub never accepts a plain secret value: the value must be
 * encrypted with the repo's public key using a libsodium sealed
 * box, then Base64-encoded and sent as `encrypted_value` with the
 * key's `key_id`.
 *
 * LazySodium's default message encoder is Base64, so
 * cryptoBoxSealEasy returns exactly the Base64 string GitHub
 * wants — no extra encoding step.
 */
object SecretCrypto {
    private val sodium: LazySodiumAndroid by lazy { LazySodiumAndroid(SodiumAndroid()) }

    /** Sealed-box encrypt [value] with the repo's Base64 public key. */
    fun encrypt(publicKeyBase64: String, value: String): String {
        val publicKey = Key.fromBase64String(publicKeyBase64)
        return sodium.cryptoBoxSealEasy(value, publicKey)
    }
}
