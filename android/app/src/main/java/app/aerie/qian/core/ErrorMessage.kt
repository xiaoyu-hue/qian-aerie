// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core

import android.content.Context
import app.aerie.qian.R

/** 把异常转成给用户看的文案；异常没有 message 时回退到资源化提示，不再显示空白。 */
fun Throwable.displayMessage(context: Context): String =
    message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.error_generic)
