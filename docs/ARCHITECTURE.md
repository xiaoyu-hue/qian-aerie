# 栖安 · Aerie 架构设计文档

| 项 | 值 |
|---|---|
| 文档版本 | 1.0 |
| 日期 | 2026-12-27 |
| 状态 | 已定稿，供阶段 0–4 实施使用 |
| 适用范围 | Android 客户端 v1.0、单进程后端 v1.0、构建与部署 |

---

## 1. 架构目标与硬约束

架构只服务于四件事：内容对服务器不可读、两台手机离线也能用、单人能长期维护、每个文件都短到能直接读懂。

由此产生四条硬约束，实施时不得突破：

1. **分层单向依赖**：展示层不直接碰数据库与网络，数据层不反向引用界面；领域模型不依赖 Android 或 FastAPI 类型。
2. **模块化但不碎片化**：Android 使用单个 Gradle 应用模块，内部按功能分包；后端使用单个 FastAPI 进程，内部按职责分包。不拆多模块、不拆微服务。
3. **文件体量护栏**：单个源码文件 ≤ 300 行，单个函数 ≤ 60 行，单个 Compose 可组合函数 ≤ 80 行，单个 SQL 迁移文件只做一件事。CI 中执行体量检查，超限即失败。
4. **不做超出两人规模的基础设施**：不引入消息队列、Redis、Kubernetes、服务网格、CRDT 引擎、完整 Signal 协议栈、服务端搜索或内容审核。

服务器在协议中的角色是**密文信封中转与存储，加无内容通知**。它不持有解密密钥，因此也无法提供「服务端全文检索」「网页版查看聊天」这类能力；这不是缺陷，是设计前提。

## 2. 总体结构

```
┌──────────────────────────────┐        ┌────────────────────────────────┐
│ Android 客户端（Kotlin）      │        │ 推送服务（极光 JPush）           │
│  ┌────────────────────────┐  │        │ 只传「有新信封」的无内容唤醒      │
│  │ Presentation (Compose) │  │        └───────────────┬────────────────┘
│  ├────────────────────────┤  │                        │ 服务端调用 REST
│  │ Domain (纯 Kotlin)     │  │                        │
│  ├────────────────────────┤  │   HTTPS / Bearer      ▼
│  │ Data (Room / API / 加密)│ ├─ ─ ─ ─ ─ ─ ─ ─ ─ ─ ─ ─ ─┐
│  └────────────────────────┘  │                        │
│  core: designsystem/crypto/  │        ┌───────────────▼────────────────┐
│        network/storage/util │        │ 单进程后端 FastAPI + SQLite(WAL)│
└──────────────────────────────┘        │  interfaces → application →    │
                                       │  domain ← infrastructure       │
        ┌──────────────────────────────┤                                │
        │ Glance 桌面小组件              │  管理后台 /admin 仅 127.0.0.1   │
        │ 只读本地 Room 密文缓存          └───────────────┬────────────────┘
        └──────────────────────────────┘                │
                                              ┌─────────▼─────────┐
                                              │ 单一数据目录 /data │
                                              │ db + 密文 blob     │
                                              └───────────────────┘
```

端到端边界：明文只存在于两台手机的内存中。客户端在写本地 Room 之前是否加密，见 ADR-009；无论本地是否加密，离开设备的所有字节一律为密文。

## 3. Android 客户端分层与目录

### 3.1 分层职责

| 层 | 职责 | 允许依赖 | 禁止 |
|---|---|---|---|
| `presentation` | Compose 页面、状态收集、导航、交互反馈 | `domain`、`core.designsystem` | 直接创建 Retrofit/OkHttp 请求、直接读写 Room |
| `domain` | 领域模型、用例（UseCase）、业务规则与状态机 | 纯 Kotlin 标准库、`kotlinx.coroutines` | Android SDK、网络库、Room 注解 |
| `data` | Repository 实现、Room DAO、API 实现、密文文件读写 | `domain`、`core.*` | 被 `presentation` 直接实例化 |
| `core` | 设计令牌、加密实现、网络客户端、数据库封装、日志脱敏 | 同层内部有限互引 | 反向依赖 `feature` |
| `widget` | Glance 小组件，读取本地缓存渲染 | `core.storage`、`core.crypto`（只读解密） | 发起网络请求 |

