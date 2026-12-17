package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

final class SnapshotMesh implements AutoCloseable {

    private final Layer solid;

    private final Layer translucent;

    private final AABB bounds;

    private final Holder<Biome> biome;

    SnapshotMesh(SnapshotMesher.Result result) {
        this.solid = upload(result.solid());

        this.translucent = upload(result.translucent());

        this.bounds = result.bounds();

        this.biome = result.biome();
    }

    AABB bounds() {
        return this.bounds;
    }

    @Nullable
    Holder<Biome> biome() {
        return this.biome;
    }

    boolean isEmpty() {
        return this.solid == null && this.translucent == null;
    }

    int indexCount() {
        return Math.max(
            count(this.solid),
            count(this.translucent)
        );
    }

    void draw(RenderPass pass, boolean isTranslucent) {
        Layer layer = isTranslucent ? this.translucent : this.solid;

        if (layer == null) {
            return;
        }

        pass.setVertexBuffer(
            0,
            layer.vertices.slice()
        );

        pass.drawIndexed(
            layer.indexCount,
            1,
            0,
            0,
            0
        );
    }

    @Override
    public void close() {
        close(this.solid);

        close(this.translucent);
    }

    @Nullable
    private static Layer upload(@Nullable MeshData mesh) {
        if (mesh == null) {
            return null;
        }

        GpuBuffer vertices = RenderSystem.getDevice().createBuffer(
            () -> "Veil snapshot",
            GpuBuffer.USAGE_VERTEX,
            mesh.vertexBuffer()
        );

        return new Layer(
            vertices,
            mesh.drawState().indexCount()
        );
    }

    private static int count(@Nullable Layer layer) {
        return layer == null ? 0 : layer.indexCount;
    }

    private static void close(@Nullable Layer layer) {
        if (layer != null) {
            layer.vertices.close();
        }
    }

    private record Layer(GpuBuffer vertices, int indexCount) {
    }
}
