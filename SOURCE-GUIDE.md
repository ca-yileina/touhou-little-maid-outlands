# Touhou Little Maid · 1.12.2 / Outlands 架构与开发说明

导出时间：2026-12-22（初版 2026-11-09；主体架构与设计约束沿用，版本细节以 `CHANGELOG.md` / `AI-HANDOFF.md` 为准）
当前基线：**r68（2027-01-02，tag `v2.0.0-outlands-r68`）**，仓库 `https://github.com/ca-yileina/touhou-little-maid-outlands`。

本仓库为 r68 回移植工程（以 r61 为主线完整保留 r53–r61 功能，并移除手办/雕像/凿子）；上游 26.1.2 参考源码不随仓库分发（归档工作区中保留有 `参考-上游26.1.2/`）。版本时间线与测试数字以 `CHANGELOG.md`、`AI-HANDOFF.md` 为准。

---

## 一、规模

| 项 | 数量 |
|---|---|
| Java 源文件 | 447 个 / 约 88,000 行（r68 移除 14 个手办/雕像/凿子类后） |
| 资源文件（模型、贴图、音效、lang） | 1716 个 |
| 资源体积 | 45 MB（其中 `assets/geckolib` 约 37 MB，是女仆模型本体，不可删） |
| 工具脚本（Python，`tools/`） | 282 个（含 200+ 离线校验/生成/预览脚本） |
| 真机截图 | 随各版本安装包的 `验证/` 目录保存 |

## 二、目录结构

```
touhou-little-maid-outlands/
├── src/main/java/com/github/tartaricacid/touhoulittlemaid/
│   ├── entity/            EntityMaid 主体、MaidSleeping、EntitySit、EntityTombstone 等
│   │   └── ai/            AI 层与导航（见第四节）
│   ├── playbook/          26.1 数据表移植：任务、日程、配置、注册名
│   ├── registry/          物品 / 方块 / 实体 / 音效注册
│   ├── block/ item/       方块与物品（含女仆床、棋盘、祭坛、神龛、家具等）
│   ├── client/            模型、GUI、渲染（含 AutoShot 自动截图/自检驱动）
│   ├── network/           1.12.2 SimpleImpl 包
│   ├── runtime/           MaidAiSelfTest（真机验收驱动）
│   └── util/              通用工具
├── src/main/resources/
│   ├── assets/geckolib/   模型与动画（约 37 MB）
│   ├── assets/touhou_little_maid/  贴图、音效、lang、方块状态
│   └── touhou_little_maid_at.cfg   访问转换器
├── libs/SauriaLib-3.2.0-outlands-test.jar   编译期依赖（GeckoLib 分支）
├── tools/                 资源生成、语言转换、上游对照审计与离线校验脚本
├── build.gradle           构建脚本（Unimined 1.4.47）
├── gradle.properties      版本号、开关（shadow / sources jar / AT 等）
├── gradlew                Gradle 9.8.2 Wrapper
└── .github/workflows/     GitHub Actions 自动构建
```

## 三、构建

环境：**JDK 25** + **Gradle 9.8.2** + Unimined 1.4.47。

```bash
# 产物：build/libs/touhou_little_maid-2.0.0-outlands.jar
JAVA_HOME=/path/to/jdk25 ./gradlew jar --offline

# 开发客户端（需要真实图形环境）
JAVA_HOME=/path/to/jdk25 ./gradlew runClient
```

> **无头环境跑不起来**（build176 实测，别再试）：Outlands 的 `lwjglx` 走 SDL 建窗口 + EGL
> 建上下文，Xvfb + Mesa 软件渲染下依次报 `EGL_BAD_MATCH`（默认）、`GLXBadFBConfig`
> （`SDL_VIDEO_X11_FORCE_EGL=0`）、`EGL_BAD_MATCH`（`LIBGL_ALWAYS_INDIRECT=1` + `+iglx`）。
> 想看渲染效果用 `tools/render_geo_preview.py` 离线光栅化，几秒出图。

注意两点：

1. **必须 `--offline` 或预先联网构建一次**。Unimined 要把 Outlands 的 Minecraft jar 反编译并 remap，依赖都落在 `~/.gradle/caches/unimined`，换机器要重新拉。
2. `gradle.properties` 里有几个开关：`enable_shadow`、`generate_sources_jar`、`use_access_transformer`、`is_coremod`。默认配置就是产出可安装 jar 的那一套，别乱改。

## 四、AI 层架构（本轮重写的核心）

上游 26.1 的 Brain 是「Behavior + Activity + Memory」三件套。1.12.2 没有这套设施，直接照搬会得到一堆**没人读的 Memory**——之前的版本就是这样：`MaidSensors` / `MaidMemory` 写得很完整，但没有任何 Goal 去消费，等于假大脑。这次全部删掉，改成能真正驱动行为的四层：

| 类 | 职责 |
|---|---|
| `MaidPerception` | 感知层。每 5 tick 刷新一次缓存：最近威胁、主人位置、血量比例、脚下方块。威胁半径 8 格，对齐上游 `MaidHostilesSensor` |
| `MaidGoalScheduler` | 仲裁层。**抢占式**：高优先级 Goal 一旦 `canUse` 就打断低优先级，并调用被抢者的 `stop()` |
| `MaidGoal` + `MaidGoals` | 行为层。16 个 Goal，各自 `canUse / start / tick / canContinue / stop`（v70 补乞食/偷吃；v71 把「入水上浮」移出仲裁表，改为 `MaidBrainAi` 里的正交反射；v119 补在家餐 `HomeMealGoal`，对齐 26.1 `MaidFindHomeMealTask` / `MaidHomeMealTask`） |
| `MaidCombatLogic` / `MaidMovement` / `MaidDoors` / `MaidSleeping` | 能力层。选目标、后退与直走、开门、上床 |

> **build264 战斗参数**：远程射程/走位基准/弓蓄力/弹幕倍率集中在 `playbook/CombatRange26`（纯逻辑可 JUnit）；`AttackTaskExecutor` 用 `EntityMoveHelper.strafe` 做连续侧移、弓先拉弓 20 tick 再射；`MaidCombatLogic.isFriendlyFire` + `event/MaidCombatEvents` 拦截女仆友伤；`equipFromBackpack` 先找背包目标再收起主手。
>
> **v71 逻辑自检修复**（针对自研调度器本身，不是补功能）：仲裁器每 tick 缓存 `canUse` 结果，消除同一 tick 二次 `acquire()` 造成的重复扣减；所有 Goal 冷却改为基于 `ticksExisted` 的绝对时间戳，不再依赖「仲裁是否遍历到它」；`WanderGoal` 改为 `start()` 选点、`tick()` 走完既有路径（旧版每 tick 重选随机落点，女仆原地打转）；骑乘短路改走 `scheduler.suspend()` 收尾；`enablePanic` 三处判定统一到 `MaidCombatLogic.panicAllowed()`。详见 `CHANGELOG.md` 对应 build 章节。

### 优先级表

