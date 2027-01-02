> **r68 已发布（2027-01-02）**：r68 以 r61 为主线完整移除手办/雕像/凿子，保留 r53–r61 全部功能；
> 已提交并推送 GitHub `main`，tag `v2.0.0-outlands-r68`，Release：
> https://github.com/ca-yileina/touhou-little-maid-outlands/releases/tag/v2.0.0-outlands-r68
> 主 jar `32f29a292261d7805f08236e7c0f793dd14174d919b8f6f50ec5cf7c5d73341e`（class major 69），SauriaLib `d0b664e6f80c92b848eb336e6cbde5bde0fd5fdbce93c555736bc29c1de65989`；
> JUnit **303/303**（53 类，0 失败/0 错误/0 跳过），`verify_all` **194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（207 脚本，与 r61 基线完全一致）。
> 本轮**未跑真机**全量自检（自检代码 107 题，0–106）；最近真机全量基线为 r58 FLAT/DEFAULT 102/102（含已移除内容，不代表 r68 通过）。
> 回退首选 **r61**（含手办/雕像/凿子与 r53–r61 全部功能，主 jar `dc326946b1422ccf052f09052ed22402585cbbba7e1803a771dbc335447c8cbe`）；r52 及更早全部保留；r62–r67 已整体归档至 `/home/Gold/Pictures/.归档-r62至r67/`，不作主线。

# AI 交接说明 · r68（已发布）

> 这是当前唯一权威的接手入口。
>
> build 265 后按日期和修订号迭代，当前主线为 **r68（已发布）**，上一发布为 r52（中间 r53–r67 为本地迭代/试用，其中 r53–r61 已并入 r68，r62–r67 已归档）。r68 以本文件 §0、`CHANGELOG.md` 和交接包 `验证/验证摘要.txt` 为准。
>
> 早期 build 253/265 时代的交接文档与历史审查报告已清理；版本历史与测试数字统一以 `CHANGELOG.md` 和 `PROJECT-FACTS.json` 为准。

## 0. 当前迭代（r68 已发布）速查

- **r68 已执行验证**：主 jar SHA-256 `32f29a292261d7805f08236e7c0f793dd14174d919b8f6f50ec5cf7c5d73341e`（class major 69）；JDK 25 离线 `jar test` BUILD SUCCESSFUL；JUnit **303/303**（53 类，0 失败 0 错误 0 跳过；较 r61 的 308 少 5 项：删除 `StatueCarvePolicyTest` 与手办策略用例）；`verify_all` **194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（207 脚本），11 项 FAIL 与 2 项 SKIP 和 r61 原始基线完全一致（缺 PIL/numpy、缺上游参考路径、历史源码断言），无新增失败；已同步 16 个静态门禁对移除功能的断言。专项：`verify_r61_backup` **30/0**、`verify_global_config` **41/0**、`verify_r60_wireless_io` **25/0**、`verify_r59_schedule` **30/0**、`verify_r58_life` **31/0**、`verify_lang_coverage` 0 问题。
- **r68 真机验证边界（重要）**：本轮**未跑真机 FLAT/DEFAULT 全量自检与截图探针**。代码自检由 r61 的 110 题删除 99–101 三题（凿子/雕像/手办）后前移为 **107 题（0–106）**；最近一次真机全量通过记录仍为 **r58 的 FLAT/DEFAULT 102/102**（包含已移除的手办/雕像/凿子与第 4 页签，不代表 r68 真机通过）。装机请重点实测移除后旧存档加载、野餐垫/隙间配置 GUI/岗位点/狐狸卷轴 GUI/小号/备份命令等 r53–r61 功能（均未跑真机）。
- **r68 变更**：以 r61 为主线完整移除手办、雕像与凿子：删除 14 个 Java 类（`BlockGarageKit`、`BlockStatue`、`TileEntityGarageKit`、`TileEntityStatue`、`RenderGarageKit`、`RenderStatue`、`StatueMaidRenderHelper`、`GarageKitData`、`ItemChisel`、`ItemGarageKit`、`GarageKitDataPolicy`、`StatueCarvePolicy`、`MaidsCreativeTabGarageKit`、`StatueCarvePolicyTest`）及对应 blockstates/models/textures/advancements/Patchouli 条目与中英语言键，移除第 4 创造页签「车万女仆丨手办」与相关成就钩子，旧存档残留方块/物品不再有注册行为；野餐篮、5×5 野餐垫、零食柜与野餐 AI 保留，r53–r61 全部功能保留。
- **r53–r61 保留功能**：r53–r57 多苦力怕撤离与深水 AI（`MaidWaterNav`、100/140 换气滞回、缺氧喝水肺药水、移除 `quick_tip`）；r58 野餐篮/野餐垫与 `MaidPicnicSeating`；r59 三槽岗位 `MaidScheduleHome`、河童罗盘、小号、`MaidWorldData` 与红白狐卷轴 `GuiFoxScroll`；r60 隙间过滤/黑白名单/36 槽禁用 GUI（网络包 16/17/18 C→S、19 S→C）；r61 女仆自动备份、17 项全局配置（`MaidBackupIntervalSeconds`/`MaidBackupMaxCount`）、`/tlm backup get` 照片恢复。
- **r68 红线**：16 Goal、5 个 `requiresMovement() { return false; }`、`canUse` 纯读、`MaidGoals` 内 `MaidMovement.moveTo(` 恰好 5 处不变；GECKO 永不走原生路径；`quick_tip` 保持删除；旧 `picnic_basket` 箱子方块兼容保留。
- **回退与归档**：回退首选 **r61**（主 jar `dc326946b1422ccf052f09052ed22402585cbbba7e1803a771dbc335447c8cbe`，保留手办/雕像/凿子与 r53–r61 全部功能；r61 不单独发 tag，但本地历史包完整保留），再往前 r60/r59/r58/r57/r56/r55/r54/r53/r52 及更早全部保留；r62–r67 已整体归档至 `/home/Gold/Pictures/.归档-r62至r67/`。

## 0.1 历史迭代速查（r61 及更早）

- **r61（历史，已并入 r68；手办/雕像/凿子在 r68 移除）**：主题「女仆自动备份与照片恢复闭环」。主 jar `dc326946b1422ccf052f09052ed22402585cbbba7e1803a771dbc335447c8cbe`（class major 69）；当时 JUnit **308/308**（54 类）；自检当时 110 题（0–109），r68 删除 99–101 后为 107 题（备份题现为 106）。截至 r61 未单独 commit/push/release，随后作为 r68 主线基线并入发布。行为：已加载、已驯服、有主人的存活女仆按 UUID 错峰备份；`maid_backups/<owner>/<maid>/<time>.dat` 原子写入与轮换，`index.dat` 可重建；`/tlm backup get <owner> [maid_uuid] [file]` 本人只读、他人/导出 OP 2，导出普通照片并剥离会话态、新 UUID；统一配置 17 项；红线与 r68 相同。
- **r61 真机验证边界**：当时未跑真机 FLAT/DEFAULT 110 题与截图，最近真机全量基线仍为 r58 FLAT/DEFAULT 102/102。
- **r60（历史，已并入 r68）**：无线 IO（隙间）过滤/黑白名单/36 槽禁用配置 GUI 与双向搬运；主 jar `4ac500f7e213912c7a2b61a4fac30c1994d45918f6c9b8d90b18484751b1ba6a`，JUnit 298/298（52 类），`verify_all` 193/11/2/0（206 脚本），自检当时 109 题。
- **r59（历史，已并入 r68）**：三槽岗位/河童罗盘/小号/跨维女仆档案与狐狸卷轴 GUI；主 jar `5da2cf9d91144448818698eea59e4d1333e72716804fd0d507ecb41f8714d2f0`，JUnit 293/293（51 类），`verify_all` 192/11/2/0（205 脚本），自检当时 108 题。
- **r58（历史，已并入 r68；野餐保留，雕像/手办/凿子已移除）**：野餐闭环与雕像/手办展示闭环；主 jar `f8d34452a6607aefec06bdcc85e3b195ad24e3629d32cc0f4c1b261a4eeeeb9c`，JUnit 284/284（48 类），真机 FLAT/DEFAULT 各 102/102（**最后一次真机全量基线**，含已移除的手办/雕像/凿子与第 4 页签），`verify_all` 191/11/2/0（204 脚本）。
- **r57（历史，已并入 r68）**：深水三维寻路/近战追击、换气 100/140 滞回与缺氧喝水肺药水、移除 `quick_tip`；主 jar `335dbdf4212578021edb5ba5a9522bb9b1cc6c28c1d556fadbc0d63f5ce8f911`，JUnit 277/277（46 类），FLAT/DEFAULT 各 96/96，`verify_all` 190/11/2/0。
- **r56（历史，已并入 r68）**：修复近战误传送与普通/高压夹击回归；主 jar `92f5db6cb5d6b9ebf38c84e72c33469c233a977692bd9c0e8a6c05c04a61e52d`，JUnit 272/272（45 类），FLAT/DEFAULT 各 90/90。
- **r53–r55（历史，已并入 r68）**：多苦力怕撤离路线安全、换气 BFS 优化与有顶水道侧向换气；r55 主 jar `3c33f0c2b9131605ac0639e7bbb191811486ef332080a628dc58db063af3c515`，JUnit 270/270，FLAT 87/88。r62–r67 为后续坐标/挂点/几何重构实验，已归档至 `/home/Gold/Pictures/.归档-r62至r67/`。

## 0.2 历史迭代速查（r60 及更早）

