# tools/ — 移植工具与离线校验

**这里的脚本不参与构建**，都是可重复执行的辅助工具：资源生成、上游对照、离线校验、预览渲染。
需要 Python 3.9+，多数只读仓库内文件，不联网（除标注「需上游源码」的脚本）。
最近发布为 **r68（2027-01-02，tag `v2.0.0-outlands-r68`）**，当前主线为 **r68（已发布）**。`verify_all.py` 自动发现 207 个门禁脚本；带 JDK 25（含 `PATH="$JAVA_HOME/bin:$PATH"`）和本机上游参考树的 r68 结果为 **194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**，失败和跳过条目与 r61 原始基线一致，包含缺少 Python 依赖（PIL/numpy）、外置上游路径及已有源码断言，无新增失败。详情见 `CHANGELOG.md`。

> ## 关于脚本里的路径（build141 起已统一）
>
> **校验类脚本（`verify_*`）全部基于 `__file__` 推导仓库路径，上游源码通过
> [`paths.py`](paths.py) 自动探测，换机器/换交接包可直接运行。**
>
> `paths.py` 支持的布局（按顺序取第一个存在的）：
>
> 1. `$TLM_UPSTREAM_2612`（显式指定）
> 2. `<仓库根>/../tlm-26.1.2-sources/extracted`（反编译 sources jar，含 `com/` + `assets/` + `data/`）
> 3. `<仓库根>/../upstream-26.1.2-reference`（归档工作区中的上游参考软链）
>
> ```bash
> python3 tools/paths.py    # 自检：会打印 UPSTREAM_JAVA / UPSTREAM_ASSETS / UPSTREAM_DATA
> ```
>
> **缺上游 assets 时脚本会 `[SKIP]` 并返回 rc=2，而不是 FAIL 或崩栈**——
> 因为参考快照按体积约定只带上游 Java + data json。需要跑全量时，
> 用 `tools/fetch_261_reference.py` 拉上游，或反编译 26.1.2 sources jar。
>
> 少数迁移类脚本（`convert_*` / `gen_*` / `port_*` / `sync_*`）仍保留个别开发期路径，
> 换机器时优先改用 `paths.py` 的常量。

## 回归门禁（改 AI / 战斗 / 寻路 / 模型后必跑）

