package com.github.tartaricacid.touhoulittlemaid.client.bedrock;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * <b>r43：纯 Java Molang 子集求值器</b>（零 MC 依赖，可离线 JUnit 直测）。
 *
 * <p>用途：为标准 Bedrock {@code .animation_controllers.json} 的 condition /
 * {@code blend_weight}、{@code .animation.json} 的 {@code loop} 表达式与关键帧字符串
 * 提供确定性求值，不修改 SauriaLib、不触碰 r19 已校准的 {@code MaidGeoModel.updateMolangContext}。
 *
 * <p>支持子集（对齐上游 {@code molang/parser/MolangParserImpl} 与 {@code MathBinding} 的常用部分）：
 * <ul>
 *   <li>三元 {@code ? :}（else 省略时返回 0）、{@code ||}、{@code &&}、{@code !}、
 *       比较、四则运算、括号；</li>
 *   <li>数值、{@code true/false}、变量（{@code query.*}/{@code q.*}/{@code ysm.*}/
 *       {@code v.*}/{@code variable.*}/{@code t.*}/{@code temp.*} 及裸名）；</li>
 *   <li>{@code math.sin/cos}（角度制，对齐上游 {@code MathBinding}）、{@code abs/clamp/min/max/
 *       exp/sqrt/lerp/floor/ceil/round/pow}；</li>
 *   <li>{@code ;} 分隔的多语句与 {@code v.x = <expr>} 赋值（用于 timeline）。</li>
 * </ul>
 *
 * <p>解析/求值失败一律返回 0 或保留原变量表，绝不抛异常影响渲染线程。
 */
public final class MolangEval {

    private static final double PI = Math.PI;

    private MolangEval() {}

    /** 求单个表达式；空串或非法表达式返回 0。 */
    public static double eval(String expr, Map<String, Double> vars) {
        if (expr == null || expr.isBlank()) return 0.0D;
        try {
            Parser p = new Parser(expr);
            double v = p.ternary(vars == null ? Map.of() : vars);
            return p.pos < p.end && !Character.isWhitespace(p.src.charAt(p.pos))
                    ? 0.0D : finite(v);
        } catch (RuntimeException ex) {
            return 0.0D;
        }
    }

    /** 条件真值判定（Molang 以非 0 为真）。 */
    public static boolean truth(String expr, Map<String, Double> vars) {
        return eval(expr, vars) != 0.0D;
    }

    /** 执行以 {@code ;} 分隔的语句（含赋值），返回更新后的变量表。 */
    public static Map<String, Double> statements(String src, Map<String, Double> vars) {
        Map<String, Double> out = vars == null ? new HashMap<>() : new HashMap<>(vars);
        if (src == null || src.isBlank()) return out;
        for (String raw : src.split(";")) {
            String part = raw.trim();
            if (part.isEmpty()) continue;
            int eq = part.indexOf('=');
            if (eq > 0 && eq < part.length() - 1
                    && part.charAt(eq - 1) != '=' && part.charAt(eq + 1) != '=') {
                String lhs = canonical(part.substring(0, eq).trim());
                if (!lhs.isEmpty() && !lhs.startsWith("math.")) {
                    out.put(lhs, eval(part.substring(eq + 1), out));
                }
            } else {
                eval(part, out);
            }
        }
        return out;
    }

    /** 从女仆引擎现有姿态量构造一组常用 Molang 变量（不修改全局状态）。 */
    public static Map<String, Double> standardVars(double animTimeSeconds, double headYawDeg,
                                                   double headPitchDeg, double health, double maxHealth,
                                                   double groundSpeed, double verticalSpeed,
                                                   boolean firstPerson, boolean hasMainhand,
                                                   boolean hasOffhand) {
        Map<String, Double> m = new HashMap<>();
        m.put("math.pi", PI);
        m.put("math.e", Math.E);
        m.put("query.anim_time", animTimeSeconds);
        m.put("q.anim_time", animTimeSeconds);
        // r47：与 GECKO 路径 MaidGeoModel.updateMolangContext 对齐 ——
        // ysm.head_yaw / head_x_rotation 取头部相对躯干偏航的负值，ysm.head_pitch /
        // head_y_rotation 取俯仰的负值（上方为正）。旧版直接放正值导致头发/裙摆反相。
        m.put("query.head_x_rotation", -headYawDeg);
        m.put("query.head_y_rotation", -headPitchDeg);
        m.put("query.health", health);
        m.put("query.max_health", maxHealth);
        m.put("query.ground_speed", groundSpeed);
        m.put("query.vertical_speed", verticalSpeed);
        m.put("query.is_jumping", verticalSpeed > 0.01D ? 1.0D : 0.0D);
        m.put("query.life_time", animTimeSeconds);
        m.put("ysm.head_yaw", -headYawDeg);
        m.put("ysm.head_pitch", -headPitchDeg);
        m.put("ysm.has_mainhand", hasMainhand ? 1.0D : 0.0D);
        m.put("ysm.has_offhand", hasOffhand ? 1.0D : 0.0D);
        m.put("ysm.first_person_mod_hide", firstPerson ? 1.0D : 0.0D);
        return m;
    }

