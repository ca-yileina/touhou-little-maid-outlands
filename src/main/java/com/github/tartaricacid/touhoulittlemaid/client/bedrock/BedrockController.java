package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>r43：标准 Bedrock {@code .animation_controllers.json} 状态机（纯 Java，opt-in）</b>。
 *
 * <p><b>口径说明</b>：上游 26.1.2 的 {@code GeckoContainerBuilder} 留有
 * {@code // TODO: 控制器、音频、molang 函数读取}，并未真正加载控制器 JSON；
 * 本类是相对上游的<b>净新增扩展</b>，默认关闭（{@code TLM_MODEL_CONTROLLER=1} 才启用），
 * 仅在解析到合法控制器时叠加在 {@code BedrockAnimState.pick/fallback} 之上，
 * 绝不替换既有确定性选片逻辑，也不触碰任何 GL/几何矩阵。
 *
 * <p>格式（Bedrock 1.8.0+）：
 * <pre>
 * {"format_version":"1.8.0","animation_controllers":{
 *   "controller.animation.<id>":{"initial_state":"idle","states":{
 *     "idle":{"animations":["idle"],"transitions":[{"walk":"query.ground_speed>0.1"}],
 *             "on_entry":["v.mode = 0;"],"on_exit":["v.mode = 1;"]},
 *     "walk":{"animations":[{"animation":"walk","blend_weight":"v.mode ? 1 : 0"}]}
 *   }}
 * }}
 * </pre>
 * 条件与 {@code blend_weight} 由 {@link MolangEval} 求值；状态转移有 4 跳上限，
 * 解析与求值任何异常一律降级到安全状态，绝不抛到渲染线程。
 */
public final class BedrockController {

    /** 一层动画：clip 名 + 混合权重（0..1）。 */
    public record Layer(String animation, double weight, String weightExpr) {}

    /** 一次求值结果：当前状态与动画层。 */
    public record Step(String state, List<Layer> layers) {
        public static final Step EMPTY = new Step("", List.of());
    }

    /** 一个状态的解析结果。 */
    private static final class State {
        final String name;
        final List<Layer> animations;
        final List<Map.Entry<String, String>> transitions;
        final List<String> onEntry;
        final List<String> onExit;

        State(String name, List<Layer> animations, List<Map.Entry<String, String>> transitions,
              List<String> onEntry, List<String> onExit) {
            this.name = name;
            this.animations = animations;
            this.transitions = transitions;
            this.onEntry = onEntry;
            this.onExit = onExit;
        }
    }

    private final Map<String, String> initialStates = new LinkedHashMap<>();
    private final Map<String, Map<String, State>> controllers = new LinkedHashMap<>();

    private BedrockController() {}

    public boolean isEmpty() { return controllers.isEmpty(); }

    public java.util.Set<String> controllerNames() { return Collections.unmodifiableSet(controllers.keySet()); }

    public String initialState(String controller) {
        String s = initialStates.get(controller);
        return s == null ? "" : s;
    }

    public Map<String, State> statesOf(String controller) {
        Map<String, State> s = controllers.get(controller);
        return s == null ? Map.of() : Collections.unmodifiableMap(s);
    }

    /** 解析控制器 JSON；失败返回空对象，绝不抛。 */
    public static BedrockController parse(JsonObject root) {
        BedrockController out = new BedrockController();
        if (root == null) return out;
        try {
            JsonElement el = root.get("animation_controllers");
            if (el == null || !el.isJsonObject()) return out;
            for (Map.Entry<String, JsonElement> ce : el.getAsJsonObject().entrySet()) {
                if (ce.getValue() == null || !ce.getValue().isJsonObject()) continue;
                JsonObject c = ce.getValue().getAsJsonObject();
                String init = c.has("initial_state") ? str(c.get("initial_state")) : "";
                JsonElement statesEl = c.get("states");
                if (statesEl == null || !statesEl.isJsonObject()) continue;
                Map<String, State> states = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> se : statesEl.getAsJsonObject().entrySet()) {
                    if (se.getValue() == null || !se.getValue().isJsonObject()) continue;
                    JsonObject so = se.getValue().getAsJsonObject();
                    states.put(se.getKey(), new State(se.getKey(),
                            parseAnimations(so.get("animations")),
                            parseTransitions(so.get("transitions")),
                            parseStrings(so.get("on_entry")),
                            parseStrings(so.get("on_exit"))));
                }
                if (!states.isEmpty()) {
                    if (!states.containsKey(init)) init = states.keySet().iterator().next();
                    out.initialStates.put(ce.getKey(), init);
                    out.controllers.put(ce.getKey(), states);
                }
            }
        } catch (RuntimeException ex) {
            return new BedrockController();
        }
        return out;
    }

    private static List<Layer> parseAnimations(JsonElement el) {
        List<Layer> out = new ArrayList<>();
        if (el == null || !el.isJsonArray()) return out;
        for (JsonElement item : el.getAsJsonArray()) {
            if (item == null) continue;
            if (item.isJsonPrimitive()) {
                String name = str(item);
                if (!name.isEmpty()) out.add(new Layer(name, 1.0D, ""));
            } else if (item.isJsonObject()) {
                JsonObject o = item.getAsJsonObject();
                String name = o.has("animation") ? str(o.get("animation")) : "";
                if (name.isEmpty()) {
                    // 标准 Bedrock 简写：{"walk":"query.ground_speed"}。
                    for (var entry : o.entrySet()) {
                        out.add(new Layer(entry.getKey(), 1.0D, str(entry.getValue())));
                    }
                    continue;
                }
                double weight = 1.0D;
                String expr = "";
                if (o.has("blend_weight")) {
                    JsonElement w = o.get("blend_weight");
                    if (w.isJsonPrimitive() && w.getAsJsonPrimitive().isNumber()) {
                        weight = w.getAsFloat();
                    } else {
                        expr = str(w);
                    }
                }
                out.add(new Layer(name, Math.max(0.0D, Math.min(1.0D, weight)), expr));
            }
        }
        return out;
    }

    private static List<Map.Entry<String, String>> parseTransitions(JsonElement el) {
        List<Map.Entry<String, String>> out = new ArrayList<>();
        if (el == null || !el.isJsonArray()) return out;
        for (JsonElement item : el.getAsJsonArray()) {
            if (item == null || !item.isJsonObject()) continue;
            for (Map.Entry<String, JsonElement> te : item.getAsJsonObject().entrySet()) {
                out.add(Map.entry(te.getKey(), str(te.getValue())));
            }
        }
        return out;
    }

    private static List<String> parseStrings(JsonElement el) {
        List<String> out = new ArrayList<>();
        if (el == null || !el.isJsonArray()) return out;
        for (JsonElement item : el.getAsJsonArray()) {
            if (item != null && item.isJsonPrimitive()) out.add(str(item));
        }
        return out;
    }

    /** 每只女仆/每次展示持有一份运行时状态与 v.* 变量，跨 tick 保留。 */
    public static final class Runtime {
        private final BedrockController def;
        private final Map<String, String> states = new HashMap<>();
        /** Molang 赋值语句会返回新表，这里允许替换引用。 */
        private Map<String, Double> vars = new HashMap<>();

        public Runtime(BedrockController def) { this.def = def; }

        public boolean matches(BedrockController definition) { return def == definition; }

        /** 当前帧求值上下文的副本，供 clip 的 blend_weight 读取控制器变量。 */
        public Map<String, Double> variables(Map<String, Double> externalVars) {
            Map<String, Double> merged = new HashMap<>(vars);
            if (externalVars != null) merged.putAll(externalVars);
            return merged;
        }

        private void execute(List<String> commands, Map<String, Double> externalVars) {
            Map<String, Double> context = variables(externalVars);
            for (String command : commands) context = MolangEval.statements(command, context);
            // query 是只读帧输入，不把旧帧数据带进下一帧；只持久保存 variable.*。
            for (var entry : context.entrySet()) {
                if (entry.getKey().startsWith("v.") || entry.getKey().startsWith("variable.")) {
                    vars.put(entry.getKey(), entry.getValue());
                }
            }
        }

        public String currentState(String controller) {
            return states.getOrDefault(controller, def.initialState(controller));
        }

        /** 求值一帧：外部变量（query 与 ysm 系列）覆盖，v 系列赋值在帧间保留。 */
        public Step step(String controller, Map<String, Double> externalVars) {
            Map<String, State> all = def.controllers.get(controller);
            if (all == null || all.isEmpty()) return Step.EMPTY;
            String stateName = currentState(controller);
            State state = all.get(stateName);
            if (state == null) {
                stateName = def.initialState(controller);
                state = all.get(stateName);
                if (state == null) return Step.EMPTY;
            }
            if (!states.containsKey(controller)) execute(state.onEntry, externalVars);
            for (int hop = 0; hop < 4; hop++) {
                Map<String, Double> merged = variables(externalVars);
                String next = null;
                for (Map.Entry<String, String> t : state.transitions) {
                    if (all.containsKey(t.getKey()) && !t.getValue().isBlank()
                            && MolangEval.truth(t.getValue(), merged)) {
                        next = t.getKey();
                        break;
                    }
                }
                if (next == null) break;
                execute(state.onExit, externalVars);
                stateName = next;
                state = all.get(stateName);
                execute(state.onEntry, externalVars);
            }
            states.put(controller, stateName);
            Map<String, Double> merged = variables(externalVars);
            List<Layer> layers = new ArrayList<>();
            for (Layer l : state.animations) {
                double w = l.weightExpr().isEmpty() ? l.weight() : MolangEval.eval(l.weightExpr(), merged);
                w = Math.max(0.0D, Math.min(1.0D, w));
                if (w > 0.0D) layers.add(new Layer(l.animation(), w, ""));
            }
            return new Step(stateName, layers);
        }
    }

    private static String str(JsonElement el) {
        if (el == null || el.isJsonNull()) return "";
        try {
            return el.getAsString();
        } catch (RuntimeException ex) {
            return "";
        }
    }
}
