# 更新记录

## [1.5.0] - 2027-01-02（Android `versionName` 1.5.0 / `versionCode` 9，服务端 `__version__` 1.5.0）

### 新增

- **导入加密备份（Android）**：设置页「数据与关系」新增「导入加密备份」，与 1.2.0 的导出功能配套。选中 `.aeriebackup` 并输入同一恢复密钥 24 词后，先流式解密并完整验证 GCM 标记、清单条目数与身份公钥，再按 `client_msg_id` / 纪念日 id / 照片 id / 相册标记去重合并到本机；不覆盖既有照片、纪念日与标记，不删除现有数据。照片经暂存文件提交，验证失败或身份不匹配时清理暂存且不改动任何本机数据。
- **备份格式流式读取**：`core/backup/BackupReader` 提供逐条目读取与 `finish()` 校验标记，备份导入与读回校验共用同一套解析与边界检查（单条目 ≤ 128 MB、文本条目 ≤ 32 MB、清单 ≤ 64 KB），保证内存有界。
- **崩溃日志脱敏（Android）**：`core/security/CrashLog` 在应用启动时安装默认崩溃处理器，仅本机写入 `filesDir/crash-redacted.txt`，不上传、不记录异常 message（可能含聊天内容、密文或恢复密钥），只写版本、线程名、异常类名与最多 20 帧栈帧，并对 URL、邮箱、令牌与长编码串做替换。

### 测试

- Android 单元测试 142 → 150 项：`BackupFormatTest` 新增流式读取与篡改检测 2 项；新增 `ImportUseCaseTest` 3 项（完整往返与幂等合并、错误口令/篡改包不半写、身份不匹配拒绝）；新增 `CrashLogTest` 3 项（敏感片段替换、异常 message 不落盘、栈帧长度有界）。
- `verifyRoborazziDebug` 重录并重验数据分组基线（11 张），`lintDebug`、护栏与后端 93 项测试（覆盖率 91%）全部通过。

### 文档

- README、ARCHITECTURE（含 ADR-026）、PRD、IMPLEMENTATION_PLAN、DESIGN_SYSTEM、SECURITY_AND_PRIVACY、TESTING_AND_ACCEPTANCE、RELEASE_SIGNING、CONTRIBUTING、SECURITY、CHANGELOG 同步 1.5.0。

### 升级注意

- 服务端无变更、无数据库迁移；旧客户端不受影响。
- 导入前需先在当前设备恢复与备份一致的身份（换机时先用 24 词恢复云端身份备份，再导入本地加密备份）。
- 崩溃日志只落在本机应用沙箱内，分享给他人排查前建议自行确认内容；不依赖任何第三方崩溃上报服务。

## [1.4.1] - 2027-01-02（Android `versionName` 1.4.1 / `versionCode` 8，服务端 `__version__` 1.4.1）

### 安全加固（第四次模拟攻击修复）

- **【P2】按账号 ID 限流**：`interfaces/rate_limit.py` 原按 `sha256(Bearer token)` 分桶，刷新令牌或重新登录即可重置额度（实测同一账号 31 次请求放行 30 次 → 刷新 → 再放行 30 次，突破 30 次/分）。改为查 `sessions` 表取 `account_id` 作为桶键，无效令牌回退令牌哈希、无令牌回退 IP；刷新与重新登录不再重置额度。
- **【P3】位置状态 AAD 上下文绑定**：服务端 `presence_service.submit` 强制 `aad == v1|<pair_id>|<sender_id>|presence|current`（此前仅校验格式，实测伪造上下文 AAD 被接受并下发）；客户端 `LocationUseCase.peerPresence()` 改为用本地计算的期望 AAD 解密，忽略服务端返回值（纵深防御）。
- **【P3】私密偏好 KeyStore 封装**：`Preferences` 的 `placesJson`（常用地点精确坐标与名称）与 `chatDraft`（未发送草稿）改经 AndroidKeyStore AES-GCM 封装落盘（`places_sealed` / `chat_draft_sealed`），旧明文首次读取自动迁移并删除原键；`clearPairing` / `clearSession` 同步清理新旧键。
- **【P3】瓦片模板内网黑名单与重定向**：`LocationCodec.validTileTemplate` 增拒 `172.16/12`、`169.254.169.254`、`0.0.0.0`、`::1`/`[::1]`、整数 IP、IPv6 ULA/链路本地、`.local`/`.localhost` 与非 80/443 端口；`TileMap` 关闭 OkHttpClient 重定向跟随，防 302 跳内网。
- **【P3】PIN 常数时间比较**：`AppLock.verifyPin` 改用 `MessageDigest.isEqual`。

### 测试

- 后端单元测试 91 → 93 项：新增 `test_presence.test_presence_rejects_aad_outside_pair_context` 与 `test_rate_limit_account.test_refresh_token_does_not_reset_account_bucket`（覆盖率 91%）。
- Android 单元测试 140 → 142 项：新增 `PreferencesSealedTest` 2 项（密封落盘与旧明文迁移），扩展 `LocationCodecTest` 7 个内网模板绕过断言。
- 修复后本地生产路径靶场复验 26 项攻击断言全部拦截；`verifyRoborazziDebug`、`lintDebug` 与护栏通过。

### 文档

- README、ARCHITECTURE（含 ADR-025）、SECURITY_AND_PRIVACY、TESTING_AND_ACCEPTANCE（2.1）、PRD、IMPLEMENTATION_PLAN、DESIGN_SYSTEM、RELEASE_SIGNING、CONTRIBUTING、SECURITY、CHANGELOG 同步 1.4.1；第四次攻击报告仅本地留档不入库。

### 升级注意

- 服务端无数据库迁移；旧客户端不受影响，升级客户端后自动获得新的本地封装与 AAD 校验。
- 从 1.4.0 覆盖安装：常用地点与聊天草稿旧明文首次读取时自动迁移为 KeyStore 封装并删除原键，原有聊天、相册、应用锁 PIN 与位置配置均保留。
- 瓦片模板若使用非 80/443 端口的自建服务，需改用 80/443 或留空使用坐标网格。

## [1.4.0] - 2027-01-02（Android `versionName` 1.4.0 / `versionCode` 7，服务端 `__version__` 1.4.0）

### 新增