依赖注入使用 Hilt：Repository 与加密引擎由 Hilt 提供单例，ViewModel 只接收用例接口。

### 3.2 目录结构

```
android/
├── build.gradle.kts                 # 仅声明插件与全局仓库
├── gradle/libs.versions.toml        # 全部依赖版本唯一真源（阶段 0 实测锁定）
└── app/
    ├── build.gradle.kts             # 签名配置、buildTypes、依赖声明
    └── src/main/
        ├── AndroidManifest.xml      # 权限最小化：INTERNET / CAMERA / 位置 / 通知
        └── java/app/aerie/qian/
            ├── AerieApp.kt                    # Application，Hilt 入口
            ├── MainActivity.kt                # 单 Activity，只宿主 Navigation
            ├── core/
            │   ├── designsystem/
            │   │   ├── Color.kt               # 原始色 + 语义色令牌
            │   │   ├── Type.kt                # 字体比例（sp）
            │   │   ├── Shape.kt               # 圆角令牌
            │   │   ├── Motion.kt              # 动效时长与缓动
            │   │   └── component/             # 按钮、输入、气泡、空态、Snackbar
            │   ├── crypto/
            │   │   ├── KeyStoreProvider.kt    # 身份密钥生成与保护
            │   │   ├── HpkeCipher.kt          # Tink HPKE 封装
            │   │   ├── EnvelopeCodec.kt       # 密文信封编解码 + AAD 构造
            │   │   ├── PairingVerifier.kt     # 5 表情带外确认派生
            │   │   └── RecoveryPhrase.kt      # 24 词助记词与密钥封装
            │   ├── network/
            │   │   ├── AerieApi.kt            # Retrofit 接口声明
            │   │   ├── AuthInterceptor.kt     # Bearer 注入与刷新
            │   │   ├── EventStream.kt         # SSE 订阅与断线重连
            │   │   └── ApiResult.kt           # 统一错误映射
            │   ├── storage/
            │   │   ├── AerieDatabase.kt       # Room 数据库定义
            │   │   ├── dao/                   # 按表拆分 DAO
            │   │   ├── entity/                # 按表拆分 Entity
            │   │   └── SecurePrefs.kt         # DataStore + 系统凭据存储
            │   └── util/
            │       ├── IdGenerator.kt         # UUID 幂等键
            │       ├── TimeFormatter.kt
            │       └── RedactedLogger.kt      # 禁止输出正文与密钥
            ├── domain/
            │   ├── model/                     # Message, Media, PairState, Presence...
            │   ├── repository/                # 接口定义，不含实现
            │   └── usecase/
            │       ├── SendMessageUseCase.kt
            │       ├── SyncEnvelopesUseCase.kt
            │       ├── PairDeviceUseCase.kt
            │       └── RestoreHistoryUseCase.kt
            ├── data/
            │   ├── MessageRepositoryImpl.kt
            │   ├── MediaRepositoryImpl.kt
            │   ├── PairRepositoryImpl.kt
            │   └── OutboxWorker.kt            # WorkManager 离线队列刷新
            ├── di/
            │   ├── NetworkModule.kt
            │   ├── StorageModule.kt
            │   └── CryptoModule.kt
            ├── feature/
            │   ├── pairing/                   # 引导、配对码、表情确认、密钥备份
            │   ├── home/                      # 「我们」
            │   ├── chat/                      # 「消息」
            │   ├── album/                     # 「时刻」
            │   ├── settings/                  # 「我的」
            │   └── notification/              # JPush 接收、通知渠道、隐私遮罩
            └── widget/
                ├── DaysWidget.kt
                ├── PresenceWidget.kt
                └── TouchWidget.kt
```

**反例对照**：原项目 `MainActivity.java` 1522 行同时负责 WebView、相机、定位、通知、小组件与文件保存；栖安把对应职责拆到 `feature/*` 与 `core/*`，`MainActivity.kt` 预期不超过 60 行。

## 4. 后端分层与目录

### 4.1 分层职责

| 层 | 职责 | 说明 |
|---|---|---|
| `interfaces` | HTTP 路由、请求参数校验、状态码映射 | 不含业务判断，只做输入边界 |
| `application` | 用例服务（注册、配对、投递、同步） | 编排领域对象与端口 |
| `domain` | 实体与不变量（配对只能两人、信封幂等键唯一） | 纯 Python，不导入 FastAPI 或 sqlite3 |
| `infrastructure` | SQLite 实现、密文文件存储、JPush 客户端、日志 | 实现 application 定义的端口协议 |
| `config` | 环境变量解析与启动校验 | 缺 `AERIE_ADMIN_PASSWORD` 等必填项时启动失败 |

