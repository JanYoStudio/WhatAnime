# Google Play 自动发布

仓库为 [JanYoStudio/WhatAnime](https://github.com/JanYoStudio/WhatAnime)，默认分支为 `dev`，Android 包名为 `pw.janyo.whatanime`。正式工作流会先公开 GitHub Release，随后将同一份签名 AAB 提交 Google Play。**运行前请确认目标提交、版本号和发布权限。正式渠道没有额外的手动确认步骤。**

## 触发与产物

| 工作流 | 触发方式 | 发布结果 |
| --- | --- | --- |
| [Google Play internal testing](../.github/workflows/google-play-internal.yml) | 符合条件的 `dev` 推送，或手动运行 | 签名 AAB 上传到 `internal`。此流程不生成 APK，也不创建 GitHub Release |
| [Build Release](../.github/workflows/release.yaml) | 仅在 Actions 手动运行 | 先发布 GitHub Release 的 APK、AAB 和说明，再向 `production` 提交 AAB 与分语言说明 |

推送只检查最后一个提交的完整消息。GitHub 的 `contains` 按子串匹配且忽略大小写。包含 `ci` 就可能触发，包括 `[CI]` 和 `special` 中的 `ci`。含 `ci skip` 或 `skip ci` 时跳过，删除分支、其他分支推送和标签推送也不会发布内部版。手动触发不检查提交消息，请只选择可信且已审查的提交。GitHub 自身的 [跳过工作流规则](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/skip-workflow-runs) 仍适用。

[Android 夜间版](../.github/workflows/build_android.yaml) 和 [iOS TestFlight](../.github/workflows/build_ios.yml) 有独立触发条件。普通 `dev` 推送即使跳过 Play 也可能触发它们，两个旧工作流的任务条件只排除 `ci skip`。

两条 Play 流程都检出完整历史构建常规 Release，使用 JDK 21，依次执行 `composeApp:exportLibraryDefinitions` 和 `composeApp:bundleRelease`，要求恰好一个非空 AAB。签名校验沿用 [开发文档](development.md)。内部发布名形如 `1.10.0 (502) · CI 2026-12-24 14:00:00`，依次取自 [版本目录](../gradle/libs.versions.toml) 的 `app-version`、Git 提交计数和构建前的 UTC+8 时间。该名称只用于 Play Console 展示。

正式发布分两个任务执行。

1. `build-and-release` 拥有仓库内容写权限，只使用四个签名 Secrets。用 bundletool 1.18.2 从 AAB 清单读取 `versionName`，生成使用同一密钥签名的通用 APK。以该版本名为标签，目标为本次运行的提交，发布 `WhatAnime-<versionName>.apk` 和 `WhatAnime-<versionName>.aab`，正文来自 [CHANGELOG.md](../CHANGELOG.md)。
2. `submit-to-google-play` 只读仓库内容。它检出本次运行的脚本，按上游传入的标签和附件名下载 AAB 与 Release 当前正文，生成更新说明后发布。请限制 Release 编辑权限，重跑前确认附件和标签没有被替换。

两个上传任务共用 [并发队列](https://docs.github.com/en/actions/how-tos/write-workflows/choose-when-workflows-run/control-workflow-concurrency) `google-play-publish`，使用 `queue: max`，不取消执行中的任务。排队可减少工作流之间的 Play 编辑冲突，无法阻止 Console 人工操作或同一版本号的重复上传。

## 一次性配置

### 1. 独立创建 Google Cloud 项目和服务账号

1. 打开 [Google Cloud Console](https://console.cloud.google.com/)，新建独立项目，例如 `WhatAnime Publishing`，选择该项目并记录项目 ID。
2. 在此项目中启用 [Google Play Android Developer API](https://console.cloud.google.com/apis/library/androidpublisher.googleapis.com)。
3. 前往 [IAM 和管理 → 服务账号](https://console.cloud.google.com/iam-admin/serviceaccounts)，新建 `whatanime-github-publisher`，记录系统生成的服务账号邮箱。无需授予项目 Owner 或 Editor。
4. 在服务账号的「密钥 → 添加密钥 → 创建新密钥」中选择 JSON。将下载文件保存在仓库外，仅允许维护者读取。如果组织策略禁止创建密钥，应先与管理员确认可用方案。

参见 [Google Play Developer API 入门](https://developers.google.com/android-publisher/getting_started)。发布权限由 Play Console 管理，无需将开发者账号关联到 Cloud 项目。

### 2. 授予 Play Console 最小权限

1. 在 [Play Console](https://play.google.com/console/) 核对开发者账号、应用包名和既有发布记录。新建应用须先在 Console 完成首次上传和必要的应用设置。核对「应用完整性」的上传密钥证书与 CI 签名证书，注意区分 Play 分发使用的应用签名证书。
2. 在「用户和权限」邀请服务账号邮箱，访问范围只选 WhatAnime。授予查看应用信息（只读）、向测试轨道发布、向正式渠道发布（含排除设备和 Play 应用签名）的应用级权限。仅调试内部轨道时可暂缓授予正式发布权限。无需财务、管理员或管理测试人员权限。详见 [应用级权限说明](https://support.google.com/googleplay/android-developer/answer/9844686?hl=zh-Hans)。
3. 由维护者在「内部测试」中配置测试人员和加入链接，检查正式渠道可用地区、发布资格、商店资料、待审变更和政策声明。工作流不维护测试名单。

### 3. 设置 GitHub Actions Secrets

在 [仓库 Actions Secrets](https://github.com/JanYoStudio/WhatAnime/settings/secrets/actions) 确认以下五项。仅需新增第一项。

| 名称 | 内容 |
| --- | --- |
| `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON` | Google 下载的完整 JSON 原文，保留私钥中的转义，不做 Base64 |
| `SIGN_KEY_BASE64` | 现有上传 keystore 的 Base64 |
| `SIGN_KEY_STORE_PASSWORD` | keystore 密码 |
| `SIGN_KEY_ALIAS` | 私钥别名 |
| `SIGN_KEY_PASSWORD` | 私钥密码 |

授权维护者也可在已登录 GitHub CLI 的 PowerShell 中执行以下命令。`$env:PLAY_JSON_PATH` 指向仓库外的下载文件，只在本机使用。该命令会更新远端 Secret。

```powershell
Get-Content -Raw -Encoding utf8 -LiteralPath $env:PLAY_JSON_PATH |
    gh secret set GOOGLE_PLAY_SERVICE_ACCOUNT_JSON --repo JanYoStudio/WhatAnime
```

不要在日志、提交、命令行参数或聊天中粘贴凭据。两个构建任务将 keystore 解码到 `$RUNNER_TEMP/release.jks` 并设置 `SIGN_KEY_STORE_FILE`。正式打包用临时密码文件向 [bundletool](https://developer.android.com/tools/bundletool) 传值，任务结束时清理。服务账号脚本仅验证 JSON 结构和必要字段，实际鉴权和授权仍需在 Play 验证。轮换密钥时先更新 Secret 并验证新密钥，再停用旧密钥。

## 更新说明

正式发布使用 [发布脚本](../scripts/google_play_release.py)（Python 3.11+，仅标准库）解析 GitHub Release 正文。每个语言块最多 **500 个字符**，按统一为 LF 并去掉块首尾空白后的 Python `len` 计数，包含标题、内部空格和换行。超限会报告语言和实际长度，不截断内容。所有语言都通过校验才整体替换输出目录，按 UTF-8 无 BOM 写出 `whatsnew-zh-CN`、`whatsnew-zh-TW` 或 `whatsnew-en-US`。只生成实际提供的语言。请为输出指定专用目录，成功后旧文件会被清除。

### 隐式标题

没有语言标记时，首行必须是独占一行的分类标题。相同语言的分类保留在同一块，切换语言时从新标题开始分块。一个语言的内容应连续书写。

| 语言 | 可识别标题 |
| --- | --- |
| `zh-CN` | `【新增】`、`【修复】`、`【优化】` |
| `zh-TW` | `【修復】`、`【優化】` |
| `en-US` | `【Added】`、`【Fixed】`、`【Improved】` |

可以只写简中或英文，也可在简中之后从首个英文标题开始英文说明。繁中须从无歧义的繁中标题开始。**简繁两段都用 `【新增】` 开头时必须使用显式标记**，否则无法判断分界。单独的繁中 `【新增】` 也需要显式标记。

### 显式语言标记

只要出现独占一行的语言标记，全文就按标记切分。标记行可有首尾空白，标记本身不写入 Play。三种语言可任选、任意排序，同一语言只出现一次。首个标记前不得有正文，未知语言、重复块和空块都会阻止提交。

```markdown
<!-- lang: zh-CN -->
【新增】
 · 可从历史记录重新查看截图。

<!-- lang: zh-TW -->
【新增】
 · 可從歷史紀錄重新查看截圖。

<!-- lang: en-US -->
【Added】
 · Reopen screenshots from search history.
```

## 从内部测试到正式发布

1. 确认 `dev` 历史完整，运行 `git rev-list HEAD --count`，将结果与 Play Console 已上传版本号比较。应用的 `versionCode` 就是该计数。内部测试前应确认新编号未被占用且满足升级要求。
2. 推送末次消息含 `[ci]` 的已批准提交，或在 Actions 选 **Google Play internal testing → Run workflow**。默认不勾选送审选项。检查内部轨道的版本号和状态，让已加入的测试人员通过 Play 安装或升级。
3. **同一提交不能再由正式流水线重新上传。** 若需要原封不动发布已测试的包，请在 Console 将已有版本提升到正式渠道，勿再次运行上传流程。此方式不会自动创建 GitHub Release。
4. 若要使用两段式正式流水线，请准备后续正式发布提交，例如完善 `CHANGELOG.md`，确保计数递增且未占用。末次消息应避开 `ci` 子串，以免内部流程先上传。检查并验证该提交，确认没有待执行的同版本内部任务，再在 Actions 选 **Build Release → Run workflow**，核对所选分支的最新提交。
5. 核对 GitHub 标签、APK、AAB、说明以及 Play 正式轨道的审核和上线状态。两个轨道均设置 `status: completed`，正式渠道未配置分阶段比例。审核、托管发布和传播情况以 Console 为准。

仅更改基础版本、发布时间或重跑次数不会增加同一提交的 `versionCode`。重写历史或切换分支也可能产生重复或偏低的计数。参见 [Android 版本控制](https://developer.android.com/studio/publish/versioning) 和 [Play 发布流程](https://support.google.com/googleplay/android-developer/answer/9859348?hl=zh-Hans)。

## 送审与重跑

默认 `changesNotSentForReview=false`。仅当 Play 明确拒绝自动送审并要求设为 `true` 时，才在手动运行时勾选 `changes_not_sent_for_review`。此时维护者需在 Console 检查待提交变更并手动送审。如果 Play 提示会自动送审且不允许该参数，请取消勾选。参见 [Play edits.commit](https://developers.google.com/android-publisher/api-ref/rest/v3/edits/commit) 和 [锁定版本的上传 Action](https://github.com/r0adkll/upload-google-play/tree/e738b9dd8f2476ea806d921b64aacd24f34515a5)。

- 构建或凭据校验失败、尚未上传时，修复配置后可以重跑。若需修改仓库代码，使用修复后的新提交发起新运行。
- GitHub Release 已成功，只有 `submit-to-google-play` 失败时，先确认 Play 尚未接收该版本。修复权限或直接修正该 Release 的正文后，选择 **Re-run failed jobs**。第二个任务会重新下载原标签下的 AAB 和最新正文，不重新构建。正文修正也应同步回后续的更新日志。
- [重跑](https://docs.github.com/en/actions/managing-workflow-runs-and-deployments/managing-workflow-runs/re-running-workflows-and-jobs) 沿用原提交、脚本和输入。更改送审选项需发起新手动运行。正式流程会再次执行第一阶段，可能更新同标签的 Release 和附件，请先确认版本未占用。
- 一旦上传可能已经完成，包括提交编辑事务时超时，先到 Console 核实。若已有该包，直接复用已有版本完成发布或送审，避免盲目重传。

## 排障

| 现象 | 检查和处理 |
| --- | --- |
| 内部任务跳过 | 查看推送分支、末次提交完整消息、跳过指令和 Actions 队列 |
| 缺少 Secret 或 JSON 无效 | 核对名称、作用域、原始 JSON 和服务账号类型，不要打印变量内容 |
| API 未启用、403 或找不到包 | 检查 Cloud 项目、API、服务账号邮箱、开发者账号、应用权限和包名 |
| 签名校验失败或上传证书不符 | 核对 keystore、别名、两项密码以及 Console 登记的上传证书 |
| 找不到唯一 AAB 或无法提取 APK | 检查 Gradle 任务、输出目录、bundletool 下载、清单版本名和签名日志 |
| Release 下载失败 | 确认上游标签、附件名、仓库读取权限和对应 Release 是否仍存在 |
| 更新说明拒绝 | 检查 Release 正文首行、语言标记、重复或空块以及各语言字数 |
| 版本号已占用或偏低 | 查询所有轨道和已上传包，按上面的提升或新提交方案处理 |
| 编辑冲突、送审被拒 | 暂停并行 Console 操作，核对待审状态和 API 错误，再决定是否手动送审 |

## 验证边界

- 本机已通过发布脚本单元测试。以下命令覆盖服务账号脱敏、发布名、分语言说明、写入失败恢复、仓库更新日志和真实 CLI 入口。

  ```powershell
  python -m unittest discover -s scripts -p "test_*.py" -v
  ```

- 本机已验证两份工作流的 YAML、关键字段及 Bash 语法。已用模拟 JSON 验证凭据校验与脱敏，用仓库版本目录、Git 计数和更新日志验证发布名及说明生成，并检查换行、语言切分、长度边界与失败保留旧输出。
- **真实 Secrets 和 Play API 的首次实测待完成。** 首次内部发布仍需核对 runner 构建、上传证书、Play 鉴权、轨道和设备升级。首次正式发布还需验证通用 APK 签名与安装、Release 附件和正文下载、正式轨道说明、送审和上线状态。仅在实际遇到失败时验证相应恢复路径。
