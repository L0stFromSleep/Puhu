package net.lostfromsleep.puhu.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

public final class GiantClient {

    private GiantClient() {
    }

    // A giant never crosses a section, so its own section is the only one to mesh again.
    public static void changed(long origin) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.levelRenderer == null) return;
        BlockPos pos = BlockPos.of(origin);
        mc.levelRenderer.setSectionDirty(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getY()),
                SectionPos.blockToSectionCoord(pos.getZ()));
    }
}
