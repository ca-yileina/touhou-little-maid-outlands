> 当前交付为 **r52（2026-12-27）**，主 jar `78acc1f6…`（class major 69；JUnit 260/260；verify_all 192/7/2；祭坛破坏粒子按原方块、创造栏去重双手册、三页签对齐上游，含 r51 显示名/死亡提示修复）。build 265 及 r10–r51 为历史基线，权威版本号、哈希与测试数以 `CHANGELOG.md`、`AI-HANDOFF.md` 为准。

# AGENTS.md — 工程入口

Touhou Little Maid 26.1.2 → Minecraft 1.12.2 / Outlands 回移植工程。

接手先读：`README.md`（构建/安装）→ `AI-HANDOFF.md`（当前交付与历史）→ `CHANGELOG.md`（逐版改动）→ `HANDOVER.md` / `SOURCE-GUIDE.md`（架构细节）；`交接文档.md` 记录构建、架构与验证约定。历史版本与测试数字统一以 `CHANGELOG.md` / `PROJECT-FACTS.json` 为准。

## 工程内立即遵守

- **JDK 25** 是硬要求，产物 class major **69**；不要 `--release 8`、不要引入 JDK 8。
- 本目录是 git 仓库（`main` 分支，对应 GitHub `ca-yileina/touhou-little-maid-outlands`）。改前先 `git status` 确认干净，每轮一个 commit，改前不要假设能随意覆盖。
- 硬前置 `libs/SauriaLib-3.2.0-outlands-test.jar`（modid `geckolib3`），缺它主模组不加载。
- 判断对错的唯一标准是上游 26.1.2；旧 Java8 Forge 参考版已删除，不作基准。本仓库不附带上游源码，归档工作区的 `参考-上游26.1.2/` 或自行拉取 26.1.2 源码可作对照。
- **GECKO 永不走原生路径**，分派入口是 `client/GeoRenderMaid.java`。
- 不要重试已证伪的改法：handPose 大偏移、薄片 cull、cube 级旋转、`uv_size=0`、负 UV、raw-rot。详见 `HANDOVER.md` 与 `AI-HANDOFF.md` 的「常见坑」。
- 改代码前先跑 `python3 tools/verify_all.py` 记录基线；**静态断言不等于真机通过**。离线构建用 `tools/offline-gradle-init.gradle`（`TLM_PINNED_LIBS` + `TLM_UNIMINED_MAVEN`，依赖 `metadataSources { artifact() }`）。
- CI（GitHub Actions）默认跳过国内镜像，使用官方仓库；本地默认使用国内镜像，设置 `TLM_NO_CN_MIRROR=1` 可关闭。
- 玩家可见文本一律走 `TextComponentTranslation` + `zh_cn.lang` / `en_us.lang` 双语键；改完跑 `python3 tools/verify_lang_coverage.py`。
- 当前 r40 战斗口径：用户明确战斗逻辑**不盲抄上游**（上游 `0.2/0.5` 远程走位本身有缺陷，以玩家实战体验与真机自检为准）。核心为纯决策 `ai/CombatPolicy`（WORK 主动、非 WORK 反应式自卫/护主与起身、目标迟滞与跟队归位）+ `ai/CombatPositioning`（距离保持带/安全侧移）+ `ai/WeaponCadence`。r39 的 `ensureTaskWeapon` 四层（含主手非空近战退路）与「真空手不攻击」、`canEngage` 只读语义、r35 苦力怕骨架（无躲女仆、无踹飞）继续保留；门禁 `tools/verify_r40_combat.py`（30/0）与 `verify_r39_fixes.py`。通用真机自检脚本 `tools/run_ai_selftest.sh`。
- 当前 r41 日常大脑口径：非战斗日常决策集中纯规则 `ai/DailyBrainPolicy`（工作探针 60 tick 承诺窗让位且锁目标不清路径、拾取/偷吃预约黑名单闭环、恐慌引擎统一状态 + 20 tick 退出保持窗且 `clearStaleHurt` 不在保持窗内 clear、低 `workRange`/家围栏 `directEscape` 每 tick 重发 `MOVE_TO` 跨栏并逃到 11m 缓冲带、不可达回家 80 tick 退避、漫游零位移 15 tick 短重试、IDLE 椅主人走远释放跟随）。保守不滥用传送：工作/回家/拾取/偷吃不可达只拉黑或退避，不瞬移。保持 16 个 Goal、5 个 `requiresMovement=false`、`canUse` 纯读、`MaidGoals` 内 `moveTo` 5 处不变；门禁 `tools/verify_r41_brain.py`（38/0）。
- 当前 r42 玩法与任务补齐口径：新增纯逻辑 `ai/ReachabilityPolicy`（跨 Goal 短时可达性缓存，4 格位置格失效）与 `ai/MaidFoodPolicy`（数据化诱惑食物与可食用 Ore 标签）；`HomeMealGoal` 支持可食用方块兜底，`SnowballGoal` 消耗真实雪球并可主人手持雪球陪玩；`MaidBrainAi.tickPassenger` 骑乘威胁注视与受惊表情，`FeedOwnerTaskExecutor` 锁目标；保守不滥用传送不变，16 Goal / 5 非移动 Goal / `canUse` 纯读 / `MaidGoals` `moveTo` 5 处 / `MaidMovement` 7 处不变；门禁 `tools/verify_r42_gameplay.py`（24/0）。
- 当前 r43 模型引擎口径：修 pass3 混合、CLIP_RESOLVER 死链（按 `maid.getModelId()` 命中）、NATIVE_FAILED 漏记、换包缓存；`BedrockClip` 支持 lerp_mode/pre/post/scale/loop/blend_weight；新增零依赖 `MolangEval` 与净新增（默认关 `TLM_MODEL_CONTROLLER=1`）的 `BedrockController` 状态机；position 通道默认仍关（A/B 取证制）；真机以 `[TLM/model-check]` 数值断言 + AI 回归验证，不宣称像素级一致性；GECKO P0 无复现不盲改；门禁 `tools/verify_r43_model_engine.py`（44/0；r47 扩展了字符串关键帧与 Molang 函数）。
- 当前 r44 战斗手感口径：删除占位 P 点分段条 HUD（`PowerOverlay` 类与注册，P 点数据/同步/神龛保留）；新增纯逻辑 `ai/CombatFeel`（宽体有效触及/击退分级/贴身反咬切换/爬墙判定/近战贴身让位/冷却微推进）；近战去每 tick clearPath + 错峰重寻路 + 微步；`refreshAttackTarget` 冷却先判 + 反咬 + 非工作反应重扫；`scanVisible` 预筛限数 + 爬墙过滤；`FollowGoal` 贴身让位；视线/装备/苦力怕/拾取性能缓存 + 寻路计数器。16 Goal/5 非移动/canUse 纯读/moveTo 5 处/苦力怕与 r39/r40 红线不变；门禁 `tools/verify_r44_combat_horde.py`（32/0）。
- 当前 r52 口径：`book.json` 必须带 `dont_generate_book: true`（否则 Patchouli 在 creative_tab 匹配页签自动再塞一本手册）；创造栏三页签（主体 45 内 / 坐垫 chair 前 45 变体 / 扩展含溢出 11 变体与方块饰品），`ItemPlaceable.CHAIR_PAGE_CAPACITY = 45`；`BlockMaidAltar.addHitEffects/addDestroyEffects` 必须委托 TE `originalStateAt` 的原方块；`verify_r52_tab_particle` 15/0。
- 当前 r51 口径：物品显示名不得存在裸 `item.touhou_little_maid.<id>` lang 键（1.12.2 会再拼 `.name` 显示成「X.name」），实体名键为 `entity.touhou_little_maid.<id>.name`，方块名走 `tile.*.name`；女仆死亡提示 `message...tombstone.death_position` 为 6 位置参数并保留旅行地图 `[name:.., dim:..]` 串；`verify_mod_name_consistency` 11/0、`verify_r36_display_tombstone` 57/0。
- 当前 r50 口径：手册配方用原生模板页 `type: "altar_recipe"`（`templates/altar_recipe.json`，组件 `header/item/text`、变量写 `#varName` 不要写 `$(var)`），`item` 组件吃 `ore:...` 串解析成 `OreIngredient` 图标轮播；索引 5 页×9 条 `$(br)` 单倍行距；模板键名 `touhou_little_maid:altar_recipe` 由 `templates/altar_recipe.json` 提供；`verify_manual_port` 58/0、`verify_altar_r48` 51/0。
- 当前 r48 口径：祭坛补完（`AltarRecipeHelp.parseRecipesQuery` 修 `/tlm altar recipes [页码]` 参数错位；`MultiblockRegistry.makeMultiblock` 变参打包单 `Object[]` 修 3D 预览反射；`AltarCrafting.canStillComplete` + 任意已占柱顶重试 + 实际件数提示；`TileEntityMaidAltar` 周期校验 + 延迟散架、`onBlockBreak` 判取消、去 `isBlockLoaded` 阻断、渲染距离 128²；`reborn_maid` 只读预校验 + `REBORN_MAID` 成就；`block.altar_craft` 音效/粒子/悬浮参数对齐；手册生成器修多兜底与 16 色 meta、旧 lang 文案清理；新增 `verify_altar_r48` 51/0 与 2 个 JUnit 用例；`/tlm altar test` 扩 3 项断言并修女仆床子用例）；AI 行为契约与模型引擎默认值不变。
- 当前 r46 口径：手册与祭坛体验闭环（Patchouli `multiblock` 3D 预览与眼睛投影反射注册、45 条配方索引与 `/tlm altar recipes|recipe`、38 格容错建造与满槽重试合成、章节跳转）；r45 更好用四组与并发模型引擎扩展收编继续保留（`BedrockClipExtended` 默认开，控制器/位置轨道默认关）；命令权限 `/tlm give`、`/tlm power set|add`、`/tlm altar test` 需 OP 等级 2；攻击目标图形配置走 `MaidAttackConfigPacket` + `ATTACK_GROUPS` 数据槽；AI 行为契约不变（16 Goal/5 非移动/canUse 纯读/moveTo 5 处/自检 86 题）；门禁 `tools/verify_manual_port.py`（56/0）、`verify_altar_completeness.py`（22/0）、`verify_altar_manual_closed_loop.py`（15/0）、`verify_r45_usability.py`（65/0）。