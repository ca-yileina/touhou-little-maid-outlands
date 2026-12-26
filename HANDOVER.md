# Touhou Little Maid · Minecraft 1.12.2 / Outlands 移植 · 开发者交接文档

| 项 | 值 |
|---|---|
| 版本 | `2.0.0-outlands` |
| 当前交付 | **r46（2026-12-26）**，主 jar `6a065b3c73cd410af9392f0a4101cedfe63824541999b1432bc6a84a2c186dea` |
| 当前验证 | JUnit **251/251**（43 类）；verify_all **189 PASS / 7 环境 FAIL（缺 PIL/numpy）/ 2 SKIP**；r46 离线验证未跑真机，r45 真机基线 FLAT 自检 **86/86** + `[TLM/model-check] PASS` |
| 内部构建 | build 265 及更早为历史基线；r10–r38 变更见 `CHANGELOG.md` 与 `AI-HANDOFF.md` |
| 目标端 | Minecraft 1.12.2 + Outlands（Forge/Cleanroom 分支，Foundation 启动层 + LWJGL3） |
| 上游基准 | Touhou Little Maid **26.1.2**（NeoForge / 1.21 风格 API） |
| 构建 | JDK 25 toolchain + Gradle 9.8.2（Wrapper），联网/离线均可构建 |
| 运行端 | JVM ≥ 25 |
| 硬前置 | `SauriaLib-3.2.0-outlands-test.jar`（GeckoLib 3 的 1.12.2 分叉，见 `libs/`） |

本项目是**把 26.1.2 回移植到 1.12.2**，不是在上游 1.12.2 老版本上改。
判断实现对错的唯一标准是上游 26.1.2 源码；上游代码请自行拉取（GitHub 仓库或 sources jar 反编译），
本仓库不附带上游源码。仓库地址：https://github.com/ca-yileina/touhou-little-maid-outlands 。

阅读顺序：本文件 → `CHANGELOG.md`（改了什么）→ `SOURCE-GUIDE.md`（架构细节）→ `交接文档.md`（构建、代码地图与验证约定）。

> 本文下方 build 102/103 等章节主体写于早期 build，记录的设计约束与已证伪路径仍有效；当前版本号与验证数字以本表、`AI-HANDOFF.md` 与 `CHANGELOG.md` 为准。

> **build 103（历史基线 · 排查 · 勿重蹈）要点**：本轮做大规模 bug 排查 + 真机取证。
> 曾试图把上游 26.1.2 `LayerMaidHeldItem` 的大偏移（`-0.525` / pivot 挂点）照搬进
> BEDROCK 分支修旧模型武器挂点，经 5 轮真机扫描 + 1.12.2 vanilla `LayerHeldItem`
> 字节码反编译**被证伪（属回归），已全部撤销**，`LayerMaidEquipment.java` /
> `MaidV94Probe.java` 保持 build 102 基线。根因：本工程 `handPose` 算的是**渲染空间
> 绝对挂点**，与上游 / vanilla「推进到手臂骨骼局部坐标系」不同，大偏移不可逐字照搬。
> 真要改善请做架构重构（改为局部坐标系），不要再调偏移数值（详见 `CHANGELOG.md` 对应章节），改前先跑
> `python3 tools/verify_render_v102_baseline.py`（17 项，固化 vanilla 权威链）。

> **build 102（历史基线 · 渲染层）要点**：手持物挂点按 `Def.kind` 分两套 —— GECKO 用
> `RightHandLocator` / `LeftHandLocator` + 上游 `GeckoLayerMaidHeld` 的变换
> （无 180°Y）；BEDROCK 用手臂骨骼 / positioning bone。皮肤错位的根因是
> Box UV 展开丢了 `cube.mirror`，涉及 128 个模型、829 个立方体。
> 详见 `CHANGELOG.md`。改渲染层前请先跑
> `python3 tools/verify_render_v102.py`（28 项，含上游 UV_ORDER 三方比对）。

---

## 1. 构建与运行

```bash
export JAVA_HOME=/path/to/jdk-25        # Unimined 1.4.47 要求 toolchain ≥ 25

./gradlew --version                     # 首次联网，下载 Gradle 9.8.2（约 130 MB）
./gradlew clean build --offline         # 产物：build/libs/touhou_little_maid-2.0.0-outlands.jar
```

