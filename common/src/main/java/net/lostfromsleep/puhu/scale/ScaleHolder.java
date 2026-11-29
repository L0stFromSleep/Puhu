package net.lostfromsleep.puhu.scale;

import org.jetbrains.annotations.Nullable;

/**
 * Implemented on {@code Entity} by {@code EntityScaleStateMixin}. This is the loader-agnostic stand
 * in for a data attachment: the state lives on the entity and saves with it, with no loader API.
 */
public interface ScaleHolder {

    /** The entity's scale state, created on first use. */
    ScaleState puhu$scaleState();

    /** The state if one was ever created, else {@code null} - never creates one. */
    @Nullable
    ScaleState puhu$scaleStateOrNull();

    void puhu$setScaleState(@Nullable ScaleState state);

    /** A tag for this mod's own bookkeeping, saved with the entity. */
    net.minecraft.nbt.CompoundTag puhu$persistentData();
}
