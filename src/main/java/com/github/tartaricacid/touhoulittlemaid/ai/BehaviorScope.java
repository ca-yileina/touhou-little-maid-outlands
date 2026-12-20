package com.github.tartaricacid.touhoulittlemaid.ai;

/** 只控制活动归属，移动、物品和实体条件由具体行为判断。 */
public enum BehaviorScope {
    CORE, WORK, IDLE, REST, MEAL, LEISURE;

    public boolean allows(MaidActivity activity) {
        return switch (this) {
            case CORE -> true;
            case WORK -> activity == MaidActivity.WORK || activity == MaidActivity.RIDE_WORK;
            case IDLE -> activity == MaidActivity.IDLE || activity == MaidActivity.RIDE_IDLE;
            case REST -> activity == MaidActivity.REST || activity == MaidActivity.RIDE_REST;
            case MEAL -> activity == MaidActivity.WORK || activity == MaidActivity.IDLE;
            case LEISURE -> activity != MaidActivity.PANIC && activity != MaidActivity.CORE
                    && activity != MaidActivity.RIDE_REST;
        };
    }
}
