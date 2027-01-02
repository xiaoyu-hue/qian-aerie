# 正式签名与发布构建

应用 ID 为 `app.aerie.qian`，`qian.app` 只用作签名 keystore 文件名与别名。keystore 与口令只保存在维护者的本机与离线备份中，不进仓库、不进对话、不写进任何源码，也不随 Release 分发。

## 0. 签名材料状态（自 1.0.0 起沿用）

| 项目 | 值 |
|---|---|
| keystore 文件名 | `qian.app.jks`（维护者离线保管，仓库不包含） |
| 别名 | `qian.app` |
| 算法 | RSA 4096 位，SHA256withRSA |
| 证书名称 | `CN=Aerie Qian, OU=Personal, O=Aerie, C=CN` |
| 有效期 | 2027-01-01 至 2054-05-19 |
| 证书 SHA-256 指纹 | `90:03:A3:29:2B:16:90:AC:00:A7:65:37:50:25:94:FB:A4:50:F7:08:37:72:9A:7D:B7:C9:5E:22:55:E2:B2:F8` |

`v1.0.0` 的 `qian.app.apk` 由此证书签名（APK Signature Scheme v2），`apksigner verify --print-certs` 校验通过，证书指纹与上表一致。`v1.0.1` 沿用同一证书与别名，`versionCode` 由 1 递增为 2；`v1.1.0` 为 3；`v1.1.1` 为 4；`v1.2.0` 为 5；`v1.3.0` 为 6；`v1.4.0` 为 7；`v1.4.1` 为 8；`v1.5.0` 为 9，均可直接覆盖安装前一版本。校验方法：

```bash
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --print-certs 下载的 qian.app.apk
```

如果你 fork 了本项目并自行发布，**不能**使用维护者的证书，需按第 1 节生成你自己的 keystore；签名不同会导致无法覆盖安装维护者发布的版本。

## 1. 生成 keystore（只做一次，fork 自建者适用）

在装了 JDK 的终端里执行（Android Studio 自带 JDK，或系统 `keytool` 均可）：

```bash
keytool -genkeypair -v \
  -keystore qian.app.jks \
  -alias qian.app \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -storetype PKCS12
```

执行时会提示设置口令、输入姓名/组织等信息。口令自己记住，后两问可随意填写。

生成后目录里会多一个 `qian.app.jks`。**请立刻做两件事：**

1. 把 `qian.app.jks` 和口令分别离线备份两份（例如加密 U 盘 + 密码管理器）。
2. 确认它没有被放进任何 Git 仓库（仓库 `.gitignore` 已忽略 `*.jks`、`*.keystore`、`keystore.pass`）。

口令与 keystore 一旦丢失，已安装的用户将无法覆盖升级，只能换应用 ID 重新发布。

## 2. 告诉 Gradle 签名材料在哪里

编辑用户目录下的 `~/.gradle/gradle.properties`（没有就新建；Windows 是 `C:\Users\你的用户名\.gradle\gradle.properties`），追加：

```properties
aerieSigningStoreFile=/你/的/绝对路径/qian.app.jks
aerieSigningStorePassword=你设的口令
aerieSigningKeyAlias=qian.app
aerieSigningKeyPassword=你设的口令
```

`aerieSigningKeyAlias` 不写时默认就是 `qian.app`；PKCS12 keystore 的密钥口令与存储口令必须一致，`aerieSigningKeyPassword` 可省略（默认复用 `aerieSigningStorePassword`）。

也可以用环境变量代替属性名：`AERIE_KEYSTORE_PATH`、`AERIE_KEYSTORE_PASSWORD`、`AERIE_KEY_ALIAS`、`AERIE_KEY_PASSWORD`。但环境变量每次开新终端都要重设，更推荐上面的 `gradle.properties`。

## 3. 打包并验证

在仓库里执行：

```bash
cd android
./gradlew assembleRelease
```

产物：`android/app/build/outputs/apk/release/qian.app.apk`。

验证签名确实是你的证书、别名正确：

```bash
"$ANDROID_HOME/build-tools/36.0.0/apksigner" verify --print-certs \
  android/app/build/outputs/apk/release/qian.app.apk
```

看输出的证书 DN 是否为你生成时填写的名称，且 `Verifies` 出现。

## 4. 构建行为说明

| 情况 | 结果 |
|---|---|
| 未设置任何签名配置 | 产出 `app-release-unsigned.apk`，构建日志提示未签名，**不可用于发布** |
| 设置了路径但文件不存在或缺口令 | `assembleRelease` 直接报错并指出缺少的配置 |
| 配置完整 | 产出 `qian.app.apk`，使用你的 keystore 签名 |

Release 包开启 R8 混淆与资源收缩（`app/proguard-rules.pro`）；抓包拦截器、相册种子与测试图片全部位于 debug 源集，Release 字节码中不存在（可用 `strings classes.dex | grep DebugAlbumSeeder` 抽查）。`MainActivity` 启动时校验签名证书 SHA-256 与第 0 节指纹是否一致，被重打包的假包无法通过校验（校验在本机进行，可被高投入攻击者移除，定位是提高门槛）。

发版时确认混淆后功能正常：R8 规则已覆盖 Retrofit、OkHttp 与 Tink 的反射路径；发布前用签名包完整跑一遍登录、配对、收发与相册。

## 5. 发版检查清单（每次打 tag 前逐项核对）

1. 版本号：`android/app/build.gradle.kts` 的 `versionName` / `versionCode` 与 `server/aerie/__init__.py` 已递增；
2. 变更记录：[CHANGELOG.md](../CHANGELOG.md) 有对应版本条目，日期与仓库 tag 一致；
3. 测试：护栏、后端单元测试、Android 单元测试与 `lintDebug` 全部通过（命令见 [TESTING_AND_ACCEPTANCE.md](TESTING_AND_ACCEPTANCE.md) 文首）；
4. 文档对账：README 特性表逐项与代码核对；文档死链检查（对 `](docs/` 链接确认目标文件存在）；
5. 禁用命名检查：除 README 来源说明外，文档、代码、界面与提交信息不出现来源项目中文名（护栏已覆盖文件）；
6. 签名：`./gradlew assembleRelease` 产出 `qian.app.apk`，`apksigner verify --print-certs` 指纹与第 0 节一致；
7. 资产：Release 附 `qian.app.apk` 与 `SHA256SUMS.txt`，校验值由 `sha256sum` 现场生成；
8. Release 说明：写清版本号、主要变更与已知局限，不夸大已交付能力。
