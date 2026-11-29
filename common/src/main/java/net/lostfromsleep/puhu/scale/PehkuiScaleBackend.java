package net.lostfromsleep.puhu.scale;

import net.lostfromsleep.puhu.Compat;
import net.lostfromsleep.puhu.Ids;
import net.lostfromsleep.puhu.Puhu;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import virtuoel.pehkui.api.ScaleData;
import virtuoel.pehkui.api.ScaleModifier;
import virtuoel.pehkui.api.ScaleRegistries;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;
import virtuoel.pehkui.api.TypedScaleModifier;

// Only class-loaded when Pehkui is present.
final class PehkuiScaleBackend implements ScaleBackend {

    private static ScaleType type;

    // Multiplied into base, so Pehkui's /scale stacks with ours.
    static void register() {
        if (type != null) return;

        ResourceLocation id = Ids.puhu("scale");
        ScaleModifier modifier = new TypedScaleModifier(() -> type);
        type = ScaleRegistries.register(ScaleRegistries.SCALE_TYPES, id,
                ScaleType.Builder.create()
                        .affectsDimensions()
                        .defaultPersistence(true)
                        .addDependentModifier(modifier)
                        .build());
        ScaleRegistries.register(ScaleRegistries.SCALE_MODIFIERS, id, modifier);
        ScaleTypes.BASE.getDefaultBaseValueModifiers().add(modifier);
    }

    static boolean registered() {
        return type != null;
    }

    @Override
    public String name() {
        return "pehkui";
    }

    @Override
    public float minScale() {
        return 1.0f / 1024.0f;
    }

    @Override
    public float maxScale() {
        return 1024.0f;
    }

    @Override
    public void apply(Entity entity, float target, int ticks) {
        ScaleData data = type.getScaleData(entity);
        data.setScaleTickDelay(Math.max(0, ticks));
        if (ticks <= 0) data.setScale(target);
        data.setTargetScale(target);
    }

    @Override
    public float current(Entity entity) {
        return type.getScaleData(entity).getScale();
    }

    @Override
    public float target(Entity entity) {
        return type.getScaleData(entity).getTargetScale();
    }

    static float widthScale(Entity entity) {
        return virtuoel.pehkui.util.ScaleUtils.getBoundingBoxWidthScale(entity);
    }

    static float motionScale(Entity entity) {
        return virtuoel.pehkui.util.ScaleUtils.getMotionScale(entity);
    }

    @Override
    public float total(Entity entity) {
        return ScaleTypes.BASE.getScaleData(entity).getScale();
    }

    // Pehkui multiplies the attribute's value by its step height scale.
    @Override
    public float stepSensitivity(Entity entity) {
        if (entity instanceof LivingEntity living) {
            //? if >=1.20.5 {
            double attribute = living.getAttributeValue(Attributes.STEP_HEIGHT);
            //?} else
            /*double attribute = Compat.stepHeight(living);*/
            if (attribute > 1.0e-6) return (float) (Compat.stepHeight(living) / attribute);
        }
        return ScaleTypes.STEP_HEIGHT.getScaleData(entity).getScale();
    }
}