- **位置共享**（Android）：新增 `core/location`（`LocationModel` 位置信封装解码与 500 米粗化、`PlaceMatcher` 常用地点与文字摘要、`QuietHours` 跨午夜免打扰、`TileMath` Web Mercator 投影、`LocationPermissions`、`LocationSampler`、`LocationShareService` 前台服务）与 `domain/usecase/LocationUseCase`。前台服务使用原生 `LocationManager`（不引入 Google Play Services），默认 60 秒采样，仅在已配对、共享开启、未暂停、有定位权限且非免打扰时段运行；权限被收回时首页提示「定位权限已关闭，点此开启」，不反复弹系统授权。
- **独立位置状态通道**（服务端 + 客户端）：新增迁移 `0006_presence.sql`（`presence_states` 表，按 `pair_id` 主键 UPSERT）、`presence.py`、`presence_service.py`、`presence_routes.py`，提供 `PUT/GET /v1/presence` 与 SSE `new_presence` 无内容提醒，按账号限流（写 30 / 读 120 次每分）。**每对配对只保留最新一条加密状态，不积累轨迹、不写入 `envelopes` 消息表、不进入 `.aeriebackup` 备份**；解除配对与彻底清除时一并删除。默认只上报约 500 米粗化坐标与常用地点名称，精确坐标需本人显式开启「允许对方查看精确位置」；一键暂停与免打扰状态同样以 HPKE 密文通知对方。
- **位置界面与可配置地图**（Android）：首页新增「对方状态」卡片（文字摘要、更新时间、电量、暂停/恢复入口）；位置详情页（`feature/location/LocationDetailScreen`、`TileMap`）自绘瓦片地图，瓦片模板由用户在设置中配置并校验 https 与 `{z}/{x}/{y}`，默认无底图坐标网格，不内置第三方密钥或固定域名，瓦片失败或离线时降级坐标网格且文字摘要仍可用；设置页新增「位置共享」与「常用地点」分组（最多 12 个，仅存本机）。
- **相册「有定位」筛选**（Android）：拍照且开启标记时，将「是否可获得定位」写入加密 media 信封的 `has_location` 字段；`AlbumFilter.LOCATION` 按该标记筛选，不额外上传或保存照片 EXIF 坐标。SQLite `aerie.db` 由版本 1 升 2，为 `outbox` 增加 `has_location` 列并兼容旧库升级。
- **视觉基线**：新增 2 张 Roborazzi 基线（位置共享分组、位置详情），共 11 张随仓库管理。

### 测试

- 后端单元测试 87 → 91 项：新增 `test_presence.py` 4 项（覆盖式最新密文且不进信封表、SSE `new_presence` 无密文、未配对/未鉴权/非法密文与限流规则、解除配对与彻底清除范围）；覆盖率 90%。
- Android 单元测试 125 → 140 项：新增 `LocationCodecTest` 7 项、`LocationUseCaseTest` 5 项、`AlbumLocationFilterTest` 1 项、SQLite 1→2 升级 1 项、Roborazzi 视觉基线 2 项；`lintDebug` 与护栏通过。

### 文档

- README、ARCHITECTURE（含 ADR-024、接口表与限流）、PRD（6.6 改为已交付）、SECURITY_AND_PRIVACY（新增第 13 节位置共享隐私边界）、TESTING_AND_ACCEPTANCE（2.0，新增 4.7 真机验收项）、IMPLEMENTATION_PLAN、DESIGN_SYSTEM、STAGE1_MANUAL_ACCEPTANCE、RELEASE_SIGNING、CONTRIBUTING、SECURITY、CHANGELOG 全部同步到 1.4.0。

### 升级注意

- 服务端新增迁移 `0006_presence.sql` 与两个路由，无破坏性变更；旧客户端不受影响。
- 客户端从 1.3.0 覆盖安装时 `aerie.db` 自动升至版本 2，原有聊天、相册标记、发件箱与应用锁 PIN 均保留；位置共享默认关闭，精确位置默认不允许。
- 后台定位采集受厂商 ROM 省电策略影响，不伪造「在线」状态；启用第三方瓦片服务会向该服务暴露瓦片请求（含大致区域与 IP），可用自建瓦片服务规避。

## [1.3.0] - 2027-01-02（Android `versionName` 1.3.0 / `versionCode` 6，服务端 `__version__` 1.3.0）

### 新增

- **应用锁**（Android）：`MainActivity.onStop` 即进入锁定、回到前台要求解锁；设备支持生物识别时优先弹出系统 `BiometricPrompt`（`androidx.biometric`，`BIOMETRIC_WEAK`），失败/取消/不支持回落 PIN；PIN 为 4–6 位数字，经 AndroidKeyStore AES-GCM 封装后落盘（`pin_sealed`，不存明文）；连续失败 5 次进入 30 秒冷却，冷却期内正确 PIN 也被拒绝；设置页新增「安全」分组（应用锁开关、修改 PIN、最近任务遮罩），忘记 PIN 只能清除应用数据恢复。生物识别的真实行为需真机复核。
- **最近任务遮罩**（Android）：独立开关，开启后 `MainActivity` 持续设置 `FLAG_SECURE`，任务切换器预览、截屏与录屏不显示应用内容。
- **视觉回归**（Android + CI）：接入 Roborazzi 1.85.0（仅测试依赖），9 张视觉基线随仓库管理（登录页亮/暗/200% 字号、聊天气泡、输入行、纪念日区块、数据分组、设置整屏、解锁页），CI `android` 作业执行 `verifyRoborazziDebug`；界面有意变更用 `recordRoborazziDebug` 重录。
- **模拟器冒烟作业**（CI）：新增 `emulator` 作业（`reactivecircus/android-emulator-runner`，API 34 `aosp_atd` 镜像 + KVM 加速），运行 `connectedDebugAndroidTest`（启动登录页、切换注册页、导出登录页截图产物）；`MainActivity` 相应改为 `FragmentActivity`。
- 服务端无改动（`__version__` 仅随版本递增）。

### 测试

- Android 单元测试 105 → 125 项：新增 `AppLockTest` 7 项（PIN 校验与密封落盘、失败计数与冷却、解锁清理、开关联动）、`LockScreenUiTest` 4 项（锁定页展示、正确/错误 PIN、冷却提示）、Roborazzi 视觉基线 9 项。后端 87 项不变（覆盖率约 90%）。

### 文档

- README、ARCHITECTURE（新增 ADR-023）、SECURITY_AND_PRIVACY（新增第 12 节）、TESTING_AND_ACCEPTANCE（新增 4.6 真机验收项）、PRD、IMPLEMENTATION_PLAN、DESIGN_SYSTEM、STAGE1_MANUAL_ACCEPTANCE、RELEASE_SIGNING、CONTRIBUTING 全部同步到 1.3.0。

### 升级注意

- 从 1.2.0 覆盖安装：应用锁默认关闭，开启后需设置 PIN；已有数据不受影响。
- 生物识别解锁依赖设备硬件（指纹/面容），无生物识别硬件的设备直接使用 PIN；两者可并用。

## [1.2.0] - 2027-01-01（Android `versionName` 1.2.0 / `versionCode` 5，服务端 `__version__` 1.2.0）

### 新增