| 优先级 | Goal | 说明 |
|---|---|---|
| 0 | Hazard | 踩火岩浆仙人掌、着火 → 挪到安全点。（入水上浮已移到 `MaidBrainAi` 正交层，不再参与仲裁） |
| 1 | Panic | 低血/受威胁逃跑。进入后有 120 tick 持续 + 12 格滞回，避免"退开→被带回来→再退"的抽动 |
| 3 | Follow | 跟随主人。`busyFighting()` 时让位，否则会和 Combat 每 tick 互抢 |
| 4 | Heal | 掉血时吃背包食物回血 |
| 5 | Combat / Rest | 战斗（目标选择：刚打我的 → 打主人的 → 主人正在打的 → 附近敌对）；休息（夜晚找床，床优先于娱乐方块） |
| 6 | Home | 家模式回岗位 |
| 7 | Work | 执行任务（13 个执行器：农活/攻击/剪毛/挤奶/钓鱼等） |
| 10 | Pickup | 拾取掉落物 |
| 12 | **Beg**（v70） | 主人手持蛋糕类 → 6 格内凑到 2 格、看向主人、切乞食姿态。对齐 `MaidBegTask` |
| 13 | **StealEdible**（v70） | 6 格内有蛋糕方块 → 走过去咬一口（`BITES+1`）、回饥饿/经验。对齐 `MaidStealEdible*` |
| 14 | **Snowball**（build263） | 空闲任务在雪层+寒冷群系时向主人/同主人女仆丢雪球（50~99tick 冷却，1/32 停止）。对齐 `MaidStartSnowballAttacking` / `MaidSnowballTargetTask` |
| 20 | Wander | 空闲漫游 |
| 21 | Look | 看向附近玩家 |

> 上游按 Activity 分组（CORE 常驻 / IDLE / WORK / REST / PANIC / RIDE_*），
> 本工程是**扁平**优先级表。v70 的乞食/偷吃不绑定 IDLE 活动——默认
> `ALL` 日程恒为 WORK，加活动门控会让它们在默认配置下永不触发。
> 放在「拾取之后、漫游之前」既保留上游相对先后，又不抢占跟随/战斗/干活。

### 两个容易踩的坑（已修，改代码时注意）

- **FOLLOW 与 COMBAT 每 tick 互抢**：同优先级时调度器按注册顺序反复抢占，表现出来是"站在原地抽搐、打不出伤害"。现在 Follow 在 `busyFighting()` 时主动让位。
- **`entityInit()` 时 `navigator` 还是 null**：开门配置在那时写进去会静默失效，表现为"配置明明开了却从不开门"。现在走 `ensureDoorConfigApplied()` 延迟到实体真正进世界后补。

## 五、真机验收（历史基线）

> 当前（r68）真机自检代码已扩至 **107 题（0–106）**：r58 曾达 102 题，r59 扩至 108 题，r60 扩至 109 题，r61 扩至 110 题，r68 移除 99–101 手办/雕像/凿子三题后前移为 107 题。r59–r68 均未跑真机全量自检；最近真机全量基线是 r58 FLAT/DEFAULT **102/102**（含已移除的手办/雕像/凿子与第 4 页签内容，不代表 r68 真机通过）。用法见 `tools/README.md` 与 `AI-HANDOFF.md` §0/§3。

`runtime/MaidAiSelfTest.java`，环境变量 `TLM_AI_SELFTEST=1` 触发，在服务端线程按 tick 驱动真实女仆、真实寻路、真实 Brain，跑完自动关服。

以下为最早期的 10 项用例历史记录，**连续 6 轮 10/10**：

```
combat_priority  melee_damage  creeper_panic  hurt_reflex  follow_teleport
follow_preempts_work  idle_wander  heal_self  sleep_in_bed  open_door
```

用例的设计原则：**不允许"假过"**。例如开门用例必须同时满足「门被打开过」「人真的站到了墙另一侧」「这一段没有发生传送（传送能穿墙）」，三条缺一不算过。

> 普通游戏**不要**开这个自检：它会搭场地、清生物、传走玩家。它只是开发验收工具。

## 六、还没做的

1. **上游 41 条 Brain 行为覆盖约 29 条**（v70 补乞食 `MaidBegTask`、偷吃 `MaidStealEdibleMoveBlockTask` / `MaidStealEdibleUseTask` 各 1 条）。仍缺：工作餐 `MaidWorkMealTask`、`MaidFindHomeMealTask` / `MaidHomeMealTask` 的完整上游等价（依赖 26.1 野餐垫 POI 与 `MaidMealManager`；本地 r58 起已用 `HomeMealGoal` + `MaidPicnicSeating` 支持 5×5 野餐垫/零食柜入座进食，r68 保留，但不等价于完整上游餐食系统）、`MaidRideBegTask`（骑乘时调度器短路）、`MaidClearSleepTask` 等。CORE+PANIC 常驻 16 条已 100% 有执行目标。
2. **寻路（v73 已补齐跨水 / 跳 1 格 / 危险绕行；r57 补深水三维寻路）**：换成 `entity/ai/navigation/MaidPathNavigate` + `MaidWalkNodeProcessor`（对齐 26.1 `MaidPathNavigation` / `MaidNodeEvaluator`），`EntityMaid` 把 `WATER` 代价从 8.0F 降到 0、`stepHeight` 提到 1.0F、开 `canSwim`；`MaidMovement.moveTo` 统一「寻路失败→直走」兜底。**仍未完整移植**的是 26.1 完整 `LandPathNodeMaker`（梯子攀爬节点、home 活动范围约束、碰撞高度检查、水下专用导航）与 `MaidSwimManager` 的上游游泳姿态语义。本地的 `MaidWater` 负责常规游泳/蹬水，`MaidBrainAi` 负责呼吸保护和求生调度；r57 增加 `MaidWaterNav` 三维六向有界 A* 跟随/近战追击、100/140 换气滞回与缺氧喝普通水肺药水。r55 把有顶水道的换气搜索改为 `MaidBreathAir` 的六向水格 BFS，不再借用陆地节点；换气独占移动，可按节点横移/升降、遇阻退避重搜。
3. **棋盘贴图**按你的要求搁置，未改。
4. 多人环境下主人归属、跨维度传送未系统验证。

## 七、验收与审计工具

- `tools/audit_upstream_parity.py` —— 对着上游 26.1 源码统计行为 / 方块 / 界面覆盖率，输出 `parity.json`
- `tools/run-client-xvfb.sh` —— 无头客户端启动（Xvfb + Mesa llvmpipe，低画质小窗）
- `tools/gen_brain_wiring.py` / `gen_task_brain_injection.py` —— 从上游数据表生成 Brain 接线
- `tools/audit_code_quality.py` ——（v72）只读代码质量体检：未使用 import、零引用成员、空 catch、大文件/长方法、死类候选、硬编码路径、跨文件重复块
- `tools/prune_dead_code.py` ——（v72）带断言、幂等的死代码清理；范围严格限定，不静默失败
- `tools/verify_prune_equivalence.py` ——（v72）用 javap 反汇编对比删除前后 class，证明可执行逻辑未变
- `tools/verify_navigation.py` ——（v73）寻路回归：13 项源码契约 + 14 项行为仿真；常量从 Java 源码解析后喂给简化 A*，对比修复前/后的跨水 / 跳 1 格 / 危险绕行

## 八、v72 代码质量与清理

