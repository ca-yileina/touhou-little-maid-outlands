# TLM 2.0.0 build192 — 女仆生物 AI 深度审计与修复报告

> 本轮任务：对照上游 26.1.2 深度排查并完善女仆生物 AI（用户：「这项非常影响游戏体验」），
> 并评估附属（addon）开发支持。审计基于三份上游对照报告 + 逐条源码验证，只采纳
> 有「文件:行号 + 上游对照 + 真实现象」的真实缺陷，过滤假阳性。

## 一、审计方法

- 三个并行审计流：①战斗/攻击欲望链路 ②感知/仲裁/跟随/工作/寻路 ③addon 扩展点。
- 上游对照基准：`/workspace/tlm-26.1.2-sources/extracted/`（26.1.2 反编译源码）。
- 每条候选缺陷均回到本工程源码逐行验证，确认「上游怎么做 / 本地差在哪 / 玩家能看到什么」后才修。
- 每修一项立即 `compileJava` + 跑相关契约，最后一轮全量契约与完整构建。

## 二、本轮落地修复（8 项，均已编译验证）

### A. 战斗 AI（探索流 ①）

| # | 级别 | 文件:行号 | 现象 | 修复 |
|---|------|-----------|------|------|
| 1 | P0 | `AttackTaskExecutor.java:278-284` | 远程弓箭有重力，10~14 格下坠打空，被误判「攻击欲望低」 | 对齐上游 `TaskBowAttack:115`：`arrow.setNoGravity(true)`，去掉粗略上抬补偿 |
| 2 | P0 | `EntityMaid.java:331,2229-2241` + `MaidCombatLogic.java:226` | 放弃不可达目标后立即重锁同一目标 →「撞墙-放弃-再撞墙」死循环，永远换不了目标 | 加 10 秒 UUID 黑名单 `abandonedTargets`/`isAbandonedTarget`，`forceAttackTargetRescan` 写入，索敌扫描过滤 |
| 3 | P1 | `MaidGoals.java:70,729-753` | 受伤攻击女仆每 ~3 秒站桩 1 秒清路径不还手（HealGoal 优先级 4 抢占战斗 5） | 真实回血本由 `tickAutoMeal()` 独立做，HealGoal 只是表现层：降到优先级 5 且声明在 CombatGoal 之后，移除 `clearPath()` |
| 4 | P2 | `MaidMovement.java:404-405` | `backAway` 零向量回退朝前（朝威胁）而非背离 | 对齐 `fleeFrom` 改为 `(+sin, -cos)` 背离方向 |

### B. 感知 / 仲裁 / 跟随 / 工作（探索流 ②）

| # | 级别 | 文件:行号 | 现象 | 修复 |
|---|------|-----------|------|------|
| 5 | P0 | `MaidGoals.java:640-712` | REST 时段没有女仆床/娱乐座位时，`RestGoal` 永久霸占 running，女仆站着一动不动，饿死漫游/在家进食 | 对齐上游 `MaidBrain` REST 层「无床则由随机走动接管」：新增 `noRestSpotUntil` 退避，无床无座时 40 tick 内不再占用调度器 |
| 6 | P1 | `MaidPerception.java:75-81` | 主人切旁观者到处飞时，女仆跟着坐标反复寻路/传送，画面鬼畜瞬移 | 对齐上游 `ownerStateConditions`：排除 `EntityPlayer.isSpectator()`（用模式匹配，因 owner 静态类型是 `EntityLivingBase`，直接调用不可编译） |

### C. 补修（本轮审计中新发现）

| # | 级别 | 文件:行号 | 现象 | 修复 |
|---|------|-----------|------|------|
| 7 | P3 | `MaidMovement.java:185-195` | `fleeFrom` 的 threat 重合 fallback 仍是朝前 `-sin/+cos`，与刚修的 backAway 和自身 else 分支方向相反 | 统一为背离 `(+sin, -cos)` |

