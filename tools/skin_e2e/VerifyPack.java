package com.github.tartaricacid.touhoulittlemaid.tools;

import com.github.tartaricacid.touhoulittlemaid.skin.SkinPack;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackReader;
import com.github.tartaricacid.touhoulittlemaid.skin.SkinPackRegistry;

import java.nio.file.Path;

/**
 * 验证一个真实皮肤包 ZIP 能被本工程的 {@link SkinPackReader} 解析并进入
 * {@link SkinPackRegistry}，即「丢进 tlm_custom_pack/ 就能换肤」。
 *
 * <p>用法：{@code java ...VerifyPack <皮肤包.zip>}
 */
public final class VerifyPack {

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("用法: VerifyPack <皮肤包.zip>");
            System.exit(2);
        }
        Path zip = Path.of(args[0]);
        SkinPack pack = SkinPackReader.read(zip);
        SkinPackRegistry registry = new SkinPackRegistry();
        registry.register(pack);

        int ok = 0;
        int fail = 0;
        ok += expect(pack.skinCount() > 0, "包内至少 1 个皮肤 (" + pack.skinCount() + ")") ? 1 : 0;
        fail += pack.skinCount() > 0 ? 0 : 1;
        ok += expect(registry.skinCount() == pack.skinCount(), "注册表皮肤数一致") ? 1 : 0;
        fail += registry.skinCount() == pack.skinCount() ? 0 : 1;
        ok += expect(!pack.license().isBlank(), "license 保留: " + pack.license()) ? 1 : 0;
        fail += pack.license().isBlank() ? 1 : 0;

        for (SkinPack.SkinEntry e : pack.models()) {
            boolean png = e.texturePng().length > 8
                    && (e.texturePng()[0] & 0xFF) == 0x89
                    && e.texturePng()[1] == 'P' && e.texturePng()[2] == 'N' && e.texturePng()[3] == 'G';
            boolean found = registry.has(e.modelId());
            ok += expect(png && found, "皮肤 " + e.modelId() + " / " + e.name()
                    + " / PNG=" + png + " / 已注册=" + found) ? 1 : 0;
            fail += (png && found) ? 0 : 1;
        }

        System.out.println("---- 示例皮肤包验证: " + ok + " 通过 / " + fail + " 失败 ----");
        System.out.println("包: " + pack.summary());
        System.out.println("可直接放入 <游戏目录>/tlm_custom_pack/ 后执行 /tlm skin refresh 或重启");
        if (fail > 0) throw new AssertionError(fail + " 项失败");
    }

    private static boolean expect(boolean ok, String name) {
        System.out.println((ok ? "  PASS  " : "  FAIL  ") + name);
        return ok;
    }
}