这是轻量分层，不是完整 DDD：不引入聚合根、领域事件总线、CQRS 等重型概念。两人规模下，一个 6–10 张表的 SQLite 库不需要这些。

### 4.2 目录结构

```
server/
├── Dockerfile                       # 锁基础镜像摘要与依赖文件
├── requirements.lock                # 精确版本锁定，由 pip-compile 生成
├── docker-compose.yml               # api 对外开放，admin 只绑 127.0.0.1
├── .env.example                     # 全部环境变量模板与说明
├── .gitignore                       # 忽略 .env / *.jks / data/
├── Caddyfile.example                # 自动 HTTPS 反代示例
└── aerie/
    ├── main.py                      # 应用装配，< 60 行
    ├── config.py                    # 配置与必填校验
    ├── interfaces/
    │   ├── deps.py                  # 鉴权依赖、数据库会话
    │   ├── errors.py                # 统一错误响应
    │   ├── auth_routes.py
    │   ├── pair_routes.py
    │   ├── envelope_routes.py
    │   ├── media_routes.py
    │   ├── event_routes.py
    │   └── admin_routes.py
    ├── application/
    │   ├── auth_service.py
    │   ├── pair_service.py
    │   ├── envelope_service.py
    │   ├── media_service.py
    │   └── push_dispatcher.py
    ├── domain/
    │   ├── entities.py              # 数据结构与不变量
    │   └── rules.py                 # 配对码有效期、设备数上限等规则
    ├── infrastructure/
    │   ├── sqlite/
    │   │   ├── connection.py        # WAL、外键、事务
    │   │   ├── migrations/          # 0001_init.sql 等顺序迁移
    │   │   └── repositories.py      # 按聚合拆分，单文件 ≤ 300 行
    │   ├── blob_store.py            # 密文文件落盘与配额
    │   ├── event_bus.py             # 单进程内存事件通知（无 Redis）
    │   └── jpush_client.py          # 无内容唤醒调用
    └── admin_ui/                    # 仅元数据管理的极简模板
        └── templates/
```

`data/` 运行期目录包含 `aerie.db`、`blob/`、`logs/`，整体打包即完整备份。所有上传内容在服务端只按不透明字节处理，不判断文件类型、不生成缩略图、不做图片转码。

## 5. 数据模型

### 5.1 SQLite 表定义（0001_init.sql 摘要）

```sql
CREATE TABLE accounts (
  id            TEXT PRIMARY KEY,
  email         TEXT NOT NULL UNIQUE,      -- 元数据，服务器可见
  password_hash TEXT NOT NULL,             -- pbkdf2_sha256$<iter>$<salt>$<dk>
  status        TEXT NOT NULL DEFAULT 'active',
  created_at    INTEGER NOT NULL
);

CREATE TABLE sessions (
  token_hash  TEXT PRIMARY KEY,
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
  code_hash   TEXT PRIMARY KEY,
  creator_id  TEXT NOT NULL REFERENCES accounts(id),
  expires_at  INTEGER NOT NULL,
  attempts    INTEGER NOT NULL DEFAULT 0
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
  id             INTEGER PRIMARY KEY AUTOINCREMENT,
  client_msg_id  TEXT NOT NULL,
  pair_id        TEXT NOT NULL REFERENCES pairs(id),
  sender_id      TEXT NOT NULL REFERENCES accounts(id),
  kind           TEXT NOT NULL,            -- text | media | presence | touch | recall | read
  schema_version INTEGER NOT NULL DEFAULT 1,
  ciphertext     BLOB NOT NULL,            -- Tink HPKE 输出：用对方公钥加密，含封装密钥、随机数与 AEAD 密文
  self_ciphertext BLOB,                    -- 用发送方自己公钥加密的同文副本，仅回传给发送方，供换机还原己方消息
  aad            TEXT NOT NULL,            -- 关联数据（pair_id/sender_id/kind）
  size_bytes     INTEGER NOT NULL,
  created_at     INTEGER NOT NULL,
  UNIQUE (sender_id, client_msg_id)
);
CREATE INDEX idx_envelopes_pair_id ON envelopes(pair_id, id);

CREATE TABLE recovery_backups (
  account_id          TEXT PRIMARY KEY REFERENCES accounts(id),
  public_key          TEXT NOT NULL,
  wrapped_private_key TEXT NOT NULL,       -- 由 24 词助记词派生的密钥封装，服务端不可解开
  kdf_params          TEXT NOT NULL,
  schema_version      INTEGER NOT NULL DEFAULT 1,
  updated_at          INTEGER NOT NULL
);

CREATE TABLE media_blobs (
  id          TEXT PRIMARY KEY,
  pair_id     TEXT NOT NULL REFERENCES pairs(id),
  owner_id    TEXT NOT NULL REFERENCES accounts(id),
  file_path   TEXT NOT NULL,               -- 相对 /data/blob/ 的路径
  size_bytes  INTEGER NOT NULL,
  created_at  INTEGER NOT NULL
);

CREATE TABLE sync_cursors (
  account_id      TEXT PRIMARY KEY REFERENCES accounts(id),
  last_envelope_id INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE push_tokens (
  account_id TEXT NOT NULL REFERENCES accounts(id),
  provider   TEXT NOT NULL DEFAULT 'jpush',
  token      TEXT NOT NULL,
  updated_at INTEGER NOT NULL,
  PRIMARY KEY (account_id, provider)
);

CREATE TABLE audit_log (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  actor      TEXT,
  action     TEXT NOT NULL,
  detail     TEXT NOT NULL DEFAULT '',     -- 只记元数据，禁止写入正文
  ip         TEXT,
  created_at INTEGER NOT NULL
);
```