运行：把 `build/libs/touhou_little_maid-2.0.0-outlands.jar` 与 `libs/SauriaLib-3.2.0-outlands-test.jar`
一起放进 `mods/`。缺 SauriaLib 时主模组不会加载。

**构建失败的三种常见原因**

| 现象 | 原因 | 处理 |
|---|---|---|
| `Dependency requires at least JVM runtime version 25` | 默认 `java` 是 17/20/21 | 显式设 `JAVA_HOME` |
| 依赖解析失败 | 首次构建断网 | 去掉 `--offline` 联网拉一次依赖 |
| `cannot find symbol` 全是 1.12.2 侧类 | 未用 `--offline` 时 Unimined 映射未生成 | 清理 `build/` 重试 |

---

## 2. 移植映射：上游 → 本仓库

上游是 NeoForge 1.21 风格，1.12.2 没有对应基础设施，因此按「语义对齐」而非「结构照搬」实现。

| 上游（26.1.2） | 本仓库（1.12.2） | 说明 |
|---|---|---|
| `Brain` / `MemoryModuleType` / `Sensor` | `entity/ai/MaidPerception` + `MaidGoalScheduler` + `MaidBrainAi` | 单 `EntityAIBase` 入口，内部四层 |
| `Activity` / `Schedule` | `ai/MaidActivity` + `playbook/MaidSchedule26` | 24000 tick 三态时间轴 |
| `brain/task/*`（60+） | `entity/ai/MaidGoals`（16 个 Goal）+ `entity/task/*`（13 个执行器） | 行为与任务分开 |
| `PoiManager` | AABB 扫描 + 视线判定 | 无 POI 可达性 |
| `SimpleBedrockModel` | `client/BedrockAnimation` + SauriaLib | 姿态由脚本列表驱动 |
| `IMaidEdibleBlock` 标签体系 | 原版蛋糕方块判定 | 覆盖范围有限 |
| `EntityMaid.isWithinHome` | `MaidPerception.withinHome` | 单一真源，四处共用 |

**为什么 AI 只有一个 `EntityAIBase`**：1.12.2 的 `EntityAITasks` 按 `mutexBits` 抢锁，
多个 AI 同时改导航会互相打断；上游 Brain 本身也是「一个 brain 内多行为、按 priority 仲裁」，
单入口才是对等结构。仲裁器的优先级语义在 `MaidGoalScheduler` 里实现。

---

## 3. 渲染与动画

### 3.1 模型双轨

| 类型 | 判定 | 渲染路径 |
|---|---|---|
| `GECKO` | `maid_models.json` 中 `kind = GECKO` | 原生 GeckoLib geo + animation json（27 套） |
| `BEDROCK` / `SIMPLE_BEDROCK` | `kind = BEDROCK` | SauriaLib 加载 geo，姿态由 `client/BedrockAnimation` 按该模型的 `animations` 脚本列表驱动 |

内置 **234** 个模型索引（`assets/touhou_little_maid/maid_models.json`），其中 207 个 BEDROCK 模型
各自带脚本列表（37 个显式、170 个继承上游 `MaidModelInfo` 的 15 条默认），共引用上游 81 个内置动画脚本。
`client/BedrockPose.java` 是早期的程序化姿态实现，**已不在主渲染链上**，仅供离线探针使用。

### 3.2 核心文件

| 文件 | 职责 |
|---|---|
| `client/GeoCompat.java` | geo JSON 归一化：`legacyToModern` → `adaptVersion` → `stripUnsupported` → `expandBoxUv` → `fillMissingFaces` |
| `client/MaidGeoModel.java` | geo 加载 + **骨骼注册**（见 3.3） |
| `client/BedrockAnimation.java` | 上游 Bedrock 动画脚本求值，逐条写 `GeoBone` |
| `client/GeoRenderMaid.java` | 实体渲染器，异常时回退到 `RenderMaid` |
| `client/LayerMaidEquipment.java` | 手持物 + 装备层，挂点按骨骼实时计算 |
| `client/MaidModelCatalog.java` | 模型运行时注册表 |
| `client/SkinTextureBinder.java` | 皮肤包 PNG → `DynamicTexture` → `ResourceLocation` |

### 3.3 动画不播放的根因（改动前必读）

