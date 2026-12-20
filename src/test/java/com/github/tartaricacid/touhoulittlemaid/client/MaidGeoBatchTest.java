package com.github.tartaricacid.touhoulittlemaid.client;

import org.junit.jupiter.api.Test;
import software.bernie.geckolib3.geo.render.built.GeoBone;
import software.bernie.geckolib3.geo.render.built.GeoCube;
import software.bernie.geckolib3.geo.render.built.GeoModel;
import software.bernie.geckolib3.geo.render.built.GeoQuad;
import software.bernie.geckolib3.geo.render.built.GeoVertex;
import software.bernie.geckolib3.util.MatrixStack;

import javax.vecmath.Matrix4f;
import javax.vecmath.Vector3f;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MaidGeoBatchTest {
    private static GeoBone bone(String name) throws ReflectiveOperationException {
        GeoBone bone = new GeoBone();
        bone.name = name;
        var ctor = GeoCube.class.getDeclaredConstructor(double[].class);
        ctor.setAccessible(true);
        GeoCube cube = ctor.newInstance(new double[]{1, 1, 1});
        cube.quads = new GeoQuad[6];
        bone.childCubes.add(cube);
        return bone;
    }

    @Test
    void alphaAndLightAreIndependentAndVisibilityRespectsTheSubtree() throws ReflectiveOperationException {
        GeoModel model = new GeoModel();
        GeoBone root = bone("ysmGlowRim");
        GeoBone child = bone("sleeve");
        model.topLevelBones.add(root);
        root.childBones.add(child);
        root.setAlpha(0.5F);
        child.setAlpha(0.5F);
        var calls = new ArrayList<Float>();
        var passes = new ArrayList<Integer>();
        MaidGeoBatch.CubeSink sink = (pose, cube, pass, alpha) -> {
            calls.add(alpha);
            passes.add(pass);
        };
        var pose = new MatrixStack();
        MaidGeoBatch.visit(model, pose, 1, sink);
        assertEquals(List.of(0.5F, 0.25F), calls);
        assertEquals(List.of(3, 2), passes);
        calls.clear();
        root.setCubesHidden(true);
        MaidGeoBatch.visit(model, pose, 1, sink);
        assertEquals(List.of(0.25F), calls);
        calls.clear();
        root.setHidden(true, true);
        MaidGeoBatch.visit(model, pose, 1, sink);
        assertTrue(calls.isEmpty());
        root.setHidden(false, false);
        root.setAlpha(0);
        MaidGeoBatch.visit(model, pose, 1, sink);
        assertTrue(calls.isEmpty());
    }

    @Test
    void rotatedCubeCannotLeakItsTransformAcrossAnInterruptedDraw() throws ReflectiveOperationException {
        var pose = new MatrixStack();
        var model = new GeoModel();
        GeoBone root = bone("head");
        root.setPositionY(16);
        GeoCube cube = root.childCubes.getFirst();
        cube.pivot = new Vector3f(16, 0, 0);
        cube.rotation = new Vector3f(0, 0, (float) Math.PI / 2);
        model.topLevelBones.add(root);
        Matrix4f before = new Matrix4f(pose.getModelMatrix());
        assertThrows(IllegalStateException.class, () -> MaidGeoBatch.visit(model, pose, 1, (p, c, pass, alpha) -> {
            assertEquals(1, p.getModelMatrix().m03, 1e-5);
            assertEquals(0, p.getModelMatrix().m13, 1e-5);
            throw new IllegalStateException("abort");
        }));
        assertEquals(before, pose.getModelMatrix());
        cube.rotation = null;
        MaidGeoBatch.visit(model, pose, 1, (p, c, pass, alpha) -> {
            assertEquals(0, p.getModelMatrix().m03, 1e-5);
            assertEquals(1, p.getModelMatrix().m13, 1e-5);
        });
        assertEquals(before, pose.getModelMatrix());
    }

    @Test
    void onlyTheMissingFacePlaceholderIsHidden() {
        // 缺面占位：GeoCompat.fillCube 补的 uv:[0,0], uv_size:[0,0]，四角同为贴图原点。
        assertTrue(MaidGeoBatch.isFillFace(quad(0, 0, 0, 0)));
        // 作者声明的纯色面：四角同为 uv 所指像素，上游 GeoMesh 照画，不能再丢。
        GeoVertex[] flat = quad(36, 67, 0, 0);
        for (GeoVertex vertex : flat) {
            assertEquals(36 / 64F, vertex.textureU, 1e-6F);
            assertEquals(67 / 64F, vertex.textureV, 1e-6F);
        }
        assertFalse(MaidGeoBatch.isFillFace(flat));
        // 旧判定是「v0 与 v2 同 UV 就跳过」，普通面的 v0=(u+du,v)、v2=(u,v+dv) 必须不受影响。
        assertFalse(MaidGeoBatch.isFillFace(quad(0, 0, 4, 4)));
        assertFalse(MaidGeoBatch.isFillFace(quad(36, 67, 4, 4)));
    }

    /**
     * 与 SauriaLib {@code GeoQuad} 构造器（已读字节码核对）同构：非镜像面的四角依次为
     * {@code (u+du,v)(u,v)(u,v+dv)(u+du,v+dv)}，各除以贴图宽高，这里贴图 64×64。
     * GeoQuad 自身带 Minecraft 类型字段，单测类路径上没有，所以按同一映射直接摆顶点。
     */
    private static GeoVertex[] quad(float u, float v, float du, float dv) {
        return new GeoVertex[]{
                new GeoVertex(0, 0, 0).setTextureUV((u + du) / 64F, v / 64F),
                new GeoVertex(1, 0, 0).setTextureUV(u / 64F, v / 64F),
                new GeoVertex(1, 1, 0).setTextureUV(u / 64F, (v + dv) / 64F),
                new GeoVertex(0, 1, 0).setTextureUV((u + du) / 64F, (v + dv) / 64F)};
    }

    @Test
    void headLocatorAndCollapsedBoneRulesMatchUpstream() {
        // 上游 RawGeometryTree.stripNumSuffix + GeoLocatorType.HEAD="Head"
        assertTrue(MaidGeoBatch.isHeadLocator("Head"));
        assertTrue(MaidGeoBatch.isHeadLocator("Head2"));
        assertTrue(MaidGeoBatch.isHeadLocator("Head12"));
        assertFalse(MaidGeoBatch.isHeadLocator("HeadTop"));
        assertFalse(MaidGeoBatch.isHeadLocator("head"));
        assertFalse(MaidGeoBatch.isHeadLocator("Head2b"));
        assertFalse(MaidGeoBatch.isHeadLocator(null));
        // 动画用 scale=0 隐藏的骨骼整棵子树塌缩，不应参与绘制与最高点统计
        GeoBone bone = new GeoBone();
        bone.setScaleX(1.0F);
        bone.setScaleY(1.0F);
        bone.setScaleZ(1.0F);
        assertFalse(MaidGeoBatch.collapsed(bone));
        bone.setScaleY(0.0F);
        assertTrue(MaidGeoBatch.collapsed(bone));
    }

    @Test
    void recordedGeckoBoundsDrivePreviewFit() {
        MaidModelBounds.recordById("test:gecko_bounds", 3.0F, 1.0F); // 48px 高 / 32px 旋转直径
        assertEquals(48.0F, MaidModelBounds.topPx("test:gecko_bounds", 0.0F), 1e-4F);
        assertEquals(32.0F, MaidModelBounds.turnWidthPx("test:gecko_bounds"), 1e-4F);
        assertEquals(0.0F, MaidModelBounds.turnWidthPx("test:unknown"), 1e-4F);
        // 61x80 的预览框：min(61/32, 80/48)*16/0.65 = 41.0 → 41；没有包围盒时不收窄（desired=45）。
        assertEquals(41, PreviewSizing.fit(45, 1.0F, 0.65F, 32.0F, 48.0F, 61, 80));
        assertEquals(45, PreviewSizing.fit(45, 1.0F, 0.65F, 0.0F, 0.0F, 61, 80));
    }

    @Test
    void previewLimitsAndActualHeightAreIndependentOfWorldScale() {
        assertEquals(15, PreviewSizing.fit(12, 1.25F, 0.7F, 14, 25, 18, 25));
        assertEquals(20, PreviewSizing.fit(40, 1, 1, 48, 25, 61, 82));
        assertEquals(12, PreviewSizing.fit(12, Float.NaN, 1, 0, 0, 18, 25));
        assertEquals(7, PreviewSizing.pitchInput(500));
        assertEquals(-7, PreviewSizing.pitchInput(-500));
        var model = new GeoModel();
        MaidModelBounds.recordTop(model, 2.5F);
        assertEquals(40, MaidModelBounds.topPx(model));
        MaidModelBounds.recordTop(model, 1.5F);
        assertEquals(24, MaidModelBounds.topPx(model));
    }
}
