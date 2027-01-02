# 栖安 · Aerie 架构设计文档

| 项 | 值 |
|---|---|
| 文档版本 | 1.5.0 |
| 日期 | 2027-01-02 |
| 状态 | 已按 1.5.0 代码核对；未实现或顺延的部分标注「计划」或「未实现」 |
| 适用范围 | Android 客户端 v1.5.0、单进程后端 v1.5.0、构建与部署 |

---

## 1. 架构目标与硬约束

架构只服务于四件事：内容对服务器不可读、两台手机离线也能用、单人能长期维护、每个文件都短到能直接读懂。

由此产生四条硬约束，实施时不得突破：

1. **分层单向依赖**：展示层不直接访问网络客户端、偏好与存储对象，数据层不反向引用界面；页面层经 `AppContainer` 门面与用例访问，由护栏 `check_layers` 强制（1.2.0 完成回收）。
2. **模块化但不碎片化**：Android 使用单个 Gradle 应用模块，内部按功能分包；后端使用单个 FastAPI 进程，内部按职责分包。不拆多模块、不拆微服务。
3. **文件体量护栏**：单个源码文件 ≤ 300 行，Python 函数 ≤ 60 行；Kotlin 函数长度暂未纳入自动检查。单个 SQL 迁移文件只做一件事。CI 中执行体量检查，超限即失败。
4. **不做超出两人规模的基础设施**：不引入消息队列、Redis、Kubernetes、服务网格、CRDT 引擎、完整 Signal 协议栈、服务端搜索或内容审核。

服务器在协议中的角色是**密文信封中转与存储，加无内容通知**。它不持有解密密钥，因此也无法提供「服务端全文检索」「网页版查看聊天」这类能力；这不是缺陷，是设计前提。

## 2. 总体结构

```
┌──────────────────────────────┐        ┌────────────────────────────────┐
│ Android 客户端（Kotlin）      │        │ 推送服务（1.2 计划，尚未接入）    │
│  Compose feature/*           │        └────────────────────────────────┘
│  domain/* 用例 + core/*       │
│  crypto / network / storage   │   HTTPS / Bearer（仅密文）
│  本地存储：SQLite / KeyStore  │ ──────────────────────────────────┐
└──────────────────────────────┘                                    ▼
                                       ┌──────────────────────────────────┐
                                       │ 单进程后端 FastAPI + SQLite(WAL)  │
                                       │ interfaces → application →        │
                                       │ domain ← infrastructure          │
                                       │ 无管理后台；事件总线在进程内存      │
                                       └───────────────┬──────────────────┘
                                                       │
                                             ┌─────────▼─────────┐
                                             │ 单一数据目录 /data │
                                             │ db + 密文 blob     │
                                             └───────────────────┘
```

端到端边界：离开设备的所有字节一律为密文（密文信封、密文媒体文件、恢复密钥封装副本）。本机解密后的图片缓存（`files/media`）、拍照临时文件（`files/captures`）与待上传图片密文位于应用沙箱，属明文或密文落盘，见 ADR-009 及安全文档；客户端不使用 Room，消息信封、离线发件箱与相册收藏/隐藏存于原生 SQLite（`aerie.db`，1.2.0 起），密钥封装存于 `AndroidKeyStore`，偏好存于 `SharedPreferences`。

## 3. Android 客户端分层与目录

### 3.1 分层职责

| 层 | 当前职责（1.2.0） | 允许依赖 | 与设计目标的差异 |
|---|---|---|---|
| `feature/*` | Compose 页面、导航、交互反馈；`feature/widgets` 为 Glance 小组件与刷新工具；文案取 `strings.xml`，间距/字号用 `AerieSpacing` / `AerieSizes` / `AerieFontSizes` | `domain`、容器门面 `AppContainer` | 已按 1.2.0 回收：页面层不直接访问网络客户端、偏好与存储对象，由护栏 `check_layers` 强制；1.3.0 新增 `feature/security/LockScreen` 与 `feature/settings` 安全分组；1.4.0 新增 `feature/location` 与设置页位置共享分组 |
| `domain/usecase` | 用例与业务规则 | `core`、`kotlinx.coroutines` | 直接依赖 Android 存储与网络封装，不是纯 Kotlin |
| `data` | WorkManager 发件箱补传 | `core`、`domain` | 目前仅 `OutboxWorker` |
| `core` | 加密、网络、存储、媒体、设计系统 | 同层内部有限互引 | 无反向依赖 `feature` |
| `ui` | 应用外壳、底部导航与返回键处理 | `feature`、容器门面 | — |

依赖注入使用手写 `AppContainer`，本地存储使用原生 `SQLiteOpenHelper`，未引入 Hilt 与 Room（见 ADR-011）；容器对外提供门面（`signedIn`/`paired`/`serverUrl`/`email`/`recoveryBackedUp`/`readReceipts`/`chatDraft`/`lastReadMsgId`/`hasLocalMedia`/`eventStream`）与 `dissolvePair`/`wipeAccount`/`exportBackup`/`wipeSummary` 方法；界面文案集中在 `res/values/strings.xml`（Compose 用 `stringResource`，非 Composable 回调用 `LocalResources.current`，Glance 用 `context.getString`），领域层只返回结构化结果（如 `ContactAgo`），不拼接展示文案。

### 3.2 目录结构

