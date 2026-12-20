package com.github.tartaricacid.touhoulittlemaid.api;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.item.bauble.MaidBaubleEffect;
import net.minecraft.item.ItemStack;

/**
 * 对外扩展 API（稳定门面）。
 *
 * <p>老 1.12.2 主类里本来就有 {@code LittleMaidAPI.setInstance(new LittleMaidAPIImpl())}
 * 这一层 api/internal 分层 —— 这里保留并按 26.1 的 {@code api/} + {@code internal/}
 * 语义整理。第三方模组与脚本只依赖本包，不碰 internal。
 *
 * <p><b>当前暴露的是「已存在且稳定」的只读能力</b>：饰品查询、任务查询、静音查询。
 * 这些方法全部委托给内部已有的 Manager（见 {@code LittleMaidAPIImpl}），不含新机制、
 * 不改变游戏行为——目的是让 API 表面从空壳变成真实可用，而不是发明一套并行系统。
 * 需要写入/注册的扩展点（自定义任务/背包/饰品）等对应 Manager 暴露注册接口后再追加，
 * 避免把不可兑现的方法塞进 API 造成新的占位符。
 */
public interface LittleMaidAPI {

    /** 该物品是否已绑定为女仆饰品。 */
    boolean isBauble(ItemStack stack);

    /** 取物品绑定的饰品效果；未绑定返回 null。 */
    MaidBaubleEffect getBaubleEffect(ItemStack stack);

    /** 任务 id 是否有可用执行器。 */
    boolean hasTask(String taskId);

    /** 当前已注册的任务执行器数量。 */
    int taskCount();

    /** 该女仆佩戴的饰品是否含静音效果。 */
    boolean isMuted(EntityMaid maid);

    static LittleMaidAPI instance() { return Holder.INSTANCE; }

    static void setInstance(LittleMaidAPI api) { Holder.INSTANCE = api; }

    /** 用嵌套类持有，避免 static 可变字段直接暴露。 */
    final class Holder {
        static LittleMaidAPI INSTANCE = new Noop();
        private Holder() {}

        /**
         * 默认空实现：所有查询返回安全默认值。
         *
         * <p>仅在内部实现尚未安装时短暂生效（例如模组未初始化就被第三方查询），
         * 保证 API 调用不会 NPE。主类启动时会 setInstance 真实实现覆盖它。
         */
        private static final class Noop implements LittleMaidAPI {
            @Override public boolean isBauble(ItemStack stack) { return false; }
            @Override public MaidBaubleEffect getBaubleEffect(ItemStack stack) { return null; }
            @Override public boolean hasTask(String taskId) { return false; }
            @Override public int taskCount() { return 0; }
            @Override public boolean isMuted(EntityMaid maid) { return false; }
        }
    }
}
