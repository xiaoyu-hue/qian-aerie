# 阶段 1 模拟器自动验收报告

| 项 | 值 |
|---|---|
| 结论 | **通过**（`ok: true`） |
| 运行日期 | 2026-12-30 |
| 工作流 | `E2E Emulator`，run `52862792285`，提交 `8dc028a` |
| 环境 | Android Emulator API 35 x86_64（`sdk_gphone64_x86_64`，Android 15），GitHub Actions `ubuntu-latest` + KVM |
| 时长 | 8 分 31 秒 |
| 报告来源 | 工作流日志中的 `e2e_report.json`（`scripts/e2e/run_e2e.py` 生成） |

## 验收结果

| 步骤 | 结果 |
|---|---|
| 两个实例注册成功 | 通过 |
| 5 表情带外确认一致 | 通过（`✨ 🌙 ☕ ✨ ✨`） |
| 24 词备份与复述校验通过 | 通过 |
| 双向密文消息送达 | 通过（A 发「今晚吃面」，B 发「我也吃面」） |
| 服务端明文零命中 | 通过（SQLite 全表与 blob 目录均无两句原文） |
| 卸载重装后用 24 词恢复双边历史 | 通过（错误助记词先被拒，再输正确 24 词还原双方消息） |
| KeyStore 降级路径运行正常 | 通过（`identity.sealed` 存在，加解密全链路通过） |

## 本轮自动验收发现并修复的问题

模拟器实跑暴露了 5 个单元测试与构建无法发现的问题，均已修复并重新跑通：

| 问题 | 性质 | 修复 |
|---|---|---|
| `Unable to create converter for class java.lang.String` | 应用 | 添加 `converter-scalars:3.0.0` 并在 `AerieClient` 注册 `ScalarsConverterFactory` |
| `Caller-provided IV not permitted` | 应用 | AndroidKeyStore 的 GCM 密钥禁止调用方传入 IV，`KeyStoreVault.seal` 改为系统生成后读取 `cipher.iv` |
| 先点「确认配对」的一方卡在表情页 | 应用 | `PairUseCase.confirm` 对 `waiting_peer` 不再抛异常，改为 `awaitPair` 轮询 `/v1/pair/state` 直到配对生效 |
| 输错恢复密钥可能无可读提示 | 应用 | `RecoveryUseCase.restore` 统一抛出「恢复密钥与云端身份不匹配，请核对 24 个词」 |
| CI 假通过、输入法注册时序、配对发起方切换、表情 HTML 实体转义 | 流水线/脚本 | 补脚本主入口、等待输入法服务注册、修正 A/B 切换顺序、`html.unescape` 解码页面文本 |

## 口径说明

本报告证明的是 **Android 框架内、模拟器环境下的全链路通过**，包含 Tink HPKE、Android KeyStore、Room 之前的本地密文存储、SSE、WorkManager 与端到端加密契约。它**不等于厂商真机实测**：国产 ROM 的后台保活、生物识别、厂商推送通道与锁屏送达率仍须在阶段 3 用云真机或用户设备验证。

复现方式：向 `main` 推送提交或在 GitHub Actions 页面手动运行 `E2E Emulator`，详见 [AUTOMATED_E2E.md](AUTOMATED_E2E.md)。