```
android/
├── build.gradle.kts
├── gradle/libs.versions.toml        # 依赖版本唯一真源
└── app/
    ├── build.gradle.kts             # 签名、buildTypes、版本号
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   └── java/app/aerie/qian/
        │       ├── AerieApp.kt / AppContainer.kt / MainActivity.kt
        │       ├── core/
        │       │   ├── backup/       BackupFormat（.aeriebackup 加密容器与读回校验）
        │       │   ├── security/     IntegrityCheck（签名校验）/ AppLock（应用锁状态机：PIN 封装、冷却、锁定流）
        │       │   ├── crypto/       HpkeCipher / IdentityKey / KeyStoreVault / MediaCipher /
        │       │   │                 PairingVerifier / RecoveryCipher / RecoveryPhrase / Bip39Words
        │       │   ├── designsystem/ Color / Type / Shape / Motion / Theme / component/Components.kt
        │       │   ├── location/     LocationModel / TileMath / LocationPermissions / LocationSampler / LocationShareService
        │       │   ├── media/        Capture / ImageCompressor / MediaExporter / MediaMetadata
        │       │   ├── network/      AerieApi / AerieClient / EventStream / Json / Redaction
        │       │   ├── debug/       DebugTools 接缝（实现在 debug 源集）
        │       │   ├── security/    IntegrityCheck（启动签名指纹校验，防重打包）/ PowSolver
        │       │   ├── storage/      AerieDatabase（SQLiteOpenHelper）/ AlbumStore / AnniversaryStore /
        │       │   │                 EnvelopeStore / MediaStore / Outbox / Preferences
        │       │   └── ErrorMessage.kt
        │       ├── data/OutboxWorker.kt
        │       ├── domain/usecase/   AuthUseCase / PairUseCase / RecoveryUseCase / MessageUseCase /
        │       │                     MediaMessageUseCase / AlbumUseCase / AnniversaryUseCase / ExportUseCase /
        │       │                     ChatModels / OutboxProjection / PlainCache / LocationUseCase
        │       ├── feature/security/ LockScreen（解锁页：生物识别优先 + PIN 兜底）
        │       ├── feature/location/ TileMap（自绘瓦片地图）/ LocationDetailScreen（位置详情）
        │       ├── feature/          auth / pairing / home / chat / album / settings / widgets
        │       └── ui/AerieShell.kt
        ├── debug/                   调试源集：DebugAerieApp / RealDebugTools / NetworkCapture /
        │                            DebugAlbumSeeder 与调试资源（不进入 Release）
        └── test/                    单元测试（150 项，含 Robolectric Compose 界面测试与 Roborazzi 视觉基线）
            （test/roborazzi-baseline/  11 张视觉基线截图，随仓库管理）
```

说明：1.0.1 起调试类全部位于 debug 源集，main 仅保留 `DebugTools` 接缝；Release 开启 R8 混淆 + 资源收缩（keep 规则见 `app/proguard-rules.pro`），`MainActivity` 启动时做签名指纹校验防重打包。1.1.0 起 `feature/widgets` 提供 3 个 Glance 小组件（`DaysTogetherWidget` / `PeerStatusWidget` / `QuickHeartWidget`）与 `WidgetRefresh.refreshWidgets`；`core/media/Capture` 统一拍照 URI 与临时文件清理。1.2.0 新增 `core/storage/AerieDatabase` 与 `core/backup/BackupFormat`，`feature/settings` 增加数据与关系分组（导出加密备份、解除配对、彻底清除）。1.3.0 新增 `core/security/AppLock`（应用锁状态机）与 `feature/security/LockScreen`（解锁页），`feature/settings` 增加安全分组（应用锁开关、修改 PIN、最近任务遮罩），`MainActivity` 改为 `FragmentActivity` 以支持 `BiometricPrompt` 并在 `onStop`/`onResume` 驱动锁定与 `FLAG_SECURE`。1.4.0 新增 `core/location`（位置模型、粗化与免打扰、瓦片投影、前台服务与一次性采样）、`domain/usecase/LocationUseCase`、`feature/location`（自绘瓦片地图与位置详情）、`feature/settings/LocationSection` 与 `PlacesSection`，服务端新增 `presence_routes.py` 与 `presence_service.py`。1.5.0 新增 `core/backup/BackupReader`（流式读取条目并 `finish()` 验证 GCM 标记）、`domain/usecase/ImportUseCase`（先校验身份公钥与完整性，再合并去重）、`feature/settings/BackupImportSection` 与 `core/security/CrashLog`（仅本机脱敏崩溃日志）。无通知模块、无独立 `domain/model` 与 `di/` 包。

**反例对照**：原项目 `MainActivity.java` 1522 行同时负责 WebView、相机、定位、通知、小组件与文件保存；栖安把对应职责拆到 `feature/*` 与 `core/*`，`MainActivity.kt` 预期不超过 60 行。

## 4. 后端分层与目录

### 4.1 分层职责

| 层 | 职责 | 说明 |
|---|---|---|
| `interfaces` | HTTP 路由、请求参数校验、状态码映射 | 不含业务判断，只做输入边界 |
| `application` | 用例服务（注册、配对、投递、同步） | 编排领域对象与端口 |
| `domain` | 实体与不变量（配对只能两人、信封幂等键唯一） | 纯 Python，不导入 FastAPI 或 sqlite3 |
| `infrastructure` | SQLite 实现、密文文件存储、安全工具、内存事件总线 | 无 JPush 客户端（1.2 计划） |
| `config` | 环境变量解析与启动校验 | 数据库/密文/日志路径、`AERIE_ENDPOINT`、限流开关、媒体总量上限、注册门禁（`AERIE_REGISTRATION_MODE`/`AERIE_INVITE_CODE`）、PoW（`AERIE_POW_ENABLED`/`AERIE_POW_SECRET`）；无必填管理口令 |

这是轻量分层，不是完整 DDD：不引入聚合根、领域事件总线、CQRS 等重型概念。两人规模下，一个 6–10 张表的 SQLite 库不需要这些。

### 4.2 目录结构

