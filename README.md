# 栖安 · Aerie

> 栖于彼此，安于日常。
> A quiet nest for two.

两个人的私密空间：消息、共享相册、位置、纪念日、桌面小组件。消息与照片在手机上加密之后再上传，服务器只保存密文，不持有解密密钥。

**当前状态：阶段 2（消息与时刻）已完成代码、自动化测试与模拟器端到端验收，并完成收尾补齐。** 在阶段 1 的配对、端到端加密与换机恢复之上，补齐完整聊天气泡、时间分隔、已读回执、2 分钟内撤回、草稿与离线横幅、**离线发图（本地加密排队、联网补传）**、**乐观更新（断网下 ≤100ms 上屏）**、图片压缩与一次性文件密钥加密收发、共享相册（按月分组、收藏、隐藏、导出、**分页加载**）、**拍照入口**、**长按收藏到时刻**、**共享元素转场**、首页与设置骨架、明暗主题切换。后端 18 项测试、Android 13 项单元测试与 GitHub Actions 模拟器端到端验收 24 项断言全部通过（run `52994943825`），见 [docs/E2E_REPORT.md](docs/E2E_REPORT.md) 与 [docs/AUTOMATED_E2E.md](docs/AUTOMATED_E2E.md)。相册「有定位」筛选依赖阶段 3 的位置数据源；厂商真机差异与后台保活留到阶段 3 验证。正式签名见 [docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md)（keystore 需本机生成并离线备份）。实施顺序见 [docs/IMPLEMENTATION_PLAN.md](docs/IMPLEMENTATION_PLAN.md)，阶段记录见 [CHANGELOG.md](CHANGELOG.md)。

---

## 它解决什么

情侣之间需要一处不夹带广告、不向第三方开放、也不被服务器运营者阅读的私人空间。市面上多数情侣应用把聊天和照片明文存在运营方数据库里；完全点对点的方案又要求双方同时在线，后台通知不可靠。

栖安取中间路线：保留一台低成本常在线服务器负责身份、密文转存与离线投递，但**内容在发送端加密、在接收端解密**。服务器能看见的只有账号、配对关系、密文字节、连接时间和文件大小，看不见消息正文、照片和坐标。

## 与其他项目的关系

栖安是**独立重写实现，不是 `haoche511/haoche-eonest` 的分支或派生版本**。

