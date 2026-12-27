package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** r43 BedrockClip 格式覆盖扩展测试（lerp_mode / pre / post / scale / loop 字符串）。 */
class BedrockClipFormatTest {

    @Test
    void lerpModeBehavesLikeCurveField() {
        String json = """
                {"animations":{"a":{"animation_length":2,"bones":{"head":{
                  "lerp_mode":"hold","rotation":{"0.0":[10,0,0],"1.0":[20,0,0]}}}}}}""";
        BedrockClip clip = BedrockClip.parse(JsonParser.parseString(json).getAsJsonObject());
        var s = clip.sample("a", 0.5F).get("head");
        assertNotNull(s);
        assertArrayEquals(new float[]{10, 0, 0}, s.rotDeg, 1e-4f);
    }

    @Test
    void prePostObjectKeyframesResolve() {
        String json = """
                {"animations":{"a":{"animation_length":1,"bones":{"body":{
                  "position":{"0.0":{"pre":[0,1,0],"post":[0,2,0]},"1.0":{"vector":[0,3,0]}}}}}}}""";
        BedrockClip clip = BedrockClip.parse(JsonParser.parseString(json).getAsJsonObject());
        // 0.0 处的 post 值是该关键帧「之后」生效的值，作为该段的起点
        var at0 = clip.sample("a", 0.0F).get("body");
        assertArrayEquals(new float[]{0, 2, 0}, at0.pos, 1e-4f);
        var s = clip.sample("a", 0.5F).get("body");
        assertNotNull(s);
        assertArrayEquals(new float[]{0, 2.5F, 0}, s.pos, 1e-4f);   // 2 → 3 线性
        var at1 = clip.sample("a", 1.0F).get("body");
        assertArrayEquals(new float[]{0, 3, 0}, at1.pos, 1e-4f);
    }

    @Test
    void preValueControlsApproachAndPostValueControlsDeparture() {
        String json = """
                {"animations":{"a":{"animation_length":2,"bones":{"body":{
                  "position":{"0.0":[0,0,0],"1.0":{"pre":[0,10,0],"post":[0,20,0]},"2.0":[0,30,0]}}}}}}""";
        BedrockClip clip = BedrockClip.parse(JsonParser.parseString(json).getAsJsonObject());
        // 1 秒关键帧之前使用 pre，之后使用 post；两侧分别和相邻关键帧插值。
        assertArrayEquals(new float[]{0, 5, 0}, clip.sample("a", 0.5F).get("body").pos, 1e-4f);
        assertArrayEquals(new float[]{0, 10, 0}, clip.sample("a", 1.0F).get("body").pos, 1e-4f);
        assertArrayEquals(new float[]{0, 25, 0}, clip.sample("a", 1.5F).get("body").pos, 1e-4f);
    }

    @Test
    void scaleTrackSeparateFromPosition() {
        String json = """
                {"animations":{"a":{"animation_length":1,"bones":{"head":{
                  "scale":{"0.0":[1,1,1],"1.0":[2,2,2]},"position":{"0.0":[0,0,0],"1.0":[0,1,0]}}}}}}""";
        BedrockClip clip = BedrockClip.parse(JsonParser.parseString(json).getAsJsonObject());
        var pos = clip.sample("a", 0.5F).get("head");
        assertNotNull(pos);
        assertArrayEquals(new float[]{0, 0.5F, 0}, pos.pos, 1e-4f);
        Map<String, float[]> scale = clip.sampleScale("a", 0.5F);
        assertArrayEquals(new float[]{1.5F, 1.5F, 1.5F}, scale.get("head"), 1e-4f);
    }

    @Test
    void loopStringTrueBehavesLikeBoolean() {
        String loopJson = """
                {"animations":{"a":{"loop":"loop","animation_length":2,
                  "bones":{"head":{"rotation":{"0.0":[0,0,0],"1.0":[10,0,0]}}}}}}""";
        BedrockClip clip = BedrockClip.parse(JsonParser.parseString(loopJson).getAsJsonObject());
        // 2.5s 对 2s 取模 = 0.5s → 线性 5°
        var s = clip.sample("a", 2.5F).get("head");
        assertNotNull(s);
        assertEquals(5.0F, s.rotDeg[0], 1e-3f);
    }

    @Test
    void unparseableLoopExpressionStaysNonLooping() {
        BedrockClip clip = BedrockClip.parse(JsonParser.parseString(
                "{\"animations\":{\"a\":{\"loop\":\"query.missing_fn\",\"animation_length\":1,"
                        + "\"bones\":{\"head\":{\"rotation\":{\"0.0\":[0,0,0],\"1.0\":[10,0,0]}}}}}}").getAsJsonObject());
        // 未知 Molang 保守不循环：2s 钳到末帧 10°，而不是取模回 10°*(0)
        var s = clip.sample("a", 2.0F).get("head");
        assertNotNull(s);
        assertEquals(10.0F, s.rotDeg[0], 1e-3f);
    }

    @Test
    void r47MolangStringKeyframesAreEvaluatedPerFrame() {
        String json = """
                {"animations":{"a":{"animation_length":1,"bones":{"head":{
                  "rotation":{"0.0":"query.test_angle","1.0":"query.test_angle * 2"},
                  "position":{"0.0":[0,0,0],"1.0":["query.test_y",0,0]}}}}}}""";
        BedrockClip clip = BedrockClip.parse(JsonParser.parseString(json).getAsJsonObject());
        var s0 = clip.sample("a", 0.0F, Map.of("query.test_angle", 10.0D, "query.test_y", 4.0D), 0.0F)
                .get("head");
        assertNotNull(s0);
        assertEquals(10.0F, s0.rotDeg[0], 1e-4f);
        assertEquals(0.0F, s0.pos[0], 1e-4f);
        var sMid = clip.sample("a", 0.5F, Map.of("query.test_angle", 10.0D, "query.test_y", 4.0D), 0.5F)
                .get("head");
        assertEquals(15.0F, sMid.rotDeg[0], 1e-4f);
        assertEquals(2.0F, sMid.pos[0], 1e-4f);
    }

    @Test
    void legacyBehaviourContractsRemain() {
        // r30 锚点：catmullrom 与 vector 形态仍然工作；解析失败仍返回空对象
        String json = """
                {"animations":{"a":{"animation_length":1,"bones":{"head":{"rotation":{
                  "curve":"catmullrom","0.0":[0,0,0],"0.5":[10,0,0],"1.0":[0,0,0]}}}}}}""";
        BedrockClip clip = BedrockClip.parse(JsonParser.parseString(json).getAsJsonObject());
        assertEquals(10.0F, clip.sample("a", 0.5F).get("head").rotDeg[0], 1e-3f);
        // animations 非对象 / 非法结构 → 安全空对象，绝不抛
        assertTrue(BedrockClip.parse(JsonParser.parseString("{\"animations\":\"x\"}").getAsJsonObject()).isEmpty());
        assertTrue(BedrockClip.parse(JsonParser.parseString("{}").getAsJsonObject()).isEmpty());
        assertTrue(BedrockClip.parse(null).isEmpty());
    }
}
