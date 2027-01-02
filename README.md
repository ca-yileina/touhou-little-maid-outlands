# Touhou Little Maid（1.12.2 / Outlands 移植）

[![Auto Build](https://github.com/ca-yileina/touhou-little-maid-outlands/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/ca-yileina/touhou-little-maid-outlands/actions/workflows/build.yml)

[车万女仆（Touhou Little Maid）](https://github.com/tartaricacid/TouhouLittleMaid) 的 Minecraft 1.12.2 非官方回移植版本，目标运行环境为 **Minecraft 1.12.2 + Outlands**。

本移植以上游 **26.1.2（NeoForge）** 为基准，将玩法、模型、动画、AI、GUI、语音与方块等内容按 1.12.2 / Outlands 的 API 重新实现；资源与数值尽量对齐上游，并非在原版 1.12.2 女仆模组上修改。

最近发布版本为 **r68（2027-01-02，tag [`v2.0.0-outlands-r68`](https://github.com/ca-yileina/touhou-little-maid-outlands/releases/tag/v2.0.0-outlands-r68)）**。r68 以 r61 主线为基础，完整保留 r53–r61 全部功能：多苦力怕撤离与深水 AI（r53–r57）、野餐篮/5×5 野餐垫/零食柜与女仆野餐 AI（r58）、三槽岗位/河童罗盘/小号/跨维狐狸卷轴（r59）、隙间无线 IO 过滤与 36 槽禁用配置 GUI（r60）、女仆自动备份与 `/tlm backup get` 照片恢复（r61）。同时完整移除手办、雕像与凿子（含第 4 创造页签、相关资源/语言键/成就与自检 99–101 题），留待后续重新完善；需要这些玩法可回退 r61。进游戏 `quick_tip` 保持删除。当前离线验证为 JUnit **303/303**（53 类）与 `verify_all` **194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（207 脚本，失败/跳过集合与 r61 基线一致）；本轮未跑真机全量自检（最近真机全量基线为 r58 FLAT/DEFAULT 102/102，包含已移除内容，不代表 r68 真机通过）。验证与回滚见 [`CHANGELOG.md`](CHANGELOG.md)。

## 基本信息

| 项目 | 内容 |
|---|---|
| 版本 | `2.0.0-outlands` |
| Mod ID | `touhou_little_maid` |
| 游戏版本 | Minecraft 1.12.2 |
| 加载器 | Outlands（1.12.2 Forge/Cleanroom 分支，Foundation 启动层 + LWJGL3） |
| 上游版本 | Touhou Little Maid 26.1.2（NeoForge） |
| 构建环境 | JDK 25 + Gradle 9.8.2（Wrapper） |
| 运行端 JVM | ≥ 25 |
| 必需前置 | `SauriaLib-3.2.0-outlands-test.jar`（已附带在 `libs/`） |
| 许可 | MIT，详见 [`LICENSE.md`](LICENSE.md) |

## 安装

1. 准备一个包含 Outlands 的 Minecraft 1.12.2 实例。
2. 构建模组，或从 Actions 的 Artifacts / GitHub Release（[`v2.0.0-outlands-r68`](https://github.com/ca-yileina/touhou-little-maid-outlands/releases/tag/v2.0.0-outlands-r68)）下载构建好的 jar；Release 同时附带主 jar、sources/dev jar、`SauriaLib-3.2.0-outlands-test.jar`、`INSTALL.txt`、`GUIDE.txt` 与 `SHA256.txt`。需要手办/雕像/凿子可回退 r61 安装包。
3. 将以下两个文件放入实例的 `mods/` 目录：

```
mods/
├── touhou_little_maid-2.0.0-outlands.jar
└── SauriaLib-3.2.0-outlands-test.jar
```

`SauriaLib` 是 GeckoLib 3 的 1.12.2 分叉，缺少它主模组无法加载。

## 已实现内容

- 资源：437 个音效文件、贴图、模型与方块资源。
- 模型：234 个内置模型，支持 GECKO（原生 geo）与 BEDROCK / SIMPLE_BEDROCK 两类模型。
- 动画：上游动画脚本与模型自带的动画列表。
- 方块 / 物品：魂符、祭坛、坐垫、棋盘、神龛、书架 / 电脑 / 键盘等家具、墓碑、野餐篮与 5×5 野餐垫、河童罗盘、小号、红白狐狸卷轴、隙间等。
- 语音：语音包解析、网络同步与客户端播放。
- GUI：主界面、背包、任务、皮肤选择、野餐食物栏、隙间过滤/36 槽禁用配置、岗位点、狐狸卷轴列表、全局配置等界面。
- AI / 任务：日常行为、三槽岗位日程、战斗、农活、剪毛、挤奶、钓鱼、棋盘、野餐入座进食等任务。
- 存档安全：女仆自动备份（默认每 180 秒、每只保留 3 份）与 `/tlm backup get` 查询/导出照片恢复。

## 已知限制

- 本移植尚未完全对齐上游，部分功能与交互仍是近似实现。
- AI 采用 1.12.2 的单入口 `EntityAIBase` + 目标仲裁器结构，语义参考上游 Brain / Goal 体系，但实现结构不同。
- 水下求生保留水肺 Buff/防溺护符豁免，支持 `MaidWaterNav` 三维六向有界 A* 跟随与近战追击（起点取真实脚格水格，顶盖下不强上浮）、六向换气 BFS（最多记录 2048 个水格）、100/140 换气滞回与换气禁传送，以及缺氧且无短补氧路线时饮用普通水肺药水。该实现是独立于原版 `PathNavigate` 的处理，尚非上游水下节点评估器与游泳姿态的完整 1:1 移植，复杂自然水域仍需实机验证。
- 野餐篮、5×5 野餐垫、零食柜及女仆四角入座进食已实现（r58 起，r68 保留）；r42 的 `MaidFoodPolicy`、`maid_edible` Ore 标签扩展与在家餐可食方块兜底也仍在，但不等价于完整上游餐食菜单系统。r68 已移除手办、雕像与凿子（保留于 r61 回退包），上游完整 POI 管理器仍未实现。
- 本地可达性通过共享短时缓存配合 AABB/寻路探测筛选部分目标；尚未实现上游完整 POI 管理器，复杂地形仍需实机验证。
- GUI 布局参考上游，但并非像素级一致。
- 渲染层使用 SauriaLib 的 GeckoLib 3 渲染管线复现上游效果，部分骨骼定位与裁剪行为与上游存在差异。
- 硬件显卡渲染与完整 GUI 流程仍建议在实际客户端中进一步验证。

## 从源码构建

需要 **JDK 25**（Unimined 1.4.47 要求 JVM 与 toolchain 均不低于 25）。

```bash
export JAVA_HOME=/path/to/jdk-25

# 首次运行会下载 Gradle 9.8.2 发行包
./gradlew --version

# 构建
./gradlew clean build
```

构建产物位于 `build/libs/`：

- `touhou_little_maid-2.0.0-outlands.jar`：主模组
- `touhou_little_maid-2.0.0-outlands-dev.jar`：开发版
- `touhou_little_maid-2.0.0-outlands-sources.jar`：源码包

首次构建需要联网下载依赖，依赖缓存完整后可以离线构建：

```bash
./gradlew clean build --offline
```

如果本地有离线依赖镜像，可通过 init 脚本注入（目录由环境变量指定，未设置时不生效）：

```bash
export TLM_PINNED_LIBS=/path/to/pinned-libs
export TLM_UNIMINED_MAVEN=/path/to/.gradle/caches/unimined/maven
./gradlew --offline --no-daemon --init-script tools/offline-gradle-init.gradle clean build
```

说明：`nexus.jsdu.cn` 与阿里云 Maven 镜像默认只在本机启用；在 GitHub Actions（`GITHUB_ACTIONS=true`）或设置 `TLM_NO_CN_MIRROR=1` 时会跳过国内镜像，直接使用官方仓库。

## 测试与校验

JUnit 测试：

```bash
./gradlew test
```

仓库的 `tools/` 下提供了一系列不依赖游戏客户端的源码级校验脚本，统一入口为：

```bash
python3 tools/verify_all.py
```

也可以单独运行需要的脚本，例如：

```bash
python3 tools/verify_ai_logic.py
python3 tools/verify_navigation.py
python3 tools/verify_animation.py
python3 tools/verify_lang_coverage.py
python3 tools/verify_water_creeper.py
python3 tools/verify_r39_fixes.py
```

其中部分与图像相关的脚本依赖 Pillow / numpy；未安装时会跳过或报环境错误，不影响其余校验。

## 持续集成

仓库已配置 GitHub Actions（`.github/workflows/build.yml`）：

- 每次 push、PR 或手动触发都会运行静态校验与 `./gradlew clean build`。
- 构建完成后上传主 jar、开发 jar 与源码 jar 到 Actions Artifacts。
- 推送 `v*` 或 `build*` 标签时，会自动创建 Release，附带主/开发/源码 jar、硬前置 SauriaLib、安装说明/上手指南与校验和。

更多说明见 [`自动构建说明.md`](自动构建说明.md)。

## 目录结构

```text
├── src/main/java/.../touhoulittlemaid/   # Java 源码（AI、实体、渲染、GUI、网络、注册等）
├── src/main/resources/                   # 模型、贴图、音效、语言文件与 mcmod.info 资源
├── src/test/java/                        # JUnit 测试
├── tools/                                # 移植工具、校验脚本与离线构建脚本
├── libs/                                 # 编译期前置 SauriaLib
├── licenses/                             # 第三方依赖许可证文本
├── .github/workflows/build.yml           # GitHub Actions 自动构建
├── build.gradle / settings.gradle / gradle.properties
├── LICENSE.md
├── README.md
├── AI-HANDOFF.md                         # 当前版本速查与交接
├── AGENTS.md                             # 工程入口与硬约束
├── HANDOVER.md                           # 开发交接说明
├── SOURCE-GUIDE.md                       # 架构与 AI 设计说明
├── CHANGELOG.md                          # 变更与验证记录
├── 自动构建说明.md / 精简说明.txt
└── 交接文档.md                           # 构建、代码地图与验证约定
```

## 开发文档

以下文档提供 r68 最近发布版（2027-01-02）的验证结论、回退点（r61/r52）及历史版本摘要：

- [`AGENTS.md`](AGENTS.md)：接手与改代码前必须遵守的硬约束。
- [`HANDOVER.md`](HANDOVER.md)：开发交接总览，包含构建、依赖与各阶段改动记录。
- [`SOURCE-GUIDE.md`](SOURCE-GUIDE.md)：代码架构、AI 设计与行为契约说明。
- [`CHANGELOG.md`](CHANGELOG.md)：按版本记录的改动与验证结果。
- [`tools/README.md`](tools/README.md)：工具与校验脚本说明。
- [`自动构建说明.md`](自动构建说明.md)：GitHub Actions 构建与 Release 流程。

## 许可证与致谢

- 上游项目：[Touhou Little Maid](https://github.com/tartaricacid/TouhouLittleMaid)，作者 TartaricAcid 及贡献者。
- 运行前置：[GeckoLib](https://github.com/bernie-g/geckolib)（MIT）及其 1.12.2 分叉 SauriaLib。
- 运行平台：[Outlands](https://github.com/Project-Outlands/Outlands)（1.12.2 Forge/Cleanroom 分支，Foundation / LWJGL3）；Unimined。
- 本项目采用 **MIT** 许可，详见 [`LICENSE.md`](LICENSE.md)。
- `licenses/` 下的第三方依赖保留各自许可，其中 chess / xqwlight 为 GPL-2.0，geckolib / mclib / mocha 为 MIT，vorbis-java-core 为 Apache-2.0。
- `libs/SauriaLib-3.2.0-outlands-test.jar` 版权归其作者，不属于本项目产物。
- 仓库中包含的东方 Project 角色模型、贴图、语音以及 Minecraft 15 周年皮肤等第三方素材，版权归各自原作者所有，不在本项目 MIT 许可覆盖范围内。

本项目为非官方移植，与上游作者 tartaricacid 及 Outlands / Cleanroom 团队无隶属关系。