- 体检结论：**不是"屎山"**。35 个领域层/数据表类里 34 个被运行时真实消费，无「写了没人读的假层」；`System.out/err`、`printStackTrace`、`@Deprecated`、未使用 import、零引用成员均为 0；16 处空 catch 全是带注释的合理降级。
- 本轮删除 17 处确凿死代码：15 行纯冗余 import + `TileEntityMaidAltar.TAG_ORIGIN` + `AutoShot.scrollCreative()`。**不删**：4 个「0 引用」疑似死类（实为反射/测试引用）、5 个 Javadoc `{@link}` 依赖的 import、16 个合理降级空 catch、大文件/长方法/重复块/硬编码路径脚本（属重构与可移植性欠账）。
- 验证：`gradle clean build --offline` BUILD SUCCESSFUL 零 error；301 个 class 的 javap 反汇编逐一对比，除删掉的 `scrollCreative` 外 100% 一致；`verify-core.sh` 629/0、`verify_ai_logic.py` 34/0、v31/32/33、模型冒烟、服务端启动冒烟全通过。
- 仍存在的**可维护性欠账**（v72 当时的结论，不是无用代码，未动）：7 个 >500 行大文件（`EntityMaid` 1559 行最重）、6 个 >80 行方法、14 组跨文件重复块、18 个脚本硬编码 `/workspace/tlm-maid` 旧路径（build141 起校验脚本已统一走 `__file__` / `paths.py`，仅少数迁移类脚本仍保留开发期路径）。主推启动脚本 `run-client-xvfb.sh` / `run-server-headless.sh` 用 `BASH_SOURCE` 自适应，换机器可跑。
- 详见 `CHANGELOG.md` 对应 build 章节。

## 九、v73 寻路逻辑

- **成因（三条实锤，均由 javap 反汇编 1.12.2 MC jar 确认）**：
  1. `PathNodeType.WATER` 默认代价 `8.0F`/格，A* 宁可绕远也不进水；
  2. `PathNavigateGround.canNavigate()` 要求 `onGround || (canSwim && isInLiquid)`，原版 `canSwim=false`，女仆一浮在水里整个寻路停摆；
  3. `WalkNodeProcessor.findPathOptions()` 会生成 y+1 跳节点（`floor(max(1.0F, stepHeight))`），但原版生物 `stepHeight` 只有约 0.6F，只能上半砖，物理上迈不上 1 格整方块 —— 路径存在却卡在障碍前。

  另外 `MAGMA` 被判 `WALKABLE`、`FIRE` 判 `OPEN`，A* 会把女仆直接带上危险格。
- **改法（对齐 26.1）**：`MaidPathNavigate` 覆盖 `getPathFinder()` 换 `MaidWalkNodeProcessor` 并开 `canSwim`（= 上游 `MaidPathNavigation#setCanFloat(true)`）；`EntityMaid.createNavigator()` 接线，`setPathPriority(WATER, 0.0F)`（= `MaidSwimManager`）、`stepHeight = 1.0F`；`MaidWalkNodeProcessor` 把 `MaidMovement.isHazard` 的方块改判 `DAMAGE_OTHER`（= 上游 `MAID_AVOID_BLOCK → DAMAGING`）。
- **兜底统一**：`MaidMovement.moveTo()` 先寻路、失败退化成 `walkDirectlyTowards()`；`MaidMovement` 4 处 + `MaidGoals` 3 处（HOME / STEAL / WANDER）全部接入，此前只有跟随与上床有直走退化。
- **验证**：`gradle clean build --offline` BUILD SUCCESSFUL 零 error；`verify_navigation.py` 27/0（含 MC jar 实读 WATER=8.0F）；javap 反汇编编译产物确认 2 个新 class、`createNavigator→MaidPathNavigate`、`WATER=0.0F`、`stepHeight=1.0F`、`DAMAGE_OTHER`；`verify-core.sh` 629/0、`verify_ai_logic.py` 34/0、v31/32/33、模型冒烟 8 姿态、体检器 0 未用 import / 0 死类全通过。
- **诚实边界**：本轮是静态改动 + 行为仿真，没跑真机客户端实体生成、没伪造截图。跨水走位、跳格手感、开门协同仍需真机复验（见报告第五节）。
- 详见 `CHANGELOG.md` 对应 build 章节。

---

## v101 补充（2026-11-13）

- **Goal 仍是 13 个**：IDLE 娱乐没有新增 Goal，而是把 `RestGoal` 扩成
  REST / IDLE 双档（`restActivity()` 同时接受两者）。原因是 1.12.2 的
  `EntityAITasks` 按 `mutexBits` 抢锁，娱乐坐下与休息坐下共用坐垫占用逻辑，
  拆成两个 Goal 会互相抢占。对应上游是「同一 activity 内多行为按 priority 排序」。
- **威胁半径已收紧为 8 格 + 可见**（`MaidCombatLogic.scanNearestVisible`），
  对齐 `MaidHostilesSensor`；此前文档里写的 12 格 AABB 扫描是 v100 及更早的行为。
- 新增感知缓存 `MaidPerception.seatPos()`（空闲娱乐方块，5 tick 刷新），
  供 IDLE 娱乐与 REST 坐下共用。
- AI 离线校验入口：`python3 tools/verify_ai_logic.py`（在仓库根目录执行，
  需要同级存在本文件 `SOURCE-GUIDE.md`）。

---

## v170 补充（2026-11-22）· 御币上游语义对齐

本轮以 `upstream-26.1.2-reference` 的 `ItemGohei.java` / `TaskDanmakuAttack.java`
为唯一事实源，修复了御币的**方向性占位符实现**。旧实现把御币做成「玩家右键射箭」，
但上游 `shootProjectile()` 是空体（源码原注释：御币不能发射弹幕）。

| 契约 | 上游 26.1 | 本轮落地 |
|---|---|---|
| 判定 API | `ItemGohei.isGohei(ItemStack)` | 新增同名静态方法，附魔/弹幕共用 |
| 右键行为 | BOW 姿态 / duration 500 / 不发射 | `getItemUseAction=BOW`、`getMaxItemUseDuration=500`、`onItemRightClick` 只 `setActiveHand`，不覆写 `onPlayerStoppedUsing` |
| 命中耐久 | `hurtEnemy: hurtAndBreak(2)` | `hitEntity` 扣 2（1.12.2 对应方法名） |
| 搭祭坛 | `BEACON_ACTIVATE` + `MAID_EVENT(BUILD_ALTAR)` | 按注册名 `block.beacon.activate` 取原版音效（该 MCP 映射无静态字段，带兜底）+ `MaidAchievements.trigger(BUILD_ALTAR)` |
| 女仆弹幕 | 按敌数分自机狙/60°(π/3)/120°(2π/3) 扇形 | `AttackTaskExecutor.fireDanmaku()` 三档无重力箭矢扇形（16 发封顶控实体数） |
| 御币门控 | `hasGohei` / `isWeapon` | `fireDanmaku` 首行校验主手御币 |
| speedy | `speed * (speedy+1)` | `DANMAKU_BASE_SPEED * (speedy+1)` 直接进弹速 + 冷却缩短 |
| 每发耐久 | `hurtAndBreak(1)` | `main.damageItem(1, maid)` |
| impeding / enders_ender | 命中减速 / 解锁末影人 | 保留（挂缓慢 / 末影人无附魔则跳过） |

**诚实缺口**：1.12.2 无弩 / `MULTISHOT` 附魔，自机狙固定单发（不拿无关附魔冒充）；
无 `EntityDanmaku` 专用实体，扇形用无重力不可拾取箭矢近似，弹数从上游 32 减半到 16。

**门禁**：新增 `tools/verify_gohei_parity.py`（16 项，旧代码 0P/16F → 本轮 16P/0F）。
同步修正 3 个过时门禁方法边界/旧路径/旧断言（`verify_ai_bugfix_batch.py` G3、
`verify_pathfinding.py` 两条 build168 已修复行为的反向断言、
`verify_achievement_hooks.py` + `verify_advancements.py` 硬编码 `tlm-maid-156` 路径）。

