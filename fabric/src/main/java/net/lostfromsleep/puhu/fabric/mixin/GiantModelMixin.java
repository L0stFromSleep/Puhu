package net.lostfromsleep.puhu.fabric.mixin;

//? if >=1.20 {
// 1.20 and later swap the model through fabric's ModelLoadingPlugin; nothing to do here.
@org.spongepowered.asm.mixin.Mixin(net.minecraft.client.renderer.block.BlockModelShaper.class)
public abstract class GiantModelMixin {
}
//?} else {
/*import net.lostfromsleep.puhu.fabric.client.FabricGiantPartModel;
import net.lostfromsleep.puhu.giant.GiantPartBlock;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;

// fabric-api has no model-loading API on 1.19.2, so the baked models are swapped here instead.
@Mixin(BlockModelShaper.class)
public abstract class GiantModelMixin {

    @Shadow @Final @Mutable private Map<BlockState, BakedModel> modelByStateCache;

    @Inject(method = "rebuildCache", at = @At("RETURN"))
    private void puhu$wrapGiants(CallbackInfo info) {
        Map<BlockState, BakedModel> swapped = null;
        for (Map.Entry<BlockState, BakedModel> entry : modelByStateCache.entrySet()) {
            if (!(entry.getKey().getBlock() instanceof GiantPartBlock)) continue;
            if (swapped == null) swapped = new HashMap<>(modelByStateCache);
            swapped.put(entry.getKey(), new FabricGiantPartModel(entry.getValue()));
        }
        // The cache is immutable once built, so it is replaced rather than edited.
        if (swapped != null) modelByStateCache = swapped;
    }
}
*///?}
