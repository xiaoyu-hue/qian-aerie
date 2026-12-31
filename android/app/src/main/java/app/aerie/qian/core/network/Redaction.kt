// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.network

/** 将 JSON 文本中的口令与令牌值替换为 ***，用于 Debug 抓包落盘前的脱敏。 */
fun redactSensitive(text: String): String {
    if (text.isEmpty()) return text
    var result = text
    result = Regex("\"password\"\\s*:\\s*\"(?:[^\"\\\\]|\\\\.)*\"")
        .replace(result, "\"password\":\"***\"")
    result = Regex("\"token\"\\s*:\\s*\"(?:[^\"\\\\]|\\\\.)*\"")
        .replace(result, "\"token\":\"***\"")
    result = Regex("\"refresh_token\"\\s*:\\s*\"(?:[^\"\\\\]|\\\\.)*\"")
        .replace(result, "\"refresh_token\":\"***\"")
    return result
}
