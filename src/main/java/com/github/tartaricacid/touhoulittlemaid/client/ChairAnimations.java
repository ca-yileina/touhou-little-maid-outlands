package com.github.tartaricacid.touhoulittlemaid.client;

import com.github.tartaricacid.touhoulittlemaid.entity.ChairVariant;
import net.minecraft.util.ResourceLocation;
import software.bernie.geckolib3.core.IAnimatable;
import software.bernie.geckolib3.core.PlayState;
import software.bernie.geckolib3.core.builder.AnimationBuilder;
import software.bernie.geckolib3.core.controller.AnimationController;
import software.bernie.geckolib3.core.manager.AnimationData;
import software.bernie.geckolib3.core.manager.AnimationFactory;
import software.bernie.geckolib3.geo.render.built.GeoBone;
import software.bernie.geckolib3.geo.render.built.GeoModel;
import software.bernie.geckolib3.model.AnimatedGeoModel;

import java.time.LocalTime;

/** Built-in chair model pack. The wheel and clock use the pack's named rotation bones. */
final class ChairAnimations {
    private static final QinglukaModel QINGLUKA = new QinglukaModel();

    static {
        AnimationController.ModelFetcher<Qingluka> fetcher = animatable ->
                animatable instanceof Qingluka ? QINGLUKA : null;
        AnimationController.addModelFetcher(fetcher);
    }

    private ChairAnimations() {}

    static void apply(ChairVariant variant, GeoModel model, float age) {
        if (variant == ChairVariant.WATER_WHEEL) {
            model.getBone("xRotationNormalA").ifPresent(bone ->
                    bone.setRotationX((float) Math.toRadians(age % 360)));
        } else if (variant == ChairVariant.LUCKY_CAT_2M) {
            model.getBone("xReciprocate").ifPresent(bone ->
                    bone.setRotationX((float) (Math.cos(age * 0.3) * 0.2)));
            LocalTime now = LocalTime.now();
            float hours = (now.getHour() + now.getMinute() / 60F) % 12;
            float minutes = now.getMinute() + now.getSecond() / 60F;
            model.getBone("systemHourRotationZ").ifPresent(bone -> bone.setRotationZ((float) Math.toRadians(hours * 30)));
            model.getBone("systemMinuteRotationZ").ifPresent(bone -> bone.setRotationZ((float) Math.toRadians(minutes * 6)));
            model.getBone("systemSecondRotationZ").ifPresent(bone -> bone.setRotationZ((float) Math.toRadians(now.getSecond() * 6)));
        } else if (variant == ChairVariant.QINGLUKA) {
            QINGLUKA.animate(model);
        }
    }

    private static final class Qingluka implements IAnimatable {
        private final AnimationFactory factory = new AnimationFactory(this);
        private final AnimationBuilder loop = new AnimationBuilder().loop("parallel0");

        @Override
        public void registerControllers(AnimationData data) {
            data.addAnimationController(new AnimationController<>(this, "chair", 0, event -> {
                event.getController().setAnimation(loop);
                return PlayState.CONTINUE;
            }));
        }

        @Override
        public AnimationFactory getFactory() { return factory; }
    }

    /** This decoration has a single continuous loop independent of passengers or combat. */
    private static final class QinglukaModel extends AnimatedGeoModel<Qingluka> {
        private final ResourceLocation clip = new ResourceLocation("touhou_little_maid", "animations/chair/qingluka.animation.json");
        private final Qingluka animation = new Qingluka();
        private GeoModel bound;

        void animate(GeoModel model) {
            if (bound != model) {
                getAnimationProcessor().clearModelRendererList();
                for (GeoBone root : model.topLevelBones) registerBone(root);
                bound = model;
            }
            setLivingAnimations(animation, 0, null);
        }

        @Override
        public ResourceLocation getAnimationFileLocation(Qingluka ignored) { return clip; }
        @Override
        public ResourceLocation getModelLocation(Qingluka ignored) { return ChairVariant.QINGLUKA.geometry; }
        @Override
        public ResourceLocation getTextureLocation(Qingluka ignored) { return ChairVariant.QINGLUKA.texture; }
    }
}