| 关系 | 说明 |
|---|---|
| 产品概念来源 | [haoche511/haoche-eonest](https://github.com/haoche511/haoche-eonest)（与安时册 · EONEST）的配对码机制、功能组合与自部署形态提供了最初的产品参照。该仓库原始代码版权归原作者所有，按 MIT 许可发布。栖安未复制其 Java WebView 外壳、Python 服务代码或 APK 重签工具 |
| 架构与实现参照 | [bocchi66/couple-app](https://github.com/bocchi66/couple-app)（Kotlin Compose + PocketBase + Glance 小组件）、[mkdirlove/LoveTrack](https://github.com/mkdirlove/LoveTrack)（Compose 位置与前台服务、隐私暂停开关）、[EarthDLL/OurSpace](https://github.com/EarthDLL/OurSpace)（敏感权限的告知与加密契约）、[ssuvamm/one-pair-app](https://github.com/ssuvamm/one-pair-app)（配对时的带外密钥确认思路） |
| 设计方法与规范参照 | [impeccable](https://github.com/pbakaus/impeccable)（Apache 2.0）、[ui-ux-pro-max-skill](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill)（MIT）、Google Material 3 Expressive、Apple Human Interface Guidelines |
| 密码学组件 | Google Tink（HPKE / AEAD）、Android KeyStore |

如果后续开发过程中确实从任何第三方项目复制了代码或资源，须在该文件头部保留原始版权与许可声明，并在本表补记。

## 技术栈

| 层 | 选型 |
|---|---|
| Android 客户端 | Kotlin、Jetpack Compose（Material 3）、Navigation Compose、Hilt、Room、DataStore、WorkManager、Coil、Jetpack Glance |
| 端上加密 | Google Tink、Android KeyStore，配对阶段 X25519 公钥交换与带外确认 |
| 后端 | Python + FastAPI + SQLite（WAL），仅处理身份、配对、密文信封与密文文件，不解析业务内容 |
| 通知 | 极光推送 JPush 仅传递「有新消息」的无内容唤醒，正文由客户端拉取并解密 |
| 部署 | Docker Compose + Caddy 自动 HTTPS；可选 Tailscale / Headscale 组网，避免暴露公网端口 |
| 构建与发布 | Gradle Version Catalog 锁依赖、GitHub Actions 出包、本地正式签名 |

## 明确不做的事

- 不做公开动态、陌生人社交、群聊、评论区
- 不做 PC / Web 客户端，第一阶段只支持 Android
- 不做服务端内容搜索、内容审核、云端 AI 生成（服务端看不到明文）
- 不提供官方托管服务；不收集分析数据，不内置广告与第三方统计
- 不承诺完整 Signal 协议级前向保密；密钥体系与边界见 [docs/SECURITY_AND_PRIVACY.md](docs/SECURITY_AND_PRIVACY.md)

## 文档索引

| 文档 | 内容 |
|---|---|
| [docs/PRD.md](docs/PRD.md) | 产品需求、用户场景、功能规格、信息架构、交互规则、非功能需求、验收标准 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 分层与模块划分、目录结构、加密协议、接口契约、数据模型、架构决策记录 |
| [docs/IMPLEMENTATION_PLAN.md](docs/IMPLEMENTATION_PLAN.md) | 分阶段实施任务、交付物、验收步骤、工时估算、回退策略 |
| [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) | 三层设计令牌、色彩、字体、间距、圆角、动效、组件与无障碍规范 |
| [docs/SECURITY_AND_PRIVACY.md](docs/SECURITY_AND_PRIVACY.md) | 威胁模型、密钥生命周期、配对协议、元数据边界、备份与丢失处理 |
| [docs/TESTING_AND_ACCEPTANCE.md](docs/TESTING_AND_ACCEPTANCE.md) | 单元、协议、API、真机、无障碍与性能验收清单 |
| [docs/STAGE1_MANUAL_ACCEPTANCE.md](docs/STAGE1_MANUAL_ACCEPTANCE.md) | 仅有一台手机时的阶段 1 双实例真机验收步骤与记录表 |
| [docs/AUTOMATED_E2E.md](docs/AUTOMATED_E2E.md) | GitHub Actions 模拟器全自动验收流水线、临时 HTTPS 与安全边界说明 |
| [docs/E2E_REPORT.md](docs/E2E_REPORT.md) | 阶段 1–2 模拟器自动验收通过报告与修复清单 |
| [docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md) | 正式签名 keystore 的生成、离线备份与打包验证步骤 |

## 部署前提

栖安不提供公共服务器。正式使用需要：

1. 一台常在线主机（最低配置的小 VPS、家用 NAS 或闲置电脑均可，主要消耗存储空间）；
2. 一个可达的 HTTPS 地址，手动证书或 Caddy 自动签发均可；
3. 两台 Android 手机（Android 8.0 / API 26 及以上）；
4. 若在国内使用且需要锁屏后的新消息提醒，需要注册极光推送并配置厂商通道；不使用第三方推送时退化为前台轮询，国产 ROM 可能杀掉后台。

管理后台只监听本机回环地址，不对公网开放。所有运行数据集中在一个目录，备份即打包该目录。

## 许可

本项目采用 MIT 许可，详见 `LICENSE`（代码阶段补充）。第三方依赖遵循各自许可。中文界面字体 MiSans 采用小米开源授权，思源黑体与霞鹜文楷采用 SIL OFL 1.1，分发时保留各自授权文本。
