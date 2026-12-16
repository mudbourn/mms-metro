package info.mudbourn.mmsmetro.block;

import info.mudbourn.mmsmetro.block.entity.StationMapBlockEntity;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsmetro.network.PictureNetworking;
import info.mudbourn.mmsmetro.picture.PictureSize;
import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class StationMapBlock extends FacingMarkerBlock {

    public static final EnumProperty<PictureSize> SIZE = EnumProperty.create("size", PictureSize.class);

    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(
        Block.box(
            0.0,
            0.0,
            15.0,
            16.0,
            16.0,
            16.0
        )
    );

    public StationMapBlock(Properties settings) {
        super(settings);

        registerDefaultState(defaultBlockState().setValue(SIZE, PictureSize.SQUARE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);

        builder.add(SIZE);
    }

    @Override
    protected InteractionResult useWithoutItem(
        BlockState state,
        Level world,
        BlockPos pos,
        Player player,
        BlockHitResult hit
    ) {
        if (!MetroNetworking.canOperate(player)) {
            return InteractionResult.PASS;
        }

        if (player instanceof ServerPlayer serverPlayer
            && world.getBlockEntity(pos) instanceof StationMapBlockEntity sign) {
            PictureNetworking.open(serverPlayer, sign);
        }

        return InteractionResult.SUCCESS;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction clicked = context.getClickedFace();
        Direction outward = clicked.getAxis().isHorizontal() ? clicked : context.getHorizontalDirection().getOpposite();

        return defaultBlockState().setValue(FACING, outward);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StationMapBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
        return world instanceof ServerLevel server
            ? createTickerHelper(type, ModBlockEntities.STATION_MAP, (level, pos, at, map) -> map.tick(server))
            : null;
    }
}