### D. addon 扩展点（探索流 ③，见第四节）

| # | 文件:行号 | 改动 |
|---|-----------|------|
| 8 | `MaidTaskExecutors.java:95` | 新增 `public static synchronized boolean register(String, Supplier<MaidTaskExecutor>)`，允许附属注册自定义任务执行器；拒绝覆盖内置任务、拒绝非法 id/factory |

## 三、明确判定为「已实现 / 正常设计」未改动（避免误报）

- `MaidGoalScheduler.acquire()` 的「遇 running 即返回」：与上游 Brain 按优先级抢占语义等价，**不是** AI 不好的根因。
- 攻击活动的 WORK 门控：上游攻击行为也注入 `Activity.WORK`，默认日程 `MaidSchedule26.ALL` 恒为 WORK，门控不生效。
- 感知 5 tick 刷新：比上游 20/30 tick 更灵敏，不是「反应迟钝」。
- meleeCooldown 公式、`busyFighting` 判据对象、`withinHome` 先判家模式、BFS 可达性退化、打一下就跑、三套取模节流统一入口、妖精攻击：均为前轮已修真 bug，本轮确认到位。
- 索敌/让位半径 16 vs 上游 8（P2）：刻意保留「更主动护主」的本地手感，未改。
- 追击每 tick A* 重算（P2）：性能向，非正确性问题，未改。
- HazardGoal 周期饿死战斗（P3）：仅限下界岩浆地形，未改。
- REST/Heal 并行型目标的观察流讨论：本轮以「最小改动 + 不破坏战斗」为准落地上述方案。

## 四、附属（addon）开发支持评估

**结论：能做，但目前只有「模型包」一条路真正完整可用；代码级 addon 需补接口。本轮已补上第一个代码级入口。**

- ✅ **已可用**：模型包扩展——把 zip 丢进 `tlm_custom_pack/` 热加载，或代码调 `SkinPackManager.REGISTRY.register(pack)`。
- ✅ **本轮新增**：自定义任务执行器注册——`MaidTaskExecutors.register(taskId, factory)`（见 `MaidTaskExecutors.java:95`）。
- ⚠️ **规格层已有但未接线**：`LittleMaidAPI`（纯只读门面，无 register）、`ExtensionRegistry`、`MaidTaskBook`、`playbook/ExtensionPoints26`（14 个扩展点仅报数）。
- ❌ **仍缺**：自定义饰品注册（`BaubleManager.bind` 私有）、自定义 `MaidRegistryEvent`、`FMLInterModComms`、约 30 个可取消事件（上游 `api/event/*`）、ILittleMaid 注解发现机制。多方块 / ExtraBrain / LLM Tool 等上游系统本身未移植，无从扩展。

**第三方接入方式（当前可行）**：`@Mod(dependencies="required-after:touhou_little_maid")` 声明依赖顺序 → 在注册阶段调 `MaidTaskExecutors.register(...)` 或 `SkinPackManager.REGISTRY.register(...)`。

## 五、验证

- `compileJava`：BUILD SUCCESSFUL。
- 全量契约：**93 PASS / 0 FAIL / 13 SKIP**（SKIP 为需外部真机日志或历史基线的脚本）。
- 本轮新增契约 `verify_ai_dropin_fix.py`：**28 PASS / 0 FAIL**（固化 8 项修复中的可静态验证项）。
- 最终产物：`touhou_little_maid-2.0.0-outlands.jar`（23:17 重建，晚于全部源码修改）。

## 六、已知未落地（有意控制范围）

- P1「玩家指定攻击目标 / 忽略名单」：完整新功能（NBT 存储 + GUI + 类型判定），改动面大、风险高，不属「已有功能正确性缺陷」，记录为功能差距，本轮未落地。
- 远程武器前置与箭矢消耗、索敌半径对齐、追击 repath 节流、HazardGoal 例外：见第三节说明。
