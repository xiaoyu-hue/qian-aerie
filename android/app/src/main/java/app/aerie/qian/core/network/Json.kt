// Copyright 2027 xiaoyu-hue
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

    /** 服务端统一错误为 {code,message}；兼容旧响应/框架默认的 {detail}，避免界面显示原始 JSON。 */
    fun errorMessage(text: String): String {
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return text
        val message = obj.optString("message", "")
        if (message.isNotEmpty()) return message
        val detail = obj.optString("detail", "")
        if (detail.isNotEmpty()) return detail
        return text
    }
}
