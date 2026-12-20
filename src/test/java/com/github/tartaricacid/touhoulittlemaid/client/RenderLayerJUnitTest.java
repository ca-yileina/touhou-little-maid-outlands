package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.model.MaidModelSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * <b>渲染资产层的 JUnit 验证</b>。
 *
 * <p>Unimined 的 {@code testCompileClasspath} 刻意不含
 * {@code net.minecraft.client.*}，所以这里<b>不引用客户端类</b>；
 * 真正构造 {@code ModelMaid} 的验证由独立 JVM 冒烟
 * {@code tools/smoke-model.sh} 用显式 classpath 完成。
 *
 * <p>本类验证的是「不依赖 GL / 客户端 jar 也能确认」的部分：
 * 模型规格合法、4 套贴图资源确实打进了 classpath（否则真机上会显示
 * 紫黑缺失贴图）。
 */
class RenderLayerJUnitTest {

    @Test
    void modelSpecIsValid() {
        String summary = MaidModelSpec.validate();
        assertTrue(summary.contains(MaidModelSpec.partCount() + " 部件"),
                "模型规格校验通过: " + summary);
        // 用 poseCount() 动态取值：26.1 的 7 种 + v70 新增的乞食 BEG = 8 种。
        // 写死 "7 姿态" 会在新增姿态时误报失败（v70 就踩过一次）。
        assertTrue(summary.contains(MaidModelSpec.poseCount() + " 姿态"),
                "动画姿态数与模型规格一致: " + summary);
    }

    @Test
    void modelPackTexturesAreOnClasspath() {
        for (String name : new String[]{"default", "reimu", "marisa", "sakuya"}) {
            String path = "/assets/touhou_little_maid/textures/entity/maid_" + name + ".png";
            assertNotNull(getClass().getResource(path), "缺少贴图: " + path);
        }
    }
}
