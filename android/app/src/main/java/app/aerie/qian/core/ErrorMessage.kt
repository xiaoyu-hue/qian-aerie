// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core

/** 把异常转成给用户看的文案；异常没有 message 时不再显示空白。 */
fun Throwable.displayMessage(): String = message?.takeIf { it.isNotBlank() } ?: "操作失败，请重试"
