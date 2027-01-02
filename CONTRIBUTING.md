# 栖安 · Aerie 贡献指南

谢谢你愿意参与。提交 Issue 或 Pull Request 前请先读本文件、[SECURITY.md](SECURITY.md) 与 [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)。

## 许可证约定

本仓库采用双轨许可：

- **代码**（`android/`、`server/`、`scripts/`、`.github/` 等目录下的源代码、配置与构建脚本）采用 **Apache License 2.0**；
- **文档**（`README.md`、`CHANGELOG.md`、`CONTRIBUTING.md`、`SECURITY.md`、`CODE_OF_CONDUCT.md`、`NOTICE` 以及 `docs/` 下除 `LICENSE` 外的 Markdown 文件）采用 **CC BY 4.0**。

提交 Pull Request 即表示你同意按上述许可授权你的贡献，并确认贡献为你本人原创或已获得相应授权。请勿移除或改写任何文件中原有的第三方版权与许可证声明；若引入了新的第三方代码、资源或依赖，请同步更新 `NOTICE` 中的清单。

## 报告安全问题

不要通过公开 Issue 报告漏洞，请按 [SECURITY.md](SECURITY.md) 私下提交。

## 分支与提交

- `main` 只接收已通过检查的改动；
- 功能分支命名为 `feature/模块名`，修复分支命名为 `fix/问题简述`；历史阶段分支为 `stage-0`、`stage-1` …；
- 提交格式 `type(scope): 简述`，type 取 `feat`、`fix`、`docs`、`test`、`chore`、`refactor`；
- 版本号遵循语义化版本（SemVer），已发布 `v1.0.0`、`v1.0.1`、`v1.1.0`、`v1.1.1`、`v1.2.0`、`v1.3.0`、`v1.4.0`、`v1.4.1`、`v1.5.0`；之后每个版本打 tag 作为回退点；
- 合并到 `main` 的提交会触发 CI（护栏检查、后端单元测试与覆盖率门槛、Android 构建/单元测试/Lint、Docker 构建与健康检查冒烟）。

## 本地检查

提交前建议依次执行（在仓库根目录）：

```bash
# 1. 护栏检查（文件体量、函数长度、权限、硬编码凭证、SPDX 头与禁用命名）
python3 scripts/check_guardrails.py

# 2. 后端测试（93 项；可选覆盖率：python3 -m coverage report --fail-under=85）
PYTHONPATH=server python3 -m unittest discover -s server/tests

# 3. Android 编译、单元测试与 Lint
cd android && ./gradlew compileDebugKotlin testDebugUnitTest lintDebug
```

Android 单元测试运行于 JVM：其中 Compose 界面测试使用 Robolectric 4.19（首次运行会下载对应 Android 版本的依赖，属正常现象），不需要模拟器。

## 代码护栏

CI 自动执行 `scripts/check_guardrails.py`，以下情况直接失败：

- 单个源码文件超过 300 行；
- 页面层（`feature/` 与 `ui/`）直接访问网络客户端、偏好、发件箱或各存储对象（须改走容器门面与用例）；
- Python 单个函数超过 60 行（Kotlin 函数长度暂未自动检查）；
- main / debug 的 `AndroidManifest.xml` 出现明文流量、JS 桥或与业务无关的系统权限；
- 仓库中出现明文 GitHub token（含 `github_pat_`）、固定域名、测试口令、私钥或其他凭证；
- 源文件缺少 SPDX 许可证头，或除 README 来源说明外出现来源项目的中文名称。

## 文档同步

改动涉及接口、加密信封格式、设计令牌、版本号或用户可见行为时，同一次提交更新 `docs/` 对应文件与 `CHANGELOG.md`。文档只陈述已验证的事实，未验证的项目写明「未验证」及原因；未交付的能力须标注「计划」及目标版本，不写成已实现。发版前按 [docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md) 第 5 节清单核对版本号、CHANGELOG、测试与文档死链。

## 禁止入库

`.env`、`*.jks`、`*.keystore`、`keystore.pass`、`data/`、构建产物、签名口令。需要新增环境变量时先更新 `server/.env.example`。
