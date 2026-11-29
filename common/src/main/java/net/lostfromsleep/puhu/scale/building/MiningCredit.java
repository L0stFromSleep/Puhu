package net.lostfromsleep.puhu.scale.building;

import net.minecraft.nbt.CompoundTag;
import net.lostfromsleep.puhu.scale.PersistentData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

// Mining a fraction of a block - a pixel of a stone, a block of a giant stone - pays out a whole
// item only once a whole block's worth has been mined.
public final class MiningCredit {

    private static final String KEY = "puhu_mining_credit";

    private MiningCredit() {
    }

    public static void credit(Player player, BlockState state, double fraction) {
        CompoundTag all = PersistentData.of(player).getCompound(KEY);
        String key = net.lostfromsleep.puhu.Compat.blockId(state.getBlock()).toString();
        double total = all.getDouble(key) + fraction;
        while (total >= 1.0 - 1.0e-6) {
            total -= 1.0;
            give(player, new ItemStack(state.getBlock().asItem()));
        }
        all.putDouble(key, Math.max(0.0, total));
        PersistentData.of(player).put(KEY, all);
    }

    public static void give(Player player, ItemStack stack) {
        if (stack.isEmpty()) return;
        if (!player.getInventory().add(stack) && !stack.isEmpty()) player.drop(stack, false);
    }
}
