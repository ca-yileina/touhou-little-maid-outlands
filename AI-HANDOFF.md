# AI 交接说明 · 当前 r39（2026-12-22）

> 这是当前唯一权威的接手入口。
>
> build 265 后按日期和修订号迭代，当前为 r39（2026-12-22），详见本文件 §0、`CHANGELOG.md` 与归档工作区的 `PROJECT-FACTS.json`（`validation.release_history`）。
>
> `00-先看我.md` / `01-现状与未完成事项.md` / `02-AI接手指南.md` / `03-当前主要问题清单.md` 仅保存在完整归档工作区，主体写于 build 253/264，长期背景和已证伪清单仍有参考价值；其中版本号、测试数字、待办状态以本文、`CHANGELOG.md` 与 `PROJECT-FACTS.json` 为准。

## 0. 当前交付（r39）速查

- **r39（当前）· 修复 r38 空手闸门过严导致的战斗变差**：主 jar **`3e61627569c400c031db759c1d05246fe85eb0cc674b9d567b76f66a897a8fd9`**（class major 69），JUnit **160/160**，`verify_all` **182/7/2**（7 为缺 PIL/numpy），`verify_r39_fixes` **16/0**、`verify_r38_fixes` **25/0**。
  1. **用户反馈**：「你修 r38 把女仆的战斗逻辑变差了，r37 就做的还不错」——r38 的 `ensureTaskWeapon` 要求主手正拿本任务理想武器，否则停战，拿剑的远程女仆/弓用坏的女仆全部站桩。
  2. **修复**：`MaidCombatLogic.ensureTaskWeapon` 改四层（理想武器在手→开战；背包有→换装开战；**主手有任意物品→开战，执行器 `canShoot=false` 退回近战**；真·空手→不索敌/不攻击/清目标）；新增只读 `canEngage` 替换苦力怕补刀/护主锁定里过严的 `hasTaskWeapon`。空手契约四处门控原样保留。
  3. **自检**：新增 case 54 `ranged_sword_falls_back_to_melee`（远程任务+主手剑+背包无弓，僵尸 HP 20→0 被打死），自检 53→55；case 53 空手不攻击保留。真机 **55/55 全过**（FD750，FLAT）。
  4. r38 的神龛闪烁/魂符/空手不攻击修复均保留未回退。
- **r38（回退点）· 神龛像素闪烁 + 魂符创造栏 + 空手不攻击**：主 jar **`2cd81ed0c106e404a145aae75e4a9efc7ebeeddaa36447b65f1d3efbc0e2098f`**（class major 69），JUnit **160/160**，`verify_all` **181/7/2**（7 为缺 PIL/numpy），`verify_r38_fixes` **25/0**、`verify_r36_display_tombstone` **54/0**。
  1. **神龛闪烁**：共面同向面片 z-fighting（屋顶两坡/屋脊 z 端面、内芯/外壳顶底、[2,3,2]/[0,3,0] 底面）；`models/block/shrine.json` 与 `gen_v90_block_fix.py` 错开 1~2/1000 格（`_Z_NUDGE`）。
  2. **魂符**：`MaidItems.configure` 对 `smart_slab_has_maid` 跳过 `setCreativeTab`（上游 InitCreativeTabs 只收录 EMPTY + INIT 两种）；仍注册。
  3. **空手不攻击**：`AttackTaskExecutor.isTaskWeapon` + `MaidCombatLogic.ensureTaskWeapon`（先从背包补武器，仍无则不索敌/不攻击/清目标），门控接入 tick 开头 / refreshAttackTarget / findAttackTarget / tryRefreshAttackTarget / MaidCreeperDefense.canFinish / MaidBrainAi 护主锁定。自检新增 case 53 `empty_hand_no_attack`（PASS）；近战用例补铁剑。
  4. 自检稳定性：arena 最低 y=5、follow_teleport 20 格、case37 x+0.25、`MaidAiSelfTest.isCompleted()` + AutoShot 等自检结束再截图。真机 53/54（唯一失败 `follow_preempts_work` 属 harness 偶发漂移项）。
- **r37 · 神龛屋顶/朝向 + 死亡坐标消息 + 远处方块消失**：主 jar **`4d0bd48aad458aa1991ed11caf00f0adcb0c1fd5c66a08c7f701cef028187d50`**（class major 69），JUnit **160/160**，`verify_all` **180/7/2**（7 为缺 PIL/numpy），`verify_r36_display_tombstone` **54/0**、`verify_bedrock_furniture_models` **48/0**。
  1. **神龛**：`models/block/shrine.json` 两片屋顶 z 轴旋转角取反（Bedrock 与 Java JSON 方向相反，旧版是中间低两侧高的 V 形蝴蝶顶；现为屋脊 23/16 居中最高、檐口向下，与上游编译几何逐角点一致；`gen_v90_block_fix.py` 已同步）；`blockstates/shrine.json` north=0/east=90/south=180/west=270（旧版 north/south 反了 180°）。
  2. **女仆死亡提示**：`MaidTombstones.sendDeathPosition` 的 `dim` 改命名空间 ID（`minecraft:overworld/the_nether/the_end`，模组维度 `mod:<slug>`，兜底 `dim:N`）；改为翻译键 `message.touhou_little_maid.tombstone.death_position`（中英均已补，灰色、仍受 showDeathMessages 控制）。
  3. **远处消失**：`isGlobalRenderer` 在 Outlands 无调用方 → 在 `TileEntityJoy` / `TileEntityMaidStorage` / `TileEntityMaidShrine` 覆写 `getRenderBoundingBox()`（放大到模型真实范围）与 `getMaxRenderDistanceSquared()=128²`（默认 64²）。
  4. 真机取证（FD750，flat + AI 自检 + 家具探针）：`r37-ai-05-shrine-front/06-shrine-back`（山形屋顶、朝向）、`r37-ai-04-far`（72 格仍可见）、`r37-ai-03-furniture`。日志 50 PASS / 1 FAIL（`creeper_no_launch` 偶发，与本轮无关）。`AutoShot` 新增 `teleportCamera`（客户端+服务端双写）。
