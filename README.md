# Mora

极简、克制、亚毫秒级离线查词的 Android 原生词典（Kotlin + Jetpack Compose + Material 3 Expressive）。

## 特点

- **真正 0ms 原生渲染**：离线将 `LDOCE6++ En-Cn V2.19` 与 `The Little Dict (TLD.mdx)` 融合编译为单一块压缩结构化 SQLite（schema v2），端侧 **0 WebView、0 HTML、0 JS**，首帧即终态，无任何样式闪烁或布局跳动。
- **亚毫秒本地检索**：基于 `androidx.sqlite:sqlite-bundled` + `WITHOUT ROWID` 聚集索引 + StripKey 归一化 + 英文词形还原 + 拼写纠错，内置 9.1 万词一体库（覆盖 100% 朗文词条、TLD 高频词频/考纲与常用短语），开箱即用。
- **单手悬浮搜索 + 跨 App 瞬查**：底部液态玻璃搜索岛（Backdrop 2.0.1），并在系统选中文本菜单注册 `ACTION_PROCESS_TEXT` 透明悬浮底卡，任意软件划词秒看。
- **三级发音链路**：本地 LRU 磁盘缓存（播过即永久离线）→ 在线英/美真人发音源 → 系统离线 TTS 自动兜底。
- **欧路官方 OpenAPI 同步**：无需逆向登录，通过欧路开放平台 Token（Android Keystore AES-GCM 加密存储）同步个人生词本与笔记；查词历史与收藏本地离线保存。

## 快速开始

### 1. 编译内置词库（需本机持有 `TLD.mdx` 与 `LDOCE6++ En-Cn V2-19.mdx`）

可通过 `TLD_MDX_PATH` 与 `LDOCE_MDX_PATH` 环境变量覆盖默认源路径：

```powershell
bun run dict:test     # 运行解析器与融合器单元测试
bun run dict:build    # 双源编译内置一体库 -> app/src/main/assets/tld-core.db
```

### 2. 构建与运行 Android 应用

```powershell
.\scripts\build.ps1            # 构建 debug APK
.\scripts\build.ps1 run        # 构建 + 安装 + 启动（ANDROID_SERIAL 可指定真机）
.\scripts\build.ps1 check      # 单元测试 + lint + debug 构建
```

> 仓库本身不含任何有版权的 `.mdx` 或编译后词典数据文件；开源使用者可按上述脚本编译个人持有的词典源文件。
