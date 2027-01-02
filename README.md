# 栖安 · Aerie

> 栖于彼此，安于日常。
> A quiet nest for two.

[![CI](https://github.com/xiaoyu-hue/qian-aerie/actions/workflows/ci.yml/badge.svg)](https://github.com/xiaoyu-hue/qian-aerie/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/xiaoyu-hue/qian-aerie?display_name=tag&sort=semver)](https://github.com/xiaoyu-hue/qian-aerie/releases)
[![License: Apache-2.0](https://img.shields.io/badge/%F0%9F%93%84%20Code-Apache%202.0-blue.svg)](LICENSE)
[![Docs: CC BY 4.0](https://img.shields.io/badge/%F0%9F%93%9A%20Docs-CC%20BY%204.0-lightgrey.svg)](docs/LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](#环境要求)
[![Tests](https://img.shields.io/badge/tests-93%20%2B%20150%20passing-brightgreen)](#测试与质量)

![Kotlin](https://img.shields.io/badge/Kotlin-2.5-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Google Tink](https://img.shields.io/badge/Google%20Tink-HPKE%20%2F%20AEAD-4285F4?logo=google&logoColor=white)
![FastAPI](https://img.shields.io/badge/FastAPI-0.169-009688?logo=fastapi&logoColor=white)
![SQLite](https://img.shields.io/badge/SQLite-WAL-003B57?logo=sqlite&logoColor=white)
![Python](https://img.shields.io/badge/Python-3.12-3776AB?logo=python&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-9.8-02303A?logo=gradle&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)
![GitHub Actions](https://img.shields.io/badge/GitHub%20Actions-CI%20%C3%97%205-2088FF?logo=githubactions&logoColor=white)
![Roborazzi](https://img.shields.io/badge/Roborazzi-%E8%A7%86%E8%A7%89%E5%9B%9E%E5%BD%92-7F52FF)

**栖安 · Aerie** 是一个面向两个人的、端到端加密、自托管的私密空间 Android 应用：消息与照片在手机上加密后才上传，服务器只保存密文，不持有解密密钥，也不提供官方托管服务。它适合希望「自己掌握服务器和数据」的两个人，而不是一个公开社交产品。

当前版本 **v1.5.0**（2027-01-02）交付了导入加密备份（先验 GCM 与身份再合并，不覆盖现有数据）与崩溃日志脱敏（仅本机落盘、不记录异常 message）；1.4.1 为 1.4.0 安全加固版：修复刷新令牌可重置按账号限流、位置状态 AAD 上下文绑定、常用地点与草稿明文落盘、瓦片模板内网绕过，并补齐应用锁 PIN 常数时间比较；1.4.0 在 1.3.0 基础上交付了位置共享（前台服务、暂停共享、免打扰时段、可配置瓦片地图与常用地点）、相册「有定位」筛选；服务端为位置状态新增独立覆盖式密文通道（只保留最新一条，不积累轨迹）；1.3.0 交付应用锁（生物识别 + PIN 兜底）、最近任务遮罩、Roborazzi 视觉回归与模拟器冒烟；1.2.0 交付本地存储迁 SQLite、架构分层回收、导出双人加密备份、解除配对与彻底清除；1.1.1 含注册门禁（邀请码 / 关闭注册）、PoW 人机验证与服务端/客户端安全加固。无内容推送等能力尚未实现，列在[路线图](#版本与路线图)中，请以实际代码与测试为准。

---

## 🐣 先给不熟悉技术的你：30 秒看懂栖安

> 如果你只想知道「这东西是什么、怎么用」，读这一节就够了；后面的内容是给想自己部署、自己构建或审查代码的人准备的。

**栖安是一款给两个人用的私人聊天 App**——比如你和你的爱人。它最大的特点是：**你们聊了什么、拍了什么照片，只有你们俩的手机能看**。存放消息的服务器（一台你自己租的或家里的小机器）收到的全是一堆乱码，它既看不懂也解不开。

| 栖安是什么 | 栖安不是什么 |
|---|---|
| 只属于两个人的私密聊天与共享相册 | ❌ 不是微信/QQ 那样的公开社交产品，没有陌生人、没有群聊、没有朋友圈 |
| 消息和照片加密后才离开手机 | ❌ 服务器管理员（哪怕是你自己）也**看不到聊天内容** |
| 数据存在你自己部署的服务器上 | ❌ 没有官方服务器，也**不会替你保管账号**——丢了恢复密钥就找不回加密数据 |
| 开源免费，代码全部公开可审查 | ❌ 不是下载即用：需要先部署一台后端服务器（约 10 分钟，见[快速开始](#快速开始)） |

**用起来只需要三步**：

```mermaid
flowchart LR
  A["① 部署服务器<br/>一条 docker 命令<br/>（约 10 分钟）"] --> B["② 安装 App<br/>从 Releases 下载 APK<br/>填入服务器地址"]
  B --> C["③ 配对<br/>一方生成 6 位配对码<br/>另一方输入，双方确认 6 个表情"]
  C --> D["💬 开始聊天<br/>消息、照片、纪念日、<br/>桌面小组件、应用锁"]
```

**几个词先解释清楚**（后面文档会反复出现）：

| 术语 | 大白话解释 |
|---|---|
| 端到端加密 | 消息在**发送方的手机上**就锁进保险箱，钥匙只在你们两台手机手里；中间的服务器只搬运「保险箱」，打不开 |
| 自托管 | 服务器由你自己租用/搭建并管理，数据不经任何公司之手；代价是你需要维护这台机器 |
| 配对 | 把两台手机绑定成「一对」的过程：一方生成 6 位配对码，另一方输入，然后双方各自核对 6 个表情是否一致（防止有人冒充） |
| 恢复密钥（助记词） | 换手机或误删 App 时找回身份的 24 个英文单词，**项目里最重要的东西**，请抄在纸上离线保存 |
| 信封 | 一条加密后的消息。服务器只看到「信封」外壳和大小，看不到里面的内容 |
| 应用锁 | 每次离开 App 再回来都要验证指纹/面容或 PIN，防止别人拿起你的手机直接翻聊天记录 |

**常见疑问**：

- **没有服务器能用吗？** 不能。栖安刻意不提供官方服务器——这正是「数据归你」的前提。最低配置的云主机（约 ¥30/月）或家里的旧电脑 + 内网穿透都可以。
- **服务器坏了消息会丢吗？** 手机本地已收到的聊天记录和照片还在；服务器只影响「没收到的新消息」的转存。所以仍然建议定期打包服务器的 `data/` 目录。
- **换手机怎么办？** 在旧手机上确认已备份恢复密钥，新手机登录时输入 24 词即可恢复身份和全部历史密文。
- **想撤底删掉所有数据？** 设置 → 数据与关系：先「导出加密备份」留档，再「彻底清除」（需手工输入「清除」确认），服务器和手机上的数据都会清空。

想了解更多细节？下面的目录每一节都从「是什么」讲到「怎么验证」。

---

## 目录

- [为什么做这个项目](#为什么做这个项目)
- [核心特性](#核心特性)
- [安全与加密模型](#安全与加密模型)
- [系统架构](#系统架构)
- [技术栈](#技术栈)
- [环境要求](#环境要求)
- [快速开始](#快速开始)
- [部署后端](#部署后端)
- [构建 Android 客户端](#构建-android-客户端)
- [正式签名与发布](#正式签名与发布)
- [测试与质量](#测试与质量)
- [版本与路线图](#版本与路线图)
- [项目结构](#项目结构)
- [文档索引](#文档索引)
- [开源许可](#开源许可)
- [致谢](#致谢)
- [第三方依赖与许可](#第三方依赖与许可)
- [参与贡献](#参与贡献)
- [免责声明](#免责声明)

---

## 为什么做这个项目

市面上的情侣应用大多把聊天与照片明文存放在运营方数据库里；完全点对点的方案又要求双方同时在线，离线通知不可靠。栖安取中间路线：保留一台低成本、常在线的自托管服务器，负责账号、配对、密文转存与离线投递，但**内容在发送端加密、在接收端解密**。

服务器能够看到的只有账号邮箱、密码哈希、配对关系、密文字节、文件大小与连接时间；看不到消息正文、照片内容。这一边界在[安全与加密模型](#安全与加密模型)与应用内「加密边界」提示中如实写明，不隐藏、不弱化。

**明确不做的事**：不做公开动态、陌生人社交、群聊与评论区；不做官方托管服务；不收集分析数据、不内置广告与第三方统计；1.0.x 不提供 iOS / Web 客户端。

## 核心特性

### 已实现（1.4.0）

| 模块 | 能力 |
|---|---|
| 账号 | 邮箱注册 / 登录 / 退出登录（退出时调用服务端撤销会话并清理本机消息、照片缓存、纪念日与已解明文缓存）；密码经 PBKDF2-HMAC-SHA256 加盐哈希存储，服务端只保存会话令牌哈希；每个账号最多保留 2 个有效会话；请求撞到 401 时客户端自动调用 `/v1/auth/refresh` 换新令牌并重试一次；1.1.1 起服务端可选注册门禁（开放 / 邀请码 / 关闭）与 PoW 人机验证（ALTCHA，默认关闭） |
| 配对 | 6 位配对码（15 分钟有效）；按账号计错，连续输错 5 次锁定该账号 15 分钟（不使对方生成的待用码作废）；双方交换身份公钥后各自派生 **6 个表情**做带外确认；两端都确认后才写入配对关系，防止服务端替换公钥 |
| 端到端加密 | Google Tink HPKE（`DHKEM_X25519_HKDF_SHA256_HKDF_SHA256_AES_256_GCM`）；AAD 绑定 `v1|pair_id|sender_id|kind|client_msg_id`（不含 `schema_version`）；设备私钥由 Android KeyStore 的 AES-256-GCM 密钥封装为 `identity.sealed`，私钥明文不落普通文件 |
| 换机恢复 | BIP-39 **24 词恢复密钥**；私钥封装副本可备份到服务端（仅本人可取）；重装后输入助记词恢复身份、拉取历史密文并解密；错误助记词明确提示不匹配 |
| 聊天 | 加密文字与图片、时间分隔、已读回执（可在设置关闭；不提供送达回执）、2 分钟内撤回、长按复制与撤回、失败重试；草稿保存、离线行内提示；SSE 在线时低频兜底轮询、断线后 30 秒轮询 |
| 离线与弱网 | 文字与图片先本地加密入发件箱并乐观上屏，网络恢复后严格按序补传；图片密文按 `client_msg_id` 幂等上传，不产生重复文件 |
| 图片 | 长边 ≤ 1600 px、JPEG 质量 82（超 2 MB 时逐级降至 40，仍超限则拒绝发送）、EXIF 方向与镜像校正；每张图片使用一次性 AES-256-GCM 文件密钥，文件密钥由 HPKE 信封保护；本地缓存仅存应用沙箱，可导出到系统相册 |
| 共享相册 | 按月分组网格、分页加载（每页 60 张，可连续增长）、图片详情与共享元素转场、收藏与收藏筛选、**「有定位」筛选**（按拍摄时是否可获得定位的加密标记过滤，不额外上传坐标）、隐藏与「已隐藏」筛选恢复（仅本机隐藏，对方仍可见）、导出到系统相册（Android 8–9 与 10+ 分支）；长按图片消息可「收藏到时刻」；**拍照入口**（系统相机 + FileProvider，临时文件用完即清） |
| 首页、纪念日与设置 | 「在一起的第 N 天」（按自然日口径）、快捷入口、**纪念日**添加/删除与首页最近 3 个倒数（按年循环，2 月 29 日平年回落 2 月 28）、配对与恢复密钥备份状态、重新备份恢复密钥、已读回执开关、跟随系统 / 浅色 / 深色主题（切换即时生效）、版本号、「加密边界」与已隐藏说明、退出登录（带二次确认） |
| 数据与关系 | **导出双人加密备份**（`.aeriebackup`）：输入 24 词恢复密钥，密钥经 PBKDF2-HMAC-SHA512 派生，AES-256-GCM 整体加密消息信封、纪念日、相册标记与照片；导出后立即读回校验（格式版本、口令、完整性、照片数与清单一致），读回失败明确提示；**解除配对**：调用服务端把配对置为解除并取消双方待确认码，本机清配对状态、发件箱与消息缓存，服务器上的密文保留；**彻底清除**：调用服务端清空该账号的信封、照片密文、配对关系、待确认码、设备公钥与恢复备份，再清空本机全部数据回到登录页，账号保留可重新登录；两项均带二次确认，「彻底清除」需手工输入「清除」。**导入加密备份**（1.5.0）：选择 `.aeriebackup` 并输入同一 24 词，先流式验证 GCM 标记、清单条目数与身份公钥，再按 `client_msg_id` / id 去重合并到本机，不覆盖既有数据、不删除现有内容；换机须先恢复同一云端身份 |
| 安全 | **应用锁**：退到后台再回到栖安时要求解锁；设备支持生物识别（指纹/面容）时优先弹出系统生物识别，PIN（4–6 位数字）始终可用作兜底；PIN 经 AndroidKeyStore AES-GCM 封装后落盘，不存明文；连续失败 5 次进入 30 秒冷却；**最近任务遮罩**：开启后任务切换器中的栖安预览不显示内容 |
| 位置共享 | 前台服务按 60 秒间隔用原生 `LocationManager` 采集粗粒度坐标（不依赖 Google Play 服务），经 HPKE 加密后提交到服务端独立 `PUT/GET /v1/presence` 通道；**服务端仅保留每对配对的最新一条密文，不积累轨迹、不进消息信封与备份**。默认只上报约 500 米粗化坐标与常用地点文字摘要（如「在家」「公司附近」），精确坐标需本人显式授权；首页显示对方状态与更新时间、支持一键暂停共享与恢复（暂停状态加密通知对方）；免打扰时段（默认 23:00–07:00，可配置）按本地时间自动暂停；定位权限被收回时首页提示开启，不反复弹权限框；详情页自绘瓦片地图，瓦片服务地址由部署者/用户配置（默认无底图坐标网格，不内置第三方密钥或域名），瓦片失效仍可看文字摘要；拍照可附带「有定位」加密标记供相册筛选 |
| 桌面小组件 | 3 个 Glance 小组件：「在一起天数」「对方状态」（仅读信封元数据：最近往来时间与今日条数，不接触密文）「快捷心意」（点按预填草稿，确认后才发送）；收发消息、完成发送与退出登录后主动刷新 |
| 设计系统 | Material 3 风格的色彩、字体、圆角与动效定义，间距/触控目标/字号令牌（`AerieSpacing`、`AerieSizes`、`AerieFontSizes`）已在界面与小组件统一使用，界面文案集中在 `res/values/strings.xml`；深色模式、共享组件库；对比度按 WCAG 校准，聊天输入框支持 1–4 行；200% 字号与 TalkBack 实机走查列为 1.2 项；详见 [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) |
| 本地存储 | 消息信封、离线发件箱、相册收藏/隐藏存于 SQLite（`aerie.db`，原生 `SQLiteOpenHelper`，不引入 Room）；旧版 JSON 数据首次启动自动迁移并重命名为 `.migrated`，损坏文件隔离为 `.bad` 不阻塞启动；发件箱文件密钥仅保存 KeyStore 封装值，旧行解封失败时回落迁移时保留的字段 |
| 工程质量 | 源码体量与函数长度护栏、页面层不直连网络/存储（`check_layers`）、禁止明文流量与凭证入库、SPDX 与禁用命名检查、后端 93 项单元测试（覆盖率门槛 ≥ 85%）、Android 150 项单元测试（含 11 项 Robolectric Compose 界面测试与 11 项 Roborazzi 视觉基线）、Android Lint、视觉基线随仓库管理并在 CI 校验、CI 五作业含 Docker 构建冒烟与模拟器仪器测试冒烟（详见[测试与质量](#测试与质量)） |

### 尚未实现（路线图）

| 版本 | 计划内容 |
|---|---|
| 1.1（已交付） | 3 个 Glance 桌面小组件（天数 / 对方状态 / 快捷心意）、纪念日配置、会话令牌自动刷新；1.1.1 增补注册门禁（邀请码 / 关闭注册）、PoW 人机验证与服务端/客户端安全加固 |
| 1.2.0（已交付） | 本地存储迁 SQLite（消息信封、发件箱、相册收藏/隐藏，旧 JSON 自动迁移）、架构分层回收（页面层经容器门面与用例访问，护栏强制）、导出双人加密备份、解除配对、彻底清除（服务端 `DELETE /v1/pair`、`DELETE /v1/account/data`） |
| 1.3.0（已交付） | 应用锁（生物识别优先 + PIN 兜底，PIN 经 KeyStore 加密落盘、连续失败 5 次冷却 30 秒）、最近任务遮罩（`FLAG_SECURE`）、Roborazzi 视觉回归（9 张基线随仓库，CI 校验）、模拟器冒烟作业 |
| 1.4.0（已交付） | 位置共享（前台服务 + 原生 `LocationManager`、粗化坐标与常用地点摘要、显式精确授权、一键暂停、免打扰时段、可配置瓦片地图）、相册「有定位」筛选、服务端独立覆盖式 `presence` 密文通道 |
| 1.4.1（已交付） | 第四次模拟攻击后的安全加固：按账号 ID 限流（刷新令牌不重置）、位置状态 AAD 绑定配对上下文（服务端强校验 + 客户端本地期望值解密）、常用地点与聊天草稿经 KeyStore 封装落盘、瓦片模板内网黑名单补全且禁跟随重定向、PIN 常数时间比较 |
| 1.5.0（已交付） | 导入加密备份（流式验证 GCM 与身份公钥后去重合并，不覆盖现有数据）、崩溃日志脱敏（仅本机落盘，不记录异常 message） |
| 1.2（计划中） | 无内容推送（极光 JPush + 厂商通道）与锁屏提醒；版本更新提示；真机无障碍走查、厂商 ROM 保活与后台实测、2000 张照片内存峰值采集 |
| 暂不计划 | 群聊、陌生人社交、公开动态；iOS / Web 客户端；语音消息与音视频通话（PRD 曾列为延后项，尚未排期）；「一起听 / 一起看」 |

## 安全与加密模型

> 🐣 **一句话版本**：你们的手机各有一对「钥匙」（公钥用来锁、私钥用来开），每条消息都用一次性钥匙加密；服务器只见过公钥和乱码；24 词助记词是私钥的「图纸」，换手机时凭它重造钥匙。以下小节是这套机制的精确描述。

### 信任边界

| 角色 | 能看到 | 看不到 |
|---|---|---|
| 服务端 | 邮箱、密码哈希、配对关系、信封大小与时间戳、文件大小、密文信封与密文文件（不记录登录 IP，审计日志表未启用） | 消息正文、照片内容、解密密钥、助记词 |
| 推送服务（启用后） | 设备 token、一条「有新消息」的无内容唤醒指令 | 消息正文与发送者内容 |
| 地图服务（启用后） | 瓦片请求（可用自建瓦片规避） | 位置状态密文中的坐标、常用地点名称与文字摘要 |
| 位置状态通道 | 密文长度、更新时间与发送方归属（只保留最新一条，不积累轨迹） | 坐标、精度、电量、常用地点名称与暂停状态 |
| 另一方手机 | 双方共享的内容 | 对方未发送的内容、对方私钥、对方助记词 |

### 加密设计要点

- **密钥协商**：X25519 身份密钥对，HPKE 封装每条消息的一次性对称密钥；密文由 Tink 生成 encapsulated key、nonce 与 AEAD 密文，客户端不自行拼装随机数。
- **关联数据**：AAD 固定为 `v1|{pair_id}|{sender_id}|{kind}|{client_msg_id}`，防止密文跨会话、跨发送者、跨消息类型或跨版本挪移与重放。
- **自留密文**：发送时同时用自己公钥加密一份 `self_ciphertext`，服务端只回传给发送者本人，用于换机后重建完整双边时间线。
- **服务端零解密**：服务端只校验 `schema_version`、配对归属、发送者身份、AAD 长度与大小配额，不解析 `ciphertext`，日志不记录正文与密钥。
- **恢复**：24 词助记词（256 bit 熵）派生解封密钥，解密备份副本中的设备私钥；助记词只由用户离线保管，服务端不存明文。
- **传输**：业务接口只走 HTTPS（Release 包禁止明文流量；Debug 包通过 network security config 额外信任 `debug_cas.pem` 中的测试 CA，仍只允许 HTTPS）。

### 已知局限（如实声明）

- 当前使用长期身份公钥封装，**没有完整前向保密**：若设备私钥事后泄露且攻击者已保存历史密文，历史内容可能被解密。后续会评估会话密钥与 ratchet。
- 服务端仍然可见通信元数据（谁在何时通信、文件大小、位置状态密文长度与更新时间）；自托管只是降低暴露面，不承诺匿名。
- 已解锁且已取得 root 的设备不在防御范围之内；应用锁与最近任务遮罩已于 1.3.0 交付（生物识别路径需真机复核）。
- 导出的 `.aeriebackup` 备份包安全性完全依赖 24 词恢复密钥：助记词遗失则无法解密，助记词泄露则备份可被解开，请与设备分开离线保管；导入前须先在当前设备恢复同一身份公钥，否则会被拒绝。
- 位置共享默认只提供约 500 米粗化坐标；开启精确位置前请确认对方是否已获授权。前台服务与后台采集受厂商 ROM 省电策略影响，不伪造「在线」状态。
- 推送到达率取决于厂商通道与 ROM 策略，1.2 才会引入推送并如实记录实测结果。

完整威胁模型、密钥生命周期与上线前检查清单见 [docs/SECURITY_AND_PRIVACY.md](docs/SECURITY_AND_PRIVACY.md)。发现漏洞请按 [SECURITY.md](SECURITY.md) 私下报告，不要公开提 Issue。

## 系统架构

```mermaid
flowchart LR
  subgraph A["手机 A · Android 客户端"]
    UI_A["Compose UI<br/>feature/*"] --> DOM_A["domain/*<br/>纯 Kotlin 用例"]
    DOM_A --> CRY_A["core/crypto<br/>Tink HPKE · KeyStore · BIP-39"]
    CRY_A --> ST_A["core/storage<br/>信封 / 发件箱 / 相册 / 媒体"]
    NET_A["core/network<br/>Retrofit · OkHttp · SSE"] --> DOM_A
  end
  subgraph B["手机 B · Android 客户端"]
    UI_B["Compose UI"] --> DOM_B["domain/*"]
    DOM_B --> CRY_B["core/crypto"]
    CRY_B --> ST_B["core/storage"]
    NET_B["core/network"] --> DOM_B
  end
  subgraph S["自托管后端"]
    API["FastAPI /v1<br/>auth · pair · envelopes · media · events"]
    API --> DB[("SQLite WAL<br/>账号 / 配对 / 密文信封")]
    API --> BLOB[("密文文件<br/>/data/blob")]
    API --> BUS["内存事件总线<br/>SSE 仅推送信封 id"]
  end
  NET_A <-->|"HTTPS · Bearer · 仅密文"| API
  NET_B <-->|"HTTPS · Bearer · 仅密文"| API
```

- **客户端分层**：`feature`（Compose 界面）→ `domain`（纯 Kotlin 用例）→ `core`（`crypto` / `storage` / `network` / `media` / `designsystem`）与 `data`（WorkManager 发件箱补传）。页面层不直接访问网络客户端、偏好与存储对象，统一经 `AppContainer` 门面与用例访问，由护栏 `check_layers` 强制（1.2.0 已完成分层回收）。
- **后端分层**：`interfaces`（FastAPI 路由与鉴权）→ `application`（业务服务）→ `domain`（规则）← `infrastructure`（SQLite、事件总线、安全工具）。单进程即可运行，不依赖 Redis 或消息队列。
- **投递机制**：客户端优先保持 `/v1/events` 的 SSE 长连接（只推送 `{"type":"new_envelope","id":N}`；单账号最多 3 条连接，超限时服务端断开最旧一条）；断线后以 `since` 游标增量拉取补齐；SSE 在线时保留 300 秒兜底轮询，断线后提升为 30 秒轮询。
- **数据目录**：所有运行数据集中在 `/data`（SQLite 数据库 `aerie.db`、密文文件、日志），备份即打包该目录；不提供管理后台，仅保留 `/v1/health` 健康检查。

接口契约、数据表结构、信封格式与架构决策记录见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)，产品规格见 [docs/PRD.md](docs/PRD.md)。本仓库只有 `interfaces` 层提供 HTTP 入口，其余层不感知 HTTP。

## 技术栈

| 层 | 选型 |
|---|---|
| Android 客户端 | Kotlin 2.5.0、Jetpack Compose（Material 3，BOM 2026.12.00）、Navigation Compose、WorkManager、Coil 2.7.0、ExifInterface、Glance AppWidget 1.2.0（桌面小组件）；minSdk 26（Android 8.0），targetSdk 36，compileSdk 37 |
| 端上加密 | Google Tink Android 1.24.0（HPKE / AEAD）、Android KeyStore、BIP-39 助记词 |
| 网络 | Retrofit 3.0.0 + OkHttp 5.5.1 + 手写 SSE 读取 |
| 后端 | Python 3.12、FastAPI 0.169.1、Uvicorn 0.58.0、SQLite（WAL 模式） |
| 部署 | Docker Compose（单 API 容器，非 root 运行）、Caddy 反向代理示例；可选 Tailscale / Headscale 组网 |
| 构建与质量 | Gradle 9.8.2、AGP 9.5.3、Kotlin Compose 插件、Python 标准库 `unittest` + `coverage`、GitHub Actions（护栏、后端测试与覆盖率门槛、Android 构建单测与 Lint、Docker 镜像构建与健康检查、模拟器仪器冒烟） |

依赖版本集中锁定在 `android/gradle/libs.versions.toml` 与 `server/requirements.lock`，不在源码中散落版本号。

> 说明：设计文档早期提到过 Hilt、Room、Jetpack Glance、极光推送等候选方案；Hilt 与 Room 未引入（使用手写容器与原生 SQLite + 内存缓存），Glance 已随 1.1.0 引入，推送仍未引入。以本表与构建脚本为准。

## 环境要求

| 用途 | 要求 |
|---|---|
| 构建 Android | JDK 21；Android SDK（compileSdk 37，build-tools 36.0.0 及以上）；macOS / Linux / Windows 均可；首次构建需联网拉取依赖 |
| 运行后端（本地） | Python 3.12（3.11 也可运行测试，依赖版本按 `requirements.lock` 安装） |
| 部署后端 | Docker 与 Docker Compose；一台常在线主机（低配 VPS / NAS / 闲置电脑）；一个可达的 HTTPS 域名或 Caddy 自动签发 |
| 运行设备 | 两台 Android 8.0+ 手机（若要双实例真机验收，也可用一台手机安装第二个实例） |

> 栖安不提供公共服务器。使用前需要自备后端并完成 HTTPS 配置，否则客户端没有可连接的地址。

## 快速开始

### 1. 克隆与本地检查

```bash
git clone https://github.com/xiaoyu-hue/qian-aerie.git
cd qian-aerie

python3 scripts/check_guardrails.py
```

### 2. 运行后端测试（不启动服务）

```bash
PYTHONPATH=server python3 -m unittest discover -s server/tests -v
# 期望：93 项全部通过
```

Python 依赖只在启动服务时需要安装：

```bash
cd server
python3 -m venv .venv && source .venv/bin/activate   # Windows: .venv\Scripts\activate
pip install -r requirements.lock
```

### 3. 启动后端（本地开发）

```bash
cd server
export AERIE_DB="$PWD/data/aerie.db"
export AERIE_BLOB_DIR="$PWD/data/blob"
export AERIE_LOG_DIR="$PWD/data/logs"
mkdir -p "$AERIE_BLOB_DIR" "$AERIE_LOG_DIR"
uvicorn aerie.main:app --host 127.0.0.1 --port 8000
```

确认服务可用：

```bash
curl http://127.0.0.1:8000/v1/health
# {"ok":true}
```

客户端只接受 `https://` 地址。本地联调有两种方式：

- 用 Caddy 或任意反代在本地提供 HTTPS（证书由系统信任的 CA 签发），真机连局域网地址、模拟器连宿主机地址；
- 或运行 `python3 scripts/generate_debug_cert.py --out-dir /你的证书目录 --ca-cert android/app/src/debug/res/raw/debug_cas.pem` 临时生成本地调试 CA 与带 `localhost` / `127.0.0.1` / `10.0.2.2` SAN 的服务器证书，重新构建 Debug 包后即可用 `https://10.0.2.2:<端口>` 联调（该脚本只用于本地调试，不用于正式发布）。

Debug 包通过 `android:networkSecurityConfig` 额外信任 `debug_cas.pem` 中的测试 CA（仓库内为占位证书，不对应任何可用私钥）；**Release 包不信任测试 CA，只信任系统 CA 且只允许 HTTPS**。

## 部署后端

正式使用必须为后端配置 HTTPS。仓库提供 Docker 镜像构建文件、单服务 Compose 配置与 Caddy 反代示例：

```bash
cd server
cp .env.example .env
# 编辑 .env（通常保持默认即可，AERIE_ENDPOINT 可选）
docker compose up -d --build
curl http://127.0.0.1:8000/v1/health
```

服务组成：

| 服务 | 端口 | 说明 |
|---|---|---|
| `aerie-api` | 8000 | 对外业务接口，经 Caddy 反代暴露 HTTPS；容器内以 uid 1000 运行 |

> 事件总线在进程内存中，只支持单实例运行，不要用多副本共享同一个 SQLite 文件。

**运行期开关与保护**（完整清单见 `server/.env.example`，默认值均不改变旧行为）：

- 注册门禁：`AERIE_REGISTRATION_MODE=open|invite|closed`，`invite` 模式校验 `AERIE_INVITE_CODE`（至少 8 位）；
- 人机验证：`AERIE_POW_ENABLED=1` 与 `AERIE_POW_SECRET`（至少 16 位）开启后，注册与登录需完成 ALTCHA PoW 挑战（旧客户端会返回 `pow_required`，请先升级 1.1.1 客户端再开启）；
- 限流与配额：接口默认按账号/路径限流（`AERIE_RATE_LIMIT_ENABLED=0` 可临时关闭）；媒体总量默认上限 10 GB（`AERIE_MAX_TOTAL_MEDIA_BYTES`），另有 512 MB 磁盘剩余保护；单账号 SSE 最多 3 条连接；
- 代理信任：`AERIE_TRUSTED_PROXY_IPS` 默认 `127.0.0.1`；经 Caddy 反代且覆盖 `X-Forwarded-For` 时才显式放开，**不要把 8000 端口直接暴露又配置该变量**；
- 容器加固：Compose 已限制内存 512 MB / CPU 1.0 / PID 128、只读根文件系统、`no-new-privileges`、丢弃全部 capability 与日志轮转；基础镜像以多架构索引 digest 固定，构建脚本不会漂移。

反向代理示例见 `server/Caddyfile.example`（替换域名后放到 Caddy 配置目录，自动申请证书并添加 HSTS 等安全响应头）。

**备份与恢复**：所有运行数据都在挂载的 `server/data`（容器内 `/data`）目录，停止写入后打包该目录即可；恢复时解压回原位置并重启容器。备份里是账号元数据与密文，**不含恢复密钥**，换机或灾难恢复仍需要用户自己的 24 词助记词。

**可选组网**：不希望暴露公网端口时，可用 Tailscale / Headscale 等私有组网，仅让两台手机访问后端；此时仍需为该内网地址配置可信 HTTPS 证书（或使用组网自身的 HTTPS 能力）。

## 构建 Android 客户端

```bash
cd android
./gradlew assembleDebug                       # Windows: gradlew.bat assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest                   # 150 项单元测试（含 Compose 界面测试）
./gradlew verifyRoborazziDebug                # 视觉基线校验（基线在 app/src/test/roborazzi-baseline/）
./gradlew recordRoborazziDebug                # 界面有意变更后重录基线
```

首次打开应用时在登录页填写服务器地址（`https://你的域名`），注册两个账号后按应用内引导完成配对。

**单手机双实例**：用 `-PaerieTestInstance=b` 构建第二个可共存包名 `app.aerie.qian.b`（应用名「栖安 B」），用于在同一台手机上验证配对与收发：

```bash
./gradlew assembleDebug -PaerieTestInstance=b
```

## 正式签名与发布

- 维护者的正式签名 keystore（别名 `qian.app`，RSA 4096，证书 SHA-256 `90:03:A3:29:2B:16:90:AC:00:A7:65:37:50:25:94:FB:A4:50:F7:08:37:72:9A:7D:B7:C9:5E:22:55:E2:B2:F8`）与口令**离线保管，不在仓库中**；
- `v1.0.0` 的 `qian.app.apk` 由该证书签名（APK Signature Scheme v2），`v1.0.1`、`v1.1.0`、`v1.1.1`、`v1.2.0`、`v1.3.0`、`v1.4.0`、`v1.4.1`、`v1.5.0` 沿用同一证书（`versionCode` 依次为 1–9），附在 [Releases](https://github.com/xiaoyu-hue/qian-aerie/releases) 页面并提供 SHA-256 校验值；
- 在本地 `~/.gradle/gradle.properties` 或环境变量配置 keystore 路径与口令后执行 `./gradlew assembleRelease`，产物为 `android/app/build/outputs/apk/release/qian.app.apk`；未配置时产出 `app-release-unsigned.apk` 并在日志中提示；配置不完整会直接报错；
- fork 自建者不能使用维护者的证书，需要生成自己的 keystore。完整步骤、验证命令与注意事项见 [docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md)。

校验下载到的 APK：

```bash
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --print-certs qian.app.apk
sha256sum -c SHA256SUMS.txt   # Release 附件中包含
```

## 测试与质量

| 检查 | 规模 | 命令 / 位置 |
|---|---|---|
| 护栏 | 文件体量、函数长度、权限、明文流量、硬编码凭证、SPDX 头与禁用命名扫描 | `python3 scripts/check_guardrails.py` |
| 后端单元测试 | 93 项（配对状态机与账号级锁定、加密隔离、越权访问、幂等、SSE 会话复查与连接上限、上传下载与全局配额、限流（含刷新令牌不重置额度）、请求体上限、统一错误格式、注册门禁与 PoW、refresh 轮换、解除配对与彻底清除、位置状态覆盖/AAD 绑定/SSE 提醒 5 项） | `PYTHONPATH=server python3 -m unittest discover -s server/tests` |
| 后端覆盖率 | `coverage` 统计，CI 门槛 ≥ 85%（当前约 90%） | `cd server && PYTHONPATH=. python3 -m coverage run --source=aerie -m unittest discover -s tests && python3 -m coverage report --fail-under=85` |
| Android 单元测试 | 150 项（加解密、AAD 绑定、篡改与错误密钥、媒体加密、恢复时间线、相册分页、已读聚合与复合键、明文 LRU 缓存、小组件信封元数据解析、抓包脱敏、恢复校验顺序、发件箱重试策略、完整性指纹校验、PoW 求解、JSON 错误解析、媒体 id 校验、SQLite 旧 JSON 迁移与损坏隔离/发件箱重试/相册标记 8 项、加密备份读写/流式读取/篡改校验 7 项、备份导入往返/幂等合并/身份与篡改拒绝 3 项、崩溃日志脱敏 3 项、应用锁 PIN 与冷却/关闭清理 7 项、位置编解码/粗化/免打扰/瓦片模板/加密构造 12 项、相册有定位筛选 1 项、私密偏好 KeyStore 密封与旧明文迁移 2 项，以及 11 项 Robolectric Compose 界面测试 + 11 项 Roborazzi 视觉基线：消息气泡/撤回/重试、输入行、错误栏、日期分隔、纪念日区块、设计系统组件、登录页亮暗与 200% 字号、解锁页、位置共享分组、位置详情） | `cd android && ./gradlew testDebugUnitTest` |
| Android Lint | 静态检查（CI 同步执行） | `cd android && ./gradlew lintDebug` |
| 模拟器仪器冒烟 | 真实 Android 14 运行时（API 34 精简镜像 + KVM），启动登录页、切换注册页并导出截图产物 | 见 `.github/workflows/ci.yml` 的 `emulator` 作业 |
| Docker 冒烟 | `docker compose config` 校验 + 镜像构建 + 容器健康检查（CI 同步执行） | 见 `.github/workflows/ci.yml` 的 `docker` 作业 |

日常自动化检查由 GitHub Actions 五个作业执行：护栏、后端 93 项（覆盖率门槛 85%）、Android 150 项单元测试 + Roborazzi 视觉基线校验 + lintDebug、Docker 构建与健康检查冒烟，以及模拟器作业（Android 14 精简镜像 + KVM 加速，运行仪器冒烟测试并导出登录页截图产物）。1.0.0 发布前的 24 项端到端断言结果随 `v1.0.0` 标签与 Release 留档。真机验收请按 [docs/TESTING_AND_ACCEPTANCE.md](docs/TESTING_AND_ACCEPTANCE.md) 与 [docs/STAGE1_MANUAL_ACCEPTANCE.md](docs/STAGE1_MANUAL_ACCEPTANCE.md) 手工完成，真机无障碍走查、保活与内存峰值仍在 1.2 计划中。

## 版本与路线图

版本号遵循[语义化版本](https://semver.org/lang/zh-CN/)。1.0.0 的交付范围是阶段 1–2 已验收能力；1.1.0 交付桌面小组件、纪念日与会话令牌自动刷新；1.1.1 增补注册门禁、PoW 人机验证与一轮安全加固；1.2.0 完成本地存储迁 SQLite、分层回收、加密备份导出、解除配对与彻底清除；1.3.0 交付应用锁与最近任务遮罩，并建立视觉回归与模拟器冒烟；1.4.0 交付位置共享、可配置地图与相册「有定位」筛选；1.4.1 为第四次模拟攻击后的安全加固；1.5.0 交付导入加密备份与崩溃日志脱敏。推送仍在 1.2 路线图中，文档中已加注说明，不对已交付内容作夸大。

- **1.0.0（2027-01-01）**：首个正式开源版本。配对、端到端加密、换机恢复、聊天、离线收发、共享相册与正式签名。
- **1.0.1（2027-01-01）**：修复配对唯一性与确认幂等、退出登录清理、主题生效、恢复校验顺序、返回键、已读回执、隐藏恢复、导出兼容与抓包脱敏；服务端补请求体上限、限流、并发保护与部署加固；同步文档。
- **1.0.1 加固（2027-01-01）**：Release 开启 R8 混淆与资源收缩，调试代码（抓包、相册种子、测试图片）移入 debug 源集不再进入正式包；启动时校验签名证书指纹防重打包篡改（指纹见 [docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md)）。
- **1.1.0（2027-01-01）**：3 个桌面小组件、纪念日配置、会话令牌自动刷新；修复限流被伪造 `X-Forwarded-For` 绕过与请求体上限被 chunked 绕过，统一 422 校验错误格式。
- **1.1.1（2027-01-01）**：注册门禁（邀请码 / 关闭注册）与 PoW 人机验证；SSE 会话复查、单账号连接上限；配对码错误按账号锁定；登录时序消除；写接口限流与全局媒体配额、磁盘水位保护；统一错误体 `{code,message}`；客户端小组件字段与刷新、已读/撤回方向与缓存键加固、存储损坏兜底、媒体 id 校验与索引缓存、共享网络栈、无障碍与 UI 细节、Lint 清理与 CI 覆盖率/Docker 冒烟；界面文案资源化、间距/字号设计令牌与 Robolectric Compose 界面测试。
- **1.2.0（2027-01-01）**：本地存储迁 SQLite（`AerieDatabase`：信封、发件箱、相册收藏/隐藏，旧 JSON 自动迁移并改名 `.migrated`，损坏文件隔离为 `.bad`）；架构分层回收（新增 `AnniversaryUseCase` 与容器门面，护栏 `check_layers` 强制页面层不直连网络/存储）；服务端新增 `DELETE /v1/pair`（解除配对）与 `DELETE /v1/account/data`（彻底清除）并按账号限流；客户端新增导出双人加密备份（`.aeriebackup`，AES-256-GCM 整体加密并读回校验）、解除配对、彻底清除界面与二次确认；测试后端 87、Android 105。
- **1.3.0（2027-01-02）**：应用锁（生物识别优先 + PIN 兜底，`core/security/AppLock`，PIN 经 KeyStore 封装落盘，连续失败 5 次冷却 30 秒，生物识别经 `androidx.biometric`）；最近任务遮罩（`FLAG_SECURE` 可选开关）；建立 Roborazzi 视觉回归（9 张基线随仓库，CI 校验）；CI 新增模拟器冒烟作业（`aosp_atd` + KVM，仪器测试与截图产物）；测试 Android 125。
- **1.4.0（2027-01-02）**：位置共享（前台服务 + 原生 `LocationManager`，60 秒间隔；默认 500 米粗化坐标与常用地点文字摘要，精确坐标需显式授权；一键暂停并加密通知对方；免打扰时段自动暂停；可配置瓦片地图与无底图降级）；服务端新增 `PUT/GET /v1/presence` 覆盖式状态通道与迁移 `0006_presence.sql`（不积累轨迹、不进消息信封与备份）；相册新增「有定位」筛选与拍照位置标记；测试后端 91、Android 140。
- **1.4.1（2027-01-02）**：第四次模拟攻击修复：按账号 ID 限流（消除刷新令牌重置额度）、位置状态 AAD 绑定配对上下文（服务端强校验 + 客户端本地期望值解密）、常用地点与聊天草稿经 KeyStore 封装落盘（旧明文自动迁移）、瓦片模板内网黑名单补全且禁止跟随重定向、应用锁 PIN 常数时间比较；测试后端 93、Android 142。
- **1.5.0（2027-01-02）**：导入加密备份（`core/backup/BackupReader` 流式读取，先验证 GCM 标记、清单条目数与身份公钥，再按 `client_msg_id` / id 去重合并加密信封、照片、相册标记与纪念日，不覆盖既有数据）；崩溃日志脱敏（`core/security/CrashLog` 仅本机落盘，不记录异常 message，替换 URL/邮箱/令牌/长编码串）；测试后端 93、Android 150。
- **1.2（计划中）**：无内容推送与锁屏提醒；版本更新提示、真机无障碍与厂商 ROM 实测、2000 张照片内存峰值采集。

更细的任务拆分与验收标准见 [docs/IMPLEMENTATION_PLAN.md](docs/IMPLEMENTATION_PLAN.md)。历史变更逐条记录在 [CHANGELOG.md](CHANGELOG.md)。

## 项目结构

```text
qian-aerie/
├── android/                              Android 客户端（Kotlin + Compose）
│   ├── app/src/main/java/app/aerie/qian/
│   │   ├── core/                         设计系统、加密、网络、存储（SQLite）、媒体压缩、备份格式（导出/流式读取）、安全（应用锁/崩溃日志脱敏）
│   │   ├── data/                         WorkManager 发件箱补传
│   │   ├── core/location/                位置模型、粗化与免打扰、瓦片投影、前台服务与一次性采样
│   │   ├── domain/usecase/               配对、消息、相册、恢复、纪念日、导出、位置共享等用例
│   │   ├── feature/                      auth / pairing / home / chat / album / settings / security / location / widgets
│   │   ├── ui/                           应用外壳与导航
│   │   └── AppContainer.kt               手写依赖容器
│   ├── app/src/test/                     150 项单元测试（含 Robolectric Compose 界面测试与 Roborazzi 视觉基线）
│   ├── app/src/test/roborazzi-baseline/   视觉基线截图（11 张，随仓库管理）
│   ├── app/src/androidTest/               模拟器仪器冒烟测试
│   └── gradle/libs.versions.toml         依赖版本目录
├── server/                               自托管后端（FastAPI + SQLite WAL）
│   ├── aerie/
│   │   ├── interfaces/                   路由、鉴权与错误响应
│   │   ├── application/                  账号、配对、信封、媒体、恢复、位置状态、账号数据服务
│   │   ├── domain/                       业务规则
│   │   └── infrastructure/               SQLite、迁移、事件总线、安全工具
│   ├── tests/                            93 项单元测试
│   ├── Dockerfile / docker-compose.yml
│   ├── Caddyfile.example
│   └── requirements.lock
├── scripts/
│   ├── check_guardrails.py               代码护栏检查
│   └── generate_debug_cert.py            本地调试用临时证书生成
├── docs/                                 产品、架构、安全、设计、测试与发布文档
├── .github/workflows/                    CI 流水线（含模拟器冒烟作业）
├── LICENSE                               代码许可（Apache-2.0）
├── NOTICE                                第三方组件与致谢声明
├── SECURITY.md / CONTRIBUTING.md / CODE_OF_CONDUCT.md
└── CHANGELOG.md
```

## 文档索引

| 文档 | 内容 |
|---|---|
| [docs/PRD.md](docs/PRD.md) | 产品定位、用户场景、功能规格、信息架构、交互规则、非功能需求与验收标准 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 分层与模块、加密协议、接口契约、数据模型、架构决策记录 |
| [docs/SECURITY_AND_PRIVACY.md](docs/SECURITY_AND_PRIVACY.md) | 威胁模型、密钥生命周期、配对协议、元数据边界、备份与已知局限 |
| [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) | 三层设计令牌、色彩、字体、间距、圆角、动效、组件与无障碍规范 |
| [docs/IMPLEMENTATION_PLAN.md](docs/IMPLEMENTATION_PLAN.md) | 分阶段任务、交付物、验收步骤、工时估算与回退策略 |
| [docs/TESTING_AND_ACCEPTANCE.md](docs/TESTING_AND_ACCEPTANCE.md) | 单元、协议、接口、手工验收、无障碍与性能清单（历史端到端记录见附录） |
| [docs/STAGE1_MANUAL_ACCEPTANCE.md](docs/STAGE1_MANUAL_ACCEPTANCE.md) | 只有一台手机时的双实例真机验收指引 |
| [docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md) | 正式签名证书信息、keystore 生成、离线备份与打包验证 |
| [SECURITY.md](SECURITY.md) | 漏洞报告渠道、范围与披露原则 |
| [CONTRIBUTING.md](CONTRIBUTING.md) | 贡献流程、许可约定、本地检查与代码护栏 |
| [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) | 社区行为准则 |
| [CHANGELOG.md](CHANGELOG.md) | 所有版本与阶段的变更记录 |

## 开源许可

本项目采用**代码与文档双轨许可**：

| 范围 | 许可证 | 全文 |
|---|---|---|
| 代码（`android/`、`server/`、`scripts/`、`.github/` 等目录下的源代码、配置与构建脚本） | **Apache License 2.0** | [LICENSE](LICENSE) |
| 文档（`README.md`、`CHANGELOG.md`、`CONTRIBUTING.md`、`SECURITY.md`、`CODE_OF_CONDUCT.md`、`NOTICE` 及 `docs/` 下除 `LICENSE` 外的 Markdown） | **Creative Commons Attribution 4.0 International（CC BY 4.0）** | [docs/LICENSE](docs/LICENSE) |
| 第三方组件、依赖与内置数据 | 保留各自原有许可证与版权 | 见 [NOTICE](NOTICE) 与[第三方依赖与许可](#第三方依赖与许可) |

Copyright 2027 xiaoyu-hue.

`LICENSE` 为 Apache License 2.0 官方全文，仅按附录要求将占位符填写为 `Copyright 2027 xiaoyu-hue`；`docs/LICENSE` 为 CC BY 4.0 官方全文，未作改动。版权归属同时记录在 `NOTICE` 以及每个源文件头部的版权行与 SPDX 标识（`SPDX-License-Identifier: Apache-2.0`）中；文档的署名与许可范围见 `NOTICE`。

**合规复用提示**：

- 复用或分发代码时，请保留 `LICENSE`、`NOTICE` 文件以及源文件中的版权、SPDX 与许可声明，并在修改过的文件中注明已作修改；
- 复用文档内容时，请以合理方式署名「栖安 · Aerie（xiaoyu-hue）及贡献者」、附上本仓库链接与 CC BY 4.0 链接，并注明是否修改；
- 第三方依赖与参考项目仍归各自作者所有，本文档与仓库不改变其许可条款；
- 当前版本使用系统字体，**未随包分发任何第三方字体**（设计文档中的字体选型属于后续计划，引入时会在 `NOTICE` 登记许可）。

## 致谢

栖安不是凭空出现的。它在产品概念、交互取舍和工程方法上参考了许多公开项目、规范和开源工作；这些项目没有把代码或资源复制进本仓库，但值得郑重致谢与致敬：

| 项目 / 规范 | 许可证 | 借鉴之处 |
|---|---|---|
| [haoche511/haoche-eonest](https://github.com/haoche511/haoche-eonest)（与安时册 · EONEST） | MIT | 产品概念来源：配对码机制、功能组合与自部署形态的最初参照；栖安是独立重写实现，未复制其 Java WebView 外壳、Python 服务代码或 APK 重签工具 |
| [bocchi66/couple-app](https://github.com/bocchi66/couple-app) | AGPL-3.0 | Kotlin Compose 客户端 + 自托管后端的整体形态参照（未复制代码） |
| [EarthDLL/OurSpace](https://github.com/EarthDLL/OurSpace) | MIT | 敏感权限的告知方式与加密契约思路 |
| [mkdirlove/LoveTrack](https://github.com/mkdirlove/LoveTrack)、[ssuvamm/one-pair-app](https://github.com/ssuvamm/one-pair-app) | 以原仓库为准 | 位置共享的隐私暂停开关、配对阶段带外确认的思路（原链接当前不可访问） |
| [pbakaus/impeccable](https://github.com/pbakaus/impeccable) | Apache-2.0 | 设计方法与界面评审方法（1.0.0 设计系统的方法论来源） |
| [nextlevelbuilder/ui-ux-pro-max-skill](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill) | MIT | 设计系统与界面规范的组织方式 |
| Google Material 3 / Material 3 Expressive、Apple Human Interface Guidelines | — | 视觉、动效与无障碍规范参照 |
| [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki) | 公开规范 | 24 词助记词表与校验规则 |

同时感谢所有上游开源组件的作者与维护者：**Google Tink**、**OkHttp**、**Retrofit**、**Coil**、**Kotlin 与 Jetpack Compose / AndroidX**、**FastAPI**、**Starlette**、**Pydantic**、**Uvicorn**、**SQLite**，以及 Python、Android 开源社区与所有在隐私工程领域持续投入的人。完整清单与版本见下节与 [NOTICE](NOTICE)。

## 第三方依赖与许可

以下为直接依赖；完整版本锁定与传递依赖以 `android/gradle/libs.versions.toml`、`server/requirements.lock` 为准，声明以 [NOTICE](NOTICE) 为准。

### Android 客户端（随 APK 分发）

| 组件 | 版本 | 用途 | 许可证 |
|---|---|---|---|
| Kotlin 标准库 / Kotlin Compose 插件 | 2.5.0 | 语言与编译器插件 | Apache-2.0 |
| kotlinx-coroutines-android | 1.11.0 | 协程 | Apache-2.0 |
| AndroidX Core KTX / Lifecycle / Activity Compose | 1.20.0 / 2.11.1 / 1.13.1 | 基础能力与生命周期 | Apache-2.0 |
| Jetpack Compose（BOM：ui、foundation、material3） | 2026.12.00 | 声明式界面 | Apache-2.0 |
| Navigation Compose | 2.10.2 | 导航 | Apache-2.0 |
| WorkManager | 2.12.0 | 后台补传 | Apache-2.0 |
| Glance AppWidget | 1.2.0 | 桌面小组件 | Apache-2.0 |
| androidx.biometric | 1.1.0 | 生物识别解锁（应用锁） | Apache-2.0 |
| ExifInterface | 1.4.2 | 图片方向校正 | Apache-2.0 |
| Google Tink Android | 1.24.0 | HPKE / AEAD 加密 | Apache-2.0 |
| Retrofit + converter-scalars | 3.0.0 | HTTP 客户端 | Apache-2.0 |
| OkHttp | 5.5.1 | 网络与 SSE | Apache-2.0 |
| Coil Compose | 2.7.0 | 图片加载 | Apache-2.0 |
| Roborazzi（仅测试） | 1.85.0 | Compose 视觉基线截图与比对 | Apache-2.0 |
| Robolectric（仅测试） | 4.19 | JVM 上的 Android 界面测试 | MIT |
| JUnit（仅测试） | 4.13.2 | 单元测试 | EPL-1.0 |
| org.json:json（仅测试） | 20261213 | 单测中的 JSON 解析 | Public Domain |

### 服务端（随后端部署分发）

| 组件 | 版本 | 用途 | 许可证 |
|---|---|---|---|
| Python / SQLite | 3.12 | 运行时 / 内嵌数据库 | PSF-2.0 / 公有领域 |
| altcha | 2.6.0 | PoW 人机验证挑战与验签 | MIT |
| FastAPI | 0.169.1 | Web 框架 | MIT |
| Starlette | 1.11.2 | ASGI 框架 | BSD-3-Clause |
| Pydantic / pydantic_core | 2.14.4 / 2.50.5 | 数据校验 | MIT |
| Uvicorn / uvloop / httptools | 0.58.0 / 0.24.0 / 0.9.0 | ASGI 服务器与加速 | BSD-3-Clause / MIT 与 Apache-2.0 双许可 / MIT |
| websockets / watchfiles / anyio / h11 | 17.4 / 1.3.0 / 4.16.0 / 0.16.0 | 传输与事件 | BSD-3-Clause / MIT |
| click / idna / python-dotenv | 8.5.1 / 3.22 / 1.2.5 | 工具与编码 | BSD-3-Clause |
| PyYAML / annotated-types / annotated-doc / typing-inspection | 6.0.5 / 0.9.0 / 0.0.7 / 0.4.5 | 支撑库 | MIT |
| typing_extensions | 4.16.0 | 类型扩展 | PSF-2.0 |
| opentelemetry-api | 1.46.2 | 可观测性接口 | Apache-2.0 |

### 构建、测试与验收工具（不随产品分发）

| 工具 | 用途 | 许可证 |
|---|---|---|
| Android Gradle Plugin 9.5.3 / Gradle 9.8.2 | 构建 | Apache-2.0 |
| Android SDK / build-tools | 编译打包 | Android SDK 许可条款 |
| Docker / Caddy / GitHub Actions | 部署与流水线 | 各自许可条款 |

## 参与贡献

欢迎 Issue 与 Pull Request。开始之前请阅读：

1. [CONTRIBUTING.md](CONTRIBUTING.md)：分支与提交格式、本地检查命令、代码护栏、文档同步要求；
2. [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)：社区行为准则；
3. [SECURITY.md](SECURITY.md)：漏洞请走私密报告，不要公开提 Issue；
4. 提交即表示你同意按 Apache-2.0（代码）与 CC BY 4.0（文档）授权你的贡献。

## 免责声明

本项目为个人维护的开源软件，按「现状」提供，不附带任何明示或默示担保。自托管部署、域名、证书、备份与账号安全由部署者自行负责。请勿将本项目用于违反所在地法律法规的用途。
