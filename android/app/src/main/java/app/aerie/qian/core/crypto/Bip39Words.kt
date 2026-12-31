// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.crypto

import android.content.Context

object Bip39Words {
    private var loaded: List<String> = emptyList()

    val words: List<String>
        get() = loaded

    fun load(context: Context) {
        loaded = context.assets.open("bip39_english.txt").bufferedReader().useLines { lines ->
            lines.map { it.trim() }.filter { it.isNotEmpty() }.toList()
        }
        require(loaded.size == 2048) { "BIP39 词表损坏：${loaded.size} 词" }
    }

    fun loadForTest(lines: List<String>) {
        loaded = lines
    }
}