```
server/
├── Dockerfile                       # 非 root（uid 1000）；基础镜像固定到多架构索引 digest
├── requirements.lock                # 精确版本锁定
├── docker-compose.yml               # 单 API 容器，127.0.0.1:8000，资源/权限/日志加固
├── .env.example                     # 环境变量模板（含限流、注册门禁、PoW、配额、代理信任）
├── Caddyfile.example                # HTTPS 反代、安全响应头与请求体上限
└── aerie/
    ├── main.py / config.py / __init__.py
    ├── interfaces/
    │   ├── deps.py / errors.py / body_limit.py / rate_limit.py
    │   ├── auth_routes.py / pair_routes.py / envelope_routes.py
    │   ├── media_routes.py / event_routes.py / recovery_routes.py
    │   ├── presence_routes.py / account_routes.py / health_routes.py
    ├── application/
    │   ├── auth_service.py / pair_service.py / envelope_service.py
    │   ├── media_service.py / recovery_service.py / pow_service.py / account_service.py / presence_service.py
    ├── domain/rules.py
    └── infrastructure/
        ├── event_bus.py / security.py
        └── sqlite/
            ├── connection.py / accounts.py / pairs.py / envelopes.py
            ├── media_blobs.py / recovery_backups.py / presence.py
            └── migrations/0001_init.sql … 0006_presence.sql
```

`data/` 运行期目录包含 `aerie.db`、`blob/`、`logs/`，整体打包即完整备份。所有上传内容在服务端只按不透明字节处理，不判断文件类型、不生成缩略图、不做图片转码。`tests/` 含 93 项后端单元测试（`envpatch.py` 负责测试环境变量快照与恢复）。

## 5. 数据模型

### 5.1 SQLite 表结构（0001–0005 迁移摘要）

迁移按顺序执行：`0001_init.sql` 建表，`0002_pair_pending.sql` 为 `pair_codes` 增加申请人与确认标记，`0003_recovery_backup.sql` 增加恢复备份表与 `envelopes.self_ciphertext`，`0004_pair_uniqueness.sql` 增加触发器保证同一账号同时只有一条 active 配对，`0005_pair_join_attempts.sql` 增加按账号计数的配对码错误表（5 次锁定 15 分钟）。

```sql
CREATE TABLE accounts (
  id            TEXT PRIMARY KEY,
  email         TEXT NOT NULL UNIQUE,
  password_hash TEXT NOT NULL,             -- pbkdf2_sha256$<iter>$<salt>$<dk>
  status        TEXT NOT NULL DEFAULT 'active',
  created_at    INTEGER NOT NULL
);

CREATE TABLE sessions (
  token_hash  TEXT PRIMARY KEY,            -- 只存 SHA-256
  account_id  TEXT NOT NULL REFERENCES accounts(id),
  device_id   TEXT NOT NULL,
  expires_at  INTEGER NOT NULL,
  created_at  INTEGER NOT NULL
);
CREATE INDEX idx_sessions_account ON sessions(account_id);

CREATE TABLE pairs (
  id          TEXT PRIMARY KEY,
  member_a_id TEXT NOT NULL REFERENCES accounts(id),
  member_b_id TEXT NOT NULL REFERENCES accounts(id),
  status      TEXT NOT NULL DEFAULT 'active',
  created_at  INTEGER NOT NULL,
  CHECK (member_a_id <> member_b_id)
);

CREATE TABLE pair_codes (
  code_hash              TEXT PRIMARY KEY, -- 只存哈希
  creator_id             TEXT NOT NULL REFERENCES accounts(id),
  expires_at             INTEGER NOT NULL,
  attempts               INTEGER NOT NULL DEFAULT 0,
  applicant_id           TEXT REFERENCES accounts(id),   -- 0002
  applicant_public_key   TEXT,                            -- 0002
  confirmed_creator      INTEGER NOT NULL DEFAULT 0,      -- 0002
  confirmed_applicant    INTEGER NOT NULL DEFAULT 0       -- 0002
);

CREATE TABLE device_keys (
  account_id  TEXT NOT NULL REFERENCES accounts(id),
  device_id   TEXT NOT NULL,
  public_key  TEXT NOT NULL,               -- Base64 X25519 身份公钥
  created_at  INTEGER NOT NULL,
  revoked_at  INTEGER,
  PRIMARY KEY (account_id, device_id)
);

CREATE TABLE envelopes (
  id              INTEGER PRIMARY KEY AUTOINCREMENT,
  client_msg_id   TEXT NOT NULL,
  pair_id         TEXT NOT NULL REFERENCES pairs(id),
  sender_id       TEXT NOT NULL REFERENCES accounts(id),
  kind            TEXT NOT NULL,           -- text | media | presence | touch | recall | read
  schema_version  INTEGER NOT NULL DEFAULT 1,
  ciphertext      BLOB NOT NULL,           -- Tink HPKE 输出（Base64 存 JSON）
  self_ciphertext BLOB,                    -- 0003：用发送方自己公钥加密的同文副本
  aad             TEXT NOT NULL,
  size_bytes      INTEGER NOT NULL,
  created_at      INTEGER NOT NULL,
  UNIQUE (sender_id, client_msg_id)
);
CREATE INDEX idx_envelopes_pair_id ON envelopes(pair_id, id);

CREATE TABLE recovery_backups (            -- 0003
  account_id          TEXT PRIMARY KEY REFERENCES accounts(id),
  public_key          TEXT NOT NULL,
  wrapped_private_key TEXT NOT NULL,       -- 由 24 词助记词派生的密钥封装，服务端不可解开
  kdf_params          TEXT NOT NULL,
  schema_version      INTEGER NOT NULL DEFAULT 1,
  updated_at          INTEGER NOT NULL
);

CREATE TABLE media_blobs (
  id            TEXT PRIMARY KEY,
  pair_id       TEXT NOT NULL REFERENCES pairs(id),
  owner_id      TEXT NOT NULL REFERENCES accounts(id),
  client_msg_id TEXT NOT NULL,
  file_path     TEXT NOT NULL,             -- 随机文件名，位于 /data/blob/
  size_bytes    INTEGER NOT NULL,
  created_at    INTEGER NOT NULL,
  UNIQUE (owner_id, client_msg_id)
);

CREATE TABLE pair_join_attempts (          -- 0005
  account_id   TEXT PRIMARY KEY REFERENCES accounts(id) ON DELETE CASCADE,
  failures     INTEGER NOT NULL DEFAULT 0,
  locked_until INTEGER NOT NULL DEFAULT 0
);

-- 0004：同一账号同时只能有一条 active 配对（插入/更新前触发器）
CREATE TRIGGER trg_pairs_active_member_insert BEFORE INSERT ON pairs
WHEN NEW.status = 'active' AND EXISTS (
  SELECT 1 FROM pairs WHERE status = 'active'
    AND (member_a_id IN (NEW.member_a_id, NEW.member_b_id)
      OR member_b_id IN (NEW.member_a_id, NEW.member_b_id))
) BEGIN SELECT RAISE(ABORT, 'member_already_paired'); END;
```