| 脚本 | 作用 | 规模 |
|---|---|---|
| `verify_ai_logic.py` | AI 设计契约 + 行为仿真：16 个 Goal、`canUse` 纯读、冷却绝对时间戳、恐慌门控顺序、骑乘挂起、**canBrainMoving 门控（赖床 / 坐姿空转 / 保命绕行）** | 43 项 |
| `verify_brain_gate.py` | 移动门控与坐垫契约：`requiresMovement` 默认 true、canBrainMoving 四要素、调度器两处应用、4 个绕行目标、坐垫 `canPassengerSteer=false`、IDLE 白名单、锚点消失清理、座位扫描冷却是空结果也生效（含控制流仿真） | 39 项 |
| `verify_navigation.py` | 寻路契约与仿真：水面代价、1 格跳跃、危险方块避让、失败退化直走与 r53 逃生路线/兜底边界 | 31 项 |
| `verify_animation.py` | 模型动画：每个模型的脚本列表与上游一致、27 个 geo 文件动画名覆盖 | 20 项 |
| `verify_broom.py` | 扫帚载具：实体注册/贴图 UV 区域、双人座与登乘条件、物品接线、飞行输入数学 | 54 项 |
| `verify_bed_assets.py` | 女仆床资源与渲染契约：blockstate 16 变体与字母序键、空模型、geo↔编译产物逐面对账、贴图尺寸与采样率、`getRenderType=INVISIBLE`、反向断言不再回 MODEL | 24 项 |
| `verify_chair.py` | 椅子放置物：实体注册/四条腿 UV 不重叠、单乘客与座椅高度、放置消耗与 45° 朝向、**反向断言旧降级路径已消失** | 65 项 |
| `verify_render_v102.py` | 渲染层：GECKO locator 挂点、上游 `UV_ORDER` 三方比对（Python / Java / 上游表）、Box UV 镜像、贴图净化幂等 | 28 项 |
| `verify_render_v102_baseline.py` | 手持物渲染契约：锁定 v102 BEDROCK 基线（cube 顶点手心挂点 + `-0.0625` + vanilla `-90°X/180°Y`），固化 1.12.2 `LayerHeldItem` 反编译权威链，断言不得混入上游 `-0.525` / vanilla `-0.625` 大偏移 | 17 项 |
| `verify_r39_fixes.py` | r39 战斗门控：`ensureTaskWeapon` 四层（理想武器/背包换装/主手任意物品走近战/真空手停战）、只读 `canEngage`、空手契约四处门控、case54 | 16 项 |
| `verify_r40_combat.py` | r40 战斗重做（CombatPolicy/CombatPositioning/WeaponCadence） | 30 项 |
| `verify_r41_brain.py` | r41 日常非战斗大脑（DailyBrainPolicy） | 38 项 |
| `verify_r42_gameplay.py` | r42 玩法补齐（ReachabilityPolicy/MaidFoodPolicy/骑乘反应） | 24 项 |
| `verify_r43_model_engine.py` | r43/r47 模型引擎（MolangEval/BedrockController/BedrockClip） | 44 项 |
| `verify_r44_combat_horde.py` | r44 群战与蜘蛛手感 + r53 多苦力怕路线门禁 | 33 项 |
| `verify_r53_multi_blast_escape.py` | 多苦力怕撤离：已有路径复核、全路线段避圈、失败关闭与 best-effort 兜底 | 8 项 |
| `verify_breath_air.py` | 开放水柱优先与水格六向搜索、碰撞和预算、阻塞退避、保护门控、路线释放，以及 r57 水下三维寻路、换气禁传送、药水饮用槽位恢复与顶盖下不强上浮 | 21 项 |
| `verify_blast_dodge_r16.py` | 苦力怕引爆规避、三维爆炸球路线复核、家围栏逃逸与战斗接线 | 71 项 |
| `verify_r45_usability.py` | r45 好用四组（P 点 HUD/命令/模型引擎开关）及 r57 进游戏 `quick_tip` 提示已移除的防回归 | 65 项 |
| `verify_r61_backup.py` | r61 女仆自动备份、INT 配置、异步原子写盘、索引重建、三级查询、OP 照片恢复与会话态净化 | 30 项 |
| `verify_r47_core_fixes.py` | r47 核心修复（AI 战斗 P0 + BEDROCK P0 + P1 渲染） | 25 项 |
| `verify_manual_port.py` | Patchouli 手册联动、原生祭坛模板页与闭环 | 58 项 |
| `verify_altar_completeness.py` | 祭坛完整度与配方索引 | 22 项 |
| `verify_altar_r48.py` | r48 祭坛补完（命令参数 / Patchouli 反射 / 短配方反馈 / 周期校验 / reborn 预校验 / 音效 / 手册一致性） | 51 项 |
| `verify_altar_model_parity.py` | r49 祭坛外观（上游 220-cube 模型与贴图一致性 / 四朝向旋转 / 38 格替换与还原 / TESR 混合与绑定） | 22 项 |
| `verify_r38_fixes.py` | r38 神龛 z-fighting、魂符创造栏 2 种、空手契约与门控接线 | 25 项 |
| `verify_lang_coverage.py` | 语言覆盖回归门禁：中英键集合对等、无重复键、代码取用的键存在、玩家提示不得硬编码中文 | 全量扫描 |

```bash
python3 tools/verify_ai_logic.py
```

