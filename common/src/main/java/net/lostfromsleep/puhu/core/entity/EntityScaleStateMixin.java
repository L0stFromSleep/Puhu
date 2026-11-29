package net.lostfromsleep.puhu.core.entity;

import net.lostfromsleep.puhu.scale.ScaleHolder;
import net.lostfromsleep.puhu.scale.ScaleState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import org.jetbrains.annotations.Nullable;

@Mixin(Entity.class)
public abstract class EntityScaleStateMixin implements ScaleHolder {

    @Unique
    @Nullable
    private ScaleState puhu$state;

    @Override
    public ScaleState puhu$scaleState() {
        if (puhu$state == null) puhu$state = new ScaleState();
        return puhu$state;
    }

    @Override
    @Nullable
    public ScaleState puhu$scaleStateOrNull() {
        return puhu$state;
    }

    @Override
    public void puhu$setScaleState(@Nullable ScaleState state) {
        puhu$state = state;
    }

    @Unique
    private CompoundTag puhu$data = new CompoundTag();

    @Override
    public CompoundTag puhu$persistentData() {
        return puhu$data;
    }

    @Inject(method = "saveWithoutId", at = @At("RETURN"))
    private void puhu$save(CompoundTag tag, CallbackInfoReturnable<CompoundTag> info) {
        if (puhu$state != null) info.getReturnValue().put("PuhuScale", puhu$state.save());
        if (!puhu$data.isEmpty()) info.getReturnValue().put("PuhuData", puhu$data);
    }

    @Inject(method = "load", at = @At("RETURN"))
    private void puhu$load(CompoundTag tag, CallbackInfo info) {
        if (tag.contains("PuhuScale")) puhu$state = ScaleState.load(tag.getCompound("PuhuScale"));
        if (tag.contains("PuhuData")) puhu$data = tag.getCompound("PuhuData");
    }
}