- **r36 · 显示修复收尾 + 墓碑**：信标/稻草人 CUTOUT；书架/电脑/键盘 TESR Bedrock 3D；零食柜 root/full/half；家具四向 `BlockHorizontal`；御币 GUI 2D/手持 3D；墓碑全功能。jar `df41ccae1391e13b1d6e5ca87a54707bcb4b577bf619b7a3c5456701a9762a21`。详见 CHANGELOG r36 补记。
- **r35 · 女仆苦力怕处理推倒重构**：删除「苦力怕怕女仆」（`CreeperAvoidMaidGoal` / `MaidWorldEvents` / 主类注册）与旧 `BlastSense` / `MaidCreeperFuse` / `TLM_CREEPER_INTERCEPT` / 「攻击女仆不后撤」补丁。新增纯决策 `ai/CreeperDoctrine.java` + 实体层 `entity/ai/MaidCreeperDefense.java`，由 `MaidBrainAi.tickCreeperDefense()` 统一接线：
  - **先手清除**：未点燃且 12 格内苦力怕，战斗女仆索敌 `TargetScore.CREEPER_BONUS = 6`；远程对苦力怕保持 9/15 格缓冲边退边射（`AttackTaskExecutor.ranged`）。
  - **引信点燃**：近战能一刀砍死（够得着 + 伤害足够 + 挥击就绪 + 引信剩余 ≥ 4 tick）→ 不撤直接砍死；否则**所有女仆（含攻击任务）**挂起调度、放盾/取消拉弓、冲刺撤出杀伤圈（普通 7 / 高压 13），炸完/熄火恢复。
  - **护主**：主人处在已点燃苦力怕圈内且近战女仆 ≤3 格 → 战斗女仆优先把该苦力怕设为目标；不再用速度冲量踹飞（会瞬移），再自己撤离；主人安全时战斗女仆可锁定该苦力怕（远程圈外射杀）。
  - **近战 standoff**：对已点燃砍不死的苦力怕保持缓冲距离，不主动贴近。
  - **引信反射**：MCP/SRG 双名读 `timeSinceIgnited`/`fuseTime`（`field_70833_d`/`field_82225_f`），读不到按剩余 0（只撤离不补刀）。
  - 保留：8 格恐慌、`moveToEscape` 绕过家园围栏、`dodgeAwayFrom` 落点/兜底缩放、护主加权 9。JUnit **160/160**（28 类；`CreeperDoctrineTest` 16 + `TargetScoreTest` +1）；`verify_all` 本机 **179/7/2**；`verify_blast_dodge_r16` 69/0、`verify_creeper_intercept` 19/0，其余苦力怕门禁 37/42/30/17/27 全过；jar **`4832cfb7bc101118817d7d1c62b998d079a8dd5d0566a5f433c3c4fa30bda5fa`**（class major 69）。**真机 AI 自检（2026-12-21，硬件渲染 zink/Turnip）超平坦 53/53、真实地形 53/53 全过**：原 6 个苦力怕用例 + 新增 `creeper_no_launch`、`creeper_melee_kill`、`creeper_ranged_standoff`、`creeper_wild_terrain` 全过；真机调参 `SHOVE_IMPULSE=2.0`、节流 8 tick；自检 `direct_step_ground_safety` 深度 4→8。**未做**人工手动走位/多只苦力怕/狭窄地形/联机与视觉观感验收。
- **r34 · 撤销 r33 原版纹理覆盖（纠错）**：彻查**完整上游源码**（`参考-上游26.1.2/`，解自 26.1.2 sources jar）后确认——**上游 26.1.2 不替换原版 `experience_orb/experience_bottle/totem` 纹理**（snapshot jar 内 `assets/minecraft` png=0、无 `ReplaceXP*` 配置/代码、无 items 模型覆盖、无 orb 渲染 mixin）。那个好看的红球是 TLM 自有 **P 点实体 `EntityPowerPoint`**，我们 `RenderPowerPoint` 已**逐参数对齐上游**、`entity/power_point.png` **与上游逐字节相同**。r33 把原版绿经验球染红属**非上游行为**，r34 已删除该覆盖与 `verify_vanilla_texture_override.py`，恢复原版=上游。jar 回退到 **`fa09589bb14c…`（与 r32 逐字节一致）**，class major 69；JUnit **162/162**；verify_all **179/7/2**（较 r33 少 1=撤纹理门禁；7 项缺 PIL/numpy）。
  - 上一版遗留的门禁断裂（删精简参考树致 7 个上游锚定门禁红）仍由软链垫片修复：`upstream-26.1.2-reference→参考-上游26.1.2`、`…/src/main/java/com→com`。
  - **未启动客户端**：P 点红球观感需真机确认。
- 历史 r10–r33 见 `PROJECT-FACTS.json` `release_history` 与 `工程/CHANGELOG.md`（r33 已标〔勿用·被 r34 撤销〕）。
- 历史 r10–r32 见 `PROJECT-FACTS.json` `release_history` 与 `工程/CHANGELOG.md`。
- **旧（r26）· 苦力怕对齐上游**：攻击女仆 `isCombatTask→endBlastDodge` 不后撤、正面死磕（对齐上游 `IAttackTask.enablePanic=false`，把爆炸锁在女仆处而非基地）；引信后撤仅非攻击女仆；保留 `CreeperAvoidMaidGoal`（上游有）。
- **r25 · 苦力怕补刀接回**：r24 让女仆一见引信只会撤退、摘掉了 `canFinish`，结果半血苦力怕也跑掉→难打死且跑去炸基地地形。r25 恢复 `MaidCreeperFuse.canFinish` 并在 `MaidBrainAi` 引爆分支先判「能一刀带走就 `setAttackTarget` 砍死（不挂起），否则才撤」，加 `blastFuseSeenTick` 引信计时。叠加 r20「苦力怕躲女仆」→ 既清得掉又不易死、少炸地形。主 jar `2acadcc9dacb8bd34c71eed7bd1571b1d4ec1f25bad02494a68f8ab9efb6f0fa`，JUnit 150/150，verify_all 本机 173/7/2。