`verify_ai_logic.py` 需读取仓库根目录的 `SOURCE-GUIDE.md`（AI 分层说明），勿移动该文件。
`verify_render_v102.py` 会 `import` 同目录的 `convert_boxuv_to_perface.py` 与
`fix_mirror_perface_v102.py`，三者需放在一起。

## 客户端 AI 自检

```bash
bash tools/run_ai_selftest.sh flat /tmp/tlm-ai-flat.log
bash tools/run_ai_selftest.sh default /tmp/tlm-ai-default.log 84 89
python3 tools/verify_brain_transitions.py /tmp/tlm-ai-flat.log
```

- 序号从 `0` 开始，起止均包含；省略起点从 `0` 开始，省略终点跑到最后一题（r68 当前为 `106`，共 107 题；删除 99–101 手办/雕像/凿子三题后由 r61 的 0–109 前移，r61 的备份用例现为 `106 106`）。只跑第 84 题时，两端都传 `84`。r68 未跑真机，最近真机全量基线为 r58 FLAT/DEFAULT 102/102（包含已移除内容）。
- 需要可用的 X 显示、JDK 25 和离线 Gradle 依赖。可通过 `DISPLAY`、`JAVA_HOME`、`GRADLE_BIN`、`TLM_PINNED_LIBS` 与 `TLM_UNIMINED_MAVEN` 指定环境。
- 脚本使用独立测试存档 `run/client/saves/tlm-ai-selftest.*`，不覆盖 `New World`，并用 `flock` 避免同一工作树并发自检。退出码 `0` 表示指定范围全过；无效参数返回 `2`，失败、超时或缺少完整结果返回非零。
- 对全量日志另跑 `verify_brain_transitions.py`，按源码清单逐项核对用例名、顺序和结果，不能只看 `BUILD SUCCESSFUL`。

## 移植与资源生成

从上游 26.1.2 的源码 / 资源包生成本仓库所需的 Java 常量或 1.12.2 资源。**改动上游版本时重跑即可**。

| 脚本 | 作用 |
|---|---|
| `fetch_261_reference.py` | 把上游 26.1 源码拉成本地参考副本（后续脚本的上游输入） |
| `convert_gecko_pack.py` / `convert_bedrock_packs.py` | 上游内置皮肤包（GeckoLib / Bedrock 两类）→ 1.12.2 资源目录 |
| `convert_lang_2612.py` / `convert_lang.py` | 上游 `lang/*.json` → 1.12.2 `.lang` |
| `convert_boxuv_to_perface.py` | 内置 Bedrock 模型的 Box UV 展开为 per-face UV（v102 起读 `mirror`） |
| `fix_mirror_perface_v102.py` | 修正 v97 把 `mirror` 立方体按 NO_MIRROR 错误固化的 per-face UV（幂等、`--restore` 可还原） |
| `port_sound_pack.py` | 上游语音包 → 1.12.2 可播放布局（437 个 ogg / 57 个 key，含 r48 祭坛音效） |
| `port_blocks.py` | `model_switcher` / `maid_beacon` / `scarecrow` 三个普通模型方块 |
| `sync_upstream_item_assets.py` | 从上游分发 jar 同步物品模型与贴图 |
| `gen_261_playbook.py` | 上游源码 → `playbook/` 玩法常量表 |
| `gen_altar_recipes.py` / `gen_altar_structure.py` | 44 个上游祭坛配方（本地合并 spawn_lightning_bolt 共 45 条）/ 祭坛结构 NBT → Java 常量 |
| `gen_brain_wiring.py` / `gen_task_brain_injection.py` | 上游 `MaidBrain` / `Task*.java` → Brain 接线证据表 |
| `gen_animation_scripts.py` | 上游 `maid_model.json` → `maid_models.json` 的 `animations` 脚本列表 |
| `gen_broom_assets.py` | 扫帚实体模型的三块 Box-UV 区域 → 128×128 贴图（固定种子，`--preview` 出 4× 预览） |
| `preview_bed_sheet.py` | 7 色女仆床离线渲染总览图（俯视+侧视）→ `build/bed_sheet.png`，无法真机时的视觉证据 |
| `gen_chair_assets.py` | 椅子实体模型的六块 Box-UV 区域（座面/靠背/四腿）→ 64×64 贴图（固定种子，`--preview` 出 4× 预览） |
| `gen_flattening_bridge.py` | 上游源码 → 扁平化适配层证据表 |
| `gen_block_assets.py` / `gen_item_assets.py` | 娱乐方块与女仆床资源 / 物品本地化 |
| `gen_maid_texture.py` | 按 `MaidModelSpec.PARTS` 生成女仆实体贴图 |
| `gen_achievement_icon.py` | 重绘成就图标 |
| `merge_model_lang.py` | 合并上游模型名/描述到本地 `.lang` |
| `patch_geo_missing_faces.py` | 构建期 geo 缺面补齐（与运行期 `GeoCompat.fillCube` 同构） |
| `sanitize_model_textures.py` / `tlm_image_clean.py` | 模型贴图净化（透明像素 RGB、旧模型色块） |
| `prepare-compat-libs.py` | Outlands 兼容垫片生成 |

