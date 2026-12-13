# Mora

`D:\mora` 是 **Mora** 的 Android 客户端仓库（仓库根 = Gradle 工程根），沿用 `missu` 的 Kotlin + Jetpack Compose + Material 3 Expressive 工程底座与 Android CLI 工具链。

交付包名 `app.mora`，应用名 `Mora`，仅 Android。设计规范见 `DESIGN.md`，真机调试见 `docs/android-debugging.md`。

## 命令

```powershell
.\scripts\build.ps1                 # Android CLI 构建 debug APK
.\scripts\build.ps1 install         # 构建 + 装到设备
.\scripts\build.ps1 run             # 构建 + 装机 + 启动 MainActivity
.\scripts\build.ps1 release         # R8 + 资源压缩，归档到 .local/releases，沿用 debug 签名
.\scripts\build.ps1 check           # core/app 测试 + lint + debug 构建
.\scripts\build.ps1 push-dict       # 将 .local/dict/tld-full.db 推入设备应用目录
.\scripts\build.ps1 emulator        # 按模板创建/启动 Android 17.2 x86_64 模拟器
.\scripts\build.ps1 preview         # 渲染 Compose Preview 到 .local/previews
.\scripts\build.ps1 analyze         # 构建并分析 debug APK
.\scripts\build.ps1 analyze-release # 构建并分析 release APK
```

词典离线编译（Bun，禁止使用 npm / npx / pnpm）：

```powershell
bun run dict:test                   # 词条解析器单元测试
bun run dict:core                   # 仅编译内置核心高频词库 -> app/src/main/assets/tld-core.db
bun run dict:build                  # 全量编译 TLD.mdx -> core DB + .local/dict/tld-full.db
```

`scripts/build.ps1` 经独立 Android CLI（`android`）调用 Gradle，自动发现 `D:\Android\jdk-*` 最高版本与 `ANDROID_HOME=D:\Android\Sdk`。自动化采集输出加 `MORA_NO_DAEMON=1`。Gradle wrapper 9.6.0；Android Studio 不是构建依赖。

## 架构约束

- **模块边界**：
  - `:core` 纯 JVM 模块，禁止出现 `android.*` / `androidx.*`；负责结构化词条模型、JSON 解码、StripKey 归一化、词形还原、编辑距离纠错及欧路官方 OpenAPI v1 客户端。
  - `:app` UI 与平台适配，单向依赖 `:core`；使用 `androidx.sqlite:sqlite-bundled` 直连只读词典库与本地历史/生词本库，零 WebView、零第三方 UI 组件库。
  - `:baselineprofile` 仅用于生成启动与查词 Profile，不进交付 APK。
- **反过度工程**：不做未需求的通用 MDX 网页兜底渲染层，所有词典数据在离线编译阶段彻底结构化，端侧纯 Jetpack Compose 0ms 首帧成稿。
- **UI 规范**：遵循 Material 3 Expressive（material3 `1.5.0-rc01`）+ Backdrop `2.0.1` 液态玻璃（详见 `DESIGN.md`）；不使用 `SegmentedButton` / `NavigationBar` / `Medium|LargeTopAppBar`。图标统一 `material-icons-extended` Outlined，仅明确状态语义用 Filled。
- **版权与隐私边界**：
  - 原始 `.mdx` 与编译产物 `tld-core.db` / `tld-full.db` 不入 Git。
  - 欧路词典同步只走官方 OpenAPI（`https://api.frdic.com/api/open/v1`），Token 经 Android Keystore AES-GCM 加密存储，禁止写入日志、提交或明文导出。
- **构建与验收流程**：
  - 修改后先执行 `.\scripts\build.ps1`；未指定安装目标时构建后询问模拟器还是真机，禁止自动启动模拟器；明确目标后再 `install/run`（真机设 `ANDROID_SERIAL`）。
  - `check` 与提交解耦：未经明确要求禁止运行测试、`check` 或自动化实测；仅在要求完整验证或发布前执行一次，普通 UI 调整、局部修复与连续修正不执行。
  - 未经用户明确要求，构建装机后禁止点击、截屏、dump UI 或抓日志。
  - 注释用中文，标签仅用 `CRITICAL` / `WARNING` / `TODO` / `NOTE`；提交信息遵循英文 Conventional Commits。
