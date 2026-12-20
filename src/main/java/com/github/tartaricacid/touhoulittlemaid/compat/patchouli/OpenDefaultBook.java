package com.github.tartaricacid.touhoulittlemaid.compat.patchouli;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import net.minecraft.util.ResourceLocation;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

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

    private static Object resolveApi(Class<?> apiClass) {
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
                if (params.length == 2 && params[0].isInstance(book)) {
                    if (entry == null && params[1].isPrimitive()) continue;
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