- **本地存储迁 SQLite**（Android）：新增 `AerieDatabase`（原生 `SQLiteOpenHelper`，库 `aerie.db` 版本 1，表 `envelopes` / `outbox` / `album_flags`）；`EnvelopeStore`、`Outbox`、`AlbumStore` 对外方法签名不变，内部改读写 SQLite 并保留旧的按 id 排序、去重、上限裁剪与标记语义；旧版 JSON 首次启动自动在事务内迁入并改名为 `.migrated`，损坏 JSON 隔离为 `.bad` 不阻塞启动；发件箱文件密钥只保存 KeyStore 封装值（旧行解封失败回落旧字段）；「对方状态」小组件改从 SQLite 读元数据。
- **架构分层回收**（Android）：新增 `AnniversaryUseCase`、`MessageUseCase.retry` 与 `AppContainer` 门面（`signedIn` / `paired` / `pairedSince` / `serverUrl` / `email` / `recoveryBackedUp` / `readReceipts` / `chatDraft` / `lastReadMsgId` / `hasLocalMedia` / `eventStream`），首页、认证、外壳、相册、聊天、设置、纪念日区块不再直接访问网络客户端、偏好与存储；护栏新增 `check_layers` 防回退。
- **解除配对**（服务端 + 客户端）：`DELETE /v1/pair` 把当前配对置为 `dissolved` 并清除该账号相关待确认码，历史密文保留；客户端设置页「数据与关系」提供解除配对（确认对话框），成功后清配对状态、发件箱与已解明文缓存并刷新小组件。
- **彻底清除**（服务端 + 客户端）：`DELETE /v1/account/data` 在事务内删除该账号相关信封、媒体记录、配对、待确认码、配对码计错、设备公钥与恢复备份，提交后删除磁盘 `.bin` 文件（拒绝路径穿越），账号保留可重新登录；客户端需手工输入「清除」确认并展示将删除的消息/照片/纪念日数量，成功后回到登录页。
- **导出双人加密备份**（客户端）：设置页输入 24 词恢复密钥，经系统文件选择器保存 `.aeriebackup`；格式 `AERIEBK1` + 版本 + 12 字节 IV + 长度 + AES-256-GCM 密文与 16 字节 tag，密钥由 BIP-39 种子派生，流式加密信封、纪念日、相册标记、照片与 `manifest.json`；导出后立即读回校验格式、口令、完整性与照片数，失败明确提示。导入恢复留待后续版本。
- 服务端限流：`DELETE /v1/pair` 30 次/分（按账号）、`DELETE /v1/account/data` 10 次/分（按账号）。

### 修复 / 调整

- 设置页新增「数据与关系」分组（导出加密备份、解除配对、彻底清除），危险操作用 `error` 色按钮与二次确认，彻底清除前展示将删除的消息/照片/纪念日数量；文案集中在 `strings.xml`。

### 测试

- 后端单元测试 83 → 87 项：新增 `test_account_data.py` 4 项（解除配对解除双方绑定并保留云端密文、解除时取消双方待确认码、彻底清除清空密文文件与配对但保留账号、清除按账号隔离且需鉴权含 405）；覆盖率约 90%。
- Android 单元测试 93 → 105 项：新增 `SqliteStorageTest` 7 项（旧 JSON 迁移与改名、损坏隔离、信封合并/保留/游标/清空、相册标记迁移与切换、旧发件箱迁移顺序与密钥回落、重试标记与重置、损坏发件箱隔离）；新增 `BackupFormatTest` 5 项（读写回读、错误助记词、尾部篡改、魔数与照片数不符、非法助记词）。

### 文档

- README、ARCHITECTURE（含 ADR-022）、SECURITY_AND_PRIVACY（新增第 11 节数据主权操作）、TESTING_AND_ACCEPTANCE、PRD、IMPLEMENTATION_PLAN、DESIGN_SYSTEM、STAGE1_MANUAL_ACCEPTANCE、RELEASE_SIGNING、CONTRIBUTING 全部同步到 1.2.0。

### 升级注意

- 服务端新增两个路由，无数据库迁移；旧客户端不受影响，升级客户端后才可见新功能。
- 客户端从 1.1.1 覆盖安装首次启动会自动迁移旧 JSON 数据（信封、发件箱、相册收藏/隐藏），迁移后原文件改名为 `.migrated`；如迁移中途损坏，原文件隔离为 `.bad`，应用不阻塞启动。
- 「彻底清除」不可恢复，且会同时清空云端恢复备份；执行前请确认已离线保存 24 词恢复密钥（导出备份同样依赖该助记词）。

## [1.1.1] - 2027-01-01（Android `versionName` 1.1.1 / `versionCode` 4，服务端 `__version__` 1.1.1）

### 新增

- **注册门禁**（服务端，默认全关向后兼容）：
  - `AERIE_REGISTRATION_MODE=open|invite|closed`——开放 / 需邀请码 / 关闭注册；invite 模式校验 `AERIE_INVITE_CODE`（至少 8 位，先校验长度再用 `hmac.compare_digest` 比较）；
  - 客户端注册页增加「邀请码」输入框（服务器未开启时留空即可，不发送该字段）；
- **人机验证 PoW**（服务端 + 客户端，ALTCHA v2 协议，MIT 开源、无第三方追踪）：
  - `AERIE_POW_ENABLED=1` + `AERIE_POW_SECRET`（至少 16 位）开启后，注册与登录需携带 `altcha` 字段：`GET /v1/auth/challenge` 发放 HMAC 签名挑战（SHA-256 迭代派生、5 分钟过期），客户端穷举 counter 求解后提交 base64 payload，服务端验签 + 验解 + nonce 单次消费防重放；
  - Android 端 `PowSolver`（纯 Kotlin 实现，与 Python `altcha` 库逐字节对拍）；客户端先取挑战求解再提交，老服务端（404）自动降级为不带 `altcha` 正常登录；
  - 单次求解约 p50 数百毫秒（SHA-256 cost 5000），对正常用户无感。

### 安全加固（第三轮攻击发现并修复）

- 限流信任边界默认收紧：`docker-compose.yml` 的 `--forwarded-allow-ips` 默认改为 `127.0.0.1`（此前写死 `127.0.0.1,172.16.0.0/12`，Docker 端口映射下请求来源全是网桥网关，uvicorn 会信任任意伪造的 `X-Forwarded-For`——只要 8000 端口对外暴露，限流即可被逐 IP 分桶绕过）；经 Caddy 等反代部署时用 `AERIE_TRUSTED_PROXY_IPS=127.0.0.1,172.16.0.0/12` 显式放开（反向代理必须覆盖 XFF，见 `Caddyfile.example`）；护栏新增 compose 默认值检查；
- SSE 长连接会话复查：登出 / 令牌轮换 / 账号停用后主动断流，不再继续推送事件（此前认证只做在建立连接时）。

### 代码审查修复（批次 1）

- **桌面小组件**：「对方状态」改为读取落盘字段 `sender_id` / `kind` / `created_at` 并把秒换算为毫秒（此前字段名错位且单位不符，导致最近往来与今日条数恒为 0/空）；新增 `WidgetRefresh.refreshWidgets`，收发消息、发送成功、退出登录后主动刷新三个组件；
- **已读回执与撤回方向**：已读只采纳对方发来的回执，撤回只作用于发送方自己的消息；消息键统一为 `senderId:clientMsgId`（不同发送者相同 `client_msg_id` 不再撞键）；
- **解密明文缓存**：`plainCache` 改以 `aad|sha256(ciphertext)` 为键的线程安全 LRU（500 条 / 400 万字符上限），退出登录与清空账号时一并清空；
- **退出清理补齐**：清理纪念日存储与明文缓存（此前遗漏），退出确认文案同步提及；
- **存储损坏兜底**：信封、发件箱、纪念日文件逐条容错，损坏 JSON 改名 `.bad` 后返回空；`KeyStoreVault` 捕获 `GeneralSecurityException` 并提示用 24 词恢复密钥恢复。

