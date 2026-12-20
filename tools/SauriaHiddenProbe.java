import software.bernie.geckolib3.geo.raw.pojo.Converter;

/**
 * build200 门禁探针：验证 SauriaLib 的 Jackson 解析器对 "hidden" 字段的容忍度。
 *
 * <p>用法：javac -cp <SauriaLib.jar> SauriaHiddenProbe.java && java -cp <jar>:. SauriaHiddenProbe
 *
 * <p>输出两行：
 * <pre>
 * RAW_WITH_HIDDEN=FAIL          // 原始带 hidden 的 JSON 必须解析失败（证明 bug 存在）
 * STRIPPED_NO_HIDDEN=OK         // 删除 hidden 后必须解析成功（证明 GeoCompat 修复有效）
 * </pre>
 * 门禁脚本据此断言：既证明根因真实存在，又证明修复方向正确。
 */
public class SauriaHiddenProbe {
    // 与 GeoCompat 净化后等价的最小合法 1.12 几何：只有 SauriaLib POJO 认识的字段。
    private static final String STRIPPED =
            "{\"format_version\":\"1.12.0\",\"minecraft:geometry\":[{"
          + "\"description\":{\"identifier\":\"geometry.test\",\"texture_width\":128,\"texture_height\":128},"
          + "\"bones\":[{\"name\":\"armLeft\",\"pivot\":[0,0,0],"
          + "\"cubes\":[{\"origin\":[0,0,0],\"size\":[1,1,1],\"uv\":[0,0]}]}]}]}";
    // 同一份几何，但在 bone 上加了第三方包常见的 "hidden": true。
    private static final String RAW_WITH_HIDDEN = STRIPPED.replace(
            "\"name\":\"armLeft\"", "\"name\":\"armLeft\",\"hidden\":true");

    public static void main(String[] args) {
        System.out.println("RAW_WITH_HIDDEN=" + parse(RAW_WITH_HIDDEN));
        System.out.println("STRIPPED_NO_HIDDEN=" + parse(STRIPPED));
    }

    private static String parse(String json) {
        try {
            Converter.fromJsonString(json);
            return "OK";
        } catch (Throwable e) {
            return "FAIL";
        }
    }
}
