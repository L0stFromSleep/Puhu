package net.lostfromsleep.puhu.scale;

import net.lostfromsleep.puhu.Ids;
import net.lostfromsleep.puhu.Puhu;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

final class AttributeScaleBackend implements ScaleBackend {

//? if >=1.20.5 {
    static final ResourceLocation MODIFIER = Ids.puhu("scale");

    private record Scaled(Holder<Attribute> attribute, DoubleUnaryOperator factor) {}

    // Jump height goes with velocity squared, hence the root.
    private static final List<Scaled> SCALED = List.of(
            new Scaled(Attributes.SCALE, s -> s),
            new Scaled(Attributes.STEP_HEIGHT, s -> s),
            new Scaled(Attributes.MOVEMENT_SPEED, s -> s),
            new Scaled(Attributes.JUMP_STRENGTH, Math::sqrt),
            new Scaled(Attributes.BLOCK_INTERACTION_RANGE, s -> s),
            new Scaled(Attributes.ENTITY_INTERACTION_RANGE, s -> s),
            new Scaled(Attributes.SAFE_FALL_DISTANCE, s -> s));

    @Override
    public String name() {
        return "attribute";
    }

    @Override
    public float minScale() {
        return 0.0625f;
    }

    @Override
    public float maxScale() {
        return 16.0f;
    }

    @Override
    public void apply(Entity entity, float target, int ticks) {
        if (!(entity instanceof LivingEntity living)) return;

        ScaleState state = ScaleAttachments.get(living);
        state.animFrom = current(living);
        state.animTo = target;
        state.animTick = 0;
        state.animTotal = Math.max(0, ticks);
        if (state.animTotal == 0 || Math.abs(state.animFrom - target) < 1.0e-4f) {
            write(living, state, target);
            state.animTotal = 0;
            return;
        }
        ScaleSystem.animate(living);
    }

    @Override
    public boolean tickTransition(Entity entity) {
        if (!(entity instanceof LivingEntity living) || !ScaleAttachments.has(living)) return false;

        ScaleState state = ScaleAttachments.get(living);
        if (state.animTotal <= 0) return false;

        state.animTick++;
        float t = Mth.clamp(state.animTick / (float) state.animTotal, 0.0f, 1.0f);
        // Geometric, so every tick of a 1/16 shrink looks like the same step.
        float s = (float) (state.animFrom * Math.pow(state.animTo / state.animFrom, t));
        write(living, state, t >= 1.0f ? state.animTo : s);
        if (t >= 1.0f) {
            state.animTotal = 0;
            return false;
        }
        return true;
    }

    @Override
    public float current(Entity entity) {
        if (!(entity instanceof LivingEntity living)) return 1.0f;
        AttributeInstance instance = living.getAttribute(Attributes.SCALE);
        AttributeModifier modifier = instance == null ? null : instance.getModifier(MODIFIER);
        return modifier == null ? 1.0f : (float) (1.0 + modifier.amount());
    }

    @Override
    public float target(Entity entity) {
        if (!(entity instanceof LivingEntity living) || !ScaleAttachments.has(living)) return current(entity);
        ScaleState state = ScaleAttachments.get(living);
        return state.animTotal > 0 ? state.animTo : current(entity);
    }

    @Override
    public float total(Entity entity) {
        return entity instanceof LivingEntity living ? living.getScale() : 1.0f;
    }

    @Override
    public float stepSensitivity(Entity entity) {
        return current(entity);
    }

    @Override
    public void strip(Entity entity) {
        if (!(entity instanceof LivingEntity living)) return;
        if (current(living) == 1.0f) return;
        write(living, ScaleAttachments.get(living), 1.0f);
    }

    private static void write(LivingEntity living, ScaleState state, float s) {
        for (Scaled scaled : SCALED) {
            AttributeInstance instance = living.getAttribute(scaled.attribute());
            if (instance == null) continue;
            if (Math.abs(s - 1.0f) < 1.0e-5f) {
                instance.removeModifier(MODIFIER);
            } else {
                instance.addOrReplacePermanentModifier(new AttributeModifier(MODIFIER,
                        scaled.factor().applyAsDouble(s) - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }

        // A player's flying speed is an ability, not an attribute.
        if (living instanceof Player player) {
            var abilities = player.getAbilities();
            if (state.flySpeedBase <= 0) state.flySpeedBase = abilities.getFlyingSpeed();
            abilities.setFlyingSpeed(state.flySpeedBase * s);
            if (Math.abs(s - 1.0f) < 1.0e-5f) {
                abilities.setFlyingSpeed(state.flySpeedBase);
                state.flySpeedBase = -1.0f;
            }
            player.onUpdateAbilities();
        }
        living.refreshDimensions();
    }
//?} else {
/*    static final ResourceLocation MODIFIER = Ids.puhu("scale");

    // 1.20.1 has no scale attribute, and no attribute this mod could stand in for one, so there is
    // no vanilla way to resize an entity. Scaling on 1.20.1 needs Pehkui; this backend reports a
    // range of exactly 1 so nothing tries to use it.
    @Override
    public String name() {
        return "none";
    }

    @Override
    public float minScale() {
        return 1.0f;
    }

    @Override
    public float maxScale() {
        return 1.0f;
    }

    @Override
    public void apply(Entity entity, float target, int ticks) {
    }

    @Override
    public float current(Entity entity) {
        return 1.0f;
    }

    @Override
    public float target(Entity entity) {
        return 1.0f;
    }

    @Override
    public float total(Entity entity) {
        return 1.0f;
    }

    @Override
    public float stepSensitivity(Entity entity) {
        return 1.0f;
    }
*/
//?}
}
