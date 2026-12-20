package com.github.tartaricacid.touhoulittlemaid.advancements;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.advancements.ICriterionInstance;
import net.minecraft.advancements.ICriterionTrigger;
import net.minecraft.advancements.PlayerAdvancements;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.JsonUtils;
import net.minecraft.util.ResourceLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * <b>女仆事件触发器</b> —— 1.12.2 版，对齐上游 26.1
 * {@code advancements/maid/MaidEventTrigger}。
 *
 * <p>上游用 {@code SimpleCriterionTrigger} + Codec 描述一个带 {@code event} 字符串的
 * criterion；1.12.2 没有该基类，也没有 Codec，因此这里按原版
 * {@code KilledTrigger} 的范式手写 {@link ICriterionTrigger}：
 *
 * <ul>
 *   <li>{@link Instance} 持有 {@code eventName}，JSON 里由 {@code "event": "xxx"} 反序列化；</li>
 *   <li>{@link #trigger(EntityPlayerMP, String)} 遍历该玩家的监听器，event 名匹配才
 *       {@code grantCriterion}，未匹配的成就不会误触发；</li>
 *   <li>触发器 id 为 {@code touhou_little_maid:maid_event}，与生成的成就 JSON 中
 *       {@code criteria.*.trigger} 字段一致。</li>
 * </ul>
 *
 * <p>注册入口见 {@link #register()}，必须在服务器加载成就 JSON 之前调用
 * （{@code FMLPreInitializationEvent}），否则 JSON 解析时会因找不到 trigger id 而报错。
 */
public final class MaidEventTrigger implements ICriterionTrigger<MaidEventTrigger.Instance> {

    /** 与成就 JSON 中 trigger 字段一致。 */
    public static final ResourceLocation ID =
            new ResourceLocation(TouhouLittleMaid.MOD_ID, "maid_event");

    /** 单例：{@link CriteriaTriggers#register} 全局只应注册一个实例。 */
    public static final MaidEventTrigger INSTANCE = new MaidEventTrigger();

    private final Map<PlayerAdvancements, Listeners> listeners = new HashMap<>();

    private MaidEventTrigger() {}

    /** 在 FMLPreInitializationEvent 调用，注册到原版触发器表。 */
    public static void register() {
        net.minecraft.advancements.CriteriaTriggers.register(INSTANCE);
    }

    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @Override
    public void addListener(PlayerAdvancements player, Listener<Instance> listener) {
        Listeners set = listeners.computeIfAbsent(player, Listeners::new);
        set.add(listener);
    }

    @Override
    public void removeListener(PlayerAdvancements player, Listener<Instance> listener) {
        Listeners set = listeners.get(player);
        if (set != null) {
            set.remove(listener);
            if (set.isEmpty()) listeners.remove(player);
        }
    }

    @Override
    public void removeAllListeners(PlayerAdvancements player) {
        listeners.remove(player);
    }

    @Override
    public Instance deserializeInstance(JsonObject json, JsonDeserializationContext context) {
        String event = JsonUtils.getString(json, "event");
        return new Instance(event);
    }

    /**
     * 触发一个女仆事件。只有拥有对应 event 名 criterion 的成就会被授予。
     *
     * @param player    服务端玩家（必须是 {@code EntityPlayerMP}，客户端上下文应跳过）
     * @param eventName 事件名，见 {@link MaidAchievements}
     */
    public void trigger(EntityPlayerMP player, String eventName) {
        if (player == null || player.world != null && player.world.isRemote) return;
        Listeners set = listeners.get(player.getAdvancements());
        if (set != null) set.trigger(eventName);
    }

    /** criterion 实例：只按 event 名匹配。 */
    public static final class Instance implements ICriterionInstance {
        private final String eventName;

        public Instance(String eventName) {
            this.eventName = eventName;
        }

        @Override
        public ResourceLocation getId() {
            return ID;
        }

        public boolean matches(String eventNameIn) {
            return this.eventName.equals(eventNameIn);
        }
    }

    /** 单个玩家的监听器集合，授权逻辑照抄原版 KilledTrigger$Listeners。 */
    private static final class Listeners {
        private final PlayerAdvancements playerAdvancements;
        private final Set<Listener<Instance>> listeners = new HashSet<>();

        Listeners(PlayerAdvancements playerAdvancements) {
            this.playerAdvancements = playerAdvancements;
        }

        boolean isEmpty() {
            return listeners.isEmpty();
        }

        void add(Listener<Instance> listener) {
            listeners.add(listener);
        }

        void remove(Listener<Instance> listener) {
            listeners.remove(listener);
        }

        void trigger(String eventName) {
            List<Listener<Instance>> toGrant = null;
            for (Listener<Instance> listener : listeners) {
                if (listener.getCriterionInstance().matches(eventName)) {
                    if (toGrant == null) toGrant = new ArrayList<>();
                    toGrant.add(listener);
                }
            }
            if (toGrant != null) {
                for (Listener<Instance> listener : toGrant) {
                    listener.grantCriterion(playerAdvancements);
                }
            }
        }
    }
}