`0001_init.sql` 另建有 `sync_cursors`、`push_tokens`、`audit_log` 三张表，当前代码均未读写（游标保存在客户端本地；推送与审计日志未实现，见安全文档）。

### 5.2 设计说明

- `envelopes.ciphertext` 与 `media_blobs` 是服务器能接触的全部业务数据，均为不透明密文字节。
- `UNIQUE(sender_id, client_msg_id)` 实现幂等，客户端断网重传不会产生重复消息。
- `id` 为自增整数，客户端用 `?since=<last_envelope_id>` 做增量拉取，无需服务端维护复杂会话状态。
- 增量游标保存在客户端本地（`EnvelopeStore`），服务端 `sync_cursors` 表未启用；`push_tokens` 与 `audit_log` 同样未启用。
- 不做软删除与多版本历史表：撤回下发一条 `kind=recall` 信封，客户端按原消息 ID 替换展示；服务端密文按规定周期清理即可。

## 6. 端到端加密协议

### 6.1 算法与依赖

| 用途 | 方案 | 说明 |
|---|---|---|
| 密钥协商与封装 | Google Tink HPKE，`DHKEM_X25519_HKDF_SHA256_HKDF_SHA256_AES_256_GCM` | Tink 官方推荐的混合加密模板，兼顾非对称协商与对称加密效率 |
| 关联数据认证 | AEAD 的 AAD 字段 | 绑定 `v1|pair_id|sender_id|kind|client_msg_id`（不含 `schema_version`），防止密文跨会话挪移与重放 |
| 密码哈希 | PBKDF2-HMAC-SHA256，随机盐，迭代次数按 OWASP 建议量级配置 | 仅用于服务端账号口令，与消息加密密钥无关 |
| 助记词 | 24 词（256 bit 熵），用于封装设备私钥的备份副本 | 恢复密钥由用户离线保管，服务端不存 |
| 会话令牌 | 32 字节以上安全随机数，服务端只存哈希 | 会话泄露不等于解密能力泄露 |

**关键实现风险（阶段 1 必须先验证）**：Android KeyStore 对 X25519 原生密钥的支持受 API 级别与机型影响，不能假设全量可用。实施顺序：优先尝试 KeyStore 直接生成 X25519 密钥对；若目标机型不支持，则降级为「Tink 生成 X25519 密钥对，用 Android KeyStore 生成的 AES-256-GCM 密钥加密后封装存储」，私钥明文永不落普通文件。两种路径的选择结果写入阶段 1 验收报告，不在此文档中臆断。

### 6.2 密钥生命周期

1. 首次安装：生成设备身份密钥对（X25519），私钥留在 KeyStore 或受 KeyStore 封装保护；
2. 配对阶段：双方经服务端交换身份公钥；各自用「本地私钥 + 对方公钥」独立派生 6 个表情做带外确认；
3. 确认通过后：每条消息使用 HPKE 封装一次性对称密钥加密正文；照片先用随机文件密钥 AES-256-GCM 加密，再用对方公钥 HPKE 封装文件密钥；
4. 恢复密钥：用户显式生成 24 词助记词，用于派生一个备份封装密钥，把设备身份私钥的加密副本导出到服务端或本地文件；换机时输入助记词解封私钥，再拉取历史密文；
5. 密钥轮换：当前不支持手动重新协商会话密钥，也不做自动 Double Ratchet（列入 1.2 评估）；边界见 `SECURITY_AND_PRIVACY.md`。

### 6.3 密文信封格式

```
envelope {
  schema_version: 1
  client_msg_id:  UUID (幂等键)
  pair_id:        string        -- 由服务端根据会话归属填充
  sender_id:      string
  kind:           "text"|"media"|"presence"|"touch"|"recall"|"read"
  created_at:     unix_s        -- 服务端写入时间
  ciphertext:     Tink HPKE 输出（用对方公钥加密，含封装密钥、随机数与 AEAD 密文，JSON 中为 Base64）
  self_ciphertext: 可选；用发送方自己公钥加密的同文副本，仅回传给 sender_id 本人
  aad:            "v1|{pair_id}|{sender_id}|{kind}|{client_msg_id}"
}
```

封装密钥与随机数由 Tink HPKE 内部生成并写入输出，客户端不自行拼装，避免随机数复用与格式分叉。服务端只校验 `schema_version`、`pair_id` 归属、发送者身份、AAD 长度与大小配额，不解析 `ciphertext` 与 `self_ciphertext`。自留密文解决 HPKE 发送方无法解开自己发出密文的问题，使换机恢复能重建完整双边时间线；拉取时按 `viewer_id` 过滤，对方拿不到该副本。

## 7. 接口契约

统一前缀 `/v1`，HTTPS。**所有**错误响应统一为 `{"code": "...", "message": "..."}`：业务错误、422 校验错误（`invalid_request`）、以及框架层 404/405 等 `HTTPException` 均经同一处理器输出（不保留 `detail` 字段，不含堆栈）。鉴权为 `Authorization: Bearer <session_token>`。

