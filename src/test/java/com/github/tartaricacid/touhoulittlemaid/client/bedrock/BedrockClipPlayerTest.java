package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BedrockClipPlayerTest {
    private static BedrockClip clips(String definition) {
        return BedrockClip.parse(JsonParser.parseString("{\"animations\":{" + definition + "}}")
                .getAsJsonObject());
    }

    private static void play(BedrockClip clips, String name, float weight, Map<String, Double> vars,
                             BedrockNativeModel.Node bone, boolean position) {
        BedrockClipPlayer.apply(clips, name, 0.5F, weight, vars,
                key -> "head".equals(key) ? bone : null, position, 16);
    }

    @Test
    void scaleOnlyTrackReachesRuntimeAndInterpolatesFromIdentity() {
        var clips = clips("""
                "a":{"blend_weight":0.5,"bones":{"head":{"scale":{
                  "0.0":[1,1,1],"1.0":[3,5,7]}}}}
                """);
        var bone = new BedrockNativeModel.Node();
        assertNotNull(clips.sample("a", 0.5F).get("head").scale);
        play(clips, "a", 0.5F, Map.of(), bone, false);
        assertEquals(1.25, bone.scaleX(), 1e-6);
        assertEquals(1.5, bone.scaleY(), 1e-6);
        assertEquals(1.75, bone.scaleZ(), 1e-6);
        assertEquals(0, bone.posY());
    }

    @Test
    void clipAndLayerWeightsMultiplyForRotationAndOptInPosition() {
        var clips = clips("""
                "a":{"blend_weight":0.5,"bones":{"head":{
                  "rotation":[80,0,0],"position":[1,2,3]}}}
                """);
        var bone = new BedrockNativeModel.Node();
        bone.rotX(1);
        bone.posY(7);
        play(clips, "a", 0.5F, Map.of(), bone, false);
        assertEquals(1 + Math.toRadians(20), bone.rotX(), 1e-6);
        assertEquals(7, bone.posY());
        play(clips, "a", 0.5F, Map.of(), bone, true);
        assertEquals(4, bone.posX());
        assertEquals(15, bone.posY());
        assertEquals(12, bone.posZ());
    }

    @Test
    void expressionWeightIsEvaluatedEveryFrameAndClamped() {
        var clips = clips("""
                "a":{"blend_weight":"query.ground_speed","bones":{"head":{"scale":3}}}
                """);
        var bone = new BedrockNativeModel.Node();
        play(clips, "a", 1, Map.of("query.ground_speed", 0.25), bone, false);
        assertEquals(1.5, bone.scaleX());
        bone.resetAnimationScale();
        play(clips, "a", 1, Map.of("query.ground_speed", 10.0), bone, false);
        assertEquals(3, bone.scaleX());
        bone.resetAnimationScale();
        play(clips, "a", 1, Map.of("query.ground_speed", -1.0), bone, false);
        assertEquals(1, bone.scaleX());
        play(clips, "a", 1, Map.of(), bone, false);
        assertEquals(1, bone.scaleX());
    }

    @Test
    void multipleLayersMultiplyScalesAndAddOffsets() {
        var clips = clips("""
                "a":{"bones":{"head":{"scale":2,"position":[1,0,0]}}},
                "b":{"bones":{"head":{"scale":[3,1,1],"position":[0,1,0]}}}
                """);
        var bone = new BedrockNativeModel.Node();
        play(clips, "a", 1, Map.of(), bone, true);
        play(clips, "b", 1, Map.of(), bone, true);
        assertEquals(6, bone.scaleX());
        assertEquals(2, bone.scaleY());
        assertEquals(16, bone.posX());
        assertEquals(16, bone.posY());
    }

    @Test
    void zeroWeightMissingBonesAndNonFiniteInputsLeavePoseUnchanged() {
        var clips = clips("""
                "a":{"bones":{"head":{"rotation":[90,0,0],"scale":0},
                                "absent":{"rotation":[45,0,0]}}}
                """);
        var bone = new BedrockNativeModel.Node();
        play(clips, "a", 0, Map.of(), bone, true);
        play(clips, "a", Float.NaN, Map.of(), bone, true);
        play(clips, "missing", 1, Map.of(), bone, true);
        assertEquals(0, bone.rotX());
        assertEquals(1, bone.scaleX());
        play(clips, "a", 1, Map.of(), bone, false);
        assertEquals(0, bone.scaleX());
        assertEquals(Math.PI / 2, bone.rotX(), 1e-6);
    }

    @Test
    void scalarScaleKeyframesAndNonFiniteJsonRemainSafe() {
        var clips = clips("""
                "a":{"bones":{"head":{"scale":{"0.0":0,"1.0":2}}}},
                "b":{"bones":{"head":{"scale":"NaN","rotation":["Infinity",0,0]}}}
                """);
        assertArrayEquals(new float[]{1,1,1}, clips.sampleScale("a", 0.5F).get("head"));
        var bone = new BedrockNativeModel.Node();
        play(clips, "b", 1, Map.of(), bone, false);
        assertEquals(0, bone.rotX());
        assertEquals(1, bone.scaleX());
    }

    @Test
    void invalidScaleComponentsFallBackToIdentityInsteadOfCollapsingBone() {
        var clips = clips("""
                "a":{"bones":{"head":{"scale":["NaN","Infinity",2]}}}
                """);
        var sample = clips.sample("a", 0).get("head");
        assertArrayEquals(new float[]{1,1,2}, sample.scale);
        var bone = new BedrockNativeModel.Node();
        play(clips, "a", 1, Map.of(), bone, false);
        assertEquals(1, bone.scaleX());
        assertEquals(1, bone.scaleY());
        assertEquals(2, bone.scaleZ());
    }
}