- 攻击女仆在苦力怕引信点燃时中止追击和蓄力，冲刺撤离并等待威胁解除。恢复挥臂计时，分开混合主副手的举物动作。（注：此为 r24 行为，r25 已在保留撤离的同时接回补刀）
- JDK 25 离线构建成功，JUnit 150/150。全量检查 180 项通过、0 项失败、2 项跳过。隔离客户端 49 项自检全部通过，新增 5 项在 r23 通过 1 项，r24 通过 5 项。
- 固定爆心的普通和高压测试均满血存活且没有传送。原生 BEDROCK 路径测了两个第三方模型，详见安装包验证目录的战斗与动画对照.md。未验证狭窄死角、多只同时引爆、第三方 GECKO 包或正式联机环境。
- 主 jar SHA-256 为 `74e7eefad9b61f14805978c149c3d70e3579c37c19a9c031cdec680e1e83653c`，class major 69。

- **r23** 修复清路后旧路径恢复、换目标沿用旧路线和斜行漏查岩浆块，优化跟随传送落点、卡住判断及重复寻路。
- JDK 25 离线构建成功，JUnit 150/150。全量检查 180 项通过、0 项失败、2 项跳过。隔离客户端 44 项 AI 自检，r22 通过 39 项，r23 全部通过。
- 同一地面路线失败后每 5 tick 可重试一次，连续请求最多多等 4 tick，换目标或移动到另一格立即重试。水面传送需要头部可呼吸。实测记录见安装包验证目录的寻路对照.md。未测试正式 HMCL、多人联机和大量女仆并发。
- 主 jar SHA-256 为 `59bb6697e649e891cdaaeb822970bab153dff990e7eb8f4642a153a343c280bb`，class major 69。

- **r22** 对照上游 BEDROCK 渲染，修复隐藏实体仍显示、附加骨骼角度和无条件摇头，改用渲染帧姿态。补强直走风险检查、近战射程边界和连续挥击。
- JDK 25 离线构建成功，JUnit 148/148。全量检查 180 项通过、0 项失败、2 项跳过。隔离硬件客户端 AI 自检 38/38，两个第三方 BEDROCK 包共 22 个模型完成三组展台截图。
- 直接编译上游读取器与几何类，使用轻量游戏接口适配器。两种姿态共 158,424 个第三方顶点，UV 差 0，坐标最大分量差 3.49e-6 格。详见工程 tools/bedrock_diff/r22.md 和安装包验证目录。Elaina 坐姿长裙可见腿部，原因待核对。尚未验证正式 HMCL 实例、上游同镜头画面或第三方 GECKO 包。
- 主 jar SHA-256 为 `e66c2a1aac3e4aa43be605ead85b2f8c016e42adbf42048bce19fb1baa1ca3fa`，class major 69。

- **r21** 补全猪和兔子的诱饵，修复豹猫在换人跟随和小幅转身时误受惊的问题。

- **r20**：恢复上游「苦力怕躲女仆」`CreeperAvoidMaidGoal`（EntityAIAvoidEntity<EntityMaid>,6/1.0/1.2）+ `MaidWorldEvents` 注册。诊断确认女仆大脑无 tick 延迟（近战 5 tick<上游 20 tick），上游几乎不炸靠的是苦力怕主动避让——r17 删了它才导致攻击女仆常同归于尽。女仆 8 格恐慌与 `MaidCreeperFuse`（仅非攻击女仆）保留。

- **r19 改动**（详见 `工程/CHANGELOG.md` r19，门禁 `tools/verify_r19_fixes.py` 33 项）：
  - **GECKO 转头**（`client/MaidGeoBatch.java`、`client/GeoRenderMaid.java`）：对齐上游 `GeckoMaidEntity.codeAnimation`，绘制时把 `headPitch`/`netHeadYaw`（取负：`-xRot` / `-相对头偏航`）临时叠加到 HEAD locator 骨骼（`Head`/`Head<数字>`）的 rotationX/Y，转完立即还原。此前 27 个内置 GECKO 模型待机/行走头全程朝前。
  - **GECKO Molang 头部变量轴/符号**（`client/MaidGeoModel.updateMolangContext`）：`query.head_x_rotation`/`query.head_y_rotation` 对轴，四变量取负对齐上游 `QueryBinding`/`YSMBinding`/`AnimatableEntity`（旧实现 `+pitch/+yaw` 且轴互换 → 头发/裙摆随视线动画反相）。
  - **`ysm.input_vertical/horizontal` 改位移投影**（同上）：`posX-prevPosX/posZ-prevPosZ` 对插值头部偏航投影（旧读 `moveForward/moveStrafing` 客户端恒 0）。
  - **无几何 BEDROCK/legacy 皮肤回退**（`client/MaidModelCatalog.java`）：按模型类型回退，BEDROCK 用首个内置 BEDROCK 几何（`defaultBedrockGeo`），不再统一回退 GECKO winefox 几何导致错位。
  - **GECKO GUI 预览适配**（`client/MaidPreview.java`、`client/MaidModelBounds.java`、`MaidGeoBatch`）：提交顶点时按 modelId 记录最高点/水平半径，`PreviewSizing.fit` 不再按 `(0,0)` 处理；高个模型预览不再裁头。
  - **表情气泡脱离模型缩放**（`client/GeoRenderMaid.java`）：两条路径都先弹矩阵再画，世界锚点 `y + s * anchor`；`tools/render/Probe.java` 期望同步（4.1125 / 3.4625）。
  - **坏几何兜底缓存**（`client/MaidGeoModel.java`）：`cachedFallback` 写入 `MODEL_CACHE`，`builtinGeoModel` 缓存 `nullModelFallback`，不再每帧重读盘解析。
  - **零缩放塌缩骨骼整棵子树跳过**（`MaidGeoBatch.collapsed`/`visitBone`）：动画 scale=0 隐藏的装饰件不再把气泡锚点顶高（如 `winefox_magical` 的 `witchcap3`）。
  - **AI 修复 11 条**：家模式回家改 `withinHome` 3D 同判据（`HomeGoal.outside`）；偷吃 `ApproachMemory<BlockPos>` 防不可达死锁；在家餐贴脸（`d<=REACH_SQ`）跳过 `canReach`；直走零进展自停改滚动窗口（每 30 tick 有进展就重置锚点）；偷吃/HomeMeal/OnHomeMeal 移除重复 `addMaidExperience(1)`（`applyJoy` 内部已加）；投射物被动举盾只对 `"attack"` 任务生效；`MaidTemptGoal.startExecuting` 记录起始 pitch/yaw；`HazardGoal.stop` 清路径 + 停直走；着火找水过滤 `withinHome + canReach`；引爆规避兜底距离 `max(6, clearRadius - current + 0.5)`；主人换乘载具先下旧车（`MaidVehicleFollow`）。
  - 测试：`MaidGeoBatchTest` +2（共 145/26 类）；门禁新增 `verify_r19_fixes`（33），更新 `verify_blast_dodge_r16`（45）、`verify_render_anchor`（22）、`verify_render_dispatch`（stub）与 `Probe.java`。