| 方法 | 路径 | 用途 | 载荷要点 |
|---|---|---|---|
| POST | `/v1/auth/register` | 注册 | `email`, `password`(≥8), `device_id`；可选 `invite_code`（服务端 invite 模式时必填）、`altcha`（开启 PoW 时必填）→ `token`, `account` |
| POST | `/v1/auth/login` | 登录 | `email`, `password`, `device_id`；开启 PoW 时附 `altcha` → `token`, `account`；未知邮箱同样执行一次口令哈希校验（消除时序枚举） |
| GET | `/v1/auth/challenge` | 领取 PoW 挑战 | 返回 ALTCHA v2 挑战（HMAC 签名、5 分钟过期、SHA-256 cost 5000）；未开启 PoW 亦可用，单次 nonce 防重放 |
| POST | `/v1/auth/refresh` | 刷新会话 | `device_id` + Bearer → 新 `token`（旧令牌立即失效）；客户端在请求撞 401 时自动调用并重试一次 |
| POST | `/v1/auth/logout` | 退出 | Bearer 撤销当前会话；已建立的 SSE 流随即断开 |
| POST | `/v1/pair/code` | 生成 6 位配对码 | `device_id`, `public_key` → `code`, `expires_at`；15 分钟有效，同一账号只保留一个待用码 |
| POST | `/v1/pair/join` | 用配对码申请加入 | `code`, `device_id`, `public_key` → `{"status":"awaiting_confirmation"}`；已有待确认配对返回 409；**按请求账号**计错，连续 5 次错误锁定该账号 15 分钟（429 `too_many_attempts`），不使他人待用码作废 |
| GET | `/v1/pair/peer-key` | 取对方公钥 | 待确认阶段返回 `public_key`, `expires_at` |
| POST | `/v1/pair/confirm` | 确认 6 表情一致 | `confirmed: true`；两端都确认后才写 `pairs`；已建立配对时幂等返回 active |
| GET | `/v1/pair/state` | 查询配对状态 | `unpaired` / `pending` / `active`（active 附 `pair_id` 与 `peer_public_key`） |
| DELETE | `/v1/pair` | 解除配对 | Bearer；把当前 active 配对置为 `dissolved` 并清除该账号相关待确认码 → `{"status":"unpaired","dissolved":bool}`；历史密文保留，可重新配对 |
| DELETE | `/v1/account/data` | 彻底清除账号数据 | Bearer；删除该账号相关信封、媒体记录与磁盘 `.bin` 文件、配对关系、待确认码、配对码计错、设备公钥与恢复备份；账号保留可重新登录 → `{"ok":true}` |
| PUT | `/v1/keys/backup` | 上传恢复密钥封装副本 | `public_key`, `wrapped_private_key`, `kdf_params`, `schema_version`；公钥冲突返回 409（Base64 解码后按字节比较） |
| GET | `/v1/keys/backup` | 拉取恢复密钥封装副本 | 同结构；无备份时返回 404 `no_backup` |
| GET | `/v1/events` | SSE 新信封提醒 | 只推 `{"type":"new_envelope","id":N}` 或 `{"type":"new_presence"}`，20 秒心跳；流开始前短连接鉴权；**单账号最多 3 条连接**，超限时服务端断开最旧一条（`EVICT` 哨兵） |
| PUT | `/v1/presence` | 上报加密位置状态 | Bearer；`ciphertext`（≤ 4096 字节 Base64）与 `aad`；覆盖式写入，每对配对仅保留最新一条密文，SSE 通知对方 `new_presence` → `{"ok":true,"updated_at":N}` |
| GET | `/v1/presence` | 拉取对方最新位置状态 | Bearer；返回 `{"ciphertext","aad","updated_at"}`（无记录时密文为空）；不积累轨迹历史，服务端不解析坐标 |
| POST | `/v1/envelopes` | 提交一条密文信封 | `client_msg_id`, `kind`, `schema_version`, `ciphertext`, `self_ciphertext`, `aad`；返回 `id` 等 |
| GET | `/v1/envelopes?since=N&limit=100` | 增量拉取 | 按 `id` 升序，`limit` 1–200 |
| POST | `/v1/media` | 上传密文文件 | 二进制流 + `X-Client-Msg-Id` 头，≤ 2 MB；返回 `id`；超配对配额 413 `quota_exceeded`，超全局配额或磁盘剩余不足 512 MB 返回 507 `storage_full` |
| GET | `/v1/media/{id}` | 下载密文文件 | 仅配对成员可读，返回不透明字节 |
| GET | `/v1/health` | 健康检查 | `{"ok":true}`（不返回版本号） |

已移除：`/admin/health` 与 `PUT /v1/device/push-token` 不存在；推送与审计日志未实现。

**投递机制**：客户端优先保持 SSE 长连接（服务端单进程内存事件总线广播新信封 ID）；网络代理断连或 SSE 不可用时，退化为 30 秒间隔的 `GET /v1/envelopes?since=N` 轮询；SSE 在线时保留 300 秒兜底轮询。两者共用同一 `since` 游标，重连后自动补齐遗漏，不需要 Redis 或消息队列。

**限流**：内存滑动窗口，按路由分组配置（`interfaces/rate_limit.py` 的 `RULES`）：登录 10 次/分/IP；注册 10 次/分/IP；`GET /v1/auth/challenge` 60 次/分/IP；refresh 30 次/分/IP；配对接口 30 次/分/IP；`DELETE /v1/pair` 30 次/分（按账号）；logout 30 次/分（按账号）；`DELETE /v1/account/data` 10 次/分（按账号）；信封写/读 120 次/分（按账号）；媒体上传 60 次/分、下载 180 次/分（按账号）；SSE 建连 30 次/分（按账号）；`PUT /v1/presence` 30 次/分、`GET /v1/presence` 120 次/分（按账号 ID，刷新令牌不重置额度）。「按账号」以 Bearer 令牌的 SHA-256 分桶，无令牌时回退 IP；超限返回 429 `rate_limited`。`AERIE_RATE_LIMIT_ENABLED=0` 可关闭；单进程内存计数，重启清零。

## 8. 客户端状态流

