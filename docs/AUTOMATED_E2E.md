# 阶段 1 自动化模拟器验收

| 项 | 值 |
|---|---|
| 工作流 | `.github/workflows/e2e.yml`（名称 `E2E Emulator`） |
| 触发 | 推送到 `main`、Pull Request、GitHub 页面手动运行（Run workflow） |
| 运行环境 | GitHub Actions `ubuntu-latest`（2 vCPU / 8 GB，KVM 硬件加速）+ Android Emulator API 35 x86_64 |
| 报告 | 工作流运行页的 `e2e-report` 附件，含 `e2e_report.json`、后端日志、Appium 日志 |

## 1. 为什么不需要物理手机

流水线在同一台模拟器里安装两个不同包名的 Debug APK，依靠 Android 应用沙箱隔离数据，等效于两台设备：

| 包名 | 桌面名称 | 构建参数 |
|---|---|---|
| `app.aerie.qian` | 栖安 | `./gradlew assembleDebug` |
| `app.aerie.qian.b` | 栖安 B | `./gradlew assembleDebug -PaerieTestInstance=b` |

Appium 以**单个会话**（UiAutomator2）通过 `activate_app` 在两个包名之间切换，避免同设备多会话争抢 UiAutomator2 端口；中文输入通过 ADBKeyBoard 的 `ADB_INPUT_B64` 广播完成。

## 2. 本地 HTTPS 闭环

客户端强制 `https://` 并校验证书，因此流水线在 runner 本机启动后端，不依赖公网域名：

1. `scripts/e2e/generate_certs.py` 调用 openssl 临时生成 CA 与服务器证书，SAN 包含 `127.0.0.1` 与 `10.0.2.2`（模拟器访问宿主机的固定地址）；
2. CA 证书被写入 `android/app/src/debug/res/raw/debug_cas.pem`，然后才构建 Debug APK；服务器私钥仅存在于本次 runner 的临时目录，任务结束即销毁，**不写入仓库**；
3. `src/debug/res/xml/network_security_config.xml` 通过 `<debug-overrides>` 让 Debug 包额外信任该 CA；Release 构建不含这个文件与属性，仍只信任系统 CA；
4. 仓库里提交的 `debug_cas.pem` 是已销毁私钥的占位公开证书，只用于让普通 Debug 构建能解析资源，不对应任何可用私钥。

## 3. 自动执行的验收项

| 步骤 | 断言 |
|---|---|
| 双实例注册 | 两个邮箱各自注册成功 |
| 配对与 5 表情 | A 生成 6 位码、B 加入，两端表情字符串完全一致 |
| 双方确认与备份 | 复述第 3、9、17 词，24 词封装副本上传成功 |
| 双向密文消息 | A 发「今晚吃面」、B 发「我也吃面」，均在 30 秒内送达 |
| 2 分钟撤回 | A 发「这条稍后撤回」、长按撤回，两端均显示撤回提示 |
| 图片加密收发 | Debug 内置测试图经压缩与一次性文件密钥加密上传，B 端解密显示图片气泡 |
| 相册进出 | B 进入「时刻」Tab，点缩略图进详情、返回网格（共享元素转场） |
| 空态 | 配对完成后聊天显示「还没有消息」、相册显示「还没有共同照片」与「拍第一张」 |
| 乐观更新计时 | 断网下发送文字，logcat 打点 `optimistic_insert` ≤ 100 ms |
| 离线队列 | 断网连发 10 条文字与 1 张图，恢复网络后按序送达；服务端信封与密文文件均无重复 |
| 失败与重试 | 服务端下线时气泡出现红色「发送失败，点击重试」，重启服务端后点气泡重试成功 |
| 已读回执开关 | 关闭开关后新消息阅读不产生新的 `kind=read` 信封（数据库计数对比） |
| 收藏/隐藏/导出 | 收藏后按「收藏」筛选可见；隐藏单张从网格移除且其余不受影响；导出写入系统相册 |
| 深色与大字 | 深色模式 + 200% 字号下消息与相册可操作，截图归档到 `e2e-report` 供人工复核截断 |
| 服务端明文检索 | 全库所有表与 blob 文件均搜不到断言清单内原文与 JPEG 魔数 `\xff\xd8\xff` |
| 服务端日志零明文 | 服务端日志中检索全部测试文本与 JPEG 特征均无命中 |
| 换机恢复 | 卸载 A、重装、登录、先输错误助记词被拒、再输正确 24 词还原全部双边文字与图片历史 |
| KeyStore 路径 | `identity.sealed` 存在且加解密全链路通过（ADR-009 降级路径） |
| 应用层抓包 | Debug OkHttp 拦截器记录实际收发报文；全部 URL 为 `https://`，请求与响应中检索不到测试文本与 JPEG 特征（SSE 只记请求） |
| 拍照入口 | 直接操作系统相机：打开相机、点击快门、返回后相册新增一张；镜像无可用相机时记录 `skipped` 与原因，不判失败 |
| 相册 2000 张 | Debug 设置页入口注入 2000 条测试照片：分页计数持续增长（60→300）、滚动有渲染帧并记录 gfxinfo、进详情返回后 `first_visible` 不变 |

阶段 2 的图片验收使用 Debug 包内置入口 `src/debug/assets/e2e_test.jpg` 与「测试图片」按钮，走真实压缩、加密、上传与相册链路；Android 15 模拟器禁止 `adb push` 到共享存储，且 Release 包不含该资源与按钮。

## 4. 已通过的运行记录

- 2026-12-31，run `52994943825`（提交 `cc5832b`），Android 15 模拟器，14 分 30 秒，24 项断言全部通过，`ok: true`（签名配置 + 返回原位 + 2000 张分页 + 拍照入口 + 应用层抓包）；
- 2026-12-31，run `52970043406`（提交 `72b59f1`），Android 15 模拟器，10 分 42 秒，21 项断言全部通过，`ok: true`（阶段 2 收尾 + 验收缺口补齐）；
- 2026-12-31，run `52956081659`（提交 `3cfe9d8`），Android 15 模拟器，12 分 40 秒，20 项断言全部通过，`ok: true`（阶段 2 收尾）；
- 2026-12-31，run `52871373369`（提交 `682b2a8`），Android 15 模拟器，7 分 47 秒，10 项断言全部通过，`ok: true`（阶段 2）；
- 2026-12-30，run `52862792285`（提交 `8dc028a`），Android 15 模拟器，8 分 31 秒，7 项断言全部通过，`ok: true`（阶段 1）。

详细结果与修复清单见 [E2E_REPORT.md](E2E_REPORT.md)。

## 5. 边界与局限

- 模拟器验证的是 Android 框架内的 KeyStore 调用与协议、UI 全链路，**不等于厂商真机实测**；国产 ROM 的后台保活、生物识别与推送到达率要等阶段 3 另测；
- 免费个人账户私有仓库含 GitHub Actions **2000 分钟/月**，本工作流单次约 10–15 分钟；
- 与 [STAGE1_MANUAL_ACCEPTANCE.md](STAGE1_MANUAL_ACCEPTANCE.md) 的关系：本流水线替代人工跑完相同三项；只有需要核对特定厂商机型时才需要人工或云真机。