- **r18 改动**（详见 `工程/CHANGELOG.md` r18）：捡箭 SRG 反射（`inGround`/`field_70254_i`、`getArrowStack`/`func_184550_j`）；交互语音按 `soundFreq` 概率抑制（`MaidSoundCatalog.passesFrequency` + `MaidSoundPlayer`，环境音不重复抑制、`playPreview` 不过滤，节流按 `(女仆, 事件键)`）；`AutoShot` 反射补 SRG 名；测试 `SoundFreqTest`（3）、门禁 `verify_r18_fixes`（18）。
- **r17 已并入的三项上游对齐**（详见 `工程/CHANGELOG.md` r17）：
  - 寻路层家园边界同判据：`MaidWalkNodeProcessor.java:126` 家园屏蔽 `>` → `>=`，与 r15 `withinHome` 严格 `<` 及上游 `MaidNodeEvaluator:91` 同判据；`verify_home_scope.py` 加 `[A2]` 组 16→18。
  - 寻路层补查脚下(x,y-1,z)危险方块：`MaidWalkNodeProcessor.java:160` 附近；女仆站岩浆块/仙人掌顶不再主动踩上去（镜像上游 y-1 DAMAGING 传播）。运行时 `MaidPerception.checkHazard` / `MaidMovement.escapeHazard` 已补 down()，仅此前寻路层遗漏。
  - 弹幕 `DANMAKU_SCAN_RADIUS` 16 → 64（对齐上游 `MaidConfig.DANMAKU_RANGE`=64）+ multishot 自机狙档 `inaccuracy *= 5` 还原满散布；`verify_r17_audit_fixes.py`（7 项）固化。
- **r17 苦力怕战斗修正（重点）**： 引爆规避 +  原本对**所有**女仆硬挂起+剔除点燃目标 → 近战攻击女仆根本打不死苦力怕、还抛下岗位逃命（推翻 r7 攻击不恐慌设计，用户反馈「战斗越改越烂」）。修正： 引爆规避加 ， 删 isUntouchable 剔除；引爆规避**只对非攻击女仆自保**，攻击女仆正面作战。 同步契约 43→45。
- **有意不做**：garage_kit 拾取成就 —— `verify_achievement_hooks.py` 契约明确 `PICKUP_GARAGE_KIT` 属"占位方块玩家拿不到"的有意未埋点集合（同 `ALL_NETHERITE_EQUIPMENT / CHANGE_MAID_SOUND / TAMED_MAID_FROM_STRUCTURE / REBORN_MAID`），子代理审计曾误报为 bug，撤回。
- **r17 改动**，详见 `工程/CHANGELOG.md` 的 r17 条目：
  - **移除「苦力怕躲女仆」**：删除 `entity/ai/CreeperAvoidMaidGoal.java`、`event/MaidWorldEvents.java` 及主类注册。那是原版苦力怕躲猫/豹猫的逻辑（`EntityCreeper` 构造器 `EntityAIAvoidEntity<EntityOcelot>(6.0F, 1.0D, 1.2D)`）被移植到女仆身上；用户确认不要。**苦力怕回到原版：只躲猫/豹猫**。女仆自己的苦力怕应对保留（8 格恐慌逃跑 + r16 引信规避 `MaidCreeperFuse`）。
  - **动物跟随拿着诱饵的女仆**（新 `entity/ai/MaidTemptGoal.java`、`event/MaidAnimalEvents.java`、纯判定 `ai/TemptFollow.java`，`TemptFollowTest` 3 用例）：对齐上游 `EntityJoinWorldEvent.onAnimalJoinWorld`。1.12.2 在服务端实体加入世界时找动物已有的 `EntityAITempt`，反射读速度/诱饵物品/受惊标记（MCP 与 SRG 名都试），同优先级补挂 `MaidTemptGoal`；原版 `EntityAITempt` 保留（玩家引诱不变）。
  - **自愈进食门控对齐上游**：`MaidGoals.HealGoal.canUse` 补 `if (!maid.taskEnableEating()) return false;`（上游 `MaidHealSelfTask` 同款），避免禁用进食的任务借 `HealGoal.start()` 直接吃背包食物。
- **未闭环**：正式 HMCL 环境仍需确认。P0「部分 GECKO 模型只显示一部分」已闭合两条静态可证路径（r15 换肤竞态、r16 作者纯色面），仍无真机案例；若真机仍有缺件，需要具体模型名 + 截图。

## 1. 当前交付物与仓库

> 当前交付为 **r39（2026-12-22）**，回退点为 r38。源码已同步到 GitHub 仓库，本地归档同时保留完整源码快照与安装包。

- **GitHub 仓库**：`https://github.com/ca-yileina/touhou-little-maid-outlands`（Public，`main` 分支）。当前源码对应 r39，含 MIT 许可、CI 修复与更新后的 README/交接口径。
- **主模组 jar**：`touhou_little_maid-2.0.0-outlands.jar`，SHA-256 `3e61627569c400c031db759c1d05246fe85eb0cc674b9d567b76f66a897a8fd9`（class major 69）。
- **必需前置**：`libs/SauriaLib-3.2.0-outlands-test.jar`（modid `geckolib3`，缺它主模组不加载；SHA-256 `d0b664e6f80c92b848eb336e6cbde5bde0fd5fdbce93c555736bc29c1de65989`）。
- **源码快照**：`02-源码包/TLM-2.0.0-outlands-2026-12-22-r39-src.zip`（顶层 `工程/` + `r39说明.txt`；SHA-256 见同名 `.zip.sha256`，`b5110e44…`）。
- **安装包**：`03-安装包/TLM-2.0.0-outlands-2026-12-22-r39/`（`mods/` 两个 jar + `LICENSE.md` + `安装说明.txt` + `验证/` + `SHA256SUMS.txt`，并归档同名 `.zip`）；r38/r37/r36/r35/r34/r31 保留为回退点。
- **完整归档源码树**：`02-源码包/TLM-2.0.0-outlands-2026-12-15-r7-src/`（目录名 r7 为历史原因，内容已同步 r39；附 `参考-上游26.1.2/` 与 `参考-上游26.1.2-完整jar/`，不进源码 zip）。
- **离线依赖**：`TLM-check.edDUUK/pinned-libs/` 与 `~/.gradle/caches/unimined/maven`，构建必需，勿删。
- **CI 产物**：GitHub Actions 每次 push 自动构建，Artifacts 下载 `TLM-2.0.0-outlands-<sha>`。