- **r60 已执行验证**：主 jar SHA-256 `4ac500f7e213912c7a2b61a4fac30c1994d45918f6c9b8d90b18484751b1ba6a`（class major 69）；JDK 25 离线 `jar test` BUILD SUCCESSFUL，JUnit **298/298**（52 类，0 失败 0 跳过）。新增 `tools/verify_r60_wireless_io.py` **25/0**，`verify_r59_schedule` **30/0**，`verify_r58_life` **31/0**，`verify_item_upgrade` **22/0**，`verify_build218` 23/0，`verify_nbt_namespace_isolation` 23/0，`verify_no_redundancy` 8/0，`verify_lang_coverage` 0 问题。`verify_all` **193 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（206 脚本，新增 `verify_r60_wireless_io`），失败与跳过集合与 r59 基线逐项完全一致（`new_failures=0`）。
- **r60 真机验证边界（重要）**：延续用户对真机 108 题耗时的豁免，本轮**未跑真机 FLAT/DEFAULT 109 题自检与截图探针**。自检代码扩至 109 题（0–108，新增第 108 题 `wireless_io_filter_and_slot_config`）已编译通过，`verify_brain_transitions.py` 清单核对 PASS；最近一次真机全量通过记录仍为 **r58 的 FLAT/DEFAULT 102/102**。装机试玩请重点实测隙间 GUI 过滤槽/黑白名单切换、36 槽禁用保存后搬运与旧存档兼容。
- **r60 行为**：无线 IO（隙间）物品 NBT 新增 `IOFilterBlacklist` / `IOFilterList`（9 格）/ `IOSlotConfig`（36 字节）/ `IOFilterConfigured`；旧物品无新键保持全部放行。主手右键空气打开 GUI（id 6）：9 个过滤幽灵槽（左键复制手持物 1 个不消耗，空手左键/右键清除）、方向切换、白/黑名单切换、槽位设置页（6×6，确认保存/取消放弃）；右键容器绑定、潜行右键容器解绑、潜行右键空气切方向保留。搬运双向接入过滤：女仆→箱跳过禁用源槽，箱→女仆插入时跳过禁用目标槽，先合并同类堆叠再填空槽，数量守恒。网络包 16/17/18 C→S、19 S→C 全量回显。
- **r60 AI 红线**：16 Goal、5 个 `requiresMovement() { return false; }`、`canUse` 纯读、`MaidGoals` 内 `MaidMovement.moveTo(` 恰好 5 处不变；GECKO 永不走原生路径；`quick_tip` 保持删除。
- **r59（上一本地试用，保留归档）**：三槽岗位日程与跨维女仆档案闭环，主 jar `5da2cf9d91144448818698eea59e4d1333e72716804fd0d507ecb41f8714d2f0`（class major 69），JUnit 293/293（51 类），`verify_all` 192/11/2/0（本轮未跑真机 108 题）。r59 及更早 zip 与 `.sha256` 全部原样保留未覆盖。

## 0.3 历史迭代速查（r59 及更早）

- （下述 r59 条目为历史记录，保留原文）


- **r59 已执行验证**：主 jar SHA-256 `5da2cf9d91144448818698eea59e4d1333e72716804fd0d507ecb41f8714d2f0`（class major 69）；JDK 25 离线 `jar test` BUILD SUCCESSFUL，JUnit **293/293**（51 类，0 失败 0 跳过）。新增 `tools/verify_r59_schedule.py` **30/0**，`verify_r58_life` **31/0**，`verify_item_upgrade` **22/0**，`verify_lang_coverage` 0 问题。`verify_all` 为 **192 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（205 脚本，新增 `verify_r59_schedule` 30/0），失败与跳过集合与 r58 基线逐项完全一致（`new_failures=0`；11 项为 4 缺 PIL、3 缺 numpy、1 缺硬编码上游路径、3 历史断言），详见交接包 `验证/验证摘要.txt`。
- **r59 真机验证边界（重要）**：应用户要求（省时间），本轮**未跑真机 FLAT/DEFAULT 108 题自检，也未跑截图探针**。自检代码已扩至 108 题（0–107，新增 102–107 三槽/罗盘/小号/卷轴六题）且已编译通过，`verify_brain_transitions.py` 清单核对 PASS；最近一次真机全量通过记录仍为 **r58 的 FLAT/DEFAULT 102/102**。装机试玩请重点实测三槽自动切换回岗、跨维度卷轴 GUI 与小号冷却召回。
- **r59 行为**：① 三槽岗位（WORK/IDLE/REST 默认半径 12/6/6），缺槽回退 WORK↔IDLE、REST→IDLE→WORK，家模式开启且同维度时按日程活动自动切换 `restrictCenter`/`restrictRadius` 并处理超远安全回岗（`MaidScheduleHome` + `MaidSchedulePosPolicy`，不改 16 Goal）。② 河童罗盘右键写三槽并自动开家模式，潜行右键清三槽并关家模式；女仆主界面新增「岗位点」页。③ 小号吹满 20 tick 拉回当前维度自己名下已加载女仆并脱离骑乘/关家模式，200 tick 冷却，档案中未加载或异维女仆只提示数量不跨维拉回。④ `MaidWorldData` 记录跨维女仆/墓碑档案，红/白狐卷轴主手右键打开 `GuiFoxScroll`（合并实时实体+档案去重、维度分组、分页 5 条、追踪按钮发 C→S `SetScrollPackage`）。⑤ 进游戏 `quick_tip` 保持删除。
- **r59 AI 红线**：16 Goal、5 个 `requiresMovement() { return false; }`、`canUse` 纯读、`MaidGoals` 内 `MaidMovement.moveTo(` 恰好 5 处不变；GECKO 永不走原生路径。
- **r58（上一本地试用，保留归档）**：野餐闭环与雕像/手办展示闭环，主 jar `f8d34452a6607aefec06bdcc85e3b195ad24e3629d32cc0f4c1b261a4eeeeb9c`（class major 69），JUnit 284/284（48 类），FLAT/DEFAULT 各 102/102，`verify_all` 191/11/2/0。r58 及更早 zip 与 `.sha256` 全部原样保留未覆盖。

## 0.4 历史迭代速查（r58 及更早）

- **r58 本地验证**：主 jar SHA-256 `f8d34452a6607aefec06bdcc85e3b195ad24e3629d32cc0f4c1b261a4eeeeb9c`（class major 69）；JDK 25 离线 `jar test` 成功，JUnit **284/284**（48 类，0 跳过）。同环境 `verify_all` **191 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（204 脚本，新增 `verify_r58_life`；改前 r57 基线 203 脚本为 **190 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**），11 项失败与 2 项跳过集合与基线完全一致（4 缺 PIL、3 缺 numpy、1 缺外部上游路径、3 历史断言），`new_failures=0`。`verify_r58_life` **31/0**，`verify_lang_coverage` 0 问题，`verify_r41_brain` 38/0，`verify_r52_tab_particle` 15/0，`verify_r45_usability` 65/0，`verify_achievement_hooks` PASS，`git diff --check` 通过。
- **r58 客户端与截图**：全量 **FLAT 102/102、DEFAULT 102/102**（RC=0，`verify_brain_transitions.py` 逐项核对通过，`Exception loading model` 为 0）；最终冻结代码（含 `facingYaw` 校准与 `findAvailableMat` 快照迭代防 CME）全量重跑 FLAT/DEFAULT 各 **102/102**（其中新增 96–101 六题全过）。`TLM_LIFE_PROBE=1` 截图探针输出 `r58-life-picnic.png`、`r58-life-statues.png`、`r58-life-garage-kits.png`、`r58-life-tab4.png` 4 张并人工核对（雕像四尺寸比例、底座与手办模型正常，无紫黑块，手办页签 45 项；4 个模组页签实测 items = 32 / 45 / 49 / 45，前三个与 r52 基线一致，扩展页 49 项超 45 为 r52 既有结构，本轮未改其分区）。使用 Xvfb `:96` + Mesa llvmpipe 集成服测试场地，不代表硬件 Vulkan/GPU、多人正式联机或全部第三方模型包验收。
- **r58 行为**：① 野餐篮手持右键空气开 9 格食物栏、右键地面铺 5×5 野餐垫并转入食物；女仆经 `HomeMealGoal` + `MaidPicnicSeating` 寻路到四角入座进食（恢复饥饿、加好感、触发 `MAID_PICNIC_EAT`），到时或中断自动下车释放座位；拆任一格清理整组并掉落含剩余食物的野餐篮；旧 `picnic_basket` 箱子方块兼容保留。② 凿子 + 副手照片右键黏土按 BIG→MIDDLE→SMALL→TINY 雕 3×6×3 / 2×4×2 / 1×2×1 / 1×1×1 雕像，扣 4/3/2/1 耐久、触发 `CHISEL_STATUE`，破坏还原黏土并掉 1 黏土。③ TINY 雕像下方点火转为 0.5 缩放展示的 `garage_kit` 手办（掉落/中键保留模型 NBT，触发 `PICKUP_GARAGE_KIT`，旧箱内容兜底掉落）。④ 新增第 4 创造页签「车万女仆丨手办」（索引紧接扩展页，无 null 空洞，仅放前 45 款模型变体；其余通过火烤照片定制）。⑤ 进游戏 `quick_tip` 提示保持删除，不回归。
- **r58 AI 红线**：16 Goal、5 个 `requiresMovement() { return false; }`、`canUse` 纯读、`MaidGoals` 内 `MaidMovement.moveTo(` 恰好 5 处均不变；新增移动集中在 `MaidPicnicSeating`。GECKO 仍永不走原生路径。
- **r58 复跑**：`bash tools/run_ai_selftest.sh flat /tmp/r58-life.log 96 101` 跑新增 6 题；省略范围分别对 `flat`、`default` 跑全部 102 题（0..101），再用 `python3 tools/verify_brain_transitions.py <日志>` 逐项核对。离线门禁环境需先 `export PATH="$JAVA_HOME/bin:$PATH"`（`JAVA_HOME=/home/Gold/Music/tools/jdk-25.0.5.1+2`）。
- **r57（上一版本地试用，保留归档）**：深水三维寻路/近战追击、换气 100/140 滞回与禁传送、缺氧喝水肺药水，移除 `quick_tip`；主 jar `335dbdf4212578021edb5ba5a9522bb9b1cc6c28c1d556fadbc0d63f5ce8f911`（class major 69），JUnit **277/277**（46 类），FLAT/DEFAULT 各 **96/96**，`verify_all` 190/11/2/0。安装包 zip `3338b657dbc1c898f77acf69bfd059a820c83fdef2651f1dd58d107a00aa223a`、源码 zip `14ad12819a85be9a63bb02a184923aeddd46ef567b3ce2708a1044c64aa4fa09`、交接 zip `b1557745796a5137a1f1568446e1fe7ff8c142d220f51318729cec21a87e516d`。

