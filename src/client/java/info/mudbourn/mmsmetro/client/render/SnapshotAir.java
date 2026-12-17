package info.mudbourn.mmsmetro.client.render;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3fc;

final class SnapshotAir implements AutoCloseable {

    private static final float BLEND = 0.1F;

    private static final float MIN_EDGE = 4.0F;

    private static final float MAX_EDGE = 64.0F;

    private static final int BUFFER_SIZE = new Std140SizeCalculator()
        .putVec4()
        .putVec4()
        .putVec4()
        .putVec4()
        .putVec4()
        .putVec4()
        .get();

    private final MappableRingBuffer buffer = new MappableRingBuffer(
        () -> "Veil air",
        GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
        BUFFER_SIZE
    );

    private final EnvironmentAttributeSystem attributes;

    private final boolean hasSky;

    private final Vector3f sky = new Vector3f();

    private final Vector3f fog = new Vector3f();

    private final Vector3f skyLight = new Vector3f();

    private final Vector3f ambient = new Vector3f();

    private final Vector3f blockLight = new Vector3f();

    private float skyFactor;

    private float fogStart;

    private float fogEnd;

    private boolean settled;

    private Holder<Biome> biome;

    SnapshotAir(ClientLevel level, DimensionType type) {
        this.hasSky = type.skybox() == DimensionType.Skybox.OVERWORLD;

        EnvironmentAttributeSystem.Builder builder = EnvironmentAttributeSystem.builder();

        builder.addConstantLayer(type.attributes());

        this.addBiomeLayer(
            builder,
            EnvironmentAttributes.SKY_COLOR
        );

        this.addBiomeLayer(
            builder,
            EnvironmentAttributes.FOG_COLOR
        );

        this.addBiomeLayer(
            builder,
            EnvironmentAttributes.FOG_START_DISTANCE
        );

        this.addBiomeLayer(
            builder,
            EnvironmentAttributes.FOG_END_DISTANCE
        );

        this.addBiomeLayer(
            builder,
            EnvironmentAttributes.SKY_LIGHT_COLOR
        );

        this.addBiomeLayer(
            builder,
            EnvironmentAttributes.SKY_LIGHT_FACTOR
        );

        this.addBiomeLayer(
            builder,
            EnvironmentAttributes.AMBIENT_LIGHT_COLOR
        );

        this.addBiomeLayer(
            builder,
            EnvironmentAttributes.BLOCK_LIGHT_TINT
        );

        type.timelines().forEach(
            timeline -> builder.addTimelineLayer(
                timeline,
                level.clockManager()
            )
        );

        this.attributes = builder.build();

        this.tick(
            Vec3.ZERO,
            null
        );

        this.settled = false;
    }

    float fogEnd() {
        return this.fogEnd;
    }

    void tick(Vec3 eye, @Nullable Holder<Biome> current) {
        float blend = this.settled ? BLEND : 1.0F;

        if (current != null) {
            this.biome = current;

            this.settled = true;
        }

        this.attributes.invalidateTickCache();

        Vector3fc fogColor = this.value(
            EnvironmentAttributes.FOG_COLOR,
            eye
        );

        this.fog.lerp(
            fogColor,
            blend
        );

        this.sky.lerp(
            this.hasSky ? this.value(
                EnvironmentAttributes.SKY_COLOR,
                eye
            ) : fogColor,
            blend
        );

        this.skyLight.lerp(
            this.value(
                EnvironmentAttributes.SKY_LIGHT_COLOR,
                eye
            ),
            blend
        );

        this.ambient.lerp(
            this.value(
                EnvironmentAttributes.AMBIENT_LIGHT_COLOR,
                eye
            ),
            blend
        );

        this.blockLight.lerp(
            this.value(
                EnvironmentAttributes.BLOCK_LIGHT_TINT,
                eye
            ),
            blend
        );

        this.skyFactor = Mth.lerp(
            blend,
            this.skyFactor,
            this.value(
                EnvironmentAttributes.SKY_LIGHT_FACTOR,
                eye
            )
        );

        this.fogStart = Mth.lerp(
            blend,
            this.fogStart,
            this.value(
                EnvironmentAttributes.FOG_START_DISTANCE,
                eye
            )
        );

        this.fogEnd = Mth.lerp(
            blend,
            this.fogEnd,
            this.value(
                EnvironmentAttributes.FOG_END_DISTANCE,
                eye
            )
        );
    }

    GpuBuffer write(int id, float edge) {
        this.buffer.rotate();

        float brightness = Minecraft.getInstance().options.gamma().get().floatValue();

        float edgeStart = edge - Mth.clamp(
            edge / 10.0F,
            MIN_EDGE,
            MAX_EDGE
        );

        GpuBuffer target = this.buffer.currentBuffer();

        try (GpuBufferSlice.MappedView view = target.map(
            false,
            true
        )) {
            Std140Builder builder = Std140Builder.intoBuffer(view.data());

            put(
                builder,
                this.sky,
                this.skyFactor
            );

            put(
                builder,
                this.fog,
                brightness
            );

            put(
                builder,
                this.skyLight,
                this.fogStart
            );

            put(
                builder,
                this.ambient,
                this.fogEnd
            );

            put(
                builder,
                this.blockLight,
                edgeStart
            );

            builder.putVec4(
                edge,
                id,
                0.0F,
                0.0F
            );
        }

        return target;
    }

    @Override
    public void close() {
        this.buffer.close();
    }

    private static void put(Std140Builder builder, Vector3fc color, float extra) {
        builder.putVec4(
            color.x(),
            color.y(),
            color.z(),
            extra
        );
    }

    private <T> T value(EnvironmentAttribute<T> attribute, Vec3 eye) {
        return this.attributes.getValue(
            attribute,
            eye,
            null
        );
    }

    private <T> void addBiomeLayer(EnvironmentAttributeSystem.Builder builder, EnvironmentAttribute<T> attribute) {
        builder.addPositionalLayer(
            attribute,
            (base, pos, weights) -> this.biome == null
                ? base
                : this.biome.value().getAttributes().applyModifier(
                    attribute,
                    base
                )
        );
    }
}