### 5.2 设计说明

- `envelopes.ciphertext` 与 `media_blobs` 是服务器能接触的全部业务数据，均为不透明密文字节。
- `UNIQUE(sender_id, client_msg_id)` 实现幂等，客户端断网重传不会产生重复消息。
- `id` 为自增整数，客户端用 `?since=<last_envelope_id>` 做增量拉取，无需服务端维护复杂会话状态。
- `sync_cursors` 记录拉取位点，重启后不丢同步进度。
- 不做软删除与多版本历史表：撤回下发一条 `kind=recall` 信封，客户端按原消息 ID 替换展示；服务端密文按规定周期清理即可。

## 6. 端到端加密协议

### 6.1 算法与依赖

| 用途 | 方案 | 说明 |
|---|---|---|
| 密钥协商与封装 | Google Tink HPKE，`DHKEM_X25519_HKDF_SHA256_HKDF_SHA256_AES_256_GCM` | Tink 官方推荐的混合加密模板，兼顾非对称协商与对称加密效率 |
| 关联数据认证 | AEAD 的 AAD 字段 | 绑定 `pair_id / sender_id / kind / schema_version / client_msg_id`，防止密文跨会话挪移与重放 |
| 密码哈希 | PBKDF2-HMAC-SHA256，随机盐，迭代次数按 OWASP 建议量级配置 | 仅用于服务端账号口令，与消息加密密钥无关 |
| 助记词 | 24 词（256 bit 熵），用于封装设备私钥的备份副本 | 恢复密钥由用户离线保管，服务端不存 |
| 会话令牌 | 32 字节以上安全随机数，服务端只存哈希 | 会话泄露不等于解密能力泄露 |

**关键实现风险（阶段 1 必须先验证）**：Android KeyStore 对 X25519 原生密钥的支持受 API 级别与机型影响，不能假设全量可用。实施顺序：优先尝试 KeyStore 直接生成 X25519 密钥对；若目标机型不支持，则降级为「Tink 生成 X25519 密钥对，用 Android KeyStore 生成的 AES-256-GCM 密钥加密后封装存储」，私钥明文永不落普通文件。两种路径的选择结果写入阶段 1 验收报告，不在此文档中臆断。

### 6.2 密钥生命周期

