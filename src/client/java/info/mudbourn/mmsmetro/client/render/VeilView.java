package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.block.VeilDimension;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

final class VeilView implements AutoCloseable {

    private static final Vector4fc CLEAR = new Vector4f();

    private static final DepthStencilState NEAREST = new DepthStencilState(
        CompareOp.GREATER_THAN_OR_EQUAL,
        true
    );

    private static final BindGroupLayout INFO_LAYOUT = layout(
        "VeilInfo",
        UniformType.UNIFORM_BUFFER
    );

    private static final BindGroupLayout MASK_LAYOUT = sampler("MaskSampler");

    private static final BindGroupLayout WINDOW_LAYOUT = sampler("WindowSampler");

    private static final RenderPipeline GLASS = facePipeline(
        "veil_mask",
        "veil"
    )
        .withCull(false)
        .withDepthStencilState(NEAREST)
        .build();

    private static final RenderPipeline ID = facePipeline(
        "veil_id",
        "veil"
    )
        .withBindGroupLayout(INFO_LAYOUT)
        .withBindGroupLayout(MASK_LAYOUT)
        .withDepthStencilState(NEAREST)
        .build();

    private static final RenderPipeline SKY = facePipeline(
        "veil_sky",
        "veil_sky"
    )
        .withBindGroupLayout(INFO_LAYOUT)
        .withBindGroupLayout(WINDOW_LAYOUT)
        .withDepthStencilState(
            new DepthStencilState(
                CompareOp.ALWAYS_PASS,
                false
            )
        )
        .build();

    private static final RenderPipeline SOLID = terrainPipeline(
        "veil_solid",
        0.5F,
        ColorTargetState.DEFAULT
    )
        .withCull(false)
        .withShaderDefine("FILL_BEHIND")
        .build();

    private static final RenderPipeline TRANSLUCENT = terrainPipeline(
        "veil_translucent",
        0.1F,
        new ColorTargetState(BlendFunction.TRANSLUCENT)
    )
        .build();

    private static final RenderPipeline WINDOW = facePipeline(
        "veil_window",
        "veil"
    )
        .withBindGroupLayout(MASK_LAYOUT)
        .withBindGroupLayout(sampler("ViewSampler"))
        .withDepthStencilState(
            new DepthStencilState(
                CompareOp.GREATER_THAN_OR_EQUAL,
                false
            )
        )
        .build();

    private final RenderTarget mask;

    private final RenderTarget window;

    private final RenderTarget view;

    VeilView(int width, int height) {
        this.mask = target(
            "Veil glass mask",
            width,
            height
        );

        this.window = target(
            "Veil windows",
            width,
            height
        );

        this.view = target(
            "Veil view",
            width,
            height
        );
    }

    void fit(int width, int height) {
        if (this.mask.width == width && this.mask.height == height) {
            return;
        }

        this.mask.resize(
            width,
            height
        );

        this.window.resize(
            width,
            height
        );

        this.view.resize(
            width,
            height
        );
    }

    void prepare(
        CameraRenderState camera,
        GpuBufferSlice faceTransform,
        VeilMesh glass,
        Map<VeilDimension, VeilMesh> veils
    ) {
        RenderSystem.getCompiledPipeline(WINDOW);

        List<Scene> scenes = new ArrayList<>();

        veils.forEach(
            (dimension, faces) -> {
                VeilSnapshot snapshot = VeilSnapshots.get(dimension);

                if (snapshot != null) {
                    scenes.add(
                        scene(
                            camera,
                            snapshot,
                            faces,
                            dimension.ordinal() + 1
                        )
                    );
                }
            }
        );

        this.drawGlass(
            faceTransform,
            glass
        );

        this.drawIds(
            faceTransform,
            scenes
        );

        this.drawScenes(
            faceTransform,
            scenes
        );
    }