**验证**：JDK25 + `gradle build --offline` BUILD SUCCESSFUL（含 test/check）；
全量 86 个门禁 1492 PASS / 1 FAIL（唯一 FAIL 为历史遗留 smart_slab 缺模型，与本轮无关）；
新 Jar 17.7MB，改动 4 个类全部在包内，`javap` 确认 5 个关键方法签名。

---

## v171 补充（2026-11-22）· 漫游不可达点卡死修复

用户反馈「女仆一直原地不动、无法寻路」反复复现。本轮定位到一条**确凿且普遍**的死锁链，
位于 `MaidGoals.WanderGoal`（待机漫游，女仆最常见的移动场景）：

- `chooseSpot` 用 `MaidMovement.findSafeSpot` 选点，该方法只验「方块能站」，**不验「走得过去」**；
- 选中隔墙 / 隔台阶的不可达点时，`moveTo` 的 `tryMoveToXYZ` 失败 → 退化为直走兜底
  （只设 MoveHelper、没有 A* 路径 → `noPath()==true`）；
- 下一 tick 旧 `canContinue` 要求 `!noPath()` → 立刻 false → `stop()` 排队 100~300 tick（5~15 秒）冷却，
  且 `stop` 不清残留 MOVE_TO → **女仆顶着墙腿在摆、零位移、十几秒不动**。

这与 build168 修的 FollowGoal 撞墙自停是同类问题，但漫游路径此前完全没有对应处理。

**修复**（对齐上游 `LandRandomPos.getPosAway` 选点即验证可达 + `MaidMoveControl` 自救语义）：
- `chooseSpot`：候选落点用 `MaidMovement.canReach` 验证，最多试 `WANDER_PICK_TRIES=6` 个，不可达不设导航；
- `canContinue`：改为「未坐下 + 未超时（`WANDER_TIMEOUT=80`）+（有 A* 路径 **或** MoveHelper 在直走推进）」，
  直走兜底期间继续走完，不再因 `noPath()` 立刻放弃；
- `stop`：调 `stopDirectMove` 清残留 MOVE_TO，与 MaidStuckRecovery 一级自救同一收尾动作。

**门禁**：新增 `tools/verify_wander_stuck.py`（5 项，旧代码 0P/5F → 本轮 5P/0F）。

**验证**：JDK25 + `gradle build --offline` BUILD SUCCESSFUL（含 test/check）；
全量 87 个门禁 1497 PASS / 1 FAIL（唯一 FAIL 为历史遗留 smart_slab 缺模型，与本轮无关）；
新 Jar 17.7MB，`javap` 确认 WanderGoal 的 `startTick` / `WANDER_TIMEOUT` / `chooseSpot` / `canContinue` / `stop` 均在新 class 内。

**诚实边界**：本轮是源码契约 + 行为链分析，未在真机客户端复现截图；「选中不可达点」的概率与地形强相关，
修复把它从「卡死十几秒」降级为「本轮放弃、100~300 tick 后重选」，不保证每轮漫游一次成功。

---

## v172 补充（2026-11-22）· AI 二次加固 + 表情气泡移植

### 一、AI 二次加固（2 个确凿「原地不动」bug）

1. **ESCAPE 不可达安全点死锁**（`MaidMovement.escapeHazard` + `MaidGoals.HazardGoal`）：
   - `findSafeSpot` 只验方块能站、不验走得过去。选到隔墙安全点 → `moveTo` 退化直走顶墙 → 女仆零位移但 `onHazard` 恒真 → `escapeHazard` 仍返回 true → `giveUpAt` 永不推进 → **priority 0 的 ESCAPE 永久霸占调度器**，饿死跟随/工作/休息全部目标。
   - 修复：安全点加 `canReach` 校验，不可达就当没找到（返回 false 推进 giveUpAt）；HazardGoal 加 `escapeStartTick` + `ESCAPE_TIMEOUT=80` 运行超时兜底，`stop()` 写退避。
2. **CombatGoal 无目标永久占位**（`MaidGoals.CombatGoal`）：
   - canUse 只判「是战斗任务」，无敌人时 COMBAT(5) 恒 running，站定不动并饿死 WORK/PICKUP/BEG/WANDER 全部低优先级 Goal；hasIntent 特判让自救层不介入 → 战斗女仆永不漫游/休息。上游 `MaidStartSnowballAttacking.checkExtraStartConditions` 明确要求「有且活着的目标」。
   - 修复：canUse/canContinue 加 `isValidTarget(getAttackTarget())` 判据；用 `ticksExisted % 10` 纯函数低频主动扫描破「目标由 executor 设置、executor 只在 running 时 tick」的死锁（不在 canUse 写 this 字段，遵守仓库门禁）；stop 清残留目标。

### 二、表情气泡移植（对齐上游 RandomEmoji / KaomojiData / ChatBubbleManager）

上游是 NeoForge 1.26 架构（Identifier/Component/自定义序列化/网络包），1.12.2 用**单字符串 DataParameter** 适配：
- `emote/MaidKaomoji.java`：内置灰文字五分类（core/work/idle/sleep/hurt），work/idle 并入 core（对齐上游 merge()），按活动映射 REST→sleep / IDLE→idle / WORK→work。
- `emote/MaidEmote.java`：编码 `类型|内容|到期tick`，UUID 最低位错峰、每 checkRate tick 检查、气泡非空不叠加、到期清除、符号:颜文字权重随机、受伤冒 hurt 且带 4 秒冷却。
- `EntityMaid`：新增 `EMOTE` DataParameter + get/setEmote；onLivingUpdate 接 tick、attackEntityFrom 接 onHurt（服务端写，dataManager 自动同步）。
- `client/MaidEmoteRenderer.java`：客户端 billboard 渲染半透明气泡 + 居中文字，最后 40 tick 淡出，try/finally 恢复 GL 状态，无气泡零开销。`GeoRenderMaid.doRender` 成功后调用。
- 配置 3 项（`EnableEmoji`/`EmojiCheckRate`/`EmojiSymbolWeight`）加入 MaidGlobalConfigSpec 唯一事实表，同步更新 `verify_global_config.py` 与 JUnit 测试（7→10 项）。

**诚实边界**：上游图片/GIF emoji 需资源包与资源监听器，1.12.2 用 Unicode 符号图案近似（不打包图片资源）；气泡用 dataManager 字符串同步，无自定义网络包；颜文字是内置表，暂不支持数据包热重载。

**门禁**：新增 `verify_ai_hardening_round3.py`（5 项，旧代码 0P/5F→5P/0F）、`verify_emote_bubble.py`（27 项，全 PASS）。修正 `verify_ai_logic.py` canUse 副作用（改为纯函数节流）、`verify_no_redundancy.py`（删未用 import）、配置门禁 7→10。

**验证**：JDK25 + `gradle build --offline` BUILD SUCCESSFUL（含 test/check）；全量 89 个门禁 1529 PASS / 1 FAIL（唯一 FAIL 为历史遗留 smart_slab 缺模型，与本轮无关）；新 Jar 17.7MB，7 个改动/新增类全部在包内，javap 确认 MaidEmote 关键方法签名。

---

## v173 补充（2026-11-23）· 非 GeckoLib 模型 bug + P 点上游渲染/投掷对齐

### 一、非 GeckoLib 模型 bug（女仆床 TESR）

