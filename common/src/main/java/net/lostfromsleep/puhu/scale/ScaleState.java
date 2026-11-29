package net.lostfromsleep.puhu.scale;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

public final class ScaleState {

    final Map<ResourceLocation, Float> sources = new LinkedHashMap<>();
    float applied = 1.0f;

    // The attribute backend animates itself; Pehkui does its own.
    float animFrom = 1.0f;
    float animTo = 1.0f;
    int animTick;
    int animTotal;

    float flySpeedBase = -1.0f;
    // Set on a zone shrink; cleared on the first landing after it.
    boolean zoneLanding;
    // Last steady reading of scaling applied by other mods.
    float outside = 1.0f;

    public float product() {
        float product = 1.0f;
        for (float factor : sources.values()) product *= factor;
        return product;
    }

    public boolean has(ResourceLocation source) {
        return sources.containsKey(source);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        CompoundTag list = new CompoundTag();
        sources.forEach((id, factor) -> list.putFloat(id.toString(), factor));
        tag.put("sources", list);
        tag.putFloat("applied", applied);
        tag.putFloat("animTo", animTo);
        if (flySpeedBase > 0) tag.putFloat("flySpeedBase", flySpeedBase);
        return tag;
    }

    public static ScaleState load(CompoundTag tag) {
        ScaleState state = new ScaleState();
        CompoundTag list = tag.getCompound("sources");
        for (String key : list.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null) state.sources.put(id, list.getFloat(key));
        }
        state.applied = tag.contains("applied") ? tag.getFloat("applied") : 1.0f;
        state.animTo = tag.contains("animTo") ? tag.getFloat("animTo") : state.applied;
        state.animFrom = state.animTo;
        state.flySpeedBase = tag.contains("flySpeedBase") ? tag.getFloat("flySpeedBase") : -1.0f;
        return state;
    }
}