- （历史）**r57 原速查记录 · 本地验证**：主 jar SHA-256 `335dbdf4212578021edb5ba5a9522bb9b1cc6c28c1d556fadbc0d63f5ce8f911`（class major 69）；JDK 25 离线 `jar test` 成功，JUnit **277/277**（46 类，0 跳过）。同环境 `verify_all` 改前/改后均 **190 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**，11 项既有失败（7 项缺 PIL/numpy、1 项上游参考硬编码路径、3 项历史断言）与 2 项跳过集合完全未变。`verify_breath_air` **21/0**，语言覆盖 0 问题，`git diff --check` 通过。
- **r57 客户端**：全量 **FLAT 96/96、DEFAULT 96/96**，`verify_brain_transitions.py` 逐项核对通过；FLAT 90–95 两轮、DEFAULT 90–95 一轮均 **6/6**。修复 DEFAULT 第 55 题测试僵尸刷在围墙外导致丢视线的问题（定向复测 **1/1**）。使用 Xvfb + Mesa llvmpipe 集成服测试场地，不代表硬件 Vulkan、多人联机或人工复杂自然水域验收。
- **r57 行为**：① 移除进游戏三行聊天 `quick_tip.1..3` 及 32 格女仆扫描（保留缺 Patchouli 提示）。② `MaidWaterNav` 三维六向有界 A* + `waterFollowMode` 接管水下跟随/近战寻路，起点取真实脚格水格不抬进顶盖，抑制顶盖下强上浮与地面直走兜底。③ 换气 100 进 / 140 退滞回，`isSeekingAir()` 期间禁止 `teleportToOwner`。④ 缺氧（`air < 80`）且无补氧路线或路线 >12 节点时喝背包普通饮用型水肺药水，原子交换主手并完整归还/清瓶。⑤ 水下近战三维追击，缺氧仍优先换气。
- **r57 复跑**：`bash tools/run_ai_selftest.sh default /tmp/tlm-r57-90-95.log 90 95` 跑新增六题；省略范围跑全部 96 题（0..95），完整验收需分别跑 `flat` 与 `default` 并用 `python3 tools/verify_brain_transitions.py <日志>` 逐项核对。注意离线门禁环境需 `export PATH="$JAVA_HOME/bin:$PATH"`，否则依赖 `javac`/`javap` 的历史脚本会多报失败。
- **r56（上一版本地试用）**：修复近战误传送（第 84 题普通索敌冷却内首次跟随仲裁补查 4.5 格贴身威胁），新增第 88/89 题（封堵反向换气、普通/高压苦力怕夹击），FLAT/DEFAULT 各 **90/90**，主 jar `92f5db6cb5d6b9ebf38c84e72c33469c233a977692bd9c0e8a6c05c04a61e52d`，JUnit **272/272**（45 类）。
- **r56 本地验证**：主 jar SHA-256 `92f5db6cb5d6b9ebf38c84e72c33469c233a977692bd9c0e8a6c05c04a61e52d`（class major 69）；JDK 25 离线 `jar test` 成功，JUnit **272/272**（45 类）。同环境 `verify_all` 改前/改后均 **190 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**，11 项既有失败涉及 Python 依赖、上游路径和历史断言。
- **r56 客户端**：第 84 题 FLAT 与 DEFAULT 各两次定向通过，首 tick 为 `COMBAT`、零传送。全量 FLAT、DEFAULT 均 **90/90**，逐条核对清单通过。使用 Xvfb + Mesa llvmpipe 和集成服测试场地；硬件 Vulkan、多人联机、人工走位与封闭深水仍未验收。未提交、未推送、未发布。
- **r56 行为**：第 84 题旧实现第 1 tick 在普通索敌冷却内直接进入 `FOLLOW` 并传送，不是长时间卡住后的自救。`MaidCombatLogic.refreshAttackTarget` 在仲裁前按条件补查贴身威胁，保留普通索敌节拍、纯读 Goal、无有效威胁或超出战斗范围时的重聚行为。第 88/89 题补验换气出口动态封堵与普通/高压苦力怕夹击。
- **r56 复跑**：`bash tools/run_ai_selftest.sh default /tmp/tlm-r56-case84.log 84 84` 单跑第 84 题；范围 `84 89` 包括两个新增场景；省略范围跑全部 90 题。全量日志用 `python3 tools/verify_brain_transitions.py <日志>` 逐项核对。
- **r55（上一版，本地试用包保留）**：主 jar `3c33f0c2b9131605ac0639e7bbb191811486ef332080a628dc58db063af3c515`（class major 69），JUnit **270/270**（45 类），FLAT **87/88**。第 84 题失败；第 86/87 题有顶池侧向换气与双普通点燃苦力怕撤离均通过。

- **r54（本地开发完成，尚未发布）· 换气候选共享有界 BFS**：主 jar **`b5e59001f79c6432cf029e9cb81e6fff516a95e2a4f6d37af1063d341c03939d`**（class major 69），JUnit **268/268**（45 类），`verify_all` **188 PASS / 13 FAIL / 2 SKIP**（203 脚本；13 项包括依赖、外置参考路径与既有断言失败）。`MaidBrainAi.findBreathTarget` 一次有界 `MaidReachability` BFS 取代逐候选 A*，保留上浮优先候选顺序与水肺/护符门控；`nearestCandidate` 命中判定对齐 `MaidPathNavigate#canReach` 终点邻接语义；新增 `BreathSearchPolicy` 与纯测试，`verify_breath_air.py` 25/0、`verify_navigation` 31/0、`verify_pathfinding` 66/0；真机 FLAT **86/86**（`DISPLAY=:93` Xvfb + Mesa llvmpipe，含 `breath_exclusive_and_resume` 与全部苦力怕用例，非硬件 zink Vulkan 路径）；DEFAULT 与封闭深水仍待验收。r53/r54 均未提交/推送/发布。

- **r53（本地开发完成，尚未发布）· 多苦力怕撤离整条路线安全检查**：纯策略 `CreeperDoctrine.escapeRouteSafe` 逐段检查路线到附近点燃苦力怕的三维爆炸球距离；`MaidMovement.dodgeAwayFrom` 对复用路径、A*、随机候选路径与兜底按候选路线范围刷新威胁快照并复核。新增纯逻辑测试与 `verify_r53_multi_blast_escape.py`（8/0），`verify_r44_combat_horde` 33/0、`verify_r40_combat` 30/0、`verify_r41_brain` 38/0、`verify_r42_gameplay` 24/0、`verify_navigation` 31/0；随 r54 真机 FLAT 86/86 覆盖既有苦力怕用例，但未单独构造多点燃苦力怕夹击场景，不视为该场景实战验收通过。源码变更尚未提交、推送或发布。

- **r52（最近已发布）· 祭坛破坏粒子 / 单本手册 / 创造栏分区对齐上游**：
  主 jar **`78acc1f691e5ef4db0baad6785a3588a5d7341cfe54da1526262da5c51f5c0c1`**（class major 69），JUnit **260/260**（45 类），`verify_all` **192/7/2**，新增 `verify_r52_tab_particle` **15/0**。
  1. **破坏粒子**：`BlockMaidAltar` 覆写 `addHitEffects`/`addDestroyEffects`，按核心 TE 保存的原方块（原木/羊毛）生成粒子，不再显示紫色缺失方块。
  2. **两本手册**：`book.json` 加 `dont_generate_book: true`（Patchouli 23.6 键名对应 `Book.noBook`，字节码确认），消除 Patchouli 在 `creative_tab` 匹配栏的自动第二本；主栏保留唯一手动入口 + 登录赠书不变。
  3. **创造栏分区**：新增「车万女仆丨坐垫」页签（上游三页签结构；手办因玩法未移植仍不进创造栏）；`chair` 56 变体拆为坐垫页 45 + 扩展页溢出 11；`entity_id_copy`/`owner_conversion_tool` 挪扩展页；主栏 34 ≤ 45。页签名 zh/en 对齐上游（主体/坐垫；Main/Chair）。
  - 真机本轮未重跑（纯离线；AI 契约、模型引擎默认值未动）。

