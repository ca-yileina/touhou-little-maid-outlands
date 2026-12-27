package com.github.tartaricacid.touhoulittlemaid.compat.patchouli;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.block.MaidAltarBuilder;
import net.minecraft.block.BlockColored;
import net.minecraft.init.Blocks;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.util.ResourceLocation;

import java.lang.reflect.Method;
import java.util.function.Predicate;

/**
 * <b>向 Patchouli 注册祭坛多方块结构</b> —— 对齐 26.1
 * {@code compat/patchouli/MultiblockRegistry#init}。
 *
 * <p>注册后手册里的 {@code "type": "multiblock", "multiblock_id": "touhou_little_maid:altar"}
 * 才能显示可旋转 3D 预览与「眼睛」实景对齐按钮，玩家照着摆即可，不必猜
 * 「第四层中间偏左」是哪一格。
 *
 * <p>零硬依赖：Patchouli 是可选联动，本工程不把它放进编译类路径，
 * 全部通过反射调用 {@code PatchouliAPI.instance} 的 1.12.2 接口。
 * 方块判定直接复用 {@link MaidAltarBuilder#isPillar} / {@link MaidAltarBuilder#isTorii}，
 * 保证手册预览和真实建造认的是同一套方块（原木含 LOG2 与 logWood OreDictionary，
 * 鸟居认红羊毛/红混凝土）。
 */
public final class MultiblockRegistry {

    private static final ResourceLocation ALTAR_ID =
            new ResourceLocation(TouhouLittleMaid.MOD_ID, "altar");

    /**
     * 6 行 × 8 列 × 8 字符，行序自上而下（row 0 = y=5，row 5 = y=0）；
     * 字符串下标 = x，字符下标 = z。与上游 26.1.2 的 {@code TEMPLATE} 逐字一致，
     * 也已核对与 {@code MaidAltarStructure.SOUTH} 的 38 个单元格完全相同。
     *
     * <p>{@code '0'} 是 Patchouli 的锚点（必须是 AIR）：位于 (4,0,7)，
     * 正好是鸟居前方底层的空格，预览时贴着玩家准星所指方块的顶面放置。
     */
    private static final String[][] TEMPLATE = {
            {"        ", "       R", "       R", "       R", "       R", "       R", "       R", "        "},
            {"        ", "        ", "       R", "        ", "        ", "       R", "        ", "        "},
            {"        ", "       R", "       R", "       R", "       R", "       R", "       R", "        "},
            {"  O  O  ", "        ", "O      R", "        ", "        ", "O      R", "        ", "  O  O  "},
            {"  O  O  ", "        ", "O      R", "        ", "        ", "O      R", "        ", "  O  O  "},
            {"  O  O  ", "        ", "O      R", "        ", "       0", "O      R", "        ", "  O  O  "}
    };

    private MultiblockRegistry() {}

    /** 在 {@code onInit} 调用：此时 Patchouli 的 preInit 已把真实 API 赋给 {@code instance}。 */
    public static void init() {
        if (!PatchouliCompat.isLoaded()) return;
        try {
            Class<?> apiClass = Class.forName("vazkii.patchouli.api.PatchouliAPI");
            Object api = OpenDefaultBook.resolveApi(apiClass);
            try {
                Object fieldApi = apiClass.getField("instance").get(null);
                if (fieldApi != null && !isStub(fieldApi)) api = fieldApi;
            } catch (Throwable ignored) {
                // resolveApi 已覆盖该字段，继续
            }
            if (api == null || isStub(api)) {
                TouhouLittleMaid.LOGGER.warn("[TLM/patchouli] API 尚未就绪，跳过祭坛多方块注册");
                return;
            }
            Object pillar = predicateMatcher(api, Blocks.LOG.getDefaultState(), MaidAltarBuilder::isPillar);
            Object torii = predicateMatcher(api,
                    Blocks.WOOL.getDefaultState().withProperty(BlockColored.COLOR, EnumDyeColor.RED),
                    MaidAltarBuilder::isTorii);
            if (pillar == null || torii == null) return;

            Object any = noArg(api, "anyMatcher");
            Object air = noArg(api, "airMatcher");
            Object multiblock = makeMultiblock(api,
                    'O', pillar,
                    'R', torii,
                    ' ', any,
                    '0', air);
            if (multiblock == null) return;

            for (Method method : api.getClass().getMethods()) {
                if (!method.getName().equals("registerMultiblock") || method.getParameterCount() != 2) continue;
                if (!method.getParameterTypes()[0].isInstance(ALTAR_ID)) continue;
                if (!method.getParameterTypes()[1].isInstance(multiblock)) continue;
                method.invoke(api, ALTAR_ID, multiblock);
                TouhouLittleMaid.LOGGER.info("[TLM/patchouli] 已注册祭坛多方块 {}", ALTAR_ID);
                return;
            }
            TouhouLittleMaid.LOGGER.warn("[TLM/patchouli] 未找到 registerMultiblock，祭坛预览将走内联模板");
        } catch (Throwable t) {
            // 手册条目自带内联 SerializedMultiblock 兜底，这里失败不影响游戏与手册打开
            TouhouLittleMaid.LOGGER.warn("[TLM/patchouli] 注册祭坛多方块失败: {}", t.toString());
        }
    }

