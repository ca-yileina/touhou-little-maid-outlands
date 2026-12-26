package com.github.tartaricacid.touhoulittlemaid.command;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.playbook.AttackGroupsCodec;
import com.github.tartaricacid.touhoulittlemaid.playbook.MonsterType26;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code /tlm attack} —— 为<em>当前女仆</em>配置攻击目标类型（对齐上游
 * {@code AttackTaskConfigGui} 的实体类型映射，命令是无 GUI 环境下的等价入口）。
 *
 * <p>目标女仆的选取：优先取 sender 视线命中的女仆；否则取 8 格内该玩家拥有的最近女仆。
 */
public final class CommandMaidAttack {

    private CommandMaidAttack() {}

    public static boolean owns(String sub) {
        return "attack".equalsIgnoreCase(sub);
    }

    public static void handle(MinecraftServer server, ICommandSender sender, String[] args) {
        if (!(sender instanceof EntityPlayer player)) {
            msg(sender, "[TLM] 该命令只能由玩家执行");
            return;
        }

        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";
        // build196：entity 子命令只查准星实体 id，不依赖女仆。旧版无条件先 pickMaid，
        // 玩家身边没有自己的女仆时会被「附近没有你的女仆」提前拦截，导致这个纯查询
        // 子命令在最需要它的时候（还没生成女仆、想先查 id）反而用不了。前置处理。
        if ("entity".equals(sub)) {
            showEntityId(sender, player);
            return;
        }

        EntityMaid maid = pickMaid(player);
        if (maid == null) {
            msg(sender, "[TLM] 附近没有你的女仆（看向一只女仆，或站在它 8 格内）");
            return;
        }

        switch (sub) {
            case "list" -> list(sender, maid);
            case "set" -> set(sender, maid, args);
            case "clear" -> clear(sender, maid, args);
            case "entity" -> showEntityId(sender, player);
            default -> msg(sender, "用法: /tlm attack <list|set|clear|entity> ...");
        }
    }

    /** 打印视线前方最近实体的 id，方便玩家知道 set 时该填什么。 */
    private static void showEntityId(ICommandSender sender, EntityPlayer player) {
        Entity looked = lookedEntity(player, 8.0D);
        if (looked == null) {
            msg(sender, "[TLM] 视线前方 8 格内没有实体");
            return;
        }
        String id = net.minecraft.entity.EntityList.getEntityString(looked);
        msg(sender, "[TLM] 视线实体 id = " + id + "（set 时用这个字符串）");
    }

    private static void list(ICommandSender sender, EntityMaid maid) {
        Map<String, MonsterType26> groups = maid.attackGroups();
        if (groups.isEmpty()) {
            msg(sender, "[TLM] " + maidName(maid) + " 未配置攻击类型（走默认：敌对生物主动打，中立被惹才打）");
        } else {
            msg(sender, "[TLM] " + maidName(maid) + " 的攻击配置:");
            groups.forEach((id, type) -> msg(sender, "  " + id + " = " + type));
        }
        msg(sender, "  配置: /tlm attack set <实体id> <friendly|neutral|hostile>");
        msg(sender, "  查实体id: 看着实体输入 /tlm attack entity；取消: /tlm attack clear <实体id>");
    }

    private static void set(ICommandSender sender, EntityMaid maid, String[] args) {
        if (args.length < 4) {
            msg(sender, "用法: /tlm attack set <实体id> <friendly|neutral|hostile>");
            return;
        }
        MonsterType26 type = MonsterType26.parse(args[3]);
        if (type == null) {
            msg(sender, "[TLM] 未知类型: " + args[3] + "（可用 friendly/neutral/hostile）");
            return;
        }
        maid.setAttackType(args[2], type);
        msg(sender, "[TLM] " + maidName(maid) + ": " + args[2] + " → " + type);
    }

    private static void clear(ICommandSender sender, EntityMaid maid, String[] args) {
        if (args.length < 3) {
            msg(sender, "用法: /tlm attack clear <实体id>");
            return;
        }
        maid.setAttackType(args[2], null);
        msg(sender, "[TLM] " + maidName(maid) + " 已移除 " + args[2] + " 的攻击配置");
    }

