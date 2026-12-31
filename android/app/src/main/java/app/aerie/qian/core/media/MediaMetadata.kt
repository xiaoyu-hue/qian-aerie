// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.media

import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.crypto.IdentityKeyPair
import org.json.JSONObject

object MediaMetadata {
    fun decrypt(cipherB64: String, aad: String, identity: IdentityKeyPair): String? = runCatching {
        String(
            HpkeCipher.decrypt(
                IdentityKey.fromBase64(cipherB64),
                identity.privateKey,
                identity.publicKey,
                aad,
            ),
            Charsets.UTF_8,
        )
    }.getOrNull()

    fun mediaIdOf(json: String): String? =
        runCatching { JSONObject(json).getString("media_id") }.getOrNull()
}
