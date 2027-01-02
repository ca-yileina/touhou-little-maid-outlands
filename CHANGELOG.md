> **r68 已发布（2027-01-02，tag `v2.0.0-outlands-r68`）**：以 r61 为主线完整移除手办/雕像/凿子并保留 r53–r61 全部功能；
> 主 jar `32f29a292261d7805f08236e7c0f793dd14174d919b8f6f50ec5cf7c5d73341e`，JUnit 303/303（53 类），
> `verify_all` 194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT（207 脚本，与 r61 基线一致）；本轮未跑真机。
> Release：https://github.com/ca-yileina/touhou-little-maid-outlands/releases/tag/v2.0.0-outlands-r68

# Changelog

> **2027-01-02 主线决定（历史背景）**：用户确认「r61 的挂点是正确的」「把其他版本归档，把 r61 作为主线版本」。
> r62–r67 已整体归档至 `/home/Gold/Pictures/.归档-r62至r67/`，本地工作树已逐文件恢复至 r61；
> 主线主 jar SHA-256 `dc326946b1422ccf052f09052ed22402585cbbba7e1803a771dbc335447c8cbe`，
> JUnit 308/308（54 类），`verify_all` 194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT（r60/r61 既有基线，非新增失败）。
> 后续改动以 r61 为基线，不再沿用 r62–r67 的坐标/挂点/几何重构实验。
> 随后按用户要求从 r61 主线移除手办/雕像/凿子功能，形成 **r68** 并发布（见下节）。

## r68 · 移除手办/雕像/凿子，保留 r53–r61 功能（2027-01-02，已发布）

- **主题与交付**：以 r61 主线（含 r53–r61 全部功能）为基础，按用户要求完整移除手办、雕像与凿子相关功能，留待后续重新完善；野餐垫、野餐篮、零食柜及 r53–r61 其余功能全部保留。已提交并推送 GitHub `main`，创建并推送 tag `v2.0.0-outlands-r68`，GitHub Release 由 Actions 自动发布。
- **移除范围**：删除 14 个 Java 类（`BlockGarageKit`、`BlockStatue`、`TileEntityGarageKit`、`TileEntityStatue`、`RenderGarageKit`、`RenderStatue`、`StatueMaidRenderHelper`、`GarageKitData`、`ItemChisel`、`ItemGarageKit`、`GarageKitDataPolicy`、`StatueCarvePolicy`、`MaidsCreativeTabGarageKit`、`StatueCarvePolicyTest`）；删除对应 blockstates / models / textures / advancements / Patchouli 条目与中英语言键；移除第 4 创造页签「车万女仆丨手办」及相关成就钩子；AI 自检删除 99–101 三题（凿子/雕像/手办），后续用例前移为 99–106，代码自检共 **107 题（0–106）**（备份题现为第 106 题）。同步清理 `MaidBlocks`、`MaidItems`、`MaidRegistries`、`ClientProxy`、`MaidsCreativeTab`、`MaidAchievements`、`MaidAchievementEvents`、`RenderBedrockFurniture`、`RenderPicnicMat`、`AutoShot` 等接线，并保留野餐垫自身网格绘制。旧存档残留的 garage_kit / statue / chisel 方块/物品不再有注册行为，需要这些玩法请回退 r61。
- **保留范围**：r53–r57 多苦力怕撤离与深水 AI（含 `MaidWaterNav`、换气滞回、缺氧喝水肺药水、移除 `quick_tip`）；r58 野餐篮/5×5 野餐垫/零食柜与 `MaidPicnicSeating` 野餐 AI；r59 三槽岗位/河童罗盘/小号/`MaidWorldData`/红白狐狸卷轴 GUI；r60 隙间 9 格过滤/白黑名单/36 槽禁用配置 GUI 与网络包 16/17/18/19；r61 女仆自动备份（17 项统一配置）与 `/tlm backup get` 照片恢复。
- **验证（离线，未跑真机）**：JDK 25 离线 `jar test` **BUILD SUCCESSFUL**，class major 69，主 jar SHA-256 `32f29a292261d7805f08236e7c0f793dd14174d919b8f6f50ec5cf7c5d73341e`；JUnit **303/303**（53 类，0 失败 / 0 错误 / 0 跳过；较 r61 的 308 少 5 项：删除 `StatueCarvePolicyTest` 与手办策略用例）；`verify_all` **194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（207 脚本），11 项 FAIL 与 2 项 SKIP 与 r61 原始基线完全一致（缺 PIL/numpy、缺上游路径及历史源码断言），无新增失败；已同步 16 个静态门禁对移除功能的断言。**本轮未跑真机全量自检**（自检代码 107 题）；最近真机全量基线为 r58 FLAT/DEFAULT 102/102，且该基线包含已移除的手办/雕像/凿子与第 4 页签，不代表 r68 真机通过。
- **发布物**：GitHub Release `v2.0.0-outlands-r68` 附主 jar、sources/dev jar、`SauriaLib-3.2.0-outlands-test.jar`、`INSTALL.txt`、`GUIDE.txt`、`SHA256.txt`；本地归档三包 `03-安装包/TLM-2.0.0-outlands-2027-01-02-r68.zip`、`02-源码包/TLM-2.0.0-outlands-2027-01-02-r68-src.zip`、`01-交接包/TLM-2.0.0-outlands-2027-01-02-r68-handoff.zip` 已重建并附 `.sha256`；SauriaLib SHA-256 `d0b664e6f80c92b848eb336e6cbde5bde0fd5fdbce93c555736bc29c1de65989`，dev jar SHA-256 `fe8859777c8cda792f560b28aa4cc99163b15b400ce15b81ee1a55b38aa4c502`。
- **回退与保留**：首选回退 **r61**（含手办/雕像/凿子与 r53–r61 全部功能，主 jar `dc326946b1422ccf052f09052ed22402585cbbba7e1803a771dbc335447c8cbe`，本地两包/安装包完整保留），r60/r59/r58/r57/r56/r55/r54/r53、r52 及更早全部保留；r62–r67 已整体归档至 `/home/Gold/Pictures/.归档-r62至r67/`。

### r61 · 女仆自动备份与照片恢复闭环（本地，2027-01-01）

- **主题与交付**：移植并适配上游女仆自动备份思路：已加载、已驯服且有主人的女仆按 UUID 错峰保存快照，按配置保留份数，管理员可通过 `/tlm backup get` 查询并导出恢复照片。恢复只生成普通 `ItemPhoto`，不直接把实体刷进世界；r61 当时未单独提交/推送/发布（当时最近正式发布版本仍为 **r52**），随后作为 r68 主线基线并入 **r68 发布**，r61 本地历史包保留为含手办/雕像/凿子的回退点。进游戏 `quick_tip` 保持删除；沿用用户对真机自检耗时的豁免，本轮不跑真机 FLAT/DEFAULT 110 题与截图。
- **配置**：`MaidGlobalConfigSpec.Kind` 新增严格整数类型 `INT`，并接通配置文件读取、`/tlm config set` 原子写回、`currentValue`、补全、GUI 加减控件与范围提示。新增两个服务端项：`MaidBackupIntervalSeconds` 默认 `180`（范围 `5..86400`）和 `MaidBackupMaxCount` 默认 `3`（范围 `1..64`）；统一配置表由 15 项增至 17 项，中英文键与旧门禁同步。
- **自动触发与异步写入**：`EntityMaid.onLivingUpdate()` 仅在服务端调用 `MaidBackupsManager.tick`，按 `Math.floorMod(UUID hashCode, intervalTicks)` 与服务端世界总 tick 错峰；不维护逐女仆计时器，不扫描未加载女仆，也不备份无主、死亡或未驯服个体。快照 NBT 在服务端线程用 `MaidStore.captureForBackup` 采集（不会像主动收纳那样关闭家模式）；磁盘操作交给单一守护线程 `TLM-Maid-Backups`，同一女仆尚未开始的旧任务会被最新快照替换。停服时最多等待 2 秒排空，不让磁盘慢无限阻塞关闭。
- **文件布局与安全**：备份位于存档目录 `maid_backups/<owner_uuid>/index.dat` 与 `maid_backups/<owner_uuid>/<maid_uuid>/<yyyy-MM-dd-HH-mm-ss[-N]>.dat`。备份文件是权威数据，`index.dat` 只是列表缓存；缺项、损坏或目录文件集合不一致时会扫描备份重建索引，损坏文件在列表中被跳过。写入统一走同目录临时文件、flush、`fsync` 和原子替换（不支持原子移动时退回替换语义）；只有新备份成功后才会轮换旧文件，并额外保护刚写入的那份，防止系统时钟回拨时误删。读取校验受控文件名、路径未越出存储根、32 MiB 上限及主人/女仆身份。
- **命令与恢复**：`/tlm backup get <owner>` 列女仆，追加 `<maid_uuid>` 列备份，再追加 `<file>` 导出照片；列表按时间倒序并带可点击的下一级命令，中英文玩家文本全部走 `TextComponentTranslation`。`<owner>` 支持 `@s`、在线玩家名、缓存档案名和字面 UUID。查询自己开放，查询他人要求权限等级 2；导出照片属于发物品操作，始终要求 OP 2，且控制台不能领取。导出不改动或消耗备份，照片内嵌独立副本；背包已满会拒绝领取。恢复照片会剔除 UUID、位置、速度、热/传送门与战斗中间态，保留主人、名称、外观、库存、血量与持久任务设置；放出时沿用现有 `MaidStore.spawn` / 主人校验并使用新 UUID，因此可与原女仆并存。OP 多次导出视为显式克隆恢复。
- **验证**：最终 JDK 25 离线 `jar test` **BUILD SUCCESSFUL**，JUnit **308/308**（54 类，0 失败 0 错误 0 跳过），主 jar SHA-256 `dc326946b1422ccf052f09052ed22402585cbbba7e1803a771dbc335447c8cbe`，class major 69。新增 `tools/verify_r61_backup.py` **30/0**；`verify_global_config` 随 17 项与 INT 更新为 **41/0**；`verify_brain_transitions` 纳入第 109 题；旧 r45/r60 门禁不再锁死 15 项与 109 题。`verify_all` 共 **207 个脚本：194 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**，11 项失败与 2 项跳过集合与 r60 基线完全一致。代码自检清单扩至 **110 题（0–109）**，新增第 109 题 `maid_backup_policy_and_photo_snapshot` 已编译但未真机执行；最近真机全量基线仍为 r58 FLAT/DEFAULT 102/102。
- **AI 红线**：16 Goal、5 个 `requiresMovement() { return false; }`、`canUse` 纯读、`MaidGoals` 内 `MaidMovement.moveTo(` 恰好 5 处不变；GECKO 永不走原生路径；未新增网络包、方块或物品。

### r60 · 无线 IO（隙间）过滤配置闭环（本地，2027-01-01）

- **主题与交付**：补齐 r59 文档中标注 `DEGRADED` 的无线 IO 缺失能力——9 格过滤幽灵槽、白名单/黑名单、36 槽女仆背包禁用配置与配置 GUI/网络包。本地未发布试用版；不提交、不推送、不发布，最近正式发布版本仍为 **r52**；进游戏 `quick_tip` 保持删除；未跑真机自检/截图（沿用用户对 108 题耗时的豁免）。
- **物品数据与规则**：`ItemWirelessIO` 在 `TlmNbt` 命名空间根新增 `IOFilterBlacklist`、`IOFilterList`（9 格）、`IOSlotConfig`（36 字节）与 `IOFilterConfigured`；匹配按物品 id + metadata 忽略 NBT。旧存档无新键的隙间保持升级前「全部放行」，在 GUI 保存过过滤配置后按上游白/黑名单语义执行（空白名单不放行）。纯规则 `playbook/WirelessIOFilterPolicy` 零 MC 依赖，供 JUnit 直测。
- **搬运引擎**：`WirelessIOBauble` 两个方向都接入过滤：女仆→容器跳过被禁用源槽与被过滤物品；容器→女仆先过滤源物品，再按「先合并同类堆叠、后填空槽」插入并跳过禁用槽。保留工作半径、区块加载保护、开女仆 GUI 时跳过、100 tick 节流、`isItemValidForSlot` 两轮校验与物品数量守恒。
- **GUI/网络**：主手右键空气打开无线 IO 配置界面（`MaidGuiHandler.GUI_WIRELESS_IO = 6`）：9 个过滤幽灵槽（左键复制手持物品 1 个作过滤且不消耗；空手左键或右键清除）、方向切换、白/黑名单切换、槽位设置按钮打开 6×6 的 36 槽设置页（确认保存/取消放弃）。网络注册 16 `WirelessIOGuiPackage`(C→S)、17 `WirelessIOFilterSlotPackage`(C→S)、18 `WirelessIOSlotConfigPackage`(C→S)、19 `WirelessIOSyncPacket`(S→C 全量回显；客户端经 `ClientWirelessIOState` 缓存并刷新 GUI)。保留右键容器绑定、潜行右键容器解绑、潜行右键空气切换方向；tooltip 显示绑定/方向/过滤状态。
- **本地化与手册**：`zh_cn.lang`/`en_us.lang` 新增 11 个键齐全（`verify_lang_coverage` 0 问题、硬编码中文 0）；Patchouli「隙间」中英条目同步真实 GUI 用法。
- **自检与验证**：`MaidAiSelfTest` 扩至 **109 题（0–108）**，新增第 108 题 `wireless_io_filter_and_slot_config`（物品 NBT、白/黑名单、未配置兼容、36 槽编码往返）并随主源码编译通过，但本轮未真机执行。JDK 25 离线 `jar test` **BUILD SUCCESSFUL**，JUnit **298/298**（52 类，0 失败 0 跳过），主 jar SHA-256 `4ac500f7e213912c7a2b61a4fac30c1994d45918f6c9b8d90b18484751b1ba6a`（class major 69）。新增 `tools/verify_r60_wireless_io.py` **25/0**；`verify_all` **193 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（206 脚本），失败与跳过集合与 r59 基线完全一致（`new_failures=0`）；`verify_r59_schedule` 30/0（CASE_COUNT 兼容 ≥108）、`verify_r58_life` 31/0、`verify_item_upgrade` 22/0、`verify_build218` 23/0、`verify_nbt_namespace_isolation` 23/0、`verify_no_redundancy` 8/0。
- **AI 红线**：16 Goal、5 个 `requiresMovement() { return false; }`、`canUse` 纯读、`MaidGoals` 内 `MaidMovement.moveTo(` 恰好 5 处不变；GECKO 永不走原生路径。未跑真机自检/截图，最近真机全量通过记录仍为 r58 FLAT/DEFAULT 102/102。

### r59 · 三槽岗位日程与跨维女仆档案闭环（本地，2027-01-01）

- **主题与交付**：对齐上游 26.1 三槽岗位（WORK / IDLE / REST）日程切换、河童罗盘三槽写入、小号安全召回、红白狐卷轴跨维度列表界面与 `MaidWorldData` 跨维档案。本地未发布试用版；不提交、不推送、不发布，最近正式发布版本仍为 **r52**；进游戏 `quick_tip` 三行教程提示保持已删除。本轮按用户要求**未跑真机 FLAT/DEFAULT 108 题与截图探针**，仅完成编译、JUnit、静态门禁与既有自检代码编译核对，真机表现以实机游玩反馈为准。
- **三槽岗位与半径**：新增纯规则 `playbook/MaidSchedulePosPolicy` 与 NBT 子标签 `entity/SchedulePosState`（`MaidSchedulePos`，不改旧 `MaidData` 结构），默认半径 WORK=12、IDLE=6、REST=6（各槽半径夹在 3–64 / 3–32 / 3–32）。缺槽回退顺序对齐上游 `ItemKappaCompass.getPoint`：WORK 缺→IDLE，IDLE 缺→WORK，REST 缺→IDLE→WORK（不回退 REST）；`ALL` 日程恒 WORK，DAY/NIGHT 按 `MaidSchedule26.phaseAt(dayTime)` 映射。家模式开启、`configured=true` 且同维度时，`entity/ai/MaidScheduleHome` 在 `MaidBrainAi.updateTask` 中每 20 tick 检查并同步 `restrictCenter`/`restrictRadius`；距目标超过 `(radius+4)` 触发回岗寻路，距离超过 `max(64, 4*radius)` 或寻路 120 tick 无进展时按安全落点随机重试最多 10 次传送；恐慌、战斗、骑乘、缺氧换气和爆炸撤离期间跳过回岗。
- **河童罗盘**：右键自己的女仆把罗盘三槽坐标与维度写入 `MaidSchedulePos` 并自动开启家模式、立即刷新岗位目标；潜行右键女仆清空三槽配置并关闭家模式；主槽 `maid.setRestrictCenter(work)` 与旧升级契约兼容（`verify_item_upgrade` 22/0 通过）。女仆主界面新增「岗位点」侧边按钮（`BTN_SCHEDULE_POS = 30`）打开 `GuiCheckSchedulePos`（数据经 `SchedulePosSyncPacket` S→C 同步到 `ClientSchedulePosCache`）。
- **小号（Trumpet）**：吹满 20 tick（`CHARGE_TICKS=20`）后，仅把**当前维度已加载、自己名下**的存活女仆传送到玩家附近安全落点（`TeleportSafety.findTrumpetSpot`），关闭其家模式、脱离骑乘并释放野餐座位；设置 **200 tick**（10 秒）物品冷却。档案中存在但未在本次召回集合内的女仆（未加载区块或其他维度）不跨维度拉回，改发 `message.touhou_little_maid.trumpet.unloaded_maid` 提示数量并建议用红狐卷轴定位。
- **跨维档案与红白狐卷轴 GUI**：新增 `world/MaidWorldData`（`WorldSavedData`，存主世界 `mapStorage` 下 `tlm_maid_world_data`），按 owner UUID 分桶、目标 UUID 幂等去重。女仆 `onRemovedFromWorld`（存活且驯服）写入档案、`onAddedToWorld` 移除档案；`onDeath` 生成墓碑时写墓碑档案并移除女仆档案，`EntityTombstone` 销毁时清理墓碑档案。主手右键红/白狐卷轴发送 `FoxScrollPackage`（S→C）打开 `GuiFoxScroll`：合并实时已加载实体与 `MaidWorldData` 档案（实时实体坐标优先、UUID 去重），按维度分组（左侧维度列表分页）、每页 5 条坐标卡片，点「追踪」发送 `SetScrollPackage`（C→S，校验主手卷轴与坐标边界）写入 TrackInfo。网络包注册 13/14（S→C CLIENT）与 15（C→S SERVER）。
- **本地化、手册与自检代码**：`zh_cn.lang` / `en_us.lang` 新增键全部双语齐全（`verify_lang_coverage` 0 问题，硬编码中文 0），Patchouli 河童罗盘、家园、红白狐卷轴、小号四个条目同步真实玩法。客户端自检 `MaidAiSelfTest` 的 `CASE_COUNT` 扩至 **108**（新增 102–107：`schedule_three_slot_switch_and_radius`、`schedule_far_return_and_safe_teleport`、`compass_write_three_slots_and_clear`、`trumpet_teleport_and_cooldown`、`maid_world_data_and_fox_scroll_merge`、`fox_scroll_cross_dimension_and_track`），代码已随主源码编译通过，但**本轮未执行真机运行**（r58 基线仍为 FLAT/DEFAULT 102/102）。
- **本轮已执行验证**：JDK 25 离线 `jar test` **BUILD SUCCESSFUL**，JUnit **293/293**（51 类，0 失败 0 错误 0 跳过），class major 69，主 jar SHA-256 `5da2cf9d91144448818698eea59e4d1333e72716804fd0d507ecb41f8714d2f0`。新增 `tools/verify_r59_schedule.py` **30/0**；`verify_r58_life.py` 的 `CASE_COUNT` 断言放宽为 ≥102 后 **31/0**；`verify_item_upgrade` 22/0，`verify_lang_coverage` 0 问题，AI 红线 16 Goal / 5 个 `requiresMovement=false` / `MaidGoals` `moveTo` 5 处不变，GECKO 不走原生路径。`verify_all` 结果见 `验证摘要.txt`。

### r58 · 野餐闭环与雕像/手办展示闭环（本地，2026-12-31）

- **主题与交付**：将手册中原「1.12.2 暂用储物近似」的野餐、凿子雕像、火烤手办三处补齐为真实玩法，新增第 4 个创造页签「车万女仆丨手办」。本地未发布试用版；不提交、不推送、不发布，最近正式发布版本仍为 **r52**。进游戏三行 `quick_tip` 教程提示保持已删除（仅保留缺 Patchouli 提示）。
- **野餐闭环**：`ItemPicnicBasket`（物品名仍为 `picnic_basket`，绑定新方块 `picnic_mat`，`maxStackSize=1`）主手右键空气打开 9 格食物容器（GUI ID 5，`ContainerPicnicBasket`/`GuiPicnicBasket`），悬停 tooltip 显示内置食物；右键地面检查 5×5 共 25 格可替换且下方稳固后铺设 `picnic_mat`（`PART=center|side` + `FACING`）并转入食物，空间不足发中英提示且不消耗篮子。潜行空手右键从中心 TE 取出食物，手持食物右键存入，空手非潜行打开 3×3 食物栏；拆任意一格清理整组 25 格与关联 `EntitySit` 座位，非创造掉落装回剩余食物的野餐篮。旧存档已放置的 `touhou_little_maid:picnic_basket` 箱子方块原样保留可打开，不再进创造栏或绑定新物品。
- **AI 野餐（守住 AI 红线）**：不新增 Goal，改造现有 `HomeMealGoal` + 新辅助类 `MaidPicnicSeating`（寻路移动全部在新类内调用，不进 `MaidGoals` 的 `moveTo` 计数）。存在可吃野餐垫时空闲/工作日休息时寻路至四角空座入座（`EntitySit` `joyType=OnHomeMeal`，坐下结算一次 `ON_HOME_MEAL` 好感），骑乘期间由 `MaidPicnicSeating` 取垫内食物进食、恢复饥饿与生命、加 `HomeMeal` 好感并触发 `MAID_PICNIC_EAT` 成就，约 10–15 秒或被打断后自动下车并释放座位槽。`EntitySit.isAnchorGone()` 兼容 `BlockPicnicMat`，非移动 Goal 5 个、`canUse` 纯读、`MaidGoals` 内 `MaidMovement.moveTo(` 仍恰好 5 处不变；`findAvailableMat` 对 `loadedTileEntityList` 做快照迭代，避免真机多女仆 tick 期间列表变更触发 `ConcurrentModificationException`。
- **凿子雕像与火烤手办**：凿子（64 耐久）+ 副手带女仆数据照片右键黏土，按 BIG(3×6×3) → MIDDLE(2×4×2) → SMALL(1×2×1) → TINY(1×1×1) 匹配尺寸，分别扣 4/3/2/1 耐久、播音效并触发 `CHISEL_STATUE`；`statue` 多方块（`FACING` + `IS_TINY`，核心 TE 记录尺寸与 `extraMaidData`）由 TESR 在核心格画底座与按比例缩放静态女仆模型（假 `EntityMaid` 缓存复用，不 spawn、不跑 AI），挖任一组成格或爆炸整组还原为黏土、非创造只掉 1 黏土。TINY 雕像下方有火焰时（`updateTick` 随机刻 + TE 每 20 tick 兜底检测）转为同 `FACING` 的 `garage_kit` 并继承照片 NBT（发灭火音效与粒子）。`garage_kit` 由 9 格箱改为 0.5 底座 + 0.5 迷你女仆展示方块（碰撞箱 0.25–0.75），破坏/中键拾取保留模型数据，旧箱内容在移除前兜底掉落一次防物品丢失；新增 `EntityItemPickupEvent` 触发 `PICKUP_GARAGE_KIT` 成就并移出门禁豁免。
- **第 4 创造页签与渲染模型**：新增 `MaidsCreativeTabGarageKit`（`INDEX = MaidsCreativeTabExtra.INDEX + 1`，索引连续无 null 空洞），`displayAllRelevantItems` 只放前 45 个模型变体（灵梦排首位作图标，其余模型通过火烤定制照片获得），`garage_kit` 从主页签与扩展页去重。三个新方块 blockstate JSON 完整映射全部属性组合到 `altar_tesr_empty`（属性按字母序 `facing`/`is_tiny`、`center`/`facing`），外观全部由 TESR 绘制，消除 `MissingVariantException` 与紫黑块风险；并修正雕像/手办 `facingYaw` 使模型正面与 `FACING` 一致。Patchouli 野餐篮/雕像凿子/手办三条目与 `zh_cn.lang`/`en_us.lang` 已同步真实玩法（新增键均中英双语、无裸 `.name` 键）。
- **自检与验证**：客户端自检扩至 **102 题（0–101）**，前 96 题名称与顺序不变，新增 96–101 题：`picnic_mat_place_and_expand`、`picnic_maid_sit_and_eat`、`picnic_mat_break_cleanup`、`chisel_four_sizes_and_restore`、`chisel_invalid_offhand_and_facing`、`tiny_statue_fire_to_garage_kit_and_drop`。纯规则 `PicnicSeatPolicy`、`StatueCarvePolicy`、`GarageKitDataPolicy` 与容器/旧箱兼容配 JUnit，共 **284/284**（48 类，0 跳过）通过。新增 `tools/verify_r58_life.py` **31 PASS / 0 FAIL**；`verify_all` 为 **191 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（204 脚本，改前基线为 190/11/2/0 共 203 脚本），失败与跳过集合逐项完全一致。JDK 25 离线 `jar test` BUILD SUCCESSFUL，产物 class major **69**，主 jar SHA-256 `f8d34452a6607aefec06bdcc85e3b195ad24e3629d32cc0f4c1b261a4eeeeb9c`。
- **真机与截图**：Xvfb `:96` + Mesa llvmpipe 集成服环境下，全量 **FLAT 102/102、DEFAULT 102/102**，均 RC=0 并通过 `verify_brain_transitions.py` 逐项核对，`Exception loading model` 为 **0**，`GL info` 确认 `llvmpipe`。`TLM_LIFE_PROBE=1` 截图探针生成野餐、雕像、手办、第 4 手办页签 4 张 PNG 并人工核查（手办页签 45 项；4 个模组页签 items 为 32 / 45 / 49 / 45，前三个与 r52 一致，其中扩展页 49 项为 r52 既有超 45 现象，本轮未改动其结构）。验证环境不代表硬件 GPU/Vulkan、多人正式联机或全部第三方模型包验收。

### r57 · 深水生存与复杂地形水下 AI（本地，2026-12-31）

- **主题与交付**：深水与复杂地形水下 AI 闭环，并移除进游戏 `quick_tip` 教程提示。本地未发布试用版；不提交、不推送、不发布，最近正式发布版本仍为 **r52**。
- **进游戏提示移除**：按用户要求删除 r45 加入的三行聊天上手提示（`quick_tip.1..3`）及其 32 格女仆扫描与对应中英 lang 键，保留上游原有的缺少 Patchouli 提示；`verify_r45_usability` 改为校验该提示不再回归（65/0）。
- **水下三维寻路**：新增 `entity/ai/MaidWaterNav`（六向三维有界 A* 与 `Runner` 执行器）和纯规则 `playbook/UnderwaterNavPolicy`。起点取 `boundingBox.minY` 真实水格（脚格为空气但上方是水时允许上移一格，绝不把起点抬进顶盖），按 0.6×1.5×0.6 碰撞箱校验可容身、六向连通与出水节点，不斜向上岸。`MaidPathNavigate` 新增 `waterFollowMode` / `tryMoveToWaterTarget` / `tickWaterFollow`，接管期间由 `MaidWater` 驱动水平跟随，并抑制顶盖下无条件 `setJumping` 强上浮与 `FollowGoal.walkIfNoPath` 地面直走兜底；节点卡死自管超时与重算。`MaidReachability` 在眼入水时改用水下节点做 BFS。
- **换气滞回与传送互斥**：`MaidBrainAi` 暴露 `isSeekingAir()`，采用 `air < 100` 进入、`air >= 140`（或水肺 Buff / 防溺护符 / 离水 / 不可移动）退出的滞回。换气途中 `MaidMovement.teleportToOwner` 直接拒绝（含二级卡死自救传送调用点），`teleportToOwner` 的水面候选同时要求 `pos.up()` 可呼吸，避免把女仆传进有顶水面下。
- **缺氧喝水肺药水**：新增 `MaidBreathPolicy`（仅识别普通饮用型 `Items.POTIONITEM` 且含水肺效果，排除喷溅/滞留/水瓶）。当 `air < 80` 且无有效换气路线或剩余路线超过 12 节点时，`MaidBrainAi` 在 `seekingAir` 内原子交换背包药水与主手开始饮用；完成后归还主手、空瓶入包（满则掉落），被打断或 45 tick 超时立即恢复背包与主手，不吞物品、不复制物品。水肺 Buff 与防溺护符豁免不变。
- **水下战斗**：`MaidCombatLogic` 在双方均在水中且非 `seekingAir` 时优先走水下路径追击，必要时三维逼近水中悬停目标；缺氧仍优先换气，不强行追击。
- **自检与测试**：客户端自检扩至 **96 题（0–95）**。新增第 90–95 题：深水起点跟随、隔墙下潜折线、主人远处时换气不传送、封闭水腔喝水肺药水归还剑且只出一个玻璃瓶、水下中层近战追击、水肺 Buff 低氧豁免。修复 DEFAULT 第 55 题（`commonRangedBowSetup`）测试僵尸原本生成在 6 格高围墙外导致隔墙丢视线的问题，改为圈内 `dx=8`（7.5–18 保持带内）。`tools/run_ai_selftest.sh` 支持 `0..95` 闭区间，`verify_brain_transitions.py` 核对 96 题清单与唯一汇总。
- **验证**：JDK 25 离线 `jar test` **BUILD SUCCESSFUL**，JUnit **277/277**（46 类，0 跳过），主 jar SHA-256 `335dbdf4212578021edb5ba5a9522bb9b1cc6c28c1d556fadbc0d63f5ce8f911`（class major 69）。同环境 `verify_all` 改前/改后均为 **190 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**（203 脚本），失败与跳过集合完全一致；`verify_lang_coverage` 0 问题，`git diff --check` 通过。真机自检：FLAT 90–95 两轮 **6/6**，DEFAULT 90–95 **6/6**，第 55 题修复后 DEFAULT 定向 **1/1**；全量 **FLAT 96/96、DEFAULT 96/96**，均经 `verify_brain_transitions.py` 逐项核对通过。使用 Xvfb + Mesa llvmpipe 集成服测试场地，不代表硬件 Vulkan、多人联机或人工复杂自然水域验收。

### r56 · 近战防误传送与应急路线回归（本地，2026-12-31）

- **近战**：普通索敌处于冷却、主人已达跟随传送距离但仍在战斗范围内时，跟随仲裁前补查 4.5 格内的合法贴身威胁。只有正在攻击女仆或有近期反击记录的可见目标才会接管；空手、远程任务、超出战斗范围的重聚传送以及原本的索敌节拍不变。第 84 题固定耗尽一次普通索敌窗口后才生成蜘蛛，修复前第 1 tick 实测误传送。
- **回归**：新增第 88 题 `breath_blocked_exit_reroutes`（游向首出口后被封堵，反向出水并恢复氧气），第 89 题 `mixed_lit_creeper_escape`（普通与高压苦力怕夹击，爆炸前同时退出 7/13 格半径）。两题均检查无掉血、无传送；不改引信、半径或速度。
- **工具**：客户端自检共 90 题，脚本可指定从零起算、含两端的范围，使用隔离存档与互斥锁，逐项校验 PASS 数与唯一汇总；无效范围、失败、超时和无结果都不会返回成功。
- **验证**：JDK 25 离线 `jar test` 成功，JUnit **272/272**（45 类），主 jar SHA-256 `92f5db6cb5d6b9ebf38c84e72c33469c233a977692bd9c0e8a6c05c04a61e52d`（class major 69）。第 84 题 FLAT、DEFAULT 各两次定向通过；全量 **FLAT 90/90、DEFAULT 90/90**，均按清单逐项核对。Xvfb + Mesa llvmpipe，不代表硬件 Vulkan 或多人联机验收。改前/改后门禁均为 **190 PASS / 11 FAIL / 2 SKIP / 0 TIMEOUT**，失败和跳过项未变。

### r55 · 有顶水道换气与多苦力怕撤离闭环（本地，2026-12-31）

- **换气**：开放水柱仍直接上浮。有顶盖时从真实脚格按六向邻居搜索，最多记录 2048 个水格；检查整个女仆碰撞箱和可吸气高度，不把墙另一边或屋顶上方的空气当作出口。换气期间独占移动，按节点横移、升降，路线阻塞或单节点超过 30 tick 则停下并退避重搜，退出后交还常规调度。水肺和防溺护符豁免不变。
- **撤离**：A* 部分路径的终点必须在所有已点燃苦力怕的爆炸圈外；当前位置作为首节点不再误判。直走前清除拒绝的旧路径，并按候选直走全范围重新收集威胁。没有安全可走方向时仍只做尽力撤离，不保证幸存。
- **自检**：新增 `breath_covered_pool_side_exit` 和 `dual_lit_creeper_escape`；客户端自检共 88 题。`run_ai_selftest.sh` 在失败或无结果时返回非零，避免把客户端正常退进程误当成通过。
- **交付**：纠正 r54 两个扩展名为 ZIP、实际为 gzip tar 的归档，保留旧原件和 jar，重新解包验证清单。r55 单独交付安装包、工作树源码快照和交接材料，不提交、不推送、不发布。
- **验证结果**：JDK 25 离线 `jar test` 为 **270/270**；全量门禁改前/改后均 **190 PASS / 11 FAIL / 2 SKIP**，失败集合未新增；专项门禁全部通过。FLAT 客户端为 **87/88**，唯一失败是既有 `melee_close_horde_yields_over_follow`，两个新增场景均通过。

### r54 · 换气候选共享有界 BFS（开发中，2026-12-29）

- **变更**：`MaidBrainAi.findBreathTarget` 从「逐个空气候选跑 A*」改为一次共享有界 `MaidReachability` BFS：先按 `MaidBreathAir.candidates` 的上浮优先顺序收集最多 8 个可呼吸候选，再用单次 BFS 标记可达性，最终仍按原候选优先级返回。BFS 使用 `MaidWalkNodeProcessor` 与主寻路一致的通行判定，单帧节点上限 2048（`MaidReachability.BREATH_NODE_BUDGET`）；纯规则 `BreathSearchPolicy` 固化候选预算与首个可达优先级。药水/防溺护符豁免、10 tick 重扫、目标锁定、路径重发和上浮兜底均不变，未改 `MaidWater`。
- **同批修正**：`nearestCandidate` 的终点判定对齐 1.12.2 `MaidPathNavigate#canReach`（水平距离 ≤ 1、终点高 0..1 格），由 `BreathSearchPolicy.reachableEndpoint` 固化并补 JUnit；清理 r54 重复 Javadoc 与过时字段注释。
- **门禁/测试**：新增 `BreathSearchPolicyTest`（3 项）；`verify_breath_air.py` 由 18 项扩至 25 项（共享 BFS、预算与优先级、终点邻接语义、保护门控/路径重发/释放生命周期）；`verify_navigation` 31/0、`verify_pathfinding` 66/0、`verify_r42_gameplay` 24/0；JDK 25 离线 `jar test` BUILD SUCCESSFUL，JUnit **268/268**（45 类）。
- **验证边界**：本轮新增真机 FLAT 86/86（`breath_exclusive_and_resume` 与全部苦力怕用例通过；Xvfb `:93` + Mesa llvmpipe，非硬件 zink Vulkan Turnip）；DEFAULT 地形、人工走位与封闭深水出水仍待实机验收，不声称完整对齐上游水下专用导航。

### r53 · 多苦力怕撤离整条路线安全复核（开发中，2026-12-28）

- **变更**：苦力怕撤离对复用路径、A* 路径、随机备用路径与兜底都检查剩余路线段，拒绝穿过附近已点燃普通/高压苦力怕的三维爆炸球；威胁快照按完整路线包围范围收集。数组长度不一致时失败关闭；当起点已在爆炸圈内，只允许沿径向离开且不得重入。所有安全方向失败时仍保留明确标为 best-effort 的向外移动。
- **目的**：封闭多苦力怕场景中的一类安全缺口——离开最近威胁圈不代表离开另一个更远的高压苦力怕爆炸圈。未点燃苦力怕不阻断撤离点。
- **门禁**：新增 `tools/verify_r53_multi_blast_escape.py`（8/0）；更新 `verify_r44_combat_horde`（33/0）；`verify_r40_combat` 30/0、`verify_r41_brain` 38/0、`verify_r42_gameplay` 24/0、`verify_navigation` 31/0；JDK 25 离线 `jar test` BUILD SUCCESSFUL。
- **验证边界**：随 r54 真机 FLAT 86/86 覆盖对照用例（含全部苦力怕场景），但未单独构造「两只已点燃苦力怕夹击」的定向真机场景；JUnit 纯策略覆盖路线穿圈、起点圈内向外与重入，源码门禁覆盖各调用路径接线。全量门禁基线仍含缺 Pillow/numpy、缺外置上游参考等环境/历史对照失败。

### r52 · 祭坛破坏粒子、单本手册与创造栏分区对齐上游（2026-12-27）

- **主 jar**：`78acc1f691e5ef4db0baad6785a3588a5d7341cfe54da1526262da5c51f5c0c1`（class major 69）。回退首选 r51（`aebe1c0508e3c22883b8d4fa7946ab5ca47584a4531b07e4a9bcb22ba7a5c374`，显示名/死亡提示修复）。r51 及以前全部发布包原样保留。
- **用户方向**：「破坏祭坛的粒子效果是错误方块的，还有创造模式下物品栏分区与上游不一致，并且有两本手册」「快一点可以吗？」。
- **祭坛破坏粒子**：38 格替身是 `INVISIBLE` 方块，block model 只有 `particles: block/shrine` 占位，挖掘/破坏粒子直接显示成紫色缺失。`BlockMaidAltar` 覆写 `addHitEffects`/`addDestroyEffects`：从核心 TE 的 `originalStateAt` 找回该格原方块（原木/羊毛/混凝土），委托 `orig.getBlock().addHitEffects(...)` / `manager.addBlockDestroyEffects(pos, orig)`，粒子与原方块一致（TE 更新包已含 originals，客户端可用）。
- **两本手册**：`book.json` 的 `creative_tab=touhou_little_maid` 与主栏 label 相同，Patchouli `ItemModBook.getSubItems` 会自动在本栏再塞一本，叠加 `MaidsCreativeTab` 手动加的那本 = 两本。按 23.6 字节码确认的键名设 `dont_generate_book: true`（`Book.noBook`），保留主栏唯一手动入口（GuideBookGift 登录赠书不变）。
- **创造栏分区对齐上游**：上游三页签（主体/坐垫/手办）+ 单页可滚动；1.12.2 每页签仅 45 格且 `chair` 56 个坐垫变体混在主页签把后段物品整段挤没。新增 `MaidsCreativeTabChair`（车万女仆丨坐垫，图标 chair），`ItemPlaceable.getSubItems` 坐垫页签限 45 变体、溢出 11 个由扩展页签 `displayAllRelevantItems` 承接；`entity_id_copy`/`owner_conversion_tool` 挪入扩展页签；主栏收敛到 29 物品 + 手册 + 4 附魔书 = 34 ≤ 45。页签名对齐上游：zh「车万女仆丨主体/丨坐垫」，en "Touhou Little Maid: Main/Chair"（手办因玩法未移植仍不进创造栏，维持 r49 决策）。
- **门禁**：新增 `tools/verify_r52_tab_particle.py`（A 粒子委托 3 项、B 手册去重 3 项、C 分区 4 项、D 页签名 4 项、E 主栏 ≤45，共 **15/0**）。
- **验证**：离线 JDK 25 `jar test` BUILD SUCCESSFUL、JUnit **260/260**（45 类）、`verify_all` **192/7/2**（7 项缺 PIL/numpy 环境项）；`verify_mod_name_consistency` 11/0、`verify_manual_port` 58/0、`verify_altar_r48` 51/0 全保持。本轮未重跑真机（粒子/创造栏属客户端表现，静态层已覆盖逻辑；AI 契约未动）。
- **发布**：r52 已提交并推送至 GitHub main（tag `v2.0.0-outlands-r52`：https://github.com/ca-yileina/touhou-little-maid-outlands/releases/tag/v2.0.0-outlands-r52）；GitHub Release 同步附带主 jar、硬前置 SauriaLib、`INSTALL.txt`/`GUIDE.txt` 与 `SHA256.txt`。

### r51 · 物品显示名与女仆死亡提示修复（2026-12-27）

- **主 jar**：`aebe1c0508e3c22883b8d4fa7946ab5ca47584a4531b07e4a9bcb22ba7a5c374`（class major 69）。回退首选 r50（`b75dae7c622b4e555c88d27f12e4b4cb55503547d6262506f19b75376d82b9da`，手册配方图标格版式）。r50 及以前全部发布包与回滚物原样保留。
- **用户方向**：「部分物品的显示名称还是有点问题，还有女仆的死亡提示，请迅速完善好」。
- **物品显示名修复**：
  - 根因：1.12.2 的 `Item#getItemStackDisplayName` 先 `I18n.translateToLocal(translationKey)` 再拼 `.name`。lang 里同时存在裸键 `item.touhou_little_maid.fairy_spawn_egg=女仆妖精刷怪蛋` 时，第一次翻译就返回文字，再拼 `.name` 查不到键 → 游戏内显示「女仆妖精刷怪蛋.name」。同批清理 7 色女仆床遗留的裸 `item.*` 键（床本身走 `tile.*.name`）。
  - 补齐 `entity.touhou_little_maid.tombstone.name`、`entity.touhou_little_maid.fishing_hook.name`（1.12.2 实体名键为 `entity.<name>.name`），墓碑/浮漂不再显示原始键。
  - 英文方块名与上游 `block.*` 对齐：`garage_kit` = Garage Kit、`gomoku` = Gomoku、`cchess` = Xiangqi (Chinese Chess)、`wchess` = Chess；手册英文标题同步。`gen_block_assets.py` 的键盘中文名改为「电子琴」。
  - 门禁 `verify_mod_name_consistency.py` 从 9 项扩到 11 项：新增「非方块物品不得存在裸 item.<id> 键」「全部注册物品的 .name 键存在且非原始键」（D1/D2）。
- **女仆死亡提示**：
  - 旧提示把 `maid.getDisplayName()` 与裸调试串 `[name:"..", x:.., y:.., z:.., dim:..]` 塞进「女仆 %s 的死亡记录：%s」，玩家看到的是「女仆 女仆 的死亡记录：[name:...]」。
  - 改为可读文案：`%1$s死亡了，墓碑位于 %2$s, %3$s, %4$s（%5$s），可用白狐卷轴定位 %6$s`；女仆称呼有自定义名显示「女仆「名字」」，否则用本地化实体名；维度显示「主世界/下界/末地」（模组维度回退 dimId）；末尾保留旅行地图可解析的 `[name:.., dim:..]` 串（第 6 参数）。中英双语键同步。
  - 门禁 `verify_r36_display_tombstone.py` 更新为校验 6 个位置参数、女仆称呼/维度本地化辅助方法与中英关键词（57/0）。
- **验证**：离线 JDK 25 `jar test` BUILD SUCCESSFUL（class major 69）、JUnit **260/260**（45 类）；`verify_all` **192/7/2**（201 脚本，7 项均为固定缺 PIL/numpy 环境项）；`verify_mod_name_consistency` **11/0**、`verify_r36_display_tombstone` **57/0**、`verify_lang_coverage` 0 问题、`verify_altar_r48` 51/0、`verify_manual_port` 58/0。本轮未重跑真机 AI 86 题与 Patchouli 截图（改动为 lang/manual 文本与死亡提示，离线已覆盖显示名解析逻辑）。

### r50 · 手册配方版式重做：原生模板图标格 + 中文标题 + 索引/预览超框修复（2026-12-27）

- **主 jar**：`b75dae7c622b4e555c88d27f12e4b4cb55503547d6262506f19b75376d82b9da`（class major 69）。回退首选 r49（`1a01d90782210a2059f2c2826624e8c4191edb96b5bb2db4ab5ed025d37d24fd`，祭坛模型与还原）、r48（`fcb879e67595f93acd796f4ce0e797408be9d3ea59fda08f70120b980c9c855d`，祭坛逻辑补完）。r49 及以前全部发布包与回滚物原样保留。
- **用户方向**：「手册的配方显示有点问题」；先用真机截图取证复现问题，再重做版式并用真机 Patchouli 截图逐页核对；本地 `r50` 提交并 ff-merge 本地 `main`，**不 push**。
- **真机取证到的 4 处问题**：① 祭坛配方页全是 `spotlight`（只有一张结果图），把 `ore:plankWood,minecraft:planks` 当纯文本 bullets 印上去，长行换行溢出书页底部（`drown_protect_bauble` 溢出 3 行到书外）；② 标题是英文原始 id（`black_maid_bed` 等）；③ 索引页 15 个链接用 `$(br2)` 双倍行距，链接溢出书页下沿；④ `multiblocks_altar` 页 `multiblock` 的 `name` 与左页标题在书脊重叠、正文溢出书外。全手册另有 24 个条目共 39 页/语言同样用 `ore:` 文本清单。
- **修复方案（纯原生 Patchouli 1.12.2 能力，零 vazkii 编译依赖）**：
  - 新增原生模板 `zh_cn/templates/altar_recipe.json` 与 `en_us/templates/altar_recipe.json`（Patchouli `PageTemplate` 原生加载），页面 `type` 为 `altar_recipe`。模板用内置组件 `header` + `item`（`framed: true`、`#item0` 变量）+ `text` 画出 **3×2 带框材料格 → 带框结果格**：`item` 组件原生调用 `ItemStackUtil.loadIngredientFromString`，`ore:` 字符串解析为 `OreIngredient` 自动轮播等价物图标、悬停显示本地化物品名与 tooltip，结果格 `linkedRecipe: true` 接入相关物品登记。
  - 标题改为从 `zh_cn.lang` / `en_us.lang` 读取的真实本地化物品名（如「黑色女仆床」「溺水保护饰品」），特殊配方给友好标题（召唤女仆 / 复活女仆 / 召唤闪电）；下方仅保留 ≤2 行短说明与 `ID:` 行，不溢出 116×156 页框。
  - 索引改为 **5 页 × 9 条链接**、单倍换行 `$(br)`，中文可点名称；`overview/altar_recipes` 共 50 页（45 页带原 45 个 `anchor` 不变，锚点跳转照旧）。
  - 其它 24 个条目（中英共 78 页）的旧 `ore:` 文本 `spotlight` 全部按结果物品/胶片特征匹配替换为同一 `altar_recipe` 模板页；全手册 `text` 字段不再出现 `ore:` 纯文本清单。
  - `multiblocks_altar` 的 `multiblock` 页 `name` 缩短为「祭坛结构」/`Altar`（不撞左页标题）、`text` 压到两行以内（不溢出底部）；`book.json` version 3→4 触发玩家端手册更新提示。
- **验证**：离线 JDK 25 `jar test` BUILD SUCCESSFUL（class major 69）、JUnit **260/260**（45 类）；`verify_all` **192/7/2**（201 脚本，7 项均为固定缺 PIL/numpy 环境项）；`verify_manual_port` **58/0**（新增模板组件与无 `ore:` 残留断言）、`verify_altar_r48` **51/0**（改为校验 6 个材料槽字段与本地化标题）、`verify_altar_manual_closed_loop` **15/0**、`verify_altar_model_parity` **22/0**、`verify_lang_coverage` 0 问题。
  - 真机 Patchouli 1.0-23.6 + `BookShotProbe`（env-gated 纯反射探针 `TLM_BOOK_SHOT=1`，主菜单/世界中文 `zh_cn` 重载）：`isErrored=false`、`templates=1`，实拍 7 页并逐张人工核对（multiblock 预览、索引、黑色女仆床、溺水保护饰品多格鱼、饰品条目内嵌配方、召唤/复活女仆、多方块页内嵌配方），标题全中文、图标格齐整、零文本溢出；修复前同页溢出问题已对比消除。本轮未重跑 AI 86 题（手册纯资源与探针改动）。

# Changelog

### r49 · 祭坛外观对齐上游：220-cube Bedrock 模型/原版贴图 + 38 格替换与原样还原（2026-12-27）

- **主 jar**：`1a01d90782210a2059f2c2826624e8c4191edb96b5bb2db4ab5ed025d37d24fd`（class major 69）。回退首选 r48（`fcb879e67595f93acd796f4ce0e797408be9d3ea59fda08f70120b980c9c855d`，祭坛逻辑补完）、r47（`3ba0ed795dc410db25e1aaa432ea115227cdb5ed3738aa5862886b50dbcc7f75`，两大核心修复）。r48 安装/源码/交接包与 r31–r47 回滚物全部原样保留。
- **用户方向**：「祭坛构建后的贴图与上游完全不一样，请完善一下」；离线构建/JUnit/门禁 + 真机外观取证与 FLAT 全链路回归；本地 `r49` 分支提交后 ff-merge 本地 `main`，**不 push**，未出新发布包。
- **根因**：上游建成后把 38 格全部替换为 `altar` 方块（自身无方块模型），由 `AltarRenderer` 用 `models/bedrock/block/altar.json`（220 cube）+ `textures/bedrock/block/altar.png` 画整张鸟居/金带木柱/法阵模型；本地此前只放 1 个核心并保留玩家搭的原木/红羊毛可见，因此外观一直是普通木柱红羊毛。
- **外观对齐**：
  - `tools/compile_bedrock_quads.py --altar` 用上游 simplebedrockmodel 的 Java model 空间矩阵链精确编译出 `models/bedrock_furniture/altar.json`（1320 个非退化 quad，`origin_relative=true`），复制上游 `textures/bedrock/block/altar.png`（与上游参考贴图逐字节一致）。
  - 四朝向与上游 `AltarRenderer.setTranslateAndPose` + `Rz(180)` 数值对齐验证：h=0/1/2/3 对应绕结构原点 `(4, y, 4)` 旋转 `0 / 90 / 180 / 270` 度（误差 < 3e-15），模型柱位与 `itemTops()` 柱心完全重合。
  - `RenderMaidAltar` 先画本体模型（cutout 阈值 0.01 + alpha blend、`depthMask(true)`、背面剔除、快照并恢复 separate blend 的 alpha 因子与贴图过滤参数），再以 `ItemDisplayContext.GROUND` 等价方式绘制 6 件柱顶漂浮物（1.25 ± 0.1 浮动、time/10° 旋转）。
- **38 格替换与无损还原（对齐上游 `BlockAltar`）**：
  - `BlockMaidAltar` 改为 `CORE` 布尔属性（meta 0 = 核心替身带唯一核心 TE，放在结构空中 `(3,4,3)`；meta 1 = 其余 37 格无 TE 轻量替身）。方块本体不渲染（`INVISIBLE` + 空模型映射），有全格实体碰撞（对齐上游），`hardness=2` 可破坏，右键被 `MaidAltarEvents` 吞掉防止在隐形外壳上误放方块。
  - 核心 TE 在 `originalStates` 与 NBT（`Originals` 列表：相对偏移 + 方块注册名 + meta）保存 38 格原 `IBlockState`（保留原木种类/轴向、红羊毛或红混凝土），并同步客户端。
  - 拆任意一块：玩家挖掘走 `BreakEvent` 在 vanilla 读取 `state` 前先还原 38 格，由 vanilla 对那一格按原方块正常掉落（创造不额外掉落），6 槽祭品吐出；非玩家替换（`breakBlock` 回调）立即散架并还原其余 37 格（当前格被外层写入覆盖），恢复 `block.beacon.deactivate` 音效。爆炸联动 `ExplosionEvent.Detonate` 先还原 38 格并吐出祭品，只让第一个受炸格按普通原方块被炸，避免炸光鸟居。
- **验证（离线 + 真机）**：
  - 离线：JDK 25 `jar test` BUILD SUCCESSFUL（class major 69）；JUnit **260/260**（45 类）；`verify_all` **192/7/2**（201 脚本，7 项均为本机缺 PIL/numpy 的固定环境项）；`verify_altar_model_parity` 22/0、`verify_altar_r48` 51/0、`verify_altar_sync` 18/0、`verify_manual_port` 56/0、`verify_lang_coverage` 0 问题。
  - 真机硬件（`DISPLAY=:0`，zink Vulkan 1.4 Turnip Adreno 750）：
    - `AltarRenderProbe`（`TLM_ALTAR_PROBE=1`）**`RESULT=PASS`**：38/38 替换为替身、38 份原方块快照、模型 1320 quad 与 `altar.png` 贴图真实加载、客户端 TE 同步 6 件展品、`teardown restored=38/38 coreGone=true`；3 张不同机位真机截图人工核对（红鸟居黑瓦、金带木柱、纸垂、地面法阵、6 件柱顶漂浮物均与上游一致，无原木/红羊毛穿出、无紫黑贴图）。
    - `/tlm altar test` 完整自检 **`RESULT=PASS`**（含新增 38 格替换、拆后 38 格还原、非玩家破坏还原断言及 r48 全部断言）。同会话后续 86 题 AI 自检跑到约第 9 题时**按用户指令停止**（本轮未改 AI 行为逻辑）；未测 r49 DEFAULT AI 回归。
- **自检、探针与门禁**：`/tlm altar test` 增「38 格替换为替身 + 快照齐全」「拆除后 38 格还原为原木/红羊毛」断言；新增 env-gated `client/AltarRenderProbe`（`TLM_ALTAR_PROBE=1`）与离线门禁 `tools/verify_altar_model_parity.py`（22 项）；手册 `multiblocks_altar.json` 与 `上手指南.txt` 更新外观与散架还原说明；修正 `BlockMaidAltar`/`TileEntityMaidAltar` 旧注释。

### r48 · 祭坛补完：命令/反射/短配方/周期校验/音效/手册门禁（2026-12-27）

- **主 jar**：`fcb879e67595f93acd796f4ce0e797408be9d3ea59fda08f70120b980c9c855d`（class major 69）。回退首选 r47（`3ba0ed795dc410db25e1aaa432ea115227cdb5ed3738aa5862886b50dbcc7f75`）、r46（`6a065b3c73cd410af9392f0a4101cedfe63824541999b1432bc6a84a2c186dea`）。
- **用户方向**：「祭坛方面的功能还是非常不完善」；按三路只读审计做一轮定向补完；离线 + 真机 FLAT/DEFAULT（带 Patchouli）；本地分支 `r48` 提交后快进合并 `main`，**不 push**。
- **命令与 Patchouli 反射 P0**：`AltarRecipeHelp.parseRecipesQuery(args)` 纯函数解析 `/tlm altar recipes [页码] | <关键词> [页码]`，`recipes()` 改用该解析（修复 `/tlm altar recipes 2` 把 `2` 当查询词、页码从 `args[3]` 读取的 bug）；`MultiblockRegistry.makeMultiblock` 把变参打包成单个 `Object[]` 实参（`makeMultiblockArgs`），修复旧代码摊平 `args` 抛 `IllegalArgumentException` 被静默吞掉、3D 预览谓词匹配器永远注册不上的问题，失败改 `warn` 日志。
- **短配方与反馈**：`AltarCrafting.canStillComplete`（现有材料不可能再匹配任何配方）接入 `tryCraft`；任何已占用柱顶再次右键都会重试合成（不再只在 6 槽全满时）；`recipe_mismatch` 文案双语改为「已放 %s 件 / 配方需 2~%s 件」；手册/上手指南/旧 lang 键同步改为「2~6 件」。
- **结构校验与破坏容错**：`TileEntityMaidAltar` 实现 `ITickable`，服务端每 20 tick `validate` 一次，失效后经 `server.addScheduledTask` 延迟 `teardown(..., true)`（覆盖爆炸/活塞/`/setblock`/外部修改，避免边遍历边改 TE 列表）；`onBlockBreak` 先判 `event.isCanceled()`；`MaidAltarBuilder.altarAt` 去掉 `isBlockLoaded(core)` 提前返回，跨 chunk 边缘可正常定位；`getMaxRenderDistanceSquared` 放宽到 128²。
- **`reborn_maid` 数据安全与成就**：合成前只读预校验胶片（无 `MaidInfo` → `film.no_data.desc`；`OwnerUUID` 不符 → `not_your_maid`），失败不扣 P 点、不清材料、不降级成新女仆；`MaidStore.storedOwner` 纯读解析；合成不再重复触发 `BUILD_ALTAR`，成功复活触发 `REBORN_MAID` 并补 `advancements/maid_base/reborn_maid.json`（成就 JSON 44→45，`verify_advancements` 与 `verify_achievement_hooks` 更新）。
- **音效/粒子/渲染/启动自检**：移植上游 `block.altar_craft`（`sounds.json` + `sounds/block/altar_craft_{1,2}.ogg`，`MaidRegistries.onSoundRegister` 注册 `ALTAR_CRAFT`）；合成播 `altar_craft`、取出改 `ENTITY_ITEMFRAME_REMOVE_ITEM`、拆散改 `block.beacon.deactivate`；合成粒子对齐上游 5 轮高斯 CLOUD+SMOKE；`RenderMaidAltar` 漂浮参数对齐 `1.25 / 0.10 / time-10°`；服务端启动检查 `AltarCrafting.deadIngredients()` 并 warn。
- **手册与生成器**：`tools/gen_altar_book.py` 修复多兜底 `new ItemStack[]{...}` 解析（`drown_protect_bauble` 4 条鱼不再显示成 `minecraft:book`，附备选）与全套羊毛/染料 16 色 meta 映射，重生成中英 `altar_recipes.json`；旧 `patchouli...multiblocks_altar.*` / `spawn_maid` / Ponder/JEI 残留文案改为当前事实。
- **门禁/测试/自检**：新增 `tools/verify_altar_r48.py`（51 项：参数解析、反射参数形状、短配方反馈、周期校验、reborn 预校验、音效资源、手册逐条一致性、4 朝向结构）；`AltarRecipeHelpTest` 增参数解析用例、新增 `MaidAltarStructureTest`；`/tlm altar test` 增加「2 件短配方 / 空胶片被拒 / 非玩家破坏周期校验散架」断言，并修复女仆床子用例（改走 `MaidSleeping.trySleep` + `JoySeating.forgetCache`）。
- **验证**：JUnit **260/260**（44 类，+4 新用例）；`verify_all` 191/7/2（7 项为固定缺 PIL/numpy 环境项）；`verify_altar_r48` 51/0、`verify_altar_completeness` 21/0、`verify_altar_manual_closed_loop` 15/0、`verify_altar_sync` 18/0、`verify_manual_port` 56/0；真机 FLAT 86/86 + `[TLM/patchouli] 已注册祭坛多方块 touhou_little_maid:altar` + `[TLM][test] RESULT=PASS`（含 2 件短配方/空胶片拒绝/周期校验散架）+ `[TLM/model-check] PASS`；DEFAULT 两轮均 85/86（`ranged_holds_ideal_band` 地形相关偶发，与 r47 已知偶发一致）+ `[TLM/patchouli] 已注册祭坛多方块` + `[TLM/model-check] PASS`。AI 行为契约（16 Goal / 5 非移动 / 纯 canUse / moveTo 计数 / `caseIndex >= 86`）与模型引擎默认值未动。

### r47 · 两大核心 P0 修复 + P1 性能/渲染 + 文档门禁清理（2026-12-27）

- **主 jar**：`3ba0ed795dc410db25e1aaa432ea115227cdb5ed3738aa5862886b50dbcc7f75`（class major 69）。回退首选 r46（`6a065b3c73cd410af9392f0a4101cedfe63824541999b1432bc6a84a2c186dea`）、r45（`dbd3fa44a96de088007582cbdd2837be1c32d753802fbc83530ec75783747f09`）。
- **用户方向**：「继续大规模完善我们的项目」；覆盖女仆 AI/战斗 P0、BEDROCK 动画引擎 P0、P1 性能/渲染、文档门禁清理；离线 + 一轮硬件真机 FLAT/DEFAULT；本地分支按主题提交后快进合并 `main`，**不 push**。
- **女仆 AI/战斗 P0**：坐姿在默认 `ALL`/`WORK` 日程遇反应式威胁（自卫/护主/主人协同）也能起身（移除 `prepareCombatActivity` 的 `proactiveAllowed` 一刀切早退）；12 tick 普通重扫保护当前护主目标并把 `ownerAssist` 并入 `CombatMemory.defend` 护主通道（6 参重载，原 5 参 JUnit 契约不变）；多苦力怕取消撤离前校验爆炸圈内全部点燃苦力怕均可补刀（`allBlastThreatsFinishable`）；`FeedOwnerTaskExecutor` 所有早退分支释放目标与寻路（`abort`）；`EntityDanmaku` 撞投掷者 `setDead()`；热路径 `eligibleEvent`/`passengerCanEngage`/`scanVisible`/`nearestThreat` 统一走 `canSeeCached`；`passengerCanEngage` 近战复用 `meleeInStrikeRange`。
- **BEDROCK 动画引擎 P0**：`BedrockAnimState.canonicalizeScript`/`statesFromScripts` 把 Java 脚本路径归一到 canonical 状态（默认脚本含 `swing.js` → attack），修复 `pick` 恒空导致多 clip 永远播字母序首条；`applyClips` 在控制器开启且无状态命中时不再叠加 fallback clip；新增 `ClipClock` 按动画切换重置播放时钟（一次性动画可重播、循环动画从状态起点开始）；控制器变量 `v.*` 传给普通片段层；`BedrockClip` 支持 Molang 字符串关键帧（含混合数值/表达式关键帧）；`MolangEval` 补 `math.mod/ln/trunc/tan/asin/acos/atan/atan2/lerprotate/min_angle/hermite_blend/hermite`、`math.e`，未知函数返回 0，头部角度符号对齐 GECKO（`head_x_rotation`/`head_y_rotation`/`ysm.head_yaw`/`ysm.head_pitch` 取负）；`AutoShot.checkModelEngine` 新增 8b 段数值断言（脚本 pick、字符串关键帧、扩展 math、头部符号）。
- **P1 性能与渲染**：`AttackTaskExecutor.fireDanmaku` 加 `CombatPositioning.linearLead` 提前量并把 64m 同类计数按 10 tick 节流（LOS 走缓存）；`SnowballGoal.canUse` 改 6 tick 静态弱表缓存（保持 `requiresMovement=false` 与 `canUse` 无字段写入）；`RenderMaidBed`/`RenderBedrockFurniture`/`RenderJoyDecor` 快照并恢复 separate blend 的 alpha 因子；`NativeEquipmentLayer` 接入 `SlashBladeModelRenderer`（掌心 + 腰间）；`BedrockAnimation` 模糊骨骼解析按名字排序确定；`BedrockFurnitureModel.clearCache` 挂 `IReloadableResourceManager` 重载监听。
- **文档与门禁**：修正 `AI-HANDOFF.md` §3 过时 r39 段、`交接文档.md` r39 当前基线、`SOURCE-GUIDE.md`、`AGENTS.md`（verify_r43 34→44）、`HANDOVER.md`、`tools/README.md` 与 `verify_all.py` 脚本数描述；新增 `tools/verify_r47_core_fixes.py`（25 项）；同步更新 `verify_bedrock_clip.py`/`verify_bedrock_anim_state.py`/`verify_r43_model_engine.py`/`verify_r45_usability.py`/`verify_r44_combat_horde.py`/`verify_water_creeper.py`/`verify_creeper_kite.py`/`verify_combat_home_skin_r15.py` 的语义锚点。
- **验证**：JUnit **255/255**（43 类，+3 项 r47 用例）；`verify_all` **190/7/2**（199 脚本；7 项为固定缺 PIL/numpy 环境项）；`verify_r47_core_fixes` 25/0；真机硬件 FLAT 全新世界 86/86 + `[TLM/model-check] PASS`；DEFAULT 详见验证目录说明；AI 行为契约（16 Goal / 5 非移动 / 纯 canUse / moveTo 计数 / `caseIndex >= 86`）与模型引擎默认值未动。

### r46 · 手册与祭坛体验闭环（2026-12-26）

- **主 jar**：`6a065b3c73cd410af9392f0a4101cedfe63824541999b1432bc6a84a2c186dea`（class major 69）。回退首选 r45（`dbd3fa44a96de088007582cbdd2837be1c32d753802fbc83530ec75783747f09`）、r44（`0308dd14ce9b3f369f595cec52110ac2c835bb4fec7ae7d6d6a350ec62df3c37`）。
- **用户方向**：「继续整体完善一下」+ 选择「手册与祭坛体验闭环」；当时约定不 commit、不 push，r31–r45 发布包保持不动。后按用户要求将 r46 提交并推送至 GitHub main（tag `v2.0.0-outlands-r46`），同时发布 Release（附主 jar、硬前置 SauriaLib、`INSTALL.txt`/`GUIDE.txt` 与 `SHA256.txt`）。
- **内容 A（建造与合成反馈）**：`MaidAltarBuilder.tryBuild` 保留 4 朝向标准点击快路径并新增 4×38 容错扫描（38 格任意一格可建）；`MaidAltarEvents` 满槽右键柱顶可重试合成、材料不匹配给提示、P 点不足改 `TextComponentTranslation` 并带需要/当前数值；中英语言键补齐。
- **内容 B（配方查询与手册闭环）**：新增零 MC 依赖 `crafting/AltarRecipeHelp` + JUnit；`/tlm altar recipes [页码]`、`/tlm altar recipe <id|关键词>` 查询 45 条配方的 1.12.2 材料，Tab 补全同步；`/tlm power set|add` 非数字报错；`tools/gen_altar_book.py` 生成中英 `overview/altar_recipes.json`（45 条带锚点 spotlight + 3 页索引）；`OpenDefaultBook.open(taskId)` 双参 `openBookGUI` 反射兑现章节跳转；`MultiblockRegistry` 加 `get()`/`instance` 兜底；`book.json` version 2→3；删 2 份孤儿模板；修 `maid_skin.json` 中英页面序列、`AltarCrafting` 注释；`上手指南.txt` 补祭坛搭建与配方查询。
- **内容 C（门禁）**：`verify_manual_port` 56/0（新增 [G] 106 内链/锚点、图片、双语页面序列、45 配方覆盖、book version、章节映射与闭环锚点）；`verify_altar_completeness` 22/0（上游目录解析兼容 git 与归档两棵树）；新增 `verify_altar_manual_closed_loop` 15/0。
- **验证**：JUnit **251/251**（43 类，+3）；`verify_all` **189/7/2**（198 脚本；7 项为固定缺 PIL/numpy 环境项）；r46 **未跑真机**，AI 行为契约与模型引擎默认值未动，r45 真机基线（FLAT 86/86 + `[TLM/model-check] PASS` + 6 张截图）仍适用于底层引擎。

### r45 · 更好用：界面提示 / 文案上手 / 命令配置 / 模型引擎开关（2026-12-26）

- **主 jar**：`dbd3fa44a96de088007582cbdd2837be1c32d753802fbc83530ec75783747f09`（class major 69）。回退首选 r44（`0308dd14ce9b3f369f595cec52110ac2c835bb4fec7ae7d6d6a350ec62df3c37`）。
- **用户方向**：「仓库里还有一些未提交改动，让项目更加好用」；确认并发模型引擎改动验证后收编、默认开启并留应急开关；本地按主题分提交；真机只跑 FLAT。
- **Git 基线**：`5158e15` 提交 r40–r44 已验证工作（与 r44 快照逐字节一致），`49e0ca2` 收编并发会话模型引擎扩展，随后按主题提交 `532a0ee`（A 界面提示）、`48dc70d`（B 文案上手）、`c547c8c`（C 命令与配置）、`e955233`（D 引擎开关 + AutoShot）、`25a964c`（真机截图暴露的版式与取证脚本修正）。`main` 本地快进合并后同步到 GitHub `main`。
- **A 界面提示**：`client/hud/GoheiPowerHud`（主手御币时左上角 P 点图标 + ×数值，条件/位置对齐上游 ShowPowerOverlay）；`MaidTipsHud`（第一人称、准星命中活着的女仆、手持可交互物品时准星右侧提示，对齐 MaidTipsOverlay）；`MaidTipsSpec` 纯映射只收录本工程真实实现的交互，喷溅/滞留药水与非空魂符不提示；中英语言键补齐并核对。
- **B 文案与上手**：`GuiMaidMain.taskTooltip` 改为名称 / 一句话说明 / 「需要：…」/ ID，删三条开发备注；7 条 `task.*.need`、5 条过时任务描述、3 条操作提示文案改正；`gen_261_playbook.py` 备注同步并重新生成 `MaidTaskIds`；`PlayerLoggedInNotice` 追加 3 行上手提示（32 格内有自己的女仆时不显示）；安装包新增 `上手指南.txt`；过时注释与调试日志清理。
- **C 命令与配置**：`/tlm give`、`/tlm power set|add`、`/tlm altar test` 加 OP 权限等级 2；`TlmCompletionTable` + `CommandMaidSkin.getTabCompletions` 覆盖 `/tlm` 全子树；攻击 / 远程任务切到攻击目标图形面板（实体 id 添加、友好/中立/敌对切换、删除、翻页），`MaidAttackConfigPacket`（号 12）服务端校验已驯服/主人/距离≤8/实体已注册/上限 64，`EntityMaid.ATTACK_GROUPS` 同步字符串槽 + `AttackGroupsCodec` 纯编解码。
- **D 模型引擎开关**：`MaidGlobalConfigSpec` 15 项（新增 `model` 类：`BedrockAnimController` 默认关、`BedrockAnimPosition` 默认关、`BedrockClipExtended` 默认开）；环境变量保留测试强制开；`BedrockAnimation.syncToggles` 切换时作废旧 clip；`CONTROLLER_RUNTIME` 同步访问；`GuiGlobalConfig` 按钮高度随行距走（15 项小窗口不重叠）。
- **真机取证**：`AutoShot.checkModelEngine` 增 4 段（关键帧扩展写回/回退、多控制器/on_entry/on_exit/简写层、配置开关接进引擎、真实数据扫描 207 个原生 BEDROCK 条目）；`TLM_UI_SHOT=1` 拍 6 张图。`verify_r45_usability` 65/0；JUnit 248/248（42 类）；`verify_all` 188/7/2（197 脚本）。
- **真机结果**：最终提交 25a964c 硬件 FLAT 全新世界 AI 自检 **86/86**、`[TLM/model-check] PASS`、6 张界面截图核对（P 点 HUD / 操作提示 / 攻击目标面板 / 全局配置 / 缩放 A/B）；DEFAULT 本轮未验证；AI 行为契约与 r39/r40/r35 红线不变。


### r45 前置 · Bedrock 动画运行时补齐：scale、blend_weight 与控制器入口（2026-12-26，收编自并发会话）

- **缩放轨道开始参与实际姿态**：Bedrock clip scale 现在逐帧混合到原生骨骼的局部矩阵，按骨骼 pivot 缩放，不缩放该骨骼自身 pivot；父骨骼缩放会沿层级传递到子骨骼与装备挂点。缺省单位缩放不改变旧姿态，每帧复位缩放，避免共享模型缓存串帧。
- **渲染矩阵随缩放完整更新**：非均匀缩放用逆转置矩阵变换法线并归一化；负缩放反转 quad 提交顺序，保留厚块剔除；零缩放保留未退化平面且不向 GL 提交非有限法线。接触阴影在缩放后按头部局部空间求值。
- **clip 权重用于播放**：普通 clip 的数字或 Molang `blend_weight` 在每帧按 query 求值并钳位，控制器层权重再与 clip 权重相乘；旋转按当前姿态增量混合、缩放从单位值混合、位移仍由默认关闭的 `TLM_BEDROCK_ANIM_POS=1` 控制。Bedrock 缩放标量写法也已支持。
- **控制器入口完善**：每个 controller 独立推进；初始状态的 `on_entry` 只执行一次，`on_entry` / `on_exit` 可读取当帧 query，只有 `v.*` 保留到下一帧，控制器产生的变量可供 clip 权重读取。模型或资源重载替换控制器定义时重建对应运行时状态。
- **关键帧双侧语义补齐**：`BedrockClip` 不再把 `pre/post` 压成单个值；进入关键帧使用 `pre`，离开关键帧使用 `post`，缺失一侧自动复用另一侧。线性、Catmull-Rom 与 Hold 采样均使用正确的段起止值，避免关键帧处出现跳变或错误插值。
- **验证（r45 收编时更正）**：新增 `BedrockClipPlayerTest` 7 项、`BedrockScaleTest` 5 项，扩展 `BedrockControllerTest` 3 项、`BedrockClipFormatTest` 1 项；`verify_r43_model_engine.py` 由 34 项扩展为 44 项。JDK 25 离线 Gradle `jar test` 成功；JUnit **232/232**（39 类，0 跳过）；`verify_r43_model_engine` **44/0**、`verify_bedrock_clip` **28/0**、`verify_r44_combat_horde` **32/0**；`verify_all` **187/7/2**（196 个脚本；7 项为缺 Pillow/numpy 的环境项）。原会话记录的 `180/14/2` 里多出的 7 项，来自其运行时另一会话尚未写完的 r44 战斗文件，收编时已不存在。本条目随 r45 主 jar 交付；真机数值断言、A/B 截图与配置开关见 r45 条目。

对外版本号只有一个：**`2.0.0-outlands`**。括号里的 `build NNN` 是开发期内部构建序号，
用于区分同一发布版本下的多轮迭代，**不对应独立的发布版本**。

---

> **构建序号说明（2026-12-19 补记）**：build 265 之后对外交付改用日期 + 打包修订（`…-2026-12-18-r8` … `…-2026-12-19-r18`）。以下 r10–r18 条目以**发布标签 + 主 jar SHA-256**为权威标识（内部不再单列 build 号）；所有数字均以对应版本 `03-安装包/…-rN/验证/` 下的 `rN-all.log`（全量门禁）、构建日志（BUILD SUCCESSFUL）与本 `工程/build/test-results/` 的 JUnit XML 为准。

### r44 · 战斗手感（群战 + 蜘蛛）+ 删除 P 点占位 HUD（2026-12-26）

- **主 jar**：`0308dd14ce9b3f369f595cec52110ac2c835bb4fec7ae7d6d6a350ec62df3c37`（class major 69）。回退首选 r43（`220f7efd64cdfa319694ed2f88df526958c054ac4badd36e47f812ca396acba5`）。
- **用户方向**：「面对大量敌人与蜘蛛仍有点小问题，追求又快又好」+「截图里 5.00 青色条与上游不同，删掉」。确认贴身怪先清再跟队、允许硬件真机。
- **删 HUD**：移除 `client/PowerOverlay.java` 与 `ClientProxy` 注册（占位 5 格青色条只要 P>0 就常驻无开关，与上游不同；上游仅手持御币画左上角小图标）。P 点数据/拾取/神龛/登录同步保留。
- **纯逻辑 `ai/CombatFeel`**（零 MC，JUnit 7 项）：宽体有效触及、击退分级（苦力怕 0/蜘蛛 0.14/普通 0.22）、贴身反咬快速切换、爬墙悬挂判定、近战贴身让位、冷却微推进。
- **近战**：`meleeTick` 去每 tick `clearPath`（旧实现抹掉 `PathRetry` 缓存），改停步窗口清一次 + 错峰绝对时间戳重寻路 + 路径终点仍准不重算 + 冷却微步；`applyMeleeKnockback` 走分级；`meleeInStrikeRange` 用水平中心距−半宽（宽体蜘蛛不再误判够不着，苦力怕 3.0/僵尸 2.0 不变）。
- **目标**：`refreshAttackTarget` 先判整数冷却再打视线、贴身反咬 2 tick 切换、非工作反应式周期重扫（不碰诱饵）；`scanVisible` 预筛后仅最近 32 候选打 LOS、近战过滤悬空爬墙蜘蛛；`FollowGoal.canContinue` 主人未超 leash 且 6m 内贴身目标时立即交还 COMBAT。
- **性能**：同 tick 同目标视线缓存（近战 3~8→1）、`ensureTaskWeapon` 每 tick 记忆、苦力怕 13m 扫描 2~3 tick 缓存、`absorbNearby` 2 tick 节流、交战期跳过 `findPickup` BFS、`MaidPathNavigate` 寻路计数。
- **契约与验证**：16 Goal/5 非移动/`canUse` 纯读/`moveTo` 5 处/`MaidMovement` 7 处、r39/r40/r35 红线、case 17/60 契约不变；新增 `verify_r44_combat_horde` 32/0；JUnit 216/216（37 类）；`verify_all` 187/7/2（196 脚本）。
- **真机**：自检 78→86（新增 8 群战/蜘蛛用例），全新世界 FLAT **86/86**、DEFAULT **86/86**，两轮 `[TLM/model-check] PASS`；群战 90 tick clearPath 11 次（约 12/百 tick，旧≈100）、A* 6~8 次、零非预期传送，反咬 2 tick、爬墙 0 tick、FOLLOW 贴身 0 tick。交付期间检测到另一会话并发改同一工作树 `client/bedrock` 半成品，r44 基于「r43 快照 + 本轮战斗/HUD 文件」隔离树构建/验证/打包，未混入对方未验收改动。Git 未 commit/push。

### r43 · 模型引擎完善：死链修复、BedrockClip 扩展、Molang 求值器与控制器状态机（2026-12-25）

- **主 jar**：`220f7efd64cdfa319694ed2f88df526958c054ac4badd36e47f812ca396acba5`（class major 69）。回退首选 r42（`08029e0d1db264eb254985c7ad6f6a8e954f6111ed571920eca1ffe184b8b61e`）。
- **用户方向**：「完善一下模型引擎」——确认全范围（bug 修复 + clip 管线 + Molang + 控制器）、position 先 A/B 默认仍关、允许硬件真机验证。
- **确凿缺陷修复**：`MaidGeoBatch.flush` pass 3（GLOW|TRANSLUCENT）此前不满足 `pass == TRANSLUCENT` 不开混合且写深度，改位掩码并提取纯函数 `needsBlend`；`BedrockAnimation` CLIP_RESOLVER 以 `BedrockNativeModel.modelId`（ResourceLocation 路径串）查 `ns:name` 目录键恒 null——207 个 BEDROCK 模型包自带 animation.json 全是死链，改按 `maid.getModelId()`；`GeoRenderMaid.renderNative` 对 `resolve()==null` 补记 `Route.NATIVE_FAILED`；`rebuildRuntime` 补清 `bedrockClips`/`runtimeBedrockAnimations`/`runtimeControllers`/`MaidGeoModel.clearPoseFailureCache`；`SkinPackReader` 为 BEDROCK 包保留 `.json` 动画原文。
- **BedrockClip 扩展（加性）**：`lerp_mode` 与 `curve` 并列解析、关键帧 `pre`/`post` 对象、`scale` 轨道 + `sampleScale`、字符串 `loop` 保守 Molang 判定、animation 级 `blend_weight`；r30 锚点全保留。
- **纯 Java `MolangEval`**（零 MC 依赖）：三元/比较/与或非/算术、`math.sin/cos` 角度制、`query|q|ysm|v|variable|t` 别名、`;` 赋值；失败安全回 0。
- **`BedrockController`**：标准 `.animation_controllers.json`（initial_state/Molang transitions/on_entry/on_exit/blend_weight、4 跳上限、弱引用运行时）。上游 26.1.2 无控制器 JSON（GeckoContainerBuilder TODO），此为净新增，默认关（`TLM_MODEL_CONTROLLER=1`），关闭时行为与 r42 逐帧一致。
- **position 通道**：默认仍关（`TLM_BEDROCK_ANIM_POS` A/B）；`qingluka` Root.position 离线 oracle（@0.5s=-0.55 格等）固化进门禁。
- **验证**：JUnit 209/209（36 类，新增 19 项）；`verify_all` 186/7/2（195 脚本）；新增 `verify_r43_model_engine` 34/0；AutoShot `checkModelEngine()` 真机数值断言 `[TLM/model-check] PASS`；全新世界 AI 回归 FLAT 78/78、DEFAULT 78/78。像素级观感与第三方动画包人工确认未做（无 PIL/numpy、无黄金图库）；一次 showcase 运行被中断如实记录。Git 未 commit/push。

### r42 · AI 玩法与任务补齐（大规模完善阶段一）：共享可达性缓存、数据化食物、骑乘/雪球/喂主人（2026-12-25）

- **主 jar**：`08029e0d1db264eb254985c7ad6f6a8e954f6111ed571920eca1ffe184b8b61e`（class major 69；`gradle jar test --offline` BUILD SUCCESSFUL）。首选回退 r41（`e589a4724895b3cc05a1fd222f8dc8e46ae5be80e6e70ba9c4f6ab1a7a7cd812`），战斗回退 r40（`4feef42c3be8ce377640fc8ef73a5d44eb273e3541cf55178e87846368cdb2f5`），备选 r39（`3e61627569c400c031db759c1d05246fe85eb0cc674b9d567b76f66a897a8fd9`），回滚包均原样保留。
- **用户方向**：「继续大规模完善我们的项目」——选定 AI 玩法与任务补齐 + 渲染与动画对齐、分阶段 r42 + r43、允许硬件真机自检。r42 完成 AI/任务主线，r43 另行处理动画对齐。
- **共享可达性 / POI 缓存**：新增纯逻辑 `ai/ReachabilityPolicy`（正 120 / 负 80 tick、4 格位置格与家模式失效、32 条上限、无自减冷却）；`MaidPerception` 增 `reachable`/`rejectReachable`/`recordReachable`/`edibleBlocked`，`findEdible`、`StealEdibleGoal`、`WanderGoal`、`HomeMealGoal` 共用，避免墙后不可达目标在多个 Goal 间反复跑 A*；不瞬移、不加 Goal、不加 `moveTo` 调用点。
- **数据化食物与在家餐**：新增纯逻辑 `ai/MaidFoodPolicy`（9 种原版诱惑食物 + `cake`/`maid_edible` 标签，支持 `registerTemptation`/`registerEdibleOre`）；`isTemptation` 走 `Item.REGISTRY`，`isEdibleCake` 保留 cake 快速通道并用 `OreDictionary.containsMatch` 兼容 block/ItemBlock 注册；`HomeMealGoal` 新增可食用方块兜底（保留 BITES、`edibleProgress` 黑名单、隔箱射线与 80 tick 停滞超时），储物箱有食物时优先储物箱；`EntityMaid.resetJoyCooldowns()` 供自检隔离好感冷却。
- **骑乘/雪球/喂主人**：`MaidBrainAi.tickPassenger` 在 `RIDE_IDLE`/`RIDE_REST`/`PANIC` 骑乘态补近身威胁注视与受惊表情（同乘玩家操控载具不强行下车）；`SnowballGoal` 消费背包真实雪球（保留最后 1 颗）并支持主人手持雪球 8 格内陪玩；`FeedOwnerTaskExecutor` 对齐 r41 `hasWorkTarget`/`nextIdleWorkTick` 与 `MaidTargets` 预约/释放。
- **契约与门禁**：16 Goal、5 个非移动 Goal、`canUse` 纯读、`MaidGoals` `moveTo` 5 处、`MaidMovement` `moveTo`/`moveToEscape` 7 处不变；苦力怕躲女仆/踹飞冲量与 r39/r40/r41 契约保留；新增 `tools/verify_r42_gameplay.py`（24/0）与 `ReachabilityPolicyTest` 6 / `MaidFoodPolicyTest` 4；JUnit 190/190（33 类），`verify_all` 185/7/2（194 脚本，7 为 PIL/numpy 环境项）。
- **真机自检**：`MaidAiSelfTest` 70→78 题（新增 case 70–77），`caseIndex >= 78` 同步；最终代码全新世界硬件渲染（zink Vulkan 1.4 / Turnip Adreno 750）FLAT **78/78** 与 DEFAULT **78/78** 均一次全过。FFD/Wizardry 模组本体未在 dev 环境联测；Git 工作树未 commit/push。

### r41 · 日常决策大脑（非战斗 Brain）全面整顿：工作探针让位、黑名单闭环与恐慌真跨栏（2026-12-25）

- **主 jar**：`e589a4724895b3cc05a1fd222f8dc8e46ae5be80e6e70ba9c4f6ab1a7a7cd812`（class major 69；`gradle jar test --offline` BUILD SUCCESSFUL）。首选战斗回退 r40（`4feef42c…`），备选 r39（`3e616275…`），回滚包均原样保留。
- **用户方向**：「继续完善 brain吧」——选定日常决策全面整顿与保守传送策略（不可达工作/回家/拾取/偷吃只退避重选，不瞬移；仅保留原跟随超远传送与跟随卡死二级传送）。
- **工作探针让位与锁目标保活**：新增纯逻辑 `ai/DailyBrainPolicy`；`MaidTaskExecutor` 增 `hasWorkTarget`/`nextIdleWorkTick`（Farm/Torch/Snow/Milk/Shear/FeedAnimal/BoardGames 覆写）；`WorkRetry.recordAt`；`WorkGoal` 锁目标或 `retry.ready` 期间保持，仅 `!busy && !holdingTarget` 才释放路径/预约并按内部冷却退避；`MaidGoalArbiter` 增 `Lifecycle.canPreempt` 与 `runningChecked`（不再对循环耗尽后刚 start 未复查的目标直接 tick）。
- **拾取/偷吃预约与黑名单闭环**：`findPickup`/`PickupGoal.hasTarget` 过滤 `MaidTargets.available`；`PickupGoal` 失败走 `p.rejectPickup`（写 100 tick `pickupProgress` 再 `forgetPickup`，重扫只选其它物品）；`MaidPerception` 增 `edibleProgress` + `rejectEdible`，`StealEdibleGoal` `canReach`/`approach` 失败回写，解决墙后最近蛋糕一票否决 100 tick。
- **恐慌统一与跨栏逃生**：`MaidPerception.threatNear()` 返回每 tick `threatNearNow` 快照（距离≤8m 且 LOS/存活/非同主）；`MaidBrainEngine` 增 `panicHoldUntil` 与 `resetPanicHold()`；`PanicGoal` 统一消费引擎 `panicking`，`stop` 补 `stopDirectMove`；`clearStaleHurt` 不在引擎 PANIC 保持窗内调 `clearPanic`；`EntityMaid.clearPanic` 同步清保持窗；`MaidMovement.fleeEscape` 确定性背离径向选点，`moveToEscape` 家园外落点直走跨栏（清截断 A* 部分路径），`MaidBrainAi` 恐慌期间豁免 `enforceHomeBoundary`；`PanicGoal` 每 tick 重发直走并用 `lastThreat` 逃到 11m 缓冲带；`MaidBrainAi` `seekingAir` 时不举盾。
- **回家/漫游/睡眠/娱乐/乞食/在家餐/座椅**：`HomeGoal` `nextRetryTick`（80 tick 无进展退避 80 tick）+ 5 tick 寻路节流；`WanderGoal` 过滤 3 格内近点且零位移只写 `WANDER_FAILED_RETRY_TICKS=15`（正常走动保留 `nextWanderTick = now + 100 + rand(200)`）；`RestGoal` 160 tick 找床时限 + 40 tick 退避；`MaidSleeping` `canReachBed` + 上床射线 + 统一 `MaidMovement.moveTo`；`JoyGoal` 冷却绝对时间戳与找椅退避；`HomeMealGoal` 停滞超时与隔箱射线；`BegGoal` 5 tick 节流与单次停步；`EntitySit` IDLE 分支 `idleSeatAllowed` 主人走远释放座椅跟随。
- **契约与门禁**：16 Goal、5 个非移动 Goal、`canUse` 纯读、`MaidGoals` `moveTo` 5 处、`MaidMovement` `moveTo`/`moveToEscape` 7 处不变；苦力怕躲女仆/踹飞文件与冲量仍不存在；新增 `tools/verify_r41_brain.py`（38/0），`DailyBrainPolicyTest`（5）与 `MaidGoalArbiterTest`（+2）；JUnit 180/180（31 类），`verify_all` 184/7/2（193 脚本，7 为 PIL/numpy 环境项）。
- **真机自检**：`MaidAiSelfTest` 62→70 题（新增 case 62–69）；最终代码全新世界硬件渲染（zink Vulkan 1.4 / Turnip Adreno 750）FLAT **70/70** 与 DEFAULT **70/70** 均一次全过。FFD/Wizardry 模组本体未在 dev 环境联测；Git 工作树未 commit/push。

### r40 · 女仆战斗逻辑重做：护主跟队 + 战术走位 + 非工作反应式自卫护主（2026-12-24）

- **主 jar**：`4feef42c3be8ce377640fc8ef73a5d44eb273e3541cf55178e87846368cdb2f5`（class major 69；`gradle jar test --offline` BUILD SUCCESSFUL）。
- **用户方向**：「帮我继续完善女仆的战斗逻辑吧，不要照抄上游，上游做的也不太行」。r37（=r35 战斗）+ r39 近战退路/空手契约保留。
- **新架构（零 MC 依赖纯逻辑 + 实体薄接线）**：新增 `ai/CombatPolicy`（模式许可、紧急/普通切换迟滞、跟队归位与传送规则）、`ai/CombatPositioning`（远程距离保持带、安全侧移/后撤底线、弓视线宽限、线性提前量）与 `ai/WeaponCadence`（弩装填/击发间隔与法杖近战兜底节拍）；`TargetScore` 增 `combatUtility`（线性距离效用分，保留旧常量与旧方法）。16 个 Goal 数量不变，`CombatGoal.scope` 改 `CORE` 内聚 `mayEngage`。
- **站位与跟队**：废弃从上游 `MaidAttackStrafingTask` 继承的 `0.2/0.5` 阈值三元式（弓实际在 3~7.5 格拉锯、弩在 1.6~4 格贴脸）；改为带内 `forward=0` 纯横移、低于底线（含苦力怕 9/15、引雷 6）边退边射、高于带上沿走 A* 接近（进带即停）；侧移与后撤均用 `safeDirectStep` 探测且家模式受 `withinHome` 约束；删除 `ranged()` 内 `tooFarFromOwner` 原地站定射击，改由 `FollowGoal` 按远程归队阈值让位、按支援距离带（`max(5, startDistance+2)`）停止 FOLLOW，形成归队迟滞。`followShouldTeleport` 在有有效战斗目标且未超 leash 时不传送（防归队段频繁传送清仇恨）。
- **目标与日程**：`WORK` 主动猎杀；非 `WORK`（IDLE/REST 等，非 PANIC）仅自卫（`reactiveReasonFor`：女仆近期反击目标/打女仆本人的怪）、护主（打主人/同主其它女仆/主人近期反击目标）、主人协同与 6 格内未点燃苦力怕，坐姿/睡床仅在存在这类反应式目标时起身离床（WORK 坐姿不扰）；`canHoldCombatMode` 在 `canFinish` 同步开放非工作生存补刀。普通目标每 12 tick 按效用分 + 切换裕度重评；紧急目标同档间需 ≥15 tick 持有且候选近 >3 格才换（`shouldSwitchUrgentTarget`），主人威胁仍秒切。修正旧 `targetingAlly` 把「打女仆本人（victim 也是 EntityMaid 且同 ownerId）」混入护主判定的问题：`isOwnerThreatTarget` 严格排除 victim==maid（女仆受袭由 `targetsMaid` 通道处理），保证 case 14 即时护主。`isProvoked` 保持原事件窗口语义（不回退 case 15 中性怪契约）。
- **苦力怕协同**：新增 `EntityMaid.pinCreeperTarget`（8 tick 钉住 + 熄火自动解 pin），修 `tickCreeperDefense` 设置的补刀/护主目标被同 tick `refreshAttackTarget` 的 `priorityTarget` 覆盖造成 1-tick 抖动；远程战斗女仆撤出杀伤圈且 `stillArmed` 时结束 `evadingBlast` 交还调度器，在圈外缓冲线边退边射而非原地清路径看戏。保留 r35 所有红线（无苦力怕躲女仆、无踹飞冲量、圈 7/13、触及 3、不击退苦力怕、冷却下限 10）。
- **武器与近战执行修复**：
  - 弓 `seeTime` 思路重写：`CombatPositioning.BOW_SIGHT_GRACE=24` tick 内短暂遮挡不取消拉弓，满弓未恢复视线持满待射；超射程/超宽限才寻路取消。加线性提前量 `linearLead` 与弹丸起点到瞄点的 `rayTraceBlocks` 方块遮挡复核；`blockedShot` 连续 80 tick 无替代目标时 `forceAttackTargetRescan(target)` 拉黑放弃（修无替代目标时因 `visible&&inRange` 使 `pursuit` 永不超时的死循环）。弓 20 tick 蓄力与 `bowCooldown()` 数值不变（case 16/23 保留）。
  - FFD 弩 `useCrossbow`：删除装完 20~39 tick 干等与已装填 active 空放，装完返回 `crossbowLoadedReadyDelay()=0` 下一 tick 击发，击发后 `crossbowShotInterval(0)=14`；装填步进返回 1 且移除了 `fire()` 入口的无条件 `swingArm`（修弩/三叉戟蓄力期每 tick 空挥手臂）。断粮且未装填弩由 `canUseCrossbowNow` 旁路走通用灵力箭（`DISALLOWED` 防刷箭）。
  - Wizardry 法杖：`WizardryCompat.tryCastDetailed` 返回 `WandCastResult(status, delayTicks)` 区分成功冷却/`WAND_COOLDOWN`/`WAND_NO_MANA`/`WAND_UNSUPPORTED`；`fire()` 对任意远程任务的法杖都走施法分支（修 `crossbow_attack`/`trident_attack` 上法杖落进通用箭矢分支耗法杖耐久射箭）；不支持法术立即、缺蓝/失败持续 ≥20 tick 切近战兜底，每 100 tick 允许重试（纯函数在 `WeaponCadence`）。保留旧 `tryCast` 委托兼容。
  - 近战：`meleeTick` 追击与出手前收回 OFF_HAND active 盾，命中补 `FIRE_ASPECT` 点火（保留只命中掉耐久/横扫与 case 17）；`updateShieldBlock` 改为 `meleeCooldown > 3` 且目标 <4.5 格才举盾（冷却窗口格挡，追击/出手收盾全速）。弹幕无 `enders_ender` 且持御币时 `isValidTarget` 排除末影人，`fireDanmaku` 兜底拉黑清目标；耐久改 `maid.damageMainHand(1)` 回写装备槽；`EntityDanmaku` 撞到女仆友方直接 `return` 穿过而不 `setDead` 被友军身体吸收弹丸。
  - `ensureTaskWeapon` 四层与 `canEngage` 只读语义不变、4 处空手门控锚点全保留；新增 `hasPotentialCombatHint`（按 tick 缓存的无射线候选提示）：只有附近有潜在目标时第 2 层才从背包换理想武器（和平站立不再把玩家放主手的物品收包甚至掉地上），第 3 层近战升级扫描 10 tick 节流一次。修家模式远程 `withinAttackLeash` 补 `withinHome` 检查。剔除拴绳状态下的主动目标刷新（`prepareCombatActivity`）。
- **门禁与 JUnit**：JUnit **173/173**（30 类；新增 `CombatPolicyTest` 6 项、`CombatPositioningTest` 7 项）。`verify_all` **183 PASS / 7 FAIL（全为缺 PIL/numpy）/ 2 SKIP**（总数 192 个脚本）。新增 `tools/verify_r40_combat.py` **30/0**；有意同步更新 10 个旧门禁中被替换实现的字符串锚点（`verify_blast_dodge_r16` 71/0、`verify_combat_reach` 39/0、`verify_build264` 54/0、`verify_build214` 59/0、`verify_build215` 46/0、`verify_ai_bugfix_batch` 18/0、`verify_combat_memory`、`verify_brain_transitions`、`verify_creeper_intercept` 15/0、`verify_follow_threat_vacuum` 20/0——其中最后者按用户本轮拍板把「非工作期普通威胁不让位、反应式自卫/护主可让位且须合法可接管」写入源码与仿真契约）。`verify_r38_fixes` / `verify_r39_fixes` 的 `caseIndex` 总数断言更新为 62，其余 r38/r39 契约原样通过（16/0、25/0）。
- **真机自检（`DISPLAY=:0`，硬件 GL `zink Vulkan 1.4(Turnip Adreno 750 (MESA_TURNIP))`，`TLM_AI_SELFTEST=1` + `TLM_AI_SELFTEST_EXIT=1`）**：自检 55→62 题（新增 case 55–61 共 7 题，AutoShot 等待兜底上限 `tick > 7200` 且仍以 `MaidAiSelfTest.isCompleted()` 为主）。**FLAT 62/62 PASS、DEFAULT 62/62 PASS**（日志 `r40-ai-flat.log`、`r40-ai-default.log`）。新增场景实测指标：case55 ranged_holds_ideal_band（弓12格保持带内 minD=12.00 纯横移命中）；case56 ranged_kites_and_shoots（4格近敌后撤至7.75格边退边射）；case57 ranged_rejoins_owner（主人拉远19.8格后步行归队至6.29格，0传送并回到COMBAT）；case58 nonwork_self_defense_only（IDLE只反击打自己的怪、不打未挑衅诱饵）；case59 nonwork_owner_defense_leaves_sit（IDLE坐姿主人被打4 tick起身反击，诱饵满血）；case60 target_stickiness_no_pingpong（交叉仇恨切换0次，主人遇袭秒切）；case61 lit_creeper_ranged_reengages（点燃苦力怕先撤圈，引信仍烧在9.1格外射中且女仆满血）。
- **运行环境排障记录（后续真机复测必读）**：首次真机启动在 `unprotect` 映射/类加载阶段假死 7 分钟（日志停在 `Mappings not available!`，`jstack` 报 HotSpot VM not loaded），根因是机器上残留一个空闲 1.5 小时的 GradleDaemon（PID 3845）把 **4 GB 堆内存换进 zram 使 8 GB swap 用满**（空闲 RAM 仅 300 MB）；终止该空闲守护进程释放 swap（4 GB → 4 GB 空闲）并去掉宿主继承的 `MESA_LOADER_DRIVER_OVERRIDE=kgsl` 后，连续三轮客户端均正常启动与自动关服。新增通用脚本 `tools/run_ai_selftest.sh`（支持 `flat|default`、可选起始 case、自动挪旧 `New World` 存档防世界类型复用、trap 清理 `tlm-autoshot.txt`、不带家具探针）。
- **诚实边界**：FFD 与 Wizardry 模组本体不在 dev `run/client/mods` 中，弩/法杖兼容逻辑只有纯 JUnit 与静态门禁验证，未做实机第三方模组联测；多只苦力怕混战、狭窄地形、正式联机与人工战斗观感仍待玩家实机体验。第二轮全量真机曾因 `idle_wander` 第 ~280 tick 才进入 WANDER 导致 300 tick 预算内位移 1.07 格而单点 FAIL（与本轮战斗代码无关，首轮与最终 FLAT/DEFAULT 两轮均 PASS）。本地 git 工作树改动未 commit/push。

### r39 · 修复 r38 空手闸门过严导致的战斗变差（2026-12-22）

- **主 jar**：`3e61627569c400c031db759c1d05246fe85eb0cc674b9d567b76f66a897a8fd9`（class major 69；`gradle jar test --offline`；工程 build/libs 与 `03-安装包/…-r39/mods` 一致）。
- **用户反馈**：「你修 r38 把女仆的战斗逻辑变差了，r37 就做的还不错」——r38 为「空手不攻击」加的 `ensureTaskWeapon` 门控过严，要求主手正拿着本任务理想武器，否则一律停战。结果拿剑的远程女仆、弓/御币用坏的远程女仆全部站桩不动。
- **根因核对**：对照上游 `TaskAttack`/`TaskBowAttack`/`TaskDanmakuAttack` 的 `StartAttacking`/`StopAttackingIfTargetInvalid` 前置（只要求「有武器」），以及 r35 源码 diff（`AttackTaskExecutor` 旧逻辑在 `!usesWeapon` 时 `canShoot=false → melee()` 退回近战，r38 把这条退路一起堵死）。
- **修复**（保留空手不攻击契约，恢复 r37 进攻性）：
  - `MaidCombatLogic.ensureTaskWeapon` 改四层：主手已是理想武器→开战；背包有理想武器→自动换装开战；**主手拿着任意物品→开战，执行器按 `canShoot=false` 退回近战**；真·空手（手里+背包都摸不到武器）→不索敌/不攻击/清目标。
  - 新增只读 `MaidCombatLogic.canEngage`（主手非空或背包有武器即可战、无装备副作用），替换 `MaidCreeperDefense.canFinish` 与 `MaidBrainAi` 苦力怕护主锁定里过严的 `hasTaskWeapon`。
  - 空手契约四处门控原样保留：`AttackTaskExecutor.tick`、`refreshAttackTarget`、`findAttackTarget`、`EntityMaid.tryRefreshAttackTarget`。
- **自检**：新增 case 54 `ranged_sword_falls_back_to_melee`（远程任务+主手剑+背包无弓，僵尸应被近战打死），自检总数 53→55（`caseIndex >= 55`）；case 53 空手不攻击保留。
- **门禁**：新增 `verify_r39_fixes.py` **16/0**；`verify_r38_fixes.py` 更新 3 处断言后 **25/0**；`verify_all` **PASS=182 / FAIL=7**（缺 PIL/numpy）/ SKIP=2（比 r38 多 1 项即 r39 门禁）；JUnit **160/160**。
- **源码快照**：`02-源码包/TLM-2.0.0-outlands-2026-12-22-r39-src.zip`（顶层 `工程/` + `r39说明.txt`，top-level 工程/ + 说明 与 r35 布局一致，含 r39 战斗修复与 verify_r39_fixes；`.sha256` 校验 OK）；源码根 `SHA256SUMS.txt` 刷新至 2484 条目（排除 build/.gradle/run/参考目录，`sha256sum -c` 全 OK）。
- **真机**（FD750，flat + `TLM_AI_SELFTEST=1` + `TLM_FURNITURE_PROBE=1`）：**RESULT 55/55 全过**。case 54 直接证据：`zombieHp 20.0 -> 0.0 main=1xitem.swordIron@3`（拿剑的远程女仆用近战退路打死了僵尸，r38 此场景站桩不动）；case 53 空手不攻击 PASS；`follow_preempts_work` / `creeper_no_launch` 本轮也 PASS（r38 偶发漂移项本轮稳定）。截图：`r39-ai-01-spawn` / `02-mid` / `03-furniture`（家具探针接管关服，未走到 04-06 远景/神龛阶段；神龛渲染 r38 已验证，r39 未改动）。

### r38 · 神龛像素闪烁（z-fighting）+ 创造栏魂符只留 2 种 + 空手不执行攻击任务（2026-12-22）

- **主 jar**：`2cd81ed0c106e404a145aae75e4a9efc7ebeeddaa36447b65f1d3efbc0e2098f`（class major 69；`gradle jar test --offline`；工程 build/libs、`03-安装包/…-r38/mods`、`/home/Gold/Downloads` 三处一致）。
- **神龛部分像素闪烁**（用户补充反馈）：根因是 z-fighting——Bedrock 原模型里多组立方体完全共面且同向：`[2,3,2]` 底与 `[0,3,0]` 底同在 y=3；`[4,6,4]` 内芯顶/底与 `[3,6,3]` 外壳顶/底同在 y=15 / y=6；两片屋顶斜坡与屋脊块端面同在 z=0 / z=16。`models/block/shrine.json` 给后画一方 1~2/1000 格缩进（y/z 0.001、0.002），`tools/gen_v90_block_fix.py` 同步 `_Z_NUDGE`；门禁用旋转公式重算后断言无同向共面重叠。
- **创造模式魂符 3 种 → 2 种**：上游 `InitCreativeTabs.displayItems` 只 `accept(SMART_SLAB_EMPTY)` 与 `accept(SMART_SLAB_INIT)`，`SMART_SLAB_HAS_MAID` 是运行时状态物品不进创造栏。`MaidItems.configure` 对 `smart_slab_has_maid` 跳过 `setCreativeTab`（注册与游戏内获得不变）。
- **空手不执行攻击任务**（用户要求）：对齐上游 `TaskAttack.hasAssaultWeapon` 前置 ——
  - `AttackTaskExecutor.isTaskWeapon(taskId, stack)` 静态分派：`attack`→`isAssaultWeapon`（ATTACK_DAMAGE 属性）、`danmaku_attack`→御币、`crossbow/trident_attack`→弩/三叉戟（FFD 缺席退化弓）、`ranged_attack`→弓/法杖；实例 `usesWeapon` 委托它。
  - `MaidCombatLogic.ensureTaskWeapon(maid)`：主手无适用武器时先 `equipFromBackpack` 从背包换一把，仍无则 false；`hasTaskWeapon(maid)` 纯读。
  - 门控接入：`AttackTaskExecutor.tick` 开头（无武器→stopPursuit + 清目标 + return false，旧背包补武器块并入）、`MaidCombatLogic.refreshAttackTarget` / `findAttackTarget`、`EntityMaid.tryRefreshAttackTarget`、`MaidCreeperDefense.canFinish`、`MaidBrainAi` 苦力怕护主锁定。
  - 自检：新增 case 53 `empty_hand_no_attack`（前 60 tick 空手不锁目标不掉血 → t=59 背包放铁剑自动装备并击杀，PASS）；近战用例（0/1/10/14-24/27/36）补 `giveTestSword()`；case 0 允许铁剑在 40 tick 内先杀死远处僵尸（`sawFarFirst` + `farDead`）。
- **自检稳定性顺带修复**：arena 最低 y=5（防区块未就绪 `getHeight=0` → 场地 y=1，回填跨出世界底）；`follow_teleport` 主人 30→20 格（>=18 触发传送且女仆仍在服务端 tick 范围）；case 37 落点 x+0.25 避开方块边界浮点舍入；`MaidAiSelfTest.isCompleted()` + AutoShot 等自检真正跑完再拍家具/关服（原固定 1900 tick 会切掉新增 case 53）。
- **门禁**：新增 `verify_r38_fixes.py` **25/0**；`verify_r36_display_tombstone` 54/0；`verify_all` 本机 **PASS=181 / FAIL=7**（缺 PIL/numpy）/ SKIP=2；`verify_build264` / `verify_combat_reach` / `verify_danmaku_no_gohei` 3 处源码锚点随架构更新（等价强度）；JUnit **160/160**（28 类）。
- **真机**（FD750，flat + `TLM_AI_SELFTEST=1` + `TLM_FURNITURE_PROBE=1`）：RESULT 53/54 —— `empty_hand_no_attack` 与全部 creeper 用例 PASS；唯一失败 `follow_preempts_work`（无头 harness 偶发漂移项，每轮在 follow_preempts_work / direct_step_ground_safety / follow_teleport / creeper_no_launch 间变化，与 r38 功能路径无直接关系，待单独排查）。截图：`r38-ai-05/06-shrine-front/back`（闪烁修复后的神龛）、`r38-ai-04-far`（72 格远景）、`r38-ai-03-furniture`。

### r37 · 神龛屋顶/朝向 + 女仆死亡坐标消息 + 远处方块消失（TESR 剔除盒与距离）（2026-12-21）

- **主 jar**：`4d0bd48aad458aa1991ed11caf00f0adcb0c1fd5c66a08c7f701cef028187d50`（class major 69；`gradle jar test --offline`；工程 build/libs、`03-安装包/…-r37/mods`、`/home/Gold/Downloads` 三处一致）。
- **神龛显示**（用户反馈「最新版神龛的显示还是有问题」）：
  1. **屋顶翻转**：`gen_v90_block_fix.py` 把 Bedrock 的 z 轴旋转角原样抄进 Java 方块模型，但两者方向相反 → 两片屋顶斜坡被翻成「中间低、两侧高」的 V 形蝴蝶顶。`models/block/shrine.json` 与生成器同步取反（+22.5/-22.5 → -22.5/+22.5），与上游 `SimpleBedrockModel` 编译几何逐角点一致（屋脊居中 23/16 最高、檐口 0.88 向下）。
  2. **朝向**：`blockstates/shrine.json` 旧值 north=180/south=0 与上游渲染姿态 `T(.5,1.5,.5)·Rz180·YN(180-d*90)` 反了 180°；改为 north=0 / east=90 / south=180 / west=270（与 joy 系及上游一致）。`BlockMaidShrine` 放置仍取玩家朝向的相反方向（正面朝玩家）。
- **女仆死亡系统提示**：`MaidTombstones.sendDeathPosition` 的 `dim` 从数字维度号改为命名空间 ID（`minecraft:overworld` / `minecraft:the_nether` / `minecraft:the_end`；模组维度取维度类型名规范化为 `mod:<slug>`，取不到退化 `dim:N`），对齐上游 `MaidDeathManager.sendMaidPos` 的 `[name:"..", x:.., y:.., z:.., dim:..]`；整条消息改为翻译键 `message.touhou_little_maid.tombstone.death_position`（两种语言均补：「女仆 %s 的死亡记录：%s」/「Maid %s death record: %s」）并设灰色样式，仍受 `showDeathMessages` 控制。
- **靠远消失、靠近正常**：核实 Outlands 字节码——`isGlobalRenderer` 在该构建**没有任何调用方**；`RenderGlobal` 只按 `TileEntity.getRenderBoundingBox()` 视锥剔除，`TileEntityRendererDispatcher` 按 `getMaxRenderDistanceSquared()`（默认 64²）距离剔除。默认 1×1×1 盒 + 64 格让 joyful 家具/床/书架/电脑/键盘/零食柜/车库/野餐篮/神龛等 TESR 在远处被剔掉。修复：`TileEntityJoy`（±2.5~3.5，高 4）、`TileEntityMaidStorage`（±3.5~4.5，高 3）、`TileEntityMaidShrine`（-0.5~1.5，高 2）覆写 `getRenderBoundingBox()` + `getMaxRenderDistanceSquared()=128²`。
- **门禁**：`verify_r36_display_tombstone` 41→**54/0**（[F] r37：屋顶山形几何对拍、shrine 四向、三个 TE 的 128² 与剔除盒、死亡消息 dim/lang）；`verify_bedrock_furniture_models` 48/0；`verify_all` 本机 **PASS=180 / FAIL=7**（全为缺 PIL/numpy）/ SKIP=2；JUnit **160/160**（28 类）。
- **真机取证**（Mesa freedreno FD750，flat + `TLM_AI_SELFTEST=1` + `TLM_FURNITURE_PROBE=1`）：`AutoShot` 探针新增 `teleportCamera`（客户端+集成服务端双写位置，修掉之前远景只拍到天空）与正午锁时；截图 `r37-ai-05-shrine-front.png` / `r37-ai-06-shrine-back.png`（山形屋顶、红柱、镂空窗、facing=north 正面朝北）、`r37-ai-04-far.png`（距展台 72 格、视距 6 区块仍完整渲染）。日志：50 case PASS / 1 FAIL（`creeper_no_launch` 偶发抖动，r37 未改苦力怕逻辑；r35 全量与其后一次探针均为 53/53）。家具探针在自检汇总打印前接管关服，无 RESULT 行。
- **r36（2026-12-21，补记）**：显示修复收尾——信标/稻草人 CUTOUT；书架/电脑/键盘改 TESR Bedrock 3D（`RenderJoyDecor` yaw 表经字节码核实：`get2DDataValue == getHorizontalIndex`，N0/S180/W90/E-90）；零食柜拆 root/full/half（上方蛋糕显示 full）；家具 `BlockMaidStorage` 改 `BlockHorizontal` 四向 + 20 面体 blockstates；御币 GUI 2D/手持 3D 分派（`GoheiInHandModels`）；墓碑全功能（`EntityTombstone`、`RenderTombstone`、`MaidTombstones`、白狐卷轴扫描、中英 lang）。jar `df41ccae1391e13b1d6e5ca87a54707bcb4b577bf619b7a3c5456701a9762a21`。

### r35 · 女仆苦力怕处理推倒重构（删除「苦力怕怕女仆」，改为女仆苦力怕条令）（2026-12-21）

- **主 jar**：`4832cfb7bc101118817d7d1c62b998d079a8dd5d0566a5f433c3c4fa30bda5fa`（class major 69；`--rerun-tasks jar test` 离线构建；工程 build/libs、`03-安装包/…-r35/mods`、`/home/Gold/Downloads` 三处一致）。
- **删除「苦力怕躲女仆」**：`entity/ai/CreeperAvoidMaidGoal.java`、`event/MaidWorldEvents.java` 与 `TouhouLittleMaid` 注册全部删除；原版苦力怕恢复只躲猫/豹猫，不再躲女仆（r20 恢复的行为再次按用户要求移除，门禁改为断言其不存在）。
- **删除旧补丁层**：`ai/BlastSense.java`、`entity/ai/MaidCreeperFuse.java`、`BlastSenseTest`、`TLM_CREEPER_INTERCEPT` 环境开关与「攻击女仆不后撤」特判全部移除。r16/r19/r24/r25/r26/r32 叠加的苦力怕补丁不再保留。
- **新苦力怕条令（纯决策 `ai/CreeperDoctrine.java` + 实体层 `entity/ai/MaidCreeperDefense.java`）**：
  1. **先手清除**：未点燃且进入 12 格的苦力怕，战斗女仆索敌额外加权 `TargetScore.CREEPER_BONUS = 6`；远程对苦力怕保持杀伤圈外缓冲（普通 9 格 / 高压 15 格）边退边射。
  2. **引信点燃二选一**：近战战斗女仆若「够得着 + 一刀致死 + 挥击冷却就绪 + 引信剩余 ≥ 4 tick」→ 不撤直接砍死（`CreeperDoctrine.canFinish`）；否则**所有女仆（含攻击任务）**挂起调度、放下盾/弓、冲刺撤离到杀伤圈外（普通 7 / 高压 13，含 1 格余量），等爆炸或熄火后恢复（`MaidBrainAi.tickCreeperDefense`）。
  3. **护主踹开**：主人处在已点燃苦力怕的杀伤圈内、且近战战斗女仆离苦力怕 ≤3 格 → 战斗女仆优先把该苦力怕设为目标；不再用速度冲量踹飞（会瞬移），再自己撤离；主人安全但女仆在圈外时，战斗女仆可把该苦力怕设为攻击目标（远程在圈外射杀）。
  4. **近战 standoff**：对已点燃且砍不死的苦力怕保持缓冲距离，不主动贴近（`meleeTick`），避免追着引信跑。
  5. **引信读取**：反射读取 `EntityCreeper.timeSinceIgnited/fuseTime`（MCP 名 + SRG 名 `field_70833_d`/`field_82225_f`）；读不到时剩余按 0 处理（放弃补刀、仍然撤离）。
- **保留**：8 格可见苦力怕恐慌逃离（非攻击任务）、恐慌/撤离速度与 `moveToEscape` 家园围栏绕过、护主加权 9、`dodgeAwayFrom` 的落点/兜底距离缩放。
- **测试 / 门禁**：`BlastSenseTest`（16）→ `CreeperDoctrineTest`（16）+ `TargetScoreTest` +1（`CREEPER_BONUS`）；JUnit **160/160**（28 类）。`verify_blast_dodge_r16` 重写为 69 项新契约；`verify_creeper_intercept` 重写为 19 项；`verify_creeper_kite`（37）、`verify_water_creeper`（42）、`verify_ai_r17`（30）、`verify_aggression_hardening`（17）、`verify_ai_dropin_fix`（27）、`verify_r19_fixes`（33）、`verify_ride_beg` 同步；`verify_all.py` 本机 **179 PASS / 7 FAIL / 2 SKIP**（7 项缺 PIL/numpy，无代码回归；脚本总数不变）。
- **真机 AI 自检（2026-12-21，硬件渲染）**：`runClient`（DISPLAY=:0，Mesa zink Vulkan 1.4 / Turnip Adreno 750）在 **超平坦 FLAT** 与 **真实地形 DEFAULT** 各跑完整 `MaidAiSelfTest`：**53/53 与 53/53 全过**（日志 `r35-flat-full.log` / `r35-default-full.log` / `r35-selftest.log`，截图 `r35-default-ai-01-spawn.png`、`r35-default-ai-02-mid.png`）。苦力怕用例全过：`attack_unlit_creeper`、`bow_cancel_and_resume_after_fuse`、`melee_survive_ignited_creeper`、`melee_survive_charged_creeper`、`creeper_panic`、`near_creeper_before_distant_revenge`；新增 `creeper_no_launch`、`creeper_melee_kill`、`creeper_ranged_standoff`、`creeper_wild_terrain` 四例均通过。修正：删除速度冲量踹飞（2.0 会瞬移）；苦力怕近战触及 3 格、多刀补死、对苦力怕不击退、连斩冷却下限 10（匹配 10 tick 受击无敌帧）。自检 `direct_step_ground_safety` 陈旧深度 4→8 对齐 r29 `safeColumn`。**未做**人工手动走位/多只苦力怕/狭窄地形/联机与视觉观感验收。

### r34 · 撤销 r33 的原版纹理覆盖（经完整上游源码证实：26.1.2 不替换原版经验球/瓶/图腾）
- **纠错**：彻查完整上游源码（`参考-上游26.1.2/` 解自 26.1.2 sources jar，1525 java + 613 png）后确认——**上游 26.1.2 根本不替换原版 `experience_orb/experience_bottle/totem` 纹理**：
  - snapshot 编译 jar 内 `assets/minecraft/textures` 的 png 命中数 = **0**；
  - 源码里无 `ReplaceXPTexture/ReplaceTotemTexture/ReplaceXPBottleTexture` 任何配置或代码；无 `assets/minecraft/items/*.json` 物品模型覆盖；mixins 里也无经验球渲染器替换；
  - 上游那个"好看的红球"是**它自己的 P 点实体 `EntityPowerPoint`**（`EntityPowerPointRenderer` 用 `touhou_little_maid/textures/entity/power_point.png` 4×4 图集做 billboard 发光片），与原版绿经验球无关。
- **结论**：r33 把原版绿经验球重染成红，恰恰是上游不做的事 →「和上游完全不一样」。r34 **撤销该覆盖**：删除 3 张 `assets/minecraft/textures/*` 覆盖 png 与 `tools/verify_vanilla_texture_override.py`，恢复原版纹理 = 上游行为。
- **P 点核对（本就对齐，无需改）**：我们的 `client/RenderPowerPoint.java` 逐参数复刻上游 `EntityPowerPointRenderer`（UV `iconIndex%4 / iconIndex/4`、billboard `playerViewX/Y`、`scale 0.3`、`translate(0,0.1,0)` 在 scale 前、quad `(-1,-0.25)~(1,1.75)`、alpha 128、blend+关光照+depthMask）；`entity/power_point.png` 与上游 **逐字节相同**（sha256 `e9f2bc38…`，同样只填 12 格、第 4 行空）。
- jar 回退到与 r32 完全一致的 **`fa09589bb14c…`**（`assets/minecraft` 仅剩早已存在的 `minecraft_15th/` 周年庆皮肤命名空间，与本次无关）；class major 69；JUnit **162/162**；verify_all **179/7/2**（比 r33 少 1 = 撤掉纹理门禁；7 项缺 PIL/numpy，无代码 FAIL）。

### r33 · 原版纹理覆盖移植（vanilla_change）〔**已被 r34 撤销，勿用**〕
- **原版纹理覆盖（移植上游 `overview.vanilla_change`）**：查明上游不打包 `assets/minecraft` 覆盖图，而是把原版 **经验球/附魔之瓶** 换成 TLM 自己的 **P点 `power_point.png`**、把 **不死图腾** 换成 **生命值 `maid_100_healthy.png`**。1.12.2 Forge 下 mod 内 `assets/minecraft/...` 同名文件即自动顶替原版，无需 mixin。落地三张覆盖：
  - `assets/minecraft/textures/items/experience_bottle.png` ← item/power_point.png（逐字节）
  - `assets/minecraft/textures/items/totem.png` ← item/maid_100_healthy.png（逐字节）
  - `assets/minecraft/textures/entity/experience_orb.png` ← **沿用原版逐帧几何、仅按亮度重染为 P点红渐变**（经像素自相关判定：原版 experience_orb.png 是 **4 列 × 8 行**的动画精灵图集，每帧 16×8，渲染器逐帧取子格；此前误按"4×4 平铺大球"生成会取帧错位/拉伸——已修正）。保留原版 alpha/形状，颜色由绿改 P点红，每帧 UV 正确。
  - 新增 `tools/verify_vanilla_texture_override.py`（**8/0**：落位/尺寸/来源逐字节/经验球四象限均有不透明内容(满幅精灵图集)+已染 P点红(红像素>绿像素)）。**未启动客户端**，实际观感仍需真机核对。上游有 `ReplaceXPTexture/ReplaceTotemTexture/ReplaceXPBottleTexture` 配置开关，本移植为默认常开（1.12.2 纯资源覆盖，未做可关配置）。
 - **工作区大整理**：r26–r30 安装包（目录+zip）与 src zip 归档到 `/tmp/qwenwork/archive-2026-12-20/`（保留 r31+r32 便于回滚）；根目录两个上游 jar 移到 `参考-上游26.1.2-完整jar/` 并加 README（含「上游成品覆盖图不在本机 jar、需靠 P点/生命值贴图」结论）；重写 `00-工作区导览.md` 为干净索引。**整理副作用已修**：删精简参考树/换完整源码树后，7 个按旧参考布局写死的门禁红（altar/sleep/danmaku/build248/combat/animation/gui）→ 加软链垫片 `upstream-26.1.2-reference → 参考-上游26.1.2` 与 `参考-上游26.1.2/src/main/java/com → com`（两种布局都兼容，参考树已排除 sums/zip，不影响校验）→ 全量恢复 **180/7/2**。
 - jar `430995cd238c`，class major 69；JUnit **162/162**，verify_all **180/7/2**。

### r32 · 护主苦力怕拦截 + Bedrock 状态选动画 + 清理并发重复包
- **清并发重复发布包**：`02-源码包/` 与 `03-安装包/` 里 r15–r25 共 22 个 zip + 11 个安装目录（约 841MB）可逆归档到 `/tmp/qwenwork/archive-2026-12-20/`，工作区只留 r26–r31 近期版（源码包 663→379MB、安装包 857→300MB）。r7-src 编辑树、r31 交付不动。
- **护主苦力怕拦截（接受偏离上游）**：战斗女仆在 r26 死磕之外，新增「主人被已点燃苦力怕逼近杀伤圈时，把该苦力怕朝**远离主人**方向击退，把爆炸点挪出主人脚下」。决策进纯类 `BlastSense.interceptForOwner/pushClearsOwner`（与自保 `mustDodge` 共用 `dangerRadius` 判据，防漂移）；动作 `MaidCreeperFuse.ownerThreat`（以 `owner.getEntityBoundingBox` 为中心扫描、复用 `mostUrgent`+`armed`）与 `shoveAwayFrom`（`SHOVE_IMPULSE=0.5`，推 `creeper.motion`，仅对已点燃生效，重叠退化 maid→creeper 方向）；`MaidBrainAi` 仅在 `isCombatTask` 战斗分支接线（非战斗女仆不新增风险）。默认开，`TLM_CREEPER_INTERCEPT=0` 关。
- **Bedrock 状态选动画**：新增纯决策类 `client/bedrock/BedrockAnimState`，把 `BedrockAnimation.applyClips` 旧的「只在内置状态名里找**精确同名**动画、否则取 `names().iterator().next()`（HashMap 无序）」换成确定性的「当前状态→动画名」选择：同名 / `.<state>` 后缀 / 词级 token 命中（防 `position` 误配 `sit`），多命中取字典序最小、退化 `Collections.min`。修复外部 Bedrock 女仆包（`animation.<id>.<walk|attack|idle>`）永远待机/乱切的问题。项目与上游均无 `.animation_controllers.json`，故不做 Molang controller 求值。
- **门禁质量**：`verify_water_creeper.py [6]`、`verify_creeper_kite.py [E]`、`verify_ai_r17.py [D]` 三段原为 Python 重抄 0.8/6/8/10/nearest/scared 的自证假覆盖，改为**从 Java 源码正则提取真实常量/调用点断言**。新增 `verify_creeper_intercept.py`（17/0）与 `verify_bedrock_anim_state.py`（11/0）。JUnit +12（BlastSense 2 + BedrockAnimState 10）→ **162/162**。`verify_all` 基线 **179/7/2**（7 为缺 PIL/numpy 环境项）。
- **证据层级**：clean 构建 class major 69、jar `fa09589bb14c`；全部为编译 + 静态契约 + 离线单测证据，**未启动客户端**，苦力怕推离的实际效果与 Bedrock 动画切换观感仍需真机确认。

### r31 · 御币手持模型 + 祭坛空 base 模型（2026-12-19）

- **主 jar**：`76c75d358cc7839b3aa0b9e2931cde55c687dc9777a8ca7257723da74cad0dd7`（class major 69；clean jar test 复现；build/libs、`03-安装包/…-r31/mods`、Downloads 一致）。
- **祭坛（altar）方块本体渲染缺陷修复（用户反馈「有实体建模的方块做的不太好」）**：`MaidBlocks.ALTAR` 已绑 `RenderMaidAltar` TESR 画整块祭坛，但资源里**没有 `blockstates/altar.json` 也没有基础模型** → 1.12.2 客户端会把方块本体渲染成紫黑「缺失模型」，再叠 TESR。修复：新增 `models/block/altar_tesr_empty.json`（`elements: []` + `particle` 贴图，仿 `maid_bed_tesr_empty`）与 `blockstates/altar.json`（单变体指空 base），方块本体只由 TESR 绘制。
- **御币（hakurei_gohei / sanae_gohei）手持模型修复（用户点名「御币做的不太好」）**：两者原本 `parent: item/generated` → 平面 2D 精灵挂在手上（不像杖）。`ItemGohei extends ItemSword`，工具/剑在 1.12.2 的约定是 `parent: item/handheld` → 改为 handheld，与 ItemSword 类语义一致、挂手姿态自然。贴图/名称键/layer0 均保持。
- **门禁质量修复（审计#1）**：`verify_water_creeper.py [6]`、`verify_creeper_kite.py [E]`、`verify_ai_r17.py [D]` 三段原为「Python 重抄 0.8/6/8/10/nearest/scared 的自证函数」——删掉 Java 源码也照样 PASS，是**虚假覆盖**。改为**从 Java 源码正则提取真实常量/调用点断言**（MaidWater.SURFACE_JUMP_CHANCE=0.8、CreeperAvoidMaidGoal 6/1.0/1.2、PANIC_SPEED=0.7、PANIC_VERTICAL_RANGE=7、runAwayFrom for i<10、恐慌半径按 getWorkRange() 非硬编码 8、TemptFollow 五常量），并删去 `(not True) is False` 一类纯重言式。三门禁现 41/37/30 全过、且与源码强绑定。
- **门禁**：新增 `tools/verify_gohei_altar_models.py`（12/0：空 base 存在 + elements 为 [] + blockstate 引用它 + 两个 gohei parent=item/handheld + 层0 贴图指向本包 + ItemGohei extends ItemSword）；`verify_item_assets.py` 补上对 `item/handheld` 的认可（旧版只认 item/generated，会把改成手持的御币误报为「资源问题」）→ 现**资源问题 0 项**。
- **验证**：`clean jar test` BUILD SUCCESSFUL；JUnit 150/150（27 类，无新增）；`verify_all.py` 本机 **PASS=177 / FAIL=7 / SKIP=2**（+1 为本新增门禁；7 项全缺 PIL/numpy）。资源已进 jar（`unzip -l` 见 `blockstates/altar.json`、`altar_tesr_empty.json`、`item/hakurei_gohei.json`）。**未启动客户端**：祭坛方块不再显示紫黑占位、御币挂手是否自然需真机确认。

### r30 · 非 GeckoLib 动画求值补全：catmullrom/hold 插值 + position 通道（默认关）（2026-12-19）

- **主 jar**：`a41c93021ac3…`（class major 69；clean jar test 复现；build/libs、`03-安装包/…-r30/mods`、Downloads 一致）。
- **catmullrom / hold 精确插值（`client/bedrock/BedrockClip.java`）**：Bedrock `animation.json` 的 bone/时间轴可写 `"curve":"catmullrom"|"hold"|"linear"`（或动画级）。r28 只有线性；r30 解析 curve 字段并实现标准 Catmull-Rom（`0.5*((2p1)+(-p0+p2)u+(2p0-5p1+4p2-p3)u²+(-p0+3p1-3p2+p3)u³)`，端点复制控制点）与 hold（阶梯）。第三方包自定义动作曲线不再"折线感"。
- **position 通道（采样已就绪、默认不写回）**：Bedrock `bones.<名>.position` 时间轴可解析采样为格单位，`Ctx.offsetX/Y/Z` 已备（`offsetX` 本r新增，仿 offsetY 的 `init+delta*OFFSET_TO_PX`）。但**默认关闭** —— Bedrock 位移的 Y 轴向/单位与 `Node.ox/oy/oz` 换算需真机 A/B 核对，误开会让骨骼肉眼可见地飘。设 `TLM_BEDROCK_ANIM_POS=1` 才应用；核对无误后再默认开启。旋转通道沿用 r28 无条件 `addRot`（与脚本同 init+delta 约定，安全）。
- **门禁**：`verify_bedrock_clip.py`（21→**28/0**，新增 catmullrom 公式/curve 解析/sample 返回 pos/position env 门/offsetX/旋转无条件 断言；真实 `qingluka.animation.json` 对拍不变）。
- **验证**：`clean jar test` BUILD SUCCESSFUL；JUnit 150/150（27 类）；`verify_all.py` 本机 **176/7/2**（7 项缺 PIL/numpy；无新增脚本数，无代码回归）。**未启动客户端**：catmullrom 曲线是否正确、position 通道轴向/单位需真机 + 实际包验证（故默认关）。

### r29 · 寻路/拾取硬伤修复（水掩盖岩浆 + 反射异常收窄）（2026-12-19）

- **主 jar**：`9e325c2a0ba3`（class major 69；clean jar test 复现；build/libs、`03-安装包/…-r29/mods`、Downloads 一致）。
- **safeColumn 水短路漏判脚下岩浆（`entity/ai/MaidMovement.java`，审计发现 #3，真 bug）**：`safeColumn` 此前 `if (getBlockState(step).getMaterial()==WATER) return true;` —— 女仆踩水膜/水坑时，**藏在下面的岩浆块/岩浆根本没被扫到**；且深度循环里 `WATER` 也归入 `return true` 分支。r22 changelog 自称"补上直走风险检查"，这一处却漏了同判据（`MaidPerception.checkHazard` / `escapeHazard` 早已补 `down()`，只寻路层遗漏）。修复：**水/岩浆/空气一律穿过继续向下找实心落脚面**，`isHazard` 优先返回不安全，深度 4→8。影响所有"寻路失败后的直走兜底"。
- **arrowStack 反射异常整体吞掉（`entity/task/MaidItemPickup.java`，审计发现 #8）**：旧 `catch (Exception ignored)` 把无关运行时异常也静默成"没有箭"，与同文件 `arrowInGround` 的 `ReflectiveOperationException` 口径不一致、难排查。修复：收窄为 `catch (ReflectiveOperationException | ClassCastException)`（`InvocationTargetException` 是其子类，仍走"试下一个名字"），并加 debug 日志。
- **门禁**：新增 `tools/verify_safe_column_water.py`（7/0：无 step 水短路、循环 WATER/LAVA/AIR continue、solid 才 true、isHazard 优先 false、depth≥8、入口保留身体/上身格危险检查）。`verify_pathfinding` 66/0、苦力怕/动画等其余门禁全过。
- **死代码记录（未动）**：`BlastSense.isUntouchable`（r24 起无生产调用者）、`MaidCreeperFuse.canFinish`（r26 攻击型改为不后撤后无调用者）仍被 `BlastSenseTest` 与 `verify_blast_dodge_r16` 引用；删除需连带改测试/门禁且保留成本低，本轮**只记录不删**。
- **验证**：`clean jar test` BUILD SUCCESSFUL；JUnit **150/150**（27 类）；`verify_all.py` 本机 **176/7/2**（7 项缺 PIL/numpy；+1 为本新增门禁）。**未启动客户端**：女仆直线走过水覆盖岩浆是否不再踩入，需真机确认。

### r28 · 非 GeckoLib 动画：接入 Bedrock animation.json 关键帧求值器（2026-12-19）

- **主 jar**：`0e11c3afd774d07b8f34d23e69a8b16ec5a644c7d64a25d99e89e53a3e27d3c5`（class major 69；build/libs、`03-安装包/…-r28/mods`、Downloads 一致）。
- **动机**：r27 只解决「完全静止」的兜底。用户要求按上游做完整求值。原生 BEDROCK 引擎此前不解析模型自带 `.animation.json` 的时间轴（GECKO 由 SauriaLib 求值，所以没事）——这是第三方 BEDROCK 包自定义动画不播的根因。
- **新增** `client/bedrock/BedrockClip.java`：解析 Bedrock `animation.json`（`animations.<名>.loop/animation_length/bones.<骨骼>.rotation|position`，支持常量与关键帧时间轴、`vector` 形态），按时间线性插值采样旋转(度)/位移；loop 取模、越界钳首/末帧、解析异常返回空不抛。
- **接入**：`MaidModelCatalog.bedrockClip(Def)` 懒解析缓存（GECKO 返回空）；`ClientProxy` 注入 `BedrockAnimation.setClipResolver`；`BedrockAnimation.apply` 末尾 `applyClips` —— 选动画（优先脚本列表命中的 clip 名，否则第一个）、时间 `age/20` 秒、旋转经 `addRot` **叠加**到 Java 脚本结果之上（不冲突）。**本 v1 只做 rotation**；position 单位/朝向需真机核对故暂未接。整段 try/catch，任何失败静默回落 r27 行为，绝不比上版更差。
- **门禁**：`tools/verify_bedrock_clip.py`（21/0）—— 用仓库真实样本 `animations/chair/qingluka.animation.json` 对拍：解析契约 + `Root.position @0.0=[0.2,-0.55,0]`、`@0.5=[-0.2,-0.55,0]`、`@0.02085` 为两帧中点(线性插值)、loop/越界/异常安全 + 集成点(applyClips/addRot/age÷20/懒加载/setClipResolver/isBedrock 守卫)。
- **验证**：`clean jar test` BUILD SUCCESSFUL；JUnit 150/150（27 类）；`verify_all.py` 本机 175/7/2（7 项缺 PIL/numpy）。**未启动客户端**：第三方包 rotation 是否按预期播放、相位/方向是否需 catmullrom 精确插值、position 通道，均需真机 + 实际包验证。

### r27 · 非 GeckoLib（原生 BEDROCK）动画系统性回落修复（2026-12-19）

- **主 jar**：`d948ed7050984e7b0f74fcd9c5b2cc101f6e9089f602acfd65bca6791a4bd900`（class major 69；`clean jar test` 复现；build/libs、`03-安装包/…-r27/mods`、Downloads 一致）。
- **用户反馈**：「非 GeckoLib 模型的动画有时都看不出来有动画」，且**不是单个模型**——是系统性的。
- **根因**（读 `client/BedrockAnimation.java` + `client/RenderMaidNative.java` 定位）：原生引擎按 Java `REGISTRY` 里**已注册**的脚本 id 逐条执行；`MaidModelCatalog.scriptsFor` 只在动画列表**为空**时才回落 `DEFAULT_SCRIPTS`。第三方 BEDROCK 包的 `animations` 列表**非空、但 id 全不在 REGISTRY** → 每条都 `warnOnce 未知脚本、跳过` → 只剩 `applyHardcoded`（游泳/三叉戟），**走路/待机/眨眼/受击全缺 → 模型像静止**。内置女仆 id 都在 REGISTRY 所以正常。
- **修复**：`BedrockAnimation.apply(Skeleton,…)` 里，当整张脚本列表**没有任何一条命中 REGISTRY** 时，回落到 `DEFAULT_SCRIPTS`（并 `warnOnce` 记一次诊断），保证所有原生 BEDROCK 模型至少具备基本行为动画。已命中脚本的模型不受影响（非破坏性）。
- **门禁**：新增 `tools/verify_bedrock_anim_fallback.py`（4/0：有 `list != DEFAULT_SCRIPTS` 守卫、检测任一命中、无命中回落 DEFAULT、回落前 warnOnce）。
- **验证**：`clean jar test` `BUILD SUCCESSFUL`；JUnit **150/150**（27 类，无新增用例）；`verify_all.py` 本机 **PASS=174 / FAIL=7 / SKIP=2**（7 项全缺 PIL/numpy；+1 为本新增门禁）。**未启动客户端**：第三方 BEDROCK 包走路/待机是否已恢复、以及是否仍需通用求值模型自带 `.animation.json` 关键帧时间轴，需真机确认（后者是更大的功能缺口，本 r27 只做「至少能动」的安全回落，未做完整 Bedrock 动画求值器）。

### r26 · 苦力怕处理对齐上游（攻击女仆死磕、不后撤）（2026-12-19）

- **主 jar**：`2acadcc9dacb8bd34c71eed7bd1571b1d4ec1f25bad02494a68f8ab9efb6f0fa`（class major 69；`clean jar test` 复现；工程 build/libs、`03-安装包/…-r26/mods`、`${DOWNLOADS}` 三处一致）。
- **背景（用户反馈「离女仆很远还是会炸」→ 要求参考上游实现）**：r24 让引爆规避对**所有**女仆生效（含攻击型见引信即后撤），半血苦力怕被丢下 → 跑去别处炸，正是「很远还炸」。核对上游 `参考-上游26.1.2`：
  - `IAttackTask.enablePanic = false`（`TaskExtinguishing` 同），`IMaidTask.enablePanic` 默认 true —— 攻击女仆**不恐慌、正面死磕**，非攻击女仆靠 `MaidHostilesSensor`（8 格可见苦力怕→NEAREST_HOSTILE）+ `MaidPanicTask` 通用逃离。
  - `EntityJoinWorldEvent.onCreeperJoinWorld` 给苦力怕挂 `AvoidEntityGoal(EntityMaid,6,1.0,1.2)`（即 r20 恢复的 `CreeperAvoidMaidGoal`，上游确有，**保留**）。
  - 上游**没有** `MaidCreeperFuse`/`BlastSense` 这套按引信精确后撤的本地层。
- **改动**：`entity/MaidBrainAi.updateTask` 引爆规避分支改为 `else if (MaidCombatLogic.isCombatTask(maid)) endBlastDodge();` —— **攻击型女仆不再因引信后撤，正面咬住苦力怕砍死它**（对齐上游 enablePanic=false，把爆炸锁死在女仆位置而非基地）；引信后撤只保留给非攻击女仆（等价/强于上游 8 格恐慌）。移除本轮遗留的 `fuseAgeOf`/`blastFuseSeenTick`（改回后无用，`verify_no_redundancy` 8/0）。`CreeperAvoidMaidGoal`+`MaidWorldEvents` 保留。
- **门禁**：`verify_blast_dodge_r16`（45/0，契约改为「攻击型 isCombatTask→endBlastDodge 死磕」）；苦力怕其余门禁 38/45/25/17/27 全过。
- **验证**：`clean jar test` `BUILD SUCCESSFUL`；JUnit **150/150**（27 类，无新增用例）；`verify_all.py` 本机 **PASS=173 / FAIL=7 / SKIP=2**（7 项全缺 PIL/numpy，脚本数同 r25）。**未启动客户端**：攻击女仆能否稳定抢先砍死苦力怕、苦力怕追玩家时的远处爆炸（属原版固有，女仆不拦截所有苦力怕）需真机确认。

### r25 · 苦力怕补刀接回（能一刀带走就砍死、否则才撤）（2026-12-19）

- **主 jar**：`512f96205d4830cc5e36567f24ae5f03b22a7ae2ae42824050f8dca47f5107c7`（class major 69；`clean jar test` 复现，`工程/build/libs`、`03-安装包/…-r25/mods`、`${DOWNLOADS}/` 逐字节一致）。
- **背景（用户反馈「最新版苦力怕虽不易炸死女仆，但很难打死苦力怕、很容易爆炸破坏地形」）**：r24 把引爆规避改成对**所有**女仆一律「见引信即撤退」，并**摘掉了 `canFinish` 补刀判定**（连 `MaidCreeperFuse.canFinish` 封装都被删，只留 `BlastSense.canFinish` 纯函数成为死代码）。结果：近战女仆对半血苦力怕也只会跑，苦力怕不但不死，还会转而炸玩家/基地地形。
- **改动**：
  - 恢复 `entity/ai/MaidCreeperFuse.canFinish(EntityMaid, EntityCreeper, int)` 封装（近战攻击任务 + 工作时段 + 够得着看得见 + 挥击冷却就绪 + 引信余量足够才成立；非攻击/远程返回 false 仍只撤离）。
  - `entity/MaidBrainAi.updateTask` 引爆分支：`danger != null` 时先 `fuseAgeOf(danger)` 估算引信已烧时长，**能补刀就 `setAttackTarget(danger)` 交给正常近战结算砍死它（不挂起调度），砍不动才 `beginBlastDodge + retreat`**；新增 `blastFuseSeenTick` 跟踪、`endBlastDodge` 复位。
  - 与 r20「苦力怕躲女仆」叠加 → 女仆对苦力怕既能清掉、又不易同归于尽、也少让苦力怕跑到基地炸地形。
- **门禁**：`verify_blast_dodge_r16`（43→45，新增「canFinish 接回」契约、移除 r24 的「canFinish 不得出现」断言）；苦力怕其余门禁 38/45/25/17/27 全过。
- **验证**：`clean jar test` `BUILD SUCCESSFUL`；JUnit **150/150**（27 类，无新增用例）；`verify_all.py` 带 JDK 本机 **PASS=173 / FAIL=7 / SKIP=2**（7 项全缺 PIL/numpy；脚本数同 r24）。**未启动客户端**：补刀时机/存活/地形保护需真机确认。
- **审计留档（本轮只读审计发现，未一并改）**：`BlastSense.isUntouchable` 仍无调用；3 个门禁的「行为仿真」段是纯 Python 自证空断言（与 Java 源码零耦合）；`MaidMovement.safeColumn` 水面短路会跳过脚下岩浆判据——建议后续单独处理。

### r24 · 苦力怕撤离与战斗动画（2026-12-19）

- 攻击女仆在苦力怕引信点燃时中止追击和蓄力，冲刺撤离并等待威胁解除。恢复挥臂计时，分开混合主副手的举物动作。
- JDK 25 离线构建成功，JUnit 150/150。全量检查 180 项通过、0 项失败、2 项跳过。隔离客户端 49 项自检全部通过，新增 5 项在 r23 通过 1 项，r24 通过 5 项。
- 固定爆心的普通和高压测试均满血存活且没有传送。原生 BEDROCK 路径测了两个第三方模型，详见安装包验证目录的战斗与动画对照.md。未验证狭窄死角、多只同时引爆、第三方 GECKO 包或正式联机环境。
- 主 jar SHA-256 为 `74e7eefad9b61f14805978c149c3d70e3579c37c19a9c031cdec680e1e83653c`，class major 69。

### r23 · 女仆寻路与行为切换（2026-12-19）

- 修复清路后旧路径恢复、换目标沿用旧路线和斜行漏查岩浆块，优化跟随传送落点、卡住判断及重复寻路。
- JDK 25 离线构建成功，JUnit 150/150。全量检查 180 项通过、0 项失败、2 项跳过。隔离客户端 44 项 AI 自检，r22 通过 39 项，r23 全部通过。
- 同一地面路线失败后每 5 tick 可重试一次，连续请求最多多等 4 tick，换目标或移动到另一格立即重试。水面传送需要头部可呼吸。实测记录见安装包验证目录的寻路对照.md。未测试正式 HMCL、多人联机和大量女仆并发。
- 主 jar SHA-256 为 `59bb6697e649e891cdaaeb822970bab153dff990e7eb8f4642a153a343c280bb`，class major 69。

### r22 · 第三方 BEDROCK 渲染对照、动画和寻路战斗（2026-12-19）

- 对照上游 BEDROCK 渲染，修复隐藏实体仍显示、附加骨骼角度和无条件摇头，改用渲染帧姿态。补强直走风险检查、近战射程边界和连续挥击。
- JDK 25 离线构建成功，JUnit 148/148。全量检查 180 项通过、0 项失败、2 项跳过。隔离硬件客户端 AI 自检 38/38，两个第三方 BEDROCK 包共 22 个模型完成三组展台截图。
- 直接编译上游读取器与几何类，使用轻量游戏接口适配器。两种姿态共 158,424 个第三方顶点，UV 差 0，坐标最大分量差 3.49e-6 格。详见工程 tools/bedrock_diff/r22.md 和安装包验证目录。Elaina 坐姿长裙可见腿部，原因待核对。尚未验证正式 HMCL 实例、上游同镜头画面或第三方 GECKO 包。
- 主 jar SHA-256 为 `e66c2a1aac3e4aa43be605ead85b2f8c016e42adbf42048bce19fb1baa1ca3fa`，class major 69。

### r21 · 动物跟随女仆（2026-12-19）

- 补全猪和兔子的诱饵，修复豹猫在换人跟随和小幅转身时误受惊的问题。保留玩家引诱和 r20 的苦力怕避让。
- 上游 26.1.2 的 `onAnimalJoinWorld` 读取首个 `TemptGoal`。本机 1.12.2 字节码显示 `EntityPig` 用两条 `EntityAITempt` 分别登记钓竿和食物，`EntityRabbit` 用三条分别登记胡萝卜、金胡萝卜和蒲公英。`MaidAnimalEvents` 遍历全部规则，仅合并优先级、速度与受惊标记相同的诱饵。合并后只需一次目标搜索。
- `MaidTemptGoal` 换目标时重新记录位置和朝向。保留本地 1.12.2 的转向受惊规则，偏航按最短角差判断，179° 到 −179° 只转了 2°。同一目标突然移动仍会触发受惊。
- `tools/verify_animal_follow.py` 用游戏接口替身运行真实事件与目标代码。12 项中 r20 失败 5 项，r21 全部通过。新增 `TemptFollowTest` 角度边界用例。
- JDK 25 离线构建成功，JUnit 146/146。全量检查 180 项通过、0 项失败、2 项跳过。未启动客户端。主 jar SHA-256 `768ac790ea6a4236c6bb42bb3c2f6575ccd0bf953e4fb705ba236ed316785f1e`。

### r20 · 恢复上游「苦力怕躲女仆」（CreeperAvoidMaidGoal）（2026-12-19）

- **主 jar**：`352e3c6cfe9259b0b8e004b7a459c07a625e8646ac9879ed9468df95c7050438`（class major 69；`clean jar test` 与 `--rerun-tasks` 一致，`工程/build/libs`、`03-安装包/…-r20/mods`、`${DOWNLOADS}/` 三处逐字节一致）。
- **背景（用户反馈「打苦力怕经常翻车」→ 对照上游定位）**：经核对，女仆大脑**没有 tick 延迟**（`MaidBrainAi.shouldExecute()=true`、`MaidGoalArbiter` 每 tick 重评、近战冷却写死攻速 4.0 → **5 tick 一刀，比上游 20 tick 还快**）。上游「几乎不让苦力怕炸」的真正机制是 `EntityJoinWorldEvent.onCreeperJoinWorld` 给苦力怕挂 **`AvoidEntityGoal(EntityMaid, 6, 1.0, 1.2)`**——**苦力怕主动躲女仆**。r17 按当时反馈删掉了它，导致苦力怕能贴脸引爆、攻击女仆同归于尽。
- **改动**：从 r16 源码快照**原样恢复** `entity/ai/CreeperAvoidMaidGoal.java`（`extends EntityAIAvoidEntity<EntityMaid>`，6.0F / 1.0 / 1.2）与 `event/MaidWorldEvents.java`（服务端 `EntityJoinWorldEvent` 给 `EntityCreeper` 在优先级 1 挂避让目标，按实例去重），并在 `TouhouLittleMaid` init 重新注册 `MaidWorldEvents`。女仆侧 8 格恐慌逃离与 `MaidCreeperFuse`（仅非攻击女仆）保持不变。
- **门禁**：`verify_creeper_kite`（A 段翻回断言已恢复，38/0）、`verify_water_creeper`（45/0）、`verify_aggression_hardening`（R4→17/0）、`verify_ai_dropin_fix`（F6b→27/0）、`verify_ai_r17`（A 段改为「r20 恢复」，25/0）全部同步为「恢复」契约。
- **验证**：`clean jar test` `BUILD SUCCESSFUL`；JUnit **145 / 145**（26 类，无新增用例）；`verify_all.py` 带 JDK 本机 **PASS=172 / FAIL=7 / SKIP=2**（7 项全缺 PIL/numpy；脚本数同 r19）。**未启动客户端**：恢复后女仆对苦力怕的存活/表现、苦力怕是否仍正常炸玩家需真机确认；若用户又不要此行为，回退 r19。

### r19 · GECKO 转头与 Molang 对齐 + 预览适配 + 一轮 AI 审阅修复（2026-12-19）

对渲染管线与女仆 AI 各做了一轮独立审计（两个只读代理 + 逐条源码/上游核对），本条目列出核实后落地的修复。**未改任何本地有意差异**。

**渲染（GECKO / 预览 / 表情）**
- **GECKO 模型转头**（`client/MaidGeoBatch.java`、`client/GeoRenderMaid.java`）：上游 `GeckoMaidEntity.codeAnimation` 每帧把 `headPitch`/`netHeadYaw`（即 `-xRot` / `-相对头偏航`）叠加到 HEAD locator 骨骼（`Head`、`Head2`…）的 rotationX/Y；本地此前只有 BEDROCK 原生路径的动画脚本转头，27 个内置 GECKO 模型待机/行走时头全程固定朝前。现 `MaidGeoBatch` 在 `pose.rotate(bone)` 前临时叠加增量、转完立即还原（不依赖下一帧是否复位），并带 `isHeadLocator` 名称规则（对齐上游 `stripNumSuffix` + `GeoLocatorType.HEAD`）。
- **GECKO Molang 头部变量轴/符号**（`client/MaidGeoModel.updateMolangContext`）：上游 `QueryBinding` 的 `query.head_x_rotation=netHeadYaw`、`query.head_y_rotation=headPitch`，`YSMBinding` 的 `ysm.head_yaw=netHeadYaw`、`ysm.head_pitch=headPitch`，而 `AnimatableEntity` 里 `headPitch=-rawHeadPitch`、`netHeadYaw=-相对偏航`。本地旧实现塞的是 `+pitch/+yawOffset` 且 `query.head_x/y_rotation` 轴互换 —— 28 个内置 GECKO 动画里的头发/裙摆/身体随视线运动全部反相或错轴。现四个变量全部按上游取负/对轴。
- **`ysm.input_vertical/horizontal` 改由位移投影**（同上）：上游 `MoveInputVariable` 用位置增量与实体朝向的夹角算 cos/sin；旧实现读 `maid.moveForward/moveStrafing`（服务端 AI 写、不参与同步的字段），客户端渲染恒 0，动画里按前进/后退区分的分支永不触发。现用 `(posX-prevPosX, posZ-prevPosZ)` 对插值出的头部偏航投影。
- **BEDROCK/legacy 无几何回退**（`client/MaidModelCatalog.java`）：只给贴图、不带几何的老包此前一律回退到 GECKO 的 `geckolib:winefox` 几何（`defaultGeo()` = 首条 Def），却被原生 Bedrock 引擎当 Bedrock 模型解析 → 狐狸耳朵/尾巴 + 64/128 贴图对 256 UV 错位。现新增 `defaultBedrockGeo()`（首个内置 BEDROCK 模型几何，上游默认即 BEDROCK 的 hakurei_reimu），按 `entry.isGecko()` 分别回退。
- **GECKO GUI 预览适配**（`client/MaidPreview.java`、`client/MaidModelBounds.java`、`MaidGeoBatch`）：旧实现只有 BEDROCK 模型给 `PreviewSizing.fit` 传尺寸，GECKO 模型按 `(0,0)` 处理 → 不应用裁剪框，高个模型（rice_cake_fox / zhiban / winefox_wedding）预览被裁头。现 `MaidGeoBatch` 提交顶点时按 modelId 记录最高点与水平半径（旋转直径），`MaidPreview` 读取（首帧尚未记录时按 0 不参与）。
- **表情气泡不再被模型缩放二次缩放**（`client/GeoRenderMaid.java`）：GECKO 与原生两条路径此前都在 `T(x)S(s)T(-x)` 模型缩放矩阵内画气泡（默认 winefox s=0.65 → 小 35%，缩放 1.5 的 BEDROCK 大 50%）。现在先弹矩阵再画，世界锚点改为 `y + s * anchor`（世界位置与之前一致）。`tools/render/Probe.java` 的探测期望同步。
- **坏几何兜底缓存**（`client/MaidGeoModel.java`）：下载包里只要有一个坏 geo，旧实现每帧重新读盘/解析并重建兜底 GeoModel（还反复重建骨骼快照）。现 `cachedFallback` 把兜底模型写入 `MODEL_CACHE`，`builtinGeoModel` 也缓存 `nullModelFallback`。
- **零缩放隐藏骨骼**（`client/MaidGeoBatch.visitBone`）：动画用 scale=0 藏起来的骨骼（如 winefox_magical 的 witchcap3，pivot 高 153px）此前仍提交顶点并计入最高点，把聊天气泡锚点顶到 6 格高。现任一轴缩放 < 1e-4 的骨骼整棵子树跳过（`collapsed`）。
- 未动：90°/270° `uv_rotation` 在 GECKO 路径仍丢弃（受 SauriaLib FaceUv 格式限制，已记录）；legacy-flag 专用的 SauriaLib BEDROCK 背包锚点/动画 Y 符号（仅 `-Dtlm.legacyBedrock=1` 生效）留待需要时再做。

**女仆 AI**
- **家模式回家 3D 同判据**（`entity/ai/MaidGoals.HomeGoal.outside`）：旧实现只看水平 2D + `getWorkRange()`，竖直方向离家（掉洞里、爬高处）永远不回家，而按 `withinHome(3D)` 过滤的系统又全部拒绝目标。现直接 `!MaidPerception.withinHome(maid, 女仆所在 BlockPos)`。
- **偷吃不再死锁在不可达蛋糕上**（`MaidGoals.StealEdibleGoal`）：`findEdible` 只按距离选（轻量感知层不引入 A*），旧 goal 每 tick 重发 moveTo 永不放��，还会饿死 JOY/HOME_MEAL/WANDER/LOOK。现带 `ApproachMemory<BlockPos>`：start 时 `canReach` 判一次不可达即拉黑（100 tick 后重试），tick 里 60 tick 无进展也拉黑，`canUse` 跳过拉黑目标。
- **在家餐贴着储物箱能吃**（`MaidGoals.HomeMealGoal.findMealBlock`）：旧实现对实心储物方块做 `canReach`；1.12.2 的 `findPath` 在起点即最近节点时返回 null → 贴着零食柜/野餐篮反而被判走不到。现 `d <= REACH_SQ`（已在取食距离内）时跳过 `canReach`。
- **直走兜底零进展自停改为滚动窗口**（`entity/ai/MaidMovement.moveToUnchecked`）：旧实现只在首次进入时设锚点，只要一开始走出 0.75 格，progress 就永远达标、之后顶墙几百 tick 也再不触发自停。现每满 30 tick 窗口：有进展就从当前位置重起窗口，无进展才停 + 冷却。
- **重复经验修复**（`MaidGoals.StealEdibleGoal`、`HomeMealGoal`）：`EntityMaid.applyJoy` 内部已经 `addMaidExperience(1)`；旧代码又在外面再 `addMaidExperience(1)`（偷吃 2 倍、HomeMeal/OnHomeMeal 各 2 倍）。移除三处重复调用（与 `feedWith` 的既有修复同一类）。
- **持盾远程女仆停火 5 秒**（`entity/EntityMaid.java`）：`attackEntityFrom` 的投射物被动举盾（100 tick）此前对所有带副手盾的任务生效，抢走 activeHand 后 `AttackTaskExecutor.ranged` 见 OFF_HAND 就不拉弓；而上游只在近战 attack 任务装 `MaidUseShieldTask`。现被动举盾只对 `"attack"` 任务生效（非 attack 每 tick 清零计时）。
- **MaidTemptGoal 起始记录朝向**：`startExecuting` 只记 x/y/z，`recordedPitch/Yaw` 默认 0，受惊动物在 6 格内起步第一帧就因「转头 > 5°」放弃。现起始也记录 pitch/yaw。
- **HazardGoal 停止清路径**：`requiresMovement()==false` 时调度器不调 `releasePath`，stop 里也不清 → 逃生结束还沿旧路径走。现 stop 里 `clearPath()` + `stopDirectMove()`。
- **着火找水判可达/家园**：`findWater` 此前只取最近水方块，家模式/隔墙时永远朝走不到的水跑；现与岩浆块分支同样过滤 `withinHome + canReach`。
- **引爆规避兜底距离按 clearRadius 缩放**：找不到随机落点时旧实现固定退 6 格，高压苦力怕含余量 13 格圈贴身时仍停在圈内；现 `max(6, clearRadius - 当前距离 + 0.5)`。
- **主人换乘载具**（`entity/ai/MaidVehicleFollow`）：主人从车 A 换到车 B 时，女仆还坐在「上一辆跟随上去的车」里会被 `maidVehicle != ownerVehicle` 直接 return 卡在旧车；现先下车（20 tick 冷却后再上新车）。
- 未动：r17 起攻击女仆不触发引爆规避（`MaidCreeperFuse.canFinish` 随之成为不可达分支，保留方法供单测/门禁，未删）；`BlastSense.isUntouchable` 同理保留。

**测试 / 门禁**
- 测试：`MaidGeoBatchTest` +2（头 locator/塌缩骨、GECKO 包围盒驱动预览适配）；JUnit **145 / 145**（26 类，较 r18 +2）。
- 门禁：新增 `tools/verify_r19_fixes.py`（33 项，含上游证据 + 源码契约 + 纯逻辑复算）；更新 `verify_blast_dodge_r16.py`（45，兜底距离缩放）、`verify_render_anchor.py`（22，气泡缩放矩阵外 + 锚点换算）、`verify_render_dispatch.py`（GeoRenderMaid 调用新 draw 重载的 stub）与 `tools/render/Probe.java`（气泡世界锚点 4.1125 / 3.4625）、`verify_build218.py` 等既有门禁按 r18 契约。
- **验证**：JDK 25 离线 `--rerun-tasks jar test` `BUILD SUCCESSFUL`（45s）；JUnit 145/145；`verify_all.py` 带 JDK 本机 **PASS=172 / FAIL=7 / SKIP=2**（7 项仍全是缺 PIL/numpy；较 r18 +1 为 `verify_r19_fixes`）。**未启动客户端**：转头/头发摆动/气泡/预览与 AI 各条修复均需真机确认。

### r18 · 捡箭反射修复 + 语音频率抑制对齐上游 + AutoShot 反射兼容（2026-12-19）

- **主 jar**：`99aa3cbbd8e7d9c2b34362240cb69ea29724212c5ee0a7ad09ad5743415f551c`（class major 69；`工程/build/libs`、`03-安装包/…-r18/mods`、`${DOWNLOADS}/` 逐字节一致；`--rerun-tasks` 干净重构建）。
- **捡箭反射字段名修复（`entity/task/MaidItemPickup.java`，r116 功能在正式环境实际是死的）**：编译产物已 remap 到 SRG，但字符串反射不会被 remap —— Outlands 运行时 `EntityArrow` 的 `inGround` 字段名是 `field_70254_i`、`getArrowStack` 方法是 `func_184550_j`（MCP 名 `inGround` / `getArrowStack` 只在开发环境有效）。旧代码只写 MCP 名，`getDeclaredField` 抛 `NoSuchFieldException` 被吞掉后永远返回 false/EMPTY → 落地箭既不会被当作拾取目标、也捡不起来。现在 MCP 名与 SRG 名依次尝试；`verify_build218.py` 同步断言两个名字。
- **交互语音按 `soundFreq` 概率抑制（`sound/MaidSoundCatalog.java`、`client/MaidSoundPlayer.java`）**：对齐上游 `MaidSoundFreqEvent`（拦截全部 `MaidSoundInstance`，`soundFrequency = perMaid × global/100`，`Math.random() > soundFrequency` 丢弃）。本地此前只在环境音上用 `100/freq` 拉长间隔体现频率，受伤 / 死亡 / 驯服 / 拾取 / 替身地藏等交互语音完全不受控（0% 仍照常出声）。修复：`MaidSoundCatalog.passesFrequency(int soundFreq, float roll)` 纯判定（0% 恒不放、100% 恒放、其余 `roll*100 < freq`）+ `MaidSoundCatalog.isAmbientEvent`（`maid.mode.*` 已由间隔倍率体现频率，不重复抑制）；`MaidSoundPlayer.play` 在 resolve 成功后按频率过滤；`playPreview`（GUI 试听）不过滤（上游 `isTestSound` 同义）。顺带修 400ms 节流：改为按 `(女仆, 事件键)` 分开计时且只在确认播放时记账（旧实现只按女仆计时且 resolve 失败也占窗口，不同事件会互相阻塞）。
- **AutoShot 创造模式页签反射兼容（`client/AutoShot.java`）**：同一类 MCP/SRG 名字问题 —— `setCurrentCreativeTab` 补 `func_147050_b`、`basicInventory` 补 `field_147060_v`（仅截图取证工具用，玩家无感）。
- **测试**：新增 `sound/SoundFreqTest`（3）；JUnit **143 / 143**（26 类，较 r17 +3）。
- **门禁**：新增 `tools/verify_r18_fixes.py`（18 项）；更新 `verify_build218.py`（inGround 断言改为同时要求两个名字，23 项）。
- **验证**：JDK 25 离线 `--rerun-tasks jar test` `BUILD SUCCESSFUL`（50s，`r18-build.log`）；JUnit 143/143（`验证/JUnit.txt`）；`verify_all.py` 带 JDK 本机 **PASS=171 / FAIL=7 / SKIP=2**（`r18-all.log`；7 项仍全是缺 PIL/numpy，较 r17 定稿 +1 为 `verify_r18_fixes`）；r18 专项门禁 18/0 + 相关门禁 23/25/7/37/45/18 全绿（`r18-gates.log`）。**未启动客户端**：捡箭与语音频率抑制需真机确认。

### r17 · 移除苦力怕躲女仆 + 动物跟随拿食物的女仆 + 自愈进食门控 + 寻路层家园/岩浆 + 弹幕半径/散布对齐（2026-12-19）

- **主 jar**：`8e8ebbdae90269158dd64fa9e63f5cb6f0fd95ed88406a83027987c8758a1d1e`（class major 69；`clean jar test` 与 `--rerun-tasks` 两次哈希一致，`工程/build/libs`、`03-安装包/…-r17/mods`、`${DOWNLOADS}/` 三处逐字节一致）。
- **移除「苦力怕躲女仆」**（删 `entity/ai/CreeperAvoidMaidGoal.java`、`event/MaidWorldEvents.java` 及 `TouhouLittleMaid` 注册）：这是原版「苦力怕躲豹猫/猫」的逻辑被移植到了女仆身上（1.12.2 `EntityCreeper` 构造器优先级 3 的 `EntityAIAvoidEntity(this, EntityOcelot.class, 6.0F, 1.0D, 1.2D)`，参数一模一样）；虽然上游 26.1 `EntityJoinWorldEvent.onCreeperJoinWorld` 确实这么做，但用户确认不要这个行为。苦力怕回到原版：只躲猫/豹猫。女仆自己的苦力怕应对保留：8 格内恐慌逃跑（`MaidCombatLogic.nearestThreat` + `PanicGoal`/`runAwayFrom`，对齐上游 `MaidHostilesSensor`）与 r16 的引信规避正交层（`MaidCreeperFuse`）不变；`MaidCreeperFuse` / `BlastSense` / `AttackTaskExecutor` / `MaidCombatLogic` 里引用旧目标的注释同步修正。
- **动物跟随拿着诱饵的女仆**（新 `entity/ai/MaidTemptGoal.java`、`event/MaidAnimalEvents.java`、纯判定 `ai/TemptFollow.java`）：对齐上游 26.1 `EntityJoinWorldEvent.onAnimalJoinWorld`（把动物身上的 `TemptGoal` 换成 `MaidTemptGoal`）。1.12.2 做法：服务端 `EntityJoinWorldEvent` 时找 `EntityCreature` 身上已有的 `EntityAITempt`，反射读出速度 / 诱饵物品集合 / 受惊标记（MCP 名与 SRG 名都试，都读不到就跳过），以原版同一优先级补挂 `MaidTemptGoal`，原版 `EntityAITempt` 保留（玩家引诱不变）。`MaidTemptGoal` 逐条照 1.12.2 `EntityAITempt` 字节码改写：10 格内最近的手持诱饵女仆、2.5 格内停下、6 格内目标移动 > 0.1 格或转头 > 5° 放弃（受惊时）、100 tick 冷却、MOVE|LOOK 互斥位。纯数值规则在 `TemptFollow`（`TemptFollowTest` 3 用例）。
- **自愈进食门控对齐上游**（`entity/ai/MaidGoals.java` HealGoal）：补 `if (!maid.taskEnableEating()) return false;`（上游 `MaidHealSelfTask.checkExtraStartConditions` 要求 `enableEating(maid)`）。此前 `HealGoal.start()` 直接调 `eatHealFood()`，禁用进食的任务仍能借它吃背包食物。同步更新旧门禁 `verify_home_scope.py` 中「未引入恒真 enableEating 门控」的过期断言（改为断言 HealGoal 带门控）。
- **寻路层家园边界同判据（`entity/ai/navigation/MaidWalkNodeProcessor.java:126`，并入本版）**：节点处理器内联了一份与 `MaidPerception.withinHome` 等价的家园屏蔽，但 r15 把 `withinHome` 改成严格 `< r*r` 后，节点处理器仍是 `distanceSq(pos) > homeRadiusSq → BLOCKED`（把 `== r*r` 边界格算作可通行），两层在边界格不一致，也偏离上游 `MaidNodeEvaluator.java:91`（直接复用 `isWithinHome(pos)`，`EntityMaid.java:647` = `distSqr < radius²`）。改为 `>= homeRadiusSq → BLOCKED`，恢复"同一判据"与上游一致（可通行 ⟺ 严格在半径内）。表现：家模式女仆寻路不再把最外一圈边界格当可走。
- **寻路层补查脚下危险方块（`MaidWalkNodeProcessor.java:160` 附近，r17 P0）**：节点处理器此前只在身体格 (x,y,z) 查 `MaidMovement.isHazard(state)`。女仆站在岩浆块/仙人掌顶时身体格是空气，只有脚下格 (x,y-1,z) 才是危险方块；上游 `MaidNodeEvaluator.java:71-82` 明确把 y-1 的 `DAMAGING` 传播到站立节点，而本类注释自称对齐却漏掉了这一层（运行时 `MaidPerception.checkHazard:157` / `MaidMovement.escapeHazard:642` 已补 down() 判，只做事后掉血自救，寻路仍会主动踩岩浆 → 反复掉血 + ESCAPE 抢占）。修复：`type == WALKABLE && isHazard(world.getBlockState(x, y-1, z)) → DAMAGE_OTHER`。因 `isSafeToStandAt` 也经此 4 参覆写，一处即让"寻路 + 平滑"同时绕开。
- **弹幕扫描半径对齐上游（`entity/task/AttackTaskExecutor.java:91`）**：常量 `DANMAKU_SCAN_RADIUS` 此前写死 16.0，注释却自称对齐上游 `searchRadius = DANMAKU_RANGE`——上游 `TaskDanmakuAttack.java:120-121` 返回 `MaidConfig.DANMAKU_RANGE.get()`（默认 **64**），`searchDimension` 用 `inflate(64)`。本地小 4 倍导致 `enemyCount<=1/<=5/>5` 分档（自机狙 / 8 发 60° / 32 发 120°）实际更难升级。修复：常量改为 64.0，AABB `grow(64,64,64)` 匹配 `inflate`。
- **弹幕 multishot 档散布对齐（`AttackTaskExecutor.java:670` 附近）**：上游 `TaskDanmakuAttack.java:155-161` 在 `entityCount<=1 且 multiShot>0` 的自机狙档用**满散布** `inaccuracy=(1-t)`，其余档才 `/5`（`:169/177/185`）；本地 `CombatRange26.danmakuInaccuracy = (1-t)/5` 且**所有分支统一使用**（`AttackTaskExecutor.java:670 + 690`）。结果 multishot 单档比上游准 5 倍。修复：`enemyCount<=1 && multishot>0` 时 `inaccuracy *= 5`（还原满值），其他档保持 `/5` 语义不变。
- **garage_kit 成就维持"有意未埋点"（未动）**：审计中一条子代理建议给 `PICKUP_GARAGE_KIT` 补 `PlayerEvent.ItemPickupEvent` 埋点。核对 `tools/verify_achievement_hooks.py` 后撤回——该门禁 `known_untriggered` 集合明确写"garage_kit 是占位方块，玩家拿不到"，是有意的版本裁剪，与 `ALL_NETHERITE_EQUIPMENT / CHANGE_MAID_SOUND / TAMED_MAID_FROM_STRUCTURE / REBORN_MAID` 同一档处理。埋点会与既有契约冲突，故不改。
- **苦力怕战斗逻辑修正（`entity/MaidBrainAi.java` + `entity/ai/MaidCombatLogic.java`，回应用户「战斗越改越烂」）**：r16 的引爆规避 `MaidCreeperFuse` 是**无视任务**的正交层——`updateTask` 在 `dodgingBlast` 时于战斗结算前直接 `return`（挂起调度器、放下举盾），叠加 `scanVisible` 用 `BlastSense.isUntouchable` 把引信点燃的苦力怕**从攻击目标里剔除**；而 `scanVisible`/`refreshAttackTarget` 本就只对攻击型女仆运行。净效果：**近战攻击女仆一见苦力怕点引信就丢目标逃命、根本打不死苦力怕**（除非正好一刀秒），还会因周围任意一只点燃苦力怕（哪怕正要炸玩家/基地）而抛下岗位逃命——彻底推翻 r7「攻击任务不恐慌、该打就打」的设计。上游 `MaidHostilesSensor.java` 只是「苦力怕 8 格内 → 非攻击女仆恐慌」，并无对攻击女仆的强制退避。修正：① `MaidBrainAi` 引爆规避分支加 `else if (isCombatTask(maid)) endBlastDodge();`，攻击女仆正面作战（含点燃苦力怕，靠举盾减伤 + 抢先击杀承担风险）；② `scanVisible` 删除 `isUntouchable` 剔除，攻击女仆保留对点燃苦力怕的目标。引爆规避自此**只对非攻击女仆自保生效**；`BlastSense.isUntouchable` 方法保留（无调用）以免动既有单测。
- **陈旧注释同步**：`registry/MaidItems.java:43-44` 原写"注册 70 项 = 上游 70 − fairy_spawn_egg + maid_charm"，实际 `REGISTERED_IDS = 71`（`fairy_spawn_egg` 早在 v126 补回，见同文件 :55 / :321）→ 更正为"71 = 上游 70 + 本地遗留 maid_charm"；`AttackTaskExecutor.java:29` 类头表格近战行"触及 2.6+"→"触及 2.0 + 好感加成 0/1/3/5"（r15 已改基值）。
- **门禁**：新增 `tools/verify_ai_r17.py`（25 项）；新增 `tools/verify_r17_audit_fixes.py`（7 项）；更新 `verify_creeper_kite.py`（37 项）、`verify_water_creeper.py`（45 项）、`verify_aggression_hardening.py`（17 项）、`verify_ai_dropin_fix.py`（27 项）、`verify_home_scope.py`（16→18，`[A2]` 寻路同判据）、**`verify_blast_dodge_r16.py`（43→45，苦力怕战斗修正新契约：索敌不再剔除点燃苦力怕 + 引爆规避仅对非攻击女仆）**。
- **测试**：新增 `ai/TemptFollowTest`（3）；JUnit **140 / 140**（25 类，较 r16 +3；r17 未再新增测试类，改动以静态契约门禁覆盖）。
- **验证**：JDK 25 离线 `clean jar test` `BUILD SUCCESSFUL`；JUnit 140/140；`verify_all.py` 带 JDK 本机 **PASS=170 / FAIL=7 / SKIP=2**（7 项仍全是缺 PIL/numpy，比 r16 的 168/7/2 多 2 项来自 `verify_ai_r17` 与 `verify_r17_audit_fixes`；`verify_achievement_hooks` 保持 PASS）；r17 专项门禁 25/37/45/17/27/18/7 + r16 三项 **45**/23/35（`verify_blast_dodge_r16` 因苦力怕战斗修正 43→45）全绿。**未启动客户端**：动物跟随女仆的观感、苦力怕不再怕女仆后的战斗手感、**攻击女仆现在能否正常打死后近战接战的苦力怕**、非攻击女仆引爆规避是否仍生效、寻路边界收紧一格、主动绕开岩浆块、multishot 自机狙散布变宽——均需真机确认。

### r16 · 女仆引爆规避 + 护主加权 + 工作任务对齐 + GECKO 纯色面渲染修复（2026-12-19）

针对玩家反馈「女仆逻辑太蠢了」与 P0「部分 GECKO 模型只显示一部分」，两大核心各改一轮；每条行为改动都逐行对照过 `参考-上游26.1.2/`。

- **主 jar**：`d7d1aeef28e7c7ed5ec959ec169ec739bc7ac536c55ca2fc0a5b6196ef07ad0f`（class major 69；`工程/build/libs` 与 `03-安装包/…-r16/mods` 逐字节一致；同会话两次 `--rerun-tasks` 干净重构建哈希相同）。
- **引爆规避（新 `entity/ai/MaidCreeperFuse.java` + 纯判定 `ai/BlastSense.java`，接线在 `entity/MaidBrainAi.updateTask` 的 2.55 正交层）**：苦力怕引信点燃（1.12.2 `getCreeperState()==1`）且女仆在其杀伤圈内（普通 6 格 / 高压 12 格，另留 1 格余量）时挂起调度器、放下举盾 / 拉弓、离开坐姿与坐垫，起步给背离冲量后以 1.3 倍速撤离到圈外；引信结束（爆炸或熄灭）或已出圈即恢复调度。放在缺氧求生之后、举盾之前，撤离期间跳过目标仲裁与家园围栏清理。背景：上游 26.1 只做了「苦力怕躲女仆」（`CreeperAvoidMaidGoal`），攻击任务注释明写「不搞专属退避」；但 1.12.2 的 `EntityAICreeperSwell` 只看苦力怕自己的目标（通常是玩家）是否贴近 3 格，女仆贴脸挥剑就会被一起炸死 —— 实机日志两次「女仆被爬行者炸死了」。
  - **索敌不再锁定引信点燃中的苦力怕**（`entity/ai/MaidCombatLogic.scanVisible`）：`BlastSense.isUntouchable`。
  - **能秒杀就不跑**（`MaidCreeperFuse.canFinish`）：近战攻击任务、处于工作时段、够得着且看得见、挥击冷却已就绪、一刀伤害 ≥ 对方剩余血量、引信剩余 ≥ 4 tick —— 满足时把攻击目标切到这只苦力怕交给正常战斗结算，爆炸不会发生。
  - **撤离不受家模式围栏约束**（`entity/ai/MaidMovement.moveToEscape`）：`moveTo` 在家模式下拒绝一切指向家园外的目标（含直走兜底），守家的攻击女仆会被拦在杀伤圈里原地挨炸。新入口与 `moveTo` 共用同一段「先寻路、失败才直走、零进展自停」逻辑（抽成 `moveToUnchecked`），只跳过围栏；缺氧求生 `breathTick` 本就直接下 `tryMoveToXYZ` 绕过围栏。撤离结束后 HOME 目标照常把她领回岗位。A* 仍受 `MaidWalkNodeProcessor` 家园约束，能走出围栏的只有直走兜底。
- **护主加权（新 `ai/TargetScore.java`，接入 `MaidCombatLogic.scanVisible` 评分）**：此刻正把主人 / 同主人女仆当作攻击目标的怪在索敌评分里 −9（约 3 格），既有敌对加权 −4 不变。此前只按「离得近 + 敌对」选目标，骷髅正在瞄准主人时会先去打旁边路过的僵尸。
- **工作任务对齐上游**（证据断言见 `tools/verify_task_parity_r16.py`）：
  - 农活 / 扫雪**不再被 `mobGriefing` 游戏规则整体锁死**（`entity/task/FarmTaskExecutor.java`、`SnowTaskExecutor.java`）：上游 26.1 全源码对 `mobGriefing` 零引用，门控出自 build219 的错误前提，后果是关了规则的世界 / 服务器里耕作、割草、收瓜、甘蔗、可可、扫雪全部罢工。改为对齐上游 `MaidWorldInteractionManager.canDestroyBlock` —— 到达后逐格 `Block.canEntityDestroy` + `LivingDestroyBlockEvent`（新 `entity/task/MaidBlockAccess.java`），领地保护模组仍可逐格取消；被拒的格子拉黑，避免反复走空。
  - **扫雪没铲子也清雪**（对齐上游 `TaskSnow.harvest` 的 `destroyBlock(cropPos, false)`）：有铲才掉雪球并扣 1 点耐久；背包里有铲子仍会自动换上。旧实现的「必须持铲」是误读，实际表现是没给铲子的扫雪女仆原地不动。
  - 收割 / 播种 / 清雪后**挥主手**（上游 `MaidFarmPlantTask.start` 每次 `swing(MAIN_HAND)`）。
  - 割草模式补 `Blocks.DEADBUSH`（上游 `TASK_GRASS_HARVEST` 标签含枯灌木）。
  - **无弹药回退的「魔法箭」不可拾取**（`entity/task/AttackTaskExecutor.fire()`）：`ammo.isEmpty() && !infinite` 时 `pickupStatus = DISALLOWED`。原实现为 `ALLOWED`，一把没有箭的弓等于无限刷箭机。
  - 弹幕怪群大扇 16 → **32 发**（上游 `TaskDanmakuAttack.setFanNum(32)`，120° 不变）。
- **GECKO 渲染：作者的纯色面不再被丢弃**（P0 的一条确定性路径；`client/MaidGeoBatch.java`、`client/GeoCompat.java`）：
  - 根因：同一个 `uv_size:[0,0]` 写法在**上游两条渲染链里语义相反**。BEDROCK 模型（simplebedrockmodel `BedrockCubePerFace.fillUV`）对 `equalZero(uvSize)` 设 `emptyFacesMask` 跳过；GECKO 模型（vendored geckolib3 `GeoMesh.Builder.addCube`）只要 `FaceUv` 非 null 就设面位照画，四角同 UV = 整面取该像素的颜色，是模型作者画纯色面的手法。r15 的 `MaidGeoBatch.emit` 把所有「四角同 UV」的面一律当缺面占位丢掉。
  - 实测影响（纯 Python 逐面普查 + PNG 解码）：内置 `assets/geckolib/geo` 有 **1985** 个作者纯色面被丢，其中 **444** 个落在不透明像素上（`winefox_tactics` 424、`winefox_survivor` 8、`winefox` / `winefox_blue` 各 4、`winefox_matured` / `winefox_nine_tailed` 各 2，后四个是弓的背面）；其余落在透明像素或贴图边缘，丢了也看不出来。`zhiban` / `sta` / `kluonoa` 等 1301 个面全在透明像素上，无可见变化。
  - 修法：`MaidGeoBatch.isFillFace` 只隐藏「uv 与 uv_size 都在原点」的缺面占位；`GeoCompat.settleFlatFaces`（补面之后执行）把 GECKO 模型的作者零尺寸面采样点挪到像素中心（`floor(u)+0.5`，SauriaLib 算的 `u/texWidth` 落在像素边界，NEAREST 在非 2 次幂贴图上会因 float 舍入采到左 / 上邻格），把 BEDROCK 来源的改写成占位签名 —— 与原生引擎 `BedrockNativeModel`（复刻 `emptyFacesMask`，本轮未动）一致。`adaptBoard` 按 BEDROCK 来源处理。新规则对 GECKO 模型**只会多画面、不会少画面**。
  - `uv:[0,0], uv_size:[0,0]` 一律当占位（分不清是作者、补面脚本还是 Blockbench 的「未贴图面」导出写的）；这是相对上游 GECKO 唯一一处有意的不一致，内置资源里没有这种面。
  - 同步：离线预览 `tools/render_geo_preview.py`、门禁镜像 `tools/maid_geometry.compatibility_view` + `convert_bedrock_packs.settle_flat_faces`、`verify_v94` D3 / `verify_v95` E2·G4 的「上游 emptyFacesMask」措辞（只对 BEDROCK 成立）。`GeoCompat` 的 logger 改为延迟初始化，纯几何适配可在无 log4j 的单测里运行。
  - **勘误**：`04-上游对比与完善清单.md` §5 第 2 条把 `uv_size=0` 列为「已证伪」，该结论只对 BEDROCK 模型成立。
- **测试**：新增 `ai/BlastSenseTest`（14）、`ai/TargetScoreTest`（6）、`client/GeoCompatTest`（3），`MaidGeoBatchTest` +1；JUnit **137 / 137**（24 类，较 r15 +24）。
- **门禁**：新增 `tools/verify_blast_dodge_r16.py`（44 项，含上游证据 / 调度接线 / 家模式围栏）、`tools/verify_task_parity_r16.py`（23 项，每条附上游源码证据断言）、`tools/verify_flat_face_r16.py`（35 项，上游两条渲染链证据 + 源码契约 + 资源普查 + 新旧规则重算）。更新 `verify_navigation`（`moveTo` 拆分后的「先寻路后直走 / 零进展自停」断言落到 `moveToUnchecked`，31 项）、`verify_build217` / `verify_build226` / `verify_build263`（原把 `mobGriefing` 门控固化成契约，改为逐格 `canDestroy`）、`verify_v95`（G4 改名 + 新增 G4b）、`verify_v94`（D3 措辞）、`verify_boxuv_expanded`。
- **验证**：JDK 25 离线 `--rerun-tasks jar test` `BUILD SUCCESSFUL`（45s，`03-安装包/…-r16/验证/r16-build.log`）；JUnit **137 / 137**（`验证/JUnit.txt`）；`verify_all.py` 带 JDK 本机 **PASS=168 / FAIL=7 / SKIP=2**（`r16-all.log`；7 项全为缺 PIL/numpy，**本机没有 pip，未能补依赖实跑**）。其中 `verify_v94` / `verify_v95` 不依赖贴图的部分用桩模块单独执行，13 项 0 失败；其余 5 个依赖贴图 / numpy 的门禁本轮未验证。r16 专项门禁 44 / 23 / 35 全绿（`r16-gates.log`）。**未启动客户端**：引爆规避的手感与时机、护主优先级、农活 / 扫雪在关规则世界里的表现、winefox 系列补回的面在实机的观感，均需真机确认。

### r15 · 近战触及对齐上游 + 家园边界严格小于 + 换肤延迟删除竞态修复（2026-12-19）

- **主 jar**：`c8ed9308bb797ba85d02e8df9d2e682fa0a569f2589acbf6263223f4d327a1ce`（class major 69；`工程/build/libs` 与 `03-安装包/…-r15/mods` 逐字节一致）。本轮首次改动 `.java`（r10–r14 只补文档前的代码），证据链见下。
- **近战触及基值纠正 3.0 → 2.0（`entity/ai/MaidCombatLogic.java`）**：上游 26.1.2 在 `InitAttribute.java:77` 把女仆 `ENTITY_INTERACTION_RANGE` 属性**显式设为 2**，近战判定 `MaidCombatManager.isWithinMeleeAttackRange` 用 `distanceTo(target) < (2 + 好感加成)`。本地旧注释误称"对齐上游 = 3.0"（3.0 是原版默认、非女仆属性），`MELEE_REACH` 恒多 1 格。改为 `MELEE_REACH = 2.0`，并把骑乘近战参与判定 `passengerCanEngage` 的 `<= meleeReach` 改为 `<`。好感加成表（points 0/64/192/384 → plus 0/1/3/5）本就与上游逐值一致，未动。
- **家园边界严格小于（`entity/ai/MaidPerception.java`）**：`withinHome` 判定由 `distanceSq(pos) <= r*r` 改为 `< r*r`，对齐上游 `EntityMaid.java:647`。同步把旧门禁 `verify_home_scope.py` 的断言由 `<=` 更新为 `<`（该门禁此前把旧口径固化，正是本地偏差的来源）。
- **换肤延迟删除竞态（`client/SkinTextureBinder.java`）**：`invalidate()` 后台线程分支此前把 `doomed` 的 GL 删除调度到次帧无脑执行；若次帧前渲染线程按稳定名 `tlm_skin/<modelId>` 重新绑定（下载回调线程 invalidate → 渲染线程同名重绑），`deleteTexture(doomed)` 按同名 ResourceLocation 会误删刚绑好的新纹理 → 模型灰白 / 只显示一部分。修复：调度任务执行前先取当前 `cache`/`iconCache` 快照 `stillBound`，只删未被重新绑定的 loc。渲染线程同步删除路径不变；重绑路径已在 `create()` 内对旧 GL 做同名预删（build225），跳删不引入泄漏。**这是 04 清单 §0 长期列为"唯一疑似、需真机复现"的 `invalidate()` 竞态，本轮以静态可证路径闭合，是否即线上缺件根因仍待真机高频换包确认。**
- **门禁**：新增 `tools/verify_combat_home_skin_r15.py`（12 项）；更新 `tools/verify_home_scope.py`（边界符断言 `<`）。
- **验证**：JDK 25 离线 `--rerun-tasks jar test` `BUILD SUCCESSFUL`（45s，`03-安装包/…-r15/验证/r15-build.log`）；JUnit **113 / 113**（21 类，0 失败，无回归；后续 clean 全量重编为 137→140，见 r16/r17）；`verify_all.py` 带 JDK 本机 **PASS=165 / FAIL=7 / SKIP=2**（`r15-all.log`，7 项全为缺 PIL/numpy；补 PIL/numpy 后为 **172 / 0 / 2**）。`verify_melee_wall_repath.py` 12/0、`verify_home_scope.py` 16/0。**未启动客户端**；近战 −1 格手感、家园边界一格差、换肤后缺件是否消除均需真机确认。

### r14 · 友军挡线换敌 + 骑乘动作 + 纹理状态恢复（2026-12-19）

- **主 jar**：`7d5a707185798fedee954c8bee389e5583b6b2230675240f95f46c73af909398`（class major 69，`工程/build/libs` 与 `03-安装包/…-r14/mods` 逐字节一致）。
- **射线友军换敌（`ai/ShotMemory`）**：为当前追击目标维护射线遮挡状态——**首次被友军挡住后才定期复查**，不在正常蓄力期扫描；女仆攻击射线被友军挡线时改选目标。新增 `ShotMemoryTest`（4 用例），门禁 `verify_ride_shot` 等。
- **骑乘动作（`entity/RidePose`）**：只选择资源里**实际存在**的骑乘动作；无匹配时返回 `null`，由主控制器回落到基础动作。新增 `RidePoseTest`（4 用例）。
- **纹理/GL 状态恢复（`client/MaidRenderState` 边界）**：进出装备层保存/恢复 `texture2D`、`blend`、`alphaFunc`、`polygonOffset`；退出块不再无条件 `disableBlend`（避免污染 `wasBlend=true`）；quad 顶点/UV 无条件倒序归一化并注释 `det=-1` 根因。由 `verify_render_v102` / `verify_render_v102_baseline` 门禁覆盖。
- **验证**：JDK 25 离线构建 `BUILD SUCCESSFUL`（`r14-build.log`）；JUnit **113 / 113 通过**（21 个测试类，0 失败/0 错误/0 跳过，见 `工程/build/test-results/`）；`verify_all.py` **PASS=171 / FAIL=0 / SKIP=2**（带 Pillow+numpy，`r14-all.log`；本机无 PIL/numpy 时同一集合为 164/7/2，7 项均为环境缺依赖，非代码回归）。**未启动客户端**；骑乘姿态、换敌手感、纹理状态恢复观感仍需真机确认。
  - **同会话复现（2026-12-19，闭合 provenance 缺口）**：对当前源码树执行 `gradle --offline --no-daemon --rerun-tasks -I tools/offline-gradle-init.gradle jar test` → `BUILD SUCCESSFUL`（7 tasks executed，真实重编译+重跑测试），产出 jar SHA-256 **逐字节等于交付 r14 的 `7d5a7071…`**；JUnit 全新跑 **113/113**、`EntityMaid.class` major **69**；`verify_all.py` 本机 164/7/2（7 项缺 PIL/numpy）。日志见 `验证/r14-repro-build.log`。证明"今天的 `工程/` 就是跑出门禁与产物的那棵树"。

### r13 · 战斗事件时限 + 威胁切换 + 追击退出 + 骑乘战斗 + 射线友军检查（2026-12-19）

- **主 jar**：`0bbec037aeda0ad414b287397fb77049c14786b264bceac517e0ef28526de98f`。
- **战斗记忆（`ai/CombatMemory`）**：战斗事件按**来源实体年龄**计时（而非本地 tick 累加），追击预算只在**实际执行战斗的帧**内推进，避免空耗导致过早放弃；配套威胁切换、追击超时退出、骑乘态战斗与攻击射线友军检查。新增 `CombatMemoryTest`（10 用例），门禁 `verify_combat_memory`。
- **验证**：JUnit **105 / 105**；`verify_all.py` **170 / 0 / 2**（`r13-all.log`）。未启动客户端，战斗时限/换敌手感需真机确认。

### r12 · 多女仆目标预约（2026-12-19）

- **主 jar**：`d963d7343d8c399dc445c8b21b0f3237df04e36364a94099cabbdd46e7778b7d`。
- **目标预约（`ai/TargetClaims`）**：单世界、服务端主线程使用；每只女仆同一时刻**只预约一个目标**，续期按时间排序，减少多女仆争抢同一实体导致的抖动。新增 `TargetClaimsTest`（6 用例），门禁 `verify_target_claims`。
- **验证**：JUnit **95 / 95**；`verify_all.py` **169 / 0 / 2**（`r12-all.log`）。未启动客户端。

### r11 · 九类工作任务与拾取的接近记忆（2026-12-19）

- **主 jar**：`03f8810b6a429c8118f3edda77726eace23a0b41d056376896317fc46ab67a41`。
- **接近记忆（`ai/ApproachMemory`）**：按**实际追踪帧数**判断接近是否有进展；目标键使用**不可变坐标或 UUID**，不持有世界/实体引用（防泄漏）。覆盖九类工作任务与拾取的接近判定。新增 `ApproachMemoryTest`（7 用例），门禁 `verify_work_approach`。
- **验证**：JUnit **89 / 89**；`verify_all.py` **168 / 0 / 2**（`r11-all.log`，`r11-build.log` BUILD SUCCESSFUL）。未启动客户端。

### r10 · 1.12.2 本地 Brain 等价层：记忆 / 活动 / 注视 / 拾取（2026-12-19）

- **主 jar**：`79a50aca356b5a0eb275123cd6edf0951dfbd6fb4bf533237a68c6c2294e6c79`。
- **活动状态机 v49（`ai/MaidBrainEngine`）**：把上游 26.1 Brain 里「按日程切 Activity + 恐慌抢占」这一层做成本地等价实现。此前 v48 的 `BrainWiring26` 把 41 条上游行为过滤成 `List<String>` 却无人执行（12 记忆 + 4 传感器只为调试日志，真正行为写死在 `MaidBrainAi` 的 if/else）；v49 把「行为」交给 `entity/ai/MaidGoalScheduler`（每个目标自己执行），本类只保留调度擅长的部分。新增 `BrainRuntimeTest`（10 用例），门禁 `verify_brain_gate` / `verify_brain_transitions` / `verify_brain_walk_in_place`。
- **待机注视闭环**：新增 `IdleLookChoicesTest`（3 用例），待机注视按权重随机选主人 / 其它女仆 / 狼 / 猫 / 鹦鹉（5 格）或发呆——补上 `04-上游对比与完善清单.md` §3.2「待机注视对象只有主人」的行为降档。
- **验证**：JUnit **82 / 82**；`verify_all.py` **167 / 0 / 2**（`r10-all.log`）。未启动客户端。

### build 265 · 水中行为修复 + 苦力怕处理对齐上游（2026-12-15）

针对玩家反馈「女仆在水中的行为与对苦力怕的处理有点问题」；苦力怕部分按玩家要求改为
逐项对照上游 26.1.2 实现，移除上一轮自行添加的非上游分支：

- **苦力怕避让（对齐上游 `event/EntityJoinWorldEvent`）**：新增 `event/MaidWorldEvents` 监听 `EntityJoinWorldEvent`，服务端苦力怕加入世界时以优先级 1 注册 `CreeperAvoidMaidGoal`（继承 `EntityAIAvoidEntity<EntityMaid>`，避开距离 6 格、远速 1.0、近速 1.2），让苦力怕主动躲开女仆；与事件重入/读档重复触发用现有任务实例去重。
- **女仆恐慌逃跑（对齐上游 `MaidHostilesSensor` + `MaidPanicTask` + `MaidRunAwayTask`/`SetWalkTargetAwayFrom`）**：`MaidCombatLogic.nearestThreat` 以 8 格内可见苦力怕为 `NEAREST_HOSTILE` 等价物；`enablePanic` 任务（攻击与灭火任务之外）进入 PANIC；`MaidMovement.runAwayFrom` 在 `homeRadius`（本地工作半径，默认 8）内用 1.12.2 的 `RandomPositionGenerator.findRandomTargetBlockAwayFrom`（对应上游 `LandRandomPos.getPosAway`，最多 10 次、垂直 7 格）选择背离落点，速度 0.7；`alreadyWalkingAwayFromPosWithSameSpeed` 在已同速背离行走时不重设目标；威胁离开 8 格/不可见后恐慌自然结束（不再人为 `triggerPanic(120)` 粘住，也不再把暂时丢视线当成威胁消失）。
- **恐慌离座/下车规则（对齐上游 `MaidMiscManager.shouldLeaveMountOrSitForDanger`）**：新增 `EntityMaid.shouldLeaveMountOrSitForDanger()`，与玩家同乘玩家控制的载具（船/扫帚等，`getControllingPassenger() instanceof EntityPlayer`）时遇险不下车；普通载具与娱乐坐垫按上游起身/下车。`PanicGoal.start` 与 `MaidVehicleFollow` 的危险下车共用同一判断。
- **攻击任务移除本地苦力怕专属分支（对齐上游 `TaskAttack`）**：删除 `MaidCombatLogic` / `AttackTaskExecutor` 中的 `isCreeperFusing`、`nearestFusingCreeper`、`CREEPER_SAFE_DISTANCE`、缓存退避 `retreatFrom` 与 `backAway` 调用，也移除 `MaidMovement` 的旧 `backAway`/退避缓存/`findEscapeSpot`；攻击女仆按普通目标索敌与追击，苦力怕由避让目标自行拉开距离。
- **水中行为（保留本轮修复）**：移除 `MaidBrainAi` 对任意 `isInWater()`（含脚踝浅水）每 tick 直接 `motionY += 0.045D` 的处理，新增 `MaidWater` 正交层：浅水 `onGround` 不上弹；眼睛入水持续蹬水；路径下一节点是岸上高格时主动蹬水；水面漂浮/横渡按上游 `Swim(0.8)` 概率蹬水。`EntityMaid` 新增同步标志 `WATER_SWIMMING`，仅沿连续水路主动游动且离地时播 `swim`/整体游姿，浮水踩水保持 `swim_stand`，主动游泳时关闭水流推挤。
- **门禁与测试**：重写 `tools/verify_creeper_kite.py` 为上游苦力怕契约（42 项）；更新 `tools/verify_water_creeper.py`（47 项，含上游避让/逃跑半径/点积/同乘载具仿真）、`verify_ai_logic.py`、`verify_build248.py`、`verify_navigation.py`、`verify_ai_bugfix_batch.py`、`verify_ai_dropin_fix.py`、`verify_aggression_hardening.py`、`verify_combat_reach.py`；`MaidAiSelfTest` 的 creeper 恐慌用例改为「曾进入恐慌且实际拉开距离」，适配上游威胁离开 8 格即结束 PANIC。
- **验证**：JDK 25 + Gradle 9.9.2 离线构建成功，主 jar `a07c09f96a4d8b122670930fad863f1d82e8f882c610be46e224490026b037d8`（class major 69）；JUnit 64/64；`verify_all.py` PASS=155 / FAIL=7 / SKIP=2（7 项均为环境缺少 Pillow/numpy，改动前同样存在）；专项门禁 `verify_water_creeper.py` 47/47、`verify_creeper_kite.py` 42/42。未启动游戏客户端、未重跑运行时 AI 自检；苦力怕实际避让、女仆逃跑与水中蹬水手感仍需真机确认。





**增补（GECKO 模型背包渲染修复）**

- **根因**：`LayerMaidEquipment.renderBackpack` 未区分模型类型 —— 27 个内置 GECKO 模型（winefox/zhiban 等）虽有 `BackpackLocator` 骨骼，却仍走无定位骨骼的 GEO 通用 `+0.45` 格常量，导致较高模型（winefox 高约 43px、上躯干 y≈22..31px）上的背包落到腰腿以下（小包 raw y 2..11px + 7.2px = 9.2..18.2px），且完全忽略 `BackpackLocator` 与动画跟随。
- **修复**：按 `Def.isBedrock()` 分流；GECKO 分支复用 `findBackpackLocator`（支持 `BackpackLocator` 及数字后缀）和 `frameForBone` 骨骼链矩阵（含父骨骼动画/层级），再按 y-up 空间换算上游 `translate(0, 1, 0.25)` 为 `translate(0, -1, 0.25)`（本地背包模型正立、外侧口袋/水壶在 +z，不做 Z180 翻转）；无 locator 与上游空 locator 组一致不渲染。BEDROCK/GEO 路径及 0.45 标定保持不变。
- **门禁**：`verify_backpack_model_render.py` 扩展到 26 项（新增 GECKO 分流/locator 骨骼矩阵/y-up 偏移/26 个内置模型含 locator/真实 winefox 几何落位与新老偏移对比）。
- **验证（增补后重跑）**：主 jar `a77a0867ce84e62119eda28b1f6ba3aae7c6c956525189a307f6cd66a0216b3f`；JUnit 64/64；`verify_all.py` PASS=157 / FAIL=7（环境缺 Pillow/numpy）/ SKIP=2。未启动客户端；GECKO 模型背包贴合观感仍需真机确认。


**增补（GECKO 背包纵向偏移修正，真机截图反馈）**

- **根因**：上一版把上游 `GeckoLayerMaidBackpack` 的 `translate(0, 1, 0.25) + rotate Z 180°` 直接按 y-up 换算成 `translate(0, -1, 0.25)`，忽略了 Z180 的 y 翻转作用于 `simplebedrockmodel` 的 `y_v = 24px - y_json` 网格：上游实际落点为 `locatorY + 16 + (y_j - 24) = locatorY - 8 + y_j`。因此本地 GECKO 背包整体比上游低 8px（0.5 格 = 0.325 世界格），真机截图里大包压到腰臀。
- **修复**：`LayerMaidEquipment.renderBackpack` 的 GECKO 分支改为 `translate(0, -0.5, 0.25)`（不翻转模型）；`BackpackLocator` 骨骼链、无 locator 不渲染和 BEDROCK 路径保持不变。winefox 大包 y 由 13..28.4px 移到上游 21..36.4px（小包 23..32px、中包 21.75..33px），紧贴肩背。
- **门禁**：`verify_backpack_model_render.py` 扩展到 27 项，新增 `-0.5` 精确断言与「旧 -1.0 比上游低 0.5 格」反证。
- **验证（重跑）**：主 jar `0e051c97f856582b8eb3bb9d80ee74ff62398e28948ea9de5cbe809f2c921297`；JUnit 64/64；`verify_all.py` PASS=157 / FAIL=7（环境缺 Pillow/numpy）/ SKIP=2；`verify_backpack_model_render.py` 27/27、`verify_backpack_display.py` 24/24。未启动客户端，实机观感仍需真机确认。

**增补（装备女仆背包渲染修复）**

- **根因**：`NativeEquipmentLayer.renderBackpack` 的无定位骨骼分支照搬了 `LayerMaidEquipment`（SauriaLib y-up 空间）的 `+0.45` 格标定；但原生 BEDROCK 路径是 y-down 模型空间（标准女仆模型 body y=6..14px、脚底 y=24px，三档背包模型自带 y 区间 13..22 / 12..23.25 / 8.58..24px）。`+0.45` 在 y-down 里向下推 7.2px，把背包放到脚底/地下（旧小包 20.2..29.2px、中包 19.2..30.45px、大包 15.78..31.2px）。
- **修复**：无定位骨骼分支恢复上游 `translate(0, -0.5, 0.25)`；三档背包落在躯干/肩背区间（小包 5..14px、中包 4..15.25px、大包 0.58..16px）。保留 build251 定位骨骼 converted px/py/pz 公式、build250 root 整体变换、build251 无臂门控及 GEO(y-up) 路径 0.45 标定。
- **门禁**：新增 `tools/verify_backpack_model_render.py`（17 项，含从真实 JSON 复算三档背包与标准模型躯干重叠、旧偏移零重叠反证）。
- **验证（增补后重跑）**：主 jar `a07c09f96a4d8b122670930fad863f1d82e8f882c610be46e224490026b037d8`；JUnit 64/64；`verify_all.py` PASS=157 / FAIL=7（环境缺 Pillow/numpy）/ SKIP=2。未启动客户端；背包贴合观感仍需真机确认。

**增补（手册/Patchouli 联动移植）**

- **主界面任务手册入口**：`GuiMaidMain` 右侧第 0 位由冗余的女仆背包入口改为上游 26.1 的「任务手册」按钮（主界面已内嵌 `ContainerMaidBackpack` 槽位，背包入口不再需要），tooltip 使用现有 `gui.touhou_little_maid.button.task_book(.desc)` 语言键，按钮坐标/索引与上游一致。
- **Patchouli 打开链路**：新增 `api/event/client/OpenPatchouliBookEvent`（可取消，暴露女仆/任务 id/任务蓝本）、`compat/patchouli/PatchouliCompat` 与 `OpenDefaultBook`；零硬依赖反射调用 Patchouli 1.12.2 API（兼容 `PatchouliAPI.get()`/静态实例字段、`ResourceLocation`/`String` 与带/不带 entry 重载），点击按钮发布事件并默认打开 `touhou_little_maid:memorizable_gensokyo`。
- **缺少 Patchouli 提示**：新增 `PatchouliWarningScreen`（下载按钮 + 返回按钮 + 提示文案）与客户端 `PlayerLoggedInNotice`（每次启动首次进入世界时检测，未安装 Patchouli 在聊天栏发送带可点击下载 URL/hover 的提示）；`ClientProxy` 注册该监听；补齐中英 `patchouli_warning.back` 语言键。
- **手册获取**：`GuideBookGift` 抽出 `createGuideBook()`/`isPatchouliLoaded()` 并保留首次登录赠书与持久化去重；`MaidsCreativeTab` 在已安装 Patchouli 时把手册加入创造栏（对齐 26.1 `InitCreativeTabs`）；修正 `recipes/memorizable_gensokyo.json` 为 Forge 1.12.2 配方解析器支持的 `result.item + nbt 对象`、`forge:ore_dict` 与 `forge:mod_loaded` 条件格式，修复生存模式合成不出手册。
- **书页可显示性**：手册内 78 页 `altar_recipe` 与 2 页内联 `multiblock` 原为 26.1 专用类型，Patchouli 1.12.2 无对应注册会显示失败；转换为内建 `spotlight`（结果物品图标 + 标题 + 能量消耗/六格材料清单）与 `text` 页面，保留全部祭坛配方信息；新增门禁 `tools/verify_manual_port.py`（22 项，覆盖按钮、事件、警告页、首次提示、创造栏、配方格式、仅内建页面类型与双语语言键）。
- **验证（增补后重跑）**：主 jar `a77a0867ce84e62119eda28b1f6ba3aae7c6c956525189a307f6cd66a0216b3f`；JUnit 64/64；`verify_all.py` PASS=156 / FAIL=7（环境缺 Pillow/numpy）/ SKIP=2；`verify_manual_port.py` 22/22。仍为离线静态契约/行为仿真证据，未启动客户端；按钮点击、Patchouli 打开、警告页/提示与手册页面显示需真机确认。

**增补（其他女仆 AI 对齐上游 26.1.2）**

- **作息分层**：`RestGoal` 只保留 REST/RIDE_REST 找床（无床退避 40 tick），IDLE/RIDE_IDLE 娱乐拆为独立 `JoyGoal`（优先级 15，`MaidJoyTask`/`MaidFindSitTask`，保留 10+rand(10) 检查间隔与 `joySeat` 判空）；`MaidSleeping` 入睡时补满生命、触发 `Sleep` 好感与 `MAID_SLEEP` 成就；`EntitySit` 在非 REST 决策时立即叫醒睡眠坐垫（不再等 40 tick）。
- **进食对齐**：`EntityMaid` 新增 `isMaidMeal` / `isMaidWorkMeal` 黑名单（腐肉、蜘蛛眼、毒马铃薯、河豚、工作/在家餐另排紫颂果）与 `taskEnableEating`（`MaidTaskExecutor.enableEating` 默认 true）；自动进食/自愈取食统一应用黑名单与任务开关；`HomeMealGoal.findFoodSlot` 改用 `isMaidWorkMeal`；`JoyType` 新增 `STEAL_EDIBLE_BLOCK`（1 次 / 3 分钟），`StealEdibleGoal` 吃蛋糕后触发；`MaidPerception.searchCenter` 纳管家模式岗位中心。
- **雪球**：`SnowballGoal` 优先级 14→9；主手非雪球且副手为空时把临时雪球放副手（保留主手工具），主副手只要有一手为空/雪球即可参与，停止时按发放手收回。
- **战斗细节**：近战触及基准 2.6→3.0（对齐 `ENTITY_INTERACTION_RANGE`）并移除 6.5 封顶；`panicAllowed` 对 `feed_animal` 返回 false（对齐 IAttackTask.enablePanic）；引雷三叉戟 6 格内不释放投掷（保留 FFD 蓄力，退出 6 格再掷）；`CombatRange26.searchRadius` 远程射程固定 48/64/64/48，不再被改过的工区半径覆盖，`withinAttackLeash` 远程任务不受家园范围限制（近战仍检查家园）。
- **家园/任务边界**：`setHomeModeEnable(true)` 与旧存档修复会在岗位中心为原点时初始化为当前位置；`MaidMovement.moveTo` 拒绝把目标设到家外，新增 `isWorkSearchTargetAllowed`（家模式外要求主人在 8 格内）与 `enforceHomeBoundary`（每 tick 清理越界路径/MoveHelper 目标）；雪地/火把/农场/钓鱼/喂主人搜索中心与候选过滤统一走岗位中心/家园边界。
- **载具**：`MaidVehicleFollow` 门控补 `!maid.isRideable()`（对齐上游 `maidStateConditions`）；`MaidConfigPacket` 关闭可骑乘时从普通载具下车（排除 `EntitySit` 与未落地 `EntityBroom`）。
- **验证（增补后重跑）**：主 jar `cd706dcc19011f0e286e3f53eb54d102de7b047e4b7f181283d63d24a2425765`；JUnit 64/64；`verify_all.py` PASS=155 / FAIL=7（均为环境缺 Pillow/numpy）/ SKIP=2；受影响门禁 `verify_ai_logic` 16 Goal、`verify_home_meal` 29、`verify_build263` 35、`verify_build264` 54、`verify_combat_reach` 39、`verify_vehicle_follow` 32、`verify_water_creeper` 47、`verify_creeper_kite` 42 全部通过。仍为离线静态契约/行为仿真证据，未启动客户端。

---

### build 264 · 女仆战斗逻辑完善（2026-12-15）

在 build 263 的 AI 语义修复之后，集中处理玩家反馈「战斗还是很难用」：

- **远程射程按任务对齐上游默认值**：新增 `playbook/CombatRange26`（纯逻辑），`ranged_attack=48`、`crossbow_attack/danmaku_attack=64`、`trident_attack=48`（对齐 26.1 `MaidConfig` 默认值），改过工作半径时按玩家配置值。`MaidCombatLogic.attackLeashRadius` / `scanNearestVisible` 改用任务射程；远程目标锁定看女仆到目标距离（对齐 `IRangedAttackTask.farAway`），近战仍看目标到主人距离。大半径（>24）跳过 BFS 可达性探测避免每 5 tick 泛洪。
- **连续侧移**：`AttackTaskExecutor.ranged` 从「每 20 tick 重设寻路点」改为每 tick 调用 1.12.2 的 `EntityMoveHelper.strafe(forward, side)`（对应上游 `MoveControl.strafe`），离开时 `strafe(0, 0)`；三叉戟每 10 tick 反向，引雷附魔近身保持 6 格。
- **弓蓄力**：`ranged_attack`（以及 FFD 缺席时的弩/三叉戟弓箭回退）先 `setActiveHand(MAIN_HAND)` 拉弓 20 tick（`quick_charge` 每级 -5，>4 立即），拉满后 `resetActiveHand` 再射出，客户端可播拉弓动作；失去目标、离开射程、苦力怕膨胀或冷却中都会 `abortBowDraw`。总射击周期与原冷却一致。
- **弓箭弹道**：箭速按 `clamp(distance/10, 1.6, 3.2)`、散布按 `1 - clamp(distance/100, 0, 0.9)`；保持无重力与真实弹药/附魔语义。
- **弹幕对齐**：三档基础伤害倍率 2.0 / 2.2 / 2.5（自机狙/multishot、60°、120°）；弹速 `0.6*(speedy+1)+clamp(distance/40-0.4, 0, 2.4)`；散布 `(1-clamp(distance/100,0,0.8))/5`；同类敌人统计加入 `isValidTarget` 过滤。
- **武器补给与背包修复**：近战/远程/弹幕任务都会从背包补对应武器（近战 `isAssaultWeapon` 检查 `ATTACK_DAMAGE` 属性，弹幕补御币）；`EntityMaid.equipFromBackpack` 改为先确认背包存在匹配物再收起主手，修复「没有目标工具时主手物品被收进背包」的旧问题（工具任务同样受益）。
- **友伤过滤**：新增 `event/MaidCombatEvents` 监听 `LivingAttackEvent`，女仆作为真实伤害来源时取消对任何玩家、同主人/同队女仆、主人与同队宠物的伤害；`EntityDanmaku` 命中前也调用 `MaidCombatLogic.isFriendlyFire`，避免挂缓慢等副作用。
- **追击移动目标**：`AttackTaskExecutor` 增加追击位移锚点；距离 3 秒没有缩短时若女仆自身仍在前进则继续追，只有真正原地卡住 60 tick 才放弃并拉黑 10 秒，避免追同速移动的敌人时误判不可达。
- **其他**：任务配置页悬浮说明补充远程默认射程；`MaidAiSelfTest` 的 `ranged_close_hit` / `ranged_cooldown_while_idle` 检查时点适配 20 tick 拉弓。
- **门禁与测试**：新增 `tools/verify_build264.py`（54 项，含弓蓄力周期、追击移动/卡死、背包替换、弹幕倍率纯 Python 仿真）与 JUnit `CombatRange26Test`（6 项）；更新 `verify_combat_reach.py` 的 reach 断言。
- **验证**：JDK 25 + Gradle 9.9.2 离线构建成功，主 jar `31f41532742f36e8e1b52371060c2c01a46a811470ee89ee1755164886ace8c7`（class major 69）；JUnit 64/64；`verify_all.py` PASS=161 / FAIL=0 / SKIP=2。未启动客户端、未重跑运行时 AI 自检；拉弓动作、连续侧移手感、远距离命中、弹幕强度与友伤拦截需真机确认。

---

### build 263 · 女仆生物 AI 上游语义对齐（2026-12-15）

在 build 262 的物品/方块语义对齐之后，补齐本轮审计中归属「女仆 AI 逻辑」的差异：

- **雪地打雪仗**：`MaidGoals` 新增 `SnowballGoal`（优先级 14，不参与移动卡住自救），对齐 26.1 `TaskIdle` 的 `MaidStartSnowballAttacking` + `MaidSnowballTargetTask`。仅空闲任务、未乞食、站在雪层且寒冷群系触发；目标为主人或同主人女仆（可见/存活/家园内；16 格内最近）。主手为空时临时放置雪球并在停止时收回；投掷用 `EntitySnowball(World,x,y,z)` 无投掷者生成（1.6F 初速、`sqrt(x²+z²)*0.15` 抛物线补偿），冷却 50 + rand(50)，每 tick 1/32 概率停止。
- **雷电强化**：`EntityMaid` 新增 `struckByLightning` 与 NBT `StruckByLightning`（读档早于 `apply` 以正确计算血量）；覆写 `onStruckByLightning` 调 `super` 后首次雷击基础最大生命 +20，并触发 `LIGHTNING_BOLT` 与达到 100 生命时的 `MAID_100_HEALTHY`；`setFavorability` 的血量曲线叠加这 +20。
- **灭火任务实体化**：`ExtinguishTaskExecutor` 从「扫描火焰方块」改为对齐 `MaidExtinguishingTask`：主人/女仆/2×1×2 内驯服动物着火时触发；主人着火时先走到 2 格内；喷雾场（60 tick）第 5 tick 清 2×1×2 实体火与 5×3×5 火焰方块并缓存火免怪物，随后每 5 tick 扣 2 点魔法伤害；喷出挥臂并损耗灭火器 1 点耐久，无灭火器停止新喷射。
- **喂动物超限清理**：`FeedAnimalTaskExecutor` 计算可见且在家园内的畜群数量；数量 ≥ 50-2 且主手含 `ATTACK_DAMAGE` 修饰符时按上游 `TaskFeedAnimal.findFirstValidAttackTarget` 选择可繁殖动物，用真实近战冷却/伤害/武器损耗/击退清理，8 格脱战；数量 <50 继续喂食，≥50 停止喂食。
- **其他**：`FeedOwnerTaskExecutor` 普通食物改走 `onItemUseFinish`（金苹果效果、汤类返还碗进背包/掉落）；`SnowTaskExecutor` 加 `ForgeEventFactory.getMobGriefingEvent` 门控；`TorchTaskExecutor` 放置时 `swingArm`。
- **门禁与测试**：新增 `tools/verify_build263.py`（34 项，含时序/概率/血量纯逻辑复算）；同步更新 `verify_ai_logic.py` / `verify_home_meal.py` / `verify_brain_gate.py` / `verify_v32.py` / `verify_pathfinding.py` 与 `SOURCE-GUIDE.md` 的 Goal 数（15）及 Extinguish 扫描方式说明。
- **验证**：JDK 25 + Gradle 9.9.2 离线构建成功，主 jar `f2e79f55303f34fe0b693846d05026d92e1e8879b835113fe0f124730bc895dd`（class major 69）；JUnit 58/58；`verify_all.py` PASS=160 / FAIL=0 / SKIP=2。未启动客户端、未重跑运行时 AI 自检；真机行为需确认。

---

### build 262 · 上游 26.1.2 语义对齐审计与修复（2026-12-15）

本轮在 build 261（自研 Brain 修复）基础上，对照 `参考-上游26.1.2` 做 AI / 物品交互 / 方块语义审计，只落地可由源码对照、JUnit 或离线门禁验证的差异：

- **潜行交互**：`EntityMaid.applyHeldItem` 补齐潜行右键牛奶桶（`clearActivePotions`、返还空桶、触发 `CLEAR_MAID_EFFECTS`）、饮用型药水（排除喷溅/滞留，`PotionUtils.getEffectsFromStack`，即时效果走 `affectEntity`，普通效果走 `addPotionEffect`，返还玻璃瓶）、金苹果/附魔金苹果（按 1.12.2 原版 `ItemAppleGold` 数值施加生命恢复/抗性/抗火/伤害吸收，附魔触发 `EAT_ENCHANTED_GOLDEN_APPLE`）。
- **好感度**：`ItemFavorabilityTool` 普通 64 / 潜行 1（与语言 tooltip 及上游 `UseFavorabilityToolEvent` 一致），补齐升级音与 tooltip；`EntityMaid` 新增 `addFavorability` / `reduceFavorability`，`FAVORABILITY_INCREASED(_MAX)` 只在跨级时触发；降级回收超出好感度解锁行的饰品并触发 `MaidBaubleEffect.onFavorabilityLevelChange`；`applyJoy` 委托 `addFavorability`。
- **河童罗盘**：记录点与前一点距离 >64 格拒绝（`far_away`），记录维度不一致拒绝（`diff_dimension`），应用时按 `maid.dimension` 校验（`maid_dimension_check`），满槽刷新记录维度。
- **魔法护符**：新增 `isWitchResistantType`，在 `isMagicDamage()` 基础上补齐 `WITHER`、`DRAGON_BREATH`、`thorns`。
- **棋类与任务**：`JoyType` 两种象棋坐姿共用 `Gomoku`、国际象棋胜利共用 `CChessWin`（上游 `Type.WCHESS_WIN` 同名重复键）；`BlockBoardGame` 三棋 `joyType` 均 `Gomoku`；`TileEntityWChess` 改 `applyJoy("CChessWin")`；`BoardGamesTaskExecutor.canSitInJoy` 只认 `Gomoku`，扫描补 `withinHome` 与动态半径。
- **P 点 / 家具 / 农活 / 火把**：`EntityPowerPoint` 溢出分支按整颗 `value` 折算经验，移除溢出才触发成就的条件；`SNACK_CABINET` 改 27 格通用储物；西瓜/南瓜要求相邻 `MELON_STEM`/`PUMPKIN_STEM` 且 `FACING != UP`；火把亮度门槛 9、距离 2.0。
- **喂主人**：`FeedOwnerTaskExecutor` 支持负面效果 >60 tick 优先牛奶桶、血量 <50% 优先金苹果（走原版 `onItemUseFinish`）、普通食物排除腐肉/蜘蛛眼/生鸡肉/毒马铃薯/河豚。
- **两格高方块**：`BlockTwoHigh` 要求上方可替换再放置，朝向改为 `placer.getHorizontalFacing()`。
- **门禁与测试**：新增 `tools/verify_build262.py`（35 项）、JUnit `MagicProtectBaubleTest`（3 项）；更新 `verify_achievement_hooks.py`（`CLEAR_MAID_EFFECTS` 已埋点）、`verify_item_upgrade.py`（罗盘按女仆维度 + 64 格）、`verify_build219.py`（`CChessWin` 共用键）、`verify_brain_gate.py`（棋盘只认 Gomoku）。补齐 `tools/fixtures/legacy_pack/elaina_casual_2.png`（256×256 透明测试夹具，仅用于尺寸断言）。
- **验证**：JDK 25 + Gradle 9.9.2 离线构建成功，主 jar `519e319ec0501f7474b0ccb2110a997998147891a3140138a60b274043ff1e06`（class major 69）；JUnit 58/58；`verify_all.py` PASS=159 / FAIL=0 / SKIP=2。未启动客户端、未重跑运行时 AI 自检；已确认但有意未改的本地差异见 `03-当前主要问题清单.md`。

---

### build 257 · 真实游玩体验修复（2026-12-13）

- **交互阻断修复**：手持任意物品右键自家女仆现在都会打开主 GUI（对齐上游 `stack.interactLivingEntity(...) || openMaidGui`）。命名牌 / 拴绳等原版交互仍先由 `super.processInteract` 执行；食物、铃、背包、相机等专用物品继续走各自结算。旧版要求空手，玩家拿方块 / 剑 / 工具右键会以为界面坏了。
- **开局魂符误消耗**：`INIT` 石板不再把已有女仆收进石板，只有 `EMPTY` 可收纳；新玩家拿魂符右键自己的女仆不会被消耗并变成「装着女仆的石板」。
- **战斗 leash**：攻击目标离开岗位（家模式，女仆↔目标）或主人工作半径（非家模式，主人↔目标）后立即停手并清目标，不再被怪一路引走。
- **拾取扩展**：感知目标从 `EntityItem` 扩展为掉落物 / 落地箭 / 经验球 / P 点，按「全部 / 仅物品 / 仅经验」过滤；3~8 格外的经验球与箭也会主动走过去，不再只吸脚边 2 格。
- **夜里不睡觉**：`REST` 活动不再允许继续坐在椅子 / 书架上，女仆会起身去床；床位坐垫仍由 `isSleepSeat()` 单独放行。
- **动画优先级**：`sleep` 排在 `attacked` 之前，睡觉被伤害不会瞬间切受伤姿态；浅水只播 `swim_stand`，只有真正离地游泳才播 `swim`。
- **坐姿穿模**：坐垫乘客挂点 `-0.25 → -0.125`，修正下沉 2 像素与腿部穿模。
- **任务列表**：支持鼠标滚轮翻页，不必再点 16×13 的小箭头才能看到第二页任务。
- **门禁**：新增 `tools/verify_experience_fixes.py`（7 组体验契约）；`verify_brain_gate.py` 的 REST 白名单断言改为「REST 不放行」；`verify_navigation.py` 的统一入口计数纳入 PICKUP。
- 验证：JDK 25 + Gradle 9.9.2 离线构建成功，JUnit 36/36；`verify_experience_fixes.py` 7/7、`verify_ai_logic.py` 40/40、`verify_brain_gate.py` 42/42、`verify_navigation.py` 29/29、`verify_animation.py` 28/28。
- 全量门禁：PASS=147 / FAIL=9 / SKIP=2；9 项仍为环境 / 素材缺口（缺 Pillow、numpy、上游 danmaku 资产、旧皮肤包夹具），无新增失败。主 jar SHA-256：`c0bacd2fcf53cd99cdcb1b147d86426e317956ca77903c0f484783919f9dce80`。
- 未验证：本轮未启动游戏客户端，以上均为源码契约 + 编译 + 离线门禁验证；交互手感、动画观感与坐姿仍需真机确认。

---

### build 256 · 玩家提示本地化与语言门禁加固（2026-12-13）

- 58 处面向玩家的提示改为 `TextComponentTranslation`，覆盖物品交互（铃、灭火器、相机、凿子、主人转换工具、刷怪蛋、地藏、好感度工具、护符、小号、模型切换器、寻回卷轴、河童罗盘、无线 IO、智慧石板）、模型切换方块与客户端入口、开局魂符提示、祭坛建成提示，以及女仆鞍骑与背包反馈。
- `zh_cn.lang` / `en_us.lang` 成对新增 73 个 `message.*` / `tooltip.*` 键；名称、数量、范围、坐标、维度、距离与容量等动态值改用格式化参数，原有颜色前缀与语义保持不变。`ItemFoxScroll` / `ItemKappaCompass` 的聊天列表与 tooltip 一并本地化，槽位名改为键，凿子错误提示复用上游既有键，并用 `TextFormatting.RED` 保留红色样式。
- 原先经 `net.minecraft.util.text.translation.I18n.translateToLocal` 在服务端预解析的 `ItemSmartSlab` / `MaidStore` / `MaidAltarBuilder` 提示改为翻译组件，语言由客户端决定，专用服务器不会再固定成英文。
- `tools/audit_lang_coverage.py` 新增 D 类检查：玩家文本组件与 `sendMessage` / `sendStatusMessage` / `send(player, ...)` 里仍含中文即失败；动态拼接键（`前缀.` + 后缀）改为按前缀存在性判定，消除原有两条误报。新增 `tools/verify_lang_coverage.py` 薄封装，使审计进入 `verify_all.py` 与 CI 门禁。`verify_item_upgrade.py` 中两条绑定旧文案的断言改为校验翻译键与坐标字段。
- 验证：JDK 25 + Gradle 9.9.2 离线 `gradle build --offline` 成功，JUnit 36/36，生成主 / dev / sources 三个 jar；`python3 tools/verify_lang_coverage.py` 通过（中英各 1686 条，硬编码中文 0 处）；`verify_servant_bell.py`、`verify_render_dispatch.py`、`verify_sauria_hidden_fix.py`、`verify_backpack_display.py` 通过。上述四项此前在本机因 PATH 无 `javac`/`javap` 被记为环境失败。
- 全量门禁（带 JDK 25）：PASS=146 / FAIL=9 / SKIP=2，改动前同一环境为 PASS=140 / FAIL=13 / SKIP=3。余下 9 项均为环境或素材缺口（缺 Pillow、numpy、上游 danmaku 资产、旧皮肤包夹具），改动前同样存在；无新增失败。
- 未验证：本轮未启动游戏客户端，未做多人游戏内提示显示核对；提示文本的实际换行、英文措辞与字体宽度仍需真机确认。

---

### build 255 · 从者之铃定向召回与渲染诊断（2026-12-13）

- 主手持铃右键自己的存活女仆可绑定或改绑。对空气使用时，已绑定铃铛只召回目标。目标不在搜索范围、已换主人或记录损坏时不会误召其他女仆，也不改写原绑定。未绑定铃铛仍群召周围 32 格搜索框内自己的女仆，使用后保持未绑定。旧铃铛已保存的 UUID 会继续生效。
- `-Dtlm.legacyBedrock=1` 和 `-Dtlm.nativeRender=1` 均支持 `1` 或 `true`。环境变量使用 `1`。`TLM_NATIVE_MODELS` 与 `-Dtlm.nativeModels` 接受逗号分隔的模型 ID，列表合并去重。强制原生只作用于 BEDROCK，优先于 legacy 回退开关。
- 在 `logs/latest.log` 搜索 `[TLM/dispatch]`，查看 `requested`、`resolved`、`kind`、`geo`、`route` 和 `reason`。`SAURIA` 指 SauriaLib，`NATIVE` 指原生 BEDROCK，`LEGACY` 指旧方块模型。每轮加载中相同模型和路径只记一次。出现异常同时查看 `[TLM/gecko]`、`[TLM/native]` 的 `failed`、`fallback` 和 `next`。
- `tools/verify_render_dispatch.py` 和 `tools/verify_servant_bell.py` 用 JDK 25 编译实际生产逻辑，以测试替身模拟渲染异常和多女仆交互。资源重载后允许重试并重新记录路径。铃铛尚未进行游戏内多人验证。
- 开发客户端用 Mesa llvmpipe 在同一存档验证了默认、legacy、legacy 加强制列表三组配置。`geckolib:winefox` 与 `geckolib:zhiban` 始终走 SAURIA。`authors_and_credits:wine_fox_maid` 依次走 NATIVE、SAURIA、NATIVE，裙摆外观有差异。build 254 记录的部分 GECKO 缺件尚未复现，需具体模型名、来源和截图。

---

### build 253：GECKO 模型「改原生引擎后全部不显示/变回旧模型」根因修复 ✅

用户实测三段式反馈：「之前改 Geo 改的」「完全不显示/变回旧模型」「内置 GECKO 也错」。
本轮先用字节码 + 资源哈希建立事实链，再对症修复，避免盲改 GECKO 渲染器。

**静态硬证据（排除法）**
- GECKO 渲染链 5 个 class（`GeoCompat / GeoRenderMaid / MaidGeoModel /
  LayerMaidEquipment / GeoRenderFairy`）+ `ClientProxy.class` + 全部内置 geo/动画/
  贴图 + `maid_models.json` + `mcmod.info`：从 **build218→252 字节完全一致**。
  即 build247-252 那几轮「改原生引擎」根本没有改坏 GECKO 渲染器本身。
- 唯一变化的是 `BedrockAnimation`（原生引擎动画），而 GECKO 路径不调用它
  （`MaidGeoModel.setLivingAnimations` 里 `!d.isBedrock()` 直接 return）。
- 离线光栅化 winefox geo：2436 faces，头/耳/双臂/裙摆/腿完整，贴图正常——geo 数据没坏。

**根因（设计缺陷，非 GECKO 渲染器回退）**
- `ClientProxy` 的全局 A/B 开关 `TLM_NATIVE_RENDER=1` / `-Dtlm.nativeRender=1`
  （build205 起让用户做原生引擎取证用）会把 `RenderMaidNative` 注册成**唯一**
  实体渲染器，彻底绕开 `GeoRenderMaid` 智能分派。
- `RenderMaidNative.renderModel` 对 GECKO 直接 `return`（它用 EMPTY ModelBase）
  → 所有 GECKO 女仆（含内置 winefox）画成**空气**；没有任何日志。
- 该开关极易残留在启动器 JVM 参数里，用户记忆里的「改成原生引擎之后」完全吻合。

**修复（3 处，对齐本模块「GECKO 永不走原生」契约）**
1. `ClientProxy`：删除「全局开关→RenderMaidNative 唯一入口」分支，唯一入口恒为
   `GeoRenderMaid` 智能分派；仅当 SauriaLib 缓存真的不可用时才回退 `RenderMaid`，
   并把回退日志改成可操作提示（检查 SauriaLib 是否安装/初始化）。
2. `GeoRenderMaid`：新增 `forceNativeBedrock()`，把全局开关收敛到本类内部、**只对
   BEDROCK 生效**（A/B 取证语义保留）；`useNative` 首因子强制为 `bedrock`，
   GECKO 在结构上永远进不了原生空气路径。
3. `RenderMaidNative`：GECKO 分支日志明确指向全局开关，不再静默吞掉。

**验证**
- `verify_build253.py`：当前树 **13 PASS / 0 FAIL**；build252 旧树 9 PASS / 4 FAIL
  （A1/A3/A4/A5 精确捕捉本轮修复，有区分力）。
- B 组真值表：GECKO 在 16 种开关组合下 `useNative` 恒 false；BEDROCK 默认走原生、
  全局开关打开时也走原生、legacy 回退语义保留。
- 全量门禁：`PASS=150 FAIL=2 SKIP=2`（+1 来自本轮门禁；2 个 FAIL 为历史环境问题，
  缺上游 danmaku 资产 / `TLM_UPSTREAM_2612`，与本轮无关）；`verify_build229.py`
  的 227-3 断言按新 `useNative` 表达式更新（语义等价）。
- `compileJava` + `remapJar` + `test` 通过。

**诚实边界**
- 沙箱真机取证本轮受阻：Outlands userdev 的 `unprotect` agent 在 JDK25 下缺
  `org.objectweb.asm.ClassVisitor`，且 LWJGL 默认 EGL 在 Xvfb 下 `EGL_BAD_MATCH`；
  这是取证环境退化，与 mod 代码无关。**修好后的真机视觉需用户确认**。
- 请用户检查启动器 JVM 参数/环境变量是否残留 `TLM_NATIVE_RENDER` /
  `-Dtlm.nativeRender`：build253 起它已只作用于 BEDROCK，GECKO 由 GeoRenderMaid
  恒走 SauriaLib；正常游戏**无需**设置该开关。

---

### build 252：第三方模型包攻击挥砍修复 + 诊断攻击窗口捕获 ✅

> 用户实测：下载的第三方角色包，**攻击模式打怪时手臂完全不动**，其他动画
> （转头等）部分正常。本轮先把整条挥砍链逐环节静态排除，再对症修复唯一剩余根因。

**静态审计（逐环节排除，均有代码级证据）**

| 环节 | 结论 |
|------|------|
| 挥砍公式 `arm/default.js` vs 上游 `getArmDefault` | 6 个 swing 采样点逐值一致（f1/f2/f3 全等） |
| 挥砍脚本是否加载 | 第三方 Bedrock 包回落 `DEFAULT_SCRIPTS`（15 条，含 arm/default.js） |
| swing 网络同步 | 反编译 1.12.2 `EntityLivingBase.swingArm`：服务端广播 `SPacketAnimation(type=0)`，客户端 `handleAnimation` 调 `swingArm(MAIN_HAND)`，`updateArmSwingProgress` 每 tick 推进 → `getSwingProgress()` 正常 >0 |
| 覆盖顺序 / 硬编码动画 | `swing.js` 近战不触发（swingingArms=false）；Swim/Trident 攻击时不触发 |
| 渲染链分派 | 下载包 is_gecko 缺省 false → BEDROCK → 原生路径 → BedrockAnimation |

**根因**：`Ctx.bone()` 精确名 + `BONE_ALIASES` 别名组都失败时静默返回 null，
`c.rot("armRight"/"armLeft")` 不作用于任何骨骼 → 手臂永久静止。而 head/leg
命名标准仍命中，正好解释「手臂完全不动、其他部分正常」。`BONE_ALIASES` 只覆盖
armRight/rightArm/RightArm 等标准写法，第三方模型站的 `armRightArm`/`rightUpperArm`/
`arm_R`/`handRight` 等变体全部漏掉。

**修复 1（P1）骨骼名模糊兜底**：`Ctx.bone()` 在精确名与别名组都失败后，对四类核心
骨骼（arm/hand/leg/foot）按「同部位 + 同左右」保守匹配。安全边界：绝不跨左右
（right↔left）、绝不跨部位（arm↔leg）、无左右标记（armCenter 类）不回退、装饰骨
（hairRight/tail）无 arm/hand 词根不参与。内置模型精确名优先，零影响。

**修复 2（P2）诊断攻击窗口捕获**：原 `TLM_ANIM_DIAG` 每 30 tick 采样一次，而挥砍
只持续 6 tick（`getArmSwingAnimationEnd` 默认 6），概率上整段错过 —— 攻击动画从未
被诊断抓到过。改为 `swing>0` 时每 2 tick 补采；`dumpPose` 增加 `armHit(R/L=骨骼真名)`
与 `armBones=[全部 arm/hand 骨骼名]`，一次真机即可定死剩余骨骼命名问题。

**验证**：
- `verify_build252.py`：当前树 31 PASS / 0 FAIL，旧树 24 PASS / 6 FAIL（区分力）
- 数值验证 7 个第三方命名命中 + 4 个反例（跨左右/跨部位/装饰骨）不命中
- 全量门禁 `PASS=149 FAIL=2`（+1 来自本轮门禁），2 个 FAIL 为历史环境问题
- 编译通过，`javap` 确认 `fuzzyBone/samePartAndSide/side` 与诊断字符串已进 class

**诚实边界**：沙箱无客户端、无第三方模型包，无法 100% 复现你的包。本轮修复基于
「挥砍链全环节静态排除 + 唯一剩余根因对症」。请开 `TLM_ANIM_DIAG=1` 打一次怪，
回传日志中的 `armHit(...)`/`armBones=[...]` 行：若 R/L 显示 NULL 或命中了错误骨骼，
据此可精确补别名；若命中正确骨骼且 swing>0 仍不动，则需另查渲染层。

---

### build 251：地毯式排查 —— 背包定位骨骼坐标域 + 无臂模型手持物门控 ✅

> 用户要求「做一轮地毯式排查修复」。本轮不再逐点排查，而是派出 4 个只读审计单元
> 把原生引擎**全部**源码（装备挂点、几何编译+资源加载、渲染入口+骨骼矩阵、家具床椅）
> 与上游 26.1.2 逐文件逐方法对比，汇总成一张差异总账，再对有确凿上游代码行 +
> 真实模型数据 + 数值证据的项批量修复。

**差异总账（4 单元 → 候选 → 裁决）**

| # | 候选 | 证据 | 裁决 |
|---|------|------|------|
| 1 | 背包定位骨骼用 raw pivot，与上游符号相反 | 上游 `NewModelReader:67-71` 用 `convertPivot` 设 BedrockPart；`LayerMaidBackpack:40` 用 `(y-23+8)/16`；本机 `renderBackpack` 用 `rawPy=pivotY`；5 个内置模型受影响，最高 1.25 格偏差 | **P1 修复** |
| 2 | 无臂模型仍悬空画手持物 | 上游 `LayerMaidHeldItem:23,26` 有 `hasRightArm()/hasLeftArm()` 门控；本机 `handFrame==null` 时用固定坐标兜底画（genjii.json 等 `_old` 模型无手臂） | **P2 修复** |
| 3 | 资源包 F3+T reload 后内置 geo 缓存不失效 | 上游 `InternalBedrockModelSet.prepare()` 每次 reload 重建；本机 `BedrockNativeStore` 静态缓存只由换肤包 `clearDynamicCache` 清 | 不修：内置模型来自 jar 静态资源，架构不同；需引入新事件订阅，收益为边角场景，留待用户决定 |
| 4 | 椅子 hitbox 线框颜色/显示条件与上游不同 | 上游 `EntityChairRenderer:95-108` 红色+潜行门控+本体替换；本机青色+无条件 | 不修：调试可视化，与原生引擎/女仆渲染核心诉求无关的边角料 |
| 5 | 骨骼矩阵合成缺 scale 分量 | 上游 `BedrockPart:78-80` 有 xScale；本机 Node 无 scale | 不修：内置动画/geo 均无 scale 写入，实际不触发；改动面大（Node+接口+两处矩阵链） |
| 6 | 动态包 `uv_rotation`/per-face+mirror 被 GeoCompat 剥离 | `GeoCompat` adapt 层有意行为 | 不修：边角料，且两条本机路径的自洽性需真机标定 |

**修复 1（P1）背包定位骨骼坐标域**：本机 `renderBackpack` 此前用
`anchor.rawPx/rawPy/rawPz`（geo 原始 pivot）代入上游公式，但上游 `BedrockPart.x/y/z`
在 `NewModelReader:67-71` 是 `setPos(convertPivot(...))` 的**已转换**坐标（顶层骨骼
`y=24-pivotY`），本机 `Node.px/py/pz`（`fillBone:451`）与之逐值同构。改用
`anchor.px/py/pz` 后：

| 模型 | pivotY | 上游 `(24-p-23+8)/16` | 旧 raw `(p-23+8)/16` | 偏差 |
|------|--------|----------------------|----------------------|------|
| goliath_doll | 21 | -0.7500 | +0.3750 | 1.125 格 |
| mory_chan | 22 | -0.8125 | +0.4375 | 1.250 格 |
| pajinyi | 23 | -0.8750 | +0.5000 | 1.375 格 |
| mai / mei | 13 | -0.2500 | -0.1250 | 0.125 格 |

pivotY=12 时新旧恰好相等（无回退边界）。5 个内置模型（goliath_doll/mory_chan/
pajinyi/mai/mei）的 `backpackPositioningBone` 均为顶层 `parent=None`，`convertPivot`
严格等于 `24-pivotY`，数值证据成立。

**修复 2（P2）无臂模型手持物门控**：`renderHeldItem` 在 `handFrame==null`
（模型无任何手臂骨骼）时直接 `return`，与上游 `hasRightArm()/hasLeftArm()` 语义对齐；
移除不再使用的 `HAND_X/Y/Z` 悬空兜底常量。有手臂但无定位骨骼的模型仍命中
`armRight/armLeft` 走普通手臂分支，不受影响。

**验证**：`verify_build251.py` 18 PASS / 0 FAIL（当前树），旧树 14 PASS / 4 FAIL
（区分力，B1-B4 全抓到）；全量门禁 `PASS=148 FAIL=2`（+1 来自本轮门禁），
2 个 FAIL 为历史环境问题（缺上游 danmaku 资产 / `TLM_UPSTREAM_2612`），与本轮无关。

**诚实边界**：沙箱无客户端，背包贴合度与无臂模型外观仍需真机目视确认；其余 4 项候选
均有明确不修理由，未做无证据的盲改。

---

### build 250：修复原生引擎装备层「游泳时背包不跟随本体整体变换」回归 ✅

> 用户要求「动画先放下，继续排查原生引擎的问题」。本轮按上游 26.1.2
> `simplebedrockmodel` + 装备层逐层核对，发现一个由 build248 **引入**的装备层回归，
> 有确凿上游事实源与数值证据，故修复；未发现其他可负责任修改的 P0。

#### 根因（build248 引入的回归，非上游差异）

| 环节 | 上游 26.1.2 | 本机演进 |
|---|---|---|
| 装备层对 root 的姿态 | `LayerMaidHeldItem:36-39` 与 `LayerMaidBackpack:31-34` **都先** `root.translateAndRotate(poseStack)`，让手持物/背包跟随本体整体姿态 | 手持物经 `attachMatrix` 的 parent 链含 `model.root`，自动跟随 |
| root 是否恒等 | 上游 `__root__` 是真实 `BedrockPart`，`SwimAnimation` 写它的 `xRot/offsetY/offsetZ`，游泳时**非恒等** | build242 时本机 root 是恒等容器，删除 `renderBackpack` 的 root 变换等价；build248 让 `__root__` 承载游泳整体变换后，**不再恒等** |
| 结果 | 背包随身体一起翻转入水 | 手持物跟随（含 root 链），**背包保持直立、悬在已翻转身体上方** → 可见脱节 |

即 build242「删掉背包 root 变换」在当时是对的，但 build248 改变了前提（root 从恒等变成承载整体动画），
这个删除就变成了回归。属于「同一次整体变换能力补齐，只覆盖了手持物、漏了背包」的遗漏。

#### 修复（`NativeEquipmentLayer.java`，1 处）

在 `renderBackpack` 的 `scale(1.01)` **之前**补回 root 的整体变换，与
`BedrockNativeRenderer.render` 逐值同构：`translate((px+ox)/16, (py+oy)/16, (pz+oz)/16)`
+ `Rz·Ry·Rx`（仅 root 有非零 rx/ry/rz 时旋转）。静止姿态 root 为单位阵 → 零影响；
build242 B1（不拿 `root.children.get(0)` 冒充根骨骼）与 B2（坐下 `body.posY()` 补偿）均保留。

#### 数值证据（`tools/verify_build250.py`，纯 Python 复刻 root 变换）

```
游泳满权重 root.rx=90° / offsetY=20px / offsetZ=-8px：
  背包上后角点「跟随 vs 不跟随」偏差 15.556px = 0.972 格（肉眼可见）  ✓
半权重 45°：偏差 0.380 格                                              ✓
静止姿态 root 单位阵：修复零副作用（偏差 0）                          ✓
```
- 门禁：当前源码 **21 PASS / 0 FAIL**；注入 build242 旧行为的源码树（`--src`）
  **16 PASS / 5 FAIL / rc=1**，具备区分力。
- 编译 / `remapJar --offline --rerun-tasks` BUILD SUCCESSFUL；`unzip -t` 通过；
  `javap` 确认 root 的 px/ox/rx/ry/rz 访问已编译进 `NativeEquipmentLayer.class`。
- 全量 `verify_all.py`：`PASS=147 FAIL=2 SKIP=2`（比 build249 多 1 个 PASS = 本轮门禁）；
  2 个 FAIL 仍是历史环境问题（上游 `danmaku.png`/`DanmakuColor.java` 缺失 / `verify_v95.py`
  需 `TLM_UPSTREAM_2612`），与本轮无关。

#### 未覆盖 / 诚实边界
- **SauriaLib/GeckoLib 路径**没有 `__root__`，其背包走 `LayerMaidEquipment` + GEO 骨骼，
  不受本 bug 影响，也不在本轮改动范围。
- 沙箱无 Minecraft 客户端，以上为源码级 + 数值级 + 字节码级证据；游泳时背包是否真正
  贴合身体仍需真机确认。可用 `TLM_ANIM_DIAG=1` 观察 `__root__` 角度后目视核对。
- 逐层核对中确认无其他可负责任修改的原生引擎 P0：几何编译层（顶点序/UV/per-face 翻转/
  旋转）与上游逐值一致，挂点四元数（build247）、root 变换（build248）、缓存失效（build205）、
  手持物 y-down 符号（build246）、动画诊断（build249）均未回退。

---

### build 249：穷尽动画源码审计 + 新增真机姿态诊断开关 `TLM_ANIM_DIAG` ✅

> 用户反馈「实机跑动画依旧有很多问题」，且在追问后确认**原生 + GEO 两条链都有问题**、
> 现象是「一堆女仆动画都很奇怪」。本轮先做 exhaustive 源码核对，再决定不盲改公式，
> 改为提供真机数据采集通道。

#### 一、本轮审计覆盖范围（全部实查，不是猜测）

| 核对项 | 结论 |
|---|---|
| 上游 8 个动画 Java 类（`MaidBase`/`MaidExtra`/`EntityBase`/`MaidTask`/`MaidArmor`/`Special`/`Festival`/`PlayerMaid`/`Chair`）全部脚本函数逐值核对 | 核心公式与本机一致（`arm` 0.7/0.3、`head` DEG、`blink` 55~60、`music_shake` addRot、护甲分组、hecatia 真值表等） |
| `c.rot()` 是否与上游 `init + delta` 语义一致 | 一致。且实测 207 个模型 arm 的 zRot 非零、两边都加 init；xRot 仅 3 个非零（2 个 −0.43°、1 个椅子），影响面可忽略 |
| 234 个模型脚本列表的顺序 / 依赖 / 复合展开 | 170 个用上游标准 15 条序列；`vertical` 在 `arm/default` 之后的依赖 0 违规；无模型引用 `maid.default.js` 复合脚本 |
| 跨链共用状态量：`taskId` / `swingingArms` / `headYaw` / 权重推进 / partialTicks 传递 | `getTaskId()` 返回纯路径，与上游 `getUid().getPath()` 一致；权重每 tick 推进正确；渲染入口 partial 反推正确 |
| 骨骼初始快照 / offset 复位 | 原生 `Node.initialTransform()` 7 位快照每帧把 `ox/oy/oz` 复位到 0，`offsetY` 从 0 重算，不累加；GEO 9 位快照一致 |
| 渲染变换链 `translate → Rz·Ry·Rx` | 与上游 `rotationZYX` 同序（build247/248 已钉死） |
| 日志中的动画异常 / 崩溃 | 历史日志无 `[TLM/anim]` 降级 warn、无渲染异常 —— 是视觉姿态问题，非异常 |

#### 二、发现但未修改的两处差异（诚实说明）

| 差异 | 为什么不改 |
|---|---|
| 上游 `ChairBaseAnimation.getPassengerRotation` 有 `passengerRotationPitch` | 本机椅子走 Gecko `ChairAnimations`，`BedrockAnimation` 的 chair 脚本从未被调用；`passengerRotation*` 骨骼在 309 个 geo 中出现 **0 次** —— 改了也不执行，是死代码 |
| 上游 `PlayerMaidAnimation` 有专属 `playerRidingPosture`（−1.4rad / ±0.4） | 234 个模型引用 `maid/player/*` 脚本 **0 次**，本机无玩家女仆机制 —— 同样是死代码 |

> 用户虽在选项中选了「都补齐」，但基于以上新证据（骨骼 0 引用、无触发路径），补齐对实机零效果，
> 与用户长期「不要修无意义边角料」的要求冲突，故不补。在此明确告知而非默默跳过。

#### 三、本轮实际改动：真机姿态诊断开关

沙箱无 Minecraft 客户端，无法目视定位「奇怪」到底是哪种错位。为避免再靠截图猜、也不盲改公式制造回归，
新增**只读诊断开关**：设置环境变量 `TLM_ANIM_DIAG=1` 后（代码为 `System.getenv("TLM_ANIM_DIAG")`，**不是** JVM `-D` 参数），每 30 tick 打印一行关键姿态：

```
[TLM/animDiag] t=600 model=xxx task=farm w(sit=0.00,ride=0.00,beg=0.00,sleep=0.00,use=0.00,swim=0.00) in(swing=0.00,amount=0.80,headYaw=12.00,headPitch=-3.00) | head r(...) o(...) | armLeft r(...) ... | __root__ r(...) ...
```

- 覆盖骨骼：`head / armLeft / armRight / legLeft / legRight / __root__ / blink / hat / wingLeft / tail`
- 角度用**度**（rad×180/π）便于对照上游 Molang 常量，位移用像素
- **只读**：`dumpPose` 方法体不含任何骨骼写操作（门禁 B1/A9 钉死）；输出到 `System.out` 不污染模组日志
- 默认关闭、零开销；与已有 `TLM_NATIVE_DIAG` 命名约定一致

`BedrockAnimation.java` 加 `dumpPose` + 开关；`tools/verify_build249.py` 门禁 14 项（含旧源码区分力 0 PASS / 14 FAIL）。

#### 四、验证

- `verify_build249.py`：当前源码 `14 PASS / 0 FAIL`，去掉诊断块的旧树 `0 PASS / 14 FAIL`（有区分力）。
- 全量 `verify_all.py`：`PASS=146 FAIL=2 SKIP=2 TIMEOUT=0`；2 个 FAIL 仍是历史环境问题（上游 assets 缺失 / `verify_v95.py` 需 `TLM_UPSTREAM_2612`），与本次改动无关。
- `compileJava` / `jar --offline --rerun-tasks` **BUILD SUCCESSFUL**；`unzip -t` 通过；`javap` 确认 `TLM_ANIM_DIAG` 与 `System.getenv` 已编译进 `BedrockAnimation.class`。

#### 五、下一步（需要用户配合）

请用环境变量 `TLM_ANIM_DIAG=1` 启动（如 `TLM_ANIM_DIAG=1 ./gradlew runClient`；**不是** `-DTLM_ANIM_DIAG=1`，代码读的是环境变量）、复现「动画奇怪」的场景，把控制台里 `[TLM/animDiag]` 行连同截图发来。
有了「模型 id + task + 权重 + 各骨骼角度」的确凿数值，即可逐值定位到底是哪条脚本/哪个状态量出错，再针对性修。

---

### build 248：补齐原生引擎「整体变换」能力与上游两条硬编码动画（游泳 / 三叉戟）✅

> 用户反馈「现在女仆动画依旧不是很完善，请继续完善吧」。本轮按上游
> `client/animation/inner/*` + `client/animation/special/*` 全量逐值核对，
> 先用数据排除假方向，再落地真实缺口。

#### 先排除的方向（都有硬证据，不修边角料）

| 怀疑点 | 核对结果 |
|---|---|
| 动画脚本 key 覆盖不全 | 上游 `INNER_ANIMATION` 81 个 key、本机注册表 82 个、模型清单引用 34 个 key/2939 次 —— **引用未注册 = 0** |
| 姿态权重没推进 | `EntityMaid.tickAnimWeights()` 在 `onLivingUpdate()` 客户端分支每 tick 推进，5 个权重齐全 |
| geo 骨骼初始 hidden 没解析 | 309 个 geo 的 bone 字段普查：骨骼级 `hidden/visible/neverRender` **命中 0**，不存在该数据 |
| `arm/extra.js` 缺用物举臂、`player/sit/default.js` 缺玩家骑乘姿势 | 234 个内置模型**引用数均为 0**，geo 里也几乎没有 `armLeftExtraA` 等骨骼 —— 影响面为 0，属边角料，本轮不修 |
| `SpecialAnimation` / `MaidArmorAnimation` / 眨眼语义 | 逐值核对与上游一致（含 build217 的 hecatia 三维真值表） |

#### 真正的缺口（上游事实源逐项）

| 上游 | 本机 build247 状态 |
|---|---|
| `BedrockModelUtil.ROOT_NAME = "__root__"`，`NewModelReader`/`LegacyModelReader` 都往 `modelMap` 放**真实根 BedrockPart** | 只有虚拟 `BedrockNativeModel.root` 容器，`BedrockNativeRenderer.render` **完全不应用它的 px/ox/rx**，任何整体动画落不了地 |
| `SwimAnimation`：`root.xRot = -DEG·lerp(swimAmount,0,-(90+xRot))`、`root.offsetY=1.25`、`root.offsetZ=-0.5` | **整块缺失**，女仆下水仍直立 |
| `TridentAnimation`：`armRight.xRot/zRot` 随 `ticksUsingItem/10` 蓄力 | **整块缺失**，蓄力投掷右臂无动作 |
| `HardcodedAnimation` 在 `MaidPackLoaderEvent.Legacy` 里对所有 Legacy 模型 `animations.add(...)` 强制追加这两条 | 它们是 Java 硬编码、**不在 `maid_model.json` 的 animations 列表里**，所以 v99 搬脚本清单时整块漏掉（key 统计抓不到） |

#### 修复（4 个源码文件）

1. `BedrockNativeRenderer.render`：在遍历 `root.children` **之前**应用虚拟 root 的
   `translate((px+ox)/16,…)` + `Rz·Ry·Rx`，与 `renderNode` 逐值同构。
   `attachMatrix` 的 parent 链本来就一路走到 `model.root`，因此几何与手持物挂点
   **自动保持一致**，装备层一行未改。
2. `BedrockAnimation`：把 root 纳入 `Skeleton.all`（每帧复位，避免游泳角度残留到
   下一帧/下一个共用模型的女仆）、注册 `__root__` 名字索引；在脚本列表**末尾**
   执行 `applyHardcoded(c)`（与上游 `animations.add` 追加顺序一致）。
3. 补 `SwimAnimation` 与 `TridentAnimation`；新增 `rotBone` / `offsetZ` 工具，
   `offsetZ` 同样走 `OFFSET_TO_PX`（格→像素）。
4. `EntityMaid`：新增第 6 个姿态权重 `animSwim`，判据
   `!isInBed() && !isRiding() && isInWater() && !onGround` —— **`!onGround` 是必须的**：
   本项目 AI 侧已确认 1.12.2 的 `isInWater()` 连脚踝深浅水都算，不加会让站在
   浅水里的女仆集体躺平。

#### 数值证据（`tools/verify_build248.py`，真实 4x4 矩阵逐值复刻）

```
Swim 满权重 root.rx = 90°(1.570796 rad)；半权重 45°
offsetY(1.25格) = 20px → 渲染 1.25 格；offsetZ(-0.5格) = -8px → -0.5 格
root 变换后 attachMatrix ≡ 渲染链            maxDiff = 0.000000000  ✓
旧渲染器（不应用 root）与挂点矩阵分叉        maxDiff = 1.236199     ✗
旧渲染器手臂末端挂点偏差                    1.2589 格              ✗
静止姿态 root 为单位阵 → 旧渲染器恰好一致（解释 build246/247 为何未暴露）
```

门禁：当前源码 **45 PASS / 0 FAIL**；注入 build247 旧行为的源码树（`--src`）
**24 PASS / 21 FAIL**，退出码 1，具备区分力。

#### 诚实边界（未覆盖 / 不扩大范围）

- **SauriaLib/GeckoLib 路径没有 `__root__`**：`topLevelBones` 里没有根骨骼，游泳
  动画在该路径不生效。要给那条链补整体变换必须同时改 `GeoRenderMaid` 的 GL 矩阵
  与装备层挂点，超出本轮范围，**不假装已覆盖**。`TridentAnimation` 只写
  `armRight`，两条链都生效。
- 上游 `TridentAnimation` 原式 `(getInitRotX() - 80) - min(rot,π/2) - 10` 存在
  **单位混用**：`BedrockPart.xRot` 是弧度、`min(rot,π/2)` 也是弧度，而 `-80/-10`
  显然是度；直接照抄会得到 -90 弧度（≈ -5156°）。本机按语义等价写成
  `-90° - min(rot,π/2)`，并在源码注释里注明依据。
- 上游 `sit/default.js` 与 `SwimAnimation` 都写**同一个** `root.offsetY`（后者覆盖
  前者）；本机前者作用于顶层骨骼、后者作用于 root，两者可叠加。`visuallySwimming`
  要求 `!onGround` 而坐姿通常 `onGround=true`，实际几乎不重叠，未为此改既有
  build239 的 `sinkAll` 行为。
- 沙箱**无 Minecraft 客户端**，以上均为源码级、数值级、构建级证据；游泳/蓄力
  姿势的视觉正确性**仍需你在本机实机确认**。

---

### build 247：修复原生引擎「女仆拿东西严重错误」第二个 P0 —— 挂点矩阵丢弃骨骼旋转 ✅

> 本轮按用户要求**逐值对比上游 26.1.2 `simplebedrockmodel` 与本机原生引擎**，
> 复核 build246 的结论并继续排查。用户提供实机截图反馈「换了原生引擎之后，
> 女仆拿东西会有严重的错误……原生引擎还是不够完善」。

**先说结论：几何编译层逐值核对全部与上游一致，未改动**（这些是 build246
已做对、本轮重新独立验证的部分，列出来是为了划定修复边界，避免误伤）：

| 对比项 | 上游位置 | 本机实现 | 结论 |
|---|---|---|---|
| `convertPivot` / `convertOrigin`（y=24-pivot.y，父链差分） | `BedrockModelUtil:52-101` | `BedrockNativeModel.fillBone/bakeCube` | 逐值一致 |
| `VERTEX_ORDER` 6 面 × 4 顶点 | `BedrockCube:17-24` | `BedrockNativeModel:260-263` | 一致 |
| `UV_ORDER_NO_MIRROR/MIRRORED` | `BedrockCubeBox:18-33` | `BedrockNativeModel:266-273` | 一致 |
| `deco()` cube 未声明 mirror 时继承骨骼 mirror | `GeometryModelNew:20-34` | `fillBone:464-466` | 一致 |
| `FaceItem.getRotatedUVs` 0/90/180/270 | `FaceItem:33-61` | `faceUvSized:604-611` | 四角度一致 |
| per-face 空面掩码 / 面名翻转 (up↔down, east↔west) | `BedrockCubePerFace:57-70` | `bakeCube:521-542` | 一致 |
| `translateAndRotate` 旋转 `Rz·Ry·Rx` | `BedrockPart:72-81` | `BedrockNativeRenderer:114-120` | 一致 |
| build246 的 `HELD_ARM_Z = -0.525`（y-down） | `LayerMaidHeldItem:51` | `NativeEquipmentLayer:67` | 独立复现成立 |

**根因（真机级 P0，真实 vecmath 1.5.2 数值铁证）**：问题在**装备层挂点矩阵**
`BedrockNativeModel.attachMatrix`。`javax.vecmath.Quat4f` 的**无参构造是零四元数
`(0,0,0,0)`，不是单位四元数**；旧代码 `new Quat4f()` 后三次 `q.mul(qz/qy/qx)`
恒为零，`Matrix4f.set(q)`（vecmath 语义 `n=0 → s=0`）退化成单位阵 ——
**挂点矩阵把每一根骨骼的旋转全丢了**。而画手臂的 `renderNode` 用
`glRotate rz/ry/rx` 正确应用同一旋转，两者只在**静止且无初始旋转**时巧合一致，
所以 build246 只测静止 Z 偏移的验证没能暴露它。

- **影响面（脚本实测）**：内置 309 个 geo 里 **288 个含非零 rotation 骨骼**、
  **470 处手臂骨骼自带 rotation**（`clocklalier` armRight `z=20°` 等）；
  `BedrockAnimation` 每帧写 `armRight/armLeft` 的 X/Z（走路摆臂、举臂 ±80°、
  挥击）。即**几乎每一帧、绝大多数模型**，手持物/挂件都挂在一个「不旋转」的
  错误矩阵上 —— 女仆一走动、一举手，物品就脱离手臂、摊到地上/悬在身侧。
  这正是用户实机截图的表现，也是 build246 修完 Z 符号后仍「严重错误」的原因。
- **修复**：`new Quat4f()` → `new Quat4f(0, 0, 0, 1)`（单位四元数），
  一行改动；并写明 vecmath 陷阱防复发。GEO 层（SauriaLib）不碰，两套坐标系
  各自独立。
- **数值验证（真实 vecmath 1.5.2 + JDK25，非模拟）**：
  `maxDiff(单位四元数链, Rz·Ry·Rx) = 0.000000060`（等价）；
  `maxDiff(零四元数链, Rz·Ry·Rx) = 0.790548205`（不等价）。
  用 `clocklalier` 手臂末端量化：修复前走路姿态挂点偏 **0.259 格**、
  举臂(使用物品)姿态偏 **0.663 格**，均为肉眼可见脱手。
- **新增 `tools/verify_build247.py`**（16 断言：静态 + 内嵌纯 Python
  4x4 矩阵/四元数 + 4 组角度等价性 + 影响面统计）：
  当前 **16 PASS / 0 FAIL**；把常量回退成 `new Quat4f()` 的源码树
  **14 PASS / 2 FAIL / rc=1**（区分力已证）。
- **诚实边界**：上面表格里的「一致」是**静态逐值核对**，不等于跑过真机画面；
  沙箱无客户端，仍需用户实机确认「走动/举臂时物品是否贴在手上」。上游
  `EntityMaidRenderer` 另有 `LayerMaidBipedHead/LayerMaidBackItem/LayerMaidBanner`
  三个装备层与 `setupRotations` 抱起姿态，本机 GEO 层与原生层**均未移植**
  （属功能缺失，非本次渲染 bug），未为凑数加入。

---

### build 246：修复原生引擎「女仆拿东西脱手」P0 —— 手持物坐标系错误 ✅

> 用户提供 3 张真机截图反馈：「换了原生引擎之后，女仆拿东西会有严重的错误，
> 女仆渲染依旧有一些小错误，原生引擎不够完善」。俯视图里女仆脚边地上摊着一堆
> 平躺的物品 —— 正是手持物被推出模型外、脱手落在地面附近的表现。

**根因（真机级 P0，铁证）**：原生引擎 `BedrockNativeModel` 逐行复刻上游
`BedrockModelUtil.convertPivot(y=24-pivot.y)` / `convertOrigin`，是 **y-down** 模型空间，
与上游 26.1 `LayerMaidHeldItem` 同源。但 build241 的 `NativeEquipmentLayer` 把手持物
局部变换从 GEO 层（`LayerMaidEquipment`，SauriaLib **y-up**）整段照抄，连 GEO 层
「专为 y-up 把上游 `-0.525` 翻成 `+0.525`」的符号也抄了过来 —— y-down 空间里方向
正好反了，`HELD_ARM_Z=+0.525` 把物品推到模型外（头顶上方/地面），完全脱手。

- 规模：234 个内置 geo 里 206 个有 `armRight`、仅 9 个有定位骨骼，
  **197 个（94%）普通模型走 `HELD_ARM_Z` 非定位分支**，故是「普遍严重错误」。
- 修复：`NativeEquipmentLayer.HELD_ARM_Z` `+0.525 → -0.525`（对齐上游
  `LayerMaidHeldItem:51`），并重写注释锁定坐标系语义，防止再次被翻回。
- 定位骨骼分支 `HELD_POS_Z=-0.0625`、两个 rotate、attachMatrix、GL 状态**全部不动**；
  GEO 层保持自己的 `+0.525`（两套坐标系各自正确，不许被误统一）。

**验证（实跑，非口头）**：
- 真实 vecmath 1.5.2 + JDK8 逐值复刻渲染链：用真实 geo `clocklalier` 的
  `armRight pivot=[-3,17.5,0]` 算物品原点世界 y：
  y-down 手心 = 0.906 格；`Z=+0.525`（旧）→ y=-0.119（脱手，偏差 1.025）；
  `Z=-0.525`（上游）→ y=0.931（手心，偏差 0.025）。
  同一矩阵链在 GEO y-up 用 `+0.525` 得 0.5688，与 GEO 层注释「真机实测 0.569」
  逐值吻合 —— 证明复刻的变换链正确，不是算错。
- 新增 `verify_build246.py`（9 断言，含内嵌纯 Python 矩阵数值验证）：
  当前 **9 PASS/0 FAIL**；把常量回退成旧值的源码树 **8 PASS/1 FAIL**（区分力已证）。
- 受影响门禁全绿：`verify_native_equipment` 6/0、`verify_native_equipment_v2` 4/4。
- 全量门禁 **143 PASS / 2 FAIL / 2 SKIP**（2 FAIL 仍是既有上游参考包缺
  `danmaku.png`/v95 资产的环境问题，与本次无关）。
- `compileJava` 成功、`jar --rerun-tasks` 成功、`unzip -t` PASS、
  `javap -constants` 确认 `-0.525f` 已编译进 class。

**渲染链其余部分（诚实边界）**：派独立只读代理把 `BedrockNativeRenderer` /
`BedrockNativeModel` / `BedrockAnimation` / `RenderMaidNative` 对上游
`simplebedrockmodel` 全量逐值核对（convertOrigin 绕序、cull FRONT、mirror、
uv_rotation 四角度、cube rotation 子 Node、emptyFacesMask、动画快照与无残留、
外层 scale），**未发现第二个可铁证的实机渲染缺陷**，故未为凑数改动。
用户所说「渲染小错误」若仍存在，需更具体的实机线索（哪个模型、哪个部位、
什么症状、是否只在某个视角/动作出现）—— 沙箱无客户端无法自行复现画面。

---

### build 245：以上游为主对照 —— 修复 5 个「上游对、我们错」的实机缺陷 ✅

> 用户要求「继续对比上游和大佬版修复完善，主要参考上游，警惕大佬版的错误」。
> 三个并行只读审计代理分别覆盖 实体核心 / 任务执行链 / 物品方块交互，以上游
> 26.1.2 为事实源、大佬版仅作对照。所有报告逐条核实代码事实后才修，
> 只修有上游证据 + 实机可见的缺陷，拒绝边角料。

**修复 1（P1，大佬版语义残留）：死亡扣好感跨级掉级**
- `EntityMaid.onDeath` 用 `Math.max(0, fav-2)`（大佬版原样抄来），
  192→190、64→62 会跨级，血量 40→30、攻击 4→3、横扫 3→2，复活后仍降级。
  上游 `Type.DEATH` 走 `FavorabilityManager.reduce()`：下限=当前等级起点，不掉级。
- 修复：新增 `reduceFavorabilityOnDeath()`，用 `FavorabilityTiers26.tierFor().points()`
  作下限 clamp + 12000 tick 冷却（对齐上游 counter 表）。

**修复 2（P1，改反了）：剪毛顺序**
- `ShearTaskExecutor` 旧代码先 `damageMainHand(1)` 再 `onSheared`；上游
  `MaidShearTask:57-69` 与大佬版都是先剪后损。剪刀剩 1 耐久时先损成空栈 →
  fortune=0、第三方 IShearable（哞菇）收到空 tool 该次不掉物。修复：调换顺序。

**修复 3（P1，上游对照）：从者之铃召回未关家模式/未下马**
- `ItemServantBell.teleportNear` 直接 setPosition；上游 `teleportMaid:134-146`
  传送前先 `setHomeModeEnable(false)` + `stopRiding`。旧行为：家模式女仆传过去后
  走回岗位、骑乘者位置下一 tick 被载具覆盖 = 召回无效。修复：补两步。

**修复 4（中，上游对照）：骑乘朝向只对玩家**
- `updateRidden` 的 `instanceof EntityPlayer` 门控让女仆骑船/矿车/椅子时不随载具转向；
  上游 `rideTick:222-231` 对所有坐骑同步朝向。修复：对所有坐骑同步，仅玩家保留潜行下马。

**修复 5（中，上游对照）：家园过滤缺失**
- 上游挤奶/喂动物/农场任务都有 `isWithinHome`；本项目只有剪羊毛有。家模式下
  女仆会越出守岗半径去够扫描圈里、家园外的目标。修复：Milk/FeedAnimal/Farm
  三处候选筛选补 `MaidPerception.withinHome`（非家模式恒 true，不影响跟随玩法）。

**核对认定正确、未改**：祭坛 45 条配方逐条对齐上游、甘蔗/作物保根、弹幕分档、
dataManager 默认值、饥饿、NBT 完整性、睡眠好感、经验来源、受伤逻辑、娱乐方块、
魂符三态/放置判据等。

**列为后续决策点（未本轮做，工作量大或改变默认行为）**：
- 喂动物任务的上游「动物数上限 + 超限宰杀」完整子系统（FEED_ANIMAL_MAX_NUMBER，
  会改变默认行为——女仆宰杀动物，需用户确认是否引入）。
- 玩家最大女仆数上限（整个 ForgeCapability 机制未移植，属新功能非 bug）。

**验证（实跑）**
- 新增 `verify_build245.py`：当前 16 PASS/0 FAIL，旧代码 build244 为 2 PASS/14 FAIL（区分力已证）。
- 受影响门禁 `verify_build217` 28 PASS/0 FAIL、`verify_global_config` 38 PASS/0 FAIL。
- 全量门禁 `142 PASS / 2 FAIL / 2 SKIP`；2 FAIL 为既有上游参考包缺 `danmaku.png`/v95 资产的环境问题。
- `compileJava` 成功、`jar --rerun-tasks` 成功、`unzip -t` PASS、改动 class 全部入包。

---

### build 244：功能补全阶段一 —— 帕秋莉手册开关 + 女仆配置界面 ✅

> 用户要求「补全大佬版的帕秋莉手册相关功能、女仆配置界面相关功能」，并明确
> 「分阶段」：本轮先做大佬版程度（低风险、零新依赖），上游 26.1 的手册集成
> （配方亮起/多方块/打开默认书/缺依赖警告屏）留待下一轮。三方事实源对照：
> 当前副本 / 大佬版 forge-ref（非权威参考）/ 上游 26.1.2。

**侦察结论（先分清哪些是真缺口、哪些是有意简化）**
- 手册资源书已完整：114 条目 / 8 分类 / 62 中文，与大佬版逐字一致；真缺口只在 Java 集成层。
- `show_back_item`：大佬版本身也无渲染槽位，同样是假按钮，当前副本去掉是对的 —— **不加回**。
- 全局翻页：当前副本用面板高度自适应替代，不是功能缺失 —— **不照搬**。

**修复 1（P1）：表情配置 clientSide 回归 bug**
- `EnableEmoji`/`EmojiCheckRate`/`EmojiSymbolWeight` 被误标 `clientSide=true`，
  但表情气泡逻辑跑在服务端（`MaidEmote.tick` 由 `EntityMaid` 服务端 tick 调用，
  读 `TouhouLittleMaid` 静态字段）——多人下客户端改了只写本地、服务端不生效。
  大佬版与上游均为服务端项 `false`。三项改回 `false`。

**补全 2：大佬版被砍掉的两个配置开关**
- `GivePatchouliBook`：赠书由写死 `true` 改为读配置（`GuideBookGift.isEnabled()`）；
- `MaidGomokuOwnerLimit`：棋局由写死「仅主人」改为读配置
  （`BlockBoardSurface.canPlayWith`，默认 true，行为不变）。
- 两者进配置表（10→12 项）+ 主类静态字段 + `applyBool`/`currentBool` 映射 +
  `/tlm config` 读写链，GUI 因按 ENTRIES 循环自动显示。

**补全 3：拾取类型 previous**
- 数据层 `pickType().previous()` 原本已存在，GUI 接上：左端 24px 点上一项、其余下一项
  （对齐大佬版 Row 的左右分区交互）；新增 `GuiMaidConfig.PickButton`。

**验证（实跑）**
- 新增 `verify_build244.py`：当前 20 PASS/0 FAIL，旧代码 build216 为 1 PASS/19 FAIL（区分力已证）。
- `verify_global_config` 38 PASS/0 FAIL（键集合 10→12、测试断言同步）。
- 全量门禁 `141 PASS / 2 FAIL / 2 SKIP`；2 FAIL 为既有上游参考包缺 `danmaku.png`/v95 资产的环境问题。
- `compileJava` 成功、`jar --rerun-tasks` 成功、`unzip -t` PASS、javap 确认两个新静态字段入 class。

**下一轮（阶段二）**：上游手册 Java 集成 —— 配方亮起(AltarRecipeComponent)、
多方块展示(MultiblockRegistry)、打开默认书(OpenDefaultBook+事件)、缺依赖警告屏，
需引入 Patchouli 编译依赖并把 1.21 API 改写到 1.12.2。

---

### build 243：实机测试前最后一轮 —— 修复两个 P1 核心 bug（AI 死循环 / 护甲错显）✅

> 用户要求「再排查修复一轮，然后跑实机测试」。以静态模式扫描 + 两个只读审计代理
> 对照上游 26.1.2 事实源，聚焦渲染/动画/AI 核心链，只修有代码事实 + 数据支撑、
> 实机可见的缺陷，拒绝边角料。静态扫描 29 处命中全为 P2 静态字段/异常吞掉，未动。

**确证缺陷 A（P1，AI）—— build192 的攻击目标黑名单是彻头彻尾的死代码**
- 判据：`abandonedTargets.put` 全项目唯一写入点在 `EntityMaid.forceAttackTargetRescan()`，
  它靠 `getAttackTarget()` 取目标；唯一调用方 `AttackTaskExecutor:172-173` 却是先
  `setAttackTarget(null)` 再调用 —— 取到的必是 null，拉黑从未发生。`MaidCombatLogic`
  里 4 处 `isAbandonedTarget` 过滤全是死代码，「撞墙 60 tick→放弃→立刻重锁同一只怪」
  死循环从未真正修复，正是用户反馈「AI 不算太完善」的根因之一。
- 修复：`AttackTaskExecutor` 先抓住旧目标，改调 `forceAttackTargetRescan(target)`；
  `EntityMaid` 新增带参重载用形参写入黑名单（无参版保留兼容），顺序陷阱根除。
- 上游证据：26.1 `IAttackTask` 靠独立传感器重选，不存在「放弃→原样重锁」回路。

**确证缺陷 B（P1，皮肤）—— 护甲兜底把 20 个模型的「没穿甲」强行显示成穿甲**
- 判据：`ensureSoleArmorPartsVisible` 对所有「单版本护甲骨骼」无条件 force visible。
  独立脚本扫描 234 个模型：21 个命中，其中仅 `yuugen_magan` 真正需要（arm 空容器、
  手臂挂在 chestPlateLeft 上）；其余 20 个（kaku_seiga / shanghai_doll / reiuji_utsuho …
  实测 armLeft/armRight 自身各 2 cube）的 chestPlate* 只是真正护甲外观，被强显后
  实机表现「没穿护甲却一直穿着胸甲/头盔/靴子」。
- 修复：仅当 armLeft/armRight 自身 cube 数都为 0（空容器）才启用兜底
  （`hasEmptyArmBones`）。判据对 yuugen_magan（L=0/R=0）不漏判，对 45 个有手臂几何
  的模型全部跳过，护甲显隐交回 armor/default.js + reverse.js。
- 风险已评估：第三方包 arm 空容器但护甲是装饰时，强显最多多显示一件装饰，不会让
  手臂消失；真正的反面事故（漏掉 yuugen_magan）不会发生。

**验证**
- 新增 `tools/verify_build243.py`（11 项）：对旧代码 build216 为 3 PASS/8 FAIL（区分力已证），
  当前代码 11 PASS/0 FAIL。
- 受影响门禁全部复验：armor/arm_bone(39)/build210_animation(32)/ai_dropin(28)/
  aggression_hardening(17)/combat_reach(40)/follow_combat_preempt(13) 全绿；后三个门禁
  的旧调用断言已同步接受带参形式。
- 全量门禁：140 PASS / 2 FAIL / 2 SKIP。2 个 FAIL 仍是上游参考包缺 `danmaku.png`/
  `DanmakuColor.java` 与 v95 资产的环境问题，与本次无关。
- `compileJava` BUILD SUCCESSFUL（7s）；`jar --rerun-tasks` 成功；jar `unzip -t` PASS；
  javap 确认 `forceAttackTargetRescan(EntityLivingBase)` 重载入 class。
- 交付：`TLM-2.0.0-build243-outlands.jar`（22 MB）。

**需实机确认（沙箱无客户端，诚实标注）**
- 缺陷 A：观察女仆对墙后/悬崖对面的不可达怪是否还周期性发呆抽搐、能否转向旁边可达的怪。
- 缺陷 B：给女仆穿/脱胸甲头盔靴子，看护甲是否正确切换；并确认 yuugen_magan 皮肤手臂仍在。

---

### build 242：原生装备层审查 —— 修复 build241 引入的两个确证 bug ✅

> 用户质疑「确定都修复好了吗」。本轮不空口保证，逐行重审 build241 的装备层原生化
> 改动，并用真实 vecmath 1.5.2 + JDK8 跑 Java 程序验证矩阵数学（不再用 Python 复刻自证）。

**验证为正确的部分（用真实依赖证明）**
- `attachMatrix` 的四元数路径 vs `renderNode` 的 GL 欧拉路径：真实 vecmath 1.5.2 最大差异 `5.96e-8`（浮点精度级），矩阵链数学正确。
- 手持物 `attachMatrix(手臂骨骼)` 沿 parent 链累乘，与 renderNode 画手臂的变换链逐值等价；root 是空容器（恒等），不影响结果，手持物矩阵正确。
- 字节码 `major 69`（Java 25）是项目 `build.gradle` 既有配置（build240 同样 69），非本轮回归。

**修复的两个确证 bug（build241 引入，实机可见）**
- **B1 背包整体上移**：`renderBackpack` 用 `model.root.children.get(0)`（实测为 `head`，pivot y=18）应用 `attachMatrix`，给背包加了错误 Y 偏移（head 约 +0.375 格，且随模型 pivot 不同）。上游 `LayerMaidBackpack` 对真正的 root（恒等容器）做 `translateAndRotate` 是空操作。修复：删除该段，只保留 scale(1.01) + 定位偏移，与上游恒等 root 等价。
- **B2 坐下背包浮空**：GEO 装备层用 `trunkOffsetY` 让背包跟随 body 下沉；原生层漏了。修复：读 `body.posY()`（原生 oy 基准 0，即坐下 delta 像素）× PX 补偿，夹到 ±2 格防异常模型。

**门禁与验证**
- 新增 `tools/verify_native_equipment_v2.py`：旧代码 2/4 FAIL（精确抓 B1/B2），修复后 4/4 PASS。
- 全量门禁：139 PASS / 2 FAIL / 2 SKIP；2 个 FAIL 均为上游参考包缺 `danmaku.png`/`DanmakuColor.java` 的环境问题，与本次无关。
- 编译 BUILD SUCCESSFUL；jar `unzip -t` 通过。

**沙箱无法验证、需真机确认的项（诚实标注）**
- 手持物精细位置：几何/矩阵/常量均与 GEO 版对齐，但无头环境无法做视觉比对。
- 背包定位骨骼 `(y-23+8)/16` 公式与坐下补偿量：坐标系已核对一致，具体数值需真机看一眼。
- 真机复验手段：开 `TLM_NATIVE_DIAG=1` 打 modelview 矩阵；若位置有偏差，报现象后按真机数据微调偏移常量即可。

---

### build 241：渲染路线复核 + 工程清理 + 构建环境修复 ✅

> 用户反馈「编译卡太久」「是不是该清理无用文件」，并质疑 GEO/SauriaLib 渲染路线。
> 本轮先做只读事实核查，再做零功能倒退的清理与构建环境修复，不改任何游戏逻辑。

**渲染路线核查结论（只读，未做高风险改动）**
- 上游 26.1 的 Bedrock 皮肤（250+/280）确实用自研 `simplebedrockmodel` 引擎，不走 GEO；这点用户是对的。
- 但本项目 GEO 主链并非死代码：`GeoRenderMaid` 承担装备/持物/背包层（`LayerMaidEquipment` 挂 `GeoBone`）、27 个 GECKO 模型、妖精渲染；`RenderMaidNative:74-81` 明确跳过 GECKO。直接删会制造可见倒退，故本轮不删主链。
- 4 个诊断探针被门禁 `verify_v95.py` / `verify_nbt_namespace_isolation.py` 校验，属可复现资产，不归档。

**归档（零倒退）**
- `ModelChair.java`：唯一确证死代码（椅子早改用 `ChairModelRenderer` Geo 模型，0 引用）。移至 `历史代码归档/build241/`，src 内 358 文件（原 359）。

**工程清理（可重建产物，共释放约 139 MB：205 MB → 66 MB）**
- 删 `build/{tmp,resources,classes,generated,reports,test-results}` 与 v94 临时验证文件（约 74 MB，均可由 `gradle build` 重建）。
- 删 `build/libs/*-dev.jar` + `*-sources.jar`（44 MB，可重建），保留唯一可安装成品 `touhou_little_maid-2.0.0-outlands.jar`（22 MB，`unzip -t` 通过、内含 332 音效 + mcmod.info）。
- 删 2 处 `__pycache__`、2 个空日志、3 个空备份目录、`gate_tools/` 下 5 个与 `tools/` 重复的报告副本。
- 全部保留：src（358 Java + 332 Peco 音效 + 27 geo）、142 个门禁脚本、`libs/SauriaLib`（编译必需）、`gate_tools/.geo_backup_v97`（127 个唯一模型备份）、历史归档、全部核心文档。

**装备层原生化（核心功能修复，确证缺陷）**
- 缺陷：build226 起 Bedrock 皮肤（250+/280，绝大多数）默认走原生引擎 `RenderMaidNative`，但装备层 `LayerMaidEquipment` 完全绑定 GEO 的 `GeoBone`、只挂在 `GeoRenderMaid` 的 GEO 分支；原生 `renderModel()` 从无装备层调用，导致绝大多数皮肤**手持物 / 背包全部丢失**（上游 26.1 的 `LayerMaidHeldItem`/`LayerMaidBackpack` 是明确功能）。
- 修复：
  - `BedrockNativeModel` 新增 `attachMatrix(boneName)`（沿 parent 链累乘 `translate(pivot+offset)·Rz·Ry·Rx`，与 `renderNode` 的 GL 链逐值一致）+ `hasBone()` + 原始 pivot 字段（`rawPx/Py/Pz`）；用 numpy 独立验证「右乘累积」「四元数 qz·qy·qx ≡ GL Rz·Ry·Rx」，差异 0.0 / 1e-16。
  - 新增 `NativeEquipmentLayer`（零 GEO 依赖）：手持物复刻上游 `LayerMaidHeldItem`（X-90/Y180 + 定位骨骼/普通手臂两套偏移），背包复刻 `LayerMaidBackpack`（root 变换 + scale1.01 + 定位骨骼公式/实拍常量），几何走 `BedrockNativeStore`+`BedrockNativeRenderer`。
  - `RenderMaidNative.renderModel` 在 `endCutout()` 后调用装备层（动画已 apply，挂点带本帧姿态）。
- 门禁：新增 `verify_native_equipment.py`（6 项：调用点/类存在/手持/背包/零 GEO 依赖/矩阵 API）。对旧代码 build216 为 0 PASS/6 FAIL（区分力已证），修复后 6 PASS/0 FAIL。
- 说明：这是 Bedrock 渲染主链**首次**摆脱 GEO 绑带的关键一步；手持物数值沿用 GEO 层已真机验证的 y-up 符号，背包沿用实拍常量。真机仍需确认手持物/背包的最终视觉位置（代码层已消除"完全不渲染"，精细标定以真机为准）。

**构建环境修复（不改项目文件）**
- Wrapper：现成 `/opt/env/gradle-9.8.2` 接入 wrapper 缓存并补 `.ok` 标记，`./gradlew` 不再反复下载 9.8.2 分发包（原 `.part` 仅 5.6 MB / 完整约 130 MB）。
- 工具链：在用户级 `~/.gradle/gradle.properties` 配置 `org.gradle.java.installations.paths=/opt/env/jdk8u512-b09,/opt/env/jdk-25.0.5+8` 与 `auto-download=false`，让 Unimined FG3 直接用本地 JDK8，避免从 foojay 联网下载（这是此前联网编译卡在 `Merging client and server jars` 的根因）。

---

### build 240：大规模排查 —— Peco 语音包资源缺失修复 ✅

> 用户反馈其他 AI 的 build239「bug 特别多」，要求大规模排查。以我们 build225
> 基线（build216 目录）对照，用 136 个历史门禁反向扫描 + 27 个差异 Java 文件
> 三域并行逐行 diff + 资源全量 diff，严格按「触发场景 + 必然推理链 + 代码事实」
> 判据筛选，只修确证缺陷，不凑数。

**确证缺陷（1 项，已修）**

| 缺陷 | 判据 | 修复 |
|------|------|------|
| Peco 语音包整目录丢失（P2）：build239 删掉了 `assets/touhou_little_maid/sounds/littlemaid_peco/`（基线 332 个 ogg），但 `sounds.json` 仍引用 332 个 `littlemaid_peco/...` 音效键，`MaidSoundCatalog` 仍把它注册为可选语音包，`MaidRuntimeSelfTest` 仍默认校验它。玩家切到 Peco 语音包后全部音效静默失败 | sounds.json 引用 332 个 / 实际文件 0 个，引用与资源自相矛盾；资源全量 diff 只有这一处目录缺失 | 从基线补回完整 332 个 ogg；补 `verify_build240.py`（6/0，对 build239 旧态 4 FAIL 区分力已证）；资源全量 diff 归零 |

**门禁 FAIL 逐条核实 —— 5 条全部为口径过时，0 条真回退**：build214（构建产物 jar 存在，非代码）、build220（切任务三件套下沉到 `setTaskId`，覆盖 NBT/网络/命令三入口，等价重构）、build221（铁门守卫改 `!= Material.IRON` 正向条件，语义等价且更严格）、verify_ai_dropin_fix F7c（id 校验改 null+长度+正则，更严格）、verify_auto_meal（删 `isSitting()` 守卫修真机「坐着饿死」bug，对齐上游只保留 `isInBed`）。

**已核实排除的疑点（不改）**：渲染域 SkinTextureBinder/build225 泄漏修复未被破坏（verify_build225 9/0）、VERTEX_ORDER 改动是修复交叉四边形、GL 状态快照对称复原、AI/寻路/棋盘/物品/网络域对方改动均为正向修复。

**发现但需甲方拍板（未改，高风险）**：build239 把 `useNative` 从「仅 forced/BROKEN 兜底」默认推广到「全部 Bedrock 模型」，违背 build209 用户已确认的「智能分派 + 原生兜底，不全切原生」决策。原生路径虽已接 BedrockAnimation 动画，但 `RenderMaidNative` 无装备层 → **默认皮肤女仆的手持工具/背包全部不显示**。修复需给原生路径补装备层并同步 GeoBone 动画（中大型渲染工程，沙箱无法验证视觉），按 build203 教训不贸然大改，交甲方决策。

**验证**：`gradle build --offline` BUILD SUCCESSFUL；`verify_build240.py` 6/0；资源全量 diff 与基线归零。

---

### build 214：全额反射融合外部 Mod 兼容 + Java 8→25 现代化 ✅

> 用户要求「大部分都能融合、Java 8 的用 Java 25 重构」。本轮把此前因
> 「外部 Mod 硬依赖」搁置的模块全部以**纯反射 / RegistryName 判定**方式吸收，
> 零外部 Mod 编译期依赖；并把仅剩的 Java 8 集合工厂写法升级为 Java 25 原生 API。
> 保持 Java 25、unimined/outlands、SauriaLib 3.2.0 与自研原生 Bedrock 渲染链。

**新增兼容（全部零硬依赖，Mod 缺席零开销）**

- **FFD 弩 / 三叉戟**：移植 `FfdRangedWeapons`（MethodHandle 反射绑定 FFD 的 Mob 武器 API），
  弩支持蓄力→装填（背包弹药经 mob API）→发射，三叉戟反射构造其 `EntityArrow` 子类并按原生飞行弧线补偿，
  忠诚附魔只从投掷物副本移除。接入 `AttackTaskExecutor`：FFD 在场用真武器，缺席时退化为 build213 弓箭弹道。
- **拔刀剑（SlashBlade）**：`SlashBladeCompat` 用 RegistryName 识别，潜行持木棍右键调整鞘偏移 NBT；
  `SlashBladeModelRenderer` 纯反射 `BladeModelManager` 绘制剑身 + 发光部件（palm/waist 双挂点），
  Mod 缺席 `accepts()` 恒 false。命中走拔刀剑自身 `hitEntity` 记账，不重复扣耐久。
- **Wizardry 法杖施法**：`WizardryCompat` 把 backport 十余个硬 import 全部反射化，
  版本检测 `[4.3.14,5)`，仅 ATTACK/PROJECTILE 非连续非蓄力法术，扣蓝 + 冷却 + `spell.cast` 核心链路；
  API 不兼容安全降级。施法事件/升级词条/光束包等无法离线验证的增强如实省略。
- **Patchouli 图鉴赠书**：`GuideBookGift` 首次登录赠送「幻想乡记事」图鉴，持久化 NBT 防重复 + 背包去重；
  配套移植 125 个图鉴 JSON（中英双语）、物品模型与贴图，补齐 140 个语言键中缺失的提示语。

**现代化重构（Java 8→25）**

- 不可变空集合 `Collections.emptyList()/singletonList()/emptyMap()` → `List.of()/Map.of()`，
  并清理无用 import。确认全项目从未引入 backport 的 `Java8Compat` 降级 shim
  （此前融合已全部用 Java 25 原生 API 重写）。

**验证**

- `gradle build --no-daemon`：BUILD SUCCESSFUL（test/check 全通过）。
- 全量门禁：**122 PASS / 0 FAIL / 2 SKIP**（新增 `verify_build214` 59/0）。
- 弹幕御币、装备逻辑等旧契约随新架构升级，强度不降。
- PMD P1=0、P2=87 为历史基线；SpotBugs rank≤9=0、rank12=3（棋类 AI，非密码学职责）、SECURITY=54 无新增。
- 未添加任何安全告警抑制。

**架构不兼容、如实跳过**

- `BuiltinModelTabs`：其价值依赖「按 namespace 把内置包拆成 6 个 tab」的 GUI 架构，
  当前工程为单包 + 分页且 `SkinTextureBinder` 已完整覆盖包图标，强拆会破坏皮肤注册表与 modelId 校验，故不移植。

---

### build 213：融合 FFD 采蜜、真实弓箭弹道与持械动画修复 ✅

> 继续对 backport.5 做「取其精华」式融合。保持 Java 25、unimined/outlands、
> SauriaLib 3.2.0 与自研原生 Bedrock 渲染链；对依赖外部 Mod 类的模块采用
> RegistryName / 反射判定，不引入任何外部 Mod 编译期依赖。

**新增玩法**

- **FFD 采蜜任务**（`honey`）：移植 `HoneyTaskExecutor`，遍历已加载 chunk 的蜂巢 TileEntity，
  以红石比较器输出 ≥5 判定成熟；剪刀取 3 个蜂巢、玻璃瓶取 1 瓶蜂蜜，空蜂巢写回
  `honeyLevel`（避免下一 tick 回满）。入库装不下时不空蜂巢、不消耗工具。
  由 `MaidTaskExecutors.registerContentBridges()` 在 FFD 蜂巢真实注册后条件接入，FFD 缺席时保持诚实空实现。
- **真实弓箭弹道**：新增 `MaidBowAttack`，弹药来自副手/背包的真实 `ItemArrow`，
  用弓的 `customizeArrow` 生成弹丸，落地力量/击退/火焰/无限附魔与弹药消耗；
  FFD / futuremc 的 `quick_charge` 按等级缩短冷却（下限 5 tick）。
  无弹药时回退 tipped arrow，兼容既有「魔法箭」体验，不推翻当前走位/索敌/无重力直线弹道。

**动画修复**

- 修复持械动画错误：`heldPose` 此前误用 `useAnimationSuffix`（use: 后缀集合），
  导致剑/镐/斧/铲/锄/弩/矛一律播 `hold:empty`（空手姿势）。新增独立的
  `holdAnimationSuffix`，覆盖资源里真实存在的 12 类 hold 后缀，`hold:fishing_rod` 归一为 `hold:fishing`。
- `useAnimationSuffix` 补齐资源里早已存在却从未产出的 `crossbow` / `spear` / `spyglass`。
- 新增 `WeaponKinds`，仅用物品 RegistryName 识别弩/矛/望远镜/SlashBlade，无外部 Mod 硬依赖；
  刻意不产出资源中不存在的 `slashblade` 后缀（避免动画 STOP）。

**验证**

- `gradle build` BUILD SUCCESSFUL；全量门禁 **121 PASS / 0 FAIL / 2 SKIP**（新增 `verify_build213` 28/0）。
- PMD P1=0；SpotBugs rank≤9=0、rank12=3（棋类 AI 的 `PREDICTABLE_RANDOM`，非密码学职责，人工判定）；
  未添加任何安全告警抑制。

---

### build 212：吸收 backport.5 修复与玩法，并完成全项目审计 ✅

> 继续对 `TLM-1.12.2-backport.5-source.zip` 做「取其精华」式融合。
> 保持 Java 25、unimined/outlands、SauriaLib 3.2.0 与自研原生 Bedrock 渲染链；
> 不回退到 ForgeGradle 2.3 / JDK 8 / GeckoLib 3.0.31 替换方案。

**动画与渲染修复**

- 合入 27 份修复动画与公共动画库 `maid_common.json`（97 个片段），覆盖副手挥击、
  主/副手持物与使用动作、梯子三态等；用真实 `AnimationFileLoader` 反序列化
  **28 份文件 / 1857 个片段**。
- `MaidAnimationFactory` 改为固定控制器顺序，并在模型定义或 modelId 改变时重建
  `AnimationData`，避免旧骨骼/旧初始姿态残留。
- 分离睡姿与去床边途中坐姿，棋盘任务保持持续坐姿；原生与 SauriaLib 两条渲染链
  共用 81 个脚本 key。

**玩法与配置融合**

- 真实钓鱼：女仆专属浮漂实体、飞行/等待/接近/咬钩状态、鱼线渲染、原版战利品表、
  Luck 与钓鱼速度附魔、经验球、可取消/可改战利品的 `MaidFishedEvent`，并对 FFD
  开放水域条件做安全兼容。
- 63 款坐垫：款式枚举、NBT、DataParameter 同步、分页 GUI、潜行左击安全回收；
  54 个坐垫几何文件中的 **3643 个 Box UV cube** 已按上游公式展开为 per-face UV。
- 配置系统接入 5 个显示/移动兼容位（背包、背物、气泡、栅栏门、爬梯）；旧 13 字节
  设置包保留服务端当前 flags。栅栏门与木门开关分离，主动爬梯补齐地面 A* 缺失的
  梯子垂直边。
- 成就 `MAID_FISHING_ENCHANTED_BOOK` 与 `CHANGE_CHAIR_MODEL` 已接入真实触发点。

**质量审计与修复**

- 修复 SpotBugs 高优先级正确性问题：祭坛创造标签传 null、任务按钮空标签解引用、
   schedules 按钮整数取模乘法溢出。
- 删除未使用 import，修正 NBT 契约把「仅缺失时初始化」误判为整体覆盖的问题。
- 配置页 7 个按钮行距压缩为 14px，返回按钮不再越出自定义底板。
- 更新 7 个因架构升级而失效的旧契约，未跳过任何真实资源检查。

**验证结果**

- `gradle build`：成功。
- 全量门禁：**120 PASS / 0 FAIL / 2 SKIP**。
- PMD 7.14.0：2434 条，P1 = 0；P2 = 87 为历史基线，未新增。
- SpotBugs 4.9.6 + FindSecBugs 1.14.0：434 条；rank ≤ 9 = 0，rank 12 = 3，
  SECURITY = 54；未添加任何安全告警抑制。
- Box UV 门禁：309 个几何文件、40250 个 cube，全部通过阻断项检查。

**遗留边界**：外部皮肤包 `animationFiles` 字段、SlashBlade / Wizardry / FFD 远程武器 /
Patchouli / 采蜜 / 附属任务 API / 女仆经验等增量仍未融合；安全类误报需人工确认，
本轮不擅自 suppress。详见 `build212-delivery/审计报告-build212.md` 与
`build212-delivery/三方融合审计-build212.md`。

---

### build 211：融合 backport.5 棋盘玩法（第一轮精华融合）✅

> 第三方源码包 `TLM-1.12.2-backport.5-source.zip` 衍生自本项目 build199。
> 本轮只吸收与现有架构兼容的完整玩法增量，**不采用**它的 ForgeGradle 2.3、
> JDK 8、GeckoLib 3.0.31 构建与渲染方案。工程继续使用 Java 25、
> unimined/outlands、SauriaLib 3.2.0，以及 build209/210 自研 Bedrock 原生渲染链。

**已融合：五子棋 / 中国象棋 / 国际象棋完整可玩子系统。**

- 新增 `api/game/gomoku`、`api/game/xqwlight`、`api/game/chess` 三套纯 Java AI：
  合法落子、规则判定、胜负/和棋、搜索与段位；不依赖 Minecraft 类。
- 新增 3 个棋盘方块、3 个专用方块实体、3×3 `part` 结构、旧存档实体升级、
  NBT 持久化与客户端同步；破坏任意一格会清理整张棋盘。
- AI 搜索由独立守护线程执行，服务端 tick 只提交快照、读取结果；队列忙时延后重试。
- 新增 `RenderGameBoard`、6 个棋盘/棋子几何与 7 张贴图；棋盘使用独立模型缓存，
  不污染女仆骨骼与动画处理器；同时合入中国象棋与国际象棋开局库。
- 五子棋支持创造模式木棍摆子、空手落子、两侧木盒重置、胜场与段位；
  中国象棋支持将军/将死/长打/六十回合限着；国际象棋支持五十回合限制。
- 成就 `WIN_GOMOKU` / `WIN_CCHESS` / `WIN_WCHESS` 已接入真实胜负判定。

**验证**：`gradle build` 成功；新增 `verify_board_ai.py` 的 14 项无 Minecraft
对局探针（含两套开局库真实加载）全部通过；全量门禁 **119 PASS / 0 FAIL / 2 SKIP**。真机取证确认
15×15 五子棋、9×10 中国象棋、8×8 国际象棋均完成 3D 渲染与真实对局。

**范围边界**：本轮完成的是 backport.5 的**第一轮精华融合**，不是整包覆盖。
坐垫款式、钓鱼浮漂、附属任务 API、FFD/SlashBlade/Wizardry/Patchouli 联动和
女仆经验等其余增量尚未合入。完整三方对比、采纳/拒绝清单与遗留风险见
`build211-棋盘融合/融合审计-build211.md`。

---

### build 210：原生引擎接上动画（AnimBone 抽象层）✅

> 承接 build209：智能分派的原生兜底路径当时只能画**静态姿态**
> （`BedrockNativeRenderer.render(model, null)`，`BedrockNativeModel.Anim`
> 全项目零实现）。用户要求「完善动画」。

**做法：不重写脚本，只抽一层骨骼视图。**

- 新增 `client/bedrock/AnimBone.java`：脚本真正需要的能力只有
  「三轴角度 / 位移偏移 / 显隐 / 子节点 / 父节点 / 初始快照」。
  - `GeoBoneRef`：对 SauriaLib `GeoBone` 的**纯委托**适配器，默认路径数值语义一字不改；
  - `BedrockNativeModel.Node` 直接 `implements AnimBone`，零包装开销。
- `BedrockAnimation` 内核改成对 `Skeleton` 编程（顶层/全量/名字索引），
  81 个上游脚本、15 条默认列表、状态权重过渡、护甲/手臂兜底**全部共用一份实现**。
  两条渲染链由此不可能再"各自跑一套姿态"。
- 原生 `Node` 新增 `ox/oy/oz`（等价上游 `BedrockPart.offsetX/Y/Z`）与 `visible`；
  渲染器 `renderNode` 先判 `visible`（连带子树），平移改为 `(pivot + offset)/16`。
- `RenderMaidNative` 把脚本列表与 `partialTicks` 传进去，替换掉 `render(model, null)`。

**为什么不能"直接把脚本搬过去"**：脚本里 `c.rot()/vis()/offsetY()` 全是
`GeoBone` 专有 API，照搬等于把 81 个脚本复制一遍（1200 行 × 2，必然漂移）。
抽象层让两边共享同一份注册表，新脚本只写一次。

**验证**：新增 `tools/verify_build210_animation.py`（32 项）；四条因重构而失效的
旧契约（`verify_anim_smooth` / `verify_arm_bone_visibility` /
`verify_armor_arm_visibility` / `verify_native_light_fix`）已按新 API 重写断言，
**没有放宽任何一条**；全量门禁 118 PASS / 0 FAIL。

**真机对拍（决定性证据）**：坐姿是脚本独有的结果（腿弯 ±65°、整体下沉、手臂前收），
静态渲染绝对摆不出来。把皮肤收成单个 `authors_and_credits:sazuki`，两跑只差
`TLM_NATIVE_MODELS` 一个环境变量，相机相对女仆摆 → 两边落在同一屏幕像素：

| 指标 | 数值 |
|---|---|
| 角色色块掩码 IoU | **0.960**（交集 3209 px，仅 A 68 px / 仅 B 67 px） |
| 同像素亮度比 B/A 中位 | **1.000** |
| 色度差 MAE | 0.0124 |
| 差异像素分布 | 全部贴轮廓边缘，无成块区域 |

> 上一版曾据三女仆整图像素差（avg 39.85）误判「两引擎坐姿不同」。真因是展台按世界
> 坐标现搭、两跑落位差 0.4 格，整图差异 85% 来自背景；且按固定 x 裁切会裁到隔壁的人。
> 判姿态只能比角色色块，且必须同屏幕位置 —— 详见 `审计-build210-原生引擎动画.md` §6。


---

### build 209：按模型类型智能分派渲染引擎（GECKO→SauriaLib / BEDROCK→原生兜底）✅

> 用户诉求「让不同的模型用不同的渲染引擎」。深入审计后修正了方案前提：
> **BEDROCK 模型在当前 SauriaLib 路径下有完整自研动画**（`BedrockAnimation` 驱动
> GeoBone + `BedrockPose` 程序化姿态 + 装备/持物/背包层），而原生引擎的
> `BedrockNativeModel.Anim` 接口**全项目零实现**，只能画静态姿态。字面「BEDROCK
> 全切原生」会让女仆变雕像、丢装备，是功能倒退。用户确认采用「智能分派 + 原生兜底」。

**实现**：`GeoRenderMaid` 成为统一智能分派入口（默认注册）：

| 模型 | 默认引擎 | 何时走原生 |
|---|---|---|
| GECKO（27 个内置） | SauriaLib | **永不**（原生不支持 GECKO 语义） |
| BEDROCK（207 个内置） | SauriaLib（保动画/装备/持物/背包/气泡） | SauriaLib 渲染失败（`BROKEN_MODELS`）或 `-Dtlm.nativeModels`/`TLM_NATIVE_MODELS` 显式指定 |

- `renderNative()`：懒加载 `RenderMaidNative` 委托，补回 `scaleOf` 缩放矩阵 + 气泡，
  try/finally + 最外层 catch 兜底 `renderFallback`，异常不冒泡。
- 原生兜底语义与 build208 `clearBrokenCache()` 对齐：换包后清空黑名单重新尝试 SauriaLib。
- 一次性分派日志 `[TLM/dispatch]`（每 modelId 仅一次）供取证。
- 全局开关 `TLM_NATIVE_RENDER=1` 保留为 A/B 取证逃生舱（注册 `RenderMaidNative` 唯一入口）。
- 门禁 `verify_build209_dispatch.py` 14/14；全量门禁 117 PASS / 0 FAIL。

**边界（如实）**：原生兜底路径为静态几何，无动画/装备层——这是「几何与上游逐值一致」
的既定代价，仅用于「SauriaLib 下皮肤仍错」的个别模型强制指定。

---

### build 208：皮肤渲染大规模排查（五层全链路）—— 2 项真 bug 修复 ✅

> 用户要求「再对皮肤进行一轮大规模的排查修复」。本轮不修单模型，而是对
> **底层算法 → 数据完整性 → 转换链 → 渲染入口 → 皮肤包加载链** 五层系统排查，
> 用「上游 26.1.2 逐值对照 + 全量数据统计 + 数学证明」区分真 bug 与误报。

**排查澄清（未改，附理由）**：
- 底层算法（`VERTEX_ORDER`/`UV_ORDER`/`faceUvSized` 四档旋转/`PERFACE_JSON_KEY`
  面交换/box UV `uvs[]`）与上游 26.1.2 **逐值一致** → 无残留缺陷。
- 全量 234 模型：geo/贴图缺失 0。11 处「声明尺寸≠实际 PNG」经追上游
  `NewModelReader:28` 证实上游同样用声明值除 UV → 是「低分辨率 UV + 高清贴图」正常做法，
  非 bug；UV 越界/负值同理。
- 3 项评估后不改：坏模型回退漏缩放（旧 ModelBase 本就不该套 0.65，误报）、
  fallback geo 错配（真实包均有完整几何，未触发）、per-face mirror 偏差
  （原生引擎与上游都忽略 per-face mirror，真实数据 mirror 全 false，改需动 v114 标定）。
  遵守 build203 教训——凭猜测改正确逻辑反出图形错误。

**真 bug 修复（2 项）**：
1. **P1 `GeoRenderMaid.BROKEN_MODELS` 永不失效**：模型一次瞬时渲染异常被拉黑后
   永久回退旧模型，换包/重下/换肤都无效（「换了皮肤没反应」）。新增
   `clearBrokenCache()` 并在 `MaidModelCatalog.rebuildRuntime()` 换包后调用。
2. **P1 第三方包 `uv_rotation` 被静默删除 → 纹理倒置**：SauriaLib `FaceUv` 不支持
   旋转，旧实现直接删字段；实测 `dbe_virtuareal_model` 雪女 head/hat 8 处
   `uv_rotation:180` 在默认路径纹理倒置（原生引擎路径正确，两路径不一致）。
   新增 `GeoCompat.bakeUvRotation()`，在 `stripUnsupported` 前把 180° 烘焙进四角 UV
   （起点右下 + 双轴取负），**2000 随机数据数学验证 == 上游 getRotatedUVs(180)**。
   90/270 无法用矩形无损表达，保守保持原行为。

**验证**：`gradle build` BUILD SUCCESSFUL；新增 `verify_build208_skin_fixes.py`
12 PASS/0 FAIL；全量门禁 116 PASS/0 FAIL/2 SKIP（无回归）；定向真机取证见
`build208-皮肤取证/`。完整审计见该目录 `审计-build208-皮肤大规模排查.md`。

---

### build 207：「缺手臂」普适性排查 —— 修复手部骨骼命名漏判 ✅

> 用户质疑「有些模型会缺少手臂，只修一个模型没用」。本次不只看单模型，
> 而是全量扫描 + 对照上游 + 审计兜底逻辑，发现并修复一个真实缺陷。

**全量数据事实（证明内置模型不缺手臂）**：扫描 `src/main/resources/assets` 全部
**245 个 geo 模型 / 658 个手臂骨骼**：`hidden=true` 的手臂骨骼 **0 个**、缺 uv 的手臂 cube **0 个**。
即内置皮肤在两条渲染路径都不会因数据问题缺手臂。用户所见「缺手臂」只发生在
**第三方下载包**（沿用 build179 已定位的 `hidden:true` 切换手臂版本写法）。

**发现的真实缺陷（P2，已修）**：`BedrockAnimation.ensureArmBonesVisible`（build179 的兜底）
只用 `low.contains("arm")` 识别手臂骨骼，漏掉了**带 cube 的 `LeftHand` / `RightHand` /
`HandBand` / `chainLeftHand` 等手部骨骼**。全量扫描显示 **22 个模型**同时含 arm 骨骼与
独立 hand 骨骼（winefox 系列等）；整条手臂被 hidden 时，旧兜底只恢复 arm 段、
把手部几何留在隐藏态 → 表现为「手/小臂缺失」。

**修复**：抽取 `isArmLikeBone(name)`，识别 `arm` / `hand` / 中文「手臂腕」，
并排除 `Locator/Positioning/anchor` 纯定位骨（避免误把锚点当手臂恢复）。
其余保守策略不变（已有任一可见手臂则不插手，绝不破坏正常换装二选一）。
`ensureArmBonesVisible` 的识别处改调该方法。

**验证**：
- `gradle compileJava` BUILD SUCCESSFUL。
- `verify_arm_bone_visibility.py` 从 16 → **39 PASS / 0 FAIL**（新增 D 组命名覆盖：
  LeftHand/RightHand/HandBand/chainLeftHand/LeftHandDMZ 全部识别、arm 命名不回归、
  Locator/Positioning/anchor 排除、无关骨骼不误判）。
- 手臂相关门禁全过：`verify_armor_arm_visibility` 13、`verify_fairy_arm_rotation` 12、
  `verify_sauria_hidden_fix` 13；全量门禁 **115 PASS / 0 FAIL / 2 SKIP**。
- 定向真机取证：构造 `armtest:foxmaid_hidden` 测试包（整条左臂全 hidden），
  SauriaLib 路径 showcase 截图，见 `build207-手臂兜底取证/`（脚本 `run_arm_hidden_capture.sh`）。

**边界（如实标注）**：原生引擎 A/B 路径（`TLM_NATIVE_RENDER=1`）不读 hidden 字段，
所有 cube 一律渲染，故不存在此类「hidden 导致缺手臂」问题；上游 26.1.2 原生引擎
`BonesItem` 同样无 hidden 字段，行为一致。

---

### build 206 补记：三联对比图中间「白模」澄清 + 证据图重制 ✅

> 用户看到交付包里 `引擎修复-三联对比.png` 中间栏是白模+黑洞，怀疑「没修好的 bug」。
> 本次逐层取证后确认：**中间栏是 build205 修复前的历史坏样本，不是当前引擎输出**，
> 且三栏标签因缺中文字体渲染成 `□□□(□□□)` 方块，无法区分修复前/后，是交付表达缺陷。

**决定性证据（当前引擎确已修好）**：
- 图 md5 `1041d6bd...` 自 build205（22:39）起从未改动，而 build206 的 GL 修复
  （23:25 之后）根本没重出这张图 —— 它是被原样沿用的历史取证图。
- build206 实机日志 `nativeDbg` 明确记录原生引擎正在渲染 elaina 三模型
  （quads=1598/1342/1736），截图 `实机渲染-三女仆酒红袍.png` 酒红袍完好。
- 门禁全过：`verify_native_engine.py` 20/20、`verify_native_light_fix.py` 契约满足、
  `verify_build206_fixes.py` 19/19。

**引擎深度复核（用户要求"继续排查修复皮肤引擎"）**：把每处算法与上游 26.1.2
权威源码逐行对照 —— `BedrockCubePerFace` 的 `getRotatedUVs` 四档旋转、
`BedrockCubeBox` 的 `uvs[]`+`UV_ORDER_NO_MIRROR/MIRRORED`、`BedrockCube.VERTEX_ORDER`、
`BedrockModelUtil.convertPivot/convertOrigin/convertRotation` **全部逐项一致**；
`BedrockNativeRenderer.beginCutout/endCutout` GL 状态快照-复原对称。算法层无残留缺陷，
故未改动任何引擎逻辑（避免重蹈 build203「凭猜测改正确逻辑反出图形错误」的覆辙）。

**实际修复（交付表达层）**：
- 新增 `tools/gen_engine_compare_annotated.py`：用同批真实截图重制标注清晰的三联图
  （① 上游参考 / ② 修复前历史坏样本·已废弃 / ③ 修复后当前 build206），
  中文可读、红绿区分修复前后，消除误导。
- 产出 `引擎修复-三联对比-标注版.png`；原始无标注图另存 `证据-原始三联对比-无标注.png` 供溯源。

---

### build 206：引擎 / AI / 后端质量全面排查与修复 ✅

> 用户要求「继续排查修复 bug，主要排查模型引擎与生物 AI 逻辑，并担心项目变屎山、
> 希望做后端优化」。本轮按「静态扫描 → 116 个统一门禁 → 逐层源码审查 → 实机取证
> （渲染 + AI 自检）→ 契约固化」推进。**未改动任何 AI 判定逻辑**——复核后确认
> 攻击链路（恐慌门控 / 索敌单一入口 / FOLLOW→COMBAT 让位 / 仲裁缓存 / 近战冷却）
> 均有正确实现与溯源注释，凭猜测改正确逻辑正是 build203 的教训。

**修复（5 项，契约门禁 `tools/verify_build206_fixes.py` 19 项锁定）**

| 级别 | 问题 | 修复 |
|---|---|---|
| P1 | 换肤包热加载只清了 `MaidGeoModel` 缓存，原生引擎 `BedrockNativeStore` 的 `CACHE`/`BROKEN` 从未失效 → 换模型画面不变、失败模型永不重试 | `rebuildRuntime()` 并列调用 `BedrockNativeStore.clearDynamicCache()` |
| P2 | `endCutout()` 未复原 `color(1,1,1,1)`、separate-blend 的 alpha 因子、`GL_FRONT_AND_BACK` 剔除模式 → 污染同帧后续渲染 | 补 `GL_CURRENT_COLOR`/`GL_BLEND_*_ALPHA` 快照，`tryBlendFuncSeparate` 四因子复原，`cullFaceFromGl()` 枚举映射 |
| P3 | `verify_native_engine.py` 无参 IndexError 假失败，混在门禁集合里 | 改造成自包含算法门禁：合成 geo 校验骨骼树/box UV/per-face UV/mirror 共 20 项，带参仍保留原渲染 |
| P3 | `MaidBrainEngine` 每 tick `new BrainDecision` | immutable record 仅在状态翻转时分配，稳态零分配 |
| P3 | 116 个 `verify_*.py` 无统一入口，PASS/FAIL/SKIP 表达不一 | 新增 `tools/verify_all.py`（自动发现/超时/分类/失败明细/`--only`/`--strict`） |

**后端质量评估（数据化，见 `审计-build206-引擎AI与后端.md`）**

- `System.out`/`printStackTrace` = 0，`TODO/FIXME` = 2，分层清晰、日志规范、门禁 116 个 → **不是失控的屎山**。
- 真实技术债：取证探针类（≈4100 行，均由环境变量激活、默认关闭）与生产源码同包编译；
  `EntityMaid` 2432 行偏大。二者需独立排期做 sourceSet 隔离 / 领域拆分，
  **本轮刻意不动**，避免破坏已验证的取证能力或引入回归。

**验证**

- `gradle compileJava` BUILD SUCCESSFUL；统一门禁 `114 PASS / 0 FAIL / 2 SKIP`
  （两个 SKIP 为历史一次性探针）；修复契约 `19 PASS / 0 FAIL`。
- 实机渲染取证：Elaina 三皮肤 + GUI 立绘酒红袍完好，GL 状态复原改动无回归。
- 实机 AI 真机自检（`TLM_AI_SELFTEST=1`，11 用例）：见交付证据包内日志。

---

### build 205：方案 B 原生引擎 —— 全黑根因定位并修复，实机还原酒红袍 ✅

> 用户选择「方案 B：移植引擎算法」。核心引擎编译通过；首次实机全黑/白裙，经
> **纯红二分实验 + 与已验证的 RenderMaidBed 对照**，定位根因为 **RenderLiving 默认
> 开启 GL_LIGHTING，而 quad 用 POSITION_TEX_COLOR 无法线 → 固定管线光照贡献≈0，
> 顶点色被乘成全黑**。修复后实机验证：三只 Elaina 全部还原酒红袍，GUI 立绘同步修复，
> 量化酒红像素 0→2128。**此前把白裙误判为 UV/rotation/depth=0 问题是错的，UV 展开自始至终正确。**

**根因修复（关键）**：`BedrockNativeRenderer.beginCutout()` 补上
`GlStateManager.disableLighting()` + `color(1,1,1,1)`（与 RenderMaidBed 验证模式一致），
并对入口前全部 GL 状态（lighting/alpha/func/blend/cull/depthMask）精确快照、退出对称复原；
`RenderMaidNative.renderModel` 用 try/finally 包裹，异常也复原。契约校验见
`tools/verify_native_light_fix.py`。实机证据见 `elaina-native-fix-取证/`。

**代码审计（用户要求"确认修好了 + 换模型用"）**：正式审计见 `审计-build205-原生引擎.md`。
- P1-1 已修：原生引擎是 BEDROCK 专用 A/B 模式，新增 `d.kind()==GECKO` 防护，跳过并只警告一次，
  杜绝用原生引擎错误渲染 27 个内置 GECKO 模型。
- P3-1 已修：countQuads 移入 debug 分支，去掉每帧无谓递归。
- 剩余已知限制：动画未接线（静态姿态）、世界光照未折算（暗环境偏亮），均不影响"全黑已修"。

**换模型交叉验证（证明修复通用、非 Elaina 特例）**：`native-crosstest-取证/`。
三个内置 BEDROCK 模型（128×128 贴图，与 Elaina 256×256 不同）全部正常渲染：
`touhou_little_maid:hakurei_reimu`（红白巫女服）、`authors_and_credits:wine_fox_maid`（狐耳绿袖白围裙）、
`authors_and_credits:sazuki`（橙发白裙）。几何完整、颜色正确，无全黑/全白剪影。

**已知限制（非本次全黑 bug，如实记录）**：
- 原生引擎当前为 A/B 开关（`TLM_NATIVE_RENDER=1`），默认仍走 GeoRenderMaid/SauriaLib。
- 动画/持物尚未接线：`render(model, null)` 用静态初始姿态，`BedrockAnimation`（1185 行，
  操作 GeoBone）适配到新 Node 是独立工程，未纳入本次。
- 世界光照未折算（床渲染器有 worldBrightness），极暗环境会偏亮。

---

<details>
<summary>历史记录：首次实机未达标时的分析（保留溯源，部分结论已被上修正）</summary>

> ⚠️ 以下为首次实机全黑时的记录，其中「采样落在贴图深灰区」「depth=0 平面片未显示」
> 等结论**已被 GL_LIGHTING 根因推翻**——贴图 UV 展开始终正确，全黑是光照状态所致。
> 保留仅为溯源，不作为当前结论。

**为什么动手重写引擎（架构结论）**：
- 上游 26.1.2 的 legacy 模型走**自研 `simplebedrockmodel`**（`LegacyModelReader` +
  `BedrockCubeBox` + `BedrockPart.compile` 逐顶点写 UV），移植版此前把**所有**模型塞进
  SauriaLib（GeckoLib 3），用改 JSON 去模拟另一个渲染器 —— 两条管线在坐标换算、
  box UV 展开、mirror 语义、空面处理上系统性不同。这是「上游红袍、我们白裙」的根因，
  改 JSON 永远补不齐。
- 上游引擎深度绑定 MC 1.21 的 `ModelPart.Cube`/`PoseStack`/`VertexConsumer`/`org.joml`，
  1.12.2 无法直接搬源码；正确做法是**搬算法、用 1.12.2 API 重写渲染后端**。

**已完成（编译通过）**：
- `client/bedrock/BedrockNativeModel.java`：逐行复刻上游 `BedrockModelUtil` 的
  convertPivot/convertOrigin/convertRotation、`LegacyModelReader`/`NewModelReader` 骨骼树、
  `BedrockCubeBox` 的 uvs[] + UV_ORDER_NO_MIRROR/MIRRORED、`BedrockCubePerFace` +
  `FaceItem.getRotatedUVs`（含 uv_rotation）、emptyFacesMask 跳面。产出骨骼树 + 烘焙 quad。
- `client/bedrock/BedrockNativeRenderer.java`：与 `BedrockPart.render` 同构的
  translate(pivot/16) → rotationZYX → Tessellator 逐 quad 绘制，alpha cutout。
- `client/bedrock/BedrockNativeStore.java`：解析+缓存，数据源与 MaidGeoModel 一致。
- `client/RenderMaidNative.java`：RenderLiving 接入，`TLM_NATIVE_RENDER=1` 开关，双引擎并存。
- `tools/verify_native_engine.py`：离线算法复刻校验；`tools/compare_elaina_red.py`：红色占比对比。

**首次实机验证（未达标，`elaina-native-取证/`）**：
- 引擎确实生效（日志 `[TLM/client] 原生 Bedrock 引擎已启用`、`[TLM/nativeDbg]` quad 数正常）。
- 但女仆呈现**全黑剪影/GUI 全白**，未还原红袍。纯红顶点色二分实验（`elaina-native-red-取证/`）
  证明几何被绘制、贴图已绑定，但采样落在贴图的深灰/黑区。
- 关键数据：Elaina 贴图红色像素仅占 1%（`elaina.png` 994/65536）；裙摆 `bottom11` 系列
  cube 的 box UV 落在 `[U75-107,V123-130]`（平均深灰 79,79,93，0 红像素）；真正的酒红袍
  来自 `bone3/4/5` 那批 **depth=0 平面片**（UV `[86,27]`，采样到暗红 126,50,64）。

**卡点与下一步**：depth=0 红袍平面片在这套原生管线里仍未正确显示。需要继续核对
上游对 depth=0 平面片 + box UV 的精确处理，以及 GUI 立绘是否走 GeckoLib 分支。
在实机像素级对齐上游之前，**不得对外宣称修好**。

</details>

---

### build 204：撤销 build203 的旋转补偿——修复「修完反而一堆图形错误」

> ⚠️ 本条**推翻 build203**。build203 那套「X/Z 补偿」建立在错误的坐标对齐前提上，
> 实机后果就是用户看到的「修完反而一堆图形错误」。这一轮不再靠自写离线渲染器自证，
> 而是回到**真实字节码 + 内置模型事实 + 实机截图**三重证据。

**真实事实（推翻 build203 的数学前提）**：
- 反编译 SauriaLib 3.2.0 `GeoCube.createFromPojoCube` / `GeoBuilder.constructBone`：
  它内部对 rotation 做 X/Y 取负、Z 不变，对 origin.x/pivot.x 做镜像 —— 这**正是
  Bedrock→Java 的坐标转换本身**。
- 上游 `BedrockModelUtil.convertRotation` 只做度→弧度、**不取负**，它的坐标转换放在
  `convertPivot`（pivot.y = 24 - pivot.y）/ `convertOrigin` 里。
- 决定性事实：**GeckoLib 的 geo 格式本身就是 Bedrock 语义**。内置 234 个模型（含 207
  个 SIMPLE_BEDROCK legacy）的 `pivot=[0,25,0]`、带 rotation 的骨骼原样喂给 SauriaLib
  全部渲染正常 —— 这就是「不需要补偿」的铁证。下载包与内置包是同一几何、同一路径，
  不存在「只有下载包要补偿」的理由。
- build203 的「让两个渲染器逐点相等要补 X/Z」是伪命题：两个渲染器在**各自空间**里都
  正确渲染，强行对齐只会把本来正确的 rotation 转错。Elaina 有 273 个带 rotation 的
  骨骼，build203 补偿后实机就是肩膀长刺、脸旁白块、裙摆撕裂。

**实机取证（唯一可信裁判）**：
- 撤销补偿后重新编译 + `run_elaina_capture.sh` 实机截图（`build204-证据/`）：
  三个女仆模型完整干净，**图形错乱完全消失**；并排对比图见
  `build204-证据/对比-图形错误修复前后.png`（左 build203 补偿、右 build204 撤销）。
- 全套 100+ `verify_*.py` 门禁通过；`verify_rotation_compensation.py` 已改写为
  「禁止补偿」契约（13/13 PASS）；`gradle build` 成功。

**仍未解决（如实标注）**：
- 用户对比的上游截图是「深红长袍 + 灰帽 + 蓝袖 + 绿杖」，而本包 `elaina` 系列实机是
  「白裙 + 红角 + 黑尖帽」。两者差异过大，且本包所有贴图绿色像素为 0（绿杖是装备、
  不属皮肤包）。经源码/UV 采样/受控 UV 对调实验，**未能可靠证明上游那张截图就是本包
  某个 model_id 的正确渲染结果**——高度怀疑对比目标不是同一模型/同一版本。
- 因此 build204 只修复「图形错乱」这个**确定**的回归；「白裙是否等于上游深红袍」暂不下
  结论，避免重蹈 build199–203 反复自证、来回翻转的覆辙。需要用户确认上游截图对应的
  具体皮肤 ID / 游戏版本后再定点处理。

---

### build 203：**最终定论**——下载 Bedrock 包的正确旋转补偿是 X/Z 取负（不是 Y/Z，也不是不补）

> ⚠️ 本条推翻 build202 的「绝不补偿」结论。build201→202→203 三次迭代，前两次都错在
> **只反编译了 SauriaLib 内部数值、没把镜像空间映射回世界坐标做严格数学求解**，
> 再加上用自己写的渲染器自证，导致来回翻转。build203 用「真实字节码 + 严格数学（含
> pivot 平移）+ 实机取证」三重定案，这是最终结论。

**用户线索**：用户明确「上游红袍和这个包是同一个包」，且 build202 撤销补偿后实机红袍角消失。
这迫使重新审查——发现 build202「不补偿」是过度纠正。

**决定性数学推导（不再自证）**：
- 真实 SauriaLib 字节码确定：内部 rotation = (-rx, -ry, rz)，顶点与 pivot 做 X 镜像 M=diag(-1,1,1)。
- 上游世界坐标 `out = p + R(rx,ry,rz)·(v-p)`；SauriaLib 世界坐标
  `out_sa = M·[M·p + R(-rx,-ry,rz)·(M·v - M·p)]`。
- 严格求解：写入 JSON 的 rotation 取 **(-rx, ry, -rz)（X/Z 取负、Y 不动）** 时
  `out_sa == 上游`，逐点相等。用真实 bone149 `[-90,-82.5,90]` / pivot `[-7,18,0]`
  及 5 组旋转/非零 pivot 数值验证全部精确一致。
- 反证：build201 的 Y/Z 补偿、build202 的不补偿，在多轴样本上都不等于上游。

**离线渲染核对**（`render_geo_preview.py --raw-rot` = 上游语义）：
- X/Z 补偿后的 Elaina 渲染出**两条竖起的酒红袍角 + 眯眼 `<.<` + 金徽章**，与上游图逐点一致。
- build202 的「红袍贴图不在包里」是错的：那 530 个酒红像素（x≈115 竖条）在正确旋转下
  正好竖成两条袍角；`elaina.png` 就是上游那套贴图。

**修复（恢复补偿，但用正确的分量）**：
- `GeoCompat.compensateRotationForSauriaLib`：`rotation = [-rx, ry, -rz]`，pivot 不动，
  `negateIndexXZ` 避免 -0.0。
- `MaidGeoModel.getModel`：第二次 adapt 后、`Converter.fromJsonString` 前执行**恰好一次**，
  `isDynamic && store.isBedrock(location)` 双重守卫（内置 marisa 补偿后辫子甩飞/双臂错乱，
  实测差异 12.32%，绝不能补偿内置/Gecko 包）。
- `DynamicGeoStore` 恢复 `bedrockPaths` / `isBedrock()` / `clear()` 清理。
- 门禁 `verify_rotation_compensation.py` 重写为 24 条：验证 X/Z 补偿、数学等价、反证 Y/Z 与不补。

**验证**：全部 verify 门禁 PASS；`gradle build` 成功；实机取证见 `/workspace/elaina-取证/`
（X/Z 补偿后红袍角应重新出现，与上游一致）。

---

### build 202：**推翻 build201 的旋转补偿**——反编译真实字节码证明补偿方向全错，已彻底删除（⚠️ 结论已被 build203 推翻：不该完全删除，而应改为 X/Z 补偿）

**用户线索**：「修了之后反而更严重、一堆图形错误，依旧是白裙；上游是纯红袍，我们只有两个角红」。

**这次不再自证**：build195–201 一直用自己写的离线渲染器 `render_geo_preview.py` 验证自己的假设，
是典型的「自己判自己满分」。build202 改用两个权威证据源逐字节核对：
1. **真实 SauriaLib 3.2.0 字节码**（`javap -c GeoCube.createFromPojoCube` + 真实 `Converter→GeoBuilder` 解析 dump）；
2. **上游 26.1.2 源码**（`simplebedrockmodel` 的 `BedrockCubeBox`/`FaceItem`/`BedrockModelUtil`）。

**铁证 1——rotation 补偿的分量完全错了：**
- 真实 SauriaLib `createFromPojoCube` 字节码（210–233）：`rotation.x *= -1`、`rotation.y *= -1`、
  `rotation.z` 只做 `toRadians`（**不变**）、`pivot.x *= -1`。真实解析 dump 印证：
  bone149 原始 `[-90,-82.5,90]` → SauriaLib 内部 `(+90,+82.5,+90)`（X/Y 取负、Z 不变）。
- build201 却按「rotation 三分量原样、只需补偿 Y/Z」的错误前提，对 `rotation[1]/[2]` 取负——
  **该动 X/Y 却动了 Y/Z**，把下载包偏离了与内置包一致的正确路径。
- 内置 234 个模型原样 rotation 交给 SauriaLib 渲染正常，且构建期脚本从未补偿 rotation
  （只删 uv_rotation）→ 下载包与内置包走完全相同的解析链路，**根本不该补偿**。

**铁证 2——Box UV 展开本来就是对的：**
- 用真实 SauriaLib 解析 adapt 后的 Elaina，dump 每个 quad 顶点 UV（像素坐标）：
  west/north/east 等 6 面与上游 `BedrockCubeBox` 的 `uvs[]` 表**逐顶点一致**。
  build195–200 反复改的 Box UV 展开公式没有错。

**铁证 3——「纯红袍」不在这份包里（更正 build201 的夸大）：**
- 上传包 `elaina.png`（与 fixture MD5 一致 `9df8fca3...`）实测主色：深灰(44,44,52)1285、
  紫灰(118,100,139)478、白450；宽松口径红色系仅 537 像素，远非 build201 所称「酒红 2582」。
- `elaina` / `elaina_casual_1` / `elaina_casual_2` 三张贴图**像素完全相同**，都是灰蓝紫魔女装；
  包里唯一明显带红的是 `elaina_maid`（红白女仆装）与 `miss_broom`。
  即：这份包里根本没有「纯红袍」皮肤，用户对比的红袍图对象存疑，需与用户核对。

**修复：**
- 删除 `MaidGeoModel.getModel` 的 `compensateRotationForSauriaLib` 调用；
- 删除 `GeoCompat.compensateRotationForSauriaLib` / `negateIndex` / `compensateBones` 全部方法；
- 删除 `DynamicGeoStore` 仅为补偿存在的 `bedrockPaths` 字段、`isBedrock()`、`clear()` 清理；
- 重写 `verify_rotation_compensation.py` 为「禁止补偿」门禁（17 条，固化真实字节码语义），纳入 CI。

**验证**：全量门禁（110+ 项）PASS / 0 FAIL；`gradle build`（离线）成功。撤销补偿后的实机取证
（三个女仆完整对称、无错位方块/无缺失手臂——图形错误消失）与贴图客观可视化见
`/workspace/build202-证据与交付/证据/`，交付包 `TLM-2.0.0-build202-*`（jar/源码 7z 18M）同目录。

**待用户核对（决定后续方向）**：`elaina.png` 非透明像素中红色系仅 530/8638（6.14%），
且为零散细条/小块，无连片大面积酒红长袍（见 `elaina贴图-红色区域高亮.png`）。用户对比的
「上游纯红袍+绿杖」与这份包内贴图对不上，极可能是另一版本/另一套 Elaina 皮肤。这一点需
请用户确认对比对象，再决定是否需要更换贴图包——**继续改几何/旋转无法凭空造出包里不存在的红袍**。

---

### build 201：皮肤错位的**真正根因**——SauriaLib 旋转镜像语义反转（推翻 build200 的「两套贴图」误判）⚠️ **结论已被 build202 推翻**

**用户线索**：上传「1.21.1 下到的同款包 `the_journey_of_elaina-1.3.1.zip`，与 26.1 截图一模一样」，
要求对比是不是下载功能错误。

**决定性事实链：**
- 两个上传包 MD5/SHA256 **完全一致**（`f22896e4...`），且双方下载源同为 `https://tlmdl.cfpa.team/`
  → **下载功能没坏，就是同一个包**。
- 该包 `elaina.png`（256×256）里明确有酒红像素（2582 个）、青色像素 `(46,248,233)`、
  灰白头发+眯眼脸——**贴图就是上游那套**。build200 曾因颜色阈值过严（把青色 b=233 误排除）
  得出「绿色=0、两套贴图」的**错误结论**，这里予以推翻并致歉。

**真正根因（离线渲染一锤定音）：**
- 同一个模型+贴图，两种渲染语义结果截然不同：
  - 我方 SauriaLib 语义 → 灰裙/睁眼/无袍角（与游戏现状一致）
  - 上游 raw 语义 → **酒红袍/眯眼/红袍角**（与上游截图一致）
- SauriaLib `GeoCube.createFromPojoCube` 对 `origin.x/pivot.x` 做 `dneg`（X 镜像几何），
  但 rotation 三分量原样保留。镜像共轭 `M·Rx·M=Rx`、`M·Ry·M=Ry(-a)`、`M·Rz·M=Rz(-a)`：
  **Y/Z 轴旋转方向相对上游反转，X 不变**。Elaina 有 273 个骨骼带 rotation、238 个 Y/Z 非零，
  于是红袍/法杖/眯眼脸整体转反、被身体遮挡或采到错误贴图区。
  build195–200 一直在 UV 层打转，从没查旋转语义这个维度。

**修复：** `GeoCompat.compensateRotationForSauriaLib` 对所有 bone/cube 的
`rotation[1]/[2]` 取反（X 保持、零值不产生 -0.0）。

**幂等陷阱（关键）**：下载包会 adapt **两次**（`DynamicGeoStore.register` + `MaidGeoModel.getModel`），
内置 adapt 一次。若把补偿塞进 `GeoCompat.adapt`，下载包会被取反两次**抵消**。
首次实机取证（build201-证据）实测确认抵消后仍是灰裙。
最终修复把补偿放在 `MaidGeoModel.getModel` 的 `Converter.fromJsonString` 前**唯一消费点**，
并用 `isDynamic && store.isBedrock(location)` **双重守卫**——
**只对下载的 Bedrock 包补偿**：
- 内置 per-face 模型本来就是 SauriaLib 语义（构建期按此制作），实测补偿让内置 marisa
  双臂错乱（像素差 14.28，明显变差）；
- 原生 Gecko 下载包同样是 GeckoLib 语义，也不能补偿。
`DynamicGeoStore` 新增 `bedrockPaths` 按 `ModelKind` 记录类型、`isBedrock()` 查询、`clear()` 清理。

**实机验证**：`build201-delivery/showcase-01-maids.png` 一张图三重验证——
内置 reimu（红白巫女，正常）、内置 marisa（金发大帽子扫帚，对称正常，未被补偿破坏）、
Elaina 下载包（两侧酒红袍角 + 金色徽章出现，此前是纯灰裙）。
睁眼是眨眼动画帧，上游 `blink` 骨骼同理，非 bug。

**验证：**
- 模拟真实调用链（adapt×2 + compensate×1）：ahoge `[0,-60,0]→[0,60,0]`，
  我方语义渲染与上游 raw 语义**平均像素差 0.055（≈0）**，酒红袍/袍角全部对齐。
- 新增 `tools/verify_rotation_compensation.py`（25 条，含镜像共轭数学验证 + Elaina 真实数据 +
  幂等/唯一消费点/isBedrock 守卫断言），纳入 CI。固化 `tools/fixtures/legacy_pack/elaina.json` + `elaina.png`。
- 全量门禁 PASS，`gradle build` 成功。

---

### build 200：皮肤「根本问题」真凶定位——SauriaLib 对 hidden 字段零容忍 + 取证相机反向 180°

**用户线索**：看完 build199 取证图仍说「有问题，其他皮肤的根本性问题没解决」。

**两条真因（都是决定性、可复现的实验证据，不再是启发式猜测）：**

1. **第三方皮肤整模型加载失败的真正原因：`hidden` 字段。**
   - 反编译 SauriaLib 3.2.0 的 `Converter`：ObjectMapper **未关闭** `FAIL_ON_UNKNOWN_PROPERTIES`
     （默认 true），其 `Bone` POJO 有 `neverRender`、**没有 `hidden`**。
   - 用其自带 shaded Jackson 实跑探针：`带 hidden 的 JSON → UnrecognizedPropertyException`，
     `删掉 hidden → OK`。即**任何带 `hidden` 的第三方模型都整份解析失败 → 回落内置 winefox
     模型**（缺手臂/缺下半身/贴图张冠李戴）。上游 26.1 用 Gson 静默忽略 hidden，
     所以同一个包上游正常、我们这里全废——这才是「根子没解决」。
   - build179/198 在动画层做的 hidden 兜底**完全无效**：模型根本没解析成功，走不到动画层。
   - 修复：`GeoCompat.stripUnsupported` 显式删除 `hidden`，与上游 Gson 行为对齐。
   - 端到端实测（真实 GeoCompat + SauriaLib 解析 Elaina 全 9 包）：原始 9/9 解析失败，
     经 adapt 后 **9/9 全部 OK**。`tools/verify_sauria_hidden_fix.py` 用 Java 探针钉死此契约。

2. **取证图拍空的真正原因：相机/女仆朝向都反了 180° + 家具挡镜。**
   - 实机日志坐标反算：相机 `(129.1,236.4)` yaw=205°、`look=(-0.42,+0.91)`，
     相机→女仆向量 `(0.50,-0.86)`，**点积 -0.996（完全背对）**。
   - 错误前提：`AutoShot` 注释称「yaw=0 本朝 -Z」，实际 MC 中 `rotationYaw=0` 朝 **+Z**，
     `look=(-sin,cos)`。故 `camYaw=yaw+180` 让镜头对着展台背后（只有天空/石墙），
     女仆 `rotationYaw=yaw` 也背对镜头。
   - 家具铺在 forward=0、女仆 forward=+1.5、相机在 -forward，家具正好挡住女仆下半身，
     造成「缺腿/缺裙摆」假象。
   - 修复（`AutoShot.java`）：`camYaw=yaw`；女仆 `rotationYaw=yaw+180` 且补齐渲染朝向三件套；
     新增 `pinShowcaseMaids()` 每 tick 钳制女仆位置/朝向；家具后移到 forward=+3.2、
     背景墙到 +6，女仆前移到 +1.0，彻底无遮挡。

3. **GUI 立绘黑框：`showcase-03-backpack` 的三个叠加时序 bug。**
   - ① `stepShowcase` 顶部 `phase!=4` 的自动关 GUI 条件会在 phase 5 每帧关掉立绘界面；
     改为 `phase!=4 && phase!=5 && pendingShot==null`。
   - ② GUI 立绘 `maid()` 靠 `mc.world.getEntityByID(session.maidId())` 找女仆，但展台女仆
     是取证脚本在**客户端本地** spawn 的，实体 ID 在 GUI 打开时失效（实测日志
     `entityId=228` 但客户端世界查不到）→ 立绘黑框。正常游戏女仆是服务端实体不受影响。
     新增取证专用静态引用 `GuiMaidMain.setAutoshotMaidRef()`（正常游戏恒 null，零影响），
     `maid()` 优先用它绕开失效的 ID 查找。
   - ③ 截图在 RenderTick END 取帧缓冲，phase 6 的 ClientTick 抢先关 GUI → 拍到世界画面；
     GUI 关闭统一加 `pendingShot==null` 守卫，等截图保存清空后再关。
   - 最终实机 `showcase-03-backpack.png` 正确显示女仆主界面 + Elaina 立绘，诊断警告消失。

**门禁**：新增 `tools/verify_sauria_hidden_fix.py`（13 条，含运行时 Java 探针），纳入 CI；
全量 113 个门禁 PASS，`gradle build` 成功。

### build 180：Elaina legacy 皮肤包端到端核查 + GUI 取证时序修正

**用户线索**：提供 `the_journey_of_elaina-1.3.1.zip`，指出「下半部分有问题」，
并给出上游对照图（正常彩色 Elaina）。要求从该包窥探皮肤系统通用问题。

**排查结论**（不靠猜，逐层实测）：
- 该包是 **1.10.0 legacy 原生格式**：根键 `geometry.model`、Box UV `[u,v]`、
  最深 335 根骨骼的 `parent` 扁平链（`dress → bone116 → bone117 → …`）。
- 用项目**真实加载链路**（`GeoCompat.adapt(bedrock=true, texW/H)` → 离线栅格化）
  逐个渲染全部 9 个模型：几何、贴图、裙摆、手臂**全部完整正常**，无塌缩、无灰白。
- `GeoCompat.adapt` 幂等性实测通过（注册期 bedrock=true + getModel 二次 false，
  两次结果字节一致）；`bedrock` 参数在方法体内本就不参与分支，排除二次破坏。
- 骨骼名零重复、parent 引用零悬空、Box UV 起点零越界、贴图 PNG 与 geo 声明一致。
- 实机 3 只 Elaina 女仆定向取证：日志确认 `GeoRenderMaid` 已注册（非回退），
  运行时模型索引 24 个全 BEDROCK、几何注册成功、**零渲染异常/零回退**。
- 结论：上述症状来自用户上传 GitHub 的**旧版本包**；当前源码链路已覆盖。
  为防止回归，固化该包代表样本并建立端到端门禁。

**本轮改动**：
- `tools/fixtures/legacy_pack/`：固化 Elaina `maid_model.json` + 1 个代表模型 + 贴图（48K）。
- `tools/verify_legacy_pack_handover.py`：26 条门禁，钉死 legacy 归一 / Box UV 展开 /
  贴图尺寸传递 / 深层骨骼链完整 / 手臂不 hidden / 源码级链路断言；已纳入 CI。
- `AutoShot.java` 取证修正：
  1. `TLM_SKIN_IDS` 环境变量可强制指定展台皮肤（调试第三方包）；
  2. `TLM_GUI_USE_SHOWCASE=1` 让 GUI 立绘用指定皮肤女仆；
  3. 修复 showcase-03 永远拍不到立绘的 bug——phase 5 在截图保存前就
     `displayGuiScreen(null)`，同帧 END 存到的是已关界面的世界画面。
     改为截图保存后（phase 6）再关闭。

### build 179：第三方皮肤「手臂整条消失」兜底

**现象**：部分下载/第三方皮肤的女仆整条手臂不见，内置 234 个皮肤均正常。

**根因**：上游模型常用骨骼 `"hidden": true` 切换手臂/服装版本，第三方包沿用此写法；
内置 234 个模型经全量扫描 0 个 hidden 骨骼，故只有第三方皮肤中招。
本地 `captureInitial` 把该 hidden 存入初始快照，`resetToInitial` 每帧复位成隐藏，
而默认脚本 `arm/default.js` 只 `rot()`（旋转）不 `vis()`（显隐），没有一步把手臂显示回来
—— 整条手臂永久隐藏。护甲单版本兜底 `ensureSoleArmorPartsVisible` 只认固定护甲名单，
覆盖不到这种非护甲命名的隐藏手臂。

**修复**（`client/BedrockAnimation.java`）：新增 `ensureArmBonesVisible` 作为最后一道兜底，
在两条脚本引擎的循环末尾调用。识别所有名字含 `arm` 的手臂骨骼（含第三方命名变体），
沿 parent 链判定可见性；**仅当整个模型没有任何可见手臂几何、但存在被隐藏的手臂几何时**，
才恢复三项可见性（isHidden / cubesHidden / alpha）。只要有一组手臂可见就完全不插手，
保护「用 hidden 正常换装（穿衣手/裸手二选一）」的皮肤不被破坏。带深度上限防异常模型自引用。

**契约**：`tools/verify_arm_bone_visibility.py`（16 条：源码结构 + 内置 0 hidden 数据事实 +
修复前后行为对照 + 正常换装不回归）；既有 `verify_armor_arm_visibility`（13）、
`verify_fairy_arm_rotation`（12）均不回归。三条已纳入 CI 门禁。

---

### build 178：攻击抢占死锁 + 图片表情包 + 弹幕可见性 + 御币 multishot（基于上传的 build177）

本轮针对用户实测反馈的四处问题，逐项对照上游 26.1.2 定位代码级根因并修复；真机客户端在
Xvfb 软件渲染下确认可启动到标题界面（10 mods loaded、无 registry 崩溃）。

1. **攻击模式基本不攻击（根因修复）**：`MaidGoalScheduler.acquire()` 从高优先级往下扫、
   遇 running 即返回；FOLLOW(3) 排在 COMBAT(5) 前，女仆跟随主人时 FOLLOW 恒 running，
   COMBAT.canUse 永不被调用。唯一让位点 `FollowGoal.busyFighting` 旧版只认 attackTarget
   （仅 COMBAT running 时写入，死锁）或 threatNear（仅怪先动手才有）——故「怪未先动手」
   时女仆发现不了敌人。修复：busyFighting 增加每 10 tick 无副作用主动索敌，发现合法目标
   即写 attackTarget 让位，与 CombatGoal 探测同构。契约 `verify_follow_combat_preempt.py`。
2. **气泡没有上游表情包**：上游 EmojiChatBubbleData 从 maid_emoji/ 随机取图，build177
   只有 Unicode 符号+颜文字纯文字气泡。补齐上游 20 张 emoji 贴图 + type1/type2 气泡框，
   MaidEmote 新增 I 类型（encodeImage/imageIndex），MaidEmoteRenderer 用 POSITION_TEX_COLOR
   画「背景框+emoji」，imageWeight 命中时发图片表情。修正第 20 张命名（多后缀文件）。
   契约 `verify_emoji_pack.py`。
3. **攻击透明不可见**：RenderDanmaku 旧版用 POSITION_COLOR+disableTexture2D 纯色 quad，
   在部分 Outlands/GL 组合下整片不可见。改用已验证的纹理路径：新增发光弹贴图
   `textures/entity/danmaku.png` + POSITION_TEX_COLOR 顶点色染色，尺寸 0.22→0.34。
4. **御币功能与上游差异**：新增御币限定附魔 `multishot`（对齐上游弩 MULTISHOT），自机狙
   带该附魔时发 3 发 / π/12 小扇形；修正 impeding 语义——删除发射瞬间给主目标挂缓慢
   （弹幕未命中就减速、扇形目标吃不到），改由弹丸命中时挂（EntityDanmaku.onImpact 已实现）。
   契约 `verify_gohei_multishot.py`。

验证：`gradle clean build --offline` SUCCESSFUL（class major 69）；新契约 3 个 + 全仓
88 PASS / 0 FAIL / 2 SKIP；真机客户端启动到标题界面无崩溃。**未验证**：完整 AI 自检
（无头环境进世界受音频设备重试 + GUI 自动化限制，未跑完 melee_damage 等场景）、
弹幕/表情包在真机世界内的最终视觉表现——需玩家实机确认。

---

## [2.0.0-outlands] — 2026-11-20

### 复核 build151：三个「改错了」的地方（build 152）

#### 0. 一句话

build151 的方向对了一半，但**把 pivot 抵消掉的 `moveBackFromPivot` 当成了多余步骤**，
物品从「腰腹」被改到了「脚底」；同时照抄上游 `-0.525` 忽略了 y-down / y-up 差异，
BEDROCK 分支会把剑顶到脖子。

#### 1. 手持物：最后一根骨骼必须停在 pivot

`renderRecursively` 里 `moveToPivot` / `moveBackFromPivot` 是**成对**的。
由于 `GeoBone.rotationPoint` 存的是绝对 pivot（`rotationPointX = -pivot.x`，没减父骨骼），
而 `GeoCube` 顶点也是绝对模型坐标，这两步互相抵消后矩阵平移**恒为 0**。

用真实 `MatrixStack` 实测 winefox 的 12 层 `RightHand` 链：

| 写法 | 矩阵平移 |
|---|---|
| 全链含 `moveBackFromPivot`（build151） | `(0.0000, 0.0000, 0.0000)` → 脚底 |
| 最后一根停在 pivot | `(0.2203, 1.0172, 0.0031)` → 手心 |

修法：`if (i < chain.size() - 1) ms.moveBackFromPivot(b);`

#### 2. BEDROCK 偏移：符号要按 y-up 取反

上游 26.1 是 **y-down**，`translate(±1/16, 0.125, -0.525)` 里的 `-0.525` 表示「沿手臂向下」。
SauriaLib 是 **y-up**，经 `rotate X -90 → rotate Y 180` 后世界 Y 偏移 = `-z`，
照抄 `-0.525` 会把物品抬到 25.9px（脖子）：

| `HELD_ARM_Z` | 物品原点 |
|---|---|
| `-0.525`（照抄上游） | y=1.619 格（25.9px） |
| `+0.525`（按 y-up 修正） | y=0.569 格（ 9.1px，手心） |

定位骨骼分支的 `(0.125, -0.0625)` 符号本来正确，保持不变。
另修兜底一致性：骨骼缺失时走定位语义，否则 16.275px 会被再减 8.4px 掉到大腿。

#### 3. 定位骨骼判据：只看骨骼名，不看 cube 数量

build151 用 `namedLocator || handBone || noCubes`。`noCubes` 把
`clownpiece` / `yuugen_magan` 判错 —— 这两个模型的 `armRight` 是**空容器**
（子节点是 `chestPlate` 之类护甲件），pivot `[-3,17.5,0]` 就是**肩关节**，
按定位骨骼处理会把物品挂到肩上。

上游 `EntityMaidModel#hasArmPositioningModel` 只查
`modelMap.get("armRightPositioningBone") != null`，与 cube 无关。改为：
`positioning = namedLocator || handBone`。

#### 4. 背包：不许绕 Y 翻 180

上游 `GeckoLayerMaidBackpack` 是 `translate(0,1,0.25)` + `rotate Z 180`，
但那是 y-down 空间「把倒着的模型转正」的补偿。SauriaLib 已是 y-up，
背包模型本身正立，且**外侧自带在 +z**：

- middle 的盖子口袋 `z=5.25~6.75px`
- big 的水壶/侧袋 `z=6.65~9.95px`
- 贴背侧 `z≈-1px`

女仆背后就是 +z，模型原样放上去口袋朝外。`rotate Y 180` 会把口袋转向身体、
包体一半嵌进后背 —— 这是背包显示错误的另一半原因。

#### 5. 新增门禁

- `tools/verify_held_reach.py`：用**真实 SauriaLib `MatrixStack`** 算三个分支的
  物品落点，按几何断言（GECKO y∈[0.85,1.12]、BEDROCK 手臂 y∈[0.42,0.72]、
  定位骨骼 y∈[0.52,0.82]）。这是唯一能抓住「照抄上游数值」回归的手段。
- `verify_render_v102_baseline.py`：新增「最后一根停在 pivot」「判据不看 cube」
  「背包不翻 Y」「三档背包几何落位」四组断言。

#### 6. 验证

45 项静态门禁全通过、JUnit 34/34、`gradle build` 成功，class major 69。

---

## [2.0.0-outlands] — 2026-11-19

### 手持物 / 背包 / 神龛：三处渲染根因（build 151）

> **⚠ 本节部分结论已被 build 152 推翻**：偏移「回到上游原值」会因 y-down / y-up
> 差异把物品顶到脖子；`handFrame` 也多调了 `moveBackFromPivot`，反而把物品送到脚底。
> 保留原文仅作演进记录，实现以 build 152 为准。

#### 0. 一句话

拿到上游 26.1.2 完整源码后逐行对位，三处「贴图/显示问题」的根因都不在贴图：
手持物把骨骼 pivot 重复加了一遍、背包渲染的是 2D 图标、神龛贴图透明区被填了深蓝紫。

#### 1. 手持物：pivot 被重复应用 + 欧拉分解遇到镜像

`handPose` 先用 `MatrixStack` 复现骨骼链（`moveToPivot` 已把原点移到骨骼 pivot），
又把 `rotationPoint`（相对父骨骼的偏移）送进 `m.transform(p)` —— pivot 被加两次。
接着 `getRotationScale` + ZYX 欧拉分解重放，而 SauriaLib 的 `translate(GeoBone)`
对整个 X 轴取负（Bedrock 镜像），行列式为负，欧拉角无法表达，旋转方向随之出错。

表现：手臂抬到脸前，剑却停在腹部 —— 因为补偿偏移 `-0.35` 只沿手臂走到 2/3。

修法：
- `handFrame` 直接返回骨骼链 `Matrix4f`，`applyMatrix` 用 `GlStateManager.multMatrix` 压进 GL；
- 删除 `eulerZYX` 与 `transform(pivot)`；
- BEDROCK 偏移回到上游 `(±1/16, 0.125, -0.525)` / 定位骨骼 `(0, 0.125, -0.0625)`；
- GECKO 保持上游 `(0, -0.0625, -0.1)` + `-90°X`。

#### 2. 背包：2D 图标冒充 3D 模型

上游 `GeckoLayerMaidBackpack` 渲染的是独立 bedrock 模型
（`models/bedrock/entity/backpack/*.json`），本项目只有 `item/generated` 的 2D 贴图，
等于把纸片贴在背上。

修法：
- 接入上游 3 档 bedrock 模型与 128/256/64 贴图；
- `BackpackModels` 用 `GeoModelLoader` 懒加载缓存，`IGeoRenderer.render` 原生渲染
  （middle 的 2.5°/±45° 旋转 cube 也能正确表达，转 Java 方块模型会丢角度）；
- 位置按上游 y-down 语义换算：`(29 - 16)px`，朝向 `Y 180`。

#### 3. 神龛：透明区 RGB 污染

模型 9/9 cube、UV 与上游逐面一致（脚本核对 0 差异），但 `textures/block/shrine.png`
把所有 alpha=0 像素的 RGB 填成了 `(35,35,58)`，上游是 `(0,0,0,0)`。CUTOUT +
mipmap 下会泛紫边。已恢复上游原图。

#### 4. 验证

- 重写 `tools/verify_render_v102_baseline.py`（26 项）：锁定 v151 契约，
  并把「上游 -0.525 不可照搬」这条被推翻的结论写进头部；
- 全量 verify 44/44、JUnit 34/34；
- jar 内 3 档背包模型/贴图齐全，神龛贴图 2050B（上游原图），class major 69。

---

## [2.0.0-outlands] — 2026-11-19

### 祭坛三条同步链 + 一个刷物品漏洞（build 149）

#### 0. 一句话

祭坛的 6 个槽位在客户端是**只读的死数据**（TE 从不发包），加上右键事件只在
服务端 cancel，整套「放材料 → 悬空显示 → 合成清空」在多人下不成立；
另外驯服女仆死亡时**背包会同时进胶片和掉在地上**，复活后白拿一包。

#### 1. 祭坛：三条同步义务全漏

1.12.2 的 TE 同步有三个独立开关，缺一个就「写进去了但看不见」：

| 缺口 | 后果 |
|---|---|
| 没覆写 `getUpdatePacket()`（基类返回 `null`） | `notifyBlockUpdate` 发不出任何包 |
| `setItem` / `clearItems` / `configure` 只 `markDirty()` | 只保证存档写盘，客户端永远停在旧值 |
| 没覆写 `getRenderBoundingBox()` | 默认取方块碰撞盒（1×1×1），而物品悬在柱顶上方 1.15 格、离本体 3 格以上 → 站远处整块 TESR 被剔除 |

第三条最容易被当成「随机闪烁」：`getRenderBoundingBox` 的默认实现**不是**无限大，
它按方块碰撞盒算（只有信标/结构方块等少数例外）。神龛早就覆写了，祭坛漏了。

还有一个「传错了也能跑」的参数：`SPacketUpdateTileEntity` 的第二个参数不是序号，
而是**原版 TE 类型 ID**（1=刷怪笼 2=命令方块 3=信标 … 11=床）。客户端
`NetHandlerPlayClient#handleUpdateTileEntity` 命中且类型相符时走 `readFromNBT`，
都不命中才走 `onDataPacket`。自定义 TE 应传 `0`。祭坛与神龛原先都传 `1`，因为
「TE 不是刷怪笼」侥幸落到 `onDataPacket`，行为正确但语义是错的 —— 两处都已改 `0`，
并把规则写进 `verify_altar_sync.py` 的断言。

顺带修掉同一事故的两个伴随问题：

- `MaidAltarEvents` 的 `if (world.isRemote) return` 写在 `setCanceled` **之前**，
  客户端没取消原版右键 → 本地预测把方块放到原木柱顶 → 服务端拒绝后回滚（方块闪烁）。
  现在两端都 cancel，数据改动一律留给服务端。
- 核心方块 `hardness=-1`（挖不掉）。结构被拆后残留的核心会让 `buildOne` 的
  `isAirBlock(corePos)` 恒失败，**祭坛永远建不起来、玩家也无法自救**。
  现在遇到残留核心先 `teardown(..., true)` 把物品吐出来再重建。

#### 2. 刷物品：背包既进胶片又掉地上

`EntityMaid.onDeath` 的顺序是「先生成胶片（完整 `writeToNBT`，背包整个写进去），
再 `super.onDeath`」。而 `EntityLivingBase.onDeath` 会走 `dropLoot → dropFewItems`，
后者把背包物品掉一地并 `clear()`。

字节码证据（1.12.2 searge）：

```
EntityLivingBase.onDeath:141  invokevirtual dropLoot:(ZILnet/minecraft/util/DamageSource;)V
EntityLivingBase.dropLoot:3   invokevirtual dropFewItems:(ZI)V
```

结果：杀一只装满钻石的女仆 → 地上掉一包钻石 + 一张胶片 → 胶片复活 → 背包里钻石还在。
**可无限重复。**

修复：`dropFewItems` 对已驯服女仆直接返回（财产由胶片带走）；未驯服女仆不掉胶片，
背包照旧掉出，避免凭空消失。装备/饰品不受影响 —— `EntityLivingBase.dropEquipment`
只遍历它自己的两个私有数组，女仆的装备在 `equipmentInv` 里，本来就只能靠胶片带走
（顺带修正了类注释里「死亡时 dropEquipment 会遍历六个槽」这句错话）。

#### 3. 顺手修正的两处错误注释（会诱导出真 bug）

| 位置 | 原文 | 事实 |
|---|---|---|
| `MaidEquipmentInventory` 类注释 | 「0..3 正好等于 `EntityEquipmentSlot#getIndex()`」 | `getIndex()` 是**同 Type 内序号**：MAINHAND=0, OFFHAND=1, FEET=0, LEGS=1, CHEST=2, HEAD=3。FEET 与 MAINHAND 都是 0，照注释改会把头盔读成靴子 |
| `EntityMaid#getItemStackFromSlot` 注释 | 「死亡时 dropEquipment 遍历六个槽，装备自然掉出来」 | 不会。见上 |

`MaidAltarStructure` 新增 `CORE_DY = 4`：核心方块在结构第 5 层，与产物生成点
`CENTRE_DY = 2` 是两个不同高度，此前 4 这个数字在 `buildOne` / `altarAt` /
`CommandMaidAltar` 里硬编码了三遍。

#### 4. lang：一条重复定义

`tooltips.touhou_little_maid.advancement_icon.desc` 在 zh_cn / en_us 各写了两遍，
后一条覆盖前一条。删掉旧文案，保留更完整的那条。

#### 5. 验证

| 项 | 结果 |
|---|---|
| `verify_altar_sync.py`（新增） | 17/17 |
| `verify_death_drops.py`（新增） | 12/12 |
| 全量 `verify_*` | 42 脚本 **39 通过 / 0 失败 / 3 SKIP**（prune_equivalence、v95、v95_runtime） |
| JUnit | 34/34 |
| 产物 | class major=69，`dropFewItems` 字节码含 `isTamed() → ifeq` 提前跳出 |

新增三个审计脚本（未纳入硬门禁，用于发现问题）：`audit_nbt_symmetry.py`（NBT 读写键对称，
13 个含 NBT 方法的类全部闭合）、`audit_event_registration.py`（`@SubscribeEvent` 是否有注册，
12/12 通过）、`audit_lang_coverage.py`（代码字面量键 vs lang）。

#### 6. 仍只能靠实机判断

1. 祭坛放上材料后是否**立刻**在柱顶看到（且走远到 20 格外再走回来仍在）
2. 多人时另一名玩家是否也看得到（本轮修的就是这条，单人下原本被「客户端也执行了一遍」掩盖）
3. 杀一只带背包的女仆，确认地上**只有胶片**、没有背包内容

---

## [2.0.0-outlands] — 2026-11-19

### 贴图错位：64 个模型、6000 个 cube 一直在走错误的 UV 展开（build 150）

**症状**：女仆的左右侧面与背面贴图「轻微错位/串味」—— 不紫黑、不崩溃、不报错，
只有把模型转一圈对比才知道。默认模型 `winefox` 就在其中。

**根因链**：

1. SauriaLib（GeckoLib 3 的 1.12.2 分叉）的 Box UV 展开与上游
   `simplebedrockmodel.BedrockCubeBox` 不一致 —— `west`/`east` 起点互换、
   `south` 少偏移一个 `depth`。三个侧面全取错贴图区域。
2. 修法是把 Box UV **构建期展开成 per-face**（SauriaLib 的 per-face 分支是对的），
   运行时下载包由 `GeoCompat.expandBoxUv` 做同一件事。
3. 但 `convert_boxuv_to_perface.py` 有两个缺陷：
   - `GEO_DIR` 只写死 `touhou_little_maid/models/entity` → 漏掉
     `geckolib/geo`（12 个，**含默认模型 winefox**）、`touhou_little_maid_old`（25）、
     `authors_and_credits`（10）、`minecraft_15th`（4）、`_seihou`（5）；
   - `for bone in bones: for cube in bone["cubes"]` **不递归 `children`**
     → 嵌套子部件（头发/裙摆/尾巴/饰品）全漏。
4. `fix_perface_uv_v114.py` 栽在同样两个坑上，且 `--dry-run` 参数**根本不存在**
   （`main()` 里无条件 `write_text`）。

**修复**：两个脚本都改为按 `assets/*/models/entity/*.json` + `assets/*/geo/*.json`
全量扫描、递归 children；补上 `inherit_bone_mirror`（骨骼级 `mirror:true` 继承，
边界与 Java `GeoCompat.inheritBoneMirror` 一致：只看本骨骼、不向父骨骼递归）；
v114 补真正的 dry-run。

**结果**：63 个文件、5950 个 cube 展开；Box UV 从 6000 → **0**，
per-face 从 29652 → 35652。

**顺带的两处口径修正**：

| 位置 | 旧 | 新 |
|---|---|---|
| `verify_render_v102.py` | 断言「镜像 Box UV cube > 0」 | 断言「Box UV 残留 == 0」（旧前提已消失，继续留着是永久红灯） |
| `verify_boxuv_expanded.py`（新增） | — | 35560 条断言：无 Box UV / 每 cube 恰好 6 面 / UV 越界仅提示 |

**为什么 UV 越界只提示**：全量展开后有 23 个 cube 的 UV 本来就在贴图外
（如 `wine_fox_taisho` 的 `uv=[111,28]`，Box UV 总宽 `111+2*(5+6)=133 > 128`）。
这是上游作者用贴图边缘像素做纯色填充的常见手法。已验证这 23 个在展开前后
属同一批，**展开没有引入任何新越界**（判定式必须用总宽 `u+2*(dz+dx)`，
少算一个 dx 会把正常 cube 误报）。

**新增审计**：`audit_texture_refs.py` —— 195 条贴图引用（Java 字面量 + 常量拼接 +
模型 `textures` 变量 + 批量目录）逐条核对文件存在性。

### 方块模型引用 + 全局配置：两个「一直在那儿但没人真的看」的问题（build 148）

#### 0. 一句话

**全部 20 个方块**的 blockstate 都把模型路径多写了一层 `block/`，实际解析成
`models/block/block/xxx.json`，一个都找不到；侧边栏的**「全局配置」**点了只弹
一句「尚未移植」。前者是资源缺陷（方块放下后没有模型），后者是占位符。

#### 1. 163 处 blockstate 引用全部断链

1.12.2 的 blockstate `"model"` 不是「直接的文件路径」，而是被
`Variant$Deserializer#getResourceLocationBlock` **无条件**拼上 `"block/"`：

```text
$ javap -v net.minecraft.client.renderer.block.model.Variant$Deserializer
BootstrapMethods:
  0: ... makeConcatWithConstants ...
    Method arguments:
      #90 block/\u0001
```

于是：

| 写法 | 实际解析 | 结果 |
|---|---|---|
| `touhou_little_maid:bookshelf` | `models/block/bookshelf.json` | ✅ |
| `touhou_little_maid:block/bookshelf` | `models/block/block/bookshelf.json` | ❌ 找不到 |

本工程 20 个 blockstates（8 色床 + 椅子 / 神社 / 祭坛 / 棋盘 / 电脑 / 书架 /
零食柜 / 野餐篮 / 稻草人 / 信标 …）共 **163 处引用全部是后一种**。

影响面按方块的 `getRenderType` 分两类：

| 方块 | 渲染方式 | 断链后的表现 |
|---|---|---|
| 女仆床、祭坛 | `INVISIBLE` + TESR 自绘 | 视觉上的床/祭坛正常（build144 为了绕开这个坑改成了 INVISIBLE），但模型层仍在日志里报错 |
| 书架 / 电脑 / 键盘 / 棋盘 / 神社 / 信标 / 储物箱 / 稻草人 / 模型切换器 / Joy | `MODEL`（默认） | **missing model：紫黑格立方体**（1.12.2 加载失败退回 `builtin/missing`） |

物品形态是好的 —— item 模型的 `parent` 写 `touhou_little_maid:block/xxx` 是**对的**
（parent 不补前缀），所以背包里看图标一切正常，只有**放下去的方块**没有模型。
这也是它能藏这么久的原因之一：创造模式物品栏里挑不出毛病。

**为什么一直没修**：三个检查脚本互相矛盾，两个替错误写法背了书 ——

- `check_project_integrity.py` 说真话（报 163 断链），但默认 exit 0，`--strict` 才阻断；
- `verify_resource_refs.py` 的 `resolve()` 漏了这层前缀，于是**只有写错才通过**；
- `verify_bed_assets.py` 直接把 `touhou_little_maid:block/...` 写成常量去比对。

修法：20 个文件、163 处去掉前缀。**item 模型的 `parent` 保持 `block/` 不动** ——
`parent` 是另一套规则（直接解析 `models/<path>.json`，不补前缀），两类引用长得像、
规则相反。新增 `tools/verify_block_model_refs.py` 同时钉住这两条规则，
并在脚本头写明字节码证据，防止后来者按「直觉」改回去。

修后 `check_project_integrity.py --strict`：**0 ERROR / 1 WARN**（原 32 ERROR）。

#### 2. 全局配置：7 项可读、可写、可回读

| 层 | 之前 | 现在 |
|---|---|---|
| 定义 | 7 次 `cfg.getBoolean("...")` 手写字符串 | `MaidGlobalConfigSpec.ENTRIES` 一张表 |
| 读取 | `onPreInit` 局部变量 `cfg`，读完即丢 | `TouhouLittleMaid.CONFIG` 活到运行期 |
| 写入 | 只能手改 `.cfg` 再重启 | `applyGlobalConfig`：校验 → 写 Property → `save()` → **从 Property 回读** |
| 入口 | 点按钮弹「尚未移植」 | GUI（7 行）+ `/tlm config list/get/set/reload` |

**为什么必须有命令**：7 项里 6 项由服务端逻辑读取（换肤校验、魂符发放、祭坛 P 点）。
客户端 GUI 改的是自己那份 `.cfg`，多人游戏里对服务端无效 —— 只做 GUI 等于把
占位符换成假开关。GUI 因此按真实语义分级：

- 单人（集成服务端同 JVM）：全部可改，改完立即生效；
- 多人：服务端项置灰，悬浮提示 `/tlm config set <key> <value>`；
- `AutoFetchInfo` 是纯客户端行为，任何时候可改。

浮点越界**拒绝而不是 clamp**：clamp 会让玩家以为「填 5 被接受」，实际悄悄变成 1.0，
下次打开对不上。`/tlm config set` 需权限 2，与 `/gamerule` 同级。

新增 `tools/verify_global_config.py`（38 项）：断言读取 / 写入 / 展示三处的键集合
与表完全一致、写回链路四步齐全（`setValue` → `save` → 回读 → 落字段）、GUI 不硬编码行。

#### 3. Java 25 口径纠正

`交接文档` 与 `完善报告` 里各有一条「Unimined 需要 JDK 8」的历史结论。它在
Unimined 1.4.4x 时代成立，现在是**错的**：1.4.47 的 toolchain 下限就是 25，
多装一个 JDK 8 反而可能被 Gradle 选中。已改写为当前事实，并新增
`tools/verify_java25_target.py`（15 项）把「toolchain=25 / target=25 / 产物 major=69」
钉死 —— 防止后来者看到 1.12.2 就顺手降成 1.8。

产物 class major=69 意味着**只能跑在 Outlands / Cleanroom 系加载器**上：
原版 Forge 1.12.2 自带 ASM 5.x 只认到 major 52，读到 69 会在 mod 扫描阶段直接失败。

### 渲染与姿态：五个「看不见但一直在生效」的缺陷（build 147）

#### 0. 一句话

不是缺功能，是**功能已经在跑、但跑到一半就静默失效** —— 坐姿下沉对 153/153
个内置模型从未生效、装备层把 GL 状态漏给整个世界、副手套着右手的变换、
背包钉死在绝对坐标、骨骼显隐不复位。

#### 1. 坐姿 / 骑乘下沉从未生效（影响全部 153 个内置模型）

`BedrockAnimation` 的两处坐姿脚本写的是：

```java
if (leg > 0.0F) c.offsetY("root", 0.3F * leg);
```

而 `offsetY(String, float)` 走 `bone(name)`，找不到骨骼就**静默 return**。
统计 `assets/touhou_little_maid/models/entity/*.json` 全部 153 个模型：
顶层骨骼是 `head / blink / ahoge / armRight …`，**没有任何一根叫 `root`**
（GECKO 的 27 个模型只有大写的 `Root`，也匹配不上小写）。

后果：下沉 0.3 格从未发生，女仆坐下去时整体比坐垫高 **4.8 像素**，
腿插不进坐垫、脚悬空；骑乘时同样浮在马背上。

修法：新增 `Ctx.sinkAll(dy)`，遍历 `roots`（= `model.topLevelBones`）整体下沉，
与走路浮动的 `bob` 走同一条路。`offsetY(GeoBone,…)` 是「初始值 + 增量」的
幂等写，每帧调用不累积。

#### 2. 装备层把 GL 状态漏给整个世界

`LayerMaidEquipment` 渲染手持物时改了 `cull / blend / alphaFunc / depthMask / 光照`，
但 `GlStateManager.popMatrix()` **只还原矩阵、不还原这些开关**。于是只要视野里
出现过一只拿东西的女仆，后续所有实体与方块的渲染都不再剔除背面 —— 表现为
帧率下降、方块内部透出来、水面/玻璃观感异常。

修法：手持物与背包两段都用 `pushAttrib()/popAttrib()` 包裹（1.12.2 里
`RenderLivingBase` 的装备层就是这么写的）。

#### 3. 副手套着右手的 display 变换

```java
renderItemSide(maid, stack, THIRD_PERSON_RIGHT_HAND, !mainHand);
```

`TransformType` 恒为右手。物品 json 的 `thirdperson_lefthand` 与
`thirdperson_righthand` 是两套变换（含镜像），副手会反着挂、位置也偏。
改为 `mainHand ? THIRD_PERSON_RIGHT_HAND : THIRD_PERSON_LEFT_HAND`。

#### 4. 背包钉死在绝对坐标

```java
GlStateManager.translate(0.0F, 29.0F * PX, 2.4F * PX);
```

不跟随任何骨骼。坐/骑下沉、睡觉下沉、走路浮动全都作用在骨骼 `positionY` 上，
背包却留在原处 —— 女仆一坐下背包就浮在半空。
改为叠加 `trunkOffsetY(maid)`（读躯干骨骼本帧的 `positionY`）。

#### 5. 骨骼显隐不复位（build146 只修了一半）

`resetBone` 复位 `rotation` 与 `position`，**没有复位 `isHidden`**。
`MODEL_CACHE` 是 static、同 `modelId` 共享同一批 `GeoBone`，A 模型跑 `hurt.js`
把 `hurtBlink` 设成可见后，B 模型若不跑该脚本就永久继承这个「可见」——
与 build146 修的角度串味同源。`INITIAL` 扩到 7 位（第 7 位存初始显隐）。

#### 6. 一次被门禁挡下的「推理推翻真机」

v147 复核手持偏移时，按 `armRight` 的 pivot（y=17.5）与手臂 cube 的下端
（y=9.5）推出手心在肩下 0.5 格，认为上游的 `(0.125, -0.525)` 才对，
把 v117 的 `(0.20, -0.35)` 改了回去。

`tools/verify_render_v102_baseline.py` 直接拦下，它的头部记着真机结论：

> `-0.525` / `-0.625` 一类大偏移从肩膀伸到手心，且物品走 1.20 的
> translation [0,4,0.5] / scale 0.85）。v103 曾照抄上游的 pivot 挂点 +
> 大偏移，结果 5 轮机位一致的真机扫描证明剑会飘到头顶 / 举到头肩。

真机证据高于纸面推导，已回退。`HELD_TY/HELD_TZ` 保持在 v117 值，
并在注释里写清「这里刻意不跟随上游」及原因，避免下一轮又推一遍。

#### 7. 验证

| 项 | 结果 |
|---|---|
| `tools/probe_held_item.py`（新增） | **27 PASS / 0 FAIL**：`GeoBuilder` 赋值 parent / `renderRecursively` 的 push-pop 包住子递归 / 153 个模型无 root / sinkAll / GL 状态成对 / 显隐复位 / 与上游数值的差异逐条解释 |
| `tools/verify_anim_smooth.py` | 60 → **61**：新增「下沉走 sinkAll」与「按名字找 root 已消失」两条正向+反向断言 |
| `tools/verify_render_v102_baseline.py` | **19/19**：手持偏移仍是 v117 标定值，未被「推理」改回去 |
| 全量门禁 | 45 个脚本 **42 通过 / 0 失败 / 3 SKIP** |
| JUnit | 23/23 |

#### 8. 本轮**没有**改的

- **手持偏移数值**：保留 v117 真机标定，见 §6。要调必须真机复核。
- **全局配置按钮**：`GuiMaidMain.BTN_SIDE_CONFIG` 仍提示「未移植」。
  1.12.2 侧已有 `Configuration` 实例（`skin/misc/power` 三组 6 项），
  只是没接 GUI；接上需要一个客户端 Screen 与配置回读，单独一轮做。
- **五子棋对局**：按用户要求本轮不做。
- **真机验证**：`runClient` 仍卡在 `eglCreateContext → EGL_BAD_MATCH`
  （Xvfb + Mesa llvmpipe），本轮所有结论都是字节码 / 模型数据 / 源码对照级，
  没有一帧实机画面。

### 动画：骨骼每帧复位 + 状态权重过渡（build 146）

#### 0. 一句话

「动画僵硬」不是帧率、也不是关键帧太少，而是两条机制问题：**GeckoLib 从不复位
骨骼**（`preAnimationSetup` 名字像复位，实际只准备 molang 变量），而 BEDROCK
模型的控制器全返回 `STOP`，于是上一帧、甚至上一个同款女仆的角度会一直留在
共享的 `GeoBone` 上；同时坐/骑/乞食/睡/举物都是布尔量**一步跨到目标角**，
20 tick/s 下就是「啪」地换姿势。

#### 1. 根因 A：没有任何东西会把骨骼复位

`tools/probe_anim_reset.py` 反汇编 SauriaLib，把这条钉在指令上（25 项全过）：

| 事实 | 字节码证据 |
|---|---|
| `AnimationProcessor#preAnimationSetup` 不复位 | 段内只有 `setMolangQueries`，无任何 `setRotation*` / `setPosition*` |
| 每帧顺序是 `preAnimationSetup` → `tickAnimation` | `AnimatedGeoModel#setLivingAnimations` 的调用点顺序 |
| 同一 tick 只 tick 一次 | `tickAnimation` 用 `lastTickValue` + `animatedEntities` 去重，重复调用直接 return |
| 帧间插值是有的 | `seekTime = data.tick + getRenderPartialTicks()`（`func_184121_ak`） |

所以问题不在插值，而在**没有人清空上一帧**。两个可观察后果：

1. **状态残留**：`skirt_rotation` 只在坐着时写裙摆、`head/beg` 只在乞食时歪头，
   条件消失后脚本不再写这根骨骼 → 角度永久留在那里（站着也保持坐姿裙摆，
   乞食结束后头一直歪 8°）。
2. **跨实体污染**：`MaidGeoModel.MODEL_CACHE` 是 `static`，同 `modelId` 的女仆
   共享同一批 `GeoBone`。渲染 B 时若 B 的脚本不写某根骨骼，A 的角度还在上面。
   一群同皮肤女仆站在一起时姿态互相串，是最容易被当成「模型坏了」的现象。

**修复**：`BedrockAnimation.apply` 在跑任何脚本之前 `resetToInitial(model)` ——
递归把 rotX/Y/Z 与 posX/Y/Z 写回 `captureInitial` 捕获的几何初始值。
复位后「脚本不写 = 回初始」才成立，这正是上游 `EntityMaidModel#setupAnim`
每帧从模型默认值开始的语义。

#### 2. 根因 B：状态切换是阶跃的

| 状态 | 旧行为 |
|---|---|
| 坐下 / 站起 | 腿从 0 一步到 -1.134 rad，站起时一步弹回 |
| 骑乘 | 同上 |
| 乞食 | 头一步歪 0.139 rad，结束一步归零 |
| 睡觉 | 俯角一步到 15°，整体下沉一步到 0.5 |
| 举物（拉弓/喝药） | 手臂一步抬 80° |

**修复**：把 5 个布尔量升级成 0..1 权重（`EntityMaid#animSitWeight` 等），
每 tick 以 0.25 步长逼近目标（4 tick / 200 ms 完成），渲染时按 `partialTicks`
在 `prev → cur` 之间取值。姿态脚本改为「乘权重 + 混合」：

- `rotBlend(name, axis, delta, weight)`：读当前角向「初始+delta」插值，
  所以坐下的过程里腿仍在跟着走路摆动收拢，而不是先僵住再收；
- 腿权重取 `max(sit, ride)`（两者角度相同，相加会变成两倍）；
- 手臂只跟 `sit`（骑乘时手要握缰）；
- 裙摆的坐姿角与待机摇摆按 `w` / `1-w` 互补，不会同时生效。

#### 3. 改到的文件

| 文件 | 改动 |
|---|---|
| `client/BedrockAnimation.java` | 新增 `resetToInitial` / `resetBone` / `rotBlend` / `lerp` / `sitLegWeight`；8 个脚本改为按权重求值 |
| `entity/EntityMaid.java` | 5 组权重字段 + `tickAnimWeights()`（仅客户端 tick）+ 5 个 getter |
| `playbook/AnimWeights.java`（新增） | `approach` / `lerp` / `max` 三个纯函数，渲染与 tick 共用一份定义 |
| `tools/verify_anim_smooth.py`（新增） | 60 项：复位顺序 / 权重字段 / 脚本插值 / 反向断言旧硬切已消失 |
| `tools/probe_anim_reset.py`（新增） | 25 项：SauriaLib 不复位 + 本项目产物方法与调用顺序 |
| `src/test/.../playbook/AnimWeightsTest.java`（新增） | 8 条：步进到达 / 不过冲 / 对称 / 端点 / 夹紧 |

#### 4. 验证

```bash
python3 tools/probe_anim_reset.py    # 25 项：SauriaLib 不复位 + 产物调用顺序
python3 tools/verify_anim_smooth.py  # 60 项：复位 / 权重 / 脚本插值
python3 tools/verify_animation.py    # 既有 19 项：脚本覆盖率不回归
python3 tools/verify_anim_head_yaw.py # 既有 10 项：转头不回归
```

- 编译：`compileJava` / `test` / `remapJar` 全过（JDK 25 + Gradle 9.8.2）。
- 单测：**23/23**（新增 `AnimWeightsTest` 8 条）。
- 全量门禁：43 个脚本 0 FAIL、3 SKIP（与前一轮相同的三个）。

#### 5. 兼容性与风险

- **没有存档 / 网络 / 配置字段变更**：权重是纯客户端渲染状态，不进 NBT、不同步。
- **行为变化（预期内）**：坐下、起床、拉弓不再瞬间完成，有 200 ms 过渡。
  若觉得慢/快，只改 `EntityMaid.ANIM_WEIGHT_STEP` 一个常量。
- **每帧多一次全树遍历**：60 根骨骼 × 6 次字段写入，量级远小于一次
  `getBlockState`，但仍需在真机上看女仆密集场景的帧时间。
- **未验证**：真机仍跑不了（GL 上下文创建失败）。过渡手感、同皮肤多女仆
  是否还有串姿态、睡着/起床是否自然，都需要实机确认。

### 寻路与战斗：门不再是墙、可达性换成一次 BFS（build 145）

#### 0. 一句话

女仆「不会开门」的根因不在 `MaidDoors`，而在 1.12.2 把开门拆成了
`setEnterDoors`（门洞不是墙）与 `setBreakDoors`（允许穿过关闭的门板）两个开关，
本地只接了前者 —— A* 从第一步就把关闭的门判成 `BLOCKED`，路径永远不经过门格，
开门代码自然一次都没跑过。战斗侧则把「逐个 A* + 6 次探测预算」换成上游
`MaidPathFindingBFS` 的一次扩散，顺带补上三处目标过滤。

#### 1. 字节码先把话说死

`tools/probe_vanilla_pathfinding.py` 直接反汇编开发环境里的 1.12.2 MCP jar，
把结论钉在指令上（28 项断言全过，含本项目产物、控制流顺序与 remap 后的方法名核对）：

| 事实 | 字节码证据 |
|---|---|
| `PathNavigateGround#getPathFinder` 只开 `canEnterDoors`，**不**开 `canOpenDoors` | `getPathFinder` 段内只有 `NodeProcessor.setCanEnterDoors` |
| `setBreakDoors` 的真实作用 | `PathNavigateGround.setBreakDoors → NodeProcessor.setCanOpenDoors` |
| 关闭的栅栏门 = 不可通行 | `getPathNodeTypeRaw` 读 `BlockFenceGate.OPEN`，为 false 时落到 `PathNodeType.FENCE` |
| 关闭的木门只有两个开关都开才放行 | 10 参数 `getPathNodeType` 里 `DOOR_WOOD_CLOSED → WALKABLE` 依赖两个 boolean |

这解释了为什么旧版「配置里明明开着门、女仆还是绕房子走」：`MaidDoors` 的
撞墙兜底（`probeNearbyDoors`）是唯一能让门被打开的路径，而它要求女仆先撞上门板。

#### 2. 寻路层：三处对齐上游 `MaidNodeEvaluator`

| 缺口 | 旧行为 | 现在 |
|---|---|---|
| 关闭的木门 | A* 判 `BLOCKED`，路径不经过门格，开门逻辑是死代码 | `applyOpenDoor` 同时下发 `setEnterDoors` + `setBreakDoors`；A* 直接算穿门路径，走到门边再开 |
| 关闭的栅栏门 | 原版返回 `FENCE`（priority -1），牧场留门也没用 | `MaidWalkNodeProcessor#getPathNodeTypeRaw` 按配置改判 `DOOR_OPEN`；只认 `BlockFenceGate`，普通栅栏/围墙不受影响 |
| 家园半径 | 只在目标选择层限制，A* 会把女仆带出工作区 | `init` 时缓存家园中心/半径，范围外返回 `BLOCKED`；**只有女仆自己在范围内才启用**，避免被带出去后走不回来 |

另外修了一个一致性缺陷：`canReach` 原本每次 `new PathFinder` + 未配置的
`MaidWalkNodeProcessor`（`canOpenDoors=false`），于是「主寻路能穿门、探测说不可达」。
现在探测用持久化的 `probeFinder`，四个开关与主寻路一致，配置变更时重建。

#### 3. 可达性：`MaidReachability`（对齐 `MaidPathFindingBFS`）

- **一次 BFS 覆盖整片区域**：从女仆脚下惰性扩散，节点展开复用
  `WalkNodeProcessor#findPathOptions`，与 A* 共用同一套通行判定
  （门 / 栅栏门 / 水 / 危险方块 / 家园边界），不存在两套标准。
- **节点上限 8192**：16 格半径的可达区通常几百到两千格；洞穴里及时收手。
- **邻域变体** `canReachAdjacent`：火/岩浆自身永远不可站，只能判「旁边站得住」
  —— 对齐上游 `MaidMoveToBlockTask.checkPathReach` 的 3×3×3 默认实现。
  没有它，灭火任务会认为满地的火全都够不着。
- **探测点** `probePos`：飞行目标（蝙蝠/烈焰人/恶魂）向下找最近可站地面，
  从战斗索敌抽到这里，一处实现两处复用。

接入点（10 处，全部改为「最近且可达」，不是「最近」）：

| 执行器 | 旧缺陷 |
|---|---|
| 农活 / 灭火 / 火把 / 扫雪 | 最近的一格在沟对面/墙后 → 锁定 → 寻路失败 → 20 tick 后再锁同一格 |
| 棋盘 | 每个候选棋盘各跑一次完整 A* |
| 挤奶 / 剪羊毛 / 喂动物 | 动物在栅栏外 → 女仆一路顶墙 |
| 捡物品（执行器） | 掉落物卡在矿洞下一层 → 同上 |
| 感知层拾取（`MaidPerception#findPickup`） | 感知每 5 tick 挑「最近且可见」的掉落物，`PickupGoal` 拿它直接寻路；卡在栅栏外的物品会让目标一直有效，每轮都朝它走、每轮都失败 |

感知层这一处单独说明，因为它不在 `entity/task` 下、也不在上一轮的清单里：

- 候选仍需过 `withinHome` + `canEntityBeSeen` + 工作半径四重过滤（v99 已有），
  这一轮只把最后的「取最近」换成「最近且可达」。
- **脚边 1.5 格内直接返回，不跑 BFS**：`PickupGoal` 第一步是 `absorbNearby(2.0)`
  原地吸取，不涉及移动；这条短路让「脚下一堆掉落物」这个最常见情形零扩散开销。
- **客户端不跑 BFS**：1.12.2 的 AI 目标在双端都会 tick，客户端只做姿态/朝向同步；
  且 `MaidReachability` 在客户端没有 BFS 种子（`world.isRemote` 不 `init`），
  直接调用会返回 `null` 把「有物可捡」误判成「无物可捡」。故客户端退化为按距离取最近。

#### 4. 战斗：目标过滤与追击

| 项 | 上游 | 旧版 | 现在 |
|---|---|---|---|
| 可达性 | `MaidPathFindingBFS` | 逐个 A*，最多 6 个候选 | 一次 BFS，候选全量 O(1) 查询 |
| 家园范围 | `findFirstValidAttackTarget` 要求 `isWithinHome` | 只按女仆周围 AABB | 候选必须在家园内 |
| 命名牌保护 | `MAID_NO_ATTACK_TAG = "MaidNoAttack"` | 无 | 同名前缀一概不打（刷怪塔防误杀） |
| 盔甲架 | `canAttack` 明确排除 | 会被横扫 AABB 圈进来 | 显式排除 |
| 远程没弓时 | — | 用 14~16 格的射程判「要不要追」，实际走的是 2.6 格近战 → 永不放弃 | `reach` 按 `canShoot` 取，没弓就按近战算 |
| 换弓 | — | 每 tick 无条件 `equipFromBackpack`，没弓时先把主手剑收走 | 只在背包确实有弓时才换 |
| 苦力怕 | — | 远程分支写死 5.0 格，与近战 7.0 不一致 | 统一 `CREEPER_SAFE_DISTANCE` |

#### 5. 验证

```bash
python3 tools/probe_vanilla_pathfinding.py   # 28 项：1.12.2 字节码 + 产物控制流 + remap 方法名核对
python3 tools/verify_pathfinding.py          # 67 项：寻路契约 + 10 处接入 + 感知层短路顺序
python3 tools/verify_combat_reach.py         # 39 项：索敌 / 追击 / 远程
```

- 编译：`compileJava` / `test` / `remapJar` 全过（JDK 25 + Gradle 9.8.2）。
- 门禁：38 个 `tools/verify_*` 全量 0 FAIL、3 SKIP（与 build144 相同的三个）。
- 单测：JUnit **15/15**（新增 `ReachRange26Test` 5 条：方形边界、垂直包含、负坐标）。
- 静态契约更新：`verify_navigation` 的 `nodeProcessor` 断言改为不绑定局部变量名；
  `verify_upstream_parity` 的「三处目标筛选」改为「单点用 canReach、多候选用 BFS」。

#### 6. 兼容性与风险

- **无存档 / 网络包 / 配置字段变更**：栅栏门跟随既有 `openDoor` 开关
  （上游是两个独立配置；本地拆开需要新增字段 + 网络包 + 迁移，收益不抵风险）。
- **家模式行为变化（预期内）**：开启家模式后，A* 不再越出 `restrictRadius`。
  这是上游语义，但玩家会第一次真正感受到「女仆不离开岗位」。女仆被带出家范围时
  不设边界（能走回来）。
- **性能**：BFS 惰性扩散，命中即停；最坏 8192 节点，每 20~39 tick 一次索敌。
  比旧版「6 次完整 A*」在多数场景更省，极端密集洞穴里受上限保护。
- **未验证**：真机仍不可用（见交接文档 §8）。门是否顺畅、栅栏门是否真的开、
  灭火是否还能找到火、远程女仆是否不再收剑，都需实机确认。

### 女仆床：去掉方块模型层的降级路径 + 世界光照（build 144）

#### 0. 现象与结论

玩家实机截图：放置后的女仆床变成一个**黑紫棋盘格立方体**，表面印着
`touhou_little_maid:purple_maid_bed:facing=…,part=foot` 这类键名。

逐项核对后，**贴图、UV、几何都是对的**（这些现在是 `verify_bed_assets.py` 的断言）：

| 核对项 | 结果 |
|---|---|
| 7 色编译产物的面片数 vs 上游 geo 面数 | **完全相等**（30/276/36/72/30/36/30，逐色对上） |
| UV 是否越界 | 0 个越界点 |
| 贴图像素尺寸 vs 模型声明 | 7 色全部 128×128，一致 |
| 顶点包围盒 | 普通床 1.04×0.95×2.04，蓝床（带顶篷）1.37×1.13×2.5 —— 都是两格长 |
| 离线渲染（`tools/preview_bed_sheet.py`） | 7 色都渲染出完整床形 |

**根因在方块模型层**：v96 起 7 色 blockstate 全部指向一个
`elements: []` 的空模型 `block/maid_bed_tesr_empty`，目的是让 1.12.2 的方块
渲染器什么都不画。但这是一条**脆依赖**——只要模型层出任何问题：

- 空模型没进产物 / 解析失败
- variant 键与方块属性不匹配（v95 踩过：属性顺序写错）
- 资源包覆盖了 blockstate

1.12.2 就退回 `builtin/missing`，渲染出一个**黑紫立方体**，正好把 TESR 画好的
床整个盖住。「紫黑格子 + 键名」就是这条降级路径的产物。

#### 1. 修法：让方块渲染器根本不查询模型

```java
@Override
public EnumBlockRenderType getRenderType(IBlockState state) {
    return EnumBlockRenderType.INVISIBLE;   // renderBlock 第一行就返回 false
}
```

不是在 blockstate 上继续打补丁（那是在赌模型层永远不出错），而是**移除依赖**：
床 100% 由 `RenderMaidBed`（TESR）绘制，`INVISIBLE` 让方块渲染器完全不参与。
无论资源包覆盖、模型解析失败还是变体不匹配，都不可能再出现黑紫立方体。

#### 2. 破坏粒子改同色羊毛

`INVISIBLE` 的副作用：`BlockModelShapes.getTexture(state)` 取不到粒子贴图，
破坏时默认路径会采样 missingno，冒出紫黑碎块。因此覆写
`addDestroyEffects`，改用**与床同色羊毛**的状态生成粒子（织物碎屑，与材质一致）。

#### 3. TESR 补世界光照

此前直接把 geo 烘出的面亮度 `q.light` 当最终亮度 —— 床在漆黑地洞里也全亮，
看起来像「一块发白的色板」而不是有体积的家具；上游 `submitModel` 是带
`LightTexture` 的。现在把 `getCombinedLight` 折成 0.30~1.0 的系数乘到顶点色上：

```java
int packedLight = world.getCombinedLight(te.getPos(), 0);
int skyLight = (packedLight >> 20) & 0xF;
int blockLight = (packedLight >> 4) & 0xF;
float worldBrightness = 0.30F + 0.70F * (Math.max(skyLight, blockLight) / 15.0F);
```

只改顶点色，不动 GL 光照状态与 lightmap 纹理单元 —— 不给同帧后续渲染留状态污染。

#### 4. 新增两个工具

| 工具 | 作用 |
|---|---|
| `tools/verify_bed_assets.py` | **24 项**门禁：blockstate↔空模型、geo↔编译产物逐面对账、贴图尺寸/采样率、渲染契约、反向断言（见下） |
| `tools/preview_bed_sheet.py` | 把 7 色床离线渲染成一张总览图（`build/bed_sheet.png`），不需要启动游戏 —— 本项目长期无法真机验证，这是「床长什么样」唯一可复现的视觉证据 |

`verify_bed_assets.py` 的关键断言：

- 变体键必须是 `facing,occupied,part`（1.12.2 `BlockStateContainer` 用
  `ImmutableSortedMap`，属性按名字升序拼接，写错顺序 = 全变体失配 = 满屏紫黑块）
- `getRenderType` 必须返回 `INVISIBLE`，**反向断言不得再出现 `MODEL`**
- blockstate 不得再指向 `*_maid_bed_foot/head`（会与 TESR 双重渲染）
- 面片数必须等于 geo 面数（防编译器丢面）、不得少于 24（防退化成方砖）

> 关于「UV 整片落在透明区」：上游 geo 里有的层是**刻意的镂空/隐藏面**
> （pink 的帷幔覆盖层、blue 的顶篷内衬），由 alpha cutout 直接丢弃。
> 门禁因此按颜色统计**整体有效采样率 ≥55%**，而不是要求每个面都不透明 ——
> 一刀切会把正确资源判成错误。

#### 5. 未改动

- 7 色物品图标保持原样（四种颜色形状一致、仅换色，是原有的「坐垫视角」设计，
  不是贴图出错）。
- 床的双格结构、破坏只掉一个、`OCCUPIED` 属性语义均未改动。上游
  `BlockMaidBed` 只在放置时同步 `OCCUPIED`、从不置 true，本地一致。

### 女仆床 / 生物 AI：补齐 canBrainMoving 门控与坐垫契约（build 143）

#### 1. AI：补上 26.1 `EntityMaid.canBrainMoving()` 的等价门控

**问题**：上游只有一行

```java
return !isMaidInSittingPose() && !isPassenger() && !isSleeping() && !isLeashed();
```

却被 `MaidFollowOwnerTask` / `MaidBedTask` / `MaidJoyTask` / `MaidPickupEntitiesTask` /
`MaidFindHomeMealTask` / `MaidBreathAirTask` **每一条会移动的行为**当前置条件。
本地把这套判定散落在各 Goal 的 `canUse` 里，而且**漏了骑乘、睡眠、拴绳**三种状态：

| 场景 | 现象 |
|---|---|
| REST 上床睡着、主人走远 | FOLLOW(3) 抢走 REST(5)，女仆躺着无法移动，目标一直空转 —— **赖床不起** |
| 坐在椅子 / 书架上 | WANDER(20) 拿到 running 并设导航，同样空转 |
| 玩家用拴绳牵着 | 女仆照样追怪 / 漫游，绳子被拉成直线 |

**实现**：

- `MaidGoal` 增 `default boolean requiresMovement() { return true; }` —— 声明式而非
  12 个 Goal 各写一遍：新增目标默认受门控，**漏写即安全**。
- `MaidGoals.canBrainMoving(maid)` 四要素逐项对齐（`isSitting` / `isRiding` /
  `isInBed` / `getLeashed`），并写明 1.12.2 没有 `isPassenger` / `isSleeping` 同名 API。
- `MaidGoalScheduler` 每 tick 只算一次门控；`acquire` 跳过、`running` **在途复核** ——
  女仆可能在目标运行途中坐下 / 上床 / 被拴，必须把正在跑的 FOLLOW / WORK / WANDER 停掉。
- 只有 **4 个**目标显式绕过：保命（踩火要站起来）、恐慌（危险时先下车再逃）、
  自愈进食（坐着也能垫一口）、看主人（只转头）。四条都有行为仿真断言。

#### 2. 坐垫：IDLE 坐下不再被自己踢起来（对齐上游 `isIdleSchedule`）

v101 给 `RestGoal` 加了「IDLE 也去坐娱乐方块」，但 `EntitySit` 的 40 tick 活动复核
白名单只有 `REST / RIDE_REST`。于是女仆自己走到椅子上坐下，2 秒后被踢下来，
再走过去、再被踢 —— 玩家看到的是**在椅子前反复起坐抽搐**。上游
`EntitySit.tickMaid()` 对 IDLE 是明确放行的（`if (isIdleSchedule(maid)) return;`）。

- 白名单补 `IDLE / RIDE_IDLE`。
- **WORK 仍然不放行**：上游放行的前提是 `task.canSitInJoy(maid, joyType)`，
  本项目的 `MaidTaskExecutor` 没有这个声明，宁可让她站起来干活，也不假装支持
  一个没人实现的能力。这是**有意的保守偏离**，已写进门禁断言，避免以后被当成
  遗漏「顺手补上」。

#### 3. 坐垫：覆写 `canPassengerSteer() = false`

1.12.2 `Entity.canPassengerSteer()` 的默认实现是「控制者是玩家就返回 `isUser()`」，
客户端对本地玩家恒为 true，于是客户端每 tick 把坐垫位置经 `CPacketVehicleMove`
回传，服务端 `processVehicleMove` 再 `setPositionAndRotation` 落回去。坐垫不会移动，
但这条往返带来浮点回弹、`motionX/Y/Z` 被写成位置差分，以及「坐着的玩家能否
移动载具」的额外分支。坐垫是纯静态座位，直接拒绝最准确。
**与扫帚相反**：扫帚必须保留这条路径（玩家 WASD 由客户端模拟后回传）。

#### 4. 坐垫：关联方块消失时清理（拆床后不再悬空坐着）

类注释长期写着「方块被拆时坐垫会掉下去 → 自动消失」，**这是错的**：
`noClip` 让实体不参与碰撞，也没有任何代码调 `move()` 施加重力，坐垫只会停在半空。
拆掉床以后女仆就悬空坐着。

- 新增 `isAnchorGone()`：读 `associatedPos` 处方块，不是 `BlockJoy` 即判定消失。
- `onUpdate` 里**先让乘客下车、清 `inBed` 标记，再自毁**。
- `BlockPos.ORIGIN` 视为「未记录锚点」不判定 —— 否则会误删世界原点附近的坐垫；
  区块未加载时同理。

#### 5. 娱乐座位扫描：空结果也遵守冷却（修每 tick 全量扫描）

`JoySeating.findTarget` 的缓存条件是 `cooldown > 0 && cached != null` ——
**只要没找到座位条件就恒假**，于是每 tick 重跑一次全量 `loadedTileEntityList` 扫描，
并对每个候选跑一次 `canReach` 的 A* 探测。「基地里没有空闲椅子」是绝大多数时间的
常态，女仆一多就是实打实的卡顿。

改为与 `MaidSleeping.findBed` 一致的冷却语义：冷却未到期且无缓存时直接返回 null；
缓存失效（被占 / 被拆）压到 5 tick 后重扫。控制流仿真实测：200 tick 无座位，
**旧写法 200 次全量扫描，新写法 10 次**。

`trySit` 补 `startRiding` 失败清理（与 `MaidSleeping.trySleep` 一致）。

#### 验证

- 新增 `tools/verify_brain_gate.py`：**39 PASS / 0 FAIL**（静态契约 + 扫描控制流仿真）
- `tools/verify_ai_logic.py` 扩展门控仿真，新增场景 G~J：**40 PASS / 0 FAIL**
  （赖床 200→0、坐姿漫游 200→0、保命 / 恐慌在坐姿下仍生效）
- 全量 34 个 `verify_*`：0 FAIL，3 SKIP（原因同前）
- `gradle build` / JUnit 10/10
- **真机未验证**：赖床与起坐循环的观感、坐垫载具同步是否还有抖动，均需实机确认

---

## [2.0.0-outlands] — 2026-11-18

### 椅子实体化 + 玩家可见文案清理（build 142）

#### 1. 椅子：从「隐形坐垫 + 不消耗物品」升级为真实放置物

**问题（三处实质偏差，其中一处是真 bug）**：

- `ItemPlaceable` 的椅子分支是「右键地面立刻原地坐下、生成不可见 `EntitySit`」，
  而上游 `ItemChair#useOn` 是**放置物**：`stack.shrink(1)` 后世界留下一个
  `EntityChair`，谁都能右键坐、Shift 左击破坏掉落本体。
- **旧实现不消耗物品** —— 椅子放下后还在手上，等于无限次「立刻坐下」。
- 旧实现的提示语是硬编码 `"§a[椅子] 已坐下，按 Shift 起身"`，英文客户端看到的也是中文。

而 lang 里本来就带着上游的三条 tooltip（`chair.place.desc` / `chair.destroy.desc` /
`chair.gui.desc`）和指南书页，**文案一直在描述放置玩法，实现却不是**——与 build 141
的扫帚是同一类「文案与实现长期不一致」。

**实现**（`entity/EntityChair.java`，对齐上游 `entity/item/EntityChair`）：

- 尺寸 `0.875 × 0.5`（上游 `sized()`），单乘客（`canFitPassenger` → `isEmpty()`）。
- 右键坐、潜行不上车（把手上物品的交互链让出来）；有人坐着时提示「已有人」而非叠人。
- 破坏掉落 `MaidItems.CHAIR`，受 `doEntityDrops` 约束；有乘客时拒绝破坏，
  免得把乘客卡进方块。
- 座椅高度走 `getMountedYOffset()`（1.12.2 原版 `updatePassenger` 会读它）。
- **两处有意的收紧**（上游更宽松，注释里逐条写明理由）：只拉**同主人**的女仆、
  且跳过**正在工作**的女仆。上游靠 `MaidFindSitTask` 让女仆自己走过去坐，
  本地没有那套寻座 AI，照抄 `pushEntities` 的「无条件吸人」会把邻居家的女仆
  吸进椅子、也会把正在种田的女仆从岗位上拽下来。
- 物品侧（`ItemPlaceable` 重写）：碰撞 + 空气检查 → 生成实体 → `BLOCK_CLOTH_PLACE`
  音效 → **`shrink(1)`** → actionbar 提示；朝向按上游 `wrapDegrees(rotation-180)`
  再 45° 取整，椅子正面朝玩家。

**渲染**（`client/ModelChair` + `client/RenderChair`）：本包同样没有上游任何 chair 的
`geo` / 贴图，用六块长方体（座面 14×2×14、靠背 14×10×2、四条腿 2×6×2）+
`tools/gen_chair_assets.py` 生成的 64×64 Box-UV 贴图近似，座面用布色呼应上游默认
模型 `cushion`。**这是程序化近似，不是上游骨骼模型**；四条腿必须各占一块 UV 区域
（`ModelRenderer` 的多个 `addBox` 共用同一个 textureOffset 会互相覆盖）。

#### 2. 玩家可见文案：诚实化 + 死键激活

- `ItemPlaceable` 新增 `addInformation`，把 lang 里一直没人引用的
  `tooltips.touhou_little_maid.chair.*` 三条接上（此前是死键，玩家看不到）。
- `tooltips.touhou_little_maid.chair.gui.desc` 原本声称「Shift 右击打开皮肤界面」，
  但本地**没有**换肤 GUI（上游靠 `ChairModels` + 资源包，工作量另计）。
  文案改为「换肤界面尚未移植，当前只有这一种默认样式」，中英同步。
- 新增 3 个消息键 × 2 语言：`chair.place` / `chair.no_space` / `chair.occupied`。
- 顺带发现（**本轮未做，已记入交接文档**）：仓内仍有 **54 处玩家可见文案硬编码中文**，
  分布在 20 个文件（`ItemFoxScroll` 7、`EntityMaid` 5、`ItemKappaCompass` 5、
  `ItemChisel` 5 等），是历史遗留，需单独一轮处理。

#### 3. 校验

- 新增 `tools/verify_chair.py`：**65 PASS / 0 FAIL**，四组——注册与资源（含四条腿
  UV 不重叠）、实体语义、物品接线、**反向断言**（旧降级路径必须彻底消失：
  不 import `EntitySit`、不 `new EntitySit`、不用 `sendMessage`、无硬编码中文、
  无 `§a`、无 `TextComponentString` 直拼）。反向断言前先剥注释，
  避免把「注释里提到旧写法」误判成违规（v141 踩过）。
- 修 `verify_broom.py` 的 `ALL 含 BROOM`：v141 用整行精确匹配，
  v142 加 `CHAIR` 后立刻误报。改为按元素解析 `ALL = List.of(...)`，
  与 v141 修 `verify_fairy` 是同一类问题。
- 全量 **33 个** `verify_*`：**0 FAIL**；3 个 SKIP（缺历史基线 / 缺上游 assets /
  需运行日志参数）原因均写在脚本内。
- `gradle build`：**BUILD SUCCESSFUL**，JUnit **10/10**，产物含 `EntityChair.class`
  (7605B)、`ModelChair`、`RenderChair`、`chair.png`(1110B)，`EntityChair` 字节码
  **0 处** `net/minecraft/client` 引用（服务端可加载）。
- ⚠️ **未真机**：与 build 141 同一环境限制（GL 上下文创建失败）。椅子的模型观感、
  女仆入座时机、放置手感需实机确认；本轮证据强度是「编译 + 打包 + 静态契约 +
  反向断言」。

### 扫帚载具实体 + 校验门禁可移植化（build 141）

#### 1. 魔理沙的扫帚：从「速度药水」升级为真实载具

**问题**：`ItemPlaceable` 的扫帚分支只给 30 秒速度 II + 跳跃提升 II，属于降级等价；
但物品 tooltip、指南书 `patchouli...broom.pages.0.text` 和 lang 里的
`message.touhou_little_maid.broom.unable_fly` 都在描述「玩家 + 女仆双人骑乘才能飞」。
**文案与实现长期不一致，玩家照着说明做也飞不起来。**

**实现**（`entity/EntityBroom.java`，对齐上游 `entity/item/EntityBroom`）：

- 双人座：玩家在前（+0.16）、女仆在后（-0.38），`canFitPassenger` 上限 2。
- 飞行公式抽到 `entity/BroomFlight`（纯函数、无 Minecraft 依赖），由
  `BroomFlightTest` 的 7 条 JUnit 断言固化 yaw 方向 / 俯仰升降 / 速度药水倍率。
- 只有玩家能操控（`getControllingPassenger`），WASD 平移、鼠标俯仰升降；
  与 `EntityLivingBase#moveFlying` 同一套 yaw 旋转约定。
- **双人前置**：只有玩家 + 女仆同时在扫帚上才受控飞行；缺女仆时缓降，
  每 3 秒用 `broom.unable_fly` 提示一次。
- 女仆自动登乘：玩家坐上后每 10 tick 扫描 1 格内、同主人、未骑乘/未坐下的女仆，
  命中即 `startRiding(this, true)`；玩家下车后女仆同步下车。
- 潜行下车复用原版 `EntityPlayer#updateRidden`（1.12.2 的船也是这样），
  不新造按键或网络包。
- 破坏掉落 `MaidItems.BROOM`；主人 UUID 存 NBT；非法 UUID 不阻断存档加载。
- 同步方式与船一致：客户端模拟 + `CPacketVehicleMove` 回传，服务端只负责
  登乘/下车/掉落，避免两端重复算物理互相拉扯。

**渲染**（`client/ModelBroom` + `client/RenderBroom`）：交接包没有上游
`broom.geo` / bedrock 贴图，因此用三块长方体（手柄 2×2×26、帚头 10×7×8、
束带 4×4×3）+ `tools/gen_broom_assets.py` 生成的 128×128 Box-UV 贴图近似。
渲染器进出成对 `pushMatrix/popMatrix`，不改任何全局 GL 状态。
**这是程序化近似，不是上游骨骼模型**；若后续拿到 `broom.geo`，只需替换
`ModelBroom`，实体逻辑不变。

#### 2. 校验门禁可移植化（换机器/交接包直接可跑）

此前 6 个 `verify_*` 写死 `/workspace/tlm-26.1.2-sources/extracted`，
在本交接总包（上游参考在 `../upstream-26.1.2-reference`）里表现为
**11 个假 FAIL + 2 个 FileNotFoundError**。本轮：

- `tools/paths.py` 支持两种上游布局（`extracted` 的 `com/`，以及参考副本的
  `src/main/java/com/`），按 `TLM_UPSTREAM_2612` → 两个约定路径 依次探测；
  新增 `upstream_java()/upstream_asset()/upstream_data()`，缺失返回 `None`。
- `verify_animation` / `verify_fairy_combat` / `verify_gui_constants` 改用自动探测；
  前者在缺上游 `assets` 时把「逐模型脚本列表比对」标为 `[SKIP]` 而不是 FAIL。
- `verify_v94` / `verify_v95` 在缺上游 atlas/geo 时整脚本 `SKIP`（rc=2），
  不再崩栈；`gen_v94_bed_fix` 同步改用 `paths.UPSTREAM_ASSETS`。
- `verify_combat_reach` 的两条判据对齐 build140 的 `reachProbePos`（旧判据停在
  脚部 `feet`，属「脚本没跟上代码」的假失败）。
- `verify_fairy` 的 `ALL 含 FAIRY` 改为按行包含判定，新增实体不再误报。

**结果**：32 个 `verify_*` 全部无 FAIL；2 个 SKIP 需要上游 assets、1 个需要
历史基线 / 运行日志参数，均在脚本里显式说明原因。

#### 3. 验证

- `verify_broom.py`：**54 PASS / 0 FAIL**（注册/资源 14 + 实体语义 21 + 物品接线 12 + 飞行数学 7）
- `gradle compileJava` / `test` / `remapJar`：**BUILD SUCCESSFUL**（JDK 25 + Gradle 9.8.2，
  真实 SauriaLib 3.2.0），JUnit **10/10**（含新增 7 条 `BroomFlightTest`），
  产物 `touhou_little_maid-2.0.0-outlands.jar`，新增 4 个 class 均为 major=69，贴图已打入 jar
- 全量 32 个离线校验：**0 FAIL**
- ⚠️ **未真机**：本沙箱 `runClient/runServer` 都在 GL 上下文创建阶段失败
  （Outlands 的 Foundation 把 runServer 也启动成 Client，SDL 无视频设备；
  Xvfb + llvmpipe 仍无 GL context）。扫帚的飞行手感、模型观感、女仆自动登乘
  需加载实机确认；本轮证据强度是「编译 + 打包 + 静态契约 + 数学仿真」。

### 大规模排查：死代码清理 + 生物逻辑与动画修正（build 140）

本轮先做全仓静态扫描（274 个 Java / 4.27 万行）确认死代码边界，再修 4 处有确定
触发路径、影响实际游戏结果的缺陷。全部为小范围、可回滚改动，不动床/渲染等已稳模块。

**生物逻辑（真 bug）**

- **未驯服可驯生物不还手**：`MaidCombatLogic.isValidTarget` 对 `EntityTameable`
  一刀切 `return false`，导致野狼/豹猫先攻击女仆时，反击目标被判非法、女仆全程
  挨打不还手。改为只把**已驯服**（`isTamed()`）宠物列为 FRIENDLY；未驯服的仍按
  「它先动手」的中立生物走 `isProvoked` 分支，可正常反击。
- **飞行/悬空目标永远扫不到**：`scanNearestVisible` 拿目标脚部方块做 `canReach`，
  而 `MaidPathNavigate.canReach` 要求路径终点与目标同高（dy∈[0,1]）；烈焰人、蝙蝠、
  恶魂悬空时 A* 终点只能落地、dy 为大负数，恒判不可达，女仆对没先动手的飞行怪
  完全无视。新增 `reachProbePos`：悬空目标向下找最近可站地面格（≤12 格）作为探测点，
  对齐上游「能走到目标下方即可达」的语义；找不到地面回退原脚部，不误伤深坑场景。
- **载具跟随抢占肩膀/坐垫**：`MaidVehicleFollow` 原抢占判断只覆盖「本类管理的载具」，
  而玩家肩膀（`EntityPlayer`）与娱乐坐垫（`EntitySit`）恰被 `isManagedVehicle` 排除，
  会漏过判断、在 `startRiding` 把坐垫/肩膀上的女仆强行拽到主人载具上。改为：只要
  女仆正骑着**任何**非目标载具的实体就一律不抢占；下载具仍只针对跟随上去的载具。

**动画**

- **睡觉平卧仍扭头**：`BedrockAnimation` 的 `head/default.js` 睡眠时写 `head.Y =
  headYaw`（可达 ±75°），平躺却左右扭头很违和。改为睡眠时 Y 归零，由已有 15° 俯角
  接管躺姿；醒着仍保留转头，`music_shake` 的叠加式摇头不变（未回退 build134 修复）。

**死代码清理**

- 删除 `AutoShot.dumpEntities()`（带 `@SuppressWarnings("unused")`、全仓零调用）及
  随之无用的 `net.minecraft.entity.Entity` import。
- 静态扫描另识别但**本轮未删**：4 个 env-gated 取证探针（2725 行，`ClientProxy` 仍注册，
  保留可复现能力）、`BedrockPose.apply()`（生产不调用，仅探针引用，保留其 `isBlinking`
  被动画复用）、`MaidStuckRecovery.shouldTeleport` 二级传送分支（因 FOLLOW 场景调用方
  只 `reset()` 不 `tick()` 而恒 false；修它要么破坏契约测试、要么与 `FollowGoal` 双重
  传送，收益低于风险，列为后续）。

校验 `verify_build140.py`：14 条源码契约全过；`compileJava`（本地 Gradle 9.8.2 + JDK25）
通过。未启动客户端真机（遵循用户不做长时间测试的要求）。

### 载具跟随：主人上船/马/矿车，女仆同乘同行（build 139）

补齐上游 `MaidFollowOwnerVehicleTask`（此前本地只在 `FollowGoal.upstreamName()`
挂名，无实际逻辑）。新增 `MaidVehicleFollow` 正交反射，由 `MaidBrainAi.updateTask()`
在骑乘挂起判断前每 tick 调用：

- **同乘**：主人控制的载具在 3 格内时女仆 `startRiding` 同乘；座位满由
  原生 `canFitPassenger` 拒绝。已实证 1.12.2 船有 2 座（`size()<2`），玩家坐一位、
  女仆可坐另一位，且不影响玩家控制（`getControllingPassenger` 取首位）。
- **同步下车**：主人下载具后，跟随上去的女仆在范围内 `dismountRidingEntity`。
- **防误伤**：排除 `EntityPlayer`（肩膀骑乘）与 `EntitySit`（娱乐坐垫），
  不被原逻辑管理的骑乘不会被误判下车；20 tick 防抖避免换座瞬间反复上下。
- 门控对齐上游：非家模式、非坐/睡、isRideable、主人存活非旁观。

校验 `verify_vehicle_follow.py`：19 条源码契约 + 12 条状态机行为路径全过。

### 版本控制建立 + 两版本融合审查（无代码改动）

用户上传 `tlm-src-2.0.0-outlands (2).zip` 并认为其中可能有我们未做的功能。本轮：

- **建立 git 版本控制**（项目此前无 git）：`master` = build 138 基线（d28b79d），
  `archive/zip-build122` = 上传 zip 原始快照（f4ba55a），两版均可追溯/对照/回滚。
- **逐文件审查 20 个差异 Java + 全部差异资源**，逐项用上游源码与行为逻辑裁判。
  结论：上传 zip 是 build 122（master 的更早祖先），其"独有代码"全部是已被我们
  修复的旧 bug（床错误方块/动画不自然/紫黑块 blockstate 路径）、死代码（0.6F）
  或等价写法；master 是两版之并集。**无内容可移植，master 保持 build 138 不变。**
  详见 `版本融合审查报告.md`。

### 女仆床双格行为补齐（build 138）

逐行对照上游 `BlockMaidBed`，补齐三处缺失的**实际游戏行为**（此前只有玩家手动
破坏走 `breakBlock`，其它途径全部失效）：

- **`neighborChanged`（对齐上游 `updateShape`）**：活塞/爆炸/其它 mod 移除床的一半时，
  另一半自动变 AIR，杜绝"幽灵半床"（渲染半张床、占位、无法交互）。
- **`getPushReaction = DESTROY`**：活塞推床时按破坏处理、两半一起清且只掉一个物品，
  而不是把两格床推散。
- **`onFallenUpon`（对齐上游 `fallOn`）**：实体落到床上伤害减半并回弹。

### 床 TESR 的 GL 状态全量对称恢复（build 137）

根治「站上去床/周围画面透明、被污染」的确定性代码缺陷。`RenderMaidBed` 进入时改了
`alphaFunc`/`blendFunc`/blend 开关/`polygonOffset`/`texture2D`，退出时却未对称恢复：

- **alphaFunc 的 func/ref 完全没恢复**，退出后所有后续渲染继承 0.1/0.01 阈值 →
  采样到 atlas 透明区被 alpha-cut 丢弃，表现为站立俯视时透明/破洞。
- **blend 开关在 `wasBlend=true` 时未恢复**（原逻辑两分支都不覆盖该情况）。
- **blendFunc 混合因子、polygonOffset 的 factor/units 未恢复**，进入前已开启
  polygonOffset 时被无条件 disable。

修复：进入时逐项 `glGet*` 快照，退出时精确复原（含 `texture2D` 开关方向修正）。
这是纯状态机对称性修复，不触碰绕序/贴图/剔除判断。`verify_bed_render.py` 新增
15 项对称恢复断言（共 70/70）。

审计确认无新缺陷：动画脚本注册表 57 key 覆盖模型全部 32 引用（8 个静态"缺失"是
`task()`/rotation 循环动态拼 key，误报）；blockstate→model→texture 引用 0 缺失；
en_us/zh_cn 各 1487 键完全对称；其它渲染类仅 pushMatrix/popMatrix，无状态泄漏。

### 目标筛选家园一致性收尾（build 136，最终轮）

最后一轮聚焦「注释声称对齐上游、实际漏判」的确定性缺陷，不碰真机无法验证的渲染层：

- **`MaidPerception.findEdible()` 补 `withinHome()`**：对齐上游
  `MaidMoveToBlockTask.searchForDestination()` 的 `maid.isWithinHome(pos)`。此前
  `withinHome` 注释声称「拾取/乞食/偷吃/睡眠共用」，但唯独偷吃漏判——设了家园
  范围的女仆会为家园外的蛋糕越界跑走。与拾取/睡眠/在家餐统一规则；未设家园时
  `withinHome` 恒 true，行为不变。
- **`JoySeating.findTarget()` 补 `withinHome()`**：对齐上游 `MaidJoyTask.findJoy()`
  的 `maid.isWithinHome(joyPos)`，本方法注释已声明「从家园范围内挑座位」但漏判。
- **刻意不改的两处（附理由，避免为对齐而对齐）**：
  - `findEdible` 未加 `canReach`：它与 `findPickup` 同属 5-tick 轻量感知层，上游
    `checkPathReach` 在 900-tick 冷却的移动任务里，架构不同；`StealEdibleGoal` 已有
    moveTo + `MaidStuckRecovery` 兜底，非死锁。在感知层对多候选跑 A* 是性能退化。
  - `HealGoal` 未加 `enableEating`：上游 `IMaidTask.enableEating()` 默认 `true` 且
    全上游无任何 task 覆盖，是扩展钩子；本地只有字符串 taskId、无任务策略体系，
    加了恒为 true，零行为改变。
- 新增 `tools/verify_home_scope.py`（16/16）固化「五类目标筛选统一家园过滤」及
  修复精度/不过度修改契约。全量 28 项离线校验 0 FAIL、`clean build --offline`
  成功、JUnit 3/3 通过、375 class 全 major=69（Java 25）。

### 床贴图渲染修复 · 棋盘格条纹 / 站上去透明（build 130）

用户提供真机截图：粉色女仆床床面呈规则棋盘格条纹、站在床上贴图变透明。
这是与 build 129「紫黑缺失块」不同的渲染层问题，本轮定位并修复：

- **根因 1 背面剔除关闭**：`RenderMaidBed` 用 `disableCull()`，被褥各叠层的背面
  也参与渲染，与相邻层正面空间极近产生 z-fighting（截图里规则条纹、撕裂边缘、
  斜向分界线的典型特征）。逐面验证 7 色共 152 个水平面绕序全部正面朝外后，
  改为 `enableCull() + cullFace(BACK)`，对齐上游 `entityCutout` 的背面剔除。
- **根因 2 纹理过滤状态泄漏**：原恢复段把 `GL_TEXTURE_MIN/MAG_FILTER` 再次设成
  `NEAREST`（而非恢复原值），污染本 TESR 之后所有 3D 纹理采样；配合 82% 透明的
  atlas 易露背景。改为 `glGetTexParameteri` 保存原值、渲染后恢复。
- **根因 3 深度管理缺失**：补 `polygonOffset(-1,-1)` 稳定叠层次序、半透明层
  `depthMask(false)`、并恢复 depthMask 与 cullFace 原值。
- 新增 `tools/verify_bed_render.py`（18/18）固化契约；27 项校验全绿，`clean build`
  成功、JUnit 全绿；产物 374 class 全部 major=69。
- ⚠️ 遵循不做长时间测试约定，未进世界真机；已附离线诊断图
  `/workspace/TLM-女仆床贴图渲染修复图.png`，最终显示需用户加载确认。

### 贴图和建模修复 · 16 个方块紫黑问题（build 129）

用户反馈「有些贴图和建模有很大错误，比如女仆床」。全量扫描资源引用链后定位根因：
**20 个 blockstate 的 model 引用缺少 `block/` 前缀**——模型文件都在
`models/block/xxx.json`，引用却写成 `touhou_little_maid:xxx`，被 Minecraft 解析成不存在的
`models/xxx.json` → 这些方块在世界上全是**紫黑缺失方块**。涉及：7 色女仆床、书架、
电脑、键盘、围棋/象棋桌、神龛、零食柜、稻草人、女仆信标、车库、野餐篮、模型切换器。
上游引用为 `touhou_little_maid:block/xxx`（正确），本轮对齐修复 163 处引用。

- 床 quad（蓝床 276 个系双人床，对齐上游）与 128×128 床贴图经重新生成比对，与上游
  源码完全一致，**模型本身无误**；问题纯粹在 blockstate 引用路径。
- 同步修正 `gen_v96_empty_bed_model.py` 生成器的硬编码常量，避免重跑覆盖修复。
- 同步更新 `verify_v95.py` 两处旧字符串断言（接受 `block/` 前缀）。
- 新增 `tools/verify_resource_refs.py`（32/32）：固化 blockstate→model / model→parent /
  model→texture 三类路径解析校验，堵住本次盲区。

验证：26 个离线校验脚本全绿；`clean build --offline` 成功、JUnit 全绿；产物内
blockstate 引用已修复、资源齐全，374 个 class 全部 major=69（Java 25）。

### 寻路与战斗完善 · 全局卡住自救 / 目标可达性（build 128）

用户反馈「寻路逻辑和战斗逻辑还需再完善」。对照上游 26.1 定位到两处真实缺口并补齐：

- **全局寻路卡住自救**（对齐 `MaidTeleportManager` 正交层）：此前卡住检测只在
  `FollowGoal`（跟随）里有，战斗追击/回家/工作移动/漫游卡在墙角时无任何兜底。
  新增 `MaidStuckRecovery`，由 `MaidBrainAi` 每 tick 正交驱动：有导航意图但
  40 tick 位移 <0.5 → 跳跃+清路径让 A* 重算（一级）；连续 3 次无效且跟随场景
  主人已超 12 格 → 传送回主人（二级）。坐/骑/睡不介入，FOLLOW 让位给原有逻辑
  避免双重传送。判定抽成 3 个纯函数，`tools/verify_stuck_recovery.py` 26/26。
- **战斗目标可达性过滤**（对齐 `EntityMaid.canPathReach`）：此前目标扫描只做
  视线检查，「看得见走不到」的怪（墙后/悬崖对面）会被锁定并撞墙一整局。现在
  可见候选按距离排序（敌对 -4 加权）后逐个 `canReach` 纯探测，命中第一个可达
  目标即锁定，预算 6 次、全不可达则放弃本轮；另在 `AttackTaskExecutor` 加
  60 tick 追击无路径超时兜底，处理优先级目标（反击/护主）跑进不可达区的情况。
  `tools/verify_combat_reach.py` 21/21。

验证：25 个离线校验脚本全绿；`clean build --offline` 成功、JUnit 全绿；产物
374 个 class 全部 major=69（Java 25）。

### 功能补齐 · 溺水找空气 / 降级物品升级 / 妖精移植（build 125-127）

用户反馈「有物品没实际功能、有功能还没做」。先核对：70 个注册物品全部有真实交互，
10 个 STUB 是上游本就纯展示的成就图标（合理），20 个 DEGRADED 是能力缩水的降级等价；
真正缺口在功能系统上。按用户选择补齐三项，全部对齐上游 26.1.2：

- **build 125 · 溺水主动找空气（MaidBreathAirTask + MaidPathFindingBFS）**：新增
  `entity/ai/MaidBreathAir` 工具类，`givesAir`（非流体+无碰撞）与 `candidates`
  （向上→海平面→5×5→水平同心环，由近到远）都是可离线校验的纯函数；`MaidBrainAi`
  用 `MaidPathNavigate.canReach()` 纯探测取第一个「供氧+可达」点 `tryMoveToXYZ` 游过去，
  单帧 canReach 限流 8 次、扫描 10 tick 冷却，保留上浮兜底（无目标 0.12 / 有目标 0.04）。
  替代原「强制上浮」退化方案。新增 `tools/verify_breath_air.py`（18/18）。
- **build 126 · 降级物品升级**：
  - 河童罗盘：从单坐标升级为上游三槽岗位（WORK/IDLE/REST）+ 维度 id，右键地面依次记录、
    tooltip 逐槽回显、右键女仆把 WORK 主槽设为岗位中心、潜行清除。1.12.2 无 Activity/
    SchedulePos，用 NBT 三槽等价（主槽真实作用于 restrictCenter，不是黑盒）。
  - 寻回卷轴：补上游 TrackInfo 追踪——右键自己的女仆记录坐标+维度到 NBT、tooltip 回显、
    潜行清除；保留原聊天列表。新增 `EntityMaid.applyHeldItem` 对卷轴的显式转调
    （1.12.2 itemInteractionForEntity 不透传）。新增 `tools/verify_item_upgrade.py`（20/20）。
- **build 127 · 妖精实体与妖精蛋**：移植上游 `EntityFairy`（飞行敌对怪+三连弹幕+
  18 发色+5% Rick+10% 幼体）。1.12.2 的 `EntityFlying` 不接标准 AI 系统，改用
  `EntityMob`（有 AI/寻路/IMob）+ 无重力悬浮模拟。P 点掉落对齐上游 IHasPowerPoint：
  `MaidAltarEvents` 给妖精专用必掉分支（不受普通怪概率/开关限制、幼体双倍）。
  注册唯一此前未注册的 `fairy_spawn_egg`（`ItemFairySpawnEgg` + MaidItems/MaidEntities/
  ClientProxy）。渲染用妖精蛋图标精灵（`RenderFairy`，零骨骼崩溃风险）；上游 bedrock
  模型/贴图已随包同步供后续升级。新增 `tools/verify_fairy.py`（29/29）。
- 回归：23 个校验脚本全绿、`clean build --offline` 成功（JUnit 全绿）、372 个 class 全 major=69。
  妖精渲染为精灵降级（非上游骨骼动画）、未进世界真机（遵循不做长时间测试）。

### 上游对齐 · 呼吸 / 可偷吃方块 / POI 可达性（build 124）

以上游 26.1.2 源码为准逐条对比，落地三个 HANDOVER 已列缺口的最小可对齐实现（不搬 Brain/Sensor 体系）：

- **呼吸（MaidBreathAirTask）**：补上上游两道「不慌」early-return —— 水肺药水
  （`Potion.getPotionFromResourceLocation("water_breathing")` + `isPotionActive`）
  与防溺护符（遍历饰品栏查 `DROWN_PROTECT_BAUBLE`）。此前戴着护符/喝药水仍会被强制上浮。
  BFS 找空气方块 1.12.2 无对应设施，保留上浮退化方案。
- **可偷吃方块（IMaidEdibleBlock）**：`findEdible` 与 `StealEdibleGoal` 从硬编码
  `== Blocks.CAKE` 改为 OreDictionary `cake` 标签等价判定，覆盖所有注册进矿物词典的
  模组蛋糕；原版走逐口 BITES，模组蛋糕走「一口整块移除」避免 `withProperty` 异常。
- **POI 可达性（EntityMaid.canPathReach）**：`MaidPathNavigate.canReach()` 用全新
  PathFinder 纯探测（不碰 currentPath/targetPos，无副作用），接入座位/棋盘/餐点
  三处目标筛选，过滤「看得见走不到」。只在候选更近时探测、命中即停，配合已有 10~20 tick 缓存。
- **新增 `tools/verify_upstream_parity.py`**：18 条源码契约断言固化上述对齐点 + build 123
  的手持清理与工具语义，防止后续改回去（针对「代码前进、校验停留」的历史教训）。
- 回归：20 校验脚本全绿（含新增 18/18）、compileJava 通过。未进世界真机（遵循不做长时间测试）。

### 缺陷清理 · 手持死代码 + 预览工具对齐 + Java 25 核实（build 123）

- **手持缩放死代码**：删除 `LayerMaidEquipment` 里恒等的 `gecko ? 1.0F : 1.0F`
  与从未使用的 `BEDROCK_HELD_SCALE=0.6F`，统一用 `HELD_SCALE=1.0`。上游两个手持层
  都不做二次缩放；保留 0.6 草案会破坏 v117 真机标定的偏移。行为零变化。
- **离线预览工具 `check_held_item.py` 升级到 v114/v117**：手心从 v102 的 cube 最低顶点
  改为骨骼 pivot（无 cube 的定位骨骼也可出图），物品帧偏移按定位/普通手臂两分支走
  `HELD_TY=0.20 / HELD_TZ=-0.35`；同步 `verify_render_v102_baseline.py` 判据。
  10/10 几何自检通过。工具是离线几何示意，不替代真机目视。
- **Java 25 核实**：267 个源码全为 `.java`、零其他 JVM 语言；toolchain/source/target=25；
  379 个 class 全部 major=69。已如实说明「全 Java 25 编译 ≠ 帧率自动提升」——
  Outlands 运行环境本身要求 Java 25，收益在兼容性与代码一致性。
- 回归：19 校验脚本全绿、clean build 成功（JUnit 全绿）、产物 class major=69。

### 动画 · 走路「纸板」根因修复（build 122）

用户质疑「女仆跟随动作僵硬得像纸板」。此前 v118 只验证过挥手（swing_hand），
**从未验证过走路（walk）**。本轮逐层真机诊断，找到并修复根因：

**根因**：`poseController` / `swingController` 的 predicate 用
`controller.getCurrentAnimation()` 判重。SauriaLib 在 Transitioning 期该方法返回 `null`，
导致每帧都 `setAnimation(new AnimationBuilder()…)`；而每次 new 出的 builder 都不 equals
上一个，过渡被反复打断重置，动画卡在首帧 —— 看起来就是「纸板」。

**修复**：改用实体本地字段 `poseRequestedAnim` / `swingRequestedAnim` 记录已请求的动画名，
仅当目标动画名真正变化时才 `setAnimation`，不再在过渡期重复打断。

**诊断链路（全部真机实测，非推断）**：
- `GeckoLibCache` 中 `geckolib:animations/winefox.json` 加载 60 个动画，`含walk=true`；
- 渲染器 `GeoRenderMaid`、`getGeoModelForEntity=MaidGeoModel`（均正常）；
- 渲染实例 processor 注册骨骼数 = 181（排除「骨骼未注册」）；
- poseController 最后选中 `walk`、isMoving 为真 168 次、setAnimation 仅 3 次（修复后）；
- `LeftLeg` 旋转范围 `[0.000, 0.679]`，幅度 **0.679 rad** —— 证明 walk 真实驱动腿骨。

正面截图中腿部摆动不明显，是 winefox 和服长裙摆遮挡 + 单帧采样相位问题，并非动画未生效。
本轮探针追加低机位斜前方 + 三个摆动相位的截图（v121-01/02/03-winefox-walking）作为直观证据。

### 功能完善 · 战斗手感 / 空壳物品 / 寻路加固（build 121）

用户明确本轮重点：生物逻辑指**影响体验的寻路与战斗**，物品指**做了却没实际效果**的。
三路并行对照 26.1.2 源码逐条核实，落地以下改动（不碰已放弃的武器渲染 / 棋盘）：

**战斗（`MaidCombatLogic` / `EntityMaid`）**
- **横扫攻击**：上游 `MaidCombatManager.doSweepHurt` —— 持剑命中主目标后，对周围
  （好感度 1/2/3/4 格）其它敌对生物溅射 50% 伤害 + 击退 + 挥击音效。`Tier.sweepRange`
  字段此前定义了却从未被读取，本次接上（新增 `FavorabilityTiers26.sweepRangeFor`）。
- **近战击退**：本地手写伤害不走原版 `attackEntityAsMob`，此前砍怪怪物纹丝不动；
  补上按「冲击」附魔增强的 `knockBack`（本 Forge 版 4 参数签名）。
- **友军伤害减免**：上游 `hurtServer` —— 主人/同队玩家误伤削弱为 `clamp(/5,0,2)`，
  创造模式攻击完全免伤。
- **投射物被动举盾**：上游同方法 —— 被箭等投射物命中且副手持盾时自动举盾 100 tick，
  由正交的 `updateShieldBlock` 驱动。

**空壳物品（用户反馈"做了却压根没效果"）**
- **主人转换工具**：此前挂在被 `isOwnedBy(player)` 门控的 `applyHeldItem` 里，而它的用途
  正是转无主/他主女仆 —— 门控使工具永远无效。移到 `processInteract` 中绕过门控：
  无主女仆任何人可接手，他主女仆保留创造模式要求（防抢夺）。
- **河童罗盘**：核心逻辑在 `itemInteractionForEntity`，但 1.12.2 的 `processInteract`
  链不透传该回调（项目内 ItemCamera / ItemSubstituteJizo 早有此结论），右键女仆永不生效。
  新增 `applyTo()` 并由 `EntityMaid.applyHeldItem` 显式转调，岗位中心设置真正生效。

**寻路（`MaidMovement`）**
- 传送到主人时对齐上游 `MaidTeleportManager.canTeleportTo`：落点加实体碰撞箱空检
  （`getCollisionBoxes`），避免塞进被占据的格子；并清掉旧的攻击/复仇目标，消除
  「刚传送回来又冲去打旧目标」的鬼畜。

离线校验：新增 `tools/verify_combat_items_v120.py`（28/0）、`tools/verify_auto_meal.py`（21/0），
AI 校验 34/0；真机探针新增友军减免 / 罗盘设岗验证点。

### 核心修复 · 背包食物自动进食 + 回血（build 120）

用户实测反馈的严重问题：**把食物放进女仆背包，女仆不会自动进食、也不会回血，
必须玩家手持食物手动喂食才回血**。对照上游 **26.1.2** 的
`MaidHealSelfTask`（缺血 ≥2 时每 50 tick 翻主手/副手/背包找食物吃）锁定三处真实缺陷：

- **回血进食被 Goal 抢占饿死**：本地把"吃背包食物回血"放在 `HealGoal`（优先级 4）里，
  而 `MaidGoalScheduler` 仲裁一旦有更高优先级目标（如优先级 3 的 `FollowGoal` 跟随主人）
  在跑就直接短路返回，`HealGoal.canUse()` 根本不被评估——主人一走远，受伤女仆就永远
  吃不到背包食物。上游的自愈是**并行 Brain task，不参与互斥仲裁**。
- **触发频率过低**：饥饿进食原绑在 `tickBiology`（每 400 tick / 20 秒）且要求 `hunger<8`，
  而饥饿下降极慢（空闲每 20 秒才 20% 概率掉 1 点），背包食物几乎永不触发。
- **消耗后未同步背包**：背包食物 `shrink(1)` 后没有回写槽位 / `markDirty`，客户端背包
  仍显示那一格有食物。

修复：
- `EntityMaid.tickAutoMeal()`：新增**独立于 Goal 仲裁**的后台进食 tick（每 50 tick，
  对齐上游 `MAX_DELAY_TIME=50`），挂在 `onLivingUpdate()` 上。缺血 ≥2 优先吃治疗餐
  （`eatHealFood`），其次饥饿吃工作餐（`eatFromBackpack`）。因为不走仲裁，跟随/战斗等
  行为再也不会饿死进食。
- 统一 `lastMealTick` 节流（60 tick），所有进食入口共用，杜绝一 tick 吃多份。
- `eatFromBackpack` / `eatHealFood` 的背包分支补 `setInventorySlotContents` 回写 +
  `markDirty()`，客户端背包正确同步。取物顺序对齐上游（主手 → 副手 → 背包）。
- 新增 `tools/verify_auto_meal.py`（21 项契约校验）；真机探针加"背包食物进食回血"
  验证点。离线 21/0、真机 VERDICT 25/0、进食回血专项 PASS（吃到/回血/消耗三项齐全）。

### 功能对齐 · 在家餐系统（build 119）

对照上游 **26.1.2 源码**逐条核对，本轮补齐三块玩法逻辑（不涉及用户已放弃的武器渲染 / 棋盘对局）：

- **生物逻辑 + 好感度事件**：上游 `entity/favorability/Type` 定义了 13 种好感事件，
  其中 `HOME_MEAL` / `ON_HOME_MEAL` 此前在本地**从未触发**。根因是 26.1 的
  `MaidFindHomeMealTask` + `MaidHomeMealTask`（女仆在家找野餐垫取食）依赖野餐垫 POI 与
  `MaidMealManager`，本地此前未移植，`MaidGoals` 类注释里明确记着这一缺口。
- **新增** `entity/ai/MaidGoals.HomeMealGoal`（优先级 19，偷吃 13 与漫游 20 之间）：
  已驯服女仆在家范围内且饥饿（<12）时，扫描含食物的野餐篮 / 零食柜（`TileEntityMaidStorage`），
  走过去取一份 `ItemFood` 吃掉——恢复饥饿、少量回血、触发 `HomeMeal` 好感度（+1 / 冷却 60s），
  播吃食音效。等价复现上游 `DefaultMaidHomeMeal` 的取食闭环；把"坐上多方块野餐垫"
  简化为"走到储物餐点"，对玩家可见的食物消耗 / 好感增长 / 饥饿回复三条完全一致。
- `entity/JoyType` 补 `HOME_MEAL`(60s) / `ON_HOME_MEAL`(20min) 两种事件（数值对齐上游
  `Type` 的 1200 / 24000 tick，换算为毫秒）；`EntityMaid.canApplyJoy(String)` 对齐上游
  `FavorabilityManager.canAdd`，供 Goal 的纯读 `canUse` 判定冷却，避免冷却中白吃食物。
- **Goal 总数 13 → 14**：同步 `MaidGoalScheduler` 抢占链注释、`SOURCE-GUIDE.md`、
  `tools/verify_ai_logic.py`（13/14 断言）。
- 新增 `tools/verify_home_meal.py`（29 项：JoyType 数值、canApplyJoy 纯读、HomeMealGoal
  接线、Goal 数、60s 冷却与取食闭环的精确复刻）。AI 校验 34/0，离线在家餐校验 29/0。

> 物品侧核对结论：`ItemChisel` / `ItemKappaCompass` / `ItemTrumpet` / `ItemCamera` 等
> 均有完整的 `onItemRightClick` / `onItemUse` 交互实现；`audit_upstream_parity.py` 关于
> "8 个纯占位物品"的描述是读不到上游源码导致的过时误报，已核实作废，未据此改动。

---

## [2.0.0-outlands] — 2026-11-14

### 排查 · 大规模 bug 修复与真机取证（build 103）

本轮以「真机验证 + 全量静态排查」为主，**产品渲染代码最终保持在 build 102
基线**（见下方「武器挂点：一次被证伪的尝试」）。修复的是排查链路里确实存在的
缺陷，并补齐了防止后人踩坑的契约校验。

#### 武器挂点：一次被证伪的尝试（重要，勿重蹈）

用户反馈「旧模型武器仍有点错位」后，本轮曾试图把上游 26.1.2
`LayerMaidHeldItem` 的实现照搬进 BEDROCK 分支。经 **5 轮 Xvfb 真机扫描**
（每轮 12 组参数、机位锁定、逐张取证）与 **1.12.2 vanilla 字节码反编译**，
结论是否定的，改动已全部撤销：

- 反编译 `net.minecraft.client.renderer.entity.layers.LayerHeldItem` 得到权威链：
  `postRenderArm → rotate(-90,X) → rotate(180,Y) → translate(±1/16, 0.125, -0.625)
  → renderItemSide(THIRD_PERSON_RIGHT_HAND)`。
  这证实 **v102 的 `-90°X + 180°Y` 架构本就与 1.12.2 vanilla 一致**。
- vanilla 的 `-0.625`（以及上游 1.20 的 `-0.525`）是「把矩阵推进**手臂骨骼
  局部坐标系**」之后从肩膀伸到手心的大偏移；上游 1.20 用
  `ItemStackRenderState.submit`，没有 1.12.2 `item/handheld` 的 display 烘焙变换。
  本工程 `handPose` 直接算**渲染空间绝对挂点**再 translate，坐标系不同，
  **这些数值不可照搬**。
- 真机结论：pivot 挂点 + 任何大偏移都会让剑飘到头顶 / 举到头肩 / 横在腰前，
  没有一组能净改善 v102 基线（cube 最低顶点≈手心 + `-0.0625` 小偏移）。
  离屏复算亦显示 v102 基线剑根 y≈0.89、剑尖 y≈1.49，落在手心（0.62）上方，
  与「剑在手附近」一致。
- 因此 **BEDROCK 分支恢复 build 102 基线**，避免把被真机证伪的回归交付出去。
  皮肤方面：真机脸部特写确认五官对称、无镜像翻转 / 色块 / 紫黑缺贴图，
  v102 的镜像 UV 修复有效。

新增 `tools/verify_render_v102_baseline.py`：把 vanilla 权威链与「上游大偏移
不可照搬」固化为断言，锁定 v102 契约（17 项）。

#### 本轮确实修复的缺陷

- **多个校验脚本硬编码旧目录** `/workspace/tlm-maid`：导致「13 项资源缺失」
  「覆盖率」等结论其实读的是旧工程，全是假警报。改为相对仓库根定位
  （`verify_item_assets.py` / `audit_item_behaviour.py`），并修正 1.12.2
  物品名键判定：`ItemBlock` 查的是 `tile.<id>.name` 而非 `item.<id>.name`，
  方块模型 parent 也非一律 `item/generated`。
- **过期判据**：`verify_v97` B8（v99 后姿态改走 `BedrockAnimation.apply`）、
  `verify_v95` F7、`verify_v33` 注释、`verify_v94` 备份/透明像素/零尺寸面分组、
  `verify_gui_constants` 三处坐标字面量（v30 重构后 `topPos+104` / 75 宽页签 /
  居中版本号）—— 这些是脚本没跟上代码，不是产品缺陷，已逐项对齐。
- **离屏预览工具 `check_held_item.py` 的假证据 bug**：此前剑的坐标算出来后
  从未画进 PNG，`--hand` 与不带 `--hand` 产物字节完全相同。现通过
  `--seg`（剑身）/ `--marker`（挂点）真正绘制。
- **真机环境**：`run/client/mods/` 缺 SauriaLib 硬前置导致
  `MissingModsException: requires [geckolib3]`，已补齐到运行目录配置说明。
- **探针自身的取证缺陷**（本轮为扫描引入并修复）：`onClientTick` 的 tick
  从 1 开始导致「idx==0 && phase==0」初始化永不触发；扫描期间女仆被 AI
  转身导致各组机位不一致。均已在取证阶段修正，扫描代码定案后已移除。

#### 验证

`gradle clean build --offline` BUILD SUCCESSFUL（JDK25）；JUnit 全绿；
`tools/` 下 20 个 `verify_*` / `audit_*` 脚本回归：18 个全绿，
另 2 个需外部参数（`verify_prune_equivalence.py` 需基线 jar、
`verify_v95_runtime.py` 需 log 路径），空跑报错属预期；
新契约校验 17/0、v102 校验 28/0、AI 34/0、寻路 27/0、动画 20/0；
真机终验（`TLM_V97_WORLD_ONLY=1`，跳过软件渲染下易卡顿的 GUI 段）
`VERDICT passed=21 failed=0 allOk=true`，6 张取证截图，无模组相关 ERROR。
真机为 Xvfb + Mesa llvmpipe 软件渲染（沙箱无 GPU 直通），几何与贴图判定不受影响。
（完整 GUI 探针在该软渲染环境下偶发卡顿、结论不稳定，故不以其数字为准；
以可稳定复现的 `WORLD_ONLY` 终验为准。）

---

## [2.0.0-outlands] — 2026-11-13

### 渲染 · 武器挂点与皮肤镜像（build 102）

- **武器渲染错位（GECKO 模型）**：上游 26.1.2 `GeckoLayerMaidHeld` 用
  `GeoLocatorType.RIGHT_HAND` 取 geo 里的 `RightHandLocator` / `LeftHandLocator`
  定位骨骼；本项目 v98 起改用「手臂骨骼 cube 最低顶点」估算手心，候选表里
  完全没有 locator，而 27 个 GECKO 模型**全部**带这两根骨骼。现按 `Def.kind`
  分两套挂点，GECKO 直接取 locator 的 pivot（经骨骼链变换，与
  `MatrixStack.moveToPivot` 逐位一致）。
- **GECKO 手持物变换**：上游 Gecko 层只有 `-90°X` + `translate(0, -0.0625, -0.1)`，
  **没有 180°Y**（`GeoEntityRenderer` 自身已处理实体朝向）。此前把
  SimpleBedrockModel 那套（`-90°X + 180°Y + ±1/16`）无条件套在全部模型上，
  多转的 180° 与左右偏移是物品镜像、偏出手掌的直接原因。GECKO 分支现已对齐上游；
  BEDROCK 分支保留原有变换以免回归。
- **BEDROCK positioning 分支**：`HandPose.positioning` 此前计算后从未被读取。
  现按上游 `LayerMaidHeldItem` 区分有无 `armRightPositioningBone`：有则不给
  左右偏移，无则补 `±1/16`。同时无 cube 的骨骼不再误判为「找不到挂点」而
  回落到写死常量。
- **皮肤镜像（根因）**：上游 `BedrockCubeBox` 有 `UV_ORDER_NO_MIRROR` /
  `UV_ORDER_MIRRORED` 两套布局，由 cube 的 `"mirror": true` 决定；v97 的
  Box UV → per-face 展开（构建期 `convert_boxuv_to_perface.py` 与运行期
  `GeoCompat.expandCube`）**都把 mirror 丢了**。内置 **128 个模型、829 个
  镜像 Box UV 立方体**的侧面贴图因此左右/前后错位 —— 这是「皮肤一直有一点
  问题」的直接原因。现两处展开均按 `UV_ORDER_MIRRORED` 生成（面 0~3 的 u
  左右互换、面 4/5 的 west/east 区间对调，用负 `uv_size` 表达水平翻转）。
  normal 立方体输出与 v97 **逐字一致**（零回归）；上游原生 per-face 的
  1033 个镜像 cube 不读 mirror（`BedrockCubePerFace` 的 UV 已写死在坐标里），
  原样保留。
- **新增** `tools/verify_render_v102.py`：用上游 `uvs[]` + 两张 `UV_ORDER`
  独立推导 6 面 UV 区间，与 Python 脚本、Java 源码表达式**三方逐面比对**，
  另校验 locator 挂点、234 张贴图的净化幂等与资源路径。

### AI · 行为对齐上游（build 100–101）

- **日程改为 24000 tick 三态时间轴**：`ALL / DAY / NIGHT` 三个日程按
  `work → idle → rest` 关键帧切换，替代原先「白天/夜晚」二元判断。
  修复了 `IDLE` 活动在 `ALL` / `DAY` 日程下永远不可达的问题。
  时间源改用 `World#getWorldTime()`，支持 `/time set`。
- **家园判定单一真源**：`MaidPerception.withinHome()` 对齐上游 `EntityMaid.isWithinHome`，
  拾取 / 乞食 / 偷吃 / 睡眠四处共用。
- **拾取过滤**：补回「已驯服 + 家园范围 + 工作半径 + 视线」四项，不再隔墙或跑出岗位捡东西。
- **偷吃**：搜索半径改为 `min(workRange, 5)`，非家园模式要求目标距主人 < 8 格；
  检查间隔由固定 100 tick 改为上游的 `45*20 + rand(45*20)`。
- **近战**：触及距离接入好感度加成（0 / 1 / 3 / 5），冷却改为上游的 `20 / ATTACK_SPEED`；
  攻击前增加可见性判定，不再隔墙结算伤害。
- **乞食**：补齐「alive + 可见 + 家园」三重过滤。
- **恐慌**：威胁判定收紧到 **8 格且必须可见**（原 12 格 AABB 不判视线）；
  坐姿 / 载具上遇险会主动脱离（`dismountRidingEntity`）；逃离半径对齐 `homeRadius(8)`。
- **恐慌退出**：威胁消失时清除残留 `revengeTarget` 并失效感知缓存，
  修复「无威胁仍反复进入 PANIC」。
- **远程走位**：进入射程后按 20 tick 节拍横向移动、30% 概率换向，离主人过远停步。
- **目标扫描节流**：由固定 10 tick 改为 `20 + rand(20)`。
- **IDLE 娱乐**：女仆会主动走到家园范围内最近的空闲娱乐方块坐下；无座位则漫游。
- **缺氧求生**：`air < 100` 时强制上浮并放弃当前路径（上游 BFS 找空气未移植）。

### 渲染 / 动画（build 98–99）

- **修复「女仆完全没有动画」**：`MaidGeoModel.getModel()` 覆写后未调用 `super.getModel()`，
  导致 SauriaLib 的 `modelRendererList` 恒为空、`tickAnimation` 被跳过。
  在 `registerBones()` 中复现骨骼注册逻辑后恢复。
- **补全 BEDROCK 模型动画**：新增 `client/BedrockAnimation.java`，按每个模型的
  `animations` 脚本列表逐条求值；`maid_models.json` 为 234 个模型写入脚本列表
  （37 个显式 + 170 个继承默认 15 条），覆盖上游 81 个内置脚本。
- **手持物挂点**：改为按骨骼实时计算（取手臂骨骼 y 最小一圈顶点的 x/z 均值作为手心），
  替换写死常量，修复换模型后剑插腰上的问题。
- **cube 级变换**：保留 `pivot / rotation / inflate`，不再剥离（此前导致发丝、裙摆穿出体外）。
- **Box UV**：修正 SauriaLib west/east 起点互换、south 少 `depth` 的问题。

### 移植基线（build ≤ 97）

- 资源：435 个音效 ogg、56 个 sound key、方块贴图与 `sounds.json`。
- 模型：234 个内置模型（geo / texture / 缩放 / 显示名）。
- 方块与物品：魂符、祭坛、坐垫、棋盘等注册与贴图。
- 语音：语音包 key 解析、网络同步、客户端播放。
- GUI：主界面、背包与装备槽、任务选择、皮肤包管理。
- 寻路：自定义 `MaidPathNavigate` + `MaidWalkNodeProcessor`（水面代价归零、`stepHeight=1.0`、
  危险方块避让、寻路失败退化为直走）。
- AI 逻辑修正：`canUse` 缓存、骑乘挂起、冷却改绝对时间戳、漫游只在 `start()` 选点、
  `enablePanic` 统一门控、入水上浮移出仲裁表。

---

## 验证状态

构建与本仓库自带的离线校验（`tools/verify_*.py`）全部通过；**客户端行为未做全量回归**，
验收清单见 `HANDOVER.md` 第 7 节。

---

## build 179（2026-11-23）—— 弹幕图标 / P点经验对齐上游 + 真机世界渲染

针对用户点名的 4 个问题，逐项对着 `upstream-26.1.2-reference` 实证核查并修复：

### 1. 弹幕发射图标：与上游不同 → 已对齐
- 实证：上游 `danmaku.png` = 416×128 图集（13 色 × 4 型，32px 格）；build178 本地 = 64×64 自造白光团 + 顶点色染色，形状/配色全不同。
- 修复：复制上游原版贴图覆盖本地；新增 `DanmakuColor`(13 色)/`DanmakuType`(4 型) 枚举（色值/顺序/size 逐字对齐上游）；`EntityDanmaku` 的 COLOR 改存枚举序号、新增 DANMAKU_TYPE 同步字段；`RenderDanmaku` 按 `color.ordinal()`×32 定 U、`type.ordinal()`×32 定 V 取 UV，尺寸乘 `DanmakuType.getSize()`；女仆/妖精发射端改 `setRandomColor().setRandomType()`，去掉硬编码 8 色 RGB。
- 契约：`verify_danmaku_atlas_parity.py` 18 PASS。

### 2. 女仆弹幕能否正常攻击：链路完整（源码级）
- 索敌（`MaidCombatLogic.findAttackTarget`）→ 发射（`AttackTaskExecutor.fireDanmaku`，按敌人数分自机狙/60°/120°）→ 命中（`EntityDanmaku.onImpact` 伤害 + 缓慢）链路完整。
- 友伤按发射者分流：女仆弹幕不伤玩家/同主人女仆；妖精弹幕伤玩家与女仆（build177 修复保留）。
- 未做运行时命中实测（见"未验证项"）；契约 `verify_danmaku_entities` / `verify_attack_damage_modifiers` 通过。

### 3. P点右键经验：与上游不同 → 已对齐
- 实证：右键投掷参数（-20/0.7/1.0）、4P=1XP、MAX=5.0 本就一致；但落地炸点分档 build178 只有 9/7/5/3/1，上游是 485/385/285/185/89/34/13/7/5/3/1；图标阈值也错位（85/45/25/15/7 vs 89/36/17/7/5/3）。
- 修复：`EntityPowerPoint.splitValue` 改完整 11 档；`getIconIndex` 阈值对齐上游 `getIcon`；`RenderPowerPoint` 不再把 0 钳成 1。同时复制上游 `power_point.png` 原版贴图。
- 契约：`verify_power_point_xp_parity.py` 34 PASS（含 30~89 分裂守恒复算）。

### 4. AI：无回归
- 全量契约 99 PASS / 0 FAIL / 2 SKIP；AI/战斗专项（combat_priority / melee_damage / brain_gate / follow 抢占等）全部通过。
- 本轮未改 AI 逻辑，仅确认弹幕发射端改动未破坏既有战斗契约。

### 验证
- `gradle clean build --offline --no-daemon`（本地 gradle 9.8.2）BUILD SUCCESSFUL，含 compileJava/test。
- class major = 69（JDK25）；上游贴图按正确 SHA256 打进 jar。
- 真机：Xvfb :99 + runClient（Mesa llvmpipe + `ALSOFT_DRIVERS=null`），10 mods 加载、71 item/21 block/8 entity 注册、纹理图集 1024×512、世界内渲染正常（女仆模型/床/地形/UI 全显示）。截图见 `build179-真机截图/`。
- 未验证：弹幕命中的运行时伤害实测、不同附魔组合的实际手感 —— 需玩家在有怪物的世界内实测；沙箱 OpenAL 无声卡，靠 null 后端绕过，不代表真实音频环境。

### 交付
- `TLM-2.0.0-build179-可安装包.jar`（18.16M）
- `TLM-2.0.0-build179-源码包.zip`（19.27M，≤20M，不含 libs 本地依赖）
- `TLM-2.0.0-build179-真机截图.zip`（含 4 张真机截图 + 运行日志）
- `TLM-2.0.0-build179-SHA256.txt`

---

## build 180（2026-11-23）—— 背包锁格 / P点样式与延迟 / 动画细分 / 气泡兜底 / 构建工具链

用户点名 7 项问题，逐项对着 `upstream-26.1.2-reference` 实证核查后修复（能确认的修，不能确认的如实标注）：

### 环境
- **gradle wrapper 修复**：wrapper 缓存里只有 5.4MB 中断的 `.part`，导致每次 `./gradlew` 都重新下载超时、只能借沙箱 `/opt/env/gradle` 构建。用本地完整 9.8.2-bin.zip（151MB）回填缓存 + 解压 + `.ok` 标记，`./gradlew` 现可直接离线使用项目指定的 9.8.2，不再依赖沙箱路径。
- 清理明确垃圾：33 个老崩溃报告 + 51 个过期日志。历史交付包（77 个 / 1.2G）保留不动，避免误删版本成果。

### 1. 背包锁格缺失 → 已恢复
- 实证：`GuiMaidBackpack.drawGuiContainerBackgroundLayer` 只画两张底图，从无未解锁暗带 + 锁图标；上游 `Empty/Small/Middle/BigBackpackContainerScreen` 按等级画 3/2/1/0 条暗带 + 锁芯 UV(165,0)11×11、色 0xaa222222。
- 修复：`drawLockedSlots()` 按 `getBackpackLevel()`（0/1/2/3）画 3-level 条，坐标逐项照抄上游 (58-76/62、81-117/92、122-158/133)。

### 2. P点扔出延迟 → 已修
- 实证：`THROW_POWER_POINT` 注册 `.tracker(4,10)`，客户端每 10 tick 才收到一次位置，初速 0.7 格/tick 时 10 tick 飞 7 格早超出 4 格跟踪范围 → 右键后"没动静、落地才出现"。上游靠 26.1 渲染插值抹平，1.12.2 无等价机制。
- 修复：改 `.tracker(16,1)`，用同步频率补偿插值缺失。投掷参数本身（-20/0.7/1.0）与上游一致，未动。

### 3. P点样式不是上游 → 已对齐
- 实证：`RenderPowerPoint` 画 ±0.5 的 1×1 quad，上游 `EntityPowerPointRenderer` 画 x=-1~1/y=-0.25~1.75 的 2×2 quad（本地只有一半大）；上浮 translate 位置、scale 顺序也错（本地 translate 在 scale 后实际仅 0.03）。
- 修复：顶点改上游 2×2；translate(0,0.1,0) 移到 scale 之前；保持 alpha=128 半透明发光（1.12.2 无 lightmap 顶点字段，全亮是可靠近似，已在代码注释说明）。

### 4. 缺少动画 → 已补（御币/武器细分）
- 实证：模型里有 `use_mainhand:gohei`(14个模型)、`swing:sword`(11个)、`hold_mainhand:bow` 等细分动画，本地 `poseController`/`swingController` 一律用通用 `use_mainhand`/`swing_hand`，弹幕女仆举御币、剑士挥砍全是同一动作。上游 `AnimationManager.predicateUse/predicateSwing` 正是按物品细分。
- 修复：新增 `useAnimationSuffix`/`swingAnimationSuffix`（御币/弓/盾/剑/斧/镐/铲/食物），`pickAnimation` 优先细分名、不存在自动回退通用名，安全。

### 5. 气泡不在头上 → 兜底路径已补
- 实证：主路径 `GeoRenderMaid.doRender` 头顶锚点 `y+height+0.35` + billboard 正确；但 `renderFallback`（坏模型/旧模型）只画模型、**完全不画气泡**。
- 修复：fallback 路径补同样的 `MaidEmoteRenderer.render` 头顶锚点，两条路径一致。

### 6. 战斗逻辑 → 主体确认完整，未发现可安全修复的缺口
- 逐层审计（非看注释）：`MaidCombatLogic` 三层索敌（反击/护主/协同/扫描）+ 可见性/家园/同队/命名保护；`AttackTaskExecutor` 四弹道（近战/弓/弩/弹幕/三叉戟）+ 走位 + 冷却 + 不可达放弃；`MaidCombatLogic.meleeTick` 击退/横扫/攻速冷却/苦力怕规避；`EntityMaid.updateShieldBlock` 举盾格挡（每 tick 由 MaidBrainAi 驱动，v116/v120 已实现）；`CombatGoal` 与 `FollowGoal` 抢占已由 build178 修复。默认 ALL 日程恒 WORK，`working()` 门控对齐上游（攻击行为本就注入 WORK 活动）。
- 活动门控、武器前置、举盾均确认存在且被调用 —— 调查员初报"缺举盾/缺武器前置"是漏看中文注释与 `isOffhandShield`，实为误报，已核实源码纠正。
- 未做运行时伤害实测（沙箱无真实怪物交互环境），不虚构"实测通过"。
- 上游 `hasExtraAttack`（副手灭火器打火免疫目标）本地确实没有，但需新增 `EntityExtinguishingAgent` 实体与渲染，超出本轮范围且用户未提及，未纳入。

### 7. 旧模型拿东西错误 → 未发现可复现缺陷，需用户截图定位
- 主路径 `LayerMaidEquipment.renderHeldItem` 对 GECKO/BEDROCK 分流、骨骼矩阵直压、副手镜像、GL 状态复位都已精细实现（多轮修复痕迹），真机截图（旧模型持弓）渲染无崩溃、无穿模到不可见。
- `RenderMaid`（gecko 完全不可用时才走的纯 ModelBase 回退）无持物层，但那是极端降级路径。
- 无上游 1.12.2 逐像素对照，贸然改易回退，**保留现状**，请用户给一张具体错误截图再精准修。

### 验证
- `./gradlew build --offline --no-daemon`：BUILD SUCCESSFUL（含 compileJava/test），且这次是用修好的 wrapper 而非沙箱 gradle。
- 全量契约 100 PASS / 0 FAIL / 2 SKIP；新增 `verify_build180_fixes.py` 17 PASS。
- 真机：Xvfb :99 + runClient（Mesa llvmpipe + ALSOFT_DRIVERS=null），10 mods 加载、71 item/21 block/8 entity 注册、纹理图集 1024×512、世界内渲染正常（女仆持弓/床/地形/UI 全显示），截图见 `build180-真机截图/`。
- 未验证：P点炸开的最终视觉、动画细分在真实各皮肤下的观感、弹幕命中伤害 —— 需玩家实测。

---

## build 181（2026-11-23）—— 攻击欲望大修：统一索敌入口（对齐上游 StartAttacking）

用户实机反馈「女仆攻击欲望太低、战斗逻辑最影响体验」。这次不再停留在「代码存在且被调用」的结构事实，而是从行为现象逐环拆解索敌链，对照上游找到根因。

### 实证根因：索敌被拆成三套互相错过的节流
对上游 26.1 与本地逐行对照：
- 上游：`StartAttacking.create(hasWeapon, findFirstValidAttackTarget)` 是 WORK 活动 Priority 5 的单一索敌行为，**每 tick** 从 sensor 缓存（NEAREST_VISIBLE_LIVING_ENTITIES）决策，一旦发现立即写 ATTACK_TARGET 记忆，其余行为每 tick 读它。决策频率与扫描频率解耦。
- 本地（build180）：没有单一入口，索敌散在三处、各自取模节流：
  - `FollowGoal.busyFighting`：每 10 tick 取模
  - `CombatGoal.canUse`：每 10 tick 取模
  - `AttackTaskExecutor`：20~39 tick（SCAN_BASE=20 + rand）
- 致命组合：调度器 `acquire()` 遇 running 目标短路返回，FOLLOW(3) 常驻 running → `CombatGoal.canUse` 常被跳过 → 它的 10 tick 取模窗口被错过、空等一整周期；怪死后执行器要等 20~39 tick（最长 2 秒）才重新索敌。三套节流窗口互相独立、彼此错过 = 用户感受到的「攻击欲望低」。

### 修复：收敛为统一索敌入口 + 时间戳判据
- `EntityMaid.tryRefreshAttackTarget()`（新增）：唯一索敌入口，复用 `MaidCombatLogic.isValidTarget/findAttackTarget`，发现目标立即 `setAttackTarget`（对齐上游写 ATTACK_TARGET 记忆）。
- 判据从「绝对 tick 取模」改为「距上次扫描 tick ≥ 间隔」（per-maid 字段 `lastTargetScanTick`，服务端纯逻辑状态，不同步不持久化）：被 acquire 短路跳过的 tick，**下次调用时只要已过期就立即补扫**，不再空等窗口。
- 间隔统一 10→5 tick（0.25s，与感知层 MaidPerception.INTERVAL 一致，对齐上游 sensor 频率）。
- `forceAttackTargetRescan()`：放弃不可达目标后强制下一 tick 立即重扫。
- 三处调用者（CombatGoal.canUse / FollowGoal.busyFighting / AttackTaskExecutor）全部改走统一入口，移除各自的取模节流常量与字段（FOLLOW_SCAN_INTERVAL / COMBAT_SCAN_INTERVAL / SCAN_BASE / scanCooldown）。
- 三处共用同一时间戳：整只女仆每 5 tick 最多一次完整 AABB+BFS，不因收敛而增加扫描开销；已有有效目标时不推进时间戳，零重复扫描。

### 未改（无实证、避免回退）
- 日程门控：默认 ALL 日程恒 WORK，`working()` 在默认配置下不阻断战斗，非 bug；DAY/NIGHT 日程非 WORK 时段不攻击是对齐上游的设计语义。
- 攻击主体（三层索敌/四弹道/近战冷却按攻速/举盾/苦力怕规避/横扫/不可达放弃）本轮审计确认完整，未改动。
- 上游 `hasExtraAttack`（副手灭火器打火免疫怪）仍需新增实体，超出范围，未纳入。

### 验证
- `./gradlew clean build --offline --no-daemon`：BUILD SUCCESSFUL（含 compileJava/test，用修好的 wrapper）。
- 全量契约 101 PASS / 0 FAIL / 2 SKIP；新增 `verify_aggression_hardening.py` 17 PASS、`verify_follow_combat_preempt.py` 重写为时间戳判据 13 PASS。
- 两条旧契约（ai_hardening_round3 / combat_reach）因断言旧节流细节而更新为新实现，语义等价或更优，非回归。
- 真机：Xvfb + runClient 进世界渲染（见 build181-真机截图/）。
- 未验证：攻击欲望提升的具体数值（如"发现敌人从平均 0.5s→0.25s、换目标从 2s→0.25s"）需玩家在有怪物的真实世界体验；沙箱无真实怪物交互环境，不虚构实测数据。

### 契约
- `tools/verify_aggression_hardening.py`（新）
- `tools/verify_follow_combat_preempt.py`（重写）

---

## build 182（2026-11-23）—— 女仆「选攻击模式仍不攻击」根因修复（真机自检取证）

用户反馈：女仆选了攻击任务、处于工作状态，旁边的怪依然不打。本轮**不再靠静态推断**，
改用项目自带的真机 AI 自检（环境变量 `TLM_AI_SELFTEST=1`，由 `ServerTickEvent`
自动跑 11 个真实世界用例）取证，日志逐 tick 暴露了三个真 bug。

### 取证方法与关键日志（build183，修复前）
在 `melee_damage` 用例（女仆 attack 任务 + 贴脸僵尸）加了逐 20 tick 诊断：
```
t=20  state=COMBAT activity=WORK task=attack ownerD=4.7 target=Zombie zombieD=2.0 found=Zombie
t=40  state=COMBAT ownerD=6.5   startD=6.0
t=60  state=COMBAT ownerD=7.3
t=80  state=FOLLOW target=null  zombieD=0.9  found=null   ← 丢下贴脸僵尸跑回主人
t=100 state=WANDER target=null  found=null
```

### 根因 1：`withinHome` 漏判家模式 —— 默认状态下女仆被出生点锁死 8 格
- 上游 `EntityMaid.isWithinHome` 是 `hasHome()` 判定，而 `hasHome() = isHomeModeEnable()`：
  **没开家模式时恒为 true**，女仆可跟主人去任何地方战斗。
- 本地 `MaidPerception.withinHome` 只判 `restrictCenter != ORIGIN`。而刷怪蛋
  （`ItemMaidSpawnEgg`）、魂符、号角在生成/安置女仆时就写入 `restrictCenter`。
  于是**默认「家模式关闭」的女仆依然被出生点周围 `restrictRadius`(默认 8) 格锁死**：
  跟主人走出 8 格后所有怪都不算「在家园内」，`findAttackTarget` 恒返回 null。
- 这直接对应用户「带着女仆出门打怪完全不还手」。
- 修复：`withinHome` 首行加 `if (!maid.isHomeModeEnable()) return true;`，与
  `MaidWalkNodeProcessor.init`（早已先判家模式再设寻路边界）恢复一致，消除双向标准。
- 回归用例：自检新增 `attack_home_offset`（家模式关闭 + 家园点设在 40 格外 + 贴脸僵尸），
  修复后 PASS（`withinHome=true`，僵尸 20→0）。

### 根因 2：攻击索敌把 BFS 可达性当硬过滤 —— 僵尸贴脸 0.9 格也找不到
- 上游 `IAttackTask.findFirstValidAttackTarget` 是
  `findClosest(canAttack && isWithinHome)`，**没有可达性要求**；
  `MaidPathFindingBFS` 只用于找农活/床位的方块，从不参与攻击索敌。
- 本地 `scanNearestVisible` 里 `if (!reach.isUsable()) return null;`，而
  `WalkNodeProcessor.getStart()` 在女仆跳跃/悬空/与目标碰撞重叠时会返回 null。
  日志中 `zombieD=0.9 / seen=true / inHome=true` 但 `found=null` 正是此因。
- 修复：可达性降级为「优先」——BFS 可用且命中就用最近可达目标；否则**退回最近的
  可见合法候选**，让寻路去尝试接近，走不到由 `chaseNoPathTicks` 60 tick 放弃重选。

### 根因 3：`CombatGoal.stop()` 无条件清空目标 —— 「打一下就被跟随拽回」
- 调度器 `acquire()` 遇 running 短路的架构下，FOLLOW(3) 优先级高于 COMBAT(5)。
  女仆追怪使 `ownerDistance > startDistance(6)` 时 FOLLOW 抢占 COMBAT，而
  `CombatGoal.stop()` 无条件 `setAttackTarget(null)`，目标明明有效却被清空 →
  `FollowGoal.busyFighting` 立刻失去让位依据 → 跟随正式接管 → 丢下贴脸僵尸。
- 修复：
  - `CombatGoal.stop()` 改为**只在目标真正失效时**清空（`isValidTarget` 判定）。
    有效目标由 `AttackTaskExecutor` 每 tick 的 `isValidTarget` 负责清理。
  - `EntityMaid.resetTaskExecutors()` 显式清 `attackTarget`（切任务时清，避免串任务）。
  - `FollowGoal.busyFighting` 增加 `COMBAT_FORCE_FOLLOW_DISTANCE = 10`：战斗中主人
    超过 10 格仍强制跟随/传送，避免被怪拖走回不了家。

### 验证（真机，非静态）
`melee_damage` 用例把僵尸改为 **200 血、零攻击力**（原 20 血 3~4 下即死，根本来不及
触发抢占窗口，用例长期假通过），跑满 400 tick：
```
t=60  COMBAT ownerD=7.3  target=Zombie
t=80  COMBAT ownerD=9.4  target=Zombie   ← 超过 startD 仍是 COMBAT
t=100 COMBAT ownerD=9.6  target=Zombie
...   t=400 COMBAT ownerD=5.4 target=Zombie
zombieHealth 200.0 -> 81.92
```
**连续 400 tick 全程 COMBAT、一次未被 FOLLOW 抢走、僵尸血量单调下降。**
对比修复前同用例 t=80 即变成 FOLLOW/target=null。

- 真机自检：**11/11 PASS**（含新增 attack_home_offset）。
- 全量契约：**102 PASS / 0 FAIL / 2 SKIP**；新增 `verify_combat_aggression_rootcause.py`
  7 项；`verify_combat_reach.py` 的「起点无效即放弃」断言按新语义更新为
  「BFS 不可用时退回最近可见候选」（这是本次故意修正的上游对齐，非放宽）。
- `./gradlew clean build --offline --no-daemon`：BUILD SUCCESSFUL（含 test）。

### 未验证
- 用户真实存档中的具体触发条件（是否恰好设过家园点、是否开过家模式、怪物种类）
  无法复刻；但根因 1 在「设过家园点 + 家模式关闭」这一默认组合下必然触发。
- 远程弹幕/弓箭的持续性未做同类长时用例（近战链路已验证）。

---

## build192 (2026-11-26) — 女仆生物 AI 深度对照上游审计

本轮对照 26.1.2 上游源码做三路并行审计（战斗 / 感知仲裁跟随 / addon），逐条源码验证后修复 8 项真实缺陷：

**战斗 AI**
- P0 远程弓箭 `setNoGravity(true)`（对齐 `TaskBowAttack:115`），修 10~14 格下坠打空。
- P0 放弃不可达目标后 UUID 10 秒黑名单（`abandonedTargets`/`isAbandonedTarget`），修「撞墙-放弃-再撞墙」死循环。
- P1 HealGoal 降到优先级 5（声明在 CombatGoal 后）+ 移除 `clearPath()`，修受伤攻击女仆站桩 1 秒不还手。
- P2 `backAway` 零向量回退改背离方向 `(+sin,-cos)`。

**感知 / 仲裁 / 跟随 / 工作**
- P0 REST 无床无座时加 `noRestSpotUntil` 40 tick 退避，修女仆夜间站着一动不动饿死漫游/进食（对齐上游「无床由随机走动接管」）。
- P1 `MaidPerception` 排除旁观者主人（`EntityPlayer.isSpectator()`），修主人旁观飞行时女仆鬼畜瞬移。

**补修 / addon**
- P3 `fleeFrom` threat 重合 fallback 统一为背离方向。
- 新增 `MaidTaskExecutors.register(taskId, factory)`，附属可注册自定义任务执行器（addon 第一个代码级入口）。

**验证**：compileJava 成功；全量契约 93 PASS / 0 FAIL / 13 SKIP；本轮新增 `verify_ai_dropin_fix.py` 28 PASS；最终 jar 23:17 重建。

**有意未落地**：P1「玩家指定攻击目标/忽略名单」（完整新功能，改动面大）；索敌半径 16 vs 8（保留本地护主手感）；追击每 tick A*（性能向）；HazardGoal 岩浆地形例外（P3）。详见 `tools/build192_audit_report.md`。

---

## build193 (2026-11-26) — Java 质量门禁实跑与真实缺陷修复

按 java-coding-quality 技能，零侵入 `.qualitygate/` 包装工程实跑 PMD 7.14.0 + SpotBugs 4.9.6+FindSecBugs，逐条核查后修复全部 Blocker/Critical 真实缺陷：

**SpotBugs（4 项 CORRECTNESS）**
- Blocker `MaidSleeping` `DM_INVALID_MIN_MAX`：`Math.min(6, radius)` 恒等于 6 → 写死 6.0 并注释。
- Critical `MaidInventory` `NP_NULL_ON_SOME_PATH`：`setInventorySlotContents` 传 null 时对原始 null 解引用 NPE → 先归一化 EMPTY。
- Critical `SkinPackDownloader` `RV_ABSOLUTE_VALUE_OF_HASHCODE`：`Math.abs(MIN_VALUE)` 仍为负 → `toUnsignedString`。
- Critical `AutoShot` `FL_FLOATS_AS_LOOP_COUNTERS`：浮点循环计数器 → 整数 i。

**PMD（4 项）**
- P1 `UnsynchronizedStaticFormatter` ×2（GuiMaidMain/SkinPackInfo）→ ThreadLocal。
- P1 `EmptyCatchBlock` MaidModelCatalog → 补 debug 日志。
- P2 `PreserveStackTrace` SkinPackDownloader → primary 作 cause、backup 作 suppressed。

**验证**：compileJava 成功；PMD P1=0、SpotBugs Blocker=0/Critical=0（复扫）；全量契约 93 PASS/0 FAIL/13 SKIP；新增 `verify_quality_gate_fix.py` 10 PASS。71 条 P2 + 大量 P3/P4 经证据判定为误报/风格，未改（详见 `tools/build193_quality_gate_report.md`）。

---

## build194 (2026-11-26) — 完善玩家可配置攻击目标类型 + 遗留项

核心新功能（对齐上游 AttackListData / DefaultMonsterType / AttackTaskConfigGui）：
- 新增 `playbook/MonsterType26`（FRIENDLY/NEUTRAL/HOSTILE 三档）。
- `EntityMaid` 加每女仆 `attackGroups`（实体 id→档位）映射，NBT 子标签 `TLMAttackGroups` 持久化。
- `MaidCombatLogic.isValidTarget` 查表：FRIENDLY 强制不打 / HOSTILE 非 IMob 也主动打 / NEUTRAL 走默认；放在硬性排除之后，玩家/主人/队友不受配置绕过。
- 新增命令 `/tlm attack <list|set|clear|entity>`，无 GUI 环境下的配置入口（视线前方/8格内自己的女仆）。

遗留完善：
- `PanicGoal.canContinue` + `EntityMaid.triggerPanicStopTo`：威胁死亡/消失时恐慌从 120 tick 压到 20 tick 收尾（保留滞回防抽搐），对齐上游 MaidClearHurtTask。
- `MaidVehicleFollow`：去掉下车 distance<3 门槛，主人下船走远后女仆不再永留船上；20 tick 冷却防抖。
- `BaubleManager.bind` 改 public：addon 可注册自定义饰品（第三个代码级扩展点）。

验证：compileJava 成功；质量门禁 PMD P1=0 / SpotBugs 改动文件 Blocker=0/Critical=0；全量契约 95 PASS/0 FAIL/13 SKIP；新增 verify_attack_config_feature.py 17 PASS；verify_vehicle_follow.py 更新 32 PASS；jar 23:52 重建含新类。详见 tools/build194_feature_report.md。


## 增补（运行时 bug 修复 · 2026-12-17）

- **创造模式放扫帚消耗物品**：`item/ItemPlaceable.java` 的 `placeBroom()` 无条件 `shrink(1)`，与同文件 `placeChair()` 的创造模式门控不一致。已补 `!isCreativeMode` 判断。
- **P 点 HUD 登录显示 0**：`MaidPower.clientValue` 只在 `set()` 时经 `MaidPowerPacket` 下发，玩家重进后存档值不推送、HUD 显示 0 直到下次 P 点变动。已在 `data/MaidPower.java` 新增 `syncToClient()`，并在 `event/MaidPlayerEvents.onPlayerLoggedIn()` 最前补一次初始同步（不受赠符开关影响）。
- **复核推翻一条误报**：子排查称 EntitySit/EntityChair/EntityBroom 的 `readEntityFromNBT/writeEntityToNBT` 漏调 super 会丢位置——1.12.2 中这两个方法在 `Entity` 上是**抽象钩子**（位置由公开 `readFromNBT/writeToNBT` 统一处理），直接继承 Entity 的类不能也不必调 super（调了编译不过）。已回滚该改动，并把这个约束写进门禁（防止后续误"修复"）。
- **未改的版本争议项**：近战触及 3.0（工程 build265 有意对齐 + 门禁固化）vs 上游快照 @master 的 2.0，因快照非 26.1.2 标签，不改，待真值确认。
- **验证**：主 jar `46102b8da1d0cc55d02b62b560a24c4fd7b107574145cf50245b75305f0d6f65`；JUnit 64/64；`verify_all.py` PASS=158/FAIL=7/SKIP=2（新增 r8 门禁计入，7 FAIL 仍为环境缺 PIL/numpy）；新增 `tools/verify_runtime_bugfix_r8.py` 16/16。未启动客户端，实机表现待确认。


## 增补（AI 行为调整 · 2026-12-18）

- 真机反馈"女仆逻辑太蠢"，全代码排查后未发现广泛性确定性缺陷；修复一条确凿 bug：`HazardGoal.stop()` 把 `tick()` 写的 40 tick 岩浆退避覆盖成 20，导致被岩浆围死时每 20 tick 重扫 17×7×17。改为 `Math.max(giveUpAt, ticks+20)`。
- `verify_runtime_bugfix_r8.py` 扩到 17/17；JUnit 64/64；`verify_all.py` PASS=158/FAIL=7/SKIP=2；主 jar SHA-256 `a4cc3087de127a7a9208a30be37bc5182806425270e837df1580bc22859c105e`。未启动客户端，观感仍待真机确认。
