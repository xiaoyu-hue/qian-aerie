# 栖安 · Aerie 测试与验收清单

| 项 | 值 |
|---|---|
| 文档版本 | 2.2 |
| 日期 | 2027-01-02 |
| 用途 | 版本发布前逐项核对与手工验收指引 |
| 记号 | `[ ]` 未验 / `[x]` 通过（1.5.0 已复核或由可复现的自动化检查覆盖） |

本清单不写「体验良好」这类主观结论。每条都给执行方式与可判定的通过条件。

> 说明：模拟器端到端验收（E2E）已按维护者决定停止维护并从仓库移除，其 v1.0.0 历史结果仅作参考，集中记录在[附录 A](#附录-a历史模拟器端到端验收记录已移除)。1.4.x 未重跑真机流程，相关条目保持 `[ ]`，发布前需按本清单手工复核；自动化回归在 1.5.0 已全部重跑。

**1.5.0 自动化实跑结果（2027-01-02，本机）**

| 检查 | 命令 | 结果 |
|---|---|---|
| 护栏 | `python3 scripts/check_guardrails.py` | 通过 |
| 后端单元测试 | `PYTHONPATH=server python3 -m unittest discover -s server/tests` | 93 项全部通过（覆盖率 91%，CI 门槛 ≥ 85%） |
| Android 单元测试（含 JVM 界面测试） | `cd android && ./gradlew testDebugUnitTest` | 150 项全部通过（其中 11 项 Robolectric Compose 界面测试 + 11 项 Roborazzi 视觉基线） |
| Android Lint | `cd android && ./gradlew lintDebug` | 0 error，4 warning（OldTargetApi / ObsoleteSdkInt / DataExtractionRules / AndroidGradlePluginVersion，均为工具链版本提示） |
| Docker 冒烟 | `.github/workflows/ci.yml` 的 `docker` 作业（Compose 校验 + 镜像构建 + 健康检查） | CI 执行；本机未复跑 |

---

## 0. 分层测试体系

四层纵深测试，每层有明确职责与执行时机；层与层互补，不互相替代。

| 层 | 对象 | 职责 | 命令 | 时机 |
|---|---|---|---|---|
| L1 单元 | 单个类/函数（含持久化层、事件总线、密码原语、加密原语） | 边界、畸形输入、异常路径、并发竞态 | `unittest discover` / `testDebugUnitTest` | 每次提交（CI） |
| L2 集成 | API 合约与业务规则（路由→服务→SQLite 全链路） | 请求校验、状态机、越权、限流、错误码 | `test_stage1_e2e`、`test_contract` 等 | 每次提交（CI） |
| L3 验收 | 部署形态（Docker 生产路径）+ 真机手工验收 | 配置正确性、代理链、真实加密互发 | `docker compose up` + 本清单第 7/9 节 | 发版前 |
| L4 攻击 | 被测系统的对抗面（授权红队） | 绕过、注入、竞态利用、密文/协议滥用 | 攻击记录见附录 B（脚本为一次性执行，不随仓库分发） | 大版本发版前 |

**准出规则**：L1/L2 不过不进 L3；L3 手工清单未全 `[x]` 不打 tag；L4 发现 P1/P2 修复后必须先跑 L1–L3 回归再发版。

**2027-01-01 自动化实跑结果（1.2.0，本机）**

| 检查 | 结果 |
|---|---|
| 护栏 `python3 scripts/check_guardrails.py` | 通过 |
| 后端单元测试 93 项（1.4.0 时 91 项；1.4.1 新增 2 项：`test_presence` 伪造上下文 AAD 拒绝、`test_rate_limit_account` 刷新/重登不重置按账号限流；覆盖率 91%） | 全部通过 |
| Android 单元测试 150 项（1.4.1 时 142 项；1.5.0 新增 `BackupFormatTest` 流式读取 2 项、`ImportUseCaseTest` 3 项、`CrashLogTest` 3 项） | 全部通过 |
| 后端覆盖率 | 约 90%（`coverage report --fail-under=85`） |

---

## 1. 阶段 0：地基验收

- [x] `./gradlew assembleDebug` 编译通过，产物为 `android/app/build/outputs/apk/debug/app-debug.apk`（1.4.0 已编译通过；真机打开未复验）
- [x] `gradle/libs.versions.toml` 存在全部依赖版本，构建脚本只引用 `libs.*`
- [x] `server/requirements.lock` 存在，Docker 镜像按锁文件安装；基础镜像固定到多架构索引 digest
- [x] 不设置 `AERIE_ADMIN_PASSWORD` 也能启动（`test_health.test_settings_load_without_admin_password`；已移除管理后台与必填管理口令）
- [x] `/v1/health` 返回 `{"ok":true}`，`/admin/health` 返回 404（`test_health.test_health_endpoints`）
- [x] 单服务 Compose 配置：仅 `aerie-api` 一个容器，端口绑定 `127.0.0.1:8000`，容器以 uid 1000 运行，并配置只读根文件系统、丢弃 capability、`no-new-privileges`、内存/CPU/PID 上限与日志轮转（`server/docker-compose.yml`、`server/Dockerfile`；`docker compose up` 本机未重跑，CI 的 `docker` 作业做构建与健康检查冒烟）
- [x] `.gitignore` 覆盖 `.env`、`*.jks`、`keystore.pass`、`data/`、`build/`、`.gradle/`
- [x] 护栏可拦下超 300 行的测试文件，并覆盖 Python/Kotlin 文件体量、SPDX 头、禁用命名、明文凭证与固定域名（`scripts/check_guardrails.py`）
- [ ] 正式签名 keystore 已生成并离线备份两份，口令不在仓库中（仓库的 release 签名配置已就绪；keystore 本体需按 [RELEASE_SIGNING.md](RELEASE_SIGNING.md) 在本机生成并离线备份两份）

## 2. 单元测试（阶段 1）

- [x] HPKE 封装与解封往返成功，明文逐字节一致（`CryptoTest.hpke_roundtrip_and_aad_binding`）
- [x] 篡改 `ciphertext` 任一字节 → AEAD 校验失败（同上，篡改末字节）
- [x] 篡改封装区任一字节 → 解密失败（HPKE 无独立 nonce 字段，`same_plaintext_encrypts_differently_and_nonce_region_tamper_fails`）
- [x] 篡改 AAD 的 `pair_id / sender_id / kind / client_msg_id` 任一字段 → 解密失败（`every_aad_field_is_bound`）
- [x] 同一明文连续加密两次得到不同密文（`same_plaintext_encrypts_differently_and_nonce_region_tamper_fails`）
- [x] 错误私钥解封失败且不回显明文片段（`wrong_private_key_failure_does_not_echo_plaintext`）
- [x] 6 表情派生对称；公钥被替换时结果不同（`pairing_verifier_is_symmetric_and_detects_key_substitution`）
- [x] 24 词助记词生成与恢复往返；错一个词解封失败（`recovery_phrase_and_private_key_wrap`）
- [x] 密文信封带 `schema_version`，未知版本被拒（`envelope_service.submit`；`test_unknown_schema_version_rejected_and_response_fields_bounded`）
- [x] 恢复助记词先校验公钥再写盘：公钥不匹配/格式损坏时不写入（`RecoveryPublicTest`）
- [x] 已读回执按上界标记、撤回清空正文、对方消息不标已读（`ReceiptTest`，含自己的回执不标记、回执只命中我方键、撤回只命中发送方、同 `client_msg_id` 不同发送者键不同）
- [x] 解密明文缓存按 `aad|sha256(ciphertext)` 为键的线程安全 LRU，超条目/字符上限淘汰，`clear()` 清空（`PlainCacheTest`）
- [x] 小组件信封元数据解析：`serializeEnvelope`→`parseEnvelope` 往返、snake_case 解析与秒→毫秒换算、驱动对方状态摘要、畸形 JSON 返回空列表（`WidgetEnvelopeMetaTest`）
- [x] 错误响应解析优先 `message`，缺失时兼容 `detail`（`JsonErrorTest`）
- [x] 媒体 id 路径校验：非法 id（`../`、空、超长、非法字符）被拒（`MediaIdValidationTest`）
- [x] PoW 求解器与 Python `altcha` 逐字节对拍（`PowSolverTest`）
- [x] 纪念日按年循环、2 月 29 日平年回落、最近 3 个排序（`AnniversaryLogicTest`）
- [x] 抓包脱敏去掉 `password / token / refresh_token`（`RedactionTest`）
- [x] 发件箱永久失败判定与退避上限（`OutboxPolicyTest`）
- [x] KeyStore 路径采用 AES-GCM 封装降级为 `identity.sealed`（ADR-009；真实 KeyStore 行为需真机复核，未纳入 JVM 单测）
- [x] SQLite 迁移与存储：旧 JSON 信封/发件箱/相册标记一次性迁入 `aerie.db` 并改名 `.migrated`；损坏 JSON 隔离为 `.bad` 不阻塞启动；信封合并/保留/游标/清空、发件箱顺序与重试重置、收藏与隐藏切换、旧发件箱密钥封装回落（`SqliteStorageTest` 7 项）
- [x] 加密备份格式：写入后读回校验通过；错误助记词、尾部篡改、错误魔数与照片数不符均失败，非法助记词被拒；流式读取条目按顺序消费、未读完即读取下一项或 GCM 标记被篡改均失败（`BackupFormatTest` 7 项）
- [x] 应用锁：PIN 仅接受 4–6 位数字且密封落盘（不存明文）；错误 PIN 计数递增、5 次后进入 30 秒冷却且冷却期内正确 PIN 也拒绝；正确 PIN 解锁清计数；`unlock` 清计数并解除锁定；后台仅在启用时锁定；关闭应用锁清除 PIN 与锁定状态（`AppLockTest` 7 项）
- [x] 解锁页界面：显示标题与 PIN 输入行；正确 PIN 解锁；错误 PIN 显示「PIN 不正确」且不解锁；连续失败显示冷却提示且不可重试（`LockScreenUiTest` 4 项；生物识别路径需真机复核）
- [x] 视觉基线：11 张 Roborazzi 基线（登录页亮/暗/200% 字号、聊天气泡、输入行、纪念日、数据分组、解锁页、位置共享分组、位置详情）录制与校验通过；设置页新增安全分组后基线已重录
- [x] 位置共享：位置信封装解码与 AAD 绑定、500 米粗化与常用地点命中、免打扰跨午夜、瓦片模板校验、精确授权、加密构造不泄明文（`LocationCodecTest` 7 项、`LocationUseCaseTest` 5 项）
- [x] 相册有定位筛选与 SQLite 升级：加密 media 信封 `has_location` 标记驱动筛选；`aerie.db` 由 1 升 2 增加 `has_location` 列并往返读写（`AlbumLocationFilterTest`、`SqliteStorageTest`）
- [x] 服务端位置状态通道：`PUT/GET /v1/presence` 覆盖式写入仅留最新一条、不进 `envelopes`、SSE 推 `new_presence` 不含密文、解除配对与彻底清除删除状态（`test_presence.py` 4 项）

## 3. 后端 API 契约测试（阶段 1–2）

- [x] 注册：密码 < 8 位被拒；重复邮箱被拒；数据库存 PBKDF2 哈希而非明文（`test_contract.test_auth_flow`）
- [x] 登录：错密码 401；成功返回会话令牌；服务端只存令牌哈希；每个账号最多 2 个会话（`test_auth_flow`）
- [x] 配对码：15 分钟过期；连续 5 次错误按请求账号计数并锁定该账号 15 分钟（429 `too_many_attempts`），受害者的待用码仍可被第三位账号加入；只有双方 `confirmed=true` 才写入 `pairs`（`test_pair_rules`）
- [x] 同一账号不能同时加入两个配对码（`test_account_cannot_join_two_codes`）；已配对账号不能加入新配对（`test_paired_account_cannot_enter_another_pair`）
- [x] 待确认方不能新建配对码（`test_waiting_applicant_cannot_create_new_code`）
- [x] 配对建立后重复确认幂等返回 active 与 `pair_id`（`test_confirm_retry_is_idempotent_after_pair_created`）
- [x] 信封提交幂等：相同 `(sender_id, client_msg_id)` 只落一条（`test_stage1_e2e.test_retry_idempotent`）
- [x] 增量拉取：`since=N` 只返回 `id > N` 的信封，按升序（`test_pair_and_envelopes`）
- [x] 越权访问：非配对成员提交信封 409 `not_paired`；下载他人媒体 403（`test_media`）
- [x] 媒体配额与单文件 2 MB 上限；跨配对复用 `client_msg_id` 报 `id_conflict`；全局媒体总量超 `AERIE_MAX_TOTAL_MEDIA_BYTES` 或磁盘剩余不足 512 MB 返回 507 `storage_full`（`test_media`）
- [x] 长 `self_ciphertext`（约 20 KB 明文）可发送；超过 8 MB 请求体返回 413 `request_too_large`（`test_pair_state_fixes.test_long_self_ciphertext_accepted_and_big_body_rejected`）
- [x] 登录 10 次/分限流返回 429 `rate_limited` 且响应为 JSON；信封/媒体写接口按账号（Bearer 令牌哈希）限流、`GET /v1/auth/challenge` 按 IP 限流（`test_rate_limit`）
- [x] 统一错误体：401 `unauthorized`、404 `not_found`、405 `method_not_allowed` 均为 `{code,message}` 且不含 `detail`；响应不含堆栈（`test_api_contract`）
- [x] 会话刷新：`/v1/auth/refresh` 轮换出新令牌，旧令牌立即 401；禁用账号访问业务接口返回 403（`test_api_contract`）
- [x] 登录防枚举：未知邮箱与已知邮箱错误口令的响应状态与错误体同形，且均执行一次口令哈希（`test_api_contract`）
- [x] SSE：新信封写入后订阅端只收到 `type` 与 `id`；并发订阅不占用数据库连接；单账号超过 3 条连接时最旧一条收到 `EVICT` 并被断开（`test_stage1_e2e`、`test_event_bus`）
- [x] 注册门禁（invite/closed）与 PoW 挑战校验（`test_auth_hardening`）
- [x] 不存在 `/admin/*` 路由（`test_health.test_health_endpoints` 断言 404）
- [x] 解除配对：`DELETE /v1/pair` 把双方配对置 `dissolved`、清除双方待确认码、云端历史密文保留（`test_account_data.test_dissolve_unbinds_both_and_keeps_cloud_ciphertext`、`test_dissolve_cancels_pending_codes_both_sides`）
- [x] 彻底清除：`DELETE /v1/account/data` 删除该账号相关信封、媒体记录与磁盘 `.bin` 文件、配对、待确认码、计错与设备公钥、恢复备份，账号保留可重新登录；未鉴权 401、`GET` 方法 405（`test_account_data.test_wipe_clears_ciphertext_files_and_pair_but_keeps_account`、`test_wipe_is_scoped_to_account_pairs_and_requires_auth`）

## 4. 手工验收（阶段 1–3，1.0.1 未重跑）

### 4.1 配对与恢复

- [ ] 双实例按 6 位配对码完成配对，双方 6 表情一致
- [ ] 人为篡改服务端返回的对方公钥 → 两端表情不一致、不勾选无法确认（代码层面已由 `test_tampered_peer_key_breaks_emoji_agreement` 覆盖）
- [ ] 完成复述校验（第 3、9、17 词）后自动上传恢复密钥封装副本；未完成不允许进入应用
- [ ] 卸载重装后凭 24 词助记词还原全部双边文字与图片历史
- [ ] 输入错误助记词提示「恢复密钥与云端身份不匹配，请核对 24 个词」，原身份不被覆盖
- [ ] 确认后超时，再点「我已确认，继续」可成功进入（配对幂等）
- [ ] 厂商 Android 真机配对、KeyStore 与后台保活实测

### 4.2 消息

- [ ] 互发文字与图片成功，对方收到内容与顺序一致
- [ ] 断网连续发 10 条并附 1 张图片，恢复网络后按序送达且服务端无重复
- [ ] 发送失败显示红色「发送失败，点击重试」，点击重试成功
- [ ] 2 分钟内撤回成功，两端替换为撤回提示
- [ ] 已读回执按设置开关生效；一次收到多条未读时全部标为已读
- [ ] 输入草稿退出再进入可恢复

### 4.3 相册

- [ ] 选图上传，压缩后长边 ≤ 1600 px、单张密文 ≤ 2 MB；超过 2 MB 提示换图
- [ ] 拍照入口（首页「拍一张」与相册空态）打开系统相机并发送到聊天
- [ ] 月份分组与等宽数字显示正确；「全部 / 收藏 / 已隐藏」筛选结果准确
- [ ] 点缩略图共享元素转场进入详情，返回回到原位置；系统返回键回到相册（API 26/28 与 30+ 各验一次）
- [ ] 收藏、隐藏、取消隐藏、导出到系统相册均生效（API 26–28 与 29+ 各验一次；隐藏提示「仅本机隐藏，对方仍可见」）
- [ ] 空相册显示「还没有共同照片」与「拍第一张」按钮
- [ ] 注入 2000 张照片（Debug 设置页）后按月分页，滚动无整图同时解码

### 4.4 小组件（1.1.0 已交付，待真机复核）与通知（1.2 计划，未实现）

- [ ] 三个 Glance 小组件添加到桌面后数据与首页一致（「在一起天数」自然日口径、「对方状态」最近往来与今日条数、「快捷心意」点按预填草稿且不自动发送）；收发消息、退出登录后主动刷新
- [ ] 锁屏状态收到新消息唤醒，通知栏不出现消息正文、发送者昵称或缩略图（1.2 计划）
- [ ] 未配置推送时设置页显示「前台轮询模式」，前台收发不受影响（1.2 计划）

### 4.5 数据与关系（1.2.0 已交付，待真机复核）

- [ ] 导出加密备份：设置 → 数据与关系 → 导出备份，输入 24 词助记词后经系统文件选择器保存 `aerie-backup.aeriebackup`，提示导出消息与照片数量；输入错误助记词提示校验失败、不产出可读备份
- [ ] 解除配对：确认后两端回到未配对状态，服务端历史密文保留；重新配对新配对码后历史关系不再可读（配对关系已解除）
- [ ] 彻底清除：输入「清除」后执行，本机回到登录页；用同一账号重新登录，服务端旧信封、媒体、配对、设备公钥与恢复备份均已清空，需重新配对与重新生成恢复密钥
- [ ] 从 1.3.0 覆盖安装 1.4.0：原有聊天记录、相册收藏/隐藏、未发送的发件箱条目、应用锁 PIN 均保留，桌面小组件仍正常显示
- [x] 导入加密备份（1.5.0）：完整往返恢复信封、照片、收藏/隐藏与纪念日，重复导入幂等；错误口令、尾部篡改与身份公钥不匹配均拒绝且不留下半写入或暂存文件（`ImportUseCaseTest` 3 项）
- [x] 崩溃日志脱敏（1.5.0）：替换 URL、邮箱、令牌与长编码串；异常 message 不落盘；栈帧有界（`CrashLogTest` 3 项）
- [ ] 导入加密备份真机复核：换机先恢复同一身份，选择 `.aeriebackup` 后提示新增条目数；错误口令与错身份文件提示失败且本机数据不变

### 4.6 应用锁与最近任务遮罩（1.3.0 已交付，待真机复核）

- [ ] 开启应用锁（需设置 4–6 位 PIN）后，把应用切到后台再回到前台：出现解锁页，生物识别可用时自动弹出系统指纹/面容，取消或失败后可用 PIN 解锁
- [ ] 错误 PIN 连续 5 次后出现 30 秒冷却提示，冷却期间无法重试；冷却结束后正确 PIN 可解锁
- [ ] 关闭应用锁后回到前台不再要求解锁；重新开启需重新设置 PIN
- [ ] 「修改 PIN」后旧 PIN 失效、新 PIN 可解锁
- [ ] 开启最近任务遮罩后，系统任务切换器中栖安预览不显示内容；关闭后恢复正常
- [ ] 忘记 PIN：只能通过清除应用数据恢复（应用会回到未登录状态，需重新登录与配对）

### 4.7 位置共享与相册定位筛选（1.4.0 已交付，待真机复核）

- [ ] 开启位置共享并授予定位权限：通知栏出现「位置共享中」前台服务通知，约 1 分钟后对方首页显示常用地点名称或粗化坐标摘要与更新时间；服务端 `presence_states` 只有一条密文，`envelopes` 表无位置记录
- [ ] 默认未开启精确授权时，对方详情页地图显示大致范围圆圈；开启「允许对方查看精确位置」后显示精确点位
- [ ] 一键暂停共享：本机停止采集与上传，对方首页显示「已暂停共享」；恢复后重新上报
- [ ] 免打扰时段（默认 23:00–07:00）内前台服务自动停止，结束后恢复；系统权限被收回时首页提示「定位权限已关闭，点此开启」且不反复弹权限框
- [ ] 配置自建或公开瓦片服务模板后，位置详情页显示底图；关闭瓦片服务或瓦片不可用时降级坐标网格，文字摘要仍可用
- [ ] 开启「拍照附带位置标记」后拍照发送，相册「有定位」筛选显示该照片；关闭时拍摄的照片不出现在该筛选中

## 5. 服务端明文核验（硬性门槛，发布前复验）

- [ ] 打开 SQLite `envelopes` 表，`ciphertext` 与 `self_ciphertext` 为不可读二进制，检索测试消息文本无结果
- [ ] 打开 `/data/blob/` 目录，所有文件无法被系统看图工具打开，检索测试图片特征无结果
- [ ] 抓包检查所有业务请求为 HTTPS，请求体与响应体中检索不到测试消息、照片与坐标；Debug 抓包文件不含密码与令牌明文
- [ ] 服务端日志中检索不到测试消息、照片路径原文与助记词
- [x] 全项目源码中检索不到内置域名、测试邮箱、测试密码与真实签名口令（`check_guardrails.py`，CI 每次执行）

## 6. 设计系统与无障碍验收（阶段 4）

- [ ] 浅色 / 深色 / 跟随系统三种模式切换即时生效，重启后保持
- [x] 用对比度公式复算关键配色（8 组全部达标，见 [DESIGN_SYSTEM.md](DESIGN_SYSTEM.md) 3.2）
- [ ] 全量图标按钮触控区 ≥ 48 × 48 dp，相邻 ≥ 8 dp
- [ ] 系统字号调至 200% 后，首页、消息、相册、设置、配对流程均无截断、无重叠、无横向滚动
- [ ] 320 dp 最小屏宽下主流程完整可用
- [ ] TalkBack 开启后，按钮有语义标签，消息气泡朗读发送者与正文，状态不靠颜色单独传达
- [ ] 系统开启「移除动画」后转场降为淡入淡出
- [ ] 对照 `DESIGN_SYSTEM.md` 第 9 节反模式清单逐条核查，无命中项

## 7. 性能与稳定性（阶段 4）

- [ ] 中端真机冷启动到「我们」首页可读 ≤ 1.5 s
- [ ] 1 KB 文本端上加密耗时 < 30 ms
- [ ] 相册网格连续滚动无明显掉帧，记录 2000 张照片下的内存峰值
- [ ] 弱网（模拟 3G / 高丢包）下消息不丢、不重复，重试退避正常
- [ ] 进程被系统杀掉后重启，当前 Tab、滚动位置、输入草稿与待发队列恢复
- [ ] 连续 24 小时前台与后台运行无崩溃、无异常连接池增长

## 8. 数据主权与部署（阶段 4）

- [ ] 双人加密备份可导出并在另一处用同一 24 词读回校验（1.2.0 已交付，待真机复核）；在新主机恢复 `data/` 目录后服务正常
- [ ] 「彻底清除」需输入「清除」二字二次确认，执行后本机与云端密文均删除（1.2.0 已交付，待真机复核）
- [ ] 解除配对后服务端历史密文保留（不随解除删除），本机清除待发队列与已解明文缓存，信封与照片保留至主动彻底清除（1.2.0 已交付，待真机复核）
- [ ] 应用内「加密边界说明」与 `SECURITY_AND_PRIVACY.md` 第 2 节一致
- [ ] 按 `SECURITY_AND_PRIVACY.md` 第 9 节安全检查全部通过
- [ ] 正式签名 Release APK 可覆盖安装调试包（签名不同时明确提示需先卸载）
- [ ] GitHub Release 包含版本号、变更记录与校验值

## 9. 放行规则

| 阶段 | 放行条件 |
|---|---|
| 阶段 0 → 1 | 第 1 节全通过 |
| 阶段 1 → 2 | 第 2、3 节全通过，第 4.1 与 4.2 的文字部分通过，第 5 节核验通过 |
| 阶段 2 → 3 | 第 4.2、4.3 节全通过 |
| 阶段 3 → 4 | 第 4.4 节全通过；若推送未达标，记录原因并按降级方案放行 |
| 发布版本 | 第 1–8 节全通过，或已书面确认的降级项附说明。`1.0.0`（2027-01-01）以阶段 1–2 已验收项为依据；`1.0.1` 为安全与体验修复版；`1.1.0` 交付小组件、纪念日与令牌自动刷新；`1.1.1` 为注册门禁/PoW 和安全加固版；`1.2.0` 为本地存储迁 SQLite、分层回收、导出加密备份、解除配对与彻底清除版；`1.3.0` 为应用锁、最近任务遮罩、视觉回归与模拟器冒烟版；`1.4.0` 为位置共享、可配置地图与相册「有定位」筛选版；`1.4.1` 为第四次模拟攻击后的安全加固版；`1.5.0` 为加密备份导入与崩溃日志脱敏版，自动化检查见文首，第 4、5、6 节的真机与明文复验在发布前由维护者手工完成；推送项留待 1.2 后续 |

未通过项写入阶段报告，标明原因、影响与下次处理计划，不静默跳过。

---

## 附录 A：历史模拟器端到端验收记录（已移除）

v1.0.0 发布前曾用模拟器 E2E 流水线执行 24 项断言，结果以下列运行记录为历史参考；流水线与产物已按维护者决定从仓库删除，**不构成 1.0.1 的验收依据**：

| 运行 | 结果摘要 |
|---|---|
| `52862792285` | 双实例配对、6 位配对码与表情核对通过 |
| `52871373369` | 互发文字与图片、顺序一致 |
| `52956081659` | 断网 10 条 + 1 图补传、撤回、已读、收藏、隐藏、导出、重装恢复、明文核验；断网上屏 51 ms，滚动 1232 帧 Janky 9.3%、95th 34 ms（模拟器软件渲染 320×640） |
| `52970043406` | 服务端日志无明文检索 |
| `52994943825` | 相册分页 60 → 300、拍照入口（相册 2 → 3 张）、返回原位 `first_visible=334`、Debug 抓包 86 条均为 HTTPS 且无明文（该抓包文件含请求体全文，1.0.1 已改为脱敏） |

历史记录中的 `docs/E2E_REPORT.md` 已随流水线一并删除。

## 附录 B：自托管部署端到端验证记录（2027-01-01，1.1.0 发布前）

按 `server/docker-compose.yml` 生产路径完整自建托管（Docker 27 / Compose v2.33，容器非 root uid 1000、healthcheck 通过），再以双端模拟客户端（cryptography 50 的 RFC 9180 HPKE：X25519 + HKDF-SHA256 + AES-256-GCM，AAD 格式与 `HpkeCipher` 一致）对实例执行 22 项断言，全部通过：

| 类别 | 断言 | 结果 |
|---|---|---|
| 配对 | 建码 / 加入 / 双方确认 / active + 公钥交换 | ✅ 4 项 |
| 加密消息 | A→B、B→A 互发，接收端 HPKE 解密还原，服务器所存 AAD 与发送端一致 | ✅ 6 项 |
| AAD 完整性 | 手写 RFC 9180 带信封 AAD 收发，正确 AAD 解密成功、篡改即失败 | ✅ 4 项 |
| 幂等 | 重复 `client_msg_id` 不产生重复信封 | ✅ 1 项 |
| 加密媒体 | 密文上传 / 下载字节数一致 / 解密还原 | ✅ 3 项 |
| 令牌 | `/v1/auth/refresh` 轮换出新令牌，新令牌可用，旧令牌 401 失效 | ✅ 3 项 |
| 防护 | 8 MB+ 请求体 413；连续错误密码触发 429 限流 | ✅ 2 项 |

另验证部署运维项：容器重启后 `data/` 挂载卷内账号与配对数据完好、登录正常。验证后测试栈已下线、测试数据已清除。

**2027-01-01 授权攻击测试与修复复验**：针对自建实例执行 33 项攻击断言，发现 P1 限流伪造 XFF 绕过、P2 chunked 绕过 Content-Length 上限两项弱点并修复（后端单元测试 26 → 31 项）；修复后在 Docker 生产路径复验：伪造前缀 IP 第 11 次触发 429、真实客户端 IP 分桶独立、9 MB chunked body 返回 413，注册/配对/加密互发/令牌刷新全链路回归通过。

**2027-01-01 第三轮授权攻击与修复复验**：针对 1.1.1 新面（PoW/邀请码/注册门禁）与深水区执行 3 阶段攻击：发现代理信任默认值过宽（默认配置下达 15 个伪造 XFF 全部未触发限流，实为共享网桥网段被信任所致）与 SSE 登出后仍推送事件两项，已修复并在 Docker 复验：默认配置下不同伪造 XFF 第 11 次触发 429、显式 `AERIE_TRUSTED_PROXY_IPS` 时按最右真实 IP 分桶且同 IP 仍限流、disabled 关闭注册返回 403 `registration_closed`、SSE 登出即断流；PoW 篡改 9 项全拒、并发 30 同 payload 仅 1 成功、fuzz 零 5xx。
