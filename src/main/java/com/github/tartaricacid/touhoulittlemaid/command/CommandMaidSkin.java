package com.github.tartaricacid.touhoulittlemaid.command;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.MaidGlobalConfigSpec;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackInfo;
import com.github.tartaricacid.touhoulittlemaid.sound.MaidSoundCatalog;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * <b>{@code /tlm skin} 命令</b> —— 26.1 皮肤系统里「下载 / 刷新 / 换肤」
 * 的服务器侧入口，便于在无 GUI 的专用服务端与自动化里操作。
 *
 * <pre>
 *   /tlm skin list                列出已加载皮肤与 info.json 下载项
 *   /tlm skin refresh             重新扫描 tlm_custom_pack/ 并异步拉取 info.json
 *   /tlm skin download &lt;序号|文件名&gt;  下载并安装一个皮肤包
 *   /tlm skin urls                显示服务端配置下发的直链列表
 *   /tlm skin set &lt;modelId|序号&gt;  给附近自己的女仆换肤（序号见 list，专服/自动化友好）
 *   /tlm skin gui                   打开最近一只自己的女仆的主界面
 * </pre>
 *
 * <p>{@code gui} 是<b>对齐 26.1 模型切换器</b>的便捷入口：上游用
 * {@code model_switcher} 右键即可打开女仆界面，不必对准实体。1.12.2 侧把
 * 「服务端校验后发 {@code MaidGuiOpenPacket}」这条与空手右键女仆
 * <b>完全相同</b>的链路也暴露成命令，专用服务端 / 无鼠标环境同样可用。
 */
public final class CommandMaidSkin extends CommandBase {

    @Override
    public String getName() { return "tlm"; }