审查 `RenderMaidBed` / `ModelMaid` / `MaidModelSpec` / `RenderFairy` 等全部非 Gecko 渲染路径，
确凿 bug 全部集中在女仆床 TESR：
1. **cullFace 缓存污染**：退出恢复用 `GL11.glCullFace(int)` 直写，绕过 `GlStateManager` 内部
   cullFaceMode 缓存（进入时第 132 行走的是 GlStateManager.cullFace(BACK)）→ 缓存与实际 GL 不同步，
   同帧后续 `cullFace(BACK)` 被短路跳过 → 剔正面错乱、背面穿透。改走 `GlStateManager.cullFace(枚举)`，
   新增 `cullFaceFromGl(int)` 把 GL_CULL_FACE_MODE 整数映射回枚举。
2. **无 try/finally**：render 主体 pushMatrix 后若任一 GL/绘制步骤抛异常，20+ 项状态恢复与
   popMatrix 全被跳过 → 矩阵栈失衡 + alpha/blend/depth 残留污染。绘制包进 try、恢复包进 finally。

**已证伪（非 bug）**：用户担心的 head 姿态角 `+= netHeadYaw` 累加——poseAngles 每帧用 `=` 重置全部
部件（含 head），两次渲染调用幂等，不翻倍；UV 15 部件均 64×64 内且仅边界相接；hand 复用 arm
角度（Angles record 不可变 + Map.copyOf 共享引用）安全。

### 二、P 点渲染样式对齐上游（"惊艳"= 经验，P 点发光片）

`RenderPowerPoint` 从 `RenderSnowball`（红底"P"字物品球）改为对齐上游 `EntityPowerPointRenderer`：
- 4×4 图集（64×64，16 格发光宝珠）+ billboard（renderManager.playerViewX/Y，等价上游
  camera.orientation）+ 半透明 alpha=128 + scale 0.3 + y 上浮 0.1；
- 按 `getIconIndex()` 的 `idx%4 / idx/4` 取格（对应上游 10 档图标）；
- 新增 `tools/gen_power_point_atlas.py` 生成图集（颜色从暗红递进到亮金、径向渐变辉光），
  产物 `textures/entity/power_point.png`（64×64，已在 Jar 内验证）。

### 三、P 点掉落改为经验瓶式投掷

对齐上游 `ItemPowerPoint.use()` + `EntityThrowPowerPoint`：
- 新增 `entity/projectile/EntityThrowPowerPoint extends EntityThrowable`：gravity 0.07 抛物线，
  onImpact 服务端发 SPELL_MOB 治疗绿飞溅粒子 + 循环分裂 30~89 个分档小 P 点（splitValue 1/3/5/7/9）+ setDead；
- `ItemPowerPoint.onItemRightClick` 从"直接 MaidPower.add(0.5F)"占位符改为 spawn 投掷实体 +
  `ENTITY_EXPERIENCE_BOTTLE_THROW` 音效 + 非创造模式消耗 1 个；
- `shoot(player, rotationPitch, rotationYaw, -20F, 0.7F, 1.0F)` 已对照 1.12.2 字节码确认参数顺序；
- 投掷飞行物用 RenderSnowball 拿 power_point 图标渲染（对齐上游 ThrownItemRenderer），落地才散成光点；
- 实体注册 `MaidEntities.THROW_POWER_POINT`（id 6，tracker 4/10），ClientProxy 绑定渲染。
  飞行物渲染沿用现有 MaidItems.POWER_POINT，未引入新资源。

**诚实边界**：图集是程序生成的原创宝珠（非上游资源包素材），10 档颜色递进近似上游 10 档图标；
未真机截图，投掷手感/分裂数量需真机确认。

**门禁**：新增 `tools/verify_model_round.py`（20 项，旧代码 3P/17F → 20P/0F）。
修正 2 个过时门禁：`verify_bed_render.py`（剔除面恢复改走 GlStateManager 缓存）、
`verify_no_redundancy.py` 触发的未用 import（删 EntityThrowPowerPoint 的 MaidItems）。

**验证**：JDK25 + `gradle build --offline` BUILD SUCCESSFUL（含 test/check）；
全量 90 个门禁 1549 PASS / 1 FAIL（唯一 FAIL 为历史遗留 smart_slab 缺模型，与本轮无关）；
新 Jar 17.7MB，新增/改动类与 64×64 图集贴图全部在包内。

---

## v174 补充（2026-11-23）· 占位物品功能完善 + 4 个确凿 bug

> 历史记录说明：本节写于 v174；r58 已将野餐篮改为手持开 9 格容器 + 放置 5×5 野餐垫并保留零食柜，r58 引入的凿子雕像/火烤手办玩法已在 r68 完整移除（保留于 r61 回退包）。下文“野餐篮仍是单方块/手办占位”等表述仅代表 v174 当时状态。

### 一、野餐篮 / 零食柜 food-only 容器（对齐上游 PicnicBasketItemHandler）

上游 `PicnicBasketItemHandler.isValid` 用 `DataComponents.FOOD` 只收食物。本地此前 `isItemValidForSlot` 恒 true，能往野餐篮塞任意物品。本轮：
- `BlockMaidStorage` 加 `onlyFood` 构造器参数（野餐篮 9 格 / 零食柜 27 格 = true，手办 = false 保持通用兼容）；
- `TileEntityMaidStorage` 加 `acceptsOnlyFood` 字段 + `isItemValidForSlot` 用 `instanceof ItemFood` 判定（1.12.2 无 FOOD 组件），NBT 键 `OnlyFood` 持久化、旧存档默认 false 不误伤；只拦"新放入"不扫已有非法物品。

### 二、在家餐 ON_HOME_MEAL 好感（对齐上游 startMaidSit）

上游女仆坐上野餐垫那刻 +1 ON_HOME_MEAL（20 分钟冷却 `Type.ON_HOME_MEAL`），取食 +1 HOME_MEAL（60 秒）。本地此前只有 HOME_MEAL。`HomeMealGoal` 取食分支补 `maid.applyJoy("OnHomeMeal")`（JoyType  innate 20 分钟冷却保证不每顿都给）。诚实边界：1.12.2 无多方块野餐垫/POI 与骑乘状态机（EntitySit 会让 canContinue 因 isRiding 失败打断取食），故在"取食这一刻"结算双重好感，复刻奖励语义而非姿势。

### 三、4 个确凿 bug 修复

1. **ItemKappaCompass.onItemRightClick NPE**：Count>0 但槽位 compound 缺失（NBT 编辑/命令给予/损坏存档）时 `getSlot` 返回 null，第 137 行 `p.getX()` 抛 NPE。加 null 防护（与同文件 addInformation 一致），损坏槽显示"(数据损坏)"。
2. **TileEntityMaidStorage.removeStackFromSlot 越界**：`getStackInSlot` 有边界检查但随后 `stacks.set(index,...)` 无检查，越界 index 抛 IndexOutOfBoundsException。补 `index<0||index>=size` 防护（与同类方法一致）。
3. **HazardGoal.giveUpAt int 溢出**：`giveUpAt`/`escapeStartTick` 用 int，ticksExisted(int) 约 24.8 天溢出后 `giveUpAt=溢出负值` 使退避失效、避火每次全量扫 17×7×17。改 long + 赋值带 (long) 转换（对齐同文件 cooldownUntil 模式）。

**门禁**：新增 `tools/verify_placeholder_round.py`（10 项，旧代码 1P/9F → 10P/0F）。

