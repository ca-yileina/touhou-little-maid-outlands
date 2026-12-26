package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** r43 标准 .animation_controllers.json 状态机测试（不依赖 Minecraft）。 */
class BedrockControllerTest {

    private static final String SAMPLE = """
            {"format_version":"1.8.0","animation_controllers":{
              "controller.animation.tlm.maid":{
                "initial_state":"idle",
                "states":{
                  "idle":{"animations":["idle"],
                          "transitions":[{"walk":"query.ground_speed > 0.05"}]},
                  "walk":{"animations":[{"animation":"walk","blend_weight":"query.ground_speed"}],
                          "transitions":[{"idle":"query.ground_speed <= 0.05"}],
                          "on_entry":["v.entered = 1;"]}
                }
              }
            }}""";

    @Test
    void parseInitialAndStatesDeterministically() {
        BedrockController c = BedrockController.parse(JsonParser.parseString(SAMPLE).getAsJsonObject());
        assertFalse(c.isEmpty());
        assertEquals("idle", c.initialState("controller.animation.tlm.maid"));
        var states = c.statesOf("controller.animation.tlm.maid");
        assertEquals(2, states.size());
        assertTrue(states.containsKey("idle") && states.containsKey("walk"));
    }

    @Test
    void runtimeStaysInInitialStateWhileConditionFalse() {
        BedrockController c = BedrockController.parse(JsonParser.parseString(SAMPLE).getAsJsonObject());
        BedrockController.Runtime rt = new BedrockController.Runtime(c);
        var step = rt.step("controller.animation.tlm.maid", Map.of("query.ground_speed", 0.0));
        assertEquals("idle", step.state());
        assertEquals(1, step.layers().size());
        assertEquals("idle", step.layers().getFirst().animation());
        assertEquals(1.0D, step.layers().getFirst().weight(), 1e-9);
    }

    @Test
    void runtimeTransitionsWhenMolangConditionTrue() {
        BedrockController c = BedrockController.parse(JsonParser.parseString(SAMPLE).getAsJsonObject());
        BedrockController.Runtime rt = new BedrockController.Runtime(c);
        var step = rt.step("controller.animation.tlm.maid", Map.of("query.ground_speed", 0.4));
        assertEquals("walk", step.state());
        assertEquals("walk", rt.currentState("controller.animation.tlm.maid"));
        var layer = step.layers().getFirst();
        assertEquals("walk", layer.animation());
        assertEquals(0.4D, layer.weight(), 1e-9);
    }

    @Test
    void runtimeFlipsBackAndKeepsVariableAssignments() {
        BedrockController c = BedrockController.parse(JsonParser.parseString(SAMPLE).getAsJsonObject());
        BedrockController.Runtime rt = new BedrockController.Runtime(c);
        rt.step("controller.animation.tlm.maid", Map.of("query.ground_speed", 0.4));
        var back = rt.step("controller.animation.tlm.maid", Map.of("query.ground_speed", 0.0));
        assertEquals("idle", back.state());
        // on_entry 的 v.entered 赋值必须在帧间保留
        assertEquals("walk", rt.step("controller.animation.tlm.maid",
                Map.of("query.ground_speed", 0.4)).state());
    }

    @Test
    void malformedControllersFailSafeToEmpty() {
        assertTrue(BedrockController.parse(null).isEmpty());
        assertTrue(BedrockController.parse(JsonParser.parseString("{}").getAsJsonObject()).isEmpty());
        assertTrue(BedrockController.parse(JsonParser.parseString(
                "{\"animation_controllers\":{\"x\":{\"states\":{}}}}").getAsJsonObject()).isEmpty());
        // initial_state 指向不存在的状态时回落到第一个状态
        BedrockController c = BedrockController.parse(JsonParser.parseString(
                "{\"animation_controllers\":{\"k\":{\"initial_state\":\"ghost\","
                        + "\"states\":{\"a\":{\"animations\":[\"anim\"]}}}}}").getAsJsonObject());
        assertEquals("a", c.initialState("k"));
    }

    @Test
    void missingControllerStepIsEmpty() {
        BedrockController c = BedrockController.parse(JsonParser.parseString(SAMPLE).getAsJsonObject());
        BedrockController.Runtime rt = new BedrockController.Runtime(c);
        assertSame(BedrockController.Step.EMPTY, rt.step("nope", Map.of()));
    }

    @Test
    void initialEntryRunsOnceAndReadsFrameQueries() {
        var c = BedrockController.parse(JsonParser.parseString("""
                {"animation_controllers":{"c":{"states":{"idle":{
                  "on_entry":["v.count = v.count + 1; v.weight = query.health / 20;"],
                  "animations":[{"idle":"v.count * v.weight"}]}}}}}
                """).getAsJsonObject());
        var runtime = new BedrockController.Runtime(c);
        assertEquals(0.5, runtime.step("c", Map.of("query.health", 10.0)).layers().getFirst().weight());
        assertEquals(0.5, runtime.step("c", Map.of("query.health", 20.0)).layers().getFirst().weight());
        assertEquals(1, runtime.variables(Map.of()).get("v.count"));
        assertFalse(runtime.variables(Map.of()).containsKey("query.health"));
    }

    @Test
    void entryExitQueriesAreFreshAndVariablesReachClipWeights() {
        var c = BedrockController.parse(JsonParser.parseString("""
                {"animation_controllers":{"c":{"states":{
                  "a":{"on_entry":["v.ready = 1;"],
                       "on_exit":["v.weight = query.health / 20;"],
                       "transitions":[{"b":"v.ready && query.ground_speed > 0"}]},
                  "b":{"on_entry":["v.weight = v.weight * 0.5;"],
                       "animations":[{"animation":"walk","blend_weight":"v.weight"}]}
                }}}}
                """).getAsJsonObject());
        var runtime = new BedrockController.Runtime(c);
        var external = Map.of("query.health", 10.0, "query.ground_speed", 1.0);
        assertEquals("a", runtime.step("c", Map.of("query.ground_speed", 0.0)).state());
        var result = runtime.step("c", external);
        assertEquals("b", result.state());
        assertEquals(0.25, result.layers().getFirst().weight());
        assertEquals(0.25, runtime.variables(external).get("v.weight"));
    }

    @Test
    void controllersKeepIndependentStatesAndDefinitionIdentity() {
        String json = """
                {"animation_controllers":{
                  "first":{"states":{"idle":{"on_entry":["v.first = v.first + 1;"],"animations":["idle"]}}},
                  "second":{"states":{"walk":{"on_entry":["v.second = v.second + 1;"],"animations":["walk"]}}}
                }}
                """;
        var c = BedrockController.parse(JsonParser.parseString(json).getAsJsonObject());
        var runtime = new BedrockController.Runtime(c);
        assertEquals(java.util.List.of("first", "second"), java.util.List.copyOf(c.controllerNames()));
        for (String name : c.controllerNames()) runtime.step(name, Map.of());
        assertEquals("idle", runtime.currentState("first"));
        assertEquals("walk", runtime.currentState("second"));
        assertEquals(1, runtime.variables(Map.of()).get("v.first"));
        assertEquals(1, runtime.variables(Map.of()).get("v.second"));
        assertTrue(runtime.matches(c));
        assertFalse(runtime.matches(BedrockController.parse(JsonParser.parseString(json).getAsJsonObject())));
    }
}
