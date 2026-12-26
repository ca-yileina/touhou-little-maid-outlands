package com.github.tartaricacid.touhoulittlemaid.compat.patchouli;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.util.ResourceLocation;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * <b>默认打开《记忆中的幻想乡》手册</b> —— 对齐 26.1
 * {@code compat/patchouli/OpenDefaultBook}。
 *
 * <p>Patchouli 在 1.12.2 是可选联动，本工程不把它作为编译期硬依赖，
 * 因此全部通过反射调用 API：兼容 {@code PatchouliAPI.get()} 单例与
 * {@code instance} 静态字段，兼容 {@code ResourceLocation} / {@code String}
 * 两种书 id 参数，以及带/不带 entry 参数的重载。Patchouli 缺席时静默返回。
 */
public final class OpenDefaultBook {

    private static final ResourceLocation BOOK_ID =
            new ResourceLocation(TouhouLittleMaid.MOD_ID, "memorizable_gensokyo");
    private static final String BOOK_ID_STRING = BOOK_ID.toString();

    /**
     * 任务 id → 手册条目（相对 {@code memorizable_gensokyo/<lang>/entries/}）。
     * 没有专属条目的任务统一落到「女仆工作模式」，兑现主界面「打开手册对应章节」。
     */
    private static final Map<String, String> TASK_ENTRIES = Map.ofEntries(
            Map.entry("danmaku_attack", "overview/gohei_and_danmaku"),
            Map.entry("farm", "maid/farm"),
            Map.entry("grass", "maid/farm"),
            Map.entry("snow", "maid/farm"),
            Map.entry("shears", "maid/farm"),
            Map.entry("cocoa", "maid/farm"),
            Map.entry("melon", "maid/farm"),
            Map.entry("sugar_cane", "maid/farm"),
            Map.entry("fishing", "maid/fishing"),
            Map.entry("feed", "maid/maid_meal"),
            Map.entry("milk", "maid/maid_meal"),
            Map.entry("honey", "other/honey"),
            Map.entry("board_games", "other/gomoku"),
            Map.entry("extinguishing", "other/extinguisher"));

    private OpenDefaultBook() {}

    /** 供主类/事件桥接调用：打开默认手册；失败返回 false，不抛异常。 */
    public static boolean open() {
        try {
            Class<?> apiClass = Class.forName("vazkii.patchouli.api.PatchouliAPI");
            Object api = resolveApi(apiClass);
            Object target = api != null ? api : apiClass;

            // 1) 实例 API：openBookGUI(ResourceLocation[, ResourceLocation]) / String 版
            if (invokeOpen(target, true, BOOK_ID, null)) return true;
            if (invokeOpen(target, true, BOOK_ID_STRING, null)) return true;

            // 2) 有些版本直接提供静态 openBookGUI(...)
            if (invokeOpen(apiClass, false, BOOK_ID, null)) return true;
            if (invokeOpen(apiClass, false, BOOK_ID_STRING, null)) return true;
        } catch (Throwable t) {
            TouhouLittleMaid.LOGGER.debug("[TLM/patchouli] 打开手册失败: {}", t.toString());
        }
        return false;
    }

    /**
     * 打开与当前女仆任务对应的手册章节；无法解析或反射失败时回退到落地页。
     */
    public static boolean open(String taskId) {
        String entry = taskId == null ? "maid/maid_task"
                : TASK_ENTRIES.getOrDefault(taskId, "maid/maid_task");
        try {
            Class<?> apiClass = Class.forName("vazkii.patchouli.api.PatchouliAPI");
            Object api = resolveApi(apiClass);
            Object target = api != null ? api : apiClass;
            Object entryRes = new ResourceLocation(TouhouLittleMaid.MOD_ID, entry);
            String entryStr = entryRes.toString();
            if (invokeOpen(target, true, BOOK_ID, entryRes)) return true;
            if (invokeOpen(target, true, BOOK_ID_STRING, entryStr)) return true;
            if (invokeOpen(apiClass, false, BOOK_ID, entryRes)) return true;
            if (invokeOpen(apiClass, false, BOOK_ID_STRING, entryStr)) return true;
        } catch (Throwable t) {
            TouhouLittleMaid.LOGGER.debug("[TLM/patchouli] 打开手册章节 {} 失败: {}", entry, t.toString());
        }
        return open();
    }

    /** 任务 id 对应的手册条目路径（门禁可核对与实际资源一致）。 */
    public static String entryForTask(String taskId) {
        return taskId == null ? "maid/maid_task"
                : TASK_ENTRIES.getOrDefault(taskId, "maid/maid_task");
    }

    static Object resolveApi(Class<?> apiClass) {
        // 大多数 1.12.2 版本：public static IPatchouliAPI get()
        try {
            Method get = apiClass.getMethod("get");
            Object value = get.invoke(null);
            if (value != null) return value;
        } catch (Throwable ignored) {
            // 继续尝试静态字段
        }
        for (String fieldName : new String[]{"instance", "INSTANCE", "api"}) {
            try {
                Field field = apiClass.getDeclaredField(fieldName);
                field.setAccessible(true);
                Object value = field.get(null);
                if (value != null) return value;
            } catch (Throwable ignored) {
                // 试下一个字段
            }
        }
        return null;
    }

    private static boolean invokeOpen(Object target, boolean instanceCall,
                                      Object book, Object entry) {
        if (target == null) return false;
        for (Method method : target.getClass().getMethods()) {
            if (!method.getName().equals("openBookGUI")) continue;
            Class<?>[] params = method.getParameterTypes();
            try {
                if (params.length == 1 && params[0].isInstance(book)) {
                    method.invoke(instanceCall ? target : null, book);
                    return true;
                }
                if (params.length == 2 && params[0].isInstance(book)
                        && entry != null && params[1].isInstance(entry)) {
                    method.invoke(instanceCall ? target : null, book, entry);
                    return true;
                }
            } catch (Throwable ignored) {
                // 换下一个重载
            }
        }
        return false;
    }
}