SauriaLib 的 `AnimatedGeoModel#getModel(ResourceLocation)` 在模型变化时会
`clearModelRendererList()` 并遍历 `topLevelBones` 调 `registerBone()`；
`setLivingAnimations()` 只有在 `modelRendererList` 非空时才 `tickAnimation()`。

`MaidGeoModel` 若覆写了 `getModel()` 而不调用 `super.getModel()`，骨骼永远不会注册，
`modelRendererList` 恒为空，**所有动画控制器静默失效**——表现就是「女仆完全没动画」，
且没有任何报错。修复方式：在 `registerBones()` 中复现上述注册逻辑
（`clearModelRendererList` → 递归 `registerBone` → 缓存 `currentModel`）。

### 3.4 Box UV 展开

上游 `BedrockCubeBox` 的展开公式（面序 `down, up, north, south, west, east`）：

```
uvs[0]=u          uvs[1]=u+dz       uvs[2]=u+dz+dx       uvs[3]=u+dz+dx+dx
uvs[4]=u+dz+dx+dz uvs[5]=u+dz+dx+dz+dx
uvs[6]=v          uvs[7]=v+dz       uvs[8]=v+dz+dy
```

`UV_ORDER_NO_MIRROR = {{1,2,6,7},{2,3,7,6},{1,2,7,8},{4,5,7,8},{0,1,7,8},{2,4,7,8}}`。
SauriaLib 原实现 west/east 起点互换、south 少一个 `depth`，已在 `expandBoxUv` 修正。

### 3.5 cube 级变换

Bedrock 允许 cube 上写 `pivot / rotation / inflate`，**不要剥离**：早期实现会删掉它们，
导致发丝、裙摆直挺挺戳出体外。现由 `face_quad` / SauriaLib 正常应用。

### 3.6 手持物挂点

写死常量（如 `HAND_X=3.525`）只对某一身材有效，换模型就穿模。当前实现：

1. 按候选表找手臂骨骼（`armRight` / `RightArm` / `RightForeArm` …）；
2. 取该骨骼所有 cube 顶点里 **y 最小的一圈**，x/z 取平均得到手心，再 +0.8px 收进掌心；
3. 用 `MatrixStack` 复现骨骼链（`translate → moveToPivot → rotate → scale → moveBackFromPivot`）；
4. 应用上游 `LayerMaidHeldItem` 的 `Rx(-90) · Ry(180) · T(±1/16, 0.125, -0.0625)`。

上游那个 `-0.525` 的 z 偏移是给「从肩膀 pivot 起算」补的距离；此处点已在手心，再补半格会把剑压进大腿。
`HELD_SCALE` 必须为 `1.0`（物品画在模型空间，实体缩放已作用于整体）。

---

## 4. AI 设计

四层：感知（`MaidPerception`）→ 活动（`MaidBrainEngine`）→ 仲裁（`MaidGoalScheduler`）→ 行为（`MaidGoals`）。
正交反射（入水上浮、缺氧上浮、开门计时）放在 `MaidBrainAi.updateTask()`，不参与优先级仲裁。

### 4.1 活动与日程

上游 `maid_schedule.json`（`period_ticks = 24000`）：

| 日程 | 关键帧 |
|---|---|
| `ALL` | 全天 `work` |
| `DAY` | `0 → work`，`12000 → idle`，`16000 → rest` |
| `NIGHT` | `0 → rest`，`8000 → idle`，`12000 → work` |

真机取 `World#getWorldTime()`（0..24000 循环，支持 `/time set`），落在 `MaidSchedule26.phaseAt()`。
`PANIC` 优先级高于所有活动；骑乘 / 坐姿映射为 `RIDE_*` 变体。

### 4.2 16 个 Goal 与优先级

