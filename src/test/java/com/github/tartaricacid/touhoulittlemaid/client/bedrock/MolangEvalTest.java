package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** r43 Molang 子集求值器测试（不依赖 Minecraft）。 */
class MolangEvalTest {

    @Test
    void arithmeticAndComparison() {
        assertEquals(7.0D, MolangEval.eval("3 + 4", Map.of()), 1e-9);
        assertEquals(4.0D, MolangEval.eval("(1 + 2) * 2 - 2", Map.of()), 1e-9);
        assertEquals(1.0D, MolangEval.eval("0.5 < 1", Map.of()), 1e-9);
        assertEquals(0.0D, MolangEval.eval("2 >= 3", Map.of()), 1e-9);
        assertEquals(1.0D, MolangEval.eval("1 == 1 && 2 != 3", Map.of()), 1e-9);
        assertEquals(0.0D, MolangEval.eval("!true", Map.of()), 1e-9);
    }

    @Test
    void ternaryWithMissingElseFollowsMolangSpec() {
        assertEquals(3.0D, MolangEval.eval("query.x > 1 ? 3", Map.of("query.x", 2.0D)), 1e-9);
        assertEquals(0.0D, MolangEval.eval("query.x > 1 ? 3", Map.of("query.x", 0.0D)), 1e-9);
        assertEquals(4.0D, MolangEval.eval("query.x > 1 ? 3 : 4", Map.of("query.x", 0.0D)), 1e-9);
    }

    @Test
    void mathFunctionsUseDegreesLikeUpstream() {
        assertEquals(0.0D, MolangEval.eval("math.sin(0)", Map.of()), 1e-9);
        assertEquals(1.0D, MolangEval.eval("math.sin(90)", Map.of()), 1e-9);
        assertEquals(1.0D, MolangEval.eval("math.cos(0)", Map.of()), 1e-9);
        assertEquals(0.0D, MolangEval.eval("math.cos(90)", Map.of()), 1e-9);
        assertEquals(5.0D, MolangEval.eval("math.abs(-5)", Map.of()), 1e-9);
        assertEquals(2.5D, MolangEval.eval("math.clamp(9, 0, 2.5)", Map.of()), 1e-9);
        assertEquals(4.0D, MolangEval.eval("math.lerp(0, 8, 0.5)", Map.of()), 1e-9);
        assertEquals(2.0D, MolangEval.eval("math.sqrt(4)", Map.of()), 1e-9);
    }

    @Test
    void variableAliasesCanonicalize() {
        Map<String, Double> vars = new HashMap<>();
        vars.put("v.mode", 1.0D);
        vars.put("t.flag", 0.0D);
        assertEquals(1.0D, MolangEval.eval("variable.mode", vars), 1e-9);
        assertEquals(0.0D, MolangEval.eval("temp.flag", vars), 1e-9);
        assertEquals(1.0D, MolangEval.eval("q.mode", Map.of("query.mode", 1.0D)), 1e-9);
    }

    @Test
    void malformedInputFailsSafeToZero() {
        assertEquals(0.0D, MolangEval.eval("", Map.of()));
        assertEquals(0.0D, MolangEval.eval(null, Map.of()));
        assertEquals(0.0D, MolangEval.eval("3 +", Map.of()));
        assertEquals(0.0D, MolangEval.eval("(1 + 2", Map.of()));
        assertEquals(0.0D, MolangEval.eval("1 / 0", Map.of()));
        assertEquals(0.0D, MolangEval.eval("nonsense.ident", Map.of()));
    }

    @Test
    void statementsAssignAndPreserve() {
        Map<String, Double> start = new HashMap<>();
        Map<String, Double> out = MolangEval.statements("v.mode = query.x > 1 ? 2 : 1; v.extra = v.mode * 10", start);
        assertEquals(1.0D, out.getOrDefault("v.mode", 0.0D), 1e-9); // query.x 缺省 0 → 条件假 → 1
        assertEquals(1.0D, MolangEval.statements("v.mode = query.x > 1 ? 2 : 1", Map.of("query.x", 0.5D)).get("v.mode"), 1e-9);
        assertEquals(10.0D, MolangEval.statements("v.mode = 1; v.extra = v.mode * 10", start).get("v.extra"), 1e-9);
        // 赋值左侧非变量（math.*）必须被拒绝
        assertFalse(MolangEval.statements("math.pi = 3", start).containsKey("math.pi")
                && MolangEval.statements("math.pi = 3", start).get("math.pi") == 3.0D);
    }

    @Test
    void standardVarsMatchEngineSemantics() {
        Map<String, Double> vars = MolangEval.standardVars(2.0D, 30.0D, -10.0D, 10.0D, 20.0D, 0.5D, 0.0D, false, true, false);
        assertEquals(2.0D, vars.get("query.anim_time"), 1e-9);
        // r47：与 GECKO MaidGeoModel.updateMolangContext 对齐，头部偏航/俯仰取负
        assertEquals(-30.0D, vars.get("ysm.head_yaw"), 1e-9);
        assertEquals(10.0D, vars.get("ysm.head_pitch"), 1e-9);
        assertEquals(-30.0D, vars.get("query.head_x_rotation"), 1e-9);
        assertEquals(10.0D, vars.get("query.head_y_rotation"), 1e-9);
        assertEquals(1.0D, vars.get("ysm.has_mainhand"), 1e-9);
        assertEquals(0.0D, vars.get("query.is_jumping"), 1e-9);
        // 10/20=0.5 不小于 0.2 → 三元走 else
        assertEquals(0.0D, MolangEval.eval("(query.health/query.max_health) < 0.2 ? 1 : 0", vars), 1e-9);
        assertEquals(1.0D, MolangEval.eval("(query.health/query.max_health) < 0.6 ? 1 : 0", vars), 1e-9);
        assertEquals(0.5D, MolangEval.eval("query.health / query.max_health", vars), 1e-9);
    }

    @Test
    void r47ExtendedMathFunctionsMatchUpstreamSemantics() {
        assertEquals(2.0D, MolangEval.eval("math.mod(7, 5)", Map.of()), 1e-9);
        assertEquals(1.0D, MolangEval.eval("math.ln(math.e)", Map.of()), 1e-9);
        assertEquals(1.0D, MolangEval.eval("math.trunc(1.9)", Map.of()), 1e-9);
        assertEquals(-1.0D, MolangEval.eval("math.trunc(-1.9)", Map.of()), 1e-9);
        assertEquals(Math.atan2(1.0D, 1.0D), MolangEval.eval("math.atan2(1, 1)", Map.of()), 1e-9);
        assertEquals(0.0D, MolangEval.eval("math.atan(0)", Map.of()), 1e-9);
        // 上游 MathBinding 的 asin/acos/atan/atan2 用弧度制（Math.asin 等），sin/cos 才是角度制
        assertEquals(Math.asin(0.5D), MolangEval.eval("math.asin(0.5)", Map.of()), 1e-9);
        assertEquals(0.0D, MolangEval.eval("math.lerprotate(350, 10, 0.5)", Map.of()), 1e-9);
        assertEquals(170.0D, MolangEval.eval("math.min_angle(530)", Map.of()), 1e-9);
        // 未知函数不再透传第一个参数
        assertEquals(0.0D, MolangEval.eval("math.unknown_fn(5, 6)", Map.of()), 1e-9);
    }
}
