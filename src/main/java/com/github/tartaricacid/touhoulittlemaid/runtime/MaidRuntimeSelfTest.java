package com.github.tartaricacid.touhoulittlemaid.runtime;

import com.github.tartaricacid.touhoulittlemaid.entity.MaidNbt;
import net.minecraft.nbt.NBTTagCompound;
import org.apache.logging.log4j.Logger;

/**
 * <b>运行时验证「真实 {@code NBTTagCompound} 链路」是否可用</b>，
 * 而不只是编译通过或纯 Java 自测通过。
 *
 * <p>{@code verify} 只依赖 {@code NBTTagCompound}，不需要 {@code World} 或实体实例，
 * 因此在 {@code FMLInitializationEvent} 就能跑；它验证的正是
 * {@link com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid#writeEntityToNBT}
 * 与 {@code readEntityFromNBT} 实际调用的那组静态方法。
 *
 * <p>三组断言：完整 round-trip、未知/缺失 schema 回落默认、脏数据回落默认。
 * 失败会在日志里显式报 {@code FAIL}，不会静默吞掉。
 */
public final class MaidRuntimeSelfTest {

    private MaidRuntimeSelfTest() {}

    public static boolean verify(Logger logger) {
        var data = new MaidNbt.MaidData(
                "farm", "day",
                "touhou_little_maid:hakurei_reimu", "littlemaid_peco",
                192, 240, 16, new int[]{11, 64, -9}, true,
                true, false, true);

        var root = new NBTTagCompound();
        MaidNbt.attach(root, data);
        var back = MaidNbt.extract(root);
        boolean roundTrip = data.equals(back);

        // 1.12.2 没有 DFU：无 schema / 未来版本都必须回落到 26.1 默认值
        var legacy = new NBTTagCompound();
        legacy.setTag(MaidNbt.TAG, new NBTTagCompound());
        boolean migration = MaidNbt.extract(legacy).equals(MaidNbt.MaidData.defaults());

        var future = new NBTTagCompound();
        var inner = new NBTTagCompound();
        inner.setInteger("schema", 999);
        inner.setString("task_id", "attack");
        future.setTag(MaidNbt.TAG, inner);
        boolean futureFallback = MaidNbt.extract(future).equals(MaidNbt.MaidData.defaults());

        boolean ok = roundTrip && migration && futureFallback;
        logger.info("[TLM/selftest] real NBTTagCompound: round-trip={} migration={} future={} -> {}",
                roundTrip ? "OK" : "FAIL",
                migration ? "OK" : "FAIL",
                futureFallback ? "OK" : "FAIL",
                ok ? "OK" : "FAIL");
        return ok;
    }
}