- **r51（上一版）· 物品显示名与女仆死亡提示修复**：
  主 jar **`aebe1c0508e3c22883b8d4fa7946ab5ca47584a4531b07e4a9bcb22ba7a5c374`**（class major 69），JUnit **260/260**（45 类），
  `verify_all` **192/7/2**（201 脚本，7 为缺 PIL/numpy），`verify_mod_name_consistency` **11/0**（新增 D1 裸键 / D2 .name 存在检查）、
  `verify_r36_display_tombstone` **57/0**。
  1. **物品名**：删除 `item.touhou_little_maid.fairy_spawn_egg` 与 7 色女仆床的裸 lang 键（会拼出「女仆妖精刷怪蛋.name」）；补 `entity.touhou_little_maid.tombstone.name` / `fishing_hook.name`；英文方块名对齐上游（Garage Kit / Gomoku / Xiangqi (Chinese Chess) / Chess）并同步手册英文标题。
  2. **女仆死亡提示**：改为可读文案「%1$s死亡了，墓碑位于 %2$s, %3$s, %4$s（%5$s），可用白狐卷轴定位 %6$s」，自定义名显示「女仆「名字」」，维度本地化，末尾保留旅行地图 `[name:.., dim:..]` 串（第 6 参数）。
  - 真机 AI 86 题与 Patchouli 截图本轮未重跑（lang/manual 文本与死亡提示改动，离线已覆盖解析逻辑）。

- **r50（手册配方图标格版式）· 手册配方版式重做：原生模板图标格 + 中文标题 + 索引/预览超框修复**：
  主 jar **`b75dae7c622b4e555c88d27f12e4b4cb55503547d6262506f19b75376d82b9da`**（class major 69），JUnit **260/260**（45 类），
  `verify_all` **192/7/2**（201 脚本，7 为缺 PIL/numpy），`verify_manual_port` **58/0**、`verify_altar_r48` **51/0**、
  `verify_altar_model_parity` **22/0**。
  1. **配方页改原生模板**：新增 `zh_cn/en_us/templates/altar_recipe.json`（Patchouli 原生 `PageTemplate`），页面 `type: "altar_recipe"`，
     内置 `item` 组件直接解析 `ore:` 为 `OreIngredient` 轮播图标 + 悬停 tooltip，3×2 材料格 → 结果格；`#var` 变量替换（注意 Patchouli 1.12.2 用 `#var` 不是 `$(var)`，`$(...)` 会被当文本宏吞掉）。
  2. **本地化与超框修复**：标题从 `.lang` 取中文物品名，45 个锚点保留；索引改 5 页 × 9 条单倍行距；其它条目 78 页（中英合计）`ore:` 文本 spotlight 一并替换为模板页；`multiblock` 页标题/正文超框修正；`book.json` version 4。
  - 真机 Patchouli 1.0-23.6 + `BookShotProbe`（env-gated `TLM_BOOK_SHOT=1`，纯反射零编译依赖）7 张页面截图逐张核对通过；`verify_all` 192/7/2、JUnit 260/260。
  AI 行为契约与模型引擎默认值未动。


- **r49（祭坛外观模型版）· 祭坛外观对齐上游：220-cube Bedrock 模型/原版贴图 + 38 格替换与原样还原**：
  主 jar **`1a01d90782210a2059f2c2826624e8c4191edb96b5bb2db4ab5ed025d37d24fd`**（class major 69），JUnit **260/260**（45 类），
  `verify_all` **192/7/2**（201 脚本，7 为缺 PIL/numpy），新增 `verify_altar_model_parity` **22/0**，
  `verify_altar_r48` **51/0**、`verify_altar_sync` **18/0**、`verify_manual_port` **58/0**。
  1. **外观根因修复**：上游建成后 38 格换成无模型的 `altar` 方块并画 220-cube Bedrock 模型；本地此前保留原木/红羊毛可见。
     现在编译 `models/bedrock_furniture/altar.json`（1320 quad）+ 原样复制 `textures/bedrock/block/altar.png`（与上游逐字节一致）。
     h=0/1/2/3 绕 origin+(4,0,4) 旋转 0/90/180/270°（数值误差 < 3e-15），与 `itemTops()` 完全对齐。
  2. **替换与还原**：`BlockMaidAltar` 加 `CORE` 属性（meta 0 核心带 TE、meta 1 轻量替身，38 格全部实体碰撞可破坏 `hardness=2`），
     核心 TE NBT 存 38 格原 `IBlockState` 快照；挖一块按原方块正常掉落那一格并还原其余 37 格，非玩家 `breakBlock`/爆炸联动散架还原，
     6 槽祭品吐出，`beacon.deactivate` 音效。新门禁 22/0 + 自检 3 类新断言 + `AltarRenderProbe` 真机取证。
  - 真机：`AltarRenderProbe` `RESULT=PASS`（38 格替换/快照/模型 1320 quad/贴图/客户端同步/拆坛 38 格还原全过）+ 3 张截图人工核对与上游模型一致；`/tlm altar test` `RESULT=PASS`。86 题 AI 自检跑到约第 9 题按用户指令停止（本轮未改 AI 行为），DEFAULT 未测。
  - r49 发布包后续已补齐并保留；r50–r52 继续迭代并已推送发布。


- **r48（上一版 / 祭坛逻辑补完版）· 祭坛补完：命令/反射/短配方/周期校验/音效/手册门禁**：
  主 jar **`fcb879e67595f93acd796f4ce0e797408be9d3ea59fda08f70120b980c9c855d`**（class major 69），JUnit **260/260**（44 类，+4），
  `verify_all` **191/7/2**（200 脚本，7 为缺 PIL/numpy），`verify_altar_r48` **51/0**、
  `verify_altar_completeness` **21/0**、`verify_altar_manual_closed_loop` **15/0**、`verify_altar_sync` **18/0**、
  `verify_manual_port` **58/0**；真机 FLAT 全新世界 **86/86** + `[TLM/patchouli] 已注册祭坛多方块 touhou_little_maid:altar`
  + `[TLM][test] RESULT=PASS` + `[TLM/model-check] PASS`；DEFAULT 两轮 85/86（`ranged_holds_ideal_band` 地形相关偶发，与 r47 已知偶发一致），Patchouli 注册与 `[TLM/model-check] PASS` 正常。
  1. **命令与 Patchouli P0**：`AltarRecipeHelp.parseRecipesQuery` 修 `/tlm altar recipes 2` 参数错位；
     `MultiblockRegistry.makeMultiblock` 变参打包成单个 `Object[]`（修复 3D 预览谓词匹配器注册失败的静默异常）。
  2. **短配方与破坏容错**：`AltarCrafting.canStillComplete`；任意已占柱顶右键重试；实际件数提示；
     TE 每 20 tick 周期校验 + `addScheduledTask` 延迟散架；`onBlockBreak` 判 `isCanceled`；`altarAt` 去 `isBlockLoaded` 阻断；渲染距离 128²。
  3. **数据安全与音效**：`reborn_maid` 只读预校验（空/他人胶片不扣 P/不清料/不产新女仆）+ `REBORN_MAID` 成就；
     `block.altar_craft` 2 个 ogg + 注册 + 合成音/取出音/拆散音对齐；5 轮高斯粒子；悬浮 1.25/0.10/time-10°；启动死配方 warn。
  4. **手册与门禁**：`gen_altar_book.py` 修多兜底与 16 色 meta；旧 lang 文案清理；新增 `verify_altar_r48` 51 项、
     `AltarRecipeHelpTest` 参数解析用例、`MaidAltarStructureTest`；`/tlm altar test` 扩 3 项断言并修女仆床子用例。
  AI 行为契约（16 Goal / 5 非移动 / 纯 canUse / moveTo 计数 / `caseIndex >= 86`）与模型引擎默认值未动。

- **r47（上一版 / 两大核心修复版）· 两大核心 P0 修复 + P1 性能/渲染 + 文档门禁清理**：
  主 jar **`3ba0ed795dc410db25e1aaa432ea115227cdb5ed3738aa5862886b50dbcc7f75`**（class major 69），JUnit **255/255**（43 类，+3），
  `verify_all` **190/7/2**（199 脚本，7 为缺 PIL/numpy），`verify_r47_core_fixes` **25/0**、
  `verify_r43_model_engine` **44/0**、`verify_r45_usability` **65/0**；真机硬件 FLAT 全新世界 **86/86** +
  `[TLM/model-check] PASS`；DEFAULT 首两轮 85/86、84/86（地形相关偶发），第三轮 86/86 + `[TLM/model-check] PASS`。
  1. **女仆 AI/战斗 P0**：坐姿在默认 `ALL`/`WORK` 日程遇反应式威胁也能起身；12 tick 普通重扫保护当前护主目标、
     `ownerAssist` 并入 `CombatMemory.defend` 护主通道（6 参重载）；多苦力怕取消撤离前校验爆炸圈内全部点燃苦力怕可补刀；
     `FeedOwnerTaskExecutor` 早退释放目标与寻路；`EntityDanmaku` 撞投掷者 `setDead()`；热路径统一 `canSeeCached`。
  2. **BEDROCK 动画引擎 P0**：`BedrockAnimState` 脚本路径归一到 canonical 状态（修复 `pick` 恒空）；
     `ClipClock` 按动画切换重置；控制器变量传入普通片段层；`BedrockClip` Molang 字符串关键帧；
     `MolangEval` 扩展 math 函数/`math.e`/未知函数返 0/头部角度符号对齐 GECKO；`AutoShot` 增 8b 数值断言。
  3. **P1 性能与渲染**：弹幕提前量 + 64m 计数节流；`SnowballGoal.canUse` 静态弱表 6 tick 缓存；
     3 个 TESR separate blend alpha 快照恢复；原生装备层接入 SlashBlade；模糊骨骼确定性排序；家具缓存重载失效。
  4. **文档与门禁**：修正 `AI-HANDOFF`/`交接文档`/`SOURCE-GUIDE`/`AGENTS`/`HANDOVER`/`tools/README`/`verify_all` 过时口径；
     新增 `verify_r47_core_fixes`；AI 行为契约（16 Goal / 5 非移动 / 纯 canUse / moveTo 计数 / `caseIndex >= 86`）未动。