    private static String canonical(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.startsWith("variable.")) return "v." + n.substring("variable.".length());
        if (n.startsWith("temp.")) return "t." + n.substring("temp.".length());
        // q.foo 与 query.foo 是同一变量（上游 Molang 两种写法通用）
        if (n.startsWith("q.")) return "query." + n.substring(2);
        return n;
    }

    private static double finite(double v) {
        return Double.isFinite(v) ? v : 0.0D;
    }

    private static final class Parser {
        final String src;
        final int end;
        int pos;

        Parser(String src) {
            this.src = src;
            this.end = src.length();
        }

        void ws() {
            while (pos < end && Character.isWhitespace(src.charAt(pos))) pos++;
        }

        boolean eat(String token) {
            ws();
            if (src.startsWith(token, pos)) {
                pos += token.length();
                return true;
            }
            return false;
        }

        double ternary(Map<String, Double> vars) {
            double cond = or(vars);
            ws();
            if (pos < end && src.charAt(pos) == '?') {
                pos++;
                double yes = ternary(vars);
                ws();
                if (pos < end && src.charAt(pos) == ':') {
                    pos++;
                    return cond != 0.0D ? yes : ternary(vars);
                }
                return cond != 0.0D ? yes : 0.0D;
            }
            return cond;
        }

        double or(Map<String, Double> vars) {
            double v = and(vars);
            while (eat("||")) {
                double r = and(vars);
                v = (v != 0.0D || r != 0.0D) ? 1.0D : 0.0D;
            }
            return v;
        }

        double and(Map<String, Double> vars) {
            double v = equality(vars);
            while (eat("&&")) {
                double r = equality(vars);
                v = (v != 0.0D && r != 0.0D) ? 1.0D : 0.0D;
            }
            return v;
        }

        double equality(Map<String, Double> vars) {
            double v = comparison(vars);
            while (true) {
                if (eat("==")) v = (v == comparison(vars)) ? 1.0D : 0.0D;
                else if (eat("!=")) v = (v != comparison(vars)) ? 1.0D : 0.0D;
                else break;
            }
            return v;
        }

        double comparison(Map<String, Double> vars) {
            double v = additive(vars);
            while (true) {
                if (eat("<=")) v = (v <= additive(vars)) ? 1.0D : 0.0D;
                else if (eat(">=")) v = (v >= additive(vars)) ? 1.0D : 0.0D;
                else if (eat("<")) v = (v < additive(vars)) ? 1.0D : 0.0D;
                else if (eat(">")) v = (v > additive(vars)) ? 1.0D : 0.0D;
                else break;
            }
            return v;
        }

        double additive(Map<String, Double> vars) {
            double v = multiplicative(vars);
            while (true) {
                if (eat("+")) v += multiplicative(vars);
                else if (eat("-")) v -= multiplicative(vars);
                else break;
            }
            return v;
        }

        double multiplicative(Map<String, Double> vars) {
            double v = unary(vars);
            while (true) {
                if (eat("*")) v *= unary(vars);
                else if (eat("/")) {
                    double d = unary(vars);
                    v = Math.abs(d) < 1.0E-12D ? 0.0D : v / d;
                } else break;
            }
            return v;
        }

        double unary(Map<String, Double> vars) {
            if (eat("!")) return unary(vars) == 0.0D ? 1.0D : 0.0D;
            if (eat("-")) return -unary(vars);
            if (eat("+")) return unary(vars);
            return primary(vars);
        }

        double primary(Map<String, Double> vars) {
            ws();
            if (pos >= end) throw new IllegalArgumentException("eof");
            char c = src.charAt(pos);
            if (c == '(') {
                pos++;
                double v = ternary(vars);
                if (!eat(")")) throw new IllegalArgumentException("unclosed (");
                return v;
            }
            if (Character.isDigit(c) || c == '.' && pos + 1 < end && Character.isDigit(src.charAt(pos + 1))) {
                int start = pos;
                while (pos < end && (Character.isDigit(src.charAt(pos)) || src.charAt(pos) == '.')) pos++;
                return Double.parseDouble(src.substring(start, pos));
            }
            int start = pos;
            while (pos < end && (Character.isLetterOrDigit(src.charAt(pos))
                    || src.charAt(pos) == '_' || src.charAt(pos) == '.')) pos++;
            if (pos == start) throw new IllegalArgumentException("unexpected char " + c);
            String name = canonical(src.substring(start, pos));
            ws();
            if (pos < end && src.charAt(pos) == '(') {
                pos++;
                double[] args = new double[8];
                int n = 0;
                if (!eat(")")) {
                    while (true) {
                        double a = ternary(vars);
                        if (n < args.length) args[n] = a;
                        n++;
                        if (eat(",")) continue;
                        if (eat(")")) break;
                        throw new IllegalArgumentException("unclosed (");
                    }
                }
                return function(name, args, n, vars);
            }
            if ("true".equals(name)) return 1.0D;
            if ("false".equals(name)) return 0.0D;
            if ("math.pi".equals(name)) return PI;
            if ("math.e".equals(name)) return Math.E;
            Double v = vars.get(name);
            return v == null ? 0.0D : v;
        }

        private double function(String name, double[] a, int n, Map<String, Double> vars) {
            switch (name) {
                case "math.sin": return n > 0 ? Math.sin(Math.toRadians(a[0])) : 0.0D;
                case "math.cos": return n > 0 ? Math.cos(Math.toRadians(a[0])) : 0.0D;
                case "math.tan": return n > 0 ? Math.tan(Math.toRadians(a[0])) : 0.0D;
                case "math.asin": return n > 0 ? Math.asin(clampUnit(a[0])) : 0.0D;
                case "math.acos": return n > 0 ? Math.acos(clampUnit(a[0])) : 0.0D;
                case "math.atan": return n > 0 ? Math.atan(a[0]) : 0.0D;
                case "math.atan2": return n >= 2 ? Math.atan2(a[0], a[1]) : 0.0D;
                case "math.abs": return n > 0 ? Math.abs(a[0]) : 0.0D;
                case "math.sqrt": return n > 0 && a[0] >= 0 ? Math.sqrt(a[0]) : 0.0D;
                case "math.exp": return n > 0 ? Math.exp(Math.max(-20.0D, Math.min(20.0D, a[0]))) : 0.0D;
                case "math.ln": return n > 0 && a[0] > 0 ? Math.log(a[0]) : 0.0D;
                case "math.floor": return n > 0 ? Math.floor(a[0]) : 0.0D;
                case "math.ceil": return n > 0 ? Math.ceil(a[0]) : 0.0D;
                case "math.round": return n > 0 ? Math.round(a[0]) : 0.0D;
                case "math.trunc": return n > 0 ? (a[0] < 0 ? Math.ceil(a[0]) : Math.floor(a[0])) : 0.0D;
                case "math.min": return n >= 2 ? Math.min(a[0], a[1]) : 0.0D;
                case "math.max": return n >= 2 ? Math.max(a[0], a[1]) : 0.0D;
                case "math.pow": return n >= 2 ? Math.pow(a[0], a[1]) : 0.0D;
                case "math.mod": return n >= 2 && Math.abs(a[1]) > 1.0E-12D ? a[0] % a[1] : 0.0D;
                case "math.clamp":
                    return n >= 3 ? Math.max(a[1], Math.min(a[2], a[0])) : 0.0D;
                case "math.lerp":
                    return n >= 3 ? a[0] + (a[1] - a[0]) * a[2] : 0.0D;
                case "math.lerprotate":
                    return n >= 3 ? lerpDegrees(a[0], a[1], a[2]) : 0.0D;
                case "math.min_angle": {
                    if (n < 1) return 0.0D;
                    double ang = wrapDegrees(a[0]);
                    return ang >= 180.0D ? ang - 360.0D : (ang < -180.0D ? ang + 360.0D : ang);
                }
                case "math.hermite_blend": {
                    // 上游 HermitBlend: floor(3x^2 - 2x^3)，参数按 ceil 截断
                    if (n < 1) return 0.0D;
                    double xb = Math.ceil(a[0]);
                    return Math.floor(3.0D * xb * xb - 2.0D * xb * xb * xb);
                }
                case "math.hermite": {
                    // 标准 4 点 Hermite 三次插值
                    if (n < 5) return 0.0D;
                    double p0 = a[0], p1 = a[1], p2 = a[2], p3 = a[3], x = a[4];
                    double c = -0.5D * p0 + 1.5D * p1 - 1.5D * p2 + 0.5D * p3;
                    double b = p0 - 2.5D * p1 + 2.0D * p2 - 0.5D * p3;
                    double d = -0.5D * p0 + 0.5D * p2;
                    return ((c * x + b) * x + d) * x + p1;
                }
                case "math.die_roll":
                case "math.die_roll_integer":
                case "math.random":
                case "math.random_integer":
                case "math.randomi":
                case "math.roll":
                case "math.rolli":
                    return 0.0D;
                default:
                    // r47：未知函数不再把第一个参数透传成荒唐数值，按 Molang 缺省返回 0。
                    return 0.0D;
            }
        }

        private static double clampUnit(double v) {
            return Math.max(-1.0D, Math.min(1.0D, v));
        }

        private static double wrapDegrees(double deg) {
            double r = deg % 360.0D;
            return r < -180.0D ? r + 360.0D : (r >= 180.0D ? r - 360.0D : r);
        }

        private static double lerpDegrees(double a, double b, double t) {
            a = wrapDegrees(a);
            b = wrapDegrees(b);
            double delta = wrapDegrees(b - a);
            double v = a + delta * t;
            return wrapDegrees(v);
        }
    }
}
