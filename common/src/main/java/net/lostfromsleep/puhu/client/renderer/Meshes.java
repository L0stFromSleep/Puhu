package net.lostfromsleep.puhu.client.renderer;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
//? if >=1.19.4 {
import org.joml.Matrix4f;
//?} else
/*import com.mojang.math.Matrix4f;*/

/**
 * The chunk-mesh buffer API, which was rebuilt in 1.21: a builder now draws into a separate
 * {@code ByteBufferBuilder} and hands back a {@code MeshData}, where before it owned its own
 * memory and handed back a {@code RenderedBuffer}. Both are opaque here - a finished mesh is only
 * ever uploaded, and the memory behind it only ever closed - so the renderer holds them as
 * {@code Object} and every difference lives in this one class.
 */
public final class Meshes {

    private Meshes() {
    }

    /** A builder and whatever memory it draws into, which has to be closed once uploaded. */
    public record Buffers(BufferBuilder builder, @Nullable AutoCloseable memory) {
    }

    public static Buffers begin() {
        //? if >=1.20.5 {
        var bytes = new com.mojang.blaze3d.vertex.ByteBufferBuilder(1 << 18);
        return new Buffers(new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK), bytes);
        //?} else {
        /*BufferBuilder builder = new BufferBuilder(1 << 18);
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        return new Buffers(builder, null);
        *///?}
    }

    /** The finished mesh, or null if nothing was drawn. */
    @Nullable
    public static Object finish(BufferBuilder builder) {
        //? if >=1.20.5 {
        return builder.build();
        //?} else
        /*return builder.endOrDiscardIfEmpty();*/
    }

    public static void upload(VertexBuffer buffer, Object mesh) {
        //? if >=1.20.5 {
        buffer.upload((com.mojang.blaze3d.vertex.MeshData) mesh);
        //?} else
        /*buffer.upload((BufferBuilder.RenderedBuffer) mesh);*/
    }

    public static void close(@Nullable AutoCloseable memory) {
        if (memory == null) return;
        try {
            memory.close();
        } catch (Exception ignored) {
            // Closing GPU staging memory; nothing useful to do if it refuses.
        }
    }

    public static void vertex(BufferBuilder builder, float x, float y, float z, int color, float u, float v,
                              int overlay, int light, int nx, int ny, int nz) {
        //? if >=1.20.5 {
        builder.addVertex(x, y, z, color, u, v, overlay, light, nx, ny, nz);
        //?} else
        /*builder.vertex(x, y, z).color(color).uv(u, v).overlayCoords(overlay).uv2(light).normal(nx, ny, nz).endVertex();*/
    }

    public static void bulk(BufferBuilder builder, PoseStack.Pose pose, BakedQuad quad, float[] brightness,
                            float r, float g, float b, int[] lights, int overlay) {
        //? if >=1.20.5 {
        builder.putBulkData(pose, quad, brightness, r, g, b, 1.0F, lights, overlay, false);
        //?} else
        /*builder.putBulkData(pose, quad, brightness, r, g, b, lights, overlay, false);*/
    }

    /** What 1.21's {@code ShaderInstance.setDefaultUniforms} does, for a plain terrain draw. */
    public static void defaultUniforms(ShaderInstance shader, Matrix4f modelView, Matrix4f projection, Window window) {
        //? if >=1.20.5 {
        shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, window);
        //?} else {
        /*if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.set(modelView);
        if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(projection);
        if (shader.INVERSE_VIEW_ROTATION_MATRIX != null) shader.INVERSE_VIEW_ROTATION_MATRIX.set(RenderSystem.getInverseViewRotationMatrix());
        if (shader.COLOR_MODULATOR != null) shader.COLOR_MODULATOR.set(RenderSystem.getShaderColor());
        //? if >=1.20 {
        if (shader.GLINT_ALPHA != null) shader.GLINT_ALPHA.set(RenderSystem.getShaderGlintAlpha());
        //?}
        if (shader.FOG_START != null) shader.FOG_START.set(RenderSystem.getShaderFogStart());
        if (shader.FOG_END != null) shader.FOG_END.set(RenderSystem.getShaderFogEnd());
        if (shader.FOG_COLOR != null) shader.FOG_COLOR.set(RenderSystem.getShaderFogColor());
        if (shader.FOG_SHAPE != null) shader.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
        if (shader.TEXTURE_MATRIX != null) shader.TEXTURE_MATRIX.set(RenderSystem.getTextureMatrix());
        if (shader.GAME_TIME != null) shader.GAME_TIME.set(RenderSystem.getShaderGameTime());
        if (shader.SCREEN_SIZE != null) shader.SCREEN_SIZE.set((float) window.getWidth(), (float) window.getHeight());
        RenderSystem.setupShaderLights(shader);
        *///?}
    }

    /** Block entity load gained a registry provider in 1.20.5. */
    public static void loadBlockEntity(BlockEntity entity, CompoundTag tag, Level level) {
        //? if >=1.20.5 {
        entity.loadWithComponents(tag, level.registryAccess());
        //?} else
        /*entity.load(tag);*/
    }
}