**验证**：JDK25 + `gradle build --offline` BUILD SUCCESSFUL（含 test/check）；全量 91 个门禁 1559 PASS / 1 FAIL（唯一 FAIL 为历史遗留 smart_slab 缺模型，与本轮无关；3 个脚本因缺外部基线 rc=2）；新 Jar 17.7MB，5 个改动类全部在包内，javap 确认 acceptsOnlyFood / removeStackFromSlot / isItemValidForSlot 签名。

**当时（v174）诚实边界**：野餐篮仍是"单方块 9 格"而非上游"手持开容器 + 放置铺 5×5 野餐垫"；手办 GARAGE_KIT 仍为玩家拿不到的兼容占位（GeckoLib 模型未移植）。r58 已补齐野餐篮手持 9 格容器与 5×5 野餐垫，r68 保留野餐闭环并完整移除手办/雕像/凿子（保留于 r61 回退包）。

---

## v175（2026-11-23）· 两个「原地不动/打不出伤害」体验 bug

本轮聚焦"实际影响体验的 bug"，搁置占位符/命名/贴图 GUI。

### 一、跟随/战斗/恐慌威胁判据不对称死锁（女仆停止跟随）

`FollowGoal.busyFighting()` 用 `p.threatNear()` 让位，但威胁源 `nearestThreat()` 只判 alive + 距离，
不校验合法性/家园范围；接管者 `CombatGoal.canUse()` 却要求 `isValidTarget + withinHome`，
`PanicGoal` 又被攻击任务的 `panicAllowed` 恒挡掉。攻击任务女仆被玩家（isValidTarget 明确排除
EntityPlayer）或家园外怪物打时：FOLLOW 让位 → COMBAT 拒绝接管 → Panic 挡掉 → 无人接管导航，
女仆停止跟随、原地晃。上游 `MaidFollowOwnerTask` 根本不因威胁让位、`findAttackTarget` 明确要求
`isValidTarget + withinHome`，故让位判据与接管判据对齐。

修复：`busyFighting()` 的 threatNear 分支追加 `isValidTarget + withinHome` 双校验（原
getAttackTarget / isCombatTask / threatNear 三条路径全保留，不回退 build154 死锁修复）。
门禁 `tools/verify_follow_threat_vacuum.py`：源码契约 + 行为仿真（玩家攻击 / 家园外怪 / 家园内怪），
旧代码 3 FAIL → 修复后 16 PASS / 0 FAIL。

### 二、无御币弹幕女仆空转（对着怪挥手、零伤害）

上游 `TaskDanmakuAttack` 的 `StartAttacking` 前置要求 `hasGohei`，`performRangedAttack` 也只在
isGohei 时发射。本地类注释声明"弹幕需御币，否则退回近战"，但 `canShoot` 对 DANMAKU 无条件为
true：无御币时进入 `ranged()`→`fire()`（先 swingArm）→`fireDanmaku()` 的 `if(!isGohei) return`
空转，弹幕分支不设冷却 → 每 tick 空挥手、零伤害。

修复：`canShoot` 的 DANMAKU 分支改用 `ItemGohei.isGohei(主手)` 判定，无御币 → canShoot=false →
走 `melee()` 近战（有伤害）。`fireDanmaku` 内 isGohei 检查保留作双重保险。门禁
`tools/verify_danmaku_no_gohei.py`：旧代码 2 FAIL → 修复后 8 PASS / 0 FAIL。

**验证**：JDK25 + `gradle build --offline` BUILD SUCCESSFUL（含 test/check）；4 个相关门禁全绿无回退
（combat_reach 39/0、gohei_parity 16/0、ai_bugfix_batch 18/0）；全量 84 个门禁 943 PASS / 0 FAIL
（3 个脚本因缺外部基线/参数 rc=2，与本轮无关）；新 Jar 17MB，zip 完整性校验通过。

**诚实边界**：均为静态分析 + 行为仿真定位的确定性逻辑缺陷，沙箱无 Minecraft 运行环境，未做真机复现。

## v176（2026-11-23）· 御币弹幕实体化 + 图标/手臂/卡死四件事

本轮处理玩家列出的 5 个「严重问题」中的 4 项（第 4 项需要真机日志，见第五节）。

### 一、御币弹幕不再是箭矢（新建真弹幕实体）

上游 26.1 的弹幕是 `EntityDanmaku` + `TaskDanmakuAttack` + `DanmakuShoot` 的独立体系；
本地此前用 `EntityTippedArrow` 冒充 —— 有重力、会插在地上、贴图是箭、命中音效也是箭。
本轮补齐成独立实体：

| 文件 | 内容 |
|---|---|
| `entity/projectile/EntityDanmaku.java` | `extends EntityThrowable`，`getGravityVelocity()=0`（直飞），`MAX_TICKS=200`；`DataParameter<Integer> COLOR`（仅渲染同步）；`onImpact` 分别处理方块/玩家/同主人女仆/生物，命中生物走 `causeIndirectMagicDamage` 并按 `impedingLevel` 挂缓慢 |
| `client/RenderDanmaku.java` | billboard 四边形 + `POSITION_COLOR`，顶点色即弹幕色（8 色环），`ALPHA=220`，`finally` 恢复 GL 状态 |
| `registry/MaidEntities.java` | 注册 `touhou_little_maid:danmaku`（tracker 4/10） |
| `client/ClientProxy.java` | 绑定 `RenderDanmaku` |
| `entity/task/AttackTaskExecutor.java` | `fireDanmaku` 改为 spawn `EntityDanmaku` 并按扇区分档着色 |

分散角/扇形分档（自机狙 / 60° / 120°）沿用 build175 的实现，本次只替换「弹丸本体」。

### 二、弹幕攻击选项的图标原本是烈焰棒

根因在 `client/ItemIcons112.java` 的**占位替换表**：`HAKUREI_GOHEI → minecraft:blaze_rod`。
这张表是 v1xx 把上游 44 个任务/配置图标映射到 1.12.2 物品时留下的，御币当时还没注册，
于是弹幕攻击的 GUI 图标画成了烈焰棒。御币注册后该条没有删，属于「补了功能没回头清占位」。

修复：`GOMOKU / EXTINGUISHER / HAKUREI_GOHEI` 三条改为真实模组物品，并从 `SUBSTITUTED`
集合移除（占位集合现只剩 `SHORT_GRASS / HONEY_BOTTLE / CROSSBOW / TRIDENT` 四项 —— 这四个
是 1.12.2 确实没有对应物品的）。

### 三、妖精「没有手臂」—— 逐层排除，模型/贴图/姿态均无缺陷

用项目自带的 `tools/render_geo_preview.py`（默认 = 游戏语义，`--raw-rot` = 上游语义）
以及一个临时的 GeckoLib 离线解析探针，把这条链路拆成四段逐一验证：

| 环节 | 结论 |
|---|---|
| JSON 结构 | `new_maid_fairy` 11 骨骼 / 72 cube，`left_arm`、`right_arm` 各 3 cube，与上游 26.1 的 geo **逐字段一致**（仅 UV 表达方式不同：上游 box UV，本地已展开 per-face） |
| GeckoLib 解析 | 用 SauriaLib 3.0.31 本体跑 `Converter → RawGeometryTree → GeoBuilder`：11 骨骼全部构建成功，`left_arm cubes=3 hidden=false cubesHidden=false alpha=1` |
| 贴图 | 手臂 cube 的 6 面 UV 落在不透明像素上；18 档发色逐张渲染，手臂可见像素恒为 42354（零差异） |
| 姿态 | 按 `applyPose` 的绝对值写入渲染（`left_arm z=-38°`）手臂**外张可见**；与上游 `setupAnim` 的 `±0.4` 增量语义等价 |
| per-face 转换可信度 | 与上游 box UV 渲染逐像素对比：**只有翅膀（零厚度面）2.79% 像素不同**，头/脸/躯干/手臂/裙/腿完全一致 —— 转换没有把手臂画错 |

