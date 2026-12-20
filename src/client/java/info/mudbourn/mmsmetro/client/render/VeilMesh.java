package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class VeilMesh implements AutoCloseable {

    private static final int INITIAL_BYTES = 65536;

    private static final int[][] CORNERS = {
        {0, 0},
        {1, 0},
        {1, 1},
        {0, 0},
        {1, 1},
        {0, 1}
    };

    private final GpuBuffer vertices;

    private final int vertexCount;

    private final AABB bounds;

    private VeilMesh(GpuBuffer vertices, int vertexCount, AABB bounds) {
        this.vertices = vertices;

        this.vertexCount = vertexCount;

        this.bounds = bounds;
    }

    static VeilMesh build(String name, BlockPos origin, Consumer<Faces> fill) {
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(INITIAL_BYTES)) {
            BufferBuilder builder = new BufferBuilder(
                bytes,
                PrimitiveTopology.TRIANGLES,
                DefaultVertexFormat.POSITION
            );

            Faces faces = new Faces(
                builder,
                origin
            );

            fill.accept(faces);

            try (MeshData mesh = builder.build()) {
                if (mesh == null) {
                    return null;
                }

                GpuBuffer vertices = RenderSystem.getDevice().createBuffer(
                    () -> name,
                    GpuBuffer.USAGE_VERTEX,
                    mesh.vertexBuffer()
                );

                return new VeilMesh(
                    vertices,
                    mesh.drawState().vertexCount(),
                    faces.bounds
                );
            }
        }
    }

    AABB bounds() {
        return this.bounds;
    }

    void draw(RenderPass pass) {
        pass.setVertexBuffer(
            0,
            this.vertices.slice()
        );

        pass.draw(
            this.vertexCount,
            1,
            0,
            0
        );
    }

    @Override
    public void close() {
        this.vertices.close();
    }

    static final class Faces {

        private final BufferBuilder builder;

        private final BlockPos origin;

        private AABB bounds;

        private Faces(BufferBuilder builder, BlockPos origin) {
            this.builder = builder;

            this.origin = origin;
        }

        void add(BlockPos pos, AABB box, Direction side) {
            AABB placed = box.move(pos);

            this.bounds = this.bounds == null ? placed : this.bounds.minmax(placed);

            AABB local = box.move(pos.subtract(this.origin));

            boolean flipped = isFlipped(
                local,
                side
            );

            for (int i = 0; i < CORNERS.length; i++) {
                int[] corner = CORNERS[flipped ? CORNERS.length - 1 - i : i];

                Vec3 point = corner(
                    local,
                    side,
                    corner[0] == 1,
                    corner[1] == 1
                );

                this.builder.addVertex(
                    (float) point.x,
                    (float) point.y,
                    (float) point.z
                );
            }
        }

        private static boolean isFlipped(AABB box, Direction side) {
            Vec3[] points = new Vec3[3];

            for (int i = 0; i < points.length; i++) {
                points[i] = corner(
                    box,
                    side,
                    CORNERS[i][0] == 1,
                    CORNERS[i][1] == 1
                );
            }

            Vec3 normal = points[1].subtract(points[0]).cross(points[2].subtract(points[0]));

            return normal.dot(Vec3.atLowerCornerOf(side.getUnitVec3i())) < 0.0;
        }

        private static Vec3 corner(AABB box, Direction side, boolean first, boolean second) {
            boolean outward = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;

            boolean east = side.getAxis() == Direction.Axis.X ? outward : first;

            boolean up = switch (side.getAxis()) {
                case X -> first;
                case Y -> outward;
                case Z -> second;
            };

            boolean south = side.getAxis() == Direction.Axis.Z ? outward : second;

            return new Vec3(
                east ? box.maxX : box.minX,
                up ? box.maxY : box.minY,
                south ? box.maxZ : box.minZ
            );
        }
    }
}
