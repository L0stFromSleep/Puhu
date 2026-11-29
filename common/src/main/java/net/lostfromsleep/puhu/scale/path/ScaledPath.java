package net.lostfromsleep.puhu.scale.path;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;

// On vanilla's Path: its scaled frame and real goal.
public interface ScaledPath {

    @Nullable
    ScaledFrame puhu$frame();

    @Nullable
    Vec3 puhu$worldGoal();

    void puhu$attach(ScaledFrame frame, BlockPos worldTarget, Vec3 worldGoal);

    @Nullable
    static ScaledFrame frameOf(@Nullable Object path) {
        return path instanceof ScaledPath scaled ? scaled.puhu$frame() : null;
    }
}
