// Copyright 2027 xiaoyu-hue and Aerie contributors
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

object Json {
    private val MediaType = "application/json; charset=utf-8".toMediaType()

    fun body(vararg pairs: Pair<String, Any?>): RequestBody {
        val obj = JSONObject()
        pairs.forEach { (key, value) -> obj.put(key, value) }
        return obj.toString().toRequestBody(MediaType)
    }

    fun objectOf(text: String): JSONObject = JSONObject(text)

    fun arrayOf(text: String): JSONArray = JSONArray(text)

    fun errorMessage(text: String): String =
        runCatching { JSONObject(text).optString("message", text) }.getOrDefault(text)
}
