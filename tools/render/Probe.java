class Probe {
    public static final java.util.List<String> logs = new java.util.ArrayList<>();
    static final StringBuilder calls = new StringBuilder();
    public static int geoLookups;
    public static String emote = "";
    static double bubbleY;
    static String failures = "";
    static final GeoRenderMaid renderer = new GeoRenderMaid(new RenderManager());

    public static void draw(char route) {
        if (route == 'L') assert GlStateManager.depth == 0 : "备用模型继承错误缩放";
        calls.append(route);
        if (failures.indexOf(route) >= 0) throw new IllegalStateException("probe-" + route);
    }

    static void frame(String id, String expected) {
        calls.setLength(0);
        renderer.doRender(new EntityMaid(id), 1, 2, 3, 0, 0);
        assert expected.contentEquals(calls) : id + " expected=" + expected + " got=" + calls;
        assert GlStateManager.depth == 0;
    }

    static long count(String fragment) {
        return logs.stream().filter(line -> line.contains(fragment)).count();
    }

    public static void main(String[] args) {
        frame("g:test", "S");
        frame("b:list", "N");
        frame("b:normal", args[0].equals("legacy") ? "S" : "N");
        if (!args[0].equals("default")) return;
        assert geoLookups == 0;
        emote = "test";
        frame("b:hidden", "");
        assert bubbleY == 0;
        frame("b:hiddenTeam", "N");
        frame("b:normal", "N");
        // r19：气泡在模型缩放矩阵外渲染，世界锚点 = y + scale(0.65) * (48/16 + 0.25) = 2 + 2.1125
        assert geoLookups == 0 && Math.abs(bubbleY - 4.1125) < 1e-4;
        frame("b:bad", "L");
        assert geoLookups == 0 && bubbleY == 4.25;
        frame("g:test", "S");
        // r19：GECKO 路径同样在缩放矩阵外画气泡，世界锚点 = y + 0.65 * (32/16 + 0.25) = 3.4625
        assert geoLookups == 1 && Math.abs(bubbleY - 3.4625) < 1e-4;
        emote = "";
        frame("missing", "S");
        assert count("requested=missing resolved=g:default kind=GECKO") == 1 : logs;
        System.setProperty("tlm.legacyBedrock", "1");
        frame("b:normal", "S");
        frame("b:list", "N");
        for (String value : new String[]{"1", "true"}) {
            System.setProperty("tlm.nativeRender", value);
            frame("g:test", "S");
            frame("b:normal", "N");
        }
        System.clearProperty("tlm.nativeRender");
        logs.clear();
        GeoRenderMaid.clearBrokenCache();
        failures = "S";
        frame("g:test", "SL");
        frame("g:test", "L");
        assert count("fallback=LEGACY next=LEGACY") == 1 && count("route=LEGACY") == 1 : logs;
        frame("b:normal", "SL");
        assert count("fallback=LEGACY next=NATIVE") == 1 : logs;
        frame("b:normal", "N");
        failures = "NL";
        frame("b:normal", "NL");
        frame("b:normal", "NL");
        assert count("failed=NATIVE fallback=LEGACY") == 1 && count("failed=LEGACY") == 1 : logs;
        failures = "";
        GeoRenderMaid.clearBrokenCache();
        frame("g:test", "S");
        frame("g:test", "S");
        frame("b:normal", "S");
        assert count("route=SAURIA") == 4 : logs;
    }
}

class MaidModelCatalog {
    record Def(String modelId) {
        boolean isBedrock() { return modelId.startsWith("b:"); }
        String kind() { return isBedrock() ? "BEDROCK" : "GECKO"; }
        float scale() { return 0.65f; }
        ResourceLocation texture() { return null; }
        String geo() { return "probe.json"; }
    }
    static MaidModelCatalog get() { return new MaidModelCatalog(); }
    Def findOrDefault(String id) { return new Def(id.equals("missing") ? "g:default" : id); }
    ResourceLocation safeTexture() { return null; }
}
class RenderMaidNative {
    record Model(float topPx) {}
    RenderMaidNative(RenderManager manager) {}
    Model resolve(EntityMaid maid) {
        return maid.getModelId().equals("b:bad") ? null : new Model(48);
    }
    void doRender(EntityMaid m, double x, double y, double z, float yaw, float ticks) { Probe.draw('N'); }
}
class RenderMaid {
    RenderMaid(RenderManager manager) {}
    void doRender(EntityMaid m, double x, double y, double z, float yaw, float ticks) { Probe.draw('L'); }
}
class LayerMaidEquipment { LayerMaidEquipment(GeoRenderMaid r) {} }
class MaidGeoModel {}
class MaidBedPose { static boolean apply(EntityMaid m, float s) { return false; } }
class MaidModelBounds { static float topPx(GeoModel model) { return 32; } }
class MaidEmoteRenderer { static void render(EntityMaid m, double x, double y, double z, String emote) {Probe.bubbleY = y;} }