1. 首次安装：生成设备身份密钥对（X25519），私钥留在 KeyStore 或受 KeyStore 封装保护；
2. 配对阶段：双方经服务端交换身份公钥；各自用「本地私钥 + 对方公钥」独立派生 5 个表情做带外确认；
3. 确认通过后：每条消息使用 HPKE 封装一次性对称密钥加密正文；照片先用随机文件密钥 AES-256-GCM 加密，再用对方公钥 HPKE 封装文件密钥；
4. 恢复密钥：用户显式生成 24 词助记词，用于派生一个备份封装密钥，把设备身份私钥的加密副本导出到服务端或本地文件；换机时输入助记词解封私钥，再拉取历史密文；
5. 密钥轮换：支持手动重新协商会话密钥；v1.0 不做自动 Double Ratchet，边界见 `SECURITY_AND_PRIVACY.md`。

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

统一前缀 `/v1`，HTTPS，错误使用 RFC 7807 风格 `{"code": "...", "message": "..."}`，不含堆栈。鉴权为 `Authorization: Bearer <session_token>`。

| 方法 | 路径 | 用途 | 载荷要点 |
|---|---|---|---|
| POST | `/v1/auth/register` | 注册 | `email`, `password`(≥8) |
| POST | `/v1/auth/login` | 登录 | `email`, `password` → `token`, `expires_at` |
| POST | `/v1/auth/refresh` | 刷新会话 | 返回新 token |
| POST | `/v1/auth/logout` | 退出 | 撤销当前 token |
| POST | `/v1/pair/code` | 生成 6 位配对码 | 15 分钟有效，返回 `code`, `expires_at` |
| POST | `/v1/pair/join` | 用配对码申请加入 | `code`, `device_id`, `public_key` |
| GET | `/v1/pair/peer-key` | 取对方公钥包 | 返回 `public_key`, `paired_at` |
| POST | `/v1/pair/confirm` | 双方确认 5 表情一致 | `confirmed: true`；两端都确认后才写 `pairs` |
| GET | `/v1/pair/state` | 查询配对状态 | `unpaired` / `pending` / `active`（active 时附 `pair_id` 与 `peer_public_key`，供换机恢复） |
| PUT | `/v1/keys/backup` | 上传恢复密钥封装副本 | `public_key`, `wrapped_private_key`, `kdf_params`, `schema_version`；公钥不一致时返回 409 |
| GET | `/v1/keys/backup` | 拉取恢复密钥封装副本 | 同结构；无备份时返回 404 `no_backup` |
| GET | `/v1/events` | SSE 新信封提醒 | 只推 `{"type":"new_envelope","id":N}`，20 秒心跳；鉴权用短连接，长连接不持有数据库句柄 |
| POST | `/v1/envelopes` | 提交一条密文信封 | 见 6.3；`ciphertext` 为 Base64 字符串，返回 `{"id","client_msg_id"}` |
| GET | `/v1/envelopes?since=N&limit=100` | 增量拉取 | 按 `id` 升序，返回信封数组与 `next_cursor` |
| POST | `/v1/media` | 上传密文文件 | 二进制流 + `pair_id`；返回 `media_id` |
| GET | `/v1/media/{id}` | 下载密文文件 | 仅配对成员可读，返回不透明字节 |
| GET | `/v1/events` | SSE 实时事件 | 仅推送 `{"type":"new_envelope","id":N}`，不含内容 |
| PUT | `/v1/device/push-token` | 注册无内容唤醒 token | `provider`, `token` |
| GET | `/v1/health` | 健康检查 | `{"ok":true,"version":"..."}` |
| `/admin` | 回环地址专属 | 账号封禁、日志、数据导出 | 永不绑定公网 |

**投递机制**：客户端优先保持 SSE 长连接（服务端单进程内存事件总线广播新信封 ID）；网络代理断连或 SSE 不可用时，退化为 10 秒间隔的 `GET /v1/envelopes?since=N` 轮询。两者共用同一 `since` 游标，重连后自动补齐遗漏，不需要 Redis 或消息队列。

**限流**：注册、登录、配对码生成与校验按 IP 与账号做简单内存令牌桶；两人规模无需分布式限流。

## 8. 客户端状态流

```
[用户输入明文]
      │
      ▼
UseCase：构造 client_msg_id / aad
      │
      ├─► 立即写入 Room（待发送状态）──► UI 乐观更新 < 100ms
      │
      ▼
HpkeCipher 加密 → 密文信封
      │
      ▼
OutboxWorker（WorkManager，网络可用时）
      │
      ├─ 成功 → 更新状态「已送达」
      └─ 失败 → 保留待发队列，指数退避重试，UI 显示重试入口
              
[接收方向]
SSE 新信封 ID / 轮询 since → 拉取密文信封 → 写入 Room → 解密 → UI 渲染
      └─► 拉取后发送已读回执信封（可在设置关闭）
```