## 2. 环境与构建

- JDK 25（Java 25.0.5.1+2）：原归档环境 `/home/Gold/Music/tools/jdk-25.0.5.1+2`（不在默认 `PATH` 上，`javap` / `javac` 也在该目录）。
- Gradle：仓库用 Gradle 9.8.2 Wrapper（CI 走 Wrapper）；本机缓存有 `/home/Gold/.gradle/wrapper/dists/gradle-9.9.2-bin/*/gradle-9.9.2/bin/gradle`，离线构建常直接用它。
- 离线 init 脚本：`tools/offline-gradle-init.gradle`（读取 `TLM_PINNED_LIBS` / `TLM_UNIMINED_MAVEN`，本地 maven 只有 jar，必须 `metadataSources { artifact() }`）。
- 构建命令（仓库根目录，本机离线示例）：

```bash
export JAVA_HOME=/home/Gold/Music/tools/jdk-25.0.5.1+2
export PATH=$JAVA_HOME/bin:$PATH      # 两条分开写；写在同一条 export 里 $JAVA_HOME 还是旧值
export TLM_PINNED_LIBS=/home/Gold/Pictures/TLM-check.edDUUK/pinned-libs
export TLM_UNIMINED_MAVEN=/home/Gold/.gradle/caches/unimined/maven
/home/Gold/.gradle/wrapper/dists/gradle-9.9.2-bin/cb7omuct70ooawtutvwv54t0p/gradle-9.9.2/bin/gradle \
  --offline --no-daemon --rerun-tasks \
  --init-script tools/offline-gradle-init.gradle jar test
# 或在联网/CI 环境：./gradlew clean build
```

产物：`build/libs/touhou_little_maid-2.0.0-outlands.jar`（class major 69）。

> CI（`GITHUB_ACTIONS=true`）会跳过 `nexus.jsdu.cn` 与阿里云镜像；本机默认使用国内镜像，设置 `TLM_NO_CN_MIRROR=1` 可关闭。若 Gradle 报离线缓存缺失，先确认 init 脚本生效；不要删除 `TLM-check.edDUUK/pinned-libs`。

## 3. 当前验证状态（r39）

- 构建：JDK 25 离线 `gradle jar test` BUILD SUCCESSFUL，class major 69。
- JUnit：**160/160**（0 失败 / 0 错误 / 0 跳过）。
- 全量门禁：`python3 tools/verify_all.py` → **182 PASS / 7 FAIL / 2 SKIP**；7 项 FAIL 均为本机缺少 Pillow/numpy 的环境项，无代码回归。
- 专项门禁：`verify_r39_fixes` **16/0**、`verify_r38_fixes` **25/0**、`verify_r36_display_tombstone` **54/0**、`verify_bedrock_furniture_models` **48/0**。
- 真机 AI 自检（FD750 硬件渲染，FLAT 世界，`TLM_AI_SELFTEST=1`）：**55/55 全过**；case 54 `ranged_sword_falls_back_to_melee` 用铁剑近战退路击杀僵尸、case 53 空手不攻击均 PASS。详见 `03-安装包/TLM-2.0.0-outlands-2026-12-22-r39/验证/`。
- CI：`.github/workflows/build.yml` 在 r39 同步后构建通过，产物可从 Actions Artifacts 下载。

## 4. build 265 时代改动（历史，详见 `CHANGELOG.md`）

1. **女仆 AI 对齐上游**：水中行为（`MaidWater` 正交层、`WATER_SWIMMING`）；按上游重做苦力怕处理（8 格威胁记忆、家园半径逃跑、同乘载具规则；其中「苦力怕躲女仆」`CreeperAvoidMaidGoal` 已在 r17 按用户要求移除）；REST/Joy 分层；进食黑名单与任务 `enableEating`；雪球主/副手；引雷三叉戟 6 格内不掷、远程射程 48/64/64/48；家模式岗位中心与越界清理；`isRideable` 载具门控。
2. **Patchouli 手册联动**：主界面第 0 位「任务手册」按钮；`OpenPatchouliBookEvent` + 零硬依赖反射打开默认手册；缺 Patchouli 提示页与首次登录聊天提示；创造栏/配方修复（`memorizable_gensokyo` Forge 1.12.2 格式）；78 页 `altar_recipe` → `spotlight`、2 页内联 `multiblock` → `text`。
3. **装备背包渲染**：
   - 原生 BEDROCK 无定位骨骼分支：恢复上游 `translate(0, -0.5, 0.25)`（旧误写 `+0.45` 把三档背包推到脚底/地下）。
   - GECKO 分支：改用 `BackpackLocator` 骨骼链矩阵挂载，不忽略定位骨骼。
   - **最新一轮（真机截图反馈）**：上一版 GECKO 背包纵向换算误写为 `translate(0, -1, 0.25)`，比上游低 8px（0.5 格，世界约 0.325 格）。已按上游 `translate(0, 1, 0.25) + rotate Z 180°` 作用于 `simplebedrockmodel` y-down 网格（`y_v = 24px - y_json`）换算为本地 y-up 网格的 `translate(0, -0.5, 0.25)`；`BackpackLocator` 骨骼链/无 locator 行为/BEDROCK 路径不变。winefox 大包落点由 13..28.4px 修正为 21..36.4px。
