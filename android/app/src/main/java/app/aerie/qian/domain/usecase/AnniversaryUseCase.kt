// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.domain.usecase

import app.aerie.qian.core.storage.AnniversaryItem
import app.aerie.qian.core.storage.AnniversaryStore

/** 纪念日的读写用例：页面只依赖用例，不直接持有本地存储对象。 */
class AnniversaryUseCase(private val store: AnniversaryStore) {
    fun load(): List<AnniversaryItem> = store.load()

    fun add(name: String, year: Int, month: Int, day: Int): AnniversaryItem =
        store.add(name, year, month, day)

    fun remove(id: Long) = store.remove(id)
}
