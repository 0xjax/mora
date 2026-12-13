# Mora

极简、克制、亚毫秒级离线查词的 Android 原生词典（Kotlin + Jetpack Compose + Material 3 Expressive）。

## 特点

- **真正 0ms 原生渲染**：离线将 `LDOCE6++ En-Cn V2.19` 与 `The Little Dict (TLD 2018.09.15)` 融合编译为单一块压缩结构化 SQLite（schema v2），端侧 **0 WebView、0 HTML、0 JS**，首帧即终态，无样式闪烁与布局跳动。
- **双层词条体验**：首屏即读的「速查层」（英美双音标与发声胶囊、考纲/朗文 S·W·AWL 词频、柯林斯星级、释义占比、简明释义与词形变化）+ 按需展开的「朗文双解学习层」（多词目切换、Signpost 路标、双语释义与例句、搭配、动词短语与 COCA/EPFD 语料分布）。
- **亚毫秒本地检索**：基于 `androidx.sqlite:sqlite-bundled` + `WITHOUT ROWID` 聚集索引 + StripKey 归一化 + 英文词形还原 + 拼写纠错，内置 9.1 万词一体库，离线开箱即用。
- **单手悬浮搜索 + 跨 App 瞬查**：底部液态玻璃搜索岛（Backdrop 2.0.1），支持桌面搜索小组件、下拉控制中心磁贴及系统划词菜单 `ACTION_PROCESS_TEXT` 透明悬浮底卡，任意阅读软件内划词即看。
- **三级发音链路**：本地 LRU 磁盘缓存（播过即永久离线）→ 在线英/美真人发音源 → 系统离线 TTS 自动兜底（长按发音胶囊支持 `0.7×` 慢速跟读）。
- **欧路官方 OpenAPI 同步**：无需逆向登录，通过欧路开放平台 Token（Android Keystore AES-GCM 加密存储）同步个人生词本与笔记；查词历史与收藏本地离线保存。

## 下载与使用

可前往 [Releases](https://github.com/0xjax/mora/releases) 下载最新 `Mora-*-arm64-v8a.apk`（已内置离线双源一体词库，支持 Android 8.0+ / `arm64-v8a`），安装即用。

> Release 预编译包暂沿用调试签名便于个人侧载测试；后续若切换正式签名需先卸载旧包。

## 自行构建

### 1. 编译内置词库（需本机持有 `TLD.mdx` 与 `LDOCE6++ En-Cn V2-19.mdx`）

可通过 `TLD_MDX_PATH` 与 `LDOCE_MDX_PATH` 环境变量覆盖默认源路径（使用 [Bun](https://bun.sh/)）：

```powershell
bun run dict:test     # 运行解析器与融合器单元测试
bun run dict:build    # 双源编译内置一体库 -> app/src/main/assets/tld-core.db
```

### 2. 构建与运行 Android 应用

```powershell
.\scripts\build.ps1            # 构建 debug APK
.\scripts\build.ps1 run        # 构建 + 安装 + 启动（ANDROID_SERIAL 可指定真机）
.\scripts\build.ps1 check      # 单元测试 + lint + debug 构建
.\scripts\build.ps1 release    # R8 混淆 + 资源压缩，归档至 .local/releases
```

## 数据来源与致谢

本项目在离线词库构建与端侧能力中涉及以下数据与公开服务来源，特此标明并致谢：

| 内容 | 来源 | 说明 |
|---|---|---|
| 权威英汉双解正文、英美双音标、双语例句、搭配与 S/W/AWL 词频 | **LDOCE6++ En-Cn V2.19** | 基于 Longman Dictionary of Contemporary English (6th Edition) 的社区双解词典整理版 |
| 简明中文释义、考纲标签、柯林斯星级、释义占比、COCA / EPFD 语料词频与词形数据 | **The Little Dict (TLD 2018.09.15)** | 由 Garypang 整理发布的经典开源语料词典 |
| 在线真人发音与离线兜底 | **有道词典公开音频端点 / Android TextToSpeech** | 端侧自动缓存已播音频，断网自动回落系统 TTS |
| 云端生词本与笔记同步 | **欧路词典官方 OpenAPI v1** | 通过 `api.frdic.com` 官方开放接口通信，用户自行提供个人 Token |

## 免责声明（Disclaimer）

1. **仅供个人学习与研究**：本项目源代码以 [MIT License](LICENSE) 开源；仓库本身**不包含**任何原始 `.mdx` 文件或编译后的词典数据库。GitHub Releases 中附带内置词库的预编译安装包**仅供个人语言学习、离线查词与技术研究使用，严禁用于任何商业用途、盈利性分发或二次打包售卖**。
2. **版权归属**：所涉词典正文、释义、例句、音标及语料统计数据的版权与知识产权均归原出版机构（Pearson Education / Longman 等）及原社区制作者所有，本项目不主张对任何第三方词典数据的所有权。
3. **侵权移除通道**：如原版权方或权利人认为本项目 Release 附件涉及版权问题，请通过 GitHub Issue 告知，我们将在收到通知后第一时间核实并移除相关二进制附件。
4. **使用限制**：请在下载体验后遵循所在地区相关法律法规；建议支持并购买正版朗文辞书与官方词典服务。