    @Override
    public List<String> getAliases() { return List.of("tlmskin"); }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/tlm <skin|sound|give|sit|altar|power|config|attack|backup> ...";
    }

    @Override
    public int getRequiredPermissionLevel() { return 0; }

    @Override
    public boolean checkPermission(MinecraftServer server, ICommandSender sender) { return true; }

    /**
     * r45：Tab 补全。候选逻辑在 {@link TlmCompletionTable}（纯查表，JUnit 直测），
     * 这里只负责把运行期数据接进去、再按已输入的前缀过滤。
     */
    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender,
                                          String[] args, BlockPos pos) {
        List<String> candidates = TlmCompletionTable.candidates(args, sources(sender));
        return candidates.isEmpty() ? Collections.emptyList()
                : getListOfStringsMatchingLastWord(args, candidates);
    }

    private static TlmCompletionTable.Sources sources(ICommandSender sender) {
        return new TlmCompletionTable.Sources() {
            @Override public List<String> itemPaths() {
                List<String> out = new java.util.ArrayList<>();
                for (net.minecraft.item.Item item : modItems()) out.add(path(item));
                return out;
            }

            @Override public List<String> modelIds() {
                return TouhouLittleMaid.SKINS == null ? List.of()
                        : List.copyOf(TouhouLittleMaid.SKINS.registry().modelIds());
            }

            @Override public List<String> soundPacks() { return SOUND_PACKS; }

            @Override public List<String> soundEvents() { return SOUND_EVENTS; }

            @Override public List<String> configKeys() {
                return MaidGlobalConfigSpec.ENTRIES.stream()
                        .map(MaidGlobalConfigSpec.Entry::key).toList();
            }

            @Override public List<String> configValues(String key) {
                MaidGlobalConfigSpec.Entry e = MaidGlobalConfigSpec.byKey(key);
                // 只有布尔项有固定候选；数值与列表由玩家自己填，范围见 /tlm config get
                return e != null && e.kind() == MaidGlobalConfigSpec.Kind.BOOL
                        ? TlmCompletionTable.BOOLEANS : List.of();
            }

            @Override public List<String> entityIds() {
                return new java.util.ArrayList<>(CommandMaidAttack.registeredEntityIds());
            }

            @Override public List<String> configuredEntityIds() {
                return sender instanceof EntityPlayerMP player
                        ? CommandMaidAttack.configuredIds(player) : List.of();
            }

            @Override public List<String> recipeIds() {
                return CommandMaidAltar.recipeIds();
            }
        };
    }

    /**
     * r45：会改动世界或给自己发东西的子命令只允许 OP（权限等级 2，与
     * {@code /tlm config set} 同级）。{@code /tlm} 根命令对所有人开放，所以必须
     * 在这些子命令自己的入口上单独把关。
     *
     * @return {@code true} 表示有权限，可以继续
     */
    static boolean requireOp(ICommandSender sender, String what) {
        if (sender.canUseCommand(2, "tlm")) return true;
        msg(sender, "[TLM] " + what + " 需要 OP 权限（权限等级 2）");
        return false;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args)
            throws CommandException {
        // /tlm altar 与 /tlm power 由 CommandMaidAltar 处理：
        // 上游这两条属于同一个 /tlm 根命令，这里保持「一个入口、多个子域」的形状
        if (args.length > 0 && CommandMaidAltar.owns(args[0])) {
            if ("altar".equalsIgnoreCase(args[0])) {
                CommandMaidAltar.handleAltar(server, sender, args);
            } else {
                CommandMaidAltar.handlePower(server, sender, args);
            }
            return;
        }
        // /tlm sound —— 语音包调试入口（对齐 26.1 的语音包切换）
        if (args.length > 0 && "sound".equalsIgnoreCase(args[0])) {
            handleSound(sender, args);
            return;
        }
        // /tlm config —— 全局配置的服务端读写（GUI 里改不动的服务端项走这里）
        if (args.length > 0 && CommandMaidConfig.owns(args[0])) {
            CommandMaidConfig.handle(server, sender, args);
            return;
        }
        // /tlm attack —— 为当前女仆配置攻击目标类型（对齐上游 AttackTaskConfigGui）
        if (args.length > 0 && CommandMaidAttack.owns(args[0])) {
            CommandMaidAttack.handle(server, sender, args);
            return;
        }
        // /tlm backup —— 已加载女仆的只读备份浏览与照片导出
        if (args.length > 0 && CommandMaidBackup.owns(args[0])) {
            CommandMaidBackup.handle(server, sender, args);
            return;
        }
        // /tlm give —— 按名字片段发物品
        if (args.length > 0 && "give".equalsIgnoreCase(args[0])) {
            handleGive(sender, args);
            return;
        }
        // /tlm sit —— 坐下 / 站起（无 GUI 环境里的等价操作）
        if (args.length > 0 && "sit".equalsIgnoreCase(args[0])) {
            handleSit(sender, args);
            return;
        }
        var skins = TouhouLittleMaid.SKINS;
        if (args.length == 0 || !"skin".equalsIgnoreCase(args[0])) {
            msg(sender, getUsage(sender));
            return;
        }
        if (skins == null) {
            msg(sender, "[TLM] 皮肤系统尚未初始化");
            return;
        }
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";
        switch (sub) {
            case "list" -> {
                msg(sender, "[TLM] 已加载皮肤 " + skins.registry().skinCount()
                        + " 个 / 皮肤包 " + skins.registry().packCount() + " 个");
                var ids = skins.registry().modelIds();
                // 内置默认包有 27 个 GeckoLib 模型，全部列出便于 /tlm skin set <序号>
                for (int i = 0; i < ids.size(); i++) {
                    msg(sender, "  [" + i + "]  " + ids.get(i));
                }
                msg(sender, "[TLM] 在线目录: " + skins.catalog().oneLine());
                var all = skins.catalog().typed(
                        com.github.tartaricacid.touhoulittlemaid.skin.SkinPackType.MAID);
                for (int i = 0; i < Math.min(all.size(), 8); i++) {
                    var info = all.get(i);
                    msg(sender, "  [" + i + "] " + info.fileName() + "  "
                            + info.formattedSize() + "  " + skins.catalog().statusOf(info));
                }
            }
            case "refresh" -> {
                int n = skins.loadLocalPacks();
                skins.refreshInfo();
                msg(sender, "[TLM] 本地重扫完成（" + n + " 个皮肤），info.json 刷新已异步发起");
                msg(sender, "[TLM] 下载源: " + skins.source().primary()
                        + " (故障自动切 " + skins.source().backup() + ")");
            }
            case "download" -> {
                if (args.length < 3) { msg(sender, "用法: /tlm skin download <序号|文件名>"); return; }
                SkinPackInfo info = resolve(skins, args[2]);
                if (info == null) { msg(sender, "[TLM] 未找到下载项: " + args[2]); return; }
                skins.download(info).thenAccept(r -> TouhouLittleMaid.LOGGER.info(
                        "[TLM/skin] 下载完成: {}", r == null ? "失败" : r.note()));
                msg(sender, "[TLM] 已开始下载 " + info.fileName() + " (" + info.formattedSize() + ")");
            }
            case "urls" -> {
                var urls = TouhouLittleMaid.SERVER_PACK_URLS;
                msg(sender, "[TLM] 服务端下发直链 " + urls.size() + " 条"
                        + "（配置项 ClientPackDownloadUrls）");
                for (String u : urls) msg(sender, "  " + u);
                if (urls.isEmpty()) msg(sender, "  （空。可在 config 里填入 ZIP 直链，客户端进服自动下载）");
            }
            case "set" -> {
                if (args.length < 3) { msg(sender, "用法: /tlm skin set <modelId|序号>"); return; }
                if (!TouhouLittleMaid.ALLOW_MODEL_CHANGE) {
                    msg(sender, "[TLM] 换肤已被配置禁用 (MaidChangeModel=false)");
                    return;
                }
                // 支持纯数字序号：专用服务端 / 自动化里不必输入带冒号的 modelId。
                // 序号对应 /tlm skin list 的方括号编号。
                String modelId = args[2];
                try {
                    int idx = Integer.parseInt(modelId);
                    var ids = skins.registry().modelIds();
                    if (idx < 0 || idx >= ids.size()) {
                        msg(sender, "[TLM] 序号越界: " + idx + "（共 " + ids.size() + " 个，见 /tlm skin list）");
                        return;
                    }
                    modelId = ids.get(idx);
                } catch (NumberFormatException ignored) {
                    // 不是数字，按完整 modelId 处理
                }
                if (!skins.isValidModelId(modelId)) {
                    msg(sender, "[TLM] 未注册的 modelId: " + modelId);
                    return;
                }
                int changed = setNearby(sender, modelId);
                msg(sender, "[TLM] 已为附近 " + changed + " 只自己的女仆换肤: " + modelId);
            }
            case "gui" -> {
                if (!(sender instanceof EntityPlayerMP player)) {
                    msg(sender, "[TLM] 该命令只能由玩家执行");
                    return;
                }
                if (openGuiNearby(player) == 0) {
                    msg(sender, "[TLM] 附近 16 格内没有你已驯服的女仆");
                } else {
                    msg(sender, "[TLM] 已打开女仆主界面（与空手右键女仆同链路）");
                }
            }
            default -> msg(sender, getUsage(sender));
        }
    }

    private static SkinPackInfo resolve(
            com.github.tartaricacid.touhoulittlemaid.skin.SkinPackManager skins, String key) {
        var all = skins.catalog().all();
        try {
            int idx = Integer.parseInt(key);
            if (idx >= 0 && idx < all.size()) return all.get(idx);
        } catch (NumberFormatException ignored) {
            // 按文件名/名字匹配
        }
        for (SkinPackInfo info : all) {
            if (info.fileName().equalsIgnoreCase(key) || info.name().equalsIgnoreCase(key)) return info;
        }
        return null;
    }

    private static int setNearby(ICommandSender sender, String modelId) {
        if (!(sender instanceof EntityPlayerMP player)) return 0;
        AxisAlignedBB box = new AxisAlignedBB(
                player.posX - 16, player.posY - 8, player.posZ - 16,
                player.posX + 16, player.posY + 8, player.posZ + 16);
        int n = 0;
        for (EntityMaid maid : player.getServerWorld()
                .getEntitiesWithinAABB(EntityMaid.class, box)) {
            if (maid.isTamed() && maid.isOwner(player)) {
                maid.setModelId(modelId);
                n++;
            }
        }
        return n;
    }

    /**
     * 找最近一只自己的已驯服女仆，发 {@code MaidGuiOpenPacket} 让客户端打开主 GUI。
     * 与 {@link EntityMaid#processInteract} 的空手右键分支用的是同一个包、同一套校验，
     * 只是把「必须对准实体」换成「命令入口」，对齐 26.1 模型切换器的语义。
     */
    private static int openGuiNearby(EntityPlayerMP player) {
        AxisAlignedBB box = new AxisAlignedBB(
                player.posX - 16, player.posY - 8, player.posZ - 16,
                player.posX + 16, player.posY + 8, player.posZ + 16);
        EntityMaid best = null;
        double bestDist = 64.0D * 64.0D;
        for (EntityMaid maid : player.getServerWorld()
                .getEntitiesWithinAABB(EntityMaid.class, box)) {
            if (maid.isTamed() && maid.isOwner(player) && !maid.isDead) {
                double d = maid.getDistanceSq(player);
                if (d <= bestDist) { bestDist = d; best = maid; }
            }
        }
        if (best == null) return 0;
        // 统一走 MaidGuiOpener（实体同步校验 + 容量兜底），见 v92 说明
        com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiOpener.open(
                player,
                com.github.tartaricacid.touhoulittlemaid.gui.MaidGuiHandler.GUI_MAID_MAIN,
                best);
        return 1;
    }

    // ------------------------------------------------------------------
    // /tlm give —— 按名字片段发物品
    // ------------------------------------------------------------------

    /**
     * <b>{@code /tlm give <关键词|序号>}</b> —— 本模组物品的发放入口。
     *
     * <p>存在的理由很实际：本模组 66 个物品的注册名都长成
     * {@code touhou_little_maid:xxx_yyy}，在无鼠标 / 无补全的环境里（专用服务端
     * 控制台、自动化脚本、只读客户端）几乎不可能手打。这里允许只写<b>名字片段</b>：
     * <pre>
     *   /tlm give list            列出全部物品与序号
     *   /tlm give scarecrow       唯一命中即发放
     *   /tlm give beacon          片段匹配 maid_beacon
     *   /tlm give 41              按 list 里的序号发放
     * </pre>
     * 片段匹配同时忽略下划线（{@code model switcher} 也能命中 {@code model_switcher}），
     * 命中多个时只列候选、不发放，避免发错。
     *
     * <p>r45：发物品等于创造模式给予，改为仅 OP 可用（权限等级 2）。
     */
    private static void handleGive(ICommandSender sender, String[] args) {
        if (!requireOp(sender, "/tlm give")) return;
        if (!(sender instanceof EntityPlayerMP player)) {
            msg(sender, "[TLM] 该命令只能由玩家执行");
            return;
        }
        List<net.minecraft.item.Item> pool = modItems();

        if (args.length < 2) {
            msg(sender, "[TLM] 本模组物品 " + pool.size() + " 个，用法: /tlm give <关键词|序号>");
            for (int i = 0; i < pool.size(); i++) {
                msg(sender, "  [" + i + "]  " + path(pool.get(i)));
            }
            return;
        }

        String query = args[1].toLowerCase(Locale.ROOT);
        net.minecraft.item.Item target = null;
        try {
            int idx = Integer.parseInt(query);
            if (idx < 0 || idx >= pool.size()) {
                msg(sender, "[TLM] 序号越界: " + idx + "（共 " + pool.size() + " 个）");
                return;
            }
            target = pool.get(idx);
        } catch (NumberFormatException ignored) {
            // 不是数字，按名字片段匹配
        }

        if (target == null) {
            String key = query.replace("_", "");
            List<net.minecraft.item.Item> hits = new java.util.ArrayList<>();
            for (net.minecraft.item.Item item : pool) {
                String p = path(item);
                if (p.equals(query) || p.contains(query)
                        || p.replace("_", "").contains(key)) {
                    hits.add(item);
                }
            }
            if (hits.isEmpty()) {
                msg(sender, "[TLM] 没有匹配 \"" + args[1] + "\" 的物品（/tlm give list 查看全部）");
                return;
            }
            if (hits.size() > 1) {
                msg(sender, "[TLM] \"" + args[1] + "\" 命中 " + hits.size()
                        + " 个，请写得更具体或用序号:");
                for (net.minecraft.item.Item item : hits) {
                    msg(sender, "  [" + pool.indexOf(item) + "]  " + path(item));
                }
                return;
            }
            target = hits.get(0);
        }

        net.minecraft.item.ItemStack stack = new net.minecraft.item.ItemStack(target);
        boolean added = player.inventory.addItemStackToInventory(stack);
        if (!added && !stack.isEmpty()) {
            player.entityDropItem(stack, 0.5F);
            msg(sender, "[TLM] 背包已满，已掉落: " + path(target));
            return;
        }
        msg(sender, "[TLM] 已发放 " + path(target) + " ×" + 1);
    }

    private static List<net.minecraft.item.Item> modItems() {
        List<net.minecraft.item.Item> pool = new java.util.ArrayList<>();
        for (net.minecraft.item.Item item : net.minecraftforge.fml.common.registry.ForgeRegistries.ITEMS) {
            net.minecraft.util.ResourceLocation rl = item.getRegistryName();
            // 只收本模组的：ForgeRegistries 是全量注册表，不过滤会把原版也列进来
            if (rl != null && TouhouLittleMaid.MOD_ID.equals(rl.getNamespace())) {
                pool.add(item);
            }
        }
        pool.sort(java.util.Comparator.comparing(CommandMaidSkin::path));
        return pool;
    }

    private static String path(net.minecraft.item.Item item) {
        net.minecraft.util.ResourceLocation rl = item.getRegistryName();
        return rl == null ? "unknown" : rl.getPath();
    }

    // ------------------------------------------------------------------
    // /tlm sit —— 坐下 / 站起
    // ------------------------------------------------------------------

    /**
     * <b>{@code /tlm sit [on|off]}</b> —— 把最近一只自己的女仆切到坐下 / 站起。
     *
     * <p>等价于「空手潜行右键女仆」，但不需要瞄准实体、也不依赖 GUI：
     * 专用服务端控制台、命令方块、自动化脚本都能用。坐下后她不再跟随玩家，
     * 拍素材 / 摆场景 / 做展示的时候很需要这个。
     */
    private static void handleSit(ICommandSender sender, String[] args) {
        if (!(sender instanceof EntityPlayerMP)) {
            msg(sender, "[TLM] 该命令只能由玩家执行");
            return;
        }
        EntityMaid maid = nearestOwnMaid(sender);
        if (maid == null) {
            msg(sender, "[TLM] 附近 16 格内没有自己的女仆");
            return;
        }
        boolean sit = args.length < 2 || !"off".equalsIgnoreCase(args[1]);
        maid.setSitting(sit);
        if (sit) {
            maid.getNavigator().clearPath();
            maid.setWorking(false);
        }
        msg(sender, "[TLM] 女仆 #" + maid.getEntityId() + " 已" + (sit ? "坐下" : "站起"));
    }

    // ------------------------------------------------------------------
    // /tlm sound —— 语音包
    // ------------------------------------------------------------------

    /**
     * 内置语音包，序号用于 {@code /tlm sound set <序号>}。
     * v31 起统一取自 {@link MaidSoundCatalog}，与 GUI / 声音解析共用同一份数据，
     * 避免命令里能列、GUI 里点了却没声音的两处漂移。
     */
    private static final List<String> SOUND_PACKS = MaidSoundCatalog.packs();

    /** 试听事件表；顺序刻意保持与旧版一致，避免 {@code /tlm sound play <序号>} 错位。 */
    private static final List<String> SOUND_EVENTS = MaidSoundCatalog.SAMPLE_EVENTS;

    private static void handleSound(ICommandSender sender, String[] args) {
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";
        switch (sub) {
            case "list" -> {
                msg(sender, "[TLM] 语音包 " + SOUND_PACKS.size() + " 个");
                for (int i = 0; i < SOUND_PACKS.size(); i++) {
                    String pack = SOUND_PACKS.get(i);
                    msg(sender, "  [" + i + "]  " + pack + "  " + MaidSoundCatalog.packName(pack)
                            + "  覆盖 " + MaidSoundCatalog.coverageCount(pack)
                            + "/" + MaidSoundCatalog.ALL_EVENTS.size() + " 事件");
                }
                EntityMaid nearest = nearestOwnMaid(sender);
                msg(sender, "[TLM] 最近女仆当前语音包: "
                        + (nearest == null ? "（附近没有自己的女仆）" : nearest.getSoundPackId()));
                msg(sender, "[TLM] 可播放事件 " + SOUND_EVENTS.size() + " 个");
                for (int i = 0; i < SOUND_EVENTS.size(); i++) {
                    msg(sender, "  [" + i + "]  " + SOUND_EVENTS.get(i));
                }
            }
            case "set" -> {
                if (args.length < 3) {
                    msg(sender, "用法: /tlm sound set <packId|序号>");
                    return;
                }
                String pack = args[2];
                try {
                    int idx = Integer.parseInt(pack);
                    if (idx < 0 || idx >= SOUND_PACKS.size()) {
                        msg(sender, "[TLM] 序号越界: " + idx + "（共 " + SOUND_PACKS.size() + " 个）");
                        return;
                    }
                    pack = SOUND_PACKS.get(idx);
                } catch (NumberFormatException ignored) {
                    // 不是数字，按完整 packId 处理
                }
                if (!com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds.isValidPackId(pack)) {
                    msg(sender, "[TLM] 非法语音包 id: " + pack);
                    return;
                }
                int n = setPackNearby(sender, pack);
                msg(sender, "[TLM] 已为附近 " + n + " 只自己的女仆切换语音包: " + pack);
            }
            case "play" -> {
                if (args.length < 3) {
                    msg(sender, "用法: /tlm sound play <事件键|序号>");
                    return;
                }
                String key = args[2];
                try {
                    int idx = Integer.parseInt(key);
                    if (idx < 0 || idx >= SOUND_EVENTS.size()) {
                        msg(sender, "[TLM] 序号越界: " + idx + "（共 " + SOUND_EVENTS.size() + " 个）");
                        return;
                    }
                    key = SOUND_EVENTS.get(idx);
                } catch (NumberFormatException ignored) {
                    // 不是数字，按完整事件键处理
                }
                EntityMaid maid = nearestOwnMaid(sender);
                if (maid == null) {
                    msg(sender, "[TLM] 附近 16 格内没有自己的女仆");
                    return;
                }
                maid.playMaidSound(key);
                msg(sender, "[TLM] 已让女仆 #" + maid.getEntityId()
                        + " 播放: " + key + "（语音包 " + maid.getSoundPackId() + "）");
            }
            default -> msg(sender, "用法: /tlm sound <list|set|play> ...");
        }
    }

    private static int setPackNearby(ICommandSender sender, String pack) {
        if (!(sender instanceof EntityPlayerMP player)) return 0;
        AxisAlignedBB box = new AxisAlignedBB(
                player.posX - 16, player.posY - 8, player.posZ - 16,
                player.posX + 16, player.posY + 8, player.posZ + 16);
        int n = 0;
        for (EntityMaid maid : player.getServerWorld()
                .getEntitiesWithinAABB(EntityMaid.class, box)) {
            if (maid.isTamed() && maid.isOwner(player)) {
                maid.setSoundPackId(pack);
                n++;
            }
        }
        return n;
    }

    private static EntityMaid nearestOwnMaid(ICommandSender sender) {
        if (!(sender instanceof EntityPlayerMP player)) return null;
        AxisAlignedBB box = new AxisAlignedBB(
                player.posX - 16, player.posY - 8, player.posZ - 16,
                player.posX + 16, player.posY + 8, player.posZ + 16);
        EntityMaid best = null;
        double bestDist = Double.MAX_VALUE;
        for (EntityMaid maid : player.getServerWorld()
                .getEntitiesWithinAABB(EntityMaid.class, box)) {
            if (!maid.isTamed() || !maid.isOwner(player) || maid.isDead) continue;
            double d = maid.getDistanceSq(player);
            if (d < bestDist) { bestDist = d; best = maid; }
        }
        return best;
    }

    private static void msg(ICommandSender sender, String text) {
        sender.sendMessage(new TextComponentString(text));
    }
}