    private static boolean isStub(Object api) {
        return api.getClass().getName().contains("StubPatchouliAPI");
    }

    private static Object noArg(Object api, String name) {
        try {
            Method m = api.getClass().getMethod(name);
            return m.invoke(api);
        } catch (Throwable t) {
            TouhouLittleMaid.LOGGER.debug("[TLM/patchouli] {} 不可用: {}", name, t.toString());
            return null;
        }
    }

    private static Object predicateMatcher(Object api, net.minecraft.block.state.IBlockState display,
                                          Predicate<net.minecraft.block.state.IBlockState> predicate) {
        try {
            for (Method m : api.getClass().getMethods()) {
                if (!m.getName().equals("predicateMatcher") || m.getParameterCount() != 2) continue;
                if (!m.getParameterTypes()[0].isInstance(display)) continue;
                if (!m.getParameterTypes()[1].isInstance(predicate)) continue;
                return m.invoke(api, display, predicate);
            }
        } catch (Throwable t) {
            TouhouLittleMaid.LOGGER.debug("[TLM/patchouli] predicateMatcher 不可用: {}", t.toString());
        }
        return null;
    }

    /**
     * 反射调用 {@code IMultiblock makeMultiblock(String[][] pattern, Object... targets)}。
     *
     * <p>r48 修正：变参在反射里是<b>单个</b> {@code Object[]} 形参。
     * 旧代码把 {@code pairs} 摊平成 {@code pairs.length + 1} 个实参直接 {@code invoke}，
     * 必然抛 {@code IllegalArgumentException}（参数个数不匹配）并被 catch 吞掉，
     * 于是 3D 预览的谓词匹配器（任意原木/红混凝土）永远注册不上，只剩内联
     * {@code minecraft:log} 模板。这里把参数打包成 {@code new Object[]{TEMPLATE, pairs}}。
     */
    static Object[] makeMultiblockArgs(Object[][] template, Object... pairs) {
        return new Object[]{template, pairs};
    }

    private static Object makeMultiblock(Object api, Object... pairs) {
        try {
            for (Method m : api.getClass().getMethods()) {
                if (!m.getName().equals("makeMultiblock") || m.getParameterCount() != 2) continue;
                if (!m.getParameterTypes()[0].isInstance(TEMPLATE)) continue;
                if (!m.getParameterTypes()[1].isArray()) continue;
                // 1.12.2 Patchouli 的签名是 makeMultiblock(String[][], Object...)
                Object result = m.invoke(api, makeMultiblockArgs(TEMPLATE, pairs));
                if (result != null) {
                    return result;
                }
                // 兜底：极少数版本把变参展开成多个参数（不接受 Object[] 包装）时再摊平试一次
                Object[] flat = new Object[pairs.length + 1];
                flat[0] = TEMPLATE;
                System.arraycopy(pairs, 0, flat, 1, pairs.length);
                return m.invoke(api, flat);
            }
        } catch (Throwable t) {
            TouhouLittleMaid.LOGGER.warn("[TLM/patchouli] makeMultiblock 调用失败: {}", t.toString());
        }
        return null;
    }
}
