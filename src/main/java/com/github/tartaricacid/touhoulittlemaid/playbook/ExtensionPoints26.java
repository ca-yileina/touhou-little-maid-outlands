package com.github.tartaricacid.touhoulittlemaid.playbook;

/**
 * 对齐 26.1 {@code api/ILittleMaid} 的 14 个扩展点（逐个从源码提取）。
 *
 * <p>26.1 用 {@code TouhouLittleMaid.EXTENSIONS} 收集 ILittleMaid 实现，
 * 在各 Manager 初始化时回调；1.12.2 侧由 {@code domain.ExtensionRegistry} 承载，
 * 按优先级分发。保留同名扩展点，移植第三方附属模组时语义可以直接对上。
 */
public enum ExtensionPoints26 {
    BIND_MAID_BAUBLE("bindMaidBauble", "为物品绑定女仆饰品属性"),
    ADD_MAID_TASK("addMaidTask", "添加女仆任务"),
    ADD_MAID_BACKPACK("addMaidBackpack", "添加女仆背包"),
    ADD_MULTI_BLOCK("addMultiBlock", "添加多方块结构"),
    ADD_MAID_MEAL("addMaidMeal", "添加女仆饭类型"),
    ADD_EXTRA_MAID_BRAIN("addExtraMaidBrain", "添加额外 Brain 记忆/传感器"),
    REGISTER_CHAT_BUBBLE("registerChatBubble", "注册聊天气泡类型"),
    REGISTER_AI_CHAT_SERIALIZER("registerAIChatSerializer", "注册 AI 聊天站点序列化器"),
    REGISTER_AI_TOOL("registerAITool", "注册 LLM Function Call 工具"),
    REGISTER_AI_MAID_CONTEXT("registerAIMaidContext", "注册 LLM 上下文提供器"),
    REGISTER_BROOM_CONTROL("registerBroomControl", "注册扫帚控制方式"),
    REGISTER_SPECIAL_CROP_HANDLER("registerSpecialCropHandler", "注册特殊作物处理"),
    REGISTER_MAID_EDIBLE_BLOCK("registerMaidEdibleBlock", "注册可偷吃的方块食物"),
    ADD_MAID_TIPS("addMaidTips", "添加顶部提示");

    private final String methodName;
    private final String description;

    ExtensionPoints26(String methodName, String description) {
        this.methodName = methodName;
        this.description = description;
    }

    /** 26.1 ILittleMaid 里的方法名，便于与上游源码逐字核对。 */
    public String methodName() { return methodName; }
    public String description() { return description; }
    public static int size() { return values().length; }
}