| 优先级 | Goal | 上游对应 |
|---|---|---|
| 0 | `HazardGoal` | 踩火 / 岩浆 / 仙人掌自救 |
| 1 | `PanicGoal` | `MaidPanicTask` + `MaidRunAwayTask` |
| 3 | `FollowGoal` | `MaidFollowOwnerTask` |
| 5 | `CombatGoal` | `MaidMeleeAttack` / `MaidAttackStrafingTask` |
| 5 | `HealGoal` | `MaidHealSelfTask` |
| 5 | `RestGoal`（REST） / `JoyGoal`（IDLE 娱乐） | `MaidBedTask` / `MaidJoyTask` |
| 6 | `HomeGoal` | `MaidHomeTask` |
| 7 | `WorkGoal` | 各 `MaidWorkTask` |
| 9 | `SnowballGoal` | `MaidStartSnowballAttacking` / `MaidSnowballTargetTask` |
| 10 | `PickupGoal` | `MaidPickupEntitiesTask` |
| 12 | `BegGoal` | `MaidBegTask` |
| 13 | `StealEdibleGoal` | `MaidStealEdibleMoveBlockTask` |
| 15 | `JoyGoal` | `MaidJoyTask` / `MaidFindSitTask` |
| 19 | `HomeMealGoal` | `MaidFindHomeMealTask` + `MaidHomeMealTask` |
| 20 | `WanderGoal` | `LookAndRandomWalk` |
| 21 | `LookGoal` | `MaidLookAtOwnerTask` |

> 历史注释：早期文档写「IDLE 娱乐没有独立 Goal，扩展 `RestGoal` 覆盖两档」；后续版本已拆出独立的 `JoyGoal`（priority 15）。当前 `verify_ai_logic.py` 按 16 个 Goal 固定契约，仍要求所有 Goal 的 `canUse()` 纯读、冷却使用绝对时间戳。
> v119 新增 `HomeMealGoal`（在家餐）对齐 26.1 餐食系统：已驯服女仆在家范围且饥饿（<12）时，
> 扫描含食物的野餐篮 / 零食柜（`TileEntityMaidStorage`），走过去取一份 `ItemFood` 吃掉，
> 恢复饥饿 + 少量回血 + 触发 `HomeMeal` 好感（+1 / 冷却 60s）。这是上游
> `MaidFindHomeMealTask` + `MaidHomeMealTask` + `DefaultMaidHomeMeal` 的等价落地：
> 把"坐上多方块野餐垫"简化为"走到储物餐点"。相关好感事件 `HomeMeal` / `OnHomeMeal`
> 定义在 `JoyType`，`EntityMaid.canApplyJoy()` 对齐上游 `FavorabilityManager.canAdd()`。

### 4.3 修改约定（违反会引入难查的抖动）

| 约定 | 原因 |
|---|---|
| `canUse()` 必须**纯读**：不扣冷却、不赋 `this.target` | 仲裁器每 tick 至少调用一次，写副作用会重复消耗 |
| 冷却用 `ticksExisted` 的**绝对时间戳**，不写 `--cooldown` | 目标未被遍历时递减不发生，导致冷却永不结束 |
| 骑乘 / 坐姿统一在 `MaidBrainAi` 里 `scheduler.suspend()` | 各 Goal 自行判断会互相打架，且容易漏清路径 |
| `enablePanic` 只有 `MaidCombatLogic.panicAllowed()` 一个入口 | 多处重写会出现「配置关了还在逃」 |
| 1.12.2 下坐骑是 `dismountRidingEntity()`，没有 `stopRiding()` | 后者是 1.9+ 的 API 名，编译期直接报错 |
| 渲染层异常必须吞掉并回退 | 异常冒泡到 `runGameLoop` 会直接崩客户端 |

---

## 5. 离线验证（不启动游戏）

在仓库根目录执行：

```bash
python3 tools/verify_ai_logic.py      # AI 契约 + 行为仿真
python3 tools/verify_navigation.py    # 寻路契约与仿真
python3 tools/verify_animation.py     # 模型动画脚本覆盖率
python3 tools/verify_r39_fixes.py     # r39 战斗门控与空手契约回归
python3 tools/verify_all.py           # 全量门禁（自动发现）
```

这些脚本把「16 个 Goal」「`canUse` 纯读」「冷却绝对时间戳」「恐慌门控顺序」「r39 空手/近战退路」等设计约束
固化成了可执行断言。**改 AI、战斗或寻路后先跑它们**，比开游戏快两个数量级。

渲染侧还有离线预览工具（几秒出图，用于查 UV 错位 / 部件悬空 / 挂点偏移）：

```bash
python3 tools/render_geo_preview.py <geo.json> <tex.png> out.png --scale 26 --yaw 15
python3 tools/check_held_item.py    <geo.json> <tex.png> out.png --scale 20
```

`render_geo_preview.py` 里已踩平的坑（不要改回去）：

