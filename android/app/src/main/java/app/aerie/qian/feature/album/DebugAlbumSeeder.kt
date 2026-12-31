// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.album

import android.content.Context
import android.util.Log
import app.aerie.qian.AppContainer
import app.aerie.qian.core.crypto.HpkeCipher
import app.aerie.qian.core.crypto.IdentityKey
import app.aerie.qian.core.storage.StoredEnvelope
import org.json.JSONObject

/**
 * Debug 专用：向本地相册注入 2000 条测试照片，用于验收分页加载与滚动性能。
 * 信封使用负数 id，不抬高客户端的增量游标，不影响后续拉取；重复注入前会先清理旧种子。
 */
object DebugAlbumSeeder {
    const val SEED_COUNT = 2000
    private const val STEP_SECONDS = 4L * 3600L
    private const val MEDIA_PREFIX = "seed"

    fun seed(context: Context, container: AppContainer): Int {
        val started = System.currentTimeMillis()
        clear(container)
        val identity = container.vault.loadOrCreate()
        val image = context.assets.open("e2e_test.jpg").use { it.readBytes() }
        val nowSeconds = System.currentTimeMillis() / 1000
        val envelopes = ArrayList<StoredEnvelope>(SEED_COUNT)
        for (index in 0 until SEED_COUNT) {
            val mediaId = mediaIdOf(index)
            container.mediaStore.put(mediaId, image)
            val aad = HpkeCipher.aad(container.prefs.pairId, container.prefs.accountId, "media", mediaId)
            val plain = JSONObject().put("media_id", mediaId).toString().toByteArray(Charsets.UTF_8)
            val cipher = HpkeCipher.encrypt(plain, identity.publicKey, aad)
            envelopes.add(
                StoredEnvelope(
                    id = -(SEED_COUNT - index).toLong(),
                    clientMsgId = mediaId,
                    senderId = container.prefs.accountId,
                    kind = "media",
                    ciphertextB64 = "",
                    aad = aad,
                    createdAt = nowSeconds - index * STEP_SECONDS,
                    selfCiphertextB64 = IdentityKey.toBase64(cipher),
                )
            )
        }
        container.store.merge(envelopes)
        Log.i("AeriePerf", "album_seed count=$SEED_COUNT cost=${System.currentTimeMillis() - started}ms")
        return SEED_COUNT
    }

    fun clear(container: AppContainer) {
        container.store.retain { it.id >= 0 }
        for (index in 0 until SEED_COUNT) {
            container.mediaStore.delete(mediaIdOf(index))
        }
    }

    private fun mediaIdOf(index: Int): String = "$MEDIA_PREFIX%05d".format(index)
}
