package com.github.tartaricacid.touhoulittlemaid.data;

import com.github.tartaricacid.touhoulittlemaid.network.MaidNetwork;
import com.github.tartaricacid.touhoulittlemaid.network.MaidPowerPacket;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.MathHelper;

/**
 * <b>玩家 P 点（Power）</b>—— 对齐 26.1 {@code data/PowerAttachment}。
 *
 * <p>上游用 NeoForge 的 {@code AttachmentType} 挂在玩家身上；1.12.2 没有 Attachment，
 * 这里用 {@code EntityPlayer.getEntityData()} 里的 {@code PlayerPersisted} 子标签 ——
 * 这是 1.12.2 唯一「跨死亡保留」的通用玩家附加数据位。
 *
 * <p>数值语义与上游一致：内部 0.0 ~ 5.0，P 点实体携带的整数值是它的 100 倍
 * （{@code value / 100.0f}）。祭坛配方里的 {@code power: 0.2} 就是 20 P 点。
 */
public final class MaidPower {

    /** 上限，对齐上游 {@code PowerAttachment.MAX_POWER = 5.0f}。 */
    public static final float MAX = 5.0F;

    /** 客户端侧缓存，供 HUD 直接读（服务端不回写）。 */
    public static volatile float clientValue;

    private static final String PERSISTED = "PlayerPersisted";
    private static final String KEY = "TLMPower";

    private MaidPower() {}

    private static NBTTagCompound root(EntityPlayer player) {
        NBTTagCompound data = player.getEntityData();
        if (!data.hasKey(PERSISTED)) {
            data.setTag(PERSISTED, new NBTTagCompound());
        }
        return data.getCompoundTag(PERSISTED);
    }

    public static float get(EntityPlayer player) {
        return root(player).getFloat(KEY);
    }

    public static void set(EntityPlayer player, float value) {
        root(player).setFloat(KEY, MathHelper.clamp(value, 0.0F, MAX));
        sync(player);
    }

    /** 加 P 点，超出上限的部分直接丢弃（上游 {@code add} 也是截断）。 */
    public static void add(EntityPlayer player, float delta) {
        set(player, get(player) + delta);
    }

    /**
     * 扣 P 点。不足时<b>不动</b>并返回 false —— 上游在扣之前先比较，
     * 这里把「比较 + 扣」合成一次原子操作，避免两个玩家抢同一个祭坛时扣成负数。
     */
    public static boolean consume(EntityPlayer player, float cost) {
        float now = get(player);
        if (now < cost) {
            return false;
        }
        set(player, now - cost);
        return true;
    }

    /** 把服务端的值推给客户端 HUD。 */
    private static void sync(EntityPlayer player) {
        syncToClient(player);
    }

    /**
     * 登录时补一次初始同步：{@link #clientValue} 只在收到 {@link MaidPowerPacket}
     * 时才赋值，而此前只有 {@link #set} 会发该包。玩家重进后存档里的 P 点
     * 不会主动下发，HUD 会一直显示 0 直到下一次 P 点变动。
     */
    public static void syncToClient(EntityPlayer player) {
        if (player instanceof EntityPlayerMP serverPlayer) {
            MaidNetwork.sendTo(new MaidPowerPacket(get(player)), serverPlayer);
        }
    }
}