```
[用户输入明文]
      │
      ▼
UseCase：构造 client_msg_id / aad，HPKE 加密（对方公钥 + 自己公钥）
      │
      ├─► 立即写入本地发件箱（SQLite outbox 表，密文）──► UI 乐观更新（发送中）
      │
      ▼
flushOutbox（聊天页/相册触发 + OutboxWorker 联网补传）
      │
      ├─ 成功 → 写入本地信封表（SQLite），状态「已读 / 无标记」并移出发件箱
      ├─ 可重试失败（网络/5xx/429）→ 指数退避（2^n 秒，上限 60 秒），队列按序等待
      └─ 永久失败（4xx，401/408/429 除外）→ 标记「发送失败，点击重试」，不阻塞后续消息

[接收方向]
SSE 新信封 ID（在线时 300 秒兜底轮询）/ 断线后 30 秒轮询 → 拉取密文信封 → 写入本地信封表（SQLite）→ 解密 → UI 渲染
      └─► 拉取后发送已读回执信封（可在设置关闭）；消息落盘后刷新桌面小组件
```

发送态在代码中为字符串：`sending`（发件箱中的待发/重试条目）、`failed`（永久失败，等待手动重试）；无独立 `delivered` 送达态与送达回执，已读通过 `read` 回执信封按上界标记。所有队列条目带幂等键 `client_msg_id`，进程被杀后从 SQLite 发件箱表恢复，不依赖内存队列。

## 9. 构建、签名与发布

- **依赖版本**：全部集中在 `gradle/libs.versions.toml` 与 `requirements.lock`，禁止在源码中散落版本号；
- **CI**：GitHub Actions 执行护栏检查、Android 编译/单元测试/`lintDebug`、后端单元测试与 `coverage` 覆盖率门槛（≥ 85%）、Compose 配置校验与 Docker 镜像构建 + 健康检查冒烟；签名 Release APK 由维护者在本地用正式 keystore 构建（产物 `qian.app.apk`）并附到 GitHub Release；
- **签名**：正式 keystore 路径与口令只保存在本机 `~/.gradle/gradle.properties` 或环境变量中，不进仓库、不进日志；Android 版本号定义在 `android/app/build.gradle.kts`，服务端版本号定义在 `server/aerie/__init__.py`（`/v1/health` 不返回）；
- **更新**：客户端尚未实现版本更新提示（1.2 计划）；`/v1/health` 只返回 `{"ok":true}`，不暴露版本号；
- **管理后台**：1.0.1 已移除管理后台容器与 `/admin/health` 路由；账号封禁、审计日志与服务端管理端数据导出未实现（审计日志在 1.2 规划中；客户端已提供本地加密备份导出与彻底清除）。

## 10. 架构决策记录（ADR）