### 代码审查修复（批次 2）

- **统一错误体**：所有错误（含框架层 401/404/405）统一为 `{"code","message"}`，不再混用 `detail`；Android `Json.errorMessage` 同时兼容两者；
- **按账号限流**：信封写/读 120 次/分、媒体上传 60 次/分、媒体下载 180 次/分、退出 30 次/分、SSE 建连 30 次/分按 Bearer 令牌 SHA-256 分桶（无令牌回退 IP）；`GET /v1/auth/challenge` 60 次/分/IP；
- **配对码错误按账号计数**：连续 5 次错误锁定该账号 15 分钟（429 `too_many_attempts`，新表 `pair_join_attempts`），不再删除或惩罚任何人的待用码；
- **登录时序**：未知邮箱同样执行一次口令哈希校验，避免以响应时间枚举账号；
- **媒体配额与磁盘水位**：全局密文总量默认上限 10 GB（`AERIE_MAX_TOTAL_MEDIA_BYTES`），超限或磁盘剩余低于 512 MB 返回 507 `storage_full`；
- **SSE 连接上限**：单账号最多 3 条长连接，超出时服务端断开最旧一条（`EVICT` 哨兵）；
- **配置注入**：`create_app(settings=None)` 只解析一次环境配置，便于测试与部署；
- **客户端网络与存储**：共享懒加载 OkHttpClient/Retrofit；`EventStream` 保存活动调用使 `stop()` 可立即取消并回调连接状态，SSE 在线 300 秒、断线 30 秒轮询；`MediaStore` 校验媒体 id（`^[A-Za-z0-9_-]{1,64}$`）并新增 `rename`（上传后改密文文件名，不再复制第二份明文）；媒体元数据索引缓存 + 失败冷却 60 秒；`Capture` 统一拍照 URI 与临时文件清理；Debug 变体接线 `network_security_config`；
- **恢复备份公钥比较**：改为 Base64 解码后按字节比较，避免编码等价导致误判冲突。

### 体验、规范与工程（批次 3）

- 认证按钮忙碌时在按钮内显示进度与「请稍候…」，错误文本、聊天错误条与加载提示以 liveRegion 播报；消息气泡合并语义（发送者、正文、状态、时间）；聊天输入框支持 1–4 行；配对流程补系统返回键处理与状态保存；照片导出移到 IO 线程；
- 「在一起天数」统一按自然日口径（首页与小组件共用 `daysTogether`）；「快捷心意」在已有草稿时追加一行而非静默忽略；
- 删除生产日志与死代码（`AppError`、`Settings.version`、`bump_attempts`、`code_locked` 分支）；`SimpleDateFormat` 改为 `java.time`；KTX `edit`/`scale` 替换，Android Lint 由 23 warning 降至 4 条（0 error）；
- 部署与供应链：`Dockerfile` 基础镜像固定到多架构索引 digest；Compose 增加只读根文件系统、`no-new-privileges`、丢弃全部 capability、内存 512 MB / CPU 1.0 / PID 128 上限与日志轮转；`NOTICE` 补 `altcha`、Glance 与 `org.json`；`.env.example` 补齐全部环境变量；`SECURITY.md` 支持版本更新为 1.1.x；
- CI：后端加覆盖率门槛（≥ 85%），新增 `docker` 作业（Compose 校验 + 镜像构建 + 健康检查冒烟）；
- 测试卫生：7 个测试文件的 `os.environ.update` 改为快照恢复（`tests/envpatch.py`），修复 SSE 测试未关闭 socket 与事件循环未关闭的 `ResourceWarning`；
- 文档：README、ARCHITECTURE、SECURITY_AND_PRIVACY、TESTING_AND_ACCEPTANCE、PRD、IMPLEMENTATION_PLAN、DESIGN_SYSTEM、STAGE1_MANUAL_ACCEPTANCE、RELEASE_SIGNING 全部同步到 1.1.1，修正权限清单（未声明 `CAMERA`）、统一错误格式、ADR-018 旧值与表格渲染、测试数 83 / 83 与覆盖率 85% 门槛。

### 工程债（1.1.1 收尾）

- 界面文案资源化：`res/values/strings.xml` 从空文件扩充为约 150 条文案（首页、纪念日、认证、配对、聊天、相册、设置、小组件、底部导航与通用操作），Compose 用 `stringResource`、非 Composable 回调用 `LocalResources.current`、Glance 用 `context.getString`；领域层只返回结构化结果（`ContactAgo` 密封接口、`dayKey` 日期键），展示文案留在界面层；
- 设计令牌：新增 `AerieSpacing`（xs 4 / sm 8 / md 12 / lg 16 / xl 24 / xxl 32 dp）、`AerieSizes.TouchTarget`（48 dp）与 `AerieFontSizes`（Caption 11 / Label 12 / Body 14 / Title 18 / Display 22 sp），页面、共用组件与三个 Glance 小组件的间距/字号统一改用令牌；
- JVM 界面测试：引入 Robolectric 4.19、Compose `ui-test-junit4` 与 `ui-test-manifest`（仅测试依赖，不进入正式包），新增 `ChatUiTest`（消息气泡朗读、已读标记、失败重试、撤回提示、输入行、错误栏、日期分隔）、`AnniversarySectionUiTest`、`DesignSystemUiTest` 共 11 项，无需模拟器即可在 CI 运行。

### 测试

- 后端单元测试 73 → 83 项（新增统一错误体/refresh 轮换/禁用账号/登录同形 6 项、SSE 连接上限 1 项、按账号限流 2 项、全局媒体配额 1 项，配对码用例改为账号级锁定；覆盖率约 90%）；
- Android 单元测试 63 → 93 项：1.1.1 加固阶段 63 → 83（明文缓存 LRU 6、已读/撤回方向与复合键 4、小组件信封元数据解析 4、JSON 错误解析 4、媒体 id 校验 2）；1.1.1 收尾阶段 83 → 93（新增 Robolectric Compose 界面测试 11 项，移除 2 项因文案资源化与逻辑分层而失效的纯文案断言、新增 1 项结构化结果断言）。

### 部署注意

- 默认 `open` + `pow=0`，升级后行为不变；
- 代理信任边界：默认忽略 `X-Forwarded-For`（按连接地址限流，所有客户端共用一个桶）；挂反向代理时设置 `AERIE_TRUSTED_PROXY_IPS=127.0.0.1,172.16.0.0/12` 并按 `Caddyfile.example` 覆盖 XFF 才能按真实客户端 IP 分桶；**不要把 8000 端口直接暴露又设置该变量**；
- 开启 PoW 前请先让客户端升级到 1.1.1（旧版客户端不带 `altcha` 会 403 `pow_required`）；邀请码/关闭注册只影响注册，不影响登录；
- 升级后首次启动自动执行 `0005_pair_join_attempts.sql` 迁移；无需手工操作。

