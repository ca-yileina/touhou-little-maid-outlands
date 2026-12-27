# Touhou Little Maid（1.12.2 / Outlands 移植）

[![Auto Build](https://github.com/ca-yileina/touhou-little-maid-outlands/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/ca-yileina/touhou-little-maid-outlands/actions/workflows/build.yml)

[车万女仆（Touhou Little Maid）](https://github.com/tartaricacid/TouhouLittleMaid) 的 Minecraft 1.12.2 非官方回移植版本，目标运行环境为 **Minecraft 1.12.2 + Outlands**。

本移植以上游 **26.1.2（NeoForge）** 为基准，将玩法、模型、动画、AI、GUI、语音与方块等内容按 1.12.2 / Outlands 的 API 重新实现；资源与数值尽量对齐上游，并非在原版 1.12.2 女仆模组上修改。

当前源码对应 **r51（2026-12-27）**，修物品显示名（裸 lang 键拼出 `.name`、实体名键缺失、英文方块名对齐上游）与女仆死亡提示（可读文案 + 本地化维度名，保留旅行地图坐标串）；详细变更见 [`CHANGELOG.md`](CHANGELOG.md)。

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
2. 构建模组，或从 Actions 的 Artifacts / GitHub Release（[`v2.0.0-outlands-r46`](https://github.com/ca-yileina/touhou-little-maid-outlands/releases/tag/v2.0.0-outlands-r46)）下载构建好的 jar；Release 同时附带主 jar、`SauriaLib-3.2.0-outlands-test.jar`、`INSTALL.txt`、`GUIDE.txt` 与 `SHA256.txt`。
3. 将以下两个文件放入实例的 `mods/` 目录：

```
mods/
├── touhou_little_maid-2.0.0-outlands.jar
└── SauriaLib-3.2.0-outlands-test.jar
```

`SauriaLib` 是 GeckoLib 3 的 1.12.2 分叉，缺少它主模组无法加载。

## 已实现内容

- 资源：435 个音效文件、贴图、模型与方块资源。
- 模型：234 个内置模型，支持 GECKO（原生 geo）与 BEDROCK / SIMPLE_BEDROCK 两类模型。
- 动画：上游动画脚本与模型自带的动画列表。
- 方块 / 物品：魂符、祭坛、坐垫、棋盘、神龛、书架 / 电脑 / 键盘等家具与墓碑等。
- 语音：语音包解析、网络同步与客户端播放。
- GUI：主界面、背包、任务、皮肤选择界面。
- AI / 任务：日常行为、日程、战斗、农活、剪毛、挤奶、钓鱼、棋盘等任务。

## 已知限制

- 本移植尚未完全对齐上游，部分功能与交互仍是近似实现。
- AI 采用 1.12.2 的单入口 `EntityAIBase` + 目标仲裁器结构，语义参考上游 Brain / Goal 体系，但实现结构不同。
- 水下行为目前只实现了强制上浮与丢弃寻路，未移植水肺药水判定与寻路 BFS。
- 野餐垫与餐食系统、可偷吃方块标签体系尚未移植，目前只支持原版蛋糕。
- POI 可达性使用 AABB 扫描与视线判断，未实现上游的 POI 管理器。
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

当前 r48 交付速查、验证结果与历史版本摘要。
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
