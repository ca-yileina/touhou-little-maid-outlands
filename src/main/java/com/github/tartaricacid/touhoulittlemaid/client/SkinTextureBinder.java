package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackIconStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>动态皮肤贴图绑定器</b> —— 把下载来的皮肤 PNG 变成 1.12.2 能用的
 * {@link ResourceLocation}。这是「下载完立刻能换」的最后一环。
 *
 * <p>26.1 用 GeckoLib 的 {@code CustomPackTextureLoader} +
 * {@code ResourceAccessor} 把模型包贴图注册进 {@code Identifier} 空间；
 * 1.12.2 侧等价物是 {@link Minecraft#getTextureManager()} +
 * {@link DynamicTexture} + {@code TextureManager.getDynamicTextureLocation}。
 *
 * <p>本类<b>只在物理客户端被实例化</b>（由 {@link ClientProxy} 调用），
 * 因此服务端不会加载 {@code net.minecraft.client.*}。
 * 传入的是 {@code byte[]}（来自零 MC 依赖的 {@code SkinPackRegistry}），
 * 客户端才转成 {@link BufferedImage}，两侧解耦。
 */
public final class SkinTextureBinder {

    private static final SkinTextureBinder INSTANCE = new SkinTextureBinder();
    private final Map<String, ResourceLocation> cache = new ConcurrentHashMap<>();
    /** v91 换肤页「包头像」缓存：packId → 统一 16×16 的动态贴图。 */
    private final Map<String, ResourceLocation> iconCache = new ConcurrentHashMap<>();

    /** 包头像统一边长：上游 {@code drawTabIcon} 就画 16×16。 */
    public static final int ICON_SIZE = 16;

    /**
     * build239：单张贴图的解码像素上限。皮肤贴图正常 ≤ 128×128；设 4096×4096
     * 上界以挡住「解压炸弹」PNG（文件仅几十 KB，IHDR 声明极大宽高，ImageIO.read
     * 会先按声明分配 pixel buffer 导致 OOM）。超过上限直接拒绝，不进 ImageIO。
     */
    private static final int MAX_TEXTURE_DIM = 4096;

    private SkinTextureBinder() {}

    public static SkinTextureBinder get() { return INSTANCE; }

    /**
     * 读 PNG 的 IHDR 头校验宽高，防止畸形 PNG 触发 ImageIO 的 OOM / Error。
     *
     * @return true=尺寸可接受；false=非 PNG 或宽高超限（调用方安全回落）
     */
    private static boolean pngSizeSafe(byte[] png) {
        // PNG 签名 8 字节 + IHDR 长度 4 + 类型 4 + 宽 4 + 高 4
        if (png == null || png.length < 24) return false;
        int sig = 0x89504E47;
        if (((png[0] & 0xFF) << 24 | (png[1] & 0xFF) << 16
                | (png[2] & 0xFF) << 8 | (png[3] & 0xFF)) != sig) {
            return true; // 非 PNG（如 JPG），交给 ImageIO 自行判定，不在此拦截
        }
        int w = (png[16] & 0xFF) << 24 | (png[17] & 0xFF) << 16
                | (png[18] & 0xFF) << 8 | (png[19] & 0xFF);
        int h = (png[20] & 0xFF) << 24 | (png[21] & 0xFF) << 16
                | (png[22] & 0xFF) << 8 | (png[23] & 0xFF);
        boolean safe = w > 0 && h > 0 && w <= MAX_TEXTURE_DIM && h <= MAX_TEXTURE_DIM;
        if (!safe) {
            TouhouLittleMaid.LOGGER.warn("[TLM/skin] 贴图像素尺寸超限 {}x{}（上限 {}），拒绝解码防 OOM",
                    w, h, MAX_TEXTURE_DIM);
        }
        return safe;
    }

    /**
     * 按 {@code modelId} 查运行时注册表并绑定贴图。
     *
     * @return 动态 {@link ResourceLocation}；未注册/贴图损坏时返回 {@code null}，
     *         由渲染器回落到内置的 4 套贴图。
     */
    public ResourceLocation bind(String modelId) {
        if (modelId == null || TouhouLittleMaid.SKINS == null) return null;
        var entry = TouhouLittleMaid.SKINS.registry().find(modelId).orElse(null);
        if (entry == null) return null;
        return cache.computeIfAbsent(modelId, id -> create(id, entry.texturePng()));
    }

    private ResourceLocation create(String modelId, byte[] png) {
        if (!pngSizeSafe(png)) return null;
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null) {
                TouhouLittleMaid.LOGGER.warn("[TLM/skin] 贴图解不开（ImageIO 返回 null）: {} ({} 字节)", modelId, png.length);
                return null;
            }
            // v98：把「尺寸 / 不透明比例」打进日志。下载包变灰白只有两种可能：
            //   ① 贴图没解码对（不透明比例 0 或极低）；
            //   ② 解码对了但 UV/尺寸对不上（比例正常却仍是灰块）。
            // 记一行就能在用户日志里区分，不必再反复猜。
            int opaque = 0;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    if (((image.getRGB(x, y) >>> 24) & 0xFF) > 8) opaque++;
                }
            }
            int total = Math.max(1, image.getWidth() * image.getHeight());
            if (opaque == 0) {
                TouhouLittleMaid.LOGGER.warn(
                        "[TLM/skin] 贴图全透明，按原图使用（不填灰）: {} {}x{} type={}",
                        modelId, image.getWidth(), image.getHeight(), image.getType());
            }
            // v94：下载模型的贴图与内置模型一样，必须就地净化透明像素 RGB。
            // 上游 26.1 靠 entityCutout 的 alpha test 丢弃透明片元，1.12.2 的
            // SauriaLib 只开 blend 不做 alpha test；下游贴图 77.8% 是 alpha=0
            // 的透明像素，其残留的蓝白格子 / 青绿色 RGB 会在 GUI 缩小预览时
            // 被 mipmap 平均成半透明杂色块渗出（实机 17391 / 17392）。
            // 净化只改 alpha<8 像素的 RGB，可见像素与 alpha 逐字节不变。
            BufferedImage cleaned = TransparentTextureSanitizer.sanitize(image);
            DynamicTexture texture = new DynamicTexture(cleaned);
            String name = "tlm_skin/" + safe(modelId);
            // build225：同名覆盖前先释放旧 GL 纹理（走 create 直连路径时不经 invalidate）。
            deleteTexture(new ResourceLocation(name));
            ResourceLocation loc = Minecraft.getMinecraft().getTextureManager()
                    .getDynamicTextureLocation(name, texture);
            TouhouLittleMaid.LOGGER.info("[TLM/skin] 绑定贴图 {} -> {}x{}，不透明 {}%",
                    modelId, image.getWidth(), image.getHeight(),
                    Math.round(opaque * 100.0F / total));
            return loc;
        } catch (Throwable t) {
            // build239：ImageIO 面对畸形 PNG 可能抛 OutOfMemoryError（Error 非 Exception），
            // 旧 catch(Exception) 不拦，直接冒泡到渲染线程崩溃。这里兜底 Throwable。
            TouhouLittleMaid.LOGGER.warn("[TLM/skin] 无法绑定动态贴图 {}: {}", modelId, t.toString());
            return null;
        }
    }

    /**
     * v91：按 packId 把资源包图标绑成 16×16 {@link DynamicTexture}。
     *
     * <p>上游 {@code AbstractModelGui#drawTabIcon} 把每个包的 {@code icon}
     * 以 16×16 画进顶部页签。下载包图标尺寸不统一（实测 32×32，也有 16×16），
     * 这里<b>统一缩放到 {@link #ICON_SIZE}</b>，GUI 就能用固定 UV
     * {@code (0,0,16,16,16,16)} 画出完整头像，不用猜原图尺寸。
     * 缩放用最近邻，保留像素画风。
     *
     * @return 动态贴图；包没写图标 / 解码失败返回 {@code null}，
     *         由换肤页回落 {@code empty_model_pack_icon.png}。
     */
    public ResourceLocation bindPackIcon(String packId) {
        if (packId == null || packId.isBlank()) return null;
        ResourceLocation cached = iconCache.get(packId);
        if (cached != null) return cached;
        byte[] png = SkinPackIconStore.get(packId);
        if (png == null || png.length == 0) return null;
        ResourceLocation loc = createPackIcon(packId, png);
        if (loc != null) iconCache.put(packId, loc);
        return loc;
    }

    private ResourceLocation createPackIcon(String packId, byte[] png) {
        if (!pngSizeSafe(png)) return null;
        try {
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(png));
            if (src == null) return null;
            BufferedImage icon = new BufferedImage(ICON_SIZE, ICON_SIZE, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = icon.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g.drawImage(src, 0, 0, ICON_SIZE, ICON_SIZE, null);
            } finally {
                g.dispose();
            }
            DynamicTexture texture = new DynamicTexture(icon);
            String name = "tlm_pack_icon/" + safe(packId);
            // build225：同名覆盖前先释放旧 GL 纹理（包头像重绑时同样会泄漏）。
            deleteTexture(new ResourceLocation(name));
            return Minecraft.getMinecraft().getTextureManager()
                    .getDynamicTextureLocation(name, texture);
        } catch (Throwable t) {
            // build239：同 create()，畸形 PNG 的 OOM 也要兜住，不让换肤页崩。
            TouhouLittleMaid.LOGGER.warn("[TLM/skin] 无法绑定包图标 {}: {}", packId, t.toString());
            return null;
        }
    }

    /**
     * build225：删除一个动态贴图对应的 GL 纹理。
     *
     * <p>1.12.2 的 {@code TextureManager.getDynamicTextureLocation(name, tex)} 同名时只
     * 覆盖 map 条目、不释放旧 {@code ITextureObject} 的 GL textureId；而本类的贴图名是
     * 稳定名（{@code tlm_skin/<modelId>} / {@code tlm_pack_icon/<packId>}），换肤下载、
     * 删包重下都会反复用同名创建新 {@link DynamicTexture}。若不主动 deleteTexture，
     * 每次换肤都泄漏一批 GL 纹理，显存单调增长直到耗尽（实机反复换肤后贴图异常）。
     *
     * <p>{@code TextureManager.deleteTexture} 内部会调 {@code TextureUtil.deleteTexture}
     * 真正释放 GL textureId（Forge 同时移除 map 条目），本方法只加客户端/空值守卫。
     */
    private static void deleteTexture(ResourceLocation loc) {
        if (loc == null || Minecraft.getMinecraft() == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!mc.isCallingFromMinecraftThread()) {
            // build237 纵深防御：GL 删除只能在客户端渲染线程。任何线程误入这里都
            // 改派回主线程，绝不在此线程触碰 GL（否则 LWJGL "No context is current"
            // 原生 FATAL 直接 abort JVM，连异常栈都没有）。
            TouhouLittleMaid.LOGGER.warn("[TLM/skin] 后台线程删除 GL 纹理已改派主线程: {}", loc);
            mc.addScheduledTask(() -> mc.getTextureManager().deleteTexture(loc));
            return;
        }
        mc.getTextureManager().deleteTexture(loc);
    }

    /**
     * 新增/删除包后清空缓存，下次渲染按新注册表重新绑定。
     *
     * <p><b>build237 崩溃修复（实机导出日志 2026-12-05）：</b>下载完成的回调运行在
     * {@code CompletableFuture} 的 {@code ForkJoinPool.commonPool} 后台线程上
     * （日志堆栈 {@code Thread[#93,ForkJoinPool.commonPool-worker-1]} →
     * {@code SkinPackManager.lambda$download$1} → {@code loadLocalPacks} →
     * {@code skinCacheInvalidator.run} → 本方法）。旧实现在本方法里直接调
     * {@link #deleteTexture}，一路走到 {@code glDeleteTextures()}。但 OpenGL 上下文只
     * 绑定在客户端渲染线程，后台线程调 GL 会触发 LWJGL
     * {@code "No context is current"} <b>原生 FATAL，JVM 直接 abort</b>——不可捕获、
     * 瞬间闪退，且不会留下普通 Java 异常栈。这正是"下载某些模型后游戏直接崩溃"的根因。
     *
     * <p>上游 26.1 不受影响：它的 {@code CustomPackTextureLoader.clear()} 只清注册表，
     * 贴图由 {@code Identifier} 资源系统托管，从不直接调 GL。1.12.2 侧为了释放
     * DynamicTexture 显存（build225）才引入显式 GL 删除，因此必须自己做线程调度。
     *
     * <p>修复：缓存快照/清空仍在调用线程即时完成（保持"失效立即生效"语义），
     * 但把真正的 GL 删除统一调度回客户端渲染线程执行。这样无论调用方来自渲染线程、
     * 下载回调线程还是服务端下发线程都不会再非法触 GL。
     */
    public void invalidate() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        // 先在调用线程完成摘链与快照，调度期间新绑定的贴图不会被误删。
        List<ResourceLocation> doomed = new ArrayList<>(cache.values());
        doomed.addAll(iconCache.values());
        cache.clear();
        iconCache.clear();
        if (doomed.isEmpty()) return;
        // build237：GL 删除必须在客户端渲染线程；后台线程直接调会触发 LWJGL FATAL 崩溃。
        // 若已在渲染线程（GUI 删包等），同步删除避免 addScheduledTask 延迟到下一帧导致
        // 同名重绑时被误删的竞态；只有后台线程才调度回渲染线程。
        if (mc.isCallingFromMinecraftThread()) {
            doomed.forEach(SkinTextureBinder::deleteTexture);
        } else {
            // build237：后台线程统一调度回渲染线程删除。
            // r15 修「延迟删除竞态」：稳定贴图名（tlm_skin/<modelId>）在快照后、调度任务
            // 真正执行前的这一帧里，若被渲染线程 bind() 重新注册（换肤下载回调线程 invalidate
            // → 次帧渲染线程同名重绑），doomed 里的同名 loc 会指向刚绑好的新纹理，无脑删除
            // 会让新模型变灰白 / 只显示一部分。故执行时按当前缓存再过滤一次：只删仍未被
            // 重新绑定（不在现网 cache 里）的 loc。重绑路径自身已在 create() 里对旧 GL 做过
            // 同名预删（build225），这里跳删不会泄漏。
            mc.addScheduledTask(() -> {
                java.util.Set<ResourceLocation> stillBound = new java.util.HashSet<>(cache.values());
                stillBound.addAll(iconCache.values());
                for (ResourceLocation loc : doomed) {
                    if (!stillBound.contains(loc)) {
                        deleteTexture(loc);
                    }
                }
            });
        }
    }

    public int boundCount() { return cache.size(); }

    private static String safe(String id) {
        return id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_./-]", "_");
    }
}