## [1.1.0] - 2027-01-01

Android `versionName` 1.1.0（`versionCode` 3），服务端 `__version__` 1.1.0（含安全加固）。

### 安全加固

- 修复限流被伪造 `X-Forwarded-For` 绕过：限流键只取连接层客户端地址，uvicorn 仅在受信任代理白名单（loopback + Docker 网桥）内重写，Caddy 显式覆盖 XFF 为 `{remote_host}`；
- 修复请求体上限可被 chunked 传输绕过：中间件按实际接收字节流式计数，超限直接返回 413 并屏蔽应用后续响应；
- 修复深嵌套 JSON 触发 500 与校验错误响应回显原始输入：统一 422 `invalid_request` 格式，不再展开请求体；顺带修复 `verify_password` 对畸形哈希串抛异常；后端单元测试 26 → 58 项，Android 单元测试 55 → 60 项。

### 新增

- 3 个桌面小组件（Jetpack Glance 1.2.0）：「在一起天数」（配对当日起第 N 天）、「对方状态」（最近往来时间与今日往来条数，仅读取信封元数据，不接触密文内容）、「快捷心意」（点击预设文字跳进聊天页并预填草稿，确认后才发送，不自动发送）；
- 纪念日配置：「我们」页添加/删除纪念日（按年循环取最近一次，2 月 29 平年回落 2 月 28），首页展示最近 3 个的倒数；
- 会话令牌自动刷新：请求撞到 401 时自动调用 `/v1/auth/refresh` 换新令牌并重试一次（并发场景先比对当前令牌，避免重复刷新）；刷新失败才维持原报错行为；Android 单元测试 33 → 55 项。

## [1.0.1] - 2027-01-01

安全与体验修复版，不改动端到端加密协议与数据格式。后端测试 18 → 26 项，Android 单元测试 13 → 28 项，CI 增加 Android Lint。

### 修复

- 服务端配对状态机：同一账号不能同时加入两个配对码（409 `pending_exists`）；已配对账号不能再进入新配对；待确认方不能另建配对码；配对建立后重复确认幂等返回 `active` 与 `pair_id`；`pairs` 增加触发器保证同一账号只有一条 active 配对；
- 服务端健壮性：统一 `ciphertext` 与 `self_ciphertext` 上限（长文本不再出现「永远发送中」）；请求体超过 8 MB 返回 413；媒体上传流式读取时即拦截超过 2 MB 的请求；注册并发冲突映射 409；媒体幂等命中校验配对归属；登录/注册/刷新/配对接口按 IP 限流（429 `rate_limited`）；
- 客户端退出登录：调用 `POST /v1/auth/logout` 撤销会话，并清理本机信封、媒体缓存、相册元数据、草稿、发件箱与 Debug 抓包文件；退出前弹出二次确认；
- 客户端设置与导航：主题切换即时生效；系统返回键在照片详情回到相册、其他 Tab 回到「我们」；Tab、照片详情与分页状态改为可保存状态；
- 客户端安全：恢复助记词先比对公钥再写入封装文件；身份文件原子写入并在损坏时给出提示；会话令牌与发件箱中的一次性文件密钥改由 AndroidKeyStore AES-GCM 封装落盘；Debug 抓包对 `password` / `token` / `refresh_token` 脱敏；配对表情由 5 个增至 6 个并改用拒绝采样；
- 客户端功能：已读回执按上界标记，批量到达时不再漏标；发件箱 4xx 永久失败标为「发送失败，点击重试」且不阻塞后续消息；相册增加「已隐藏」筛选与取消隐藏（提示仅本机隐藏）；导出到系统相册兼容 Android 8–9 并捕获异常；图片压缩超过 2 MB 时拒绝并提示，补齐 EXIF 镜像方向；
- 部署：移除未使用的管理后台容器、`/admin/health` 与 `AERIE_ADMIN_*` 配置；Dockerfile 以 uid 1000 运行；Caddy 示例增加请求体上限；Compose 明确单实例运行。

### 加固

- Release 开启 R8 混淆与资源收缩（`isMinifyEnabled` / `isShrinkResources`），keep 规则覆盖 Retrofit、OkHttp 与 Tink 的反射路径，正式包体积与逆向成本同步下降；
- 抓包拦截器（`NetworkCapture`）、相册种子（`DebugAlbumSeeder`）与测试图片入口全部移入 debug 源集，main 仅保留 `DebugTools` 接缝，Release 字节码中不再存在调试代码；
- 新增启动完整性自检（`core/security/IntegrityCheck`）：比对安装包签名证书 SHA-256 与内嵌指纹，重打包的假包拒绝启动；
- Android 单元测试 28 → 33 项（新增指纹归一化与比对逻辑测试）。

### 变更

- `/v1/health` 仅返回 `{"ok":true}`，不再暴露版本号与迁移数；
- Android `versionName` 1.0.1（`versionCode` 2），服务端 `__version__` 1.0.1；配对表情数量变化只影响配对核对展示，不影响已配对关系与历史密文解密；
- 通道与文档：README、ARCHITECTURE、SECURITY_AND_PRIVACY、DESIGN_SYSTEM、TESTING_AND_ACCEPTANCE、STAGE1_MANUAL_ACCEPTANCE、RELEASE_SIGNING 按 1.0.1 代码逐条对账；对比度按 WCAG 重新校准（浅色主色 `#9F5149`、次要文字 `#6E625C`、深色错误 `#E07A72`）。

### 移除

- 模拟器端到端验收相关文档与脚本（1.0.0 前已按维护者决定移除）：`docs/E2E_REPORT.md` 等历史链接改为文字说明，运行记录保留在 [docs/TESTING_AND_ACCEPTANCE.md](docs/TESTING_AND_ACCEPTANCE.md) 附录 A；
- 源文件版权行与 SPDX 标识统一（该条原本记在 Unreleased，随 1.0.1 归档）；
- README 界面预览与 `docs/screenshots/` 保持移除状态。

[1.0.1]: https://github.com/xiaoyu-hue/qian-aerie/releases/tag/v1.0.1

## [1.0.0] - 2027-01-01

首个正式开源版本。本版本包含阶段 1（配对、端到端加密、换机恢复）与阶段 2（消息、离线发图、乐观更新、共享相册、拍照、收藏、分页）已验收的全部能力。阶段 3（位置共享、桌面小组件、无内容推送）与阶段 4（应用锁、数据导出、真机无障碍走查）尚未交付，列在 README 的路线图中，不在本版本范围。

### 新增

