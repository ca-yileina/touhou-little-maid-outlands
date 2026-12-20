# Touhou Little Maid → Minecraft 1.12.2 / Outlands 回移植

[![Auto Build (TLM 2.0.0 Outlands)](actions/workflows/build.yml/badge.svg)](actions/workflows/build.yml)

把 [Touhou Little Maid](https://github.com/tartaricacid/TouhouLittleMaid)（东方女仆）**26.1.2 / NeoForge** 的玩法、资源、模型、动画、AI、GUI、语音、方块，回移植到 **Minecraft 1.12.2 + Outlands Loader**（Cleanroom 系 / LWJGL3 / Foundation）。

> **自动构建**：已配置 GitHub Actions（`.github/workflows/build.yml`）。每次 push / PR / 手动触发都会自动编译并上传 jar；打 `v*` / `build*` 标签会发布 Release。详见 [`自动构建说明.md`](自动构建说明.md)。构建产物在 Actions 页面的 Artifacts 中下载。

> **这不是在原版 1.12.2 女仆项目上改**，而是以上游 26.1.2 为基准做跨版本回移植：
> 资源与数值以上游源码/资源包为准，代码按 1.12.2 的 API 重写。

| 项 | 值 |
|---|---|
| 当前版本 | `2.0.0-outlands`（对外标签 r34，2026-12-20；早期 build 265 等仅作内部历史） |
| Mod ID | `touhou_little_maid` |
| 目标端 | Minecraft 1.12.2 + Outlands Loader |
| 上游基准 | Touhou Little Maid 26.1.2（NeoForge 1.21 风格） |
| 构建 toolchain | JDK 25 + Gradle 9.9.2（离线构建见下） |
| 运行端 JVM | **≥ 25**（JRE 25 / Java 27 均已实机启动通过） |
| 硬前置 | `SauriaLib-3.2.0-outlands-test.jar`（GeckoLib 3 的 1.12.2 分叉，已附在 `libs/`） |

---

## ⚠️ 先读这段（分发 / 二次开发前）

- 本项目是**个人非官方移植**，与上游作者 **tartaricacid** 及 Outlands / Cleanroom 团队无隶属关系。
- 许可：代码 **MIT**、资源 **CC BY-NC-SA 4.0**（沿用上游），全文见 [`LICENSE.md`](LICENSE.md)。
  第三方依赖的许可证文本见 [`licenses/`](licenses/)，其中 chess / xqwlight 为 **GPL-2.0**。
- 仓库里的 `libs/SauriaLib-*.jar` 是编译期必需的前置（`build.gradle` 用 `compileOnly files(...)` 引用），
  不是本项目产物，版权归其作者。
- 这是一个**进行中的移植**：资源、模型、动画、AI 与主要交互已移植，但**不是 1:1 复刻**。
- ⚠️ **第三方版权素材**：`assets/` 内含**东方 Project 角色模型/贴图/语音**（版权归 ZUN / 各原作者），以及 `assets/minecraft_15th/`（Minecraft 官方 15 周年皮肤）。这些通常**不可随本仓库随意再分发**。公开发布前请自行确认许可，或将其从仓库剥离（改为外链 / 自建资源分发），仅保留你原创的代码。
- 验证与进度以 **r34** 为准：JDK 25 + Gradle 9.9.2 离线构建成功，主 jar `fa09589bb14c`（class major 69），JUnit 162/162，离线门禁 `tools/verify_all.py` 本机 179 通过 / 7 失败（环境缺 Pillow/numpy，非代码回归）/ 2 跳过。r10–r34 逐项变更见 [`CHANGELOG.md`](CHANGELOG.md)，机器可读事实见 `../PROJECT-FACTS.json`。
- 重要：**全程未启动游戏客户端**。水感、苦力怕拦截/恐慌手感、非 GeckoLib 动画切换、纹理与背包观感等**仍需真机确认**，静态门禁只保证接线/常量/资源正确，不等于表现正确。

---

## 快速开始

### 1. 构建

```bash
# 需要 JDK 25（Unimined 1.4.47 要求 toolchain ≥ 25）
export JAVA_HOME=/path/to/jdk-25

# 首次联网跑一次，下载 Gradle 9.8.2 发行包（约 130 MB）
./gradlew --version

# 之后可离线构建：
./gradlew clean build --offline
# 已自行安装 Gradle 9.9.2 时也可： gradle clean build --offline

# 若本地有离线依赖镜像，可用 init 脚本注入（路径全部走环境变量，无硬编码）：
#   export TLM_PINNED_LIBS=/abs/path/to/pinned-libs
#   export TLM_UNIMINED_MAVEN=/abs/path/to/.gradle/caches/unimined/maven
#   ./gradlew --offline --no-daemon --init-script tools/offline-gradle-init.gradle clean build
# 未设这两个变量时脚本不注入任何仓库，等价于普通在线构建。

# 产物：
#   build/libs/touhou_little_maid-2.0.0-outlands.jar         ← 主模组
#   build/libs/touhou_little_maid-2.0.0-outlands-dev.jar     ← 开发版（含调试）
#   build/libs/touhou_little_maid-2.0.0-outlands-sources.jar
```

> **两个常见坑**
> 1. 默认 `java` 若是 17/20/21，会报 Unimined 需要 ≥25 —— 必须显式设 `JAVA_HOME`。
> 2. 首次构建必须联网拉依赖；依赖缓存齐全后 `--offline` 可用。

### 2. 运行

把**两个 jar 一起**放进实例的 `mods/`：

```
mods/
├── touhou_little_maid-2.0.0-outlands.jar
└── SauriaLib-3.2.0-outlands-test.jar      ← 缺它主模组不加载
```

客户端需 Minecraft 1.12.2 + Outlands Loader 实例（HMCL 可直接导入官方 Outlands MMC 包）。

### 3. 离线校验（不需要开游戏）

```bash
cd tlm-maid            # 注意：需在工程根目录执行
python3 tools/verify_ai_logic.py     # AI 契约：14 Goal / canUse 纯读 / 冷却 / 恐慌门控  → 40 项
python3 tools/verify_navigation.py   # 寻路契约与仿真                                   → 27 项
python3 tools/verify_animation.py    # 模型动画脚本与 geo 文件覆盖                       → 28 项
python3 tools/verify_lang_coverage.py # 中英语言键对等 + 玩家提示不得硬编码中文
```

`verify_ai_logic.py` 会读取**同级目录**的 `SOURCE-GUIDE.md`，请保持仓库根目录结构不变。

---

## 目录结构

```
tlm-maid/
├── src/main/java/.../touhoulittlemaid/
│   ├── ai/                     # Brain 等价层：MaidBrainEngine / MaidActivity / BrainContext / BrainDecision
│   ├── entity/
│   │   ├── ai/                 # 感知 MaidPerception、仲裁 MaidGoalScheduler、13 个 Goal、寻路、门、移动
│   │   ├── task/               # 13 个任务执行器（农活 / 攻击 / 剪毛 / 挤奶 / 钓鱼 / 棋盘…）
│   │   ├── MaidBrainAi.java    # 唯一 EntityAIBase 入口（单入口 + 正交反射层）
│   │   ├── EntityMaid.java     # 实体本体、DataParameter、动画控制器、BrainContext 组装
│   │   └── MaidSleeping / JoySeating / EntitySit ...
│   ├── client/                 # GeckoLib 渲染、Bedrock 动画脚本引擎、模型目录、GUI
│   ├── playbook/               # 上游 playbook / 日程（MaidSchedule26）
│   ├── network/ sound/ registry/ command/ ...
├── src/main/resources/assets/touhou_little_maid/
│   ├── maid_models.json        # 234 个内置模型索引（geo / texture / animation / scale / animations 脚本列表）
│   ├── geckolib/               # geo 模型与 animation json
│   ├── sounds/ + sounds.json   # 435 个 ogg、56 个 sound key
│   └── ...
├── src/test/java/              # JUnit（渲染层 2 + 领域自测 1，内含 656 项断言）
├── tools/                      # 移植与校验脚本（230+ 个 py + README.md）
├── 交接文档.md / 完善报告.md / 版本融合审查报告.md   # 分主题交接与审查报告
├── licenses/                   # 上游第三方依赖许可证
├── libs/                       # 编译期前置 SauriaLib
├── HANDOVER.md                 # ★ 接手者先读这个
├── SOURCE-GUIDE.md             # 架构与 AI 设计说明（verify 脚本依赖）
└── build.gradle / settings.gradle / gradle.properties
```

---

## 已移植范围

| 模块 | 状态 | 说明 |
|---|---|---|
| 资源 | ✅ | 435 个音效 ogg、56 个 sound key、贴图、模型、方块贴图按上游移植 |
| 模型 | ✅ | 234 个内置模型（`GECKO` 原生 geo + `BEDROCK` / `SIMPLE_BEDROCK` 旧模型两条轨道） |
| 动画 | ✅ | 81 个上游动画脚本 + 每个模型自带脚本列表（`BedrockAnimation` 引擎逐条驱动 `GeoBone`） |
| 方块 / 物品 | ✅ | 魂符、祭坛、坐垫、棋盘等注册与贴图 |
| 语音 | ✅ | 语音包 key 解析 + 网络同步 + 客户端播放 |
| GUI | 🟡 | 主界面 / 背包 / 任务 / 皮肤选择已重建，**布局参考上游但非像素级一致** |
| AI | 🟡 | 13 个 Goal + 三态日程 + 感知/仲裁/能力四层，按上游对齐三轮，见「已知缺口」 |
| 任务 | 🟡 | 13 个执行器可用，部分上游任务（野餐 / 餐食）未移植 |

---

## 已知缺口（如实列出，欢迎接手）

1. **AI 不是 1:1 复刻 Brain**：上游是 NeoForge `Brain` / `MemoryModuleType` / `Sensor` / `Activity` 体系；
   这里是 1.12.2 的单入口 `EntityAIBase` + 目标仲裁器（`MaidGoalScheduler`），**语义对齐、结构不同**。
   单入口的原因：1.12.2 `EntityAITasks` 按 `mutexBits` 抢锁，多个 AI 同时改导航会互相打断。
2. **缺氧只做了「强制上浮 + 丢路径」**：上游还有水肺药水判定与 `MaidPathFindingBFS` 找空气方块。
3. **娱乐方块种类有限**：仅已注册的棋类 / 坐垫；上游的**野餐垫与餐食系统未移植**。
4. **可偷吃方块只有原版蛋糕**：上游 `IMaidEdibleBlock` 标签体系未移植。
5. **无 POI 可达性检查**：上游用 `PoiManager` 做可达性筛选，这里退化为 AABB 扫描 + 视线。
6. **真机回归仅覆盖软件渲染 + 非完整 GUI**：build 255/256 的干净构建、JUnit 与离线校验
   已记录贯通，并在 Mesa llvmpipe 下对照过三组渲染配置。但沙箱**无 GPU 直通**，硬件渲染 /
   完整 GUI 段 / 真实显卡驱动行为未覆盖，**客户端行为仍需在你的真机上按下方清单复核**。
   详见 `CHANGELOG.md` 对应章节。
7. **GUI 与上游仍有差距**：1.12.2 的 `GuiContainer` 槽位 API 与 1.21 差异较大，部分交互是近似实现。
8. **渲染层是语义复刻、非同一 API**：SauriaLib 没有上游 `GeoLocatorType`，这里用同名定位骨骼 +
   `MatrixStack` 骨骼链复现；`down` 面的 v 方向翻转、12 个模型的像素级 UV 越界、
   10 张非 2 次幂贴图仍沿袭上游，未做重采样。详见 `CHANGELOG.md` 对应章节。

---

## 给自己 / 接手者的验收清单

> build 255/256 已在沙箱用 Mesa llvmpipe 软件渲染跑通 1.12.2 / Outlands 客户端并取证，
> 但为**软件渲染**、且截图未随源码仓库分发。沙箱无硬件 GPU，以下内容请**在你的真机（真实显卡）**上复核：

**AI / 行为**
1. `/time set 13000`（DAY 日程进 IDLE）→ 女仆应自己走到家范围内的棋盘/坐垫坐下；无座位则正常漫游。
2. 苦力怕放 10 格外 → 不逃；7 格内且可见 → 立刻 PANIC 并拉开距离。
3. 苦力怕关墙后 5 格 → **不**恐慌（无视线）。
4. 坐在坐垫上被靠近 → 站起来跑，不是原地抖。
5. 威胁消失后 → 不再反复进 PANIC。
6. 弓 + 攻击任务 → 进射程后左右横移射击；主人跑远先跟回来。
7. 拿蛋糕站 6 格内 → 乞食；隔墙 / 收起蛋糕 → 姿态立刻收起。
8. 掉落物放墙后或家园外 → 女仆不再跑过去捡。
9. 近战好感升档后触及距离变远；隔墙放怪不再「打空气」。

**渲染 / 动画**
10. 女仆待机、走路、挥手、坐下、睡觉、游泳、上船 —— 各姿态骨骼应有动作（v99 修的就是「完全没动画」）。
11. 换不同模型（含旧 `BEDROCK` 模型）→ 动作不应错位或僵死。
12. 默认 GECKO 皮肤手持钻石剑 → 应握在右手手心、朝身前伸出，不镜像、不插进裙摆（v102）。
13. 换到灵梦 / 魔理沙等 Bedrock 皮肤 → 手臂、发饰、裙摆的左右贴图应对称，
    不再「半边花纹反了 / 侧面串色」（v102 修的 `cube.mirror`）。
14. 下载第三方皮肤包 → 镜像部件同样正常（覆盖运行期 Box UV 展开路径）。

---

## 接手建议（从哪看起）

1. **`HANDOVER.md`** —— 开发者交接总览：版本、构建、前置、每轮改了什么、哪些结论已过时
   （尤其「照抄上游修旧模型武器挂点」被证伪并撤销，勿重蹈）。
2. **`CHANGELOG.md`** —— 按 build 序号记录的完整改动与验证证据（**最新进展先看这份**）。
3. **`SOURCE-GUIDE.md`** —— 架构总览、Goal 优先级表、AI 分层设计。
4. **`交接文档.md` / `完善报告.md` / `版本融合审查报告.md`** —— 分主题的交接与审查报告。
5. **`tools/README.md` / `自动构建说明.md`** —— 离线校验脚本用法、CI 自动构建说明。
6. **改 AI 前先跑 `tools/verify_ai_logic.py`** —— 它把「Goal」「canUse 必须纯读」「冷却必须绝对时间戳」
   「恐慌门控顺序」等契约固化成了可执行断言，改坏了会立刻报错，不用等开游戏。

> 注：开发早期曾产出过 `docs/修复报告-v*.html`、`TLM-v7*.html` 等过程报告，
> 这些**未随源码包分发**，其结论已并入上述 Markdown 文档，请勿再按旧引用去找文件。

**改代码时请守住这几条**（都是踩过坑换来的）：
- `canUse()` 必须**纯读**：不能扣冷却、不能赋 `this.target`，否则仲裁器每 tick 调用会重复消耗。
- 所有冷却用 `ticksExisted` 的**绝对时间戳**，不要写 `--cooldown`。
- 骑乘 / 坐姿要在 `MaidBrainAi` 层统一 `scheduler.suspend()`，别让各 Goal 自己判断。
- `enablePanic` 只有一个判定入口 `MaidCombatLogic.panicAllowed()`，不要各处重写。
- 1.12.2 的下坐骑是 `dismountRidingEntity()`，**没有** `stopRiding()`。
- Box UV 展开公式在 `client/GeoCompat.java` 与 `tools/convert_boxuv_to_perface.py`
  是**同构两份**，必须同时改；改完跑 `tools/verify_render_v102.py`（28 项）。
- 手持物挂点按模型类型分两套：GECKO 用 `RightHandLocator` + 无 `180°Y`，
  BEDROCK 用手臂骨骼 + `180°Y`。别再合并成一套，那是 v98 起错位反复出现的原因。
- **BEDROCK 挂点别照搬上游 `-0.525` / vanilla `-0.625` 大偏移**：本工程 `handPose` 算的是
  渲染空间绝对挂点，与上游「推进到手臂骨骼局部系」坐标系不同，照搬会让剑飘到头顶（v103 已真机证伪）。
  改前先跑 `tools/verify_render_v102_baseline.py`；真要改善应做渲染架构重构，见 `CHANGELOG.md` 对应章节。

---

## 上传到 GitHub / 发给别人

这个仓库根目录就是 `tlm-maid/` 的内容，可以直接当 Git 仓库用（`.gitignore` 已排除 `build/`、`.gradle/`、`run/`）。

```bash
cd tlm-maid
git init -b main
git add -A
git commit -m "TLM 26.1.2 -> 1.12.2/Outlands port"

# 先在 GitHub 建一个空仓库（不要勾选 README / .gitignore / LICENSE），然后：
git remote add origin https://github.com/<你的用户名>/<仓库名>.git
git push -u origin main
```

注意：

- `libs/SauriaLib-3.2.0-outlands-test.jar`（3.5 MB）**必须提交**，否则别人 clone 下来编译不过
  （`build.gradle` 用 `compileOnly files('libs/...')` 引用）。
- 仓库体积约 **20 MB**（主要是 `assets/` 的 ogg 与 png，已压缩、git 也无法再压缩）。
  若超过 GitHub 单仓库建议体积，可用 Git LFS 托管 `libs/` 与 `assets/sounds/`。
- **公开前先看 `LICENSE.md`**：代码 MIT、资源 CC BY-NC-SA 4.0；资源条款含「非商业」，商业用途需另行授权。
- 想只发源码不建仓库：直接打包整个 `tlm-maid/` 目录发 zip，对方 `gradle clean build --offline` 即可。

---

## 许可证与致谢

- 上游：[Touhou Little Maid](https://github.com/tartaricacid/TouhouLittleMaid) by **tartaricacid** 及贡献者。
- 前置：[GeckoLib](https://github.com/bernie-g/geckolib)（MIT）及其 1.12.2 分叉 SauriaLib。
- 运行平台：[Outlands Loader](https://github.com/OutlandsMC) / Cleanroom 系、Unimined。
- 第三方依赖许可证文本见 [`licenses/`](licenses/)（chess / xqwlight 为 GPL-2.0，geckolib / mclib / mocha 为 MIT，
  vorbis-java-core 为 Apache-2.0）。
- 代码 MIT、资源 CC BY-NC-SA 4.0，全文见 [`LICENSE.md`](LICENSE.md)。资源条款含「非商业 + 相同方式共享」，商业用途需另行取得授权。
