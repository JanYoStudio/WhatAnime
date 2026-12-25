# WhatAnime 隐私政策 / Privacy Policy

- **生效与更新日期 / Effective & Last Updated**：2026-12-25
- **应用名称 / App Name**：WhatAnime
- **Android 包名 / Package Name**：`pw.janyo.whatanime`
- **iOS App Store ID**：`6748246489`
- **开发者 / Developer**：Mystery0（JanYo Studio / 酱油工作室）
- **开源仓库 / Repository**：<https://github.com/JanYoStudio/WhatAnime>
- **联系邮箱 / Contact Email**：<mystery0dyl520@gmail.com>

快速跳转 / Quick Jump：[简体中文](#简体中文) · [English](#english)

---

## 简体中文

本隐私政策适用于由 **Mystery0（JanYo Studio / 酱油工作室）** 开发并发布的 **WhatAnime** 移动应用（Android 包名 `pw.janyo.whatanime`，iOS App Store ID `6748246489`）。我们非常重视您的隐私，以下内容依据应用实际源码说明 WhatAnime 如何处理、存储和保护您的数据。

### 1. 我们不收集、不出售您的数据

- **无开发者后端服务器**：Mystery0（JanYo Studio）不为 WhatAnime 运营任何用于收集用户数据的后端服务器，不要求注册或登录账号。
- **无广告与追踪 SDK**：WhatAnime 不包含广告 SDK、行为统计/分析 SDK 或第三方崩溃追踪 SDK，不会将任何数据用于广告定向、画像或出售。

### 2. 核心功能涉及的数据处理

当您主动使用 WhatAnime 的识番和配额查询功能时，应用仅处理实现对应功能所必需的数据：

1. **您主动选择的图片**：
   - 当您通过系统图片/文件选择器选中一张动画截图（单张不超过 25 MiB）时，应用会先在本地计算图片摘要（MD5），检查相同图片在相同裁边设置下是否已有可复用的本地搜索历史。
   - 若未命中本地历史，应用会通过 HTTPS 将该图片上传至第三方开源动画场景识别服务 **trace.moe**（`https://api.trace.moe/`），仅用于识别对应的动画名称、集数、时间点与预览片段。
2. **可选的个人 trace.moe API 密钥**：
   - 如果您在“设置”中填写了个人 `trace.moe` API 密钥，该密钥仅保存在您的本地设备存储中（Android 使用 MMKV，iOS 使用 `NSUserDefaults`），并仅在向 `https://api.trace.moe/` 发起搜索或月度额度查询时通过 `x-trace-key` 请求头发送，不会发往其他任何第三方或开发者服务器。
   - 在“调试模式”下查看最近网络响应时，应用会自动对 API 密钥进行脱敏处理。
3. **预览图片与视频片段**：
   - 识别结果中的候选缩略图与短时预览视频直接通过 HTTPS 从 `trace.moe` 媒体服务器加载，可能由图片加载组件（Coil）在本地应用缓存中临时缓存以提升浏览流畅度。预览链接会在 `trace.moe` 规定的时效后过期。
4. **网络状态与基本请求头**：
   - 发起请求前，应用会在本地检测设备联网状态；网络请求携带标准 `User-Agent`（仅含应用版本号与系统平台信息，不含个人身份信息或设备标识）。

### 3. 仅保存在设备本地的数据

以下数据默认仅保存在您的设备本地应用空间中，不会主动上传给开发者：

- **搜索历史与原图缓存**：识别结果（接口返回元数据、保存时间等）及您检索过图片的本地缓存副本保存在应用私有存储（Room SQLite 数据库及应用缓存目录）中，以便您在离线或预览过期后仍可查阅历史记录。
- **应用偏好设置**：裁剪黑边、隐藏成人内容（默认开启）、优先加载 WebP 预览图、界面主题等设置均保存在本地设备。
- **临时调试日志**：仅当您在“设置”中手动开启“调试模式”时，应用才会在内存中临时保留脱敏后的最近 HTTP 响应记录用于排查问题；应用重启后“调试模式”会自动关闭并清空内存记录。
- **本地设备标识展示**：“设置 → 关于应用 → 设备标识”仅在本地读取并展示设备标识（Android 为 `Settings.Secure.ANDROID_ID`，iOS 为 `identifierForVendor` 或本地生成的随机 UUID），仅供您按需手动复制。**WhatAnime 绝不会将该标识通过网络发送到任何服务器。**
- **系统备份说明**：在 Android 平台上，应用启用了系统标准备份机制（`android:allowBackup="true"`），是否备份本地应用数据完全受您设备的 Android 系统备份设置控制。

### 4. 应用权限说明

- **Android**：仅声明 `INTERNET`（访问网络以调用 `trace.moe` 及加载预览）与 `ACCESS_NETWORK_STATE`（检查网络连接状态）。选图通过系统选择器完成，不申请读取整机相册或全部存储的权限。
- **iOS**：通过系统图片/文件选择器读取您单次选中的图片，不申请相机、麦克风、位置、通讯录或跨应用追踪（ATT）权限。

### 5. 第三方服务与外部链接

- **trace.moe**（`https://api.trace.moe/`）：负责处理您主动上传的动画截图识别与搜索额度查询，其数据处理与保留规则受 trace.moe 自身条款约束，详见 <https://trace.moe/terms>。
- **外部网站链接**：当您主动点击应用内的外部链接（如 AniList、trace.moe 官网、GitHub、Patreon、Google Play、App Store 等）时，将由系统浏览器打开，后续访问受对应网站各自的隐私政策约束。

### 6. 数据保留与删除（您的控制权）

您随时拥有本地数据的完全控制权：

- **删除历史与缓存图片**：在“历史记录”页可左滑单条删除，或长按多选/全选批量删除记录及其关联的原图缓存。
- **清除个人 API 密钥**：在“设置 → API 密钥”中清空内容并保存即可移除。
- **清除全部本地数据**：您可随时在系统设置中清除 WhatAnime 的应用存储/缓存，或直接卸载应用以移除所有本地数据。
- **服务端数据**：WhatAnime 开发者不存储您的任何数据；如需了解图片上传至 `trace.moe` 后的处理周期，请参阅 <https://trace.moe/terms>。

### 7. 未成年人隐私

WhatAnime 不面向 13 周岁以下（或您所在司法管辖区规定的相应数字同意年龄以下）的儿童，开发者不会在知情的情况下收集儿童的任何个人信息。应用内置“隐藏成人内容”过滤选项并默认开启，以尽量隐藏 `trace.moe` / AniList 标记为成人内容的搜索结果。

### 8. 隐私政策更新

若应用功能或适用法律要求发生变化，我们可能会更新本隐私政策，并在本页面同步更新“生效与更新日期”。您可在公开仓库随时查阅最新版本。

### 9. 联系我们

如对本隐私政策、WhatAnime（`pw.janyo.whatanime`）的数据处理方式有任何疑问或建议，请通过以下方式联系开发者：

- **开发者**：Mystery0（JanYo Studio / 酱油工作室）
- **电子邮箱**：<mystery0dyl520@gmail.com>
- **项目问题反馈**：<https://github.com/JanYoStudio/WhatAnime/issues>

---

## English

This Privacy Policy applies to the **WhatAnime** mobile application (Android package name: `pw.janyo.whatanime`; iOS App Store ID: `6748246489`), developed and published by **Mystery0 (JanYo Studio)**. We respect your privacy. This policy describes, strictly based on the application's actual behavior, how WhatAnime handles, stores, and protects your data.

### 1. No Developer Data Collection or Tracking

- **No Developer Backend & No Accounts**: Mystery0 (JanYo Studio) does not operate any backend server to collect WhatAnime user data and does not require account registration or login.
- **No Ads or Analytics SDKs**: WhatAnime does not include advertising SDKs, analytics SDKs, or third-party crash-tracking SDKs. We do not sell, rent, or share user data for advertising or profiling.

### 2. Data Processed for Core Functionality

When you actively use WhatAnime's scene search and quota features, the app processes only the minimum data necessary:

1. **User-Selected Images**:
   - When you choose an anime screenshot (up to 25 MiB) via the system photo/file picker, WhatAnime computes a local MD5 hash to check whether a reusable local history record exists under the same black-border cropping setting.
   - If no reusable local history is found, the selected image is uploaded over HTTPS to the third-party open-source **trace.moe** API (`https://api.trace.moe/`) solely to identify the anime title, episode, timestamp, and preview clip.
2. **Optional Personal `trace.moe` API Key**:
   - If you configure a personal `trace.moe` API key in Settings, it is stored locally on your device (MMKV on Android; `NSUserDefaults` on iOS) and sent exclusively to `https://api.trace.moe/` in the `x-trace-key` HTTP header for search and monthly quota requests.
   - When Debug mode is enabled, API keys are automatically redacted from displayed HTTP responses.
3. **Preview Images & Video Clips**:
   - Match thumbnails and short preview video clips returned by `trace.moe` are loaded directly over HTTPS from `trace.moe` media servers and may be cached locally by the image loader (Coil) for display performance. Preview URLs expire after the time window set by `trace.moe`.
4. **Network Status & Basic Request Headers**:
   - WhatAnime checks local connectivity before sending requests and sends a standard `User-Agent` header containing only the app version and OS platform information (no personal data or device IDs).

### 3. Data Stored Locally on Your Device

The following data stays on your device and is not uploaded to Mystery0 or JanYo Studio:

- **Search History & Cached Original Images**: Search results (API response JSON, match metadata, timestamps) and a cached copy of searched images are stored in private app storage (Room SQLite database and app cache directory) so you can review past results offline even after preview links expire.
- **App Preferences**: Settings such as auto-crop black borders, hide adult content (enabled by default), prefer WebP thumbnails, and theme selection are stored locally.
- **Temporary Debug Mode Logs**: Only when you manually enable Debug mode in Settings are redacted recent HTTP responses kept temporarily in memory for troubleshooting. Debug mode automatically resets to off when the app restarts.
- **Local Device Identifier Display**: Settings → About → Device ID reads and displays a local identifier (`Settings.Secure.ANDROID_ID` on Android; `identifierForVendor` or a locally generated UUID on iOS) strictly for optional manual copying by you. **WhatAnime never transmits this identifier over the network.**
- **OS Backup Note**: On Android, standard system backup (`android:allowBackup="true"`) is enabled and controlled by your Android system backup settings.

### 4. Permissions

- **Android**: Declares only `INTERNET` (to query `trace.moe` and load previews) and `ACCESS_NETWORK_STATE` (to check connectivity). Image selection uses the system picker and does not request broad media or storage permissions.
- **iOS**: Uses the system photo/file picker for the specific image you choose. No camera, microphone, location, contacts, or tracking (ATT) permissions are requested.

### 5. Third-Party Services & External Links

- **trace.moe** (`https://api.trace.moe/`): Processes uploaded screenshots and quota requests according to its own terms and privacy practices; see <https://trace.moe/terms>.
- **External Websites**: Links you explicitly tap (such as AniList, trace.moe, GitHub, Patreon, Google Play, or the App Store) open in your browser and are governed by those services' privacy policies.

### 6. Data Retention & Deletion

You remain in control of all local data at all times:

- **Delete History & Cached Images**: Swipe left on any record or long-press to multi-select and delete records along with their cached images from the History tab.
- **Remove API Key**: Clear the API key field in Settings and save to remove your stored key.
- **Remove All Local Data**: Clear WhatAnime's storage/cache in your device's system settings or uninstall the app at any time.
- **Third-Party Processing**: Mystery0 (JanYo Studio) retains no server-side copy of your data. For how `trace.moe` handles uploaded images, please review <https://trace.moe/terms>.

### 7. Children's Privacy

WhatAnime is not directed to children under 13 (or the minimum age of digital consent in your jurisdiction), and the developer does not knowingly collect personal information from children. WhatAnime includes an adult-content filter enabled by default to hide search results marked as adult content by `trace.moe` / AniList.

### 8. Changes to This Privacy Policy

We may update this Privacy Policy if app functionality or legal requirements change. Updates will be posted on this page with a revised "Last Updated" date.

### 9. Contact Us

If you have any questions about this Privacy Policy or how **WhatAnime** (`pw.janyo.whatanime`) handles data, please contact the developer:

- **Developer**: Mystery0 (JanYo Studio)
- **Email**: <mystery0dyl520@gmail.com>
- **Issue Tracker**: <https://github.com/JanYoStudio/WhatAnime/issues>