- 开源许可：项目代码采用 Apache License 2.0（根目录 `LICENSE`），项目文档采用 CC BY 4.0（`docs/LICENSE`），第三方组件、依赖与参考项目声明见 `NOTICE`；
- 新增 `SECURITY.md`（漏洞披露政策）与 `CODE_OF_CONDUCT.md`（行为准则），重写 `CONTRIBUTING.md`（许可约定、本地检查与文档规范）；
- 重写 `README.md`：项目定位、特性、安全与加密模型、架构、快速开始、部署、测试与验收、版本路线图、第三方依赖清单与致谢；
- 正式签名：release 包使用正式 keystore 签名，`apksigner` 校验通过，APK 随 GitHub Release `v1.0.0` 发布；签名材料由维护者离线保管，仓库与文档不包含 keystore 与口令；
- Android 与服务端版本号由 `0.1.0` 更新为 `1.0.0`（Android `versionCode` 保持 1；服务端 `/v1/health` 返回 `version: 1.0.0`）。

### 变更

- `docs/RELEASE_SIGNING.md` 补充正式签名证书信息与「keystore 不入库」约定；
- `docs/IMPLEMENTATION_PLAN.md` 对齐版本路线图：原计划中列为 v1.0 的阶段 3–4 能力顺延为 1.1 / 1.2，1.0.0 以阶段 1–2 的已验收能力为准；
- 许可表述统一：移除旧 README 中「MIT 许可」与尚未内置的字体授权说明，当前版本使用系统字体，未随包分发第三方字体。

[1.0.0]: https://github.com/xiaoyu-hue/qian-aerie/releases/tag/v1.0.0

## [0.6.0-stage2-review-gaps] - 2026-12-31

验收清单剩余缺口补齐（签名配置、共享元素返回原位、2000 张分页与滚动、拍照入口、应用层抓包），模拟器自动验收通过（run `52994943825`，提交 `cc5832b`，Android 15 模拟器，14 分 30 秒，24 项断言 `ok: true`，乐观上屏 59 ms），（历史 E2E 报告已随流水线移除）。

- 正式签名：`android/app/build.gradle.kts` 的 release 改为从 `~/.gradle/gradle.properties` 或环境变量读取 keystore（`AERIE_KEYSTORE_PATH`/`AERIE_KEYSTORE_PASSWORD`/`AERIE_KEY_ALIAS`，别名默认 `qian.app`）；未配置产出未签名包并提示，配置错误直接报错；应用 ID 仍为 `app.aerie.qian`；新增 [docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md)（keystore 本体尚未生成，需本机生成并离线备份两份）；
- 修复相册分页在 120 张后停止：`AlbumGrid` 的 `LaunchedEffect` 闭包捕获旧 `shownCount`，改用 `rememberUpdatedState`，分页可连续增长（本轮 60 → 300）；
- 修复从详情返回后相册回到顶部：`gridState` 与分页计数提升到 `AerieShell`，E2E 以 `album_first_visible` 断言返回前后一致（334）；
- 2000 张首次进入相册不再阻塞主线程：条目解密改到 IO 线程（`produceState`），加载中显示「加载中…」；条目结果按信封数/最后 id/收藏/隐藏/媒体文件数缓存；
- 新增 Debug 专用入口「生成 2000 张测试照片」（仅 Debug 渲染，负 id 信封不抬高增量游标，重复注入前清理）与相册位置打点；
- 新增 Debug 应用层抓包：OkHttp 拦截器把实际收发报文写入 `network_capture.jsonl`，E2E 校验全部 `https://`、无测试文本与 JPEG 特征（本轮 A 52 条、B 34 条）；
- E2E 新增：拍照入口走通（系统相机，相册 2 → 3）、2000 张分页/滚动帧率/返回原位；总断言 21 → 24 项；
- 文档：验收清单回填至可验证状态（仅剩签名 keystore 本体待你本地生成、内存峰值未采、真机项留阶段 3）；E2E 报告、自动化说明、README 同步。

## [0.5.2-acceptance-gaps] - 2026-12-31

阶段 1–2 验收清单缺口补齐，模拟器自动验收通过（run `52970043406`，提交 `72b59f1`，Android 15 模拟器，10 分 42 秒，21 项断言 `ok: true`，乐观上屏 30 ms），（历史 E2E 报告已随流水线移除）。

- 修复配对码错误计数：原先输错配对码时服务端查不到对应的码，`attempts` 不会累加，「连错 5 次失效」实际不生效；现改为错误尝试计入当前最新待用配对码，累计 5 次即删除该码，必须重新生成；成功绑定不再累加；
- 后端测试 13 → 18 项：新增 `server/tests/test_pair_rules.py`（配对码 15 分钟过期、连错 5 次作废且重新生成后可配对、双方确认后才写入 `pairs`、未知 `schema_version` 被拒、篡改对方公钥后派生表情不一致且不配对）；修正阶段 1 一条恒不等、实际无效的公钥替换断言；
- Android 单测 10 → 13 项：同明文两次密文不同且篡改封装区首字节失败、AAD 四个字段逐一绑定、错误私钥失败且异常不含明文；
- 护栏：`scripts/check_guardrails.py` 覆盖 `server/tests` 的体量与函数长度（顺带拆了一个超 60 行的旧测试函数），新增产品源码硬编码扫描（固定域名、`@example.com`、测试口令、私钥标记），310 行测试文件探针确认会被拦下；
- 自动验收新增第 21 项「服务端日志零明文」；验收清单回填至可验证状态：阶段 0 除签名 keystore 外全部有据，阶段 1 加密单测 10 项全过，阶段 2 未验项只剩「有定位」（阶段 3）、共享元素转场连续性与 2000 张真机滚动、系统相机入口，以及需第三方抓包工具的另一条；
- 仍待你确认：正式签名 keystore 未在仓库与工作区找到，需确认是否已在你本地生成并做离线备份。

## [0.5.1-stage2-e2e-passed] - 2026-12-31

阶段 2 收尾的模拟器自动验收通过（run `52956081659`，提交 `3cfe9d8`，Android 15 模拟器，12 分 40 秒，`ok: true`，乐观上屏 51 ms），（历史 E2E 报告已随流水线移除）。

- 验收断言 20 项：注册与配对、5 表情确认、24 词备份额外复述、空态、双向密文、2 分钟内撤回、图片加密收发、相册网格与详情、断网 10 条文字与 1 张图并带乐观上屏计时、恢复网络后按序送达且无重复、服务端不可达的重试、关闭已读回执后无 `kind=read`、收藏/收藏筛选/隐藏/导出、深色与 200% 字号截图归档、服务端明文零命中、卸载重装 24 词恢复文字与图片、KeyStore 降级路径；
- 验收过程发现并修复的应用缺陷：发件箱同 `client_msg_id` 清理误删 `media` 信封（改为按类型精确删除）、信封存储读-改-写并发覆盖（改原子写并串行化）、补发跳过退避条目导致乱序（改严格先进先出）、回执被渲染成消息气泡（只渲染 `text` 与 `media`）、每次发送重复解密历史（加明文缓存）、相册月份把秒当毫秒显示「1970年1月」（`createdAt * 1000`）、详情页底部按钮被导航栏遮挡（补系统栏内边距）、新消息不贴底与刷新锚点乱跳（底贴策略）、详情返回丢筛选（状态提升到外壳）；
- 验收脚本与 CI 修正：ADBKeyboard 广播竞态（回读重试）、Compose 开关无 `checked` 属性（按内容描述点按）、`isKeyboardShown` 返回布尔而非字典、模拟器换用不含 GMS 的 `default` 镜像并加 3 GB 内存、切换深色与字号后重建 Appium 会话、恢复历史先确认最新消息再回顶核对最早两条；
- 修复后 `python3 scripts/check_guardrails.py`、Android 10 项单测、后端 13 项测试与 `assembleRelease` 均通过。

