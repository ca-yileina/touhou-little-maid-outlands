package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.sound.MaidSoundCatalog;
import com.github.tartaricacid.touhoulittlemaid.sound.MaidSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * <b>客户端女仆语音播放器</b> —— 对齐 26.1 {@code client/sound/data/MaidSoundInstance}。
 *
 * <p>1.12.2 的 {@code SoundHandler} 按 {@code sounds.json} 的键查真实 ogg，
 * 所以这里只负责把「事件键 + 当前语音包」翻译成一个已经注册过的 id，
 * 再包成 {@link PositionedSoundRecord} 丢给原版声音引擎 —— 混合、衰减、暂停
 * 全部复用原版，不自己开 {@code Source}。
 *
 * <p>加了四道保护，避免一屋子女仆把声音通道打爆：
 * <ol>
 *   <li>同一只女仆 400ms 内不重复播同一事件（{@code getHurtSound} 在火里会连续触发）；</li>
 *   <li>距离 &gt; 32 格直接跳过；</li>
 *   <li>解析不到资源时静默返回，不打印日志（未知语音包不该刷屏）；</li>
 *   <li>r18：按女仆 {@code soundFreq} 概率抑制（0% 静音）—— 对齐上游
 *       {@code MaidSoundFreqEvent}。环境音（{@code maid.mode.*}）已由
 *       {@code tickAmbientSound} 的间隔倍率体现频率，这里不重复抑制。</li>
 * </ol>
 */
@SideOnly(Side.CLIENT)
public final class MaidSoundPlayer {

    private static final Map<EntityMaid, Map<String, Long>> LAST_PLAY = new WeakHashMap<>();
    private static final long MIN_INTERVAL_MS = 400L;
    private static final double MAX_DISTANCE_SQ = 32.0 * 32.0;

    private MaidSoundPlayer() {}

    /** 播放一只女仆的某个语音事件；{@code baseKey} 取 {@link MaidSounds} 里的常量。 */
    public static void play(EntityMaid maid, String baseKey) {
        if (maid == null || baseKey == null || maidsTooFar(maid)) {
            return;
        }
        ResourceLocation id = MaidSounds.resolve(baseKey, maid.getSoundPackId());
        if (id == null) {
            return;
        }
        if (!passesSoundFrequency(maid, baseKey)) {
            return;
        }
        if (isThrottled(maid, baseKey)) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getSoundHandler() == null) {
            return;
        }
        SoundEvent event = new SoundEvent(id);
        mc.getSoundHandler().playSound(new PositionedSoundRecord(
                event, SoundCategory.NEUTRAL, 1.0F, pitchOf(maid),
                (float) maid.posX, (float) maid.posY, (float) maid.posZ));
    }

    /**
     * v32 语音包页试听：按<b>指定</b>语音包播放，不改女仆当前设置。
     * GUI 里选中包还没「应用」时用它预览，节流与距离保护同样生效。
     */
    public static void playPreview(EntityMaid maid, String packId, String baseKey) {
        if (maid == null || baseKey == null || packId == null || maidsTooFar(maid)) return;
        ResourceLocation id = MaidSounds.resolve(baseKey, packId);
        if (id == null) return;
        if (isThrottled(maid, "preview:" + baseKey)) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.getSoundHandler() == null) return;
        mc.getSoundHandler().playSound(new PositionedSoundRecord(
                new SoundEvent(id), SoundCategory.NEUTRAL, 1.0F, pitchOf(maid),
                (float) maid.posX, (float) maid.posY, (float) maid.posZ));
    }

    private static boolean maidsTooFar(EntityMaid maid) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null) {
            return true;
        }
        return mc.player.getDistanceSq(maid) > MAX_DISTANCE_SQ;
    }

    /**
     * r18：对齐上游 {@code MaidSoundFreqEvent} —— 非环境音按女仆 {@code soundFreq}
     * 概率抑制（0% 完全静音）。只应在真正要播放时调用；被抑制的这次不占用节流窗口。
     */
    private static boolean passesSoundFrequency(EntityMaid maid, String baseKey) {
        if (MaidSoundCatalog.isAmbientEvent(baseKey)) return true;
        int freq = maid.getConfigData().soundFreq();
        if (freq >= 100) return true;
        return MaidSoundCatalog.passesFrequency(freq, maid.getRNG().nextFloat());
    }

    /** 同一只女仆 400ms 内不重复播「同一事件」（按事件键分开计时；只在确认播放时记账）。 */
    private static boolean isThrottled(EntityMaid maid, String baseKey) {
        long now = System.currentTimeMillis();
        Map<String, Long> perKey = LAST_PLAY.computeIfAbsent(maid, k -> new HashMap<>());
        Long last = perKey.get(baseKey);
        if (last != null && now - last < MIN_INTERVAL_MS) {
            return true;
        }
        perKey.put(baseKey, now);
        return false;
    }

    /** 上游 {@code MaidSoundInstance} 用实体的随机数做轻微音高扰动，避免机械重复。 */
    private static float pitchOf(EntityMaid maid) {
        return 0.94F + maid.getRNG().nextFloat() * 0.12F;
    }

    /** 便于真机排查：返回当前是否解析得到某事件（不播放）。 */
    public static boolean canPlay(EntityMaid maid, String baseKey) {
        return MaidSounds.resolve(baseKey, maid.getSoundPackId()) != null;
    }
}