因此「没有手臂」不是资源或公式问题，而是运行期状态；`FairyGeoModel` 里 build167 的一次性
诊断日志（`[TLM/diag] fairy arm model=… cubes=… hidden=… cubesHidden=… alpha=…`）保留，
真机日志里这一行即可定论是「骨骼被藏」还是「压根没走 bedrock 渲染（回退精灵）」。

> 本轮尝试用 Xvfb + Mesa 软件渲染直接跑客户端复现，4 种组合均卡在 GL 上下文创建
> （`EGL_BAD_MATCH` / `GLXBadFBConfig`），无头环境无法启动 1.12.2 客户端，故未做真机验证。

### 四、点开进度崩溃 —— 数据层已全面排除

对 44 个 advancement 做了结构校验：4 个根、父链完整（0 个悬空 parent）、0 个环、
图标物品全部已注册、lang 键齐全、`display` 全部合法。另反编译 1.12.2 的
`DisplayInfo` / `Advancement$Builder` 确认：**1.12.2 不读 JSON 里的 `x`/`y`**，
坐标由 `AdvancementTreeNode` 自动布局写入（`DisplayInfo.func_192292_a`），
所以缺 `x`/`y` 不是问题；`background` 缺失也走 `null` 分支不崩。

结论：崩溃点在客户端运行期状态，需要玩家侧的 `crash-reports/crash-*.txt`（含
`GuiAdvancementTab` / `GuiScreenAdvancements` 栈帧）才能定位，本轮不猜测性改动数据。

### 五、女仆「一直原地走」—— 直走兜底加零进展自停

`MaidMovement.moveTo` 在 A* 返回 false 时会退化成「朝目标直接推速度」（为了撞门，
`MaidDoors` 靠 `collidedHorizontally` 扫描门板）。但 vanilla `EntityMoveHelper` 的
MOVE_TO **撞墙不会自停**，只有到达终点才转 WAIT。于是目标点本身不可达时
（在墙里 / 隔栅栏 / 悬空），每个每 tick 重发 `moveTo` 的目标（回家、拾取、漫游、取食、钓鱼）
都会把女仆永久钉在原地顶墙 —— 腿在摆、零位移。

build168 的撞墙自停只写在 `FollowGoal` 里，且依赖 `collidedHorizontally`：
贴着障碍横向蹭时该标志时真时假，计数被反复清零，永远到不了阈值。
本轮把判据换成**位移进展**（不再看撞墙），并下沉到统一入口：

- `DIRECT_STUCK_TICKS = 30`：窗口内累计位移 < `DIRECT_MIN_PROGRESS = 0.75` 格 → 判为无效；
- 判为无效后 `stopDirectMove()` 撤销直走 + `DIRECT_STALL_COOLDOWN_TICKS = 30` tick 静默，
  给 A* 重算与 `MaidStuckRecovery` 的跳跃留真正静止的空窗；
- 30 > `DIRECT_COLLIDE_LIMIT(12)`，撞门窗口与 4 轮以上门板扫描（每 3 tick 一轮）不受影响；
- 30 < `MaidStuckRecovery.STUCK_TICKS(40)`，全局自救跳跃前女仆已经停下。

判据抽成纯函数 `shouldStopOnNoProgress(ticks, progress)`，门禁与实现共用同一个来源。

**验证**：新增 `tools/verify_direct_move_stall.py`（行为仿真，常量从源码解析）：旧逻辑
「200 tick 零位移 + MoveHelper 全程 MOVE_TO」被复现，新逻辑 30 tick 内停止、静默期转 WAIT、
慢速真实前进不误判、冷却后会重试 —— 13 PASS / 0 FAIL。`tools/verify_navigation.py` 里
「moveTo 先寻路后直走」的原 `[^}]*` 正则会被新增分支的右括号截断，改成方法体切片 + 顺序断言，
并补了两条更强的契约（直走必须受自停保护、A* 成功要清空观测）：29 PASS / 0 FAIL。

**诚实边界**：本轮同样没有真机复现；手臂与进度两项的结论是「排除法 + 离线渲染证据」，
不是「在游戏里亲眼看到修好了」。

## v177（2026-11-23）· 拿到真机日志后的四件事（含「上轮结论被推翻」）

本轮拿到的 `minecraft-exported-logs-2026-11-23T15-06-25.log` 一次性定论了四个问题，
其中**两个推翻了 build176 的判断**，在此明确更正。

### 一、点开进度崩溃 —— 真正根因是「根节点没有 background」

日志原文：

```
net.minecraft.util.ReportedException: Registering texture
Caused by: java.lang.NullPointerException:
    Cannot invoke "java.awt.image.BufferedImage.getWidth()" because "texture" is null
    at TextureUtil.func_110989_a(TextureUtil.java:210)
    at SimpleTexture.func_110551_a(SourceFile:46)
    at TextureManager.func_110579_a(TextureManager.java:69)
    at GuiAdvancementTab.func_191799_a(GuiAdvancementTab.java:103)
-- Resource location being registered --
    Resource location: minecraft:
```

反编译 `GuiAdvancementTab#func_191799_a` 后链路完全清楚：

```java
ResourceLocation rl = this.displayInfo.func_192293_c();   // getBackground()
if (rl != null) {
    textureManager.bindTexture(rl);        // ← 直接 bind，不拼任何前缀
} else {
    textureManager.bindTexture(TextureManager.field_194008_a);
}
```

而 `TextureManager.field_194008_a` 的静态初始化（javap -c 确认）：

```
ldc #247            // String ""
invokespecial ResourceLocation."<init>":(Ljava/lang/String;)V
putstatic field_194008_a
```

即 **`new ResourceLocation("")` = `minecraft:`（空路径）**。空路径贴图在 Outlands 上
加载失败返回 null，`TextureUtil` 对 null 调 `getWidth()` → NPE → 崩客户端。
我们 4 个根成就全都没有 `background`，所以点开进度必崩，与玩家描述一致。

**build176 的错误**：当时加了 `"background": "touhou_little_maid:advancements/backgrounds/stone"`
（1.13+ 的简写语法），被 `verify_advancements.py` 里「1.12.2 无 background」的反向断言拦下后
**整批回退，并把错误断言当成正确结论**。实际上 1.12.2 恰恰相反 —— 根节点**必须**有 background，
且必须写完整的 `namespace:textures/xxx.png`（因为 `bindTexture` 不做任何补全）。

修复：
- 新增 `assets/touhou_little_maid/textures/gui/advancements/backgrounds/maid.png`（16×16 可平铺）；
- 4 个根成就统一写 `"background": "touhou_little_maid:textures/gui/advancements/backgrounds/maid.png"`；
- `verify_advancements.py` 的反向断言改为正向契约：根必须有 background、必须是完整贴图路径、
  贴图文件必须真实存在；非根不得带。

### 二、进度节点缺失 —— 1.13 的物品 id 写进 1.12.2