4. **运行时 bug 修复（2026-12-17/18）**：创造模式放扫帚不再消耗物品（`placeBroom` 创造门控）；P 点 HUD 登录时补初始同步（重进显示 0 已修，`MaidPower.syncToClient` 提前同步）；岩浆退避修复（`HazardGoal.stop` 取 max，不覆盖 tick 的 40tick 判定）。以上均有专项门禁覆盖（见第 3 节）。

## 4.5 r9–r14 增量改动（女仆 AI 主线，逐版日志见 `PROJECT-FACTS.json` → `release_history`）

1. **r10 · 本地 Brain 等价层**：`ai/MaidBrainEngine` 活动状态机 v49，把上游 26.1 Brain「按日程切 Activity + 恐慌抢占」本地化；此前 `BrainWiring26` 的 41 条行为/12 记忆/4 传感器无人执行、真正行为写死在 `MaidBrainAi` if/else，现交由 `entity/ai/MaidGoalScheduler` 执行。待机注视按权重随机选主人/其它女仆/狼/猫/鹦鹉或发呆（`IdleLookChoicesTest`），闭环 `04` 清单 §3.2。
2. **r11 · 接近记忆**：`ai/ApproachMemory` 按实际追踪帧数判断接近进展，目标键用不可变坐标/UUID、不持有世界/实体引用；覆盖九类工作任务与拾取。
3. **r12 · 多女仆目标预约**：`ai/TargetClaims` 单世界服务端主线程，每只女仆只预约一个目标、续期按时间排序。
4. **r13 · 战斗记忆**：`ai/CombatMemory` 战斗事件按来源实体年龄计时、追击预算只在执行战斗帧内推进；威胁切换、追击退出、骑乘战斗、射线友军检查。
5. **r14 · 挡线换敌 + 骑乘动作 + 纹理状态恢复**：`ai/ShotMemory` 首次被友军挡线后才定期复查、据此换敌；`entity/RidePose` 只选资源中存在的骑乘动作、无则回落基础动作；`client/MaidRenderState` 进出装备层保存/恢复 texture2D/blend/alpha/offset 并归一化 quad 绕序。

**证据层级**：以上均为编译 / JUnit / 静态契约 / 行为仿真门禁证据，**全部未启动客户端**。

## 4.6 r15–r19 增量改动

1. **r15 · 近战触及 / 家园边界 / 换肤竞态**：`MaidCombatLogic.MELEE_REACH` 3.0 → 2.0（上游 `InitAttribute.java:77` 女仆 `ENTITY_INTERACTION_RANGE`=2），近战判定与 `MaidPerception.withinHome` 改严格 `<`；`SkinTextureBinder.invalidate()` 延迟删除前过滤已重绑的同名纹理（闭合「后台失效 + 渲染线程同名重绑」竞态，是模型灰白/缺件的一条可复现路径）。
2. **r16 · 女仆引爆规避**（`entity/ai/MaidCreeperFuse.java` + `ai/BlastSense.java`，接线在 `MaidBrainAi.updateTask` 2.55 层）：1.12.2 的 `EntityAICreeperSwell` 只看苦力怕自己的目标（通常是玩家）是否贴近 3 格，女仆贴脸挥剑会被一起炸死（实机日志两次「女仆被爬行者炸死了」）；上游 26.1 只做了「苦力怕躲女仆」。现在引信点燃（`getCreeperState()==1`）且女仆在杀伤圈内（普通 6 格 / 高压 12 格，留 1 格余量）时挂起调度器、放下举盾/拉弓、离开坐姿，背离冲量 + 1.3 倍速撤离到圈外；引信结束或出圈即恢复。
   - **能秒杀就不跑**：近战任务、工作时段、够得着、看得见、冷却就绪、一刀致死、引信剩余 ≥ 4 tick 时把目标切到这只苦力怕交给正常战斗结算。
   - **索敌**不再锁定引信点燃中的苦力怕（`MaidCombatLogic.scanVisible`）。
   - **撤离不受家模式围栏约束**：`MaidMovement.moveTo` 在家模式下拒绝一切指向家园外的目标（含直走兜底），守家女仆会被拦在杀伤圈里；新入口 `moveToEscape` 只跳过围栏，与 `moveTo` 共用 `moveToUnchecked`（先寻路、失败才直走、零进展自停）。撤离期间跳过目标仲裁与 `enforceHomeBoundary`；结束后 HOME 目标领回岗位。
3. **r16 · 护主加权**（`ai/TargetScore.java`）：此刻正把主人 / 同主人女仆当攻击目标的怪在 `scanVisible` 评分里 −9，敌对加权 −4 不变。
4. **r16 · 工作任务对齐上游**（`tools/verify_task_parity_r16.py` 逐条附上游证据）：去掉误加的 `mobGriefing` 整体门控（上游零引用；改为逐格 `Block.canEntityDestroy` + `LivingDestroyBlockEvent`，新 `entity/task/MaidBlockAccess.java`）；扫雪没铲子也清雪（上游 `TaskSnow.harvest`）；收割 / 播种 / 清雪后挥主手；割草补 `Blocks.DEADBUSH`；无弹药魔法箭 `pickupStatus = DISALLOWED`（原为无限刷箭）；弹幕大扇 16 → 32 发。
5. **r16 · GECKO 纯色面渲染修复**（`client/MaidGeoBatch.java`、`client/GeoCompat.java`）：同一个 `uv_size:[0,0]` 写法在上游两条渲染链里语义相反 —— BEDROCK（simplebedrockmodel `BedrockCubePerFace.fillUV`）设 `emptyFacesMask` 跳过；GECKO（vendored geckolib3 `GeoMesh.Builder.addCube`）只要 `FaceUv` 非 null 就照画。r15 的 `MaidGeoBatch.emit` 把所有「四角同 UV」的面当缺面占位丢掉：内置 `assets/geckolib/geo` 有 1985 个作者纯色面，444 个落在不透明像素上（`winefox_tactics` 424，`winefox` / `winefox_blue` / `winefox_matured` / `winefox_nine_tailed` 各 2–4 个，是弓的背面等）。现在 `isFillFace` 只隐藏「uv 与 uv_size 都在原点」的占位；`GeoCompat.settleFlatFaces` 把 GECKO 模型的作者零尺寸面采样点挪到像素中心、把 BEDROCK 来源的改写成占位（与原生引擎一致）。新规则对 GECKO 模型只会多画面、不会少画面。**`04` 清单 §5 第 2 条的 `uv_size=0`「已证伪」只对 BEDROCK 成立。**