    private static String maidName(EntityMaid maid) {
        return maid.hasCustomName() ? "「" + maid.getCustomNameTag() + "」" : "女仆";
    }

    /** r45：Tab 补全用——目标女仆当前已配置的实体 id（没有女仆返回空表）。 */
    public static List<String> configuredIds(EntityPlayer player) {
        EntityMaid maid = player == null ? null : pickMaid(player);
        return maid == null ? List.of() : new java.util.ArrayList<>(maid.attackGroups().keySet());
    }

    /**
     * r45：把玩家输入的实体 id 对到 {@code EntityList} 的真实键上（图形界面与数据包共用）。
     * 接受 {@code zombie}、{@code Zombie}、{@code minecraft:zombie}；查不到返回 {@code null}。
     * 配置表的键始终用 {@code EntityList#getEntityString} 的原样写法，与索敌查表一致。
     */
    public static String resolveEntityId(String raw) {
        String id = AttackGroupsCodec.normalizeEntityId(raw);
        if (id == null) return null;
        java.util.Set<String> names = registeredEntityIds();
        if (names.contains(id)) return id;
        // 玩家常省略原版命名空间：zombie → minecraft:zombie
        if (id.indexOf(':') < 0 && names.contains("minecraft:" + id)) return "minecraft:" + id;
        return null;
    }

    /** {@code EntityList} 里全部实体 id 的字符串形式（与 {@code getEntityString} 同写法）。 */
    public static java.util.Set<String> registeredEntityIds() {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (net.minecraft.util.ResourceLocation rl : net.minecraft.entity.EntityList.getEntityNameList()) {
            out.add(rl.toString());
        }
        return out;
    }

    /** 优先视线前方的女仆，否则 8 格内玩家拥有的最近女仆。 */
    private static EntityMaid pickMaid(EntityPlayer player) {
        Entity looked = lookedEntity(player, 8.0D);
        if (looked instanceof EntityMaid lookedMaid && player == lookedMaid.getOwner()) {
            return lookedMaid;
        }
        EntityMaid best = null;
        double bestDist = Double.MAX_VALUE;
        List<EntityMaid> near = player.world.getEntitiesWithinAABB(EntityMaid.class,
                new AxisAlignedBB(player.posX - 8, player.posY - 8, player.posZ - 8,
                        player.posX + 8, player.posY + 8, player.posZ + 8));
        for (EntityMaid m : near) {
            if (m.getOwner() != player) continue;
            double d = m.getDistanceSq(player);
            if (d < bestDist) { bestDist = d; best = m; }
        }
        return best;
    }

    /** 视线方向单位向量与实体中心夹角最小、且在 reach 内、dot>0.9 的实体。 */
    private static Entity lookedEntity(EntityPlayer player, double reach) {
        Vec3d eyes = new Vec3d(player.posX, player.posY + player.eyeHeight, player.posZ);
        Vec3d look = player.getLookVec();
        Entity best = null;
        double bestDot = 0.9D;
        List<Entity> candidates = player.world.getEntitiesWithinAABB(Entity.class,
                new AxisAlignedBB(player.posX - reach, player.posY - reach, player.posZ - reach,
                        player.posX + reach, player.posY + reach, player.posZ + reach));
        for (Entity e : candidates) {
            if (e == player) continue;
            Vec3d to = new Vec3d(e.posX, e.posY + e.height * 0.5D, e.posZ).subtract(eyes);
            double dist = Math.sqrt(to.x * to.x + to.y * to.y + to.z * to.z);
            if (dist < 1.0E-4 || dist > reach) continue;
            double dot = look.dotProduct(to.normalize());
            if (dot > bestDot) { bestDot = dot; best = e; }
        }
        return best;
    }

    private static void msg(ICommandSender sender, String text) {
        sender.sendMessage(new TextComponentString(text));
    }
}