状态机只定义 4 个发送态：`PENDING`、`SENDING`、`DELIVERED`、`FAILED`。禁止出现非法中间态（例如「已读」但本地无密文）。所有队列操作带幂等键，进程被杀后从 Room 恢复，不依赖内存队列。

## 9. 构建、签名与发布

- **依赖版本**：全部集中在 `gradle/libs.versions.toml` 与 `requirements.lock`，禁止在源码中散落版本号；
- **CI**：GitHub Actions 执行护栏检查、Android 编译与单元测试、后端单元测试；签名 Release APK 由维护者在本地用正式 keystore 构建（产物 `qian.app.apk`）并附到 GitHub Release；
- **签名**：正式 keystore 路径与口令只保存在本机 `~/.gradle/gradle.properties` 或环境变量中，不进仓库、不进日志；Android 版本号定义在 `android/app/build.gradle.kts`，服务端 `/v1/health` 返回的版本号定义在 `server/aerie/__init__.py`；
- **更新**：客户端读取服务端维护的版本信息提示更新，下载安装由用户确认，不使用运行时改包重签；
- **管理后台**：仅监听 `127.0.0.1:8001`，远程访问走 SSH 隧道；只展示账号、审计日志与数据导出，不提供查看消息或照片的入口。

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
| ADR-009 | 私钥由 KeyStore AES 封装，本地只存密文信封 | API 26–30 不支持 JCA X25519，统一用 Tink X25519 生成密钥对、KeyStore AES-GCM 封装私钥落盘（见 `KeyStoreVault`）；明文仅存在于内存 | 本地未使用 Room 明文表；换机恢复依赖恢复密钥封装副本 |
| ADR-010 | 不做服务端全文搜索与网页版 | 服务端没有密钥，物理上无法提供；强行实现只能削弱加密 | 搜索能力限本地已解密消息与照片元数据 |
| ADR-011 | 阶段 1 用手动 `AppContainer`，暂不引入 Room/Hilt/KSP | KSP 最新稳定版 2.3.16 与 Kotlin 2.5.0 不匹配， Room 注解处理器与 Hilt 均依赖 KSP；为避免未经实测的版本组合，阶段 1 用纯 Kotlin 密文文件存储与手动依赖容器 | 阶段 2 在 KSP 兼容后评估是否迁移 Room/Hilt；当前代码分层的单向依赖保持不变 |
| ADR-012 | 后端写用例在返回前显式 `conn.commit()` | FastAPI 生成器依赖退出发生在响应发送之后，客户端紧随其后的请求可能读到未提交数据；提交必须在响应构造前完成，SSE 事件也必须在提交后发布 | 每个写用例多一行显式提交，但根除了读写竞态 |
| ADR-013 | 信封附 `self_ciphertext` 自留密文 | HPKE 用对方公钥加密，发送方自身无法解开已发密文；若不同时保存一份自己可解的同文副本，卸载换机后己方历史无法还原 | 单条信封密文体积约翻倍，两人体量可忽略；服务端仍不可读 |
| ADR-014 | SSE 端点在流开始前短连接鉴权 | 若沿用 `get_db` 生成器依赖，长连接会一直占用 SQLite 句柄；并发订阅会耗尽连接并引发跨线程使用错误 | 鉴权逻辑与常规依赖重复数行，统一封装为 `_authenticate` |

## 11. 与旧项目的对照

| 维度 | haoche-eonest | 栖安 · Aerie |
|---|---|---|
| Android 端 | Java + WebView + JS 桥 | Kotlin + Jetpack Compose，无 WebView |
| 内容可见性 | 服务端明文存消息与图片路径 | 服务端只存密文信封与密文文件 |
| 明文传输默认值 | `usesCleartextTraffic=true`、混合内容常开 | 仅 HTTPS，OkHttp 限制固定域名，不申请无关权限 |
| 发布包 | 后台改包重签 APK | Gradle 标准签名 + CI 产出 |
| 文件组织 | 单文件 1500–1900 行 | 分层分包，单文件 ≤ 300 行护栏 |
| 工程基线 | 缺 `.gitignore` / `.env.example` / 测试 | 三者齐备，含契约测试与真机验收清单 |