6. **r17 · 移除苦力怕躲女仆 + 动物跟随拿食物的女仆 + 自愈进食门控**：删 `CreeperAvoidMaidGoal` / `MaidWorldEvents` 及注册（原版猫对苦力怕的逻辑不再移植到女仆；苦力怕只躲猫/豹猫；女仆的恐慌逃离与 `MaidCreeperFuse` 保留）。新 `entity/ai/MaidTemptGoal.java` + `event/MaidAnimalEvents.java` + `ai/TemptFollow.java`：动物跟随拿着诱饵的女仆（对齐上游 `EntityJoinWorldEvent.onAnimalJoinWorld`）。`MaidGoals.HealGoal.canUse` 补 `taskEnableEating()` 门控（上游 `MaidHealSelfTask` 同款）。

7. **r18 · 捡箭反射修复 + 语音频率抑制**：`MaidItemPickup` 的 `inGround` / `getArrowStack` 反射补 SRG 名（`field_70254_i` / `func_184550_j`）；`MaidSoundCatalog.passesFrequency` + `MaidSoundPlayer.play` 对非环境音按 `soundFreq` 概率抑制（0% 静音），节流改为按 `(女仆, 事件键)` 计时；`AutoShot` 页签反射补 SRG 名。

8. **r19 · 渲染管线对齐 + AI 审阅修复**：GECKO 模型按上游 `GeckoMaidEntity.codeAnimation` 给 HEAD locator 骨骼叠加 `-xRot`/`-相对头偏航`（此前头全程固定朝前）；`updateMolangContext` 的 `query.head_x/y_rotation` 对轴、四头部变量取负对齐上游，`ysm.input_*` 改位移投影（旧读恒 0 的 `moveForward/moveStrafing`）；无几何 BEDROCK 皮肤按类型回退 `defaultBedrockGeo`（不再错用 GECKO winefox 几何）；GECKO GUI 预览用顶点记录的真实包围盒参与 `PreviewSizing.fit`；表情气泡脱离模型缩放矩阵（世界锚点 `y + s*anchor`）；坏几何兜底写入 `MODEL_CACHE`；零缩放塌缩骨骼整棵子树跳过不计入最高点。AI：家模式 `HomeGoal.outside` 用 `withinHome` 3D；偷吃 `ApproachMemory<BlockPos>` 防不可达死锁；在家餐贴脸跳过 `canReach`；直走零进展滚动窗口；去重三处经验；被动举盾仅 `"attack"` 任务；`MaidTemptGoal` 起始记录 pitch/yaw；`HazardGoal.stop` 清路径；着火找水判 `withinHome+canReach`；引爆兜底距离 `max(6, clearRadius - current + 0.5)`；换乘载具先下旧车。

**证据层级**：以上均为编译 / JUnit / 静态契约 / 行为仿真门禁证据，**全部未启动客户端**。

## 4.7 r21 动物跟随

- 补全猪和兔子的诱饵，修复豹猫在换人跟随和小幅转身时误受惊的问题。保留玩家引诱和 r20 的苦力怕避让。
- 上游 26.1.2 的 `onAnimalJoinWorld` 读取首个 `TemptGoal`。本机 1.12.2 字节码显示 `EntityPig` 用两条 `EntityAITempt` 分别登记钓竿和食物，`EntityRabbit` 用三条分别登记胡萝卜、金胡萝卜和蒲公英。`MaidAnimalEvents` 遍历全部规则，仅合并优先级、速度与受惊标记相同的诱饵。合并后只需一次目标搜索。
- `MaidTemptGoal` 换目标时重新记录位置和朝向。保留本地 1.12.2 的转向受惊规则，偏航按最短角差判断，179° 到 −179° 只转了 2°。同一目标突然移动仍会触发受惊。
- `tools/verify_animal_follow.py` 用游戏接口替身运行真实事件与目标代码。12 项中 r20 失败 5 项，r21 全部通过。新增 `TemptFollowTest` 角度边界用例。
- JDK 25 离线构建成功，JUnit 146/146。全量检查 180 项通过、0 项失败、2 项跳过。未启动客户端。主 jar SHA-256 `768ac790ea6a4236c6bb42bb3c2f6575ccd0bf953e4fb705ba236ed316785f1e`。

## 5. 仍未解决 / 接手后下一步

1. **P0：部分 GECKO 模型只显示一部分（build 254 遗留）** — 已闭合两条静态可证的路径（r15 换肤延迟删除竞态、r16 作者纯色面被丢弃），但仍无真机复现对照。下一步向用户拿具体案例：截图、模型 id / 资源包名、`latest.log` 中 `[TLM/dispatch]` / `[TLM/gecko]` / `[TLM/native]` / `[TLM/uv]` 行与 GPU 驱动信息；拿到之前不要凭猜测改渲染代码（v88/v94/v203 的盲改都把问题弄得更糟）。
2. **仍待人工/真机确认**：r35–r39 的自动化真机 AI 自检已在 FLAT 世界全过（r39 55/55），但人工走位、家具/神龛/墓碑视觉观感、狭窄地形、多只苦力怕、正式联机与第三方模型包仍待验收；r36–r39 的家具 3D/TESR、墓碑、死亡坐标消息、空手与战斗退路也需要实机逐项目视确认。不要在报告中写成全部已通过。
3. **功能缺口（与上游对齐但尚未移植）**：AI 非 1:1 复刻（Brain/Sensor 无 1.12.2 对应设施）；水下只做强制上浮，缺 BFS 寻路与水肺判定；野餐垫与餐食系统、可偷吃方块标签体系未移植（仅原版蛋糕）；无 POI 管理器；GUI 近似实现；Bedrock `.animation_controllers.json` Molang 未实现。
4. **已知有意保留的本地差异**（见归档 `03-当前主要问题清单.md` 顶部）：小号非硬传送、远程无箭矢回落、妖精视线/40tick 放弃、扫帚手感参数、信标简化、剪毛自动吸取、椅子判定等，不要当成 bug 盲改。
5. 改动流程：仓库已 git 化，先 `git status` 确认干净并跑 `python3 tools/verify_all.py` 记录基线 → 改代码并补专项门禁 → 构建 / JUnit / 全量门禁 → 更新 `CHANGELOG.md` / `AI-HANDOFF.md` / 归档 `PROJECT-FACTS.json` 与 `00-工作区导览.md`，必要时重建源码与安装包并刷新 `SHA256SUMS.txt` → commit 并 push `main`。