- 欧拉顺序是 SauriaLib 的 `M = Rz·Ry·Rx`；
- JSON 空间等价角度是 `(rx, -ry, -rz)`（SauriaLib 在 x 镜像空间里算）；
- z-buffer 初始 `1e9`，`z >= buf` 跳过（越小越靠前）；
- 父骨骼旋转必须传给子骨骼。

---

## 6. 已知缺口

按影响排序，逐条都确认过是「未实现」而非「实现有误」：

1. **AI 非 1:1 复刻**：`Brain` / `MemoryModuleType` / `Sensor` 在 1.12.2 无对应设施，语义对齐、结构不同。
   上游新增行为需要人工映射到 `MaidGoals`，不能直接搬类。
2. **缺氧只做了强制上浮**：上游还有水肺药水判定与 `MaidPathFindingBFS` 找空气方块。
3. **娱乐方块种类有限**：仅已注册的棋类 / 坐垫；上游的野餐垫与餐食系统未移植。
4. **可偷吃方块只有原版蛋糕**：`IMaidEdibleBlock` 标签体系未移植。
5. **无 POI 可达性检查**：目标筛选退化为 AABB + 视线，可能选中「看得见但走不到」的点。
6. **GUI 为近似实现**：1.12.2 `GuiContainer` 的槽位 API 与 1.21 差异大，布局参考上游但非像素级一致；
   `drawSlot` 在 1.12.2 是 private，槽位提示改为背景层绘制。
7. **未做全量真机回归**：构建、JUnit 与离线校验全绿，r35–r39 已在真实客户端跑过 AI 自检，但人工走位、视觉观感、多人联机与大范围地形仍需实机确认（见第 7 节）。

---

## 7. 验收清单

**AI / 行为**

1. `/time set 13000`（DAY 日程进 IDLE）→ 女仆自己走到家园范围内最近的空闲棋盘/坐垫坐下；无座位则正常漫游。
2. 苦力怕 10 格外 → 不逃；7 格内且可见 → 立刻 PANIC 并拉开距离。
3. 苦力怕关在墙后 5 格 → 不恐慌（无视线）。
4. 坐在坐垫上被威胁靠近 → 站起并逃跑，不是原地抖动。
5. 威胁消失后 → 不再反复进入 PANIC。
6. 弓 + 攻击任务 → 进射程后左右横移射击；主人远离时先跟回来。
7. 主人持蛋糕站 6 格内 → 乞食；隔墙 / 收起蛋糕 → 姿态立刻收起。
8. 掉落物放在墙后或家园外 → 女仆不再跑过去捡。
9. 近战好感升档后触及距离变远；隔墙放怪不再「打空气」。

**渲染 / 动画**

10. 待机、行走、挥手、坐下、睡觉、游泳、上船 —— 各姿态骨骼均有动作。
11. 切换不同模型（含 BEDROCK 旧模型）→ 动作不错位、不僵死。

---

## 8. 上游源码对照

按需查阅（路径相对上游仓库，类名与文件名一致）：

| 主题 | 上游路径 |
|---|---|
| Brain 装配 | `entity/ai/brain/MaidBrain.java` |
| 日程 | `entity/ai/brain/schedule/MaidSchedule.java`、`data/touhou_little_maid/timeline/maid_schedule.json` |
| 行为任务 | `entity/ai/brain/task/Maid*Task.java`（60+） |
| 传感器 | `entity/ai/brain/sensor/Maid*Sensor.java` |
| 移动控制 | `entity/ai/control/MaidMoveControl.java` |
| 战斗 | `entity/passive/MaidCombatManager.java`、`brain/task/MaidMeleeAttack.java`、`MaidAttackStrafingTask.java` |
| 攀爬 / 呼吸 | `entity/passive/MaidClimbManager.java`、`brain/task/MaidBreathAirTask.java` |
| Bedrock 模型 | `client/model/bedrock/EntityMaidModel.java`、`SimpleBedrockEntityModel.java` |
| 手持物层 | `client/renderer/entity/layer/LayerMaidHeldItem.java` |

---

## 9. 许可

本项目采用 **MIT** 许可（见 `LICENSE.md`）。
第三方依赖许可证原文见 `licenses/`，其中 `chess` / `xqwlight` 为 **GPL-2.0**，涉及棋盘任务，分发前需评估。
第三方素材（东方 Project 模型/贴图/语音、Minecraft 15 周年皮肤等）版权归各自原作者，不在 MIT 许可覆盖范围内。
