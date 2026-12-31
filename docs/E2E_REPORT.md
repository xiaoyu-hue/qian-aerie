# 模拟器自动验收报告（阶段 1–2）

## 最新运行：阶段 2

| 项 | 值 |
|---|---|
| 结论 | **通过**（`ok: true`，10 项断言全过） |
| 运行日期 | 2026-12-31 |
| 工作流 | `E2E Emulator`，run `52871373369`，提交 `682b2a8` |
| 环境 | Android Emulator API 35 x86_64（`sdk_gphone64_x86_64`，Android 15），GitHub Actions `ubuntu-latest` + KVM |
| 时长 | 7 分 47 秒 |

| 步骤 | 结果 |
|---|---|
| 两个实例注册成功 | 通过 |
| 5 表情带外确认一致 | 通过（`☕ ☕ 🌙 🪴 ☕`） |
| 24 词备份与复述校验通过 | 通过 |
| 双向密文消息送达 | 通过 |
| 2 分钟内撤回两端生效 | 通过（两端均替换为撤回提示） |
| 图片加密收发成功 | 通过（一次性文件密钥 + AES-GCM + HPKE 信封；服务端无 JPEG 魔数） |
| 相册网格与详情进出正常 | 通过（按月分组、点缩略图进详情、返回） |
| 服务端明文零命中 | 通过（SQLite 全表、blob 目录均无原文与 JPEG 明文） |
| 卸载重装后用 24 词恢复文字与图片历史 | 通过 |
| KeyStore 降级路径运行正常 | 通过（`identity.sealed` 存在） |

阶段 2 新增的后端 HTTP 层测试（13 项）与 Android 单元测试（7 项）均通过；Release 构建已核验不含 Debug 测试图片资源与测试入口文案。

## 阶段 1 基线运行

| 项 | 值 |
|---|---|
| 结论 | **通过**（`ok: true`，7 项断言全过） |
| 运行日期 | 2026-12-30 |
| 工作流 | `E2E Emulator`，run `52862792285`，提交 `8dc028a` |
| 时长 | 8 分 31 秒 |

7 项：双实例注册、5 表情确认、24 词备份复述、双向文字密文、服务端明文零命中、卸载重装恢复双边历史、KeyStore 降级路径。

阶段 1 实跑暴露并修复的问题：`Unable to create converter for class java.lang.String`（补 `converter-scalars`）、`Caller-provided IV not permitted`（KeyStore GCM 改用系统生成 IV）、先确认方卡在表情页（新增 `awaitPair` 轮询）、错误助记词无提示、CI 假通过（补脚本主入口）、输入法注册时序、配对发起方切换、表情 HTML 实体转义。

## 口径说明

本报告证明的是 **Android 框架内、模拟器环境下的全链路通过**，包含 Tink HPKE、Android KeyStore、本地密文存储、SSE、WorkManager、图片一次性文件密钥加密与端到端加密契约。它**不等于厂商真机实测**：国产 ROM 的后台保活、生物识别、厂商推送通道、锁屏送达率与深色/200% 字号实机观感仍须在阶段 3 用云真机或用户设备验证。

阶段 2 的图片验收使用 Debug 包内置测试图片入口（Release 不含），走真实的压缩、加密、上传、信封、解密与相册链路，目的是绕开 Android 15 对 `adb push` 共享存储的限制与系统选图器 UI 波动。

复现方式：向 `main` 推送提交或在 GitHub Actions 页面手动运行 `E2E Emulator`，详见 [AUTOMATED_E2E.md](AUTOMATED_E2E.md)。