## 6. 常见坑（已踩过）

- 硬约束：JDK 25、class major 69、Outlands/Cleanroom；JDK 8 / `--release 8` 都不可用。
- **苦力怕策略多次翻转**：r20/r26 曾恢复「苦力怕躲女仆」，r35 已按用户要求彻底删除 `CreeperAvoidMaidGoal` / `MaidWorldEvents` 与旧 `BlastSense` / `MaidCreeperFuse`，现行为是 `CreeperDoctrine` + `MaidCreeperDefense`；旧记录仅作历史。
- **战斗门控**：r38 引入「空手不攻击」，r39 修正过严门控（主手有任意物品即开战并允许近战退路）；改战斗前先看 `verify_r39_fixes.py` 与 `verify_r38_fixes.py`。
- GECKO 永不走原生引擎：`RenderMaidNative` 对 GECKO 不支持；分派入口 `GeoRenderMaid`。
- **上游参照目录有四部分**：归档 `参考-上游26.1.2/src/main/java`（TLM 源码 + vendored `geckolib3`）、`com/`（`simplebedrockmodel` 库源码）、`data/`、`assets/`（裁剪）。查「上游怎么做」必须全树 grep：`BedrockCubePerFace.emptyFacesMask` 只在 `com/` 与 `src/main/java/…/simplebedrockmodel/` 下，只搜 TLM 包会得出「上游没有」的错误结论。
- **`uv_size:[0,0]` 在两条上游渲染链里语义相反**（BEDROCK 跳过、GECKO 照画）。改任何一侧面处理前先分清模型类型，见 `tools/verify_flat_face_r16.py`。
- 单测类路径上没有 Minecraft 类，也没有 log4j：带 MC 类型字段的 SauriaLib 类（如 `GeoQuad`）在 JUnit 里构造不了，纯逻辑要抽成不依赖它们的方法（`MaidGeoBatch.isFillFace(GeoVertex[])`、`GeoCompat` 的 logger 用延迟 holder）。
- `LayerMaidEquipment` 的矩阵链来源是 SauriaLib `GeoBone`，与上游 `GeoModelStateExtractor` 的绝对 pivot/镜像语义不同；背包/手持物 y-up 符号必须按本地空间推导，不能直接照抄上游 y-down 数字。
- 背包网格加载路径不同：本地 `BackpackModels` 用 SauriaLib `GeoModelLoader`（y-up、x 镜像）；上游 `SimpleBedrockEntityModel` 是 vanilla y-down、未镜像，所以上游 `Z180 + translate(0,1,0.25)` 对应本地 `translate(0,-0.5,0.25)` 且不能旋转。
- `参考-Java8Forge版/` 是更早的本地快照，不是官方 Forge，也不作为基准；已随旧交接包清理，判断标准始终是 `参考-上游26.1.2/`。
- 玩家可见文本必须 `TextComponentTranslation` + `zh_cn.lang`/`en_us.lang` 双语键；改完跑 `python3 tools/verify_lang_coverage.py`。
- 哈希不要手抄进文档：写完用脚本对 `03-安装包/*/SHA256SUMS.txt` 逐个核对。

## 7. 关键文件地图

- 渲染分派：`client/GeoRenderMaid.java`、`client/RenderMaidNative.java`、`client/NativeEquipmentLayer.java`
- 装备/背包：`client/LayerMaidEquipment.java`（GECKO/GEO）、`client/NativeEquipmentLayer.java`（BEDROCK 原生）、`client/MaidGeoBatch.java`、`client/MaidRenderState.java`
- 模型/目录：`client/MaidGeoModel.java`、`client/GeoCompat.java`、`client/MaidModelCatalog.java`；原生引擎 `client/bedrock/BedrockNativeModel.java`（逐行复刻上游 simplebedrockmodel）
- 家具/TESR：`block/TileEntityJoy.java`、`block/TileEntityMaidStorage.java`、`block/TileEntityMaidShrine.java`、`client/RenderJoyDecor.java`、`client/RenderTombstone.java`、`entity/EntityTombstone.java`
- 资源：`src/main/resources/assets/geckolib/`（约 37 MB 模型/动画，不可删）、`assets/touhou_little_maid/`
- AI：`entity/ai/`、`entity/task/`、`ai/`、`playbook/MaidConfigData26.java`；当前主改：`entity/MaidBrainAi.java`、`entity/ai/MaidGoalScheduler.java`、`entity/ai/MaidCombatLogic.java`、`entity/ai/MaidCreeperDefense.java`、`ai/CreeperDoctrine.java`、`ai/MaidBrainEngine.java`、`ai/ApproachMemory.java`、`ai/TargetClaims.java`、`ai/CombatMemory.java`、`ai/ShotMemory.java`、`ai/TargetScore.java`、`ai/TemptFollow.java`、`entity/RidePose.java`、`entity/ai/MaidMovement.java`、`entity/task/MaidBlockAccess.java`、`event/MaidAnimalEvents.java`（旧 `BlastSense` / `MaidCreeperFuse` / `MaidCreeperFuse` 已在 r35 删除）
- 手册：`api/event/client/OpenPatchouliBookEvent.java`、`compat/patchouli/`、`client/gui/PatchouliWarningScreen.java`、`client/event/PlayerLoggedInNotice.java`
- 门禁：`tools/verify_all.py`、`tools/verify_*`；近期专项 `verify_r39_fixes.py`、`verify_r38_fixes.py`、`verify_r36_display_tombstone.py`、`verify_bedrock_furniture_models.py`、`verify_blast_dodge_r16.py`、`verify_task_parity_r16.py`、`verify_flat_face_r16.py`、`verify_ai_r17.py`、`verify_r17_audit_fixes.py`、`verify_r18_fixes.py`、`verify_r19_fixes.py`
- 上游参照：归档工作区 `参考-上游26.1.2/`（版本 26.1.2）；历史变更：`CHANGELOG.md`
