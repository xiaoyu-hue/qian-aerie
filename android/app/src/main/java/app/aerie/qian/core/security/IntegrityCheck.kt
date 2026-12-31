// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import app.aerie.qian.BuildConfig
import java.security.MessageDigest

/**
 * 防篡改完整性自检：启动时比对当前安装包的签名证书 SHA-256 与内嵌指纹，
 * 不一致（被重打包后重签）即拒绝进入主界面。校验发生在本机，可被
 * 高投入攻击者移除，定位是提高门槛而非绝对防线（见安全文档）。
 */
object IntegrityCheck {
    /** 正式签名证书 SHA-256 指纹（小写十六进制，见 docs/RELEASE_SIGNING.md）。 */
    const val RELEASE_CERT_SHA256 =
        "9003a3292b1690ac00a76537502594fba450f70837729a7db7c95e2255e2b2f8"

    /** 统一指纹格式：去掉冒号与空格并转小写。 */
    fun normalize(fingerprint: String): String =
        fingerprint.replace(":", "").replace(" ", "").lowercase()

    /** 纯函数：当前指纹与任一受信指纹一致才通过；未知指纹一律拒绝。 */
    fun isTrusted(current: String?, trusted: Set<String>): Boolean =
        current != null && trusted.any { normalize(it) == normalize(current) }

    /**
     * 完整性校验入口。Debug 构建因签名随开发机而异，跳过校验；
     * Release 构建失败即拒绝启动（fail-closed）。
     */
    fun verify(context: Context): Boolean {
        if (BuildConfig.DEBUG) return true
        val current = currentCertificateSha256(context) ?: return false
        return isTrusted(current, setOf(RELEASE_CERT_SHA256))
    }

    /** 当前安装包签名证书的 SHA-256（小写十六进制）；无法取得时返回 null。 */
    fun currentCertificateSha256(context: Context): String? {
        val pm = context.packageManager
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
        } ?: return null
        val cert = signatures.firstOrNull() ?: return null
        return MessageDigest.getInstance("SHA-256")
            .digest(cert.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
