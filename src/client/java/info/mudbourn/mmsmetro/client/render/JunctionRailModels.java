package info.mudbourn.mmsmetro.client.render;

import com.mojang.math.Quadrant;
import info.mudbourn.mmsmetro.block.entity.JunctionBlockEntity;
import info.mudbourn.mmsmetro.block.entity.JunctionType;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.SimpleUnbakedExtraModel;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperUnbakedRootBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import java.util.function.Predicate;

// Draws a flat vanilla rail that sits directly on a junction block as the 3D rail of the junction's type; slopes and track-following junctions keep the rail's own model.
public final class JunctionRailModels {

    // The four texture variants of the 3D rail pack's iron crossing model.
    private static final List<Identifier> JUNCTION_RAIL_MODELS = IntStream.rangeClosed(1, 4)
        .mapToObj(i -> Identifier.fromNamespaceAndPath("rays_3d_rails", "block/iron/rail_crossing_" + i))
        .toList();

    // Handles to the baked crossing variants, in the same order.
    private static final List<ExtraModelKey<BlockStateModel>> JUNCTION_RAIL_KEYS = JUNCTION_RAIL_MODELS.stream()
        .map(id -> ExtraModelKey.<BlockStateModel>create(id::toString))
        .toList();

    // Rotations about the vertical axis, indexed by clockwise quarter turns.
    private static final List<BlockModelRotation> ROTATIONS = Arrays.stream(Quadrant.values())
        .map(quadrant -> BlockModelRotation.get(quadrant.rotationY))
        .toList();

    // Handles to each type's baked rail, one per clockwise quarter turn from pointing north.
    private static final Map<JunctionType, List<ExtraModelKey<BlockStateModel>>> TYPE_KEYS = typeKeys();

    private JunctionRailModels() {
    }

    // Creates a handle per junction type and quarter turn.
    private static Map<JunctionType, List<ExtraModelKey<BlockStateModel>>> typeKeys() {
        Map<JunctionType, List<ExtraModelKey<BlockStateModel>>> keys = new EnumMap<>(JunctionType.class);
        for (JunctionType type : JunctionType.values()) {
            keys.put(type, IntStream.range(0, 4)
                .mapToObj(quarter -> ExtraModelKey.<BlockStateModel>create(() -> "junction " + type + " " + quarter))
                .toList());
        }
        return keys;
    }

    // The 3D rail pack's iron model that draws a type.
    private static Identifier source(JunctionType type) {
        String name = switch (type) {
            case SPLIT_LEFT -> "rail_switch_left_on";
            case SPLIT_RIGHT -> "rail_switch_right_on";
            case MERGE_LEFT -> "rail_switch_right_off";
            case MERGE_RIGHT -> "rail_switch_left_off";
            case CROSSING, CUSTOM -> "rail_crossing_1";
            case FOLLOW -> "rail_1";
        };
        return Identifier.fromNamespaceAndPath("rays_3d_rails", "block/iron/" + name);
    }

    // Quarter turns that bring a type's source model to pointing north; the merges reuse the switches back to front.
    private static int sourceQuarters(JunctionType type) {
        return type == JunctionType.MERGE_LEFT || type == JunctionType.MERGE_RIGHT ? 2 : 0;
    }

    // Clockwise quarter turns that take one horizontal direction to another.
    public static int quartersBetween(Direction from, Direction to) {
        return Math.floorMod(to.get2DDataValue() - from.get2DDataValue(), 4);
    }

    // A type's rail turned clockwise from pointing north, or null before the models load.
    public static BlockStateModel model(JunctionType type, int quarters) {
        return Minecraft.getInstance().getModelManager().getModel(TYPE_KEYS.get(type).get(quarters));
    }

    // The rail drawn over a junction with the given look, or null when the rail keeps its own model.
    private static BlockStateModel railOver(JunctionBlockEntity.Look look, BlockPos pos) {
        return switch (look.type()) {
            case FOLLOW -> null;
            case CROSSING, CUSTOM -> Minecraft.getInstance().getModelManager().getModel(
                JUNCTION_RAIL_KEYS.get(Math.floorMod((int) Mth.getSeed(pos), JUNCTION_RAIL_KEYS.size())));
            default -> model(look.type(), quartersBetween(Direction.NORTH, look.direction()));
        };
    }

    // Registers the junction-rail model for baking and wraps every rail model so it can swap over a junction.
    public static void register() {
        ModelLoadingPlugin.register(ctx -> {
            for (int i = 0; i < JUNCTION_RAIL_KEYS.size(); i++) {
                ctx.addModel(JUNCTION_RAIL_KEYS.get(i), SimpleUnbakedExtraModel.blockStateModel(JUNCTION_RAIL_MODELS.get(i)));
            }
            TYPE_KEYS.forEach((type, keys) -> {
                for (int i = 0; i < keys.size(); i++) {
                    ctx.addModel(keys.get(i), SimpleUnbakedExtraModel.blockStateModel(
                        source(type),
                        ROTATIONS.get((i + sourceQuarters(type)) % 4)));
                }
            });
            ctx.modifyBlockModelOnLoad().register((model, context) -> {
                if (context.state().getBlock() instanceof BaseRailBlock) {
                    return new UnbakedJunctionRail(model);
                }
                return model;
            });
        });
    }

    // The unbaked wrapper: bakes the vanilla rail model as usual, then wraps the result.
    private static final class UnbakedJunctionRail extends WrapperUnbakedRootBlockStateModel {

        private UnbakedJunctionRail(BlockStateModel.UnbakedRoot wrapped) {
            super(wrapped);
        }

        @Override
        public BlockStateModel bake(BlockState state, ModelBaker baker) {
            return new BakedJunctionRail(super.bake(state, baker));
        }
    }

    // The baked wrapper: emits the junction model for a flat rail on a junction block, else the rail's own quads.
    private static final class BakedJunctionRail extends WrapperBlockStateModel {

        private BakedJunctionRail(BlockStateModel wrapped) {
            super(wrapped);
        }

        @Override
        public void emitQuads(QuadEmitter emitter, BlockAndTintGetter blockView, BlockPos pos, BlockState state,
                              RandomSource random, Predicate<Direction> cullTest) {
            if (state.getBlock() instanceof BaseRailBlock rail
                && !state.getValue(rail.getShapeProperty()).isSlope()
                && blockView.getBlockEntityRenderData(pos.below()) instanceof JunctionBlockEntity.Look look) {
                BlockStateModel junction = railOver(look, pos);
                if (junction != null) {
                    junction.emitQuads(emitter, blockView, pos, state, random, cullTest);
                    return;
                }
            }
            this.wrapped.emitQuads(emitter, blockView, pos, state, random, cullTest);
        }
    }
}
