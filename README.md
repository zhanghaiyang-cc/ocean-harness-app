# Ocean Harness Android App

[![Demo](https://img.shields.io/badge/Demo-www.zhanghy.cc-0e7490)](https://www.zhanghy.cc/)
[![Backend](https://img.shields.io/badge/Backend-ocean--harness-2f6f8f)](https://github.com/zhanghaiyang-cc/ocean-harness)
[![Admin](https://img.shields.io/badge/Admin-ocean--harness--admin-2f6f8f)](https://github.com/zhanghaiyang-cc/ocean-harness-admin)
[![Workstation](https://img.shields.io/badge/Workstation-ocean--harness--workstation-2f6f8f)](https://github.com/zhanghaiyang-cc/ocean-harness-workstation)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

Ocean Harness 的 Android 客户端，使用 **Kotlin + Jetpack Compose** 编写。

App 启动后只需填写一次 **API Key**，即可使用 Ocean Harness 的 Agent：切换 Agent / 场景、新建会话、流式聊天、查看历史会话，并支持上传图片与文件进行多模态对话。

官网 / 在线体验：[https://www.zhanghy.cc/](https://www.zhanghy.cc/)

**相关项目**：[主仓库 ocean-harness](https://github.com/zhanghaiyang-cc/ocean-harness) · [管理后台 ocean-harness-admin](https://github.com/zhanghaiyang-cc/ocean-harness-admin) · [桌面工作站 ocean-harness-workstation](https://github.com/zhanghaiyang-cc/ocean-harness-workstation)

服务地址由 `SecureStore.DEFAULT_BASE_URL` 固定指定（开源版本为占位地址，分发构建时替换为你的服务地址），用户无需填写。

## 功能

- **API Key 引导**：首次进入填写 `oh_...` Key，校验通过后进入对话；Key 使用 `EncryptedSharedPreferences` 加密保存在本机。
- **启动健康检查**：每次 App 进入前台请求 `GET /open/v1/health`（无需 API Key）；失败弹窗「服务器连接失败」，可点击重试。
- **专用 userId**：由 API Key 的 SHA-256 派生，同一把 Key 永远对应同一个 `userId`（`ohapp_` + 40 位十六进制），历史会话自动归集。
- **左上角历史抽屉 / Agent 切换**：点击左上角菜单打开左侧历史会话；抽屉顶部「我的」可查看账号信息、进入记忆 / 云盘入口与退出登录。Agent 为外层，展开某个 Agent 后选择其下场景。
- **我的 / 记忆**：展示当前 userId、Key 掩码与服务器地址；云盘为占位入口；记忆页支持设置本机密码，密码按 userId 加密缓存（退出登录不丢，清 App 数据后需重新设置），每次进入需解锁。
- **退出登录**：在「我的」中确认后退出到 Key 输入页，需重新填写 Key 登录。
- **新建会话 / 历史会话**：聊天页右上角新建会话；历史按时间从早到晚排列，每行展示「会话名 / Agent 名 · 场景名 / 时间」，点选即可恢复该会话消息；长按会话或向左滑动可唤出「重命名 / 删除」按钮，重命名仅保存在本地、不上传服务端。
- **会话现场恢复**：退出 App 后再次打开，自动回到上次正在查看的会话并加载其消息；该会话已被删除或网络异常导致取不到时，退回新会话。
- **切换场景自动新会话**：正在查看历史会话时选择新场景，会保留该会话不变、自动创建一个新会话，并弹窗提示「切换场景，已创建新会话」。
- **删除历史会话**：调用 `DELETE /open/v1/sessions/{sessionId}` 逻辑删除；删除当前正在查看的会话后会清空当前对话。
- **SSE 流式聊天**：展示增量文本、执行步骤与状态；支持中途停止；断连后本轮仍可能在服务端继续执行。断流会自动续传，续传失败时提示可在消息底部继续滑动页面刷新，重新拉取本轮消息。
- **不打断浏览**：向上翻看历史消息时，新内容到达不再强制滚到底；回到底部后恢复自动跟随。
- **Markdown 渲染**：助手回复按 Markdown 展示，支持标题、加粗/斜体/删除线、行内代码与代码块、有序/无序/嵌套列表、引用、分割线、表格，链接可点击跳转。
- **媒体渲染**：单独成行的图片链接直接显示为图片，点击进入全屏、支持双指缩放；视频链接显示封面与播放按钮，点击用内置播放器播放（小文件取首帧做封面，大文件显示通用播放卡片）。
- **文件查看 / 下载**：docx、pdf、xlsx、md、json、txt、csv 附件与正文文件链接点开可选择「查看 / 下载」；查看用内置查看器（PDF 按页渲染、docx/xlsx 提取文本、文本类可编辑），下载写入系统下载目录，全程不跳出 App。
- **签名链接自愈**：私有桶链接过期返回 403 时，会调用 `POST /open/v1/files/sign` 按对象 key 换一条新链接后自动重试，不需要用户手动刷新。
- **图片长按保存**：聊天图片与全屏查看器内长按可保存到相册，不经过浏览器。
- **豆包式输入框**：底部胶囊输入框只保留 `+`；点击弹出「拍照 / 相册 / 文件」，输入内容后 `+` 变为蓝色发送按钮。
- **多模态**：支持拍照、相册多选图片与文件选择（png/jpg/webp/gif、pdf、docx、xlsx、csv、txt、md、json）；先上传拿 `key`，再随消息发送。单条消息最多 6 个附件 / 3 张图片，单文件上限 10MB。
- **附件回看**：历史消息中的图片按签名 URL 展示，文件可点击打开。
- **外观设置**：会话抽屉 → 设置 → 外观，可切换「澄明 / 青野 / 深海 / 暖笺 / 星轨 / 夜空」六种视觉风格（配色、字体层级、组件形状均不同，跟随系统深浅色；夜空恒为深色底浅色字），并可给会话消息区设置本机背景图、随时删除恢复默认。
- **桌面任务组件**：长按桌面添加「任务」组件，`待做 / 完成` 页签切换；完成项点「确定」后不再展示；支持 2x2–4x4 缩放；组件不显示乘车人等敏感信息。

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 | Kotlin 1.9.22 |
| UI | Jetpack Compose + Material 3 |
| 网络 | OkHttp 4.12 + okhttp-sse（POST SSE） |
| 序列化 | kotlinx.serialization |
| 图片 | Coil Compose |
| 存储 | androidx.security.crypto EncryptedSharedPreferences |
| 构建 | AGP 8.2.2 / Gradle 8.4 / JDK 17 / compileSdk 34 / minSdk 26 |

## 构建

前置：JDK 17、Android SDK（platform 34）。

```bash
# 1. 指定本机 SDK
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties

# 2. 构建 Debug APK
./gradlew assembleDebug

# 产物
# app/build/outputs/apk/debug/app-debug.apk

# 3. 安装到已连接设备
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Release 包当前不启用混淆；如需正式签名，请在 `app/build.gradle.kts` 中补充 `signingConfigs`。

## 使用

1. 打开 App，粘贴 Ocean Harness 后台创建的 API Key。
2. 点击「进入对话」，App 会调用 `GET /open/v1/agents` 校验 Key 并加载可用的 Agent / 场景。
3. 在左上角切换 Agent 与场景；输入消息发送。
4. 点击图片图标选择相册图片，或点击回形针选择文件；上传完成后随消息一起发送。
5. 点击右上角历史按钮查看 / 打开历史会话。

### 桌面任务组件

- 长按桌面空白处 → 添加小部件 → 海驭「任务」。
- `待做 / 完成` 两页签切换；完成项点「确定」后不再出现在组件中，App 任务页仍保留。
- 支持 2x2 到 4x4 缩放；组件仅展示车次、日期与状态，不展示乘车人、证件号、手机号、账号与订单号。

## API Key 权限

该 Key 至少需要勾选以下操作：

- `openListAgents`、`openListAgentRoles`
- `openCreateAgentReply` / `openStreamAgentReply`（App 使用流式接口）
- `openListUserSessions`、`openListSessionMessages`
- `openDeleteUserSession`（删除历史会话）
- `openUploadAgentAttachment`（附件上传，需后端支持）

并在后台为该 Key 授权至少一个 Agent 及其场景。

## userId 规则

```text
userId = "ohapp_" + sha256(apiKey.trim()).hex().take(40)
```

Key 不变则 userId 不变；在「我的」中退出登录并重新填写 Key，即切换为另一个终端用户。App 在 Key 输入框下方实时预览派生的 userId。

## 使用的 Open API

| 方法 | 路径 | 用途 |
|---|---|---|
| GET | `/open/v1/health` | 启动健康检查（无需 API Key） |
| GET | `/open/v1/agents` | 校验 Key、拉取可用 Agent |
| GET | `/open/v1/agents/{agentId}/roles` | 拉取 Agent 下可用场景 |
| POST | `/open/v1/agent/chat/stream` | SSE 流式对话 |
| POST | `/open/v1/agent/attachments` | 上传图片 / 文件（multipart：`file` + `userId`） |
| GET | `/open/v1/users/{userId}/sessions` | 历史会话 |
| DELETE | `/open/v1/sessions/{sessionId}` | 逻辑删除历史会话 |
| GET | `/open/v1/sessions/{sessionId}/messages` | 历史消息（含附件签名 URL） |

请求统一使用 `X-API-Key` 鉴权，字段为 camelCase。

> 附件上传接口与对话请求的 `attachments` 字段属于服务端扩展能力。若目标环境尚未部署对应后端版本，上传会返回 404；请先更新 Ocean Harness 服务端。

## 目录

```text
app/src/main/java/com/oceanharness/app/
├── MainActivity.kt              # 单 Activity 入口与页面切换
├── OceanViewModel.kt            # 连接、会话、流式事件、上传状态
├── data/
│   ├── Dto.kt                   # API 契约与 SSE 事件模型
│   ├── OceanApi.kt              # OkHttp 请求 + SSE
│   ├── OceanRepository.kt       # 目录 / 会话 / 上传 / 流式门面
│   └── SecureStore.kt           # 加密存储与固定服务地址
├── ui/
│   ├── ChatScreen.kt            # 聊天、顶栏切换、历史会话、附件
│   ├── Markdown.kt              # Markdown 解析与 Compose 渲染
│   ├── SetupScreen.kt           # API Key 引导
│   ├── UiModels.kt              # UI 状态模型
│   └── theme/Theme.kt           # 海洋主题（明 / 暗）
└── util/
    ├── Identity.kt              # keyHash → userId、地址规范化
    └── TimeText.kt              # 时间展示
```

## 安全说明

- API Key 仅存本机加密存储，不打印到日志、不写入仓库。
- `local.properties`、构建产物与 IDE 文件已在 `.gitignore` 中排除。
- 附件通过服务端签发的短期 URL 访问，不持久化到本地。

## 已知限制

- 附件上传依赖服务端配置 OSS；未配置时接口会返回 503。
- 附件签名 URL 默认 1 小时过期；重新打开历史会话会重新签发。
- 应用内未做离线缓存；断网时仅展示当前内存中的会话。

## 许可协议

本项目基于 [Apache License 2.0](LICENSE) 开源。