- **r46（上一版 / 手册与祭坛版）· 手册与祭坛体验闭环**：
  主 jar **`6a065b3c73cd410af9392f0a4101cedfe63824541999b1432bc6a84a2c186dea`**（class major 69），JUnit **251/251**（43 类，+3），
  `verify_all` **189/7/2**（198 脚本，7 为缺 PIL/numpy），`verify_manual_port` **58/0**、
  `verify_altar_completeness` **22/0**、`verify_altar_manual_closed_loop` **15/0**；离线验证，未跑真机。
  1. **祭坛交互预览**：恢复上游 `multiblock` 交互页（可旋转 3D 预览 + 眼睛世界投影），
     新增零 vazkii 编译依赖的 `compat/patchouli/MultiblockRegistry.java` 反射注册
     `touhou_little_maid:altar`，匹配器复用 `MaidAltarBuilder::isPillar`/`isTorii`；
     中英条目补 8×6×8 逐层坐标、四朝向点击点、6 柱顶与核心/产物坐标；`book.json` version 2→3。
  2. **手册闭环**：新增 `overview/altar_recipes.json` 配方索引（45 条带锚点 `spotlight` 页 +
     3 页索引，由 `tools/gen_altar_book.py` 生成，零 Patchouli 硬依赖）；`OpenDefaultBook.open(taskId)`
     双参 `openBookGUI` 反射兑现「打开手册对应章节」；修复英 `maid_skin.json` 页面序列、删除 2 份孤儿模板。
  3. **建造与合成体验**：`MaidAltarBuilder.tryBuild` 增加 4×38 容错扫描（38 格任意一格可建）；
     满槽右键柱顶可重试合成、不匹配与 P 点不足（需要/当前）均给客户端渲染提示；
     `/tlm altar recipes|recipe` 与 Tab 补全查询 45 条配方的 1.12.2 材料；`/tlm power` 非数字报错。
  4. **门禁**：`verify_manual_port` 新增 [G]（106 内链/锚点、图片、双语页面序列、45 配方覆盖、
     章节跳转与闭环锚点）；`verify_altar_completeness` 上游目录解析兼容两棵树；新增专项门禁。


- **r45（上一版 / 更好用版）· 更好用：界面提示 / 文案上手 / 命令配置 / 模型引擎开关**：
  主 jar **`dbd3fa44a96de088007582cbdd2837be1c32d753802fbc83530ec75783747f09`**（class major 69），JUnit **248/248**（42 类，新增 16），
  `verify_all` **188/7/2**（197 脚本，7 为缺 PIL/numpy），`verify_r45_usability` **65/0**、
  `verify_r43_model_engine` **44/0**、`verify_attack_config_feature` **17/0**；真机硬件 FLAT 全新世界
  AI 自检 **86/86** + `[TLM/model-check] PASS` + 6 张界面截图核对。
  1. **界面提示**：新 `client/hud/GoheiPowerHud`（主手御币时左上角 P 点图标 + ×数值，对齐上游 ShowPowerOverlay）
     与 `MaidTipsHud`（准星命中女仆、手持可交互物品时准星右侧提示，对齐 MaidTipsOverlay）；纯映射 `MaidTipsSpec`
     只收录本工程真实实现的交互，喷溅药水/非空魂符不提示；中英语言键补齐并核对。
  2. **文案与上手**：任务悬浮提示改为「名称 / 一句话说明 / 需要什么 / ID」，删三条开发备注；
     5 条过时任务描述与 7 条 `task.*.need` 改正；首次进入追加 3 行上手提示（32 格内有自己的女仆时不显示）；
     安装包新增 `上手指南.txt`（只写核对过代码的操作）。
  3. **命令与配置**：`/tlm give`、`/tlm power set|add`、`/tlm altar test` 需 OP 权限等级 2；
     `/tlm` 全子树 Tab 补全（纯表 `TlmCompletionTable`）；攻击 / 远程任务的配置页切到攻击目标图形面板
     （实体 id 添加 / 三档切换 / 删除 / 翻页），经 `MaidAttackConfigPacket` 服务端校验，
     `EntityMaid.ATTACK_GROUPS` 数据槽同步，纯编解码 `AttackGroupsCodec`。
  4. **模型引擎收编与开关**：验证后收编并发会话的 Bedrock 扩展（scale / blend_weight / pre-post / 多控制器），
     默认开启；新增 3 个客户端配置开关 `BedrockAnimController`（默认关）、`BedrockAnimPosition`（默认关）、
     `BedrockClipExtended`（默认开，应急回退到 r43/r44 语义）；线程同步、缓存失效、15 行配置页按钮不重叠。
  5. **真机取证**：`AutoShot.checkModelEngine` 增 4 段确定性断言 + 真实数据扫描；`TLM_UI_SHOT=1`
     拍 6 张界面图。AI 行为契约不变（16 Goal / 5 非移动 / 纯 canUse / moveTo 5 处 / 自检 86 题）。
  6. **Git**：本地按主题 6 个提交（5158e15 基线、49e0ca2 收编、532a0ee/48dc70d/c547c8c/e955233/25a964c），
     main 已快进合并并推送到 GitHub（HEAD 以 git log 为准）。并发会话未集成的 4 个「r45 女仆 AI」半成品已原样隔离，不混入本交付。
- **r44（上一版 / 战斗手感版）· 战斗手感（群战 + 蜘蛛）+ 删除 P 点占位 HUD**：
  主 jar **`0308dd14ce9b3f369f595cec52110ac2c835bb4fec7ae7d6d6a350ec62df3c37`**（class major 69），JUnit **216/216**（37 类，新增 CombatFeelTest 7），`verify_all` **187/7/2**（196 脚本，7 为缺 PIL/numpy），`verify_r44_combat_horde` **32/0**、`verify_r43_model_engine` 34/0、`verify_r40_combat` 30/0；真机硬件 GL 全新世界 AI 回归 **FLAT 86/86、DEFAULT 86/86**，两轮均 `[TLM/model-check] PASS`（自检 78→86）。
  1. 删除 `client/PowerOverlay.java` 与 `ClientProxy` 注册（占位 5 格青色条只要 P>0 就常驻、无开关，与上游不同；上游仅手持御币画左上角小图标）。P 点数据/拾取/神龛消耗/登录同步保留。
  2. 新增零 MC 依赖 `ai/CombatFeel`：宽体怪有效触及（水平中心距−半宽，蜘蛛 1.4m 宽不再误判够不着，苦力怕 3.0/僵尸 2.0 不变）、击退分级（苦力怕 0/蜘蛛 0.14/普通 0.22）、贴身反咬快速切换（4 tick 最小持有）、爬墙悬挂判定、近战贴身让位、冷却微推进；`CombatFeelTest` 7 项离线直测。
  3. `MaidCombatLogic.meleeTick` 去每 tick `clearPath`（旧实现连 PathRetry 缓存一起抹），改「进停步窗口清一次 + 每女仆错峰绝对时间戳重寻路 + 路径终点仍准不重算」，冷却窗口目标外漂继续微步贴近；`applyMeleeKnockback` 走击退分级。
  4. `refreshAttackTarget` 先判整数冷却再打视线（省 11/12 无效射线）、贴身反咬 2 tick 切换、非工作反应式周期重扫（不碰诱饵，保 case 58/15）；`scanVisible` 预筛后仅对最近 32 候选打 LOS、近战过滤悬空爬墙蜘蛛；`FollowGoal.canContinue` 主人未超 leash 且 6m 内贴身目标时立即交还 COMBAT。
  5. 性能：同 tick 同目标视线缓存（近战 3~8 次射线→1 次）、`ensureTaskWeapon` 每 tick 记忆、苦力怕 13m 扫描 2~3 tick 缓存、`absorbNearby` 2 tick 节流、交战期跳过 `findPickup` BFS、`MaidPathNavigate` 暴露 `pathSearchCount`/`pathClearCount`。
  6. 群战实测（6 怪围攻 90 tick）：clearPath 11 次（约 12/百 tick，旧≈100）、A* 6~8 次、零非预期传送；反咬 2 tick 切换、爬墙 0 tick 误锁、FOLLOW 贴身 0 tick 干扰。
  7. **并发说明**：交付时检测到另一会话正改同一工作树 `client/bedrock` 模型半成品；r44 构建/验证/快照均基于「r43 快照 + 本轮战斗/HUD 文件」隔离树，未混入对方未验收改动。Git 工作树未 commit/push。FFD/Wizardry 未联测；像素级观感未人工验收。
