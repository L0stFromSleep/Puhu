package net.lostfromsleep.puhu.scale.path;

import net.lostfromsleep.puhu.Compat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// One frame block is `unit` world blocks: the mob is full size in it.
public final class ScaledFrame {

    // The frame being searched right now, server thread only.
    private static ScaledFrame active;

    final Entity mob;
    final double unit;
    final float bodyScale;
    private final Thread thread;
    private final double worldX;
    private final double worldY;
    private final double worldZ;
    private final int frameX;
    private final int frameY;
    private final int frameZ;

    ScaledFrame(Entity mob, double unit, float bodyScale) {
        this.mob = mob;
        this.unit = unit;
        this.bodyScale = bodyScale;
        this.thread = Thread.currentThread();
        // Snapped so frame blocks line up with cells.
        this.worldX = Math.floor(mob.getX() / unit) * unit;
        this.worldY = Math.floor(mob.getY() / unit) * unit;
        this.worldZ = Math.floor(mob.getZ() / unit) * unit;
        BlockPos anchor = mob.blockPosition();
        this.frameX = anchor.getX();
        this.frameY = anchor.getY();
        this.frameZ = anchor.getZ();
    }

    static void activate(ScaledFrame frame) {
        active = frame;
    }

    static void deactivate() {
        active = null;
    }

    public static ScaledFrame forEntity(Object entity) {
        ScaledFrame frame = active;
        return frame != null && frame.mob == entity && frame.thread == Thread.currentThread() ? frame : null;
    }

    public double toFrameX(double x) {
        return frameX + (x - worldX) / unit;
    }

    public double toFrameY(double y) {
        return frameY + (y - worldY) / unit;
    }

    public double toFrameZ(double z) {
        return frameZ + (z - worldZ) / unit;
    }

    public double toWorldX(double x) {
        return worldX + (x - frameX) * unit;
    }

    public double toWorldY(double y) {
        return worldY + (y - frameY) * unit;
    }

    public double toWorldZ(double z) {
        return worldZ + (z - frameZ) * unit;
    }

    public Vec3 toFrame(Vec3 world) {
        return new Vec3(toFrameX(world.x), toFrameY(world.y), toFrameZ(world.z));
    }

    public Vec3 toWorld(Vec3 frame) {
        return new Vec3(toWorldX(frame.x), toWorldY(frame.y), toWorldZ(frame.z));
    }

    public AABB toFrame(AABB box) {
        return new AABB(toFrameX(box.minX), toFrameY(box.minY), toFrameZ(box.minZ),
                toFrameX(box.maxX), toFrameY(box.maxY), toFrameZ(box.maxZ));
    }

    public AABB toWorld(AABB box) {
        return new AABB(toWorldX(box.minX), toWorldY(box.minY), toWorldZ(box.minZ),
                toWorldX(box.maxX), toWorldY(box.maxY), toWorldZ(box.maxZ));
    }

    public AABB worldCube(int x, int y, int z) {
        return new AABB(toWorldX(x), toWorldY(y), toWorldZ(z), toWorldX(x + 1), toWorldY(y + 1), toWorldZ(z + 1));
    }

    public BlockPos frameBlock(Vec3 world) {
        return Compat.blockPos(toFrameX(world.x), toFrameY(world.y), toFrameZ(world.z));
    }

    public double unit() {
        return unit;
    }
}