## 离线渲染预览（不启动游戏，几秒出图）

用于核对 UV 错位、部件悬空、挂点偏移、GUI 布局。原理与坑见 `HANDOVER.md` 与 `AI-HANDOFF.md`。

| 脚本 | 作用 |
|---|---|
| `render_geo_preview.py` | Bedrock geo 模型光栅化，支持 `--hide` / `--yaw` / `--marker` / `--seg` |
| `check_held_item.py` | 手持物挂点核算：按 `LayerMaidEquipment` 同一套数学画剑（`--seg` 剑身 / `--marker` 挂点真正绘入 PNG），打印手心/剑根/剑尖坐标 |
| `render_bed_preview.py` | 女仆床 quad 模型俯视 / 侧视 |
| `render_gui_layout.py` | 按 1.12.2 GUI 真实坐标 + 上游贴图合成布局核对图 |
| `render_item_atlas.py` | 物品图标总览（按 1.12.2 真实渲染语义） |
| `render_altar_layout.py` | 祭坛结构分层对照图 |

## 审计与一次性校验

| 脚本 | 作用 |
|---|---|
| `audit_upstream_parity.py` | 对照上游统计移植覆盖率 |
| `audit_code_quality.py` | 代码质量体检（只读） |
| `audit_item_behaviour.py` / `audit_item_behavior_v78.py` | 物品交互入口 / 语义对照审计 |
| `check_project_integrity.py` | 项目一致性（资源路径、功能接线） |
| `check_held_item.py` | 见上（渲染组） |
| `verify_item_assets.py` / `verify_gui_constants.py` | 物品资源完整度 / 上游控件坐标逐字对照 |
| `prune_dead_code.py` / `verify_prune_equivalence.py` | 死代码清理与字节码等价证明 |

## 历史迁移脚本（`*v3x` / `*v7x` / `*v9x`）

名称带版本号的是**某一次迁移或修复专用**的脚本，保留用于追溯与复现，**新功能不必运行**：

`verify_v31.py`、`verify_v32.py`、`verify_v33.py`、`verify_v77_gui_input.py`、
`gen_v78_furniture_assets.py`、`gen_v79_shrine_and_icons.py`、`gen_v90_block_fix.py`、
`gen_v94_bed_fix.py`、`verify_v94.py`、`gen_v95_double_bed.py`、`verify_v95.py`、
`verify_v95_runtime.py`、`gen_v96_bedrock_bed.py`、`gen_v96_empty_bed_model.py`、`verify_v97.py`

> 其中的版本号是开发期内部构建序号，与 `CHANGELOG.md` 中的 `build NNN` 对应，
> 不对应发布版本。