- **r43（上一版 / 模型引擎版）· 模型引擎完善（渲染与动画对齐阶段）**：
  主 jar **`220f7efd64cdfa319694ed2f88df526958c054ac4badd36e47f812ca396acba5`**（class major 69），JUnit **209/209**（36 类，新增 MolangEvalTest 7 + BedrockControllerTest 6 + BedrockClipFormatTest 6），`verify_all` **186/7/2**（195 脚本，7 为缺 PIL/numpy），`verify_r43_model_engine` **34/0**、`verify_r42_gameplay` **24/0**、`verify_r41_brain` **38/0**、`verify_r40_combat` **30/0**；真机硬件 GL（`zink Vulkan 1.4(Turnip Adreno 750)`）全新世界 AI 回归 **FLAT 78/78、DEFAULT 78/78**，且两轮均有客户端线程数值断言 **`[TLM/model-check] PASS`**（Molang/控制器/clip 命中/BedrockClip 新格式/pass 混合掩码）。
  1. **修四个确凿引擎缺陷**：`MaidGeoBatch.flush` 旧代码 `pass == TRANSLUCENT` 使 pass 3（GLOW|TRANSLUCENT）不混合且写深度遮挡后续半透明/装备，改 `(pass & TRANSLUCENT) != 0` 并提取纯函数 `needsBlend`；`BedrockAnimation` 的 CLIP_RESOLVER 此前用 `BedrockNativeModel.modelId`（ResourceLocation 路径串）查目录恒 null——**207 个 BEDROCK 模型的包自带动画 JSON 全为死链**，改按 `maid.getModelId()` 命中；`GeoRenderMaid.renderNative` 对 `resolve()==null` 补记 `Route.NATIVE_FAILED`（P0 取证归因）；`rebuildRuntime` 补清 `bedrockClips`/`runtimeBedrockAnimations`/`runtimeControllers`/`MaidGeoModel` 姿态失败去重集合。
  2. **BedrockClip 格式覆盖（加性）**：`lerp_mode` 与 `curve` 并列、关键帧 `pre`/`post` 对象、`scale` 轨道（新增 `sampleScale`）、字符串 `loop` 走保守 Molang 判定、animation 级 `blend_weight`；r30 既有契约锚点全部保留。`SkinPackReader` 为 BEDROCK 包保留 `.json` 动画原文，`rebuildRuntime` 把包内 animation/controller JSON 编译进运行时缓存。
  3. **新增纯 Java `MolangEval`**（零 MC 依赖）：三元/比较/与或非/算术、`math.sin/cos` 角度制（对齐上游 `MathBinding`）、clamp/lerp/sqrt 等、`query|q|ysm|v|variable|t` 别名 canonicalization、`;` 赋值；解析失败安全回 0。
  4. **新增标准 `.animation_controllers.json` 状态机 `BedrockController`**：`initial_state`/Molang `transitions`/`on_entry`/`on_exit`/`blend_weight`，4 跳转移上限，按女仆弱引用保留运行时状态。**注意：上游 26.1.2 没有控制器 JSON（`GeckoContainerBuilder` 留 TODO、参考树零命中），这是净新增扩展**，默认关闭，`TLM_MODEL_CONTROLLER=1` 才叠加在既有 `BedrockAnimState.pick/fallback` 之后；默认关闭时行为与 r42 完全一致。
  5. **position 通道默认仍关**：`TLM_BEDROCK_ANIM_POS` 保留 A/B 语义；`qingluka.animation.json` 的 `Root.position` 离线数学 oracle 固化进门禁（@0.5s=-0.55 格、@0.3s 介于相邻关键帧之间）；Y 轴符号定论需真机 A/B 截图对拍，未拿到证据前不翻默认。
  6. **自检/题数**：AI 自检测 78 题不变（`caseIndex >= 78`）；新增 AutoShot `checkModelEngine()` 真机数值断言（AI 与 showcase 两条路径都挂）。首轮真机发现 case 72/52/55 三个计时/漂移项：case 72 饥饿阈值放宽（自然衰减 -1）、case 52 为旧存档爆炸余伤、case 55 为旧存档视线漂移；同版本全新世界两轮完整 FLAT/DEFAULT 均 78/78。
  7. **未覆盖边界**：像素级渲染观感无自动判据（无 PIL/numpy、无黄金图库），showcase 取证一轮被用户中断未跑完 GL 状态计数；第三方带动画 BEDROCK 包的真机视觉确认、多人/联机、人工观感未验收。Git 工作树未 commit/push。
- **r42（上一版 / 玩法补齐版）· AI 玩法与任务补齐（大规模完善阶段一）**：
  主 jar **`08029e0d1db264eb254985c7ad6f6a8e954f6111ed571920eca1ffe184b8b61e`**（class major 69），JUnit **190/190**（33 类，新增 ReachabilityPolicyTest 6 + MaidFoodPolicyTest 4），`verify_all` **185/7/2**（194 脚本，7 为缺 PIL/numpy 环境项），`verify_r42_gameplay` **24/0**、`verify_r41_brain` **38/0**、`verify_r40_combat` **30/0**；真机硬件 GL（`zink Vulkan 1.4(Turnip Adreno 750 (MESA_TURNIP))`）各自全新世界自检 **FLAT 78/78、DEFAULT 78/78 全过**（最终代码首轮完整两轮均一次全过）。
  1. 新增零 MC 依赖纯逻辑 `ai/ReachabilityPolicy` 与 `ai/MaidFoodPolicy`：短时跨 Goal 共享可达性缓存（正 120 / 负 80 tick、4 格位置格失效、32 条上限）与数据化诱惑食物/可食用 Ore 标签集合（可注册扩展）。仍 **16 个 Goal**、5 个 `requiresMovement=false`、`canUse` 纯读、`MaidGoals` `moveTo` 5 处、`MaidMovement` `moveTo`/`moveToEscape` 7 处不变。
  2. `MaidPerception` 接入 `reachable`/`rejectReachable`/`recordReachable`/`edibleBlocked`，由 `findEdible`、`StealEdibleGoal`、`WanderGoal`、`HomeMealGoal` 共用；`isTemptation` 走 `Item.REGISTRY` + `MaidFoodPolicy`，`isEdibleCake` 用 `OreDictionary.containsMatch` 兼容 `cake` + `maid_edible` 标签。
  3. `HomeMealGoal` 在含食物 `TileEntityMaidStorage` 之外新增可食用方块兜底（保留 BITES、`edibleProgress` 黑名单、`rayTraceBlocks` 隔箱射线与 80 tick 停滞超时；储物箱有食物时仍优先）。
  4. `MaidBrainAi.tickPassenger` 在 `RIDE_IDLE`/`RIDE_REST`/`PANIC` 骑乘态补近身威胁注视与受惊表情（与主人同乘玩家操控载具不强行下车）；`SnowballGoal` 消耗背包真实雪球（保留 1 颗）并支持主人手持雪球 8 格内陪玩；`FeedOwnerTaskExecutor` 对齐 r41 `hasWorkTarget`/`nextIdleWorkTick` + `MaidTargets` 预约释放。
  5. 自检 70→78（新增 case 70–77：POI 负缓存、可食用 Ore 方块偷吃、在家餐可食方块兜底、面包乞食、雪球库存消耗、骑乘威胁反应无传送、喂主人目标锁、储物箱优先于蛋糕）；`brainCaseBase` 新增 `resetMealCooldowns()` 与 `resetJoyCooldowns()` + `setEmote("")` 隔离跨题长冷却；case 31 的过时 noPath 断言改为窗口判据。
  6. **下一阶段 r43**：按用户选定的渲染与动画对齐方向，补 BEDROCK `.animation_controllers.json`/Molang 与 `BedrockClip` `position` 通道真机校准、GECKO/原生双引擎一致性；GECKO P0 缺件在用户提供具体模型/资源包/截图/日志前只做离线取证，严禁无复现盲改。
  7. **未覆盖边界**：FFD/Wizardry 模组本体不在 dev 环境（未做第三方模组真机联测）；多苦力怕混战/狭窄地形/联机/人工观感未人工验收。Git 工作树改动未 commit/push。
- **r41（历史版本）· 日常决策大脑（非战斗 Brain）全面整顿（保守不滥用传送）**：
  主 jar **`e589a4724895b3cc05a1fd222f8dc8e46ae5be80e6e70ba9c4f6ab1a7a7cd812`**（class major 69），JUnit **180/180**（31 类），`verify_all` **184/7/2**（193 脚本，7 为缺 PIL/numpy 环境项），`verify_r41_brain` **38/0**、`verify_r40_combat` **30/0**、`verify_blast_dodge_r16` **71/0**；真机硬件 GL（`zink Vulkan 1.4(Turnip Adreno 750 (MESA_TURNIP))`）全新世界自检 **FLAT 70/70、DEFAULT 70/70 全过**（最终代码首轮完整两轮均一次全过）。
  1. 新增纯逻辑 `ai/DailyBrainPolicy`（零 MC 依赖）：工作探针 60 tick 承诺窗让位（锁目标或灭火紧急任务可立即抢）、恐慌 20 tick 退出保持窗、回家 80 tick 无进展退避、漫游近点拒绝与零位移 15 tick 短重试、IDLE 座椅主人距离释放阈值。仍 **16 个 Goal**、5 个 `requiresMovement=false` 名单与 `canUse` 纯读不变。
  2. 工作探针与 `WorkGoal`：`MaidTaskExecutor` 新增只读 `hasWorkTarget()` 与 `nextIdleWorkTick(now)`（7 个执行器薄覆写）；锁目标期间 `WorkGoal` 保持 `canUse/canContinue` 且 `busy=false` 不清路径不丢预约，无目标空闲退避对齐执行器内部真实冷却；`WorkRetry.recordAt` 写绝对时间戳。仲裁器新增 `Lifecycle.canPreempt` 默认钩子与 `runningChecked` 防循环耗尽误 tick；`canUse` 中 `WorkGoal` 仍只读。
  3. 拾取与偷吃预约/黑名单闭环：`findPickup`/`hasTarget` 查 `MaidTargets.available`；`PickupGoal` 抢预约或 `trackPickup` 失败调 `p.rejectPickup` 写 100 tick 黑名单；`StealEdibleGoal` 不可达写 `p.rejectEdible`，`findEdible` 过滤 `edibleProgress` 自动换第二块蛋糕。
  4. 恐慌统一与逃生真跨栏：`threatNear` 改每 tick 快照（含 LOS/存活）；`PanicGoal` 同源消费引擎 `panicking`；`clearStaleHurt` 在引擎 PANIC（含保持窗）期间不再调 `clearPanic`（修保持窗被擦导致每 5~10 tick 翻转）；`EntityMaid.clearPanic` 同步 `brain().resetPanicHold()`。`PanicGoal` 无进展/低 `workRange` 进入 `directEscape` 模式并**每 tick 重发** `fleeEscape`（原版 `EntityMoveHelper` 每 tick 把 `MOVE_TO` 消费回 `WAIT`）；`moveToEscape` 对家园外落点清截断 A* 路径直接 `walkDirectlyTowards` 跨栏，恐慌期间豁免 `enforceHomeBoundary`；借 `lastThreat` 逃到 **11m 缓冲带**再停（避开 8m 传感器半径=触发半径的边缘重触发）；缺氧 `seekingAir` 期间不举盾。
  5. 回家/漫游/睡眠/娱乐/乞食/在家餐/座椅：`HomeGoal` 80 tick 无进展退避 80 tick + 5 tick 寻路节流（零传送）；`WanderGoal` 跳过 <3 格近点、零位移写 15 tick 短冷却；`RestGoal` 160 tick 找床时限；`MaidSleeping` `canReach` + 上床视线；`JoyGoal` 找椅超时退避；`HomeMealGoal` 停滞超时与隔箱射线；`BegGoal` 5 tick 节流与单次停步；`EntitySit` IDLE 分支用 `idleSeatAllowed` 让走远主人不被坐椅拖住。
  6. 自检 62→70（新增 case 62–69：被预约掉落物不空转、无目标工作探针让位拾取、锁目标冷却内不反复重进、低 `workRange` 仍逃跑、跨家栏逃生与干净停步、恐慌边界滞回、不可达家中心退避零传送、封死近蛋糕跳吃第二块）；`brainCaseBase` 清理旧题空中残块与地面遗留掉落物并显式重置跟踪字段，`resetIdleGoalCooldowns` 只在 case 6 与新题基座调用。
  7. **未覆盖边界**：FFD/Wizardry 模组本体不在 dev 环境（未做第三方模组真机联测）；多苦力怕混战/狭窄地形/联机/人工观感未人工验收。Git 工作树改动未 commit/push。
