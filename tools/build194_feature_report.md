# TLM 2.0.0 build194 — 功能完善报告

> 用户：「有些功能还没完善好」。本轮排查出前几轮审计中记录的"有意未落地"功能差距，
> 落地最大缺口——**玩家可配置攻击目标类型**（对齐上游 AttackListData），
> 并顺手修完两个遗留 AI 缺陷与一个 addon 扩展点。

## 一、核心新功能：玩家可配置攻击目标类型

对照上游 26.1.2 `AttackListData` + `DefaultMonsterType` + `AttackTaskConfigGui`，
本地此前只有硬编码 IMob/反击判定，玩家无法让女仆攻击指定生物或忽略某类怪。本轮补齐：

| 组件 | 文件 | 说明 |
|---|---|---|
| 三档枚举 | `playbook/MonsterType26.java`（新增） | FRIENDLY / NEUTRAL / HOSTILE，含 parse() |
| 每女仆映射 | `EntityMaid` | `attackGroups`（实体 id→档位），NBT 子标签 `TLMAttackGroups` 持久化，随存档/胶片复活保留 |
| 判定接入 | `MaidCombatLogic.isValidTarget` | 放在所有硬性排除之后：FRIENDLY 强制不打、HOSTILE 即使非 IMob 也主动打、NEUTRAL/未配置走原逻辑 |
| 命令入口 | `command/CommandMaidAttack.java`（新增） | `/tlm attack`，无 GUI 环境下的等价配置 |

### 用法
```
/tlm attack entity          # 看着某实体，查它的 id（如 minecraft:zombie）
/tlm attack set <id> hostile|neutral|friendly   # 给当前女仆配置
/tlm attack list            # 查看当前女仆配置
/tlm attack clear <id>      # 移除某条配置
```
目标女仆选取：优先视线前方的自己的女仆，否则 8 格内自己最近的女仆。

### 行为
- `hostile`：即使不是 IMob（如自己驯养的羊、某 mod 中立怪）也主动攻击。
- `friendly`：即使是 IMob 也永不攻击，且会立刻放弃正在追的该类目标。
- 玩家 / 主人 / 队友 / `MaidNoAttack` 命名保护**不受配置绕过**（硬性排除在前）。
- 配置变更即时生效：清扫描时间戳，下一 tick 重扫。

## 二、遗留完善项

| 项 | 文件:位置 | 说明 |
|---|---|---|
| 恐慌提前收尾 | `MaidGoals.PanicGoal.canContinue` + `EntityMaid.triggerPanicStopTo` | 威胁死亡/消失时把剩余 120 tick 压到 20 tick 缓冲（保留短滞回防抽搐），不再对尸体狂奔 6 秒；对齐上游 MaidClearHurtTask |
| 载具下车修复 | `MaidVehicleFollow` | 去掉下车的 `distance<3` 门槛——主人下船走远后女仆不再永留船上随船漂移；20 tick 冷却仍防换座位抖动 |
| addon 饰品注册 | `BaubleManager.bind` 改 public | 附属可注册自定义饰品效果（继 build192 任务执行器注册后的第二个代码级 addon 入口） |

## 三、验证

- `compileJava`：BUILD SUCCESSFUL。
- 质量门禁（build193 建立的零侵入 `.qualitygate/`）：PMD P1(Blocker)=0；改动的 7 个文件 SpotBugs Blocker=0/Critical=0。
- 全量契约：95 PASS / 0 FAIL / 13 SKIP。
- 新增 `verify_attack_config_feature.py`：17 PASS / 0 FAIL。
- `verify_vehicle_follow.py` 更新以对齐新下车语义：32 PASS / 0 FAIL。
- 最终 jar 23:52 重建，确认含 `MonsterType26.class` / `CommandMaidAttack.class`。

## 四、addon 现状小结（回答此前的问题）

现在有 **3 条**可用扩展路径：
1. 模型包（`tlm_custom_pack/` 热加载 / `SkinPackManager.registry().register()`）；
2. 自定义任务执行器（`MaidTaskExecutors.register()`，build192）；
3. 自定义饰品（`BaubleManager.bind()`，本轮）。

仍缺：自定义事件、`FMLInterModComms`、完整 ILittleMaid 14 钩子注解发现（需较大改造，且上游多方块/ExtraBrain/LLM 系统本身未移植）。
