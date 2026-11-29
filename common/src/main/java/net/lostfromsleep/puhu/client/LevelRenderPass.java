package net.lostfromsleep.puhu.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
//? if >=1.19.4 {
import org.joml.Matrix4f;
//?} else
/*import com.mojang.math.Matrix4f;*/

/**
 * One world-render pass, as much of it as this mod's renderers need. Each loader's own render event
 * carries the same things under different names; this is what both adapt to.
 */
public interface LevelRenderPass {

    Vec3 cameraPos();

    Frustum frustum();

    PoseStack pose();

    Matrix4f modelView();

    Matrix4f projection();

    float partialTick();

    MultiBufferSource buffers();
}