- **r40（战斗回退点）· 女仆战斗逻辑重做：护主跟队 + 战术走位 + 非工作反应式自卫护主**（用户要求不照抄上游）：
  主 jar **`4feef42c3be8ce377640fc8ef73a5d44eb273e3541cf55178e87846368cdb2f5`**（class major 69），JUnit **173/173**（30 类），`verify_all` **183/7/2**（7 为缺 PIL/numpy），`verify_r40_combat` **30/0**、`verify_r39_fixes` **16/0**、`verify_r38_fixes` **25/0**；真机硬件 GL（`zink Vulkan 1.4(Turnip Adreno 750 (MESA_TURNIP))`）自检 **FLAT 62/62、DEFAULT 62/62 全过**。
  1. 新增纯逻辑 `ai/CombatPolicy`、`ai/CombatPositioning`、`ai/WeaponCadence`（零 MC 依赖，可离线 JUnit），仍保持 **16 个 Goal**（`CombatGoal.scope` 改 `CORE` 内聚模式许可）。
  2. 站位/跟队：废弃上游 `0.2/0.5` 比例走位（弓旧逻辑在 3~7.5、弩在 1.6~4 贴脸），改距离保持带纯横移 + 圈外缓冲线边退边射 + 安全落点探测；远程跟队让位与武器射程解耦，主人拉远优先步行归队到支援距离带再开火（归队段不频繁传送），不再原地恋战或死拉 2 格。
  3. 目标与日程：非 `WORK` 时段不主动猎杀普通野怪，保留自卫/护主/协同/近苦力怕反应式反击并支持坐姿/睡床遇袭起身；普通目标 12 tick 周期重评分带切换裕度；紧急同档目标最小持有与距离优势迟滞（主人威胁秒切）。修 `targetingAlly` 把「打女仆本人」混同护主的旧语义混淆（`isOwnerThreatTarget` 严格排除 victim==maid），`isProvoked` 保留事件驱动（case 15 契约不动）。
  4. 苦力怕：补刀/护主锁定用 `pinCreeperTarget` 防同 tick 被 `priorityTarget` 覆盖；远程撤出圈且引信仍烧时恢复圈外边退边射而非站桩看戏。r35 红线全保留（无苦力怕躲女仆、无踹飞冲量）。
  5. 武器/近战：弓 24 tick 短暂遮挡宽限持满待射 + 提前量 + 弹丸方块遮挡复核 + 持续挡线 80 tick 拉黑重选；近战副手盾改为冷却窗口举、追击与出手收盾全速 + 火焰附加；FFD 弩装完即射无 20~39 干等、断粮走灵力箭不空装填、蓄力不空挥臂；法杖任意远程任务走 `tryCastDetailed` 且不支持/缺蓝超时切近战兜底；弹幕无 enders_ender 不锁末影人、耐久槽位回写、弹丸穿过友方不自毁。r39 四层 `ensureTaskWeapon`/`canEngage`/四处空手门控保留，且和平无目标时不乱收主手物品、第 3 层扫描 10 tick 节流。
  6. 自检 55→62（新增 case 55–61），AutoShot 等待上限 3600→7200；新增通用脚本 `tools/run_ai_selftest.sh`。真机环境教训：空闲 GradleDaemon 曾占满 4 GB zram swap 导致客户端 unprotect 阶段假死，已清理；启动脚本去掉 `MESA_LOADER_DRIVER_OVERRIDE` 环境覆盖。
  7. **未覆盖边界**：FFD/Wizardry 模组本体不在 dev 环境（仅纯 JUnit + 静态验证，未做第三方模组真机联测）；多苦力怕混战/狭窄地形/联机/人工观感未人工验收；第二轮 `idle_wander` 偶发计时漂移 FAIL（首轮与最终两轮均 PASS）。Git 工作树改动未 commit/push。
- **r39（历史回退点）· 修复 r38 空手闸门过严导致的战斗变差**：主 jar **`3e61627569c400c031db759c1d05246fe85eb0cc674b9d567b76f66a897a8fd9`**（class major 69），JUnit **160/160**，`verify_all` **182/7/2**（7 为缺 PIL/numpy），`verify_r39_fixes` **16/0**、`verify_r38_fixes` **25/0**。
  1. **用户反馈**：「你修 r38 把女仆的战斗逻辑变差了，r37 就做的还不错」——r38 的 `ensureTaskWeapon` 要求主手正拿本任务理想武器，否则停战，拿剑的远程女仆/弓用坏的女仆全部站桩。
  2. **修复**：`MaidCombatLogic.ensureTaskWeapon` 改四层（理想武器在手→开战；背包有→换装开战；**主手有任意物品→开战，执行器 `canShoot=false` 退回近战**；真·空手→不索敌/不攻击/清目标）；新增只读 `canEngage` 替换苦力怕补刀/护主锁定里过严的 `hasTaskWeapon`。空手契约四处门控原样保留。
  3. **自检**：新增 case 54 `ranged_sword_falls_back_to_melee`（远程任务+主手剑+背包无弓，僵尸 HP 20→0 被打死），自检 53→55；case 53 空手不攻击保留。真机 **55/55 全过**（FD750，FLAT）。
  4. r38 的神龛闪烁/魂符/空手不攻击修复均保留未回退。
- **r38（历史回退点）· 神龛像素闪烁 + 魂符创造栏 + 空手不攻击**：主 jar **`2cd81ed0c106e404a145aae75e4a9efc7ebeeddaa36447b65f1d3efbc0e2098f`**（class major 69），JUnit **160/160**，`verify_all` **181/7/2**（7 为缺 PIL/numpy），`verify_r38_fixes` **25/0**、`verify_r36_display_tombstone` **54/0**。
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

> 当前交付为 **r68（2027-01-02）**，已提交并推送 GitHub `main`（tag `v2.0.0-outlands-r68`），GitHub Release 已同步。回退首选 **r61**（`dc326946b1422ccf052f09052ed22402585cbbba7e1803a771dbc335447c8cbe`，含手办/雕像/凿子与 r53–r61 全部功能；本地历史安装/源码/交接包完整保留）、r60/r59/r58/r57/r56/r55/r54/r53、r52（`78acc1f691e5ef4db0baad6785a3588a5d7341cfe54da1526262da5c51f5c0c1`）及更早版本均完整保留；r62–r67 已整体归档至 `/home/Gold/Pictures/.归档-r62至r67/`。

