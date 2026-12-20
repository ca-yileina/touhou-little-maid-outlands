package com.github.tartaricacid.touhoulittlemaid.entity;

import software.bernie.geckolib3.core.IAnimatable;
import software.bernie.geckolib3.core.controller.AnimationController;
import software.bernie.geckolib3.core.manager.AnimationData;
import software.bernie.geckolib3.core.manager.AnimationFactory;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** GeckoLib 3.0.31 iterates a HashMap. The pack expects pre-layers, body, hands and post-layers in that order. */
final class MaidAnimationFactory extends AnimationFactory {
    private final IAnimatable maid;
    private final Map<Integer, AnimationData> instances = new HashMap<>();
    private String model;
    private Object definition;

    void selectDefinition(Object selected) {
        if (definition != selected) {
            definition = selected;
            instances.clear();
        }
    }

    MaidAnimationFactory(IAnimatable maid) {
        super(maid);
        this.maid = maid;
    }

    @Override
    public AnimationData getOrCreateAnimationData(Integer id) {
        String selected = ((EntityMaid) maid).getModelId();
        if (!java.util.Objects.equals(model, selected)) {
            instances.clear(); // Each skin has different clips, bone references and initial poses.
            model = selected;
        }
        return instances.computeIfAbsent(id, unused -> {
            AnimationData data = new OrderedData();
            maid.registerControllers(data);
            return data;
        });
    }

    private static final class OrderedData extends AnimationData {
        private final LinkedHashMap<String, AnimationController> controllers = new LinkedHashMap<>();
        @Override public HashMap<String, AnimationController> getAnimationControllers() { return controllers; }
        @Override public AnimationController addAnimationController(AnimationController controller) {
            return controllers.put(controller.getName(), controller);
        }
    }
}