日志原文：

```
Parsing error loading built-in advancement touhou_little_maid:challenge/eat_enchanted_golden_apple
  JsonSyntaxException: Expected item to be an item, was unknown string 'minecraft:enchanted_golden_apple'
Parsing error loading built-in advancement touhou_little_maid:base/build_altar
  JsonSyntaxException: Expected item to be an item, was unknown string 'minecraft:red_wool'
```

`red_wool` / `enchanted_golden_apple` 都是 **1.13 才拆出来的独立 id**。1.12.2 用旧 id + metadata：

| 错写 | 1.12.2 正确写法 |
|---|---|
| `minecraft:red_wool` | `minecraft:wool` + `"data": 14` |
| `minecraft:enchanted_golden_apple` | `minecraft:golden_apple` + `"data": 1` |

`DisplayInfo#func_193221_a` 原文支持 `"data"`（`JsonUtils.func_151208_a(obj, "data", 0)`），
所以 data 写法可靠。

连带影响（日志已列）：`base/build_altar` 失败 → `base/kill_maid_fairy`、`base/pickup_power_point`
一起加载失败；`challenge/eat_enchanted_golden_apple` 失败 → `challenge/all_netherite_equipment` 失败。
修好图标后 5 条成就全部恢复，进度界面不再缺节点。

新增门禁：`verify_advancements.py` 增加 `THIRTEEN_PLUS_IDS` 正则，覆盖全部 16 种颜色的
`wool / concrete / concrete_powder / stained_glass / stained_glass_pane / carpet / terracotta / wall_banner`
以及 `enchanted_golden_apple`，从源头拦住这一类回归。

### 三、妖精「没有手臂」—— 旋转符号写反，手臂被转进躯干（推翻 build176 结论）

build176 的结论是「资源与姿态都正常，问题在运行期状态」。**这个结论是错的**，
错在当时的离线渲染工具复刻的是我们自己的错误规则，自洽地"看起来正常"。

真机日志给了第一层证据：

```
[TLM/diag] fairy arm model=adult bone=left_arm cubes=3 hidden=false cubesHidden=false alpha=1.0
[TLM/diag] fairy arm model=adult bone=right_arm cubes=3 hidden=false cubesHidden=false alpha=1.0
```

骨骼在、cube 在、未隐藏、alpha=1 —— 排除模型与可见性。

第二层证据来自 SauriaLib 反编译，`GeoBuilder#constructBone` 原文：

```java
rotation.x *= -1.0F;
rotation.y *= -1.0F;          // ← Z 原样，不取反
geoBone.rotationPointX = -pivot.getX();
```

即 Bedrock 增量换算到骨骼空间是 **X/Y 取反、Z 不取反**。而 `FairyGeoModel#setRot`
写的是 `if (axis != 0) v = -v;`，即 **X 不反、Y 反、Z 反** —— 两轴都错，
其中 **Z 正是手臂轴**。更糟的是它把初始值也一起取反了（`v = -(base + delta)`），
裙摆、翅膀这些带非零初始旋转的骨骼姿态被整体翻转。

第三层证据用 SauriaLib 真实的 `MatrixStack` 复现渲染矩阵（`new_maid_fairy` 的
`left_arm` JSON 初始旋转 = `z: -15°`，上游增量 `-0.4 rad = -22.9°`）：

| 写入的 Z 角 | left_arm 顶点 X 范围（模型空间，格） | 效果 |
|---|---|---|
| -15°（静态） | [-0.395, -0.099] | 贴在身体左侧 |
| **+37.9°（旧代码）** | **[-0.311, +0.158]** | **跨过中线，整条手臂插进躯干 → 看不见** |
| **-37.9°（修正后）** | **[-0.552, -0.083]** | 明显外张，与上游一致 |

修正：

```java
float base = init == null ? 0.0F : init[axis];
float d = (axis == 0 || axis == 1) ? -delta : delta;   // X/Y 取反，Z 原样
float v = base + d;                                    // base 不参与取反
```

新增门禁 `tools/verify_fairy_arm_rotation.py`（12 断言）：源码契约 + 行为校验。
行为校验用与 `MatrixStack` 等价的手写矩阵，断言「修正后左臂 maxX < -0.05 且中心在身体中线外侧」，
并**同时断言「旧规则下 maxX > 0」** —— 保证这条门禁对旧代码必 FAIL，有真实区分力。
对 `new_maid_fairy` 与 `baby_maid_fairy` 都跑（后者初始旋转是 `z:-10°`）。

### 四、御币/妖精发射的依旧是箭矢 —— 妖精这条链路从没改过

build176 只改了女仆的 `AttackTaskExecutor#fireDanmaku`，**漏掉了女仆妖精**：

```java
// EntityFairy（改前）
private void spawnArrow(EntityLivingBase target, double damage, float yawOffsetDeg) {
    EntityTippedArrow arrow = new EntityTippedArrow(this.world, this);
    ...
}
```

日志里 Forced entities 出现大量 `EntityTippedArrow['箭']`，正是妖精（与骷髅）射出的箭。

修复：`EntityFairy` 的 `spawnArrow` 换成 `spawnDanmaku`，用 `EntityDanmaku` 直飞弹丸，
弹道解算与女仆 `fireDanmaku` 同一套（方向向量 → `shoot(vx,vy,vz,speed,0.5)`），
音效从 `ENTITY_ARROW_SHOOT` 换成 `ENTITY_SHULKER_SHOOT`，保留上游
「90% 瞄准单发 / 10% 三连扇形 30°」与难度伤害。

同时修掉一个会导致「妖精变成纯装饰」的缺陷：`EntityDanmaku#onImpact` 原本无条件
「玩家不受伤」（这是女仆弹幕的语义），但妖精弹幕的目标就是玩家与女仆。现按发射者分流：

- thrower 是 `EntityFairy` → 打玩家与女仆，不伤同类妖精；
- 其它（女仆御币）→ 不伤玩家、不伤同主人女仆。

新增门禁 `tools/verify_danmaku_entities.py`（18 断言），锁定三条链路都不得再出现
`new EntityTippedArrow`，并校验实体/渲染注册完整。

### 验证

- `gradle build --offline` 通过；Jar 内已含 `backgrounds/maid.png`、`EntityDanmaku`、`RenderDanmaku`。
- 全量门禁 **93 个脚本通过 / 0 失败 / 3 跳过**（跳过项同前：缺外部基线或需参数）。
- 本轮新增/改写：`verify_fairy_arm_rotation.py`（12/0）、`verify_danmaku_entities.py`（18/0）、
  `verify_advancements.py`（591/0，含新的 background 与 1.13+ id 契约）、
  `verify_fairy_render.py`（130/0，删掉错误的「Y/Z 必须取反」断言）、
  `verify_fairy.py` / `verify_fairy_combat.py`（改为断言 EntityDanmaku）。

### 诚实边界

- 本轮所有结论都建立在**真实崩溃日志 + 反编译字节码 + 真实 MatrixStack 计算**之上，
  不是推测；但**仍未在图形环境里亲眼验证**（沙箱无头环境无法启动 1.12.2 客户端，
  四种 EGL/GLX 组合均失败，详见 v176 附录）。
- 若 build177 仍有异常，请继续提供 `crash-reports/crash-*.txt` 与 `logs/latest.log`：
  现在每个修复点都有对应的日志锚点（`[TLM/diag] fairy arm ...` 会打印实际写入前的状态）。