- **GitHub 仓库**：`https://github.com/ca-yileina/touhou-little-maid-outlands`（Public，r68 已推送；HEAD 以 git log 为准）；本地工作树 `/home/Gold/Videos/touhou-little-maid-outlands`。
- **GitHub Release**：`https://github.com/ca-yileina/touhou-little-maid-outlands/releases/tag/v2.0.0-outlands-r68`（主 jar `32f29a292261d7805f08236e7c0f793dd14174d919b8f6f50ec5cf7c5d73341e`、SauriaLib `d0b664e6f80c92b848eb336e6cbde5bde0fd5fdbce93c555736bc29c1de65989`、`INSTALL.txt`、`GUIDE.txt`、`SHA256.txt`，另含 sources/dev jar；说明来自仓库 `安装说明.txt`）。
- **主模组 jar**：`touhou_little_maid-2.0.0-outlands.jar`，SHA-256 `32f29a292261d7805f08236e7c0f793dd14174d919b8f6f50ec5cf7c5d73341e`（class major 69）；dev jar `fe8859777c8cda792f560b28aa4cc99163b15b400ce15b81ee1a55b38aa4c502`。
- **必需前置**：`libs/SauriaLib-3.2.0-outlands-test.jar`（modid `geckolib3`；SHA-256 `d0b664e6f80c92b848eb336e6cbde5bde0fd5fdbce93c555736bc29c1de65989`）。
- **源码快照**：`02-源码包/TLM-2.0.0-outlands-2027-01-02-r68-src.zip`（顶层 `工程/` + 根文档 + `SHA256SUMS.txt`）。
- **安装包**：`03-安装包/TLM-2.0.0-outlands-2027-01-02-r68.zip`（+ `.sha256`），含 `mods/`、`LICENSE.md`、`上手指南.txt`、`安装说明.txt`、`验证/`、`SHA256SUMS.txt`；**交接包**：`01-交接包/TLM-2.0.0-outlands-2027-01-02-r68-handoff.zip`（+ `.sha256`），含交接文档、`验证/`、`交付物清单.txt` 与 `SHA256SUMS.txt`。r67–r31 全部原样保留。
- **验证证据目录**：`/home/Gold/Pictures/.r61-evidence/无手办/`（r68 验证摘要、PROJECT-FACTS、构建日志、JUnit 计数、`verify_all` 日志与打包日志）。
- **完整归档源码树**：`02-源码包/TLM-2.0.0-outlands-2026-12-15-r7-src/`（目录名 r7 为历史原因）。
- **离线依赖**：`TLM-check.edDUUK/pinned-libs/` 与 `~/.gradle/caches/unimined/maven`，勿删。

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

## 3. 验证状态速查（当前 r68，历史数字见 CHANGELOG / 各版本记录）

- 构建：JDK 25 离线 `jar test` BUILD SUCCESSFUL，class major 69；主 jar `32f29a292261d7805f08236e7c0f793dd14174d919b8f6f50ec5cf7c5d73341e`。
- JUnit：**303/303**（53 类，0 失败 / 0 错误 / 0 跳过；较 r61 少 5 项手办/雕像相关用例）。
- 全量门禁：`python3 tools/verify_all.py` → **194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（207 脚本）；11 项 FAIL 与 2 项 SKIP 与 r61 原始基线完全一致（缺 PIL/numpy、缺上游参考路径及历史源码断言），无代码回归；16 个门禁已同步移除断言。
- 专项门禁：`verify_r61_backup` **30/0**、`verify_global_config` **41/0**、`verify_r60_wireless_io` **25/0**、`verify_r59_schedule` **30/0**、`verify_r58_life` **31/0**、`verify_r52_tab_particle` **15/0**、`verify_mod_name_consistency` **11/0**、`verify_r36_display_tombstone` **57/0**、`verify_manual_port` **58/0**、`verify_altar_r48` **51/0**、`verify_altar_model_parity` **22/0**、`verify_r47_core_fixes` **25/0**、`verify_lang_coverage` 0 问题。
- 真机：**r68 未跑真机**（纯离线验证）；代码自检 107 题（0–106），r59–r68 均未跑真机。最近真机全量基线为 r58 FLAT/DEFAULT 102/102（含已移除的手办/雕像/凿子与第 4 页签，不代表 r68 通过）；r50 Patchouli 7 页截图、r48 FLAT 86/86 属历史记录。证据见安装包 `验证/` 与 r68 证据目录。
- CI：`.github/workflows/build.yml` 在 main 与 tag `v2.0.0-outlands-r68` 触发构建，Release 附带主 jar、sources/dev jar、SauriaLib、`INSTALL.txt`、`GUIDE.txt` 与 `SHA256.txt`（Release 说明取自 `安装说明.txt`）。

## 4. build 265 时代改动（历史，详见 `CHANGELOG.md`）

1. **女仆 AI 对齐上游**：水中行为（`MaidWater` 正交层、`WATER_SWIMMING`）；按上游重做苦力怕处理（8 格威胁记忆、家园半径逃跑、同乘载具规则；其中「苦力怕躲女仆」`CreeperAvoidMaidGoal` 已在 r17 按用户要求移除）；REST/Joy 分层；进食黑名单与任务 `enableEating`；雪球主/副手；引雷三叉戟 6 格内不掷、远程射程 48/64/64/48；家模式岗位中心与越界清理；`isRideable` 载具门控。
2. **Patchouli 手册联动**：主界面第 0 位「任务手册」按钮；`OpenPatchouliBookEvent` + 零硬依赖反射打开默认手册；缺 Patchouli 提示页与首次登录聊天提示；创造栏/配方修复（`memorizable_gensokyo` Forge 1.12.2 格式）；78 页 `altar_recipe` → `spotlight`、2 页内联 `multiblock` → `text`（r45 后已恢复祭坛 `multiblock` 交互预览与反射注册，见 `compat/patchouli/MultiblockRegistry.java`）。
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
2. **仍待人工/真机确认**：r40–r45 的自动化真机 AI 自检已在 FLAT/DEFAULT 世界全过（r45 FLAT 86/86 + model-check），r47/r48 真机 FLAT 86/86、r50 Patchouli 7 页截图已核对；r54（含 r53）真机 FLAT 86/86 已在 Xvfb `:93` + llvmpipe 通过。**最近一次真机全量基线为 r58 FLAT/DEFAULT 102/102**（含野餐与已移除的雕像/手办/凿子及第 4 页签），r59–r68 均未跑真机；硬件 zink Vulkan Turnip、DEFAULT 地形、人工走位、家具/神龛/墓碑视觉观感、破坏粒子与创造栏观感、狭窄地形、多只点燃苦力怕夹击、封闭深水出水、旧存档移除手办/雕像/凿子后的兼容、正式联机与第三方模型包仍待验收。不要在报告中写成全部已通过。
3. **功能缺口（与上游对齐但尚未移植）**：AI 非 1:1 复刻（Brain/Sensor 无 1.12.2 对应设施）；水下已有 `MaidWaterNav` 三维六向寻路、有顶换气 BFS、100/140 换气滞回与水肺药水饮用，但 `MaidWaterNav` 是独立有界 A* 而非上游 `MaidUnderWaterNodeEvaluator` 接入原版 `PathNavigate` 的 1:1 复刻，游泳姿态/动画与复杂自然水域行为也非完全等价；野餐篮/5×5 野餐垫/零食柜与女仆入座进食已实现（r58 起，r68 保留），完整上游餐食菜单/POI 仍非等价移植（r42 的 `MaidFoodPolicy` + `maid_edible` 可偷吃方块判定保留）；手办/雕像/凿子在 r68 已从主线移除（留待后续完善，r61 回退包保留）；无完整 POI 管理器；GUI 近似实现；Bedrock `.animation_controllers.json` 状态机已实现但默认关闭（`BedrockAnimController`）。
4. **r47 核心修复（历史记录）**：女仆 AI/战斗 5 个 P0（坐姿 WORK 护主唤醒、普通重扫保护护主目标、多苦力怕全量校验、喂食锁释放、弹幕自撞消亡）与 BEDROCK 动画引擎 4 个 P0（脚本路径选状态、片段时钟重置、Molang 字符串关键帧、扩展 Molang 函数与头部符号）；P1 性能/渲染（弹幕提前量与节流、雪球扫描节流、TESR alpha 混合、SlashBlade 原生层、确定性骨骼、家具缓存失效）。
5. **已知有意保留的本地差异**：小号非硬传送、远程无箭矢回落、妖精视线/40tick 放弃、扫帚手感参数、信标简化、剪毛自动吸取、椅子判定等，不要当成 bug 盲改。
6. 改动流程：仓库已 git 化，先 `git status` 确认干净并跑 `python3 tools/verify_all.py` 记录基线 → 改代码并补专项门禁 → 构建 / JUnit / 全量门禁 → 更新 `CHANGELOG.md` / `AI-HANDOFF.md` / 归档 `PROJECT-FACTS.json` 与 `00-工作区导览.md`，必要时重建源码与安装包并刷新 `SHA256SUMS.txt` → commit 并 push `main`。

## 6. 常见坑（已踩过）

- 硬约束：JDK 25、class major 69、Outlands/Cleanroom；JDK 8 / `--release 8` 都不可用。
- **苦力怕策略多次翻转**：r20/r26 曾恢复「苦力怕躲女仆」，r35 已按用户要求彻底删除 `CreeperAvoidMaidGoal` / `MaidWorldEvents` 与旧 `BlastSense` / `MaidCreeperFuse`，现行为是 `CreeperDoctrine` + `MaidCreeperDefense`；旧记录仅作历史。
- **战斗门控与战术核心**：r38 引入「空手不攻击」，r39 修正过严门控，r40 重做纯决策站位/日程/迟滞层（`CombatPolicy`/`CombatPositioning`/`WeaponCadence`）；改战斗前先看 `tools/verify_r40_combat.py`、`verify_r39_fixes.py` 与 `verify_r38_fixes.py`。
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
- 门禁：`tools/verify_all.py`、`tools/verify_*`；近期专项 `verify_r61_backup.py`、`verify_r60_wireless_io.py`、`verify_r59_schedule.py`、`verify_r58_life.py`、`verify_r52_tab_particle.py`、`verify_r39_fixes.py`、`verify_r38_fixes.py`、`verify_r36_display_tombstone.py`、`verify_bedrock_furniture_models.py`、`verify_blast_dodge_r16.py`、`verify_task_parity_r16.py`、`verify_flat_face_r16.py`、`verify_ai_r17.py`、`verify_r17_audit_fixes.py`、`verify_r18_fixes.py`、`verify_r19_fixes.py`
- 上游参照：归档工作区 `参考-上游26.1.2/`（版本 26.1.2）；历史变更：`CHANGELOG.md`