仍未做、归入阶段 3：相册「有定位」筛选（依赖位置数据源）、拍照链路的自动化、2000 张照片规模流畅度与厂商 ROM 实测、深色与 200% 字号截图的人工复核。

## [0.5.0-stage2-cleanup] - 2026-12-31

阶段 2 收尾：补齐上一版明确标注「未做满」的项目，全部纳入模拟器自动验收；「有定位」筛选确认依赖阶段 3 的位置数据源，随阶段 3 一并交付。

- 离线发图：发图改为本地加密落盘并进发件箱（`media_upload` 条目，密文字节暂存应用沙箱、一次性文件密钥随发件箱保存），联网后先传密文再发 `media` 信封；服务端媒体上传本就按 `client_msg_id` 幂等，断网重试不会产生重复文件；
- 乐观更新：发文字先本地加密入队并立即上屏（logcat 打点 `optimistic_insert`），网络补发放后台协程，慢网不再拖住气泡；自动验收断言断网下上屏 ≤ 100 ms；
- 相册分页：`ALBUM_PAGE_SIZE = 60`，滚动接近末尾再加载下一页；分页切片抽成纯函数 `albumPageSlice` 并新增 3 项单测（跨页累加一致、尾页越界安全、跨页分组稳定）；
- 共享元素转场：`SharedTransitionLayout` 接管相册网格 ↔ 图片详情，替换原先的淡入淡出；任一侧拿不到转场作用域时退化为普通图片；
- 拍照入口：`TakePicture` + FileProvider（仅暴露 `captures/` 目录），聊天页新增「拍照」按钮，相册空态「拍第一张」改为直接唤起相机；
- 收藏到时刻：长按图片消息新增「收藏到时刻」，与相册收藏共用同一份收藏表；
- 等宽数字：月份标题、日期分隔、首页天数统一使用 `tnum` 字体特性；
- 自动验收从 10 项扩到 18 项：新增空态、断网 10 条文字与 1 张图按序送达且服务端无重复、乐观上屏计时、服务端不可达的红色重试入口与点击重试、关闭已读回执后不再产生 `kind=read` 信封、收藏/收藏筛选/隐藏/导出、深色模式与 200% 字号截图归档（供人工复核截断）；
- 验证：后端 13 项、Android 10 项单测、护栏检查通过；模拟器验收结果见 `docs/E2E_REPORT.md`（已随流水线移除）。

仍未做、归入阶段 3：相册「有定位」筛选（需要阶段 3 的位置数据源，当前压缩链路不保留 EXIF 定位）、2000 张滚动流畅度与厂商 ROM 的真机实测。

## [0.4.0-stage2] - 2026-12-31

阶段 2「消息与时刻」完成，模拟器端到端验收 10 项断言全部通过（run `52871373369`，Android 15 模拟器，7 分 47 秒，`ok: true`），（历史 E2E 报告已随流水线移除）。

- 后端：`/v1/media` 密文文件上传与下载（2 MB 单文件上限、2 GB 配对配额、幂等键、随机 `.bin` 文件名、仅配对成员可访问、不解析文件内容）；`media_blobs` 增加幂等键；信封支持 `media` / `recall` / `read`；新增 3 项测试（含 HTTP 越权与密文隔离）；
- Android 图片：长边 ≤1600 px、JPEG 质量 82、EXIF 方向校正；一次性文件密钥 AES-256-GCM 加密文件，密钥与元数据由 HPKE 信封保护；本地明文缓存仅存于应用沙箱，支持导出到系统相册；Coil 2.7.0 加载缩略图；
- 聊天：时间分隔、已送达/已读回执（可关闭、去重）、2 分钟内撤回、长按复制与撤回、失败重试、输入草稿持久化、离线横幅、乐观更新与发送中状态；
- 相册与骨架：两列网格按月分组、全部/收藏筛选、详情进出与收藏/隐藏/导出；首页天数、3 个快捷动作；设置页显示邮箱、恢复密钥状态、已读回执开关、明暗主题切换与加密边界说明；设计系统组件 `AeriePill` / `AerieSectionTitle` / `AerieEmptyState`；
- 依赖新增：exifinterface 1.4.2、coil-compose 2.7.0；启用 `BuildConfig` 仅用于 Debug 测试图片入口（Release 不含该资源与文案）；
- 验证：后端 13 项、Android 7 项、模拟器 10 项端到端验收全部通过；Debug/Release 构建、安全边界、护栏与命名约束检查通过。

未完成、留到阶段 3：位置共享与桌面小组件、离线发图、相册「有定位」筛选、2000 张大图分页与深色/200% 字号实机观感验收。

## [0.3.0-stage1-e2e-passed] - 2026-12-30

阶段 1 的 GitHub Actions 模拟器端到端验收全部通过（run `52862792285`，Android 15 模拟器，8 分 31 秒，7 项断言 `ok: true`），（历史 E2E 报告已随流水线移除）。

模拟器实跑暴露并修复的真实应用问题：

- `AerieClient` 补齐 `converter-scalars:3.0.0` 与 `ScalarsConverterFactory`，修复 Retrofit 3 无法解析 `Response<String>`；
- `KeyStoreVault.seal` 改用 AndroidKeyStore 系统生成的 IV，修复 `Caller-provided IV not permitted`；
- `PairUseCase.confirm` 对 `waiting_peer` 不再抛异常，新增 `awaitPair` 轮询 `/v1/pair/state`，避免先点确认的一方卡死；
- `RecoveryUseCase.restore` 对错误助记词统一给出可读提示；

流水线与脚本修复：补齐 `run_e2e.py` 主入口（消除 CI 假通过）、等待输入法服务注册、修正 A/B 配对发起方切换顺序、对 UI XML 表情做 HTML 实体解码、给 `confirm_both` 增加页面诊断。

验证：后端 10 项、Android 6 项、模拟器 7 项端到端验收全部通过；护栏与命名约束检查通过。厂商真机差异与后台保活仍留待阶段 3 验证。

## [0.2.2-e2e-pipeline] - 2026-12-29

接入无需物理手机的 GitHub Actions 模拟器全自动验收流水线（`.github/workflows/e2e.yml`）。

