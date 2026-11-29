package net.lostfromsleep.puhu.api;

import net.lostfromsleep.puhu.scale.building.GiantBuilding;
import net.lostfromsleep.puhu.scale.building.ScaledBuilding;
import net.minecraft.world.entity.player.Player;

/**
 * The grid a scaled player places and mines on, which follows their size both ways: a shrunk
 * player works in cells of a block (built into {@link ReplicaAPI} carriers), a grown one in giant
 * blocks of several blocks a side (see {@link GiantAPI}). At full size both are 0 and the player
 * builds as vanilla does.
 */
public final class ScaledBuildingAPI {

    private ScaledBuildingAPI() {
    }

    /** Cells per block edge this player currently places and mines at, or 0 when not shrunk. */
    public static int edgeFor(Player player) {
        return ScaledBuilding.edgeFor(player);
    }

    /** Blocks per edge of the giant blocks this player currently places and mines, or 0 when not grown. */
    public static int giantSizeFor(Player player) {
        return GiantBuilding.sizeFor(player);
    }
}