    void draw(RenderPass pass, GpuBufferSlice faceTransform, Map<VeilDimension, VeilMesh> veils) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(WINDOW));

        pass.setUniform(
            "DynamicTransforms",
            faceTransform
        );

        bind(
            pass,
            "MaskSampler",
            this.mask.getDepthTextureView()
        );

        bind(
            pass,
            "ViewSampler",
            this.view.getColorTextureView()
        );

        veils.forEach(
            (dimension, faces) -> {
                if (VeilSnapshots.get(dimension) != null) {
                    faces.draw(pass);
                }
            }
        );
    }

    @Override
    public void close() {
        this.mask.destroyBuffers();

        this.window.destroyBuffers();

        this.view.destroyBuffers();
    }

    private void drawGlass(GpuBufferSlice faceTransform, VeilMesh glass) {
        try (
            RenderPass pass = pass(
                "Veil glass mask",
                this.mask
            )
        ) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(GLASS));

            pass.setUniform(
                "DynamicTransforms",
                faceTransform
            );

            glass.draw(pass);
        }
    }

    private void drawIds(GpuBufferSlice faceTransform, List<Scene> scenes) {
        try (
            RenderPass pass = pass(
                "Veil windows",
                this.window
            )
        ) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(ID));

            pass.setUniform(
                "DynamicTransforms",
                faceTransform
            );

            bind(
                pass,
                "MaskSampler",
                this.mask.getDepthTextureView()
            );

            for (Scene scene : scenes) {
                pass.setUniform(
                    "VeilInfo",
                    scene.info
                );

                scene.faces.draw(pass);
            }
        }
    }

    private void drawScenes(GpuBufferSlice faceTransform, List<Scene> scenes) {
        int indexCount = scenes.stream()
            .flatMap(scene -> scene.terrain.stream())
            .mapToInt(SnapshotMesh::indexCount)
            .max()
            .orElse(0);

        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);

        GpuBuffer indexBuffer = indexCount == 0 ? null : indices.getBuffer(indexCount);

        try (
            RenderPass pass = pass(
                "Veil view",
                this.view
            )
        ) {
            for (Scene scene : scenes) {
                this.drawSky(
                    pass,
                    faceTransform,
                    scene
                );

                if (scene.terrain.isEmpty()) {
                    continue;
                }

                pass.setIndexBuffer(
                    indexBuffer,
                    indices.type()
                );

                this.drawTerrain(
                    pass,
                    scene,
                    false
                );

                this.drawTerrain(
                    pass,
                    scene,
                    true
                );
            }
        }
    }

    private void drawSky(RenderPass pass, GpuBufferSlice faceTransform, Scene scene) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(SKY));

        pass.setUniform(
            "DynamicTransforms",
            faceTransform
        );

        pass.setUniform(
            "VeilInfo",
            scene.info
        );

        bind(
            pass,
            "WindowSampler",
            this.window.getColorTextureView()
        );

        scene.faces.draw(pass);
    }

    private void drawTerrain(RenderPass pass, Scene scene, boolean isTranslucent) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(isTranslucent ? TRANSLUCENT : SOLID));

        pass.setUniform(
            "DynamicTransforms",
            scene.transform
        );

        pass.setUniform(
            "VeilInfo",
            scene.info
        );

        bind(
            pass,
            "WindowSampler",
            this.window.getColorTextureView()
        );

        bind(
            pass,
            "WindowDepthSampler",
            this.window.getDepthTextureView()
        );

        pass.setUniform(
            "Sampler0",
            Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView(),
            RenderSystem.getSamplerCache().getClampToEdge(
                FilterMode.LINEAR,
                true
            )
        );

        List<SnapshotMesh> order = isTranslucent ? scene.terrain.reversed() : scene.terrain;

        for (SnapshotMesh mesh : order) {
            mesh.draw(
                pass,
                isTranslucent
            );
        }
    }

    private static Scene scene(CameraRenderState camera, VeilSnapshot snapshot, VeilMesh faces, int id) {
        Vec3 eye = snapshot.seen(camera.pos);

        Vec3 base = snapshot.drawnOrigin().subtract(eye);

        Matrix4f modelView = new Matrix4f(camera.viewRotationMatrix).translate(
            (float) base.x,
            (float) base.y,
            (float) base.z
        );

        boolean isSeen = camera.cullFrustum.isVisible(faces.bounds());

        return new Scene(
            faces,
            isSeen ? snapshot.visible(
                camera.cullFrustum,
                camera.pos.subtract(eye)
            ) : List.of(),
            RenderSystem.getDynamicUniforms().writeTransform(modelView),
            snapshot.writeAir(id)
        );
    }

    private static RenderPass pass(String name, RenderTarget target) {
        RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
            () -> name,
            target.getColorTextureView(),
            Optional.of(CLEAR),
            target.getDepthTextureView(),
            OptionalDouble.of(0.0)
        );

        RenderSystem.bindDefaultUniforms(pass);

        return pass;
    }

    private static void bind(RenderPass pass, String name, GpuTextureView texture) {
        pass.setUniform(
            name,
            texture,
            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)
        );
    }

    private static RenderTarget target(String name, int width, int height) {
        return new TextureTarget(
            name,
            width,
            height,
            GpuFormat.RGBA8_UNORM,
            GpuFormat.D32_FLOAT
        );
    }

    private static BindGroupLayout sampler(String name) {
        return layout(
            name,
            UniformType.COMBINED_IMAGE_SAMPLER
        );
    }

    private static BindGroupLayout layout(String name, UniformType type) {
        return BindGroupLayout.builder()
            .withUniform(
                name,
                type
            )
            .build();
    }

    private static RenderPipeline.Builder facePipeline(String name, String vertexShader) {
        return pipeline(name)
            .withVertexShader(id("core/" + vertexShader))
            .withFragmentShader(id("core/" + name))
            .withVertexBinding(
                0,
                DefaultVertexFormat.POSITION
            )
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(ColorTargetState.DEFAULT);
    }

    private static RenderPipeline.Builder terrainPipeline(String name, float cutout, ColorTargetState color) {
        return pipeline(name)
            .withVertexShader(id("core/veil_terrain"))
            .withFragmentShader(id("core/veil_terrain"))
            .withShaderDefine(
                "ALPHA_CUTOUT",
                cutout
            )
            .withBindGroupLayout(INFO_LAYOUT)
            .withBindGroupLayout(WINDOW_LAYOUT)
            .withBindGroupLayout(sampler("WindowDepthSampler"))
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexBinding(
                0,
                DefaultVertexFormat.BLOCK
            )
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withColorTargetState(color)
            .withDepthStencilState(NEAREST);
    }

    private static RenderPipeline.Builder pipeline(String name) {
        return RenderPipeline.builder()
            .withLocation(id("pipeline/" + name))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(
            MmsMetro.MOD_ID,
            path
        );
    }

    private record Scene(
        VeilMesh faces,
        List<SnapshotMesh> terrain,
        GpuBufferSlice transform,
        GpuBuffer info
    ) {
    }
}