- 本地 HTTPS 闭环：`scripts/e2e/generate_certs.py` 运行时临时生成 CA 与服务器证书（SAN 含 `127.0.0.1`、`10.0.2.2`），私钥不入库；`src/debug/` 新增仅 Debug 生效的 `network_security_config.xml` 与占位公开证书，Release 不含该配置与资源；
- 自动化验收：`scripts/e2e/run_e2e.py` 用单 Appium 会话 + `activate_app` 切换双包名实例，配合 ADBKeyBoard 中文输入，自动完成注册、配对、5 表情、24 词备份、双向密文、服务端明文零命中、卸载重装恢复与 KeyStore 路径检查，输出 `e2e_report.json`；
- 文档与校验：新增 `docs/AUTOMATED_E2E.md` 并同步 README；
- 本地验证结果：证书链与 SAN 校验通过；临时证书下 HTTPS 后端健康检查 200、未信任 CA 被拒绝；Debug/Release APK 均构建成功，Release 不含 `networkSecurityConfig` 与 `debug_cas`；两份脚本 `py_compile`、工作流 YAML 解析与护栏检查均通过。

模拟器实跑须在推送后由 GitHub Actions 执行；当前沙箱无 KVM 与系统镜像，未在本地运行模拟器部分。

## [0.2.1-stage1-complete] - 2026-12-29

补齐阶段 1 验收表剩余的代码缺口：恢复密钥备份与换机恢复、SSE 客户端订阅、断网待发队列与明文检索核验。

- 后端：迁移 `0003_recovery_backup.sql`（`recovery_backups` 表与 `envelopes.self_ciphertext`）、`PUT/GET /v1/keys/backup`（只存助记词加密后的私钥副本，身份公钥不一致时返回 409）、`/v1/pair/state` 在已配对时附 `peer_public_key`；SSE 改为流开始前短连接鉴权，不再占用 SQLite 句柄；SQLite 连接允许依赖生成器跨线程交接；
- Android：恢复密钥云端备份（复述校验后自动上传）与「24 词恢复身份与历史」入口、`EventStream` SSE 订阅与 1s→30s 指数退避重连（保留 30 秒兜底轮询）、`Outbox` 纯密文待发队列与 `OutboxWorker` 网络约束重试、发送乐观更新与「发送中」状态；自留密文使换机后能还原自己发过的消息；新增 WorkManager 2.12.0；
- 文档与 CI：同步 `ARCHITECTURE.md`（表结构、6.3 信封格式、接口契约、ADR-013/014）与 `SECURITY_AND_PRIVACY.md`（换机恢复流程）；CI 增加 Android 单元测试；
- 真机验收辅助：新增测试实例构建开关 `-PaerieTestInstance=b`（独立包名 `app.aerie.qian.b` 与桌面名「栖安 B」，正式包不受影响）、单手机验收指引 `docs/STAGE1_MANUAL_ACCEPTANCE.md`、自留密文换机还原链路单元测试 `RecoveryTimelineTest`；`.gitignore` 忽略 `/artifacts/` 测试包输出；
- 验证：后端 `unittest` 10 项通过（含双设备端到端配对、5 表情、SSE 事件、密文与明文检索、自留密文、恢复备份冲突、重传幂等、SSE 连接释放）；Android `testDebugUnitTest` 6 项通过；双实例 Debug APK 构建通过；护栏检查通过。

仍需在真机完成：两台 Android 设备配对与互发消息、Android KeyStore 路径实测结论、弱网与锁屏送达体验。

## [0.2.0-stage1] - 2026-12-28

阶段 1：配对与加密内核。除 README 的来源说明外，项目文档与代码统一使用「栖安 · Aerie」，不再出现旧名。

- 后端：账号注册/登录/刷新/退出（PBKDF2-SHA256，210000 次迭代）、配对码与公钥槽、5 表情双方确认、密文信封提交与 `since` 增量拉取、SSE 单进程事件总线；写用例返回前显式提交事务；
- Android：Tink HPKE（`DHKEM_X25519_HKDF_SHA256 + HKDF_SHA256 + AES_256_GCM`）、KeyStore AES-GCM 封装身份私钥、5 表情带外确认、BIP39 24 词恢复密钥与私钥封装、Retrofit/OkHttp 仅 HTTPS 客户端、密文信封本地存储、注册/登录/配对/文字聊天最小界面；
- 依赖新增：Tink 1.24.0、Retrofit 3.0.0、OkHttp 5.5.1、Kotlinx Coroutines 1.11.0、JUnit 4.13.2；内置 BIP39 2048 词标准表；
- 架构决策：新增 ADR-009/011/012，阶段 1 用手动 `AppContainer` 与密文文件存储，暂不引入 Room/Hilt/KSP（KSP 2.3.16 与 Kotlin 2.5.0 不匹配）。

验证结果：
- 后端 `unittest` 5 项通过（启动校验、健康检查、账号流程、配对与信封幂等、取消配对）；
- Android `testDebugUnitTest` 4 项通过（密钥生成、HPKE 往返与 AAD 篡改拒绝、5 表情对称性与公钥替换检测、24 词恢复密钥与私钥封装）；
- `./gradlew assembleDebug` 成功，APK 15 MB；`scripts/check_guardrails.py` 通过。

阶段 1 本版遗留项已在 `0.2.1-stage1-complete` 补齐（双机真机联调除外）。

## [0.1.0-stage0] - 2026-12-28

阶段 0：地基与规范。

- 建立独立私有仓库与七份设计文档，明确与 `haoche-eonest` 及其他参照项目的关系；
- 后端骨架：FastAPI 应用装配、环境变量启动校验、`0001_init.sql` 顺序迁移、`/v1/health` 与 `/admin/health`、精确依赖锁文件、Docker Compose 双服务（管理后台仅绑定回环地址）与 Caddy 反代示例；
- Android 骨架：单 Gradle 模块、三层设计令牌（明暗两套）、空白首页与 4 Tab 导航壳、最小权限清单与矢量自适应图标；
- 工程护栏：源码体量与禁止项检查、CI 工作流、开发约定；
- 实测锁定版本：Gradle 9.8.2、AGP 9.5.3、Kotlin 2.5.0、Compose BOM 2026.12.00、compileSdk 37.2（AGP DSL 为 `compileSdk = 37` + `compileSdkMinor = 2`）、FastAPI 0.169.1、Uvicorn 0.58.0（详见 `android/gradle/libs.versions.toml` 与 `server/requirements.lock`）。

阶段 0 实测记录：
- AGP 9.0 起内置 Kotlin 支持，已移除 `org.jetbrains.kotlin.android` 插件与 `kotlinOptions` 块；
- 最新 Compose / Core 依赖要求 compileSdk 37.1 以上，已安装 Android Platform 37.2 并启用 `compileSdkMinor`；
- 构建使用独立 Gradle 用户目录，避开沙箱预置且语法有误的全局 `init.gradle`，直连 Google Maven 与 Maven Central。

验证结果：
- `./gradlew assembleDebug` 成功，产出 `app-debug.apk`（13 MB，`app.aerie.qian`，minSdk 26，targetSdk 36，仅 `INTERNET` 权限）；
- 后端 `unittest` 2 项通过（启动校验、健康检查与迁移应用）；
- `docker compose config` 通过，管理后台仅绑定 `127.0.0.1:8001`；
- `scripts/check_guardrails.py` 通过。