| 编号 | 决策 | 理由 | 代价 |
|---|---|---|---|
| ADR-001 | 独立重写，不 fork 原项目 | 原项目 WebView 外壳、明文存储、巨型单文件与改包重签都是结构性债务，改造成本高于重写 | 不能直接沿用原项目的现成功能代码 |
| ADR-002 | Android 单 Gradle 模块 + 内部分层 | 两人应用、单人维护，多模块带来的编译与依赖管理成本大于收益 | 靠目录规范与 CI 体量检查维持边界 |
| ADR-003 | 后端保留 FastAPI + SQLite，不换 PocketBase | 端到端加密后后端只剩窄的密文存取接口，PocketBase 的通用 CRUD 与权限规则反而多余；FastAPI 更易定义严格密文契约 | 需自行实现账号、迁移与后台，但总量可控 |
| ADR-004 | 用 Tink HPKE，不集成 libsignal | libsignal 为 AGPLv3 且声明不支持 Signal 之外使用，构建链需 Rust + NDK；双人场景 Tink 已满足服务器不可读 | 无完整前向保密，见安全文档 |
| ADR-005 | 推送只传无内容唤醒 | 第三方推送服务商看不到正文与发送者；正文由客户端拉取解密 | 国内需配置厂商通道，未配置时到达率下降 |
| ADR-006 | SSE + since 游标，不引消息中间件 | 单进程两人规模，内存事件总线足够；游标补齐全覆盖断线场景 | 后端重启瞬间依赖客户端重连补齐，不丢数据 |
| ADR-007 | 取消运行时改包重签，改标准 Gradle 出包 | 原 `apkgen.py` 直接改写 APK 字节并重签，签名完整性与兼容性风险高 | 换服务器地址需重新编译安装，给出包流程自动化补偿 |
| ADR-008 | 不做 CRDT，采用单主时间线 + 幂等 UUID | 两人、一台服务器，不存在多主并发写入冲突；CRDT 会显著抬高存储与恢复复杂度 | 完全离线双端各自写入后，联网按服务端信封顺序收敛 |
| ADR-009 | 私钥由 KeyStore AES 封装，本地只存密文信封 | API 26–30 不支持 JCA X25519，统一用 Tink X25519 生成密钥对、KeyStore AES-GCM 封装私钥落盘（见 `KeyStoreVault`）；私钥明文仅在内存；解密后的图片缓存与拍照临时文件作为明文落在应用沙箱 | 本地无 Room；换机恢复依赖恢复密钥封装副本 |
| ADR-010 | 不做服务端全文搜索与网页版 | 服务端没有密钥，物理上无法提供；强行实现只能削弱加密 | 搜索能力限本地已解密消息与照片元数据 |
| ADR-011 | 用手动 `AppContainer`，暂不引入 Room/Hilt/KSP | KSP 稳定版与 Kotlin 2.5.0 不匹配，Room 与 Hilt 均依赖 KSP；用原生 `SQLiteOpenHelper` 与手动依赖容器 | 1.1.x 前信封/发件箱/相册为 JSON 文件，消息量上千后开销线性增长；1.2.0 已迁原生 SQLite（仍不引入 Room/Hilt），旧 JSON 首次启动自动迁移 |
| ADR-012 | 后端写用例在返回前显式 `conn.commit()` | FastAPI 生成器依赖退出发生在响应发送之后，客户端紧随其后的请求可能读到未提交数据；提交必须在响应构造前完成，SSE 事件也必须在提交后发布 | 每个写用例多一行显式提交，但根除了读写竞态 |
| ADR-013 | 信封附 `self_ciphertext` 自留密文 | HPKE 用对方公钥加密，发送方自身无法解开已发密文；若不同时保存一份自己可解的同文副本，卸载换机后己方历史无法还原 | 单条信封密文体积约翻倍，两人体量可忽略；服务端仍不可读 |
| ADR-014 | SSE 端点在流开始前短连接鉴权 | 若沿用 `get_db` 生成器依赖，长连接会一直占用 SQLite 句柄；并发订阅会耗尽连接并引发跨线程使用错误 | 鉴权逻辑与常规依赖重复数行，统一封装为 `_authenticate` |
| ADR-015 | 配对状态机加唯一约束与幂等确认（1.0.1） | 一个账号可同时加入多个配对码，且先确认方超时重试会因「无待确认码」报 400；用事务内复查、待确认检查与 `pairs` 触发器保证同一账号同时只有一条 active 配对，`confirm` 命中已有配对时幂等返回 | 初版错误计数作用于账号最近生成的待用码（可被恶意输错作废）；1.1.1 已改为按请求账号计数并短时锁定（见 ADR-021），不再影响任何待用码 |
| ADR-016 | 请求体上限与限流放在应用中间件（1.0.1） | 反向代理不一定配置请求体限制；应用层统一返回 413 `request_too_large` 与 429 `rate_limited`，避免大请求先在内存展开 | 单进程内存计数，重启清零，不支持多副本 |
| ADR-017 | 移除管理后台容器与 `/admin/*`（1.0.1） | `AERIE_ADMIN_*` 从未被校验，管理后台、审计日志与数据导出均未实现，保留只会造成「文档承诺多于实现」并额外暴露健康检查路由 | 未来如需管理能力需重新设计鉴权与审计写入 |
| ADR-018 | 限流与请求体上限的信任边界修正（1.1.0） | 授权攻击测试发现：限流器自行解析 `X-Forwarded-For` 导致伪造 IP 绕过；`MaxBodySizeMiddleware` 只查 `Content-Length` 可被 chunked 绕过 | 限流键只取 `scope["client"]`（由 uvicorn 仅在受信任代理链内按可信代理重写），`Caddyfile.example` 用 `header_up X-Forwarded-For {remote_host}` 覆盖；请求体中间件按流式累计字节实时回 413（FastAPI 会截获 body 解析期的 Exception 并转 400，故必须在中间件内直接响应）。**注：1.1.0 初版默认信任 `127.0.0.1,172.16.0.0/12` 已被 ADR-020 修正为默认仅 `127.0.0.1`，本条的信任范围以 ADR-020 为准** |
| ADR-019 | 防滥用三件套：注册门禁 + PoW 人机验证（1.1.1） | 调研 ALTCHA/Cap/mCaptcha/Anubis 后选型：原生 Android 客户端无浏览器，纯 Web widget 方案不适用；采用 ALTCHA v2 协议（MIT、无第三方追踪、HMAC 签名挑战无状态）自托管，`altcha` Python 库服务端 + 纯 Kotlin 求解器客户端；注册门禁（open/invite/closed）补齐批量注册缺口；默认全关向后兼容，开启 PoW 需先升级客户端 |
| ADR-020 | 代理信任边界默认收紧、SSE 会话复查与单账号连接上限（1.1.1） | 第三轮攻击发现：`--forwarded-allow-ips=127.0.0.1,172.16.0.0/12` 下 Docker 端口映射让所有请求源落入网桥网段，uvicorn 会信任任意 XFF，裸暴露 8000 时可逐 IP 分桶绕过限流；改为默认信任 `127.0.0.1`（忽略 XFF，安全优先），反代部署用 `AERIE_TRUSTED_PROXY_IPS` 显式放开并由护栏锁定默认值；SSE 长连接补会话复查（登出/轮换后断流），单账号最多 3 条连接并断开最旧 |
| ADR-021 | 账号级配对码计错、写接口按账号限流、统一错误体与存储水位（1.1.1） | 代码审查发现：配对码错误会作废他人的待用码（可被恶意利用）；写接口只有 IP 限流且可被多连接绕过；`HTTPException`/404 返回 `{detail}` 与业务错误 `{code,message}` 不一致；媒体无全局上限可被拖满磁盘 | 配对错误按请求账号计并在 5 次后锁定 15 分钟（`pair_join_attempts` 表，不触碰任何待用码）；信封与媒体的写/读按 Bearer 令牌 SHA-256 分桶限流；所有错误统一 `{code,message}`（客户端兼容读取 `detail` 过渡）；新增全局媒体配额（默认 10 GB）与 512 MB 磁盘剩余保护（507 `storage_full`） |
| ADR-022 | 本地存储迁 SQLite、分层回收、解除配对/彻底清除与加密备份（1.2.0） | 隐私三件套需要事务化删除与可校验的离线备份；SQLite 用原生 `SQLiteOpenHelper`（`aerie.db` 版本 1，表 `envelopes`/`outbox`/`album_flags`）避免引入 KSP 依赖，旧 JSON 启动时在事务内迁入并改名 `.migrated`，损坏文件改名 `.bad` 不阻塞启动；发件箱文件密钥只存 KeyStore 封装值；页面层改走容器门面与用例，护栏 `check_layers` 强制。服务端 `DELETE /v1/pair` 把配对置 `dissolved` 并清待确认码（沿用 `pairs` 唯一 active 触发器，历史密文保留）；`DELETE /v1/account/data` 在单事务内删除该账号相关信封、媒体记录、配对、待确认码、计错、设备公钥与恢复备份，提交后再删磁盘 `.bin`（只接受目录内文件名，拒绝路径穿越），账号本身保留。备份包 `.aeriebackup` 为 `AERIEBK1`+版本+12 字节 IV+长度+AES-256-GCM 密文与 16 字节 tag，密钥由 24 词经既有 BIP-39 种子派生，流式加密条目（照片在前、`manifest.json` 在末），导出后立即读回校验格式、口令、完整性、照片数与清单一致 | 备份包导入恢复与冲突合并于 1.5.0 交付（见 ADR-026）；解除配对不删云端密文（对方仍可读取历史）；彻底清除只清被清除账号参与的配对，对方的设备公钥保留；备份安全性完全依赖 24 词助记词 |
| ADR-023 | 应用锁与最近任务遮罩（1.3.0） | 退到后台（`onStop`）即锁定、回到前台要求解锁，不提供可配置延迟，避免「刚才还在用」被旁人直接接手；PIN 为唯一兜底凭证（4–6 位数字，AndroidKeyStore AES-GCM 封装落盘），生物识别只作为快捷方式（`androidx.biometric`，`BIOMETRIC_WEAK`），失败/取消/不支持回落 PIN；连续失败 5 次冷却 30 秒（内存计数，进程重启即清零，不以此作为强防御）；最近任务遮罩用 `FLAG_SECURE` 独立开关，不随应用锁联动；`MainActivity` 从 `ComponentActivity` 改为 `FragmentActivity`（`BiometricPrompt` 需要，`enableEdgeToEdge`/`setContent` 不受影响） | 生物识别的真实行为（指纹/面容识别、锁定态）只能在真机复核；JVM 测试覆盖 PIN 状态机与解锁页交互；冷却计时为内存态，杀进程可绕过冷却，但 PIN 本身仍是防线；不宣称防取证，见安全文档 A4 |
| ADR-024 | 位置共享独立覆盖式状态通道与自绘瓦片地图（1.4.0） | 若把 60 秒位置写进 `envelopes` 消息表，会在服务端积累完整轨迹、挤占消息上限与备份容量；新增迁移 `0006_presence.sql` 与 `presence_states` 表，每对配对按 `pair_id` 主键 UPSERT 仅保留最新一条密文，解除配对与彻底清除时一并删除；客户端用原生 `LocationManager` + 前台服务（`FOREGROUND_SERVICE_LOCATION`，不引入 Google Play Services），默认 500 米粗化坐标与常用地点文字摘要，精确坐标需显式授权，暂停与免打扰时段自动停采；地图用自绘 Web Mercator 瓦片，模板由用户配置并校验 https 与 `{z}/{x}/{y}`，不内置第三方密钥或域名，无底图/瓦片失败降级坐标网格；拍照「有定位」标记写入加密 media 信封 `has_location`，相册按标记筛选而不另传坐标 | 位置状态只保留最新一条，对方离线期间无法回放轨迹（有意为之）；瓦片服务可见瓦片请求（可用自建瓦片规避）；后台采集受厂商 ROM 省电策略影响，不伪造在线状态；生物/定位相关真机行为需手工复核 |
| ADR-025 | 第四次模拟攻击后的安全加固（1.4.1） | 限流原按 `sha256(token)` 分桶，刷新令牌可重置额度（P2）；改为在中间件查 `sessions` 取 `account_id` 作桶，无效令牌回退令牌哈希。`presence` 原只校验 AAD 格式且客户端按服务端返回 AAD 解密，改为服务端强制 `aad == v1\|<pair_id>\|<sender_id>\|presence\|current` 并用本地期望 AAD 解密（纵深防御）。常用地点与聊天草稿改经 AndroidKeyStore AES-GCM 封装落盘（`places_sealed` / `chat_draft_sealed`，旧明文自动迁移删除）；瓦片模板内网黑名单补全（172.16/12、169.254.169.254、IPv6 ULA、整数 IP、高端口等）并禁止 OkHttpClient 跟随重定向；PIN 比较改 `MessageDigest.isEqual` | 按账号 ID 分桶使中间件对已认证请求增加一次本地 SQLite 读（WAL 下毫秒级）；瓦片模板限制非 80/443 端口可能影响少数自建瓦片部署；已 root 设备物理取证仍不在防御范围 |
| ADR-026 | 加密备份导入与崩溃日志脱敏（1.5.0） | 备份导入拆成 `BackupReader` 流式读取与 `ImportUseCase` 两阶段：先完整消费条目并调用 `finish()` 验证 GCM 标记、清单条目数与身份公钥，再按 `client_msg_id`、纪念日 id、相册标记与 mediaId 去重合并；照片先写 `*.stage` 暂存文件，校验通过才提交，失败清理暂存且不触碰数据库。崩溃日志仅在应用沙箱写 `crash-redacted.txt`，不记录异常 message、不上传，只写版本/线程/异常类名/有限栈帧并替换 URL、邮箱、令牌与长编码串 | 合并而非覆盖避免误删现有数据，但导入旧备份不会回退本机较新的删除；导入前须先恢复同一身份公钥，否则拒绝；崩溃日志为纯本地文件，分享给用户排查前需自行检查，不作为集中上报通道 |

## 11. 与旧项目的对照

| 维度 | haoche-eonest | 栖安 · Aerie |
|---|---|---|
| Android 端 | Java + WebView + JS 桥 | Kotlin + Jetpack Compose，无 WebView |
| 内容可见性 | 服务端明文存消息与图片路径 | 服务端只存密文信封与密文文件 |
| 明文传输默认值 | `usesCleartextTraffic=true`、混合内容常开 | 仅允许 HTTPS（客户端校验 `https://` 前缀，未限制固定域名），权限仅 `INTERNET` 与 Android 8–9 导出所需的 `WRITE_EXTERNAL_STORAGE(maxSdkVersion=28)`，未声明 `CAMERA`（拍照走系统相机 Intent） |
| 发布包 | 后台改包重签 APK | Gradle 标准签名 + CI 产出 |
| 文件组织 | 单文件 1500–1900 行 | 分层分包，单文件 ≤ 300 行护栏 |
| 工程基线 | 缺 `.gitignore` / `.env.example` / 测试 | 三者齐备，含契约测试与真机验收清单 |
