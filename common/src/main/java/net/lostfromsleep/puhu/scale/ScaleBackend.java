package net.lostfromsleep.puhu.scale;

import net.minecraft.world.entity.Entity;

public interface ScaleBackend {

    String name();

    float minScale();

    float maxScale();

    void apply(Entity entity, float target, int ticks);

    float current(Entity entity);

    float target(Entity entity);

    // Whole size, including scaling from outside this mod.
    float total(Entity entity);

    // Real step height per point of the attribute.
    float stepSensitivity(Entity entity);

    default boolean tickTransition(Entity entity) {
        return false;
    }

    default void strip(Entity entity) {
    }
}
