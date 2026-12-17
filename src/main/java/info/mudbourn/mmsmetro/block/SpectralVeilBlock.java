package info.mudbourn.mmsmetro.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

public class SpectralVeilBlock extends Block {

    public static final EnumProperty<VeilDimension> DIMENSION = EnumProperty.create("dimension", VeilDimension.class);

    private static final int SPREAD_LIMIT = 16384;

    private static final Vec3i REACH = new Vec3i(1, 1, 1);

    public SpectralVeilBlock(Properties settings) {
        super(settings);

        registerDefaultState(defaultBlockState().setValue(DIMENSION, VeilDimension.OVERWORLD));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(DIMENSION);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        for (BlockPos near : around(context.getClickedPos())) {
            BlockState state = context.getLevel().getBlockState(near);

            if (state.is(this)) {
                return state;
            }
        }

        return defaultBlockState();
    }

    @Override
    protected InteractionResult useItemOn(
        ItemStack stack,
        BlockState state,
        Level world,
        BlockPos pos,
        Player player,
        InteractionHand hand,
        BlockHitResult hit
    ) {
        VeilDimension lit = VeilDimension.litBy(stack);

        if (lit == null || !player.mayBuild()) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }

        if (!(world instanceof ServerLevel server)) {
            return InteractionResult.SUCCESS;
        }

        VeilDimension shown = state.getValue(DIMENSION) == lit ? VeilDimension.OVERWORLD : lit;

        this.spread(
            server,
            pos,
            shown
        );

        if (stack.isDamageableItem()) {
            stack.hurtAndBreak(
                1,
                player,
                hand
            );
        } else {
            stack.consume(
                1,
                player
            );
        }

        server.playSound(
            null,
            pos,
            SoundEvents.END_PORTAL_FRAME_FILL,
            SoundSource.BLOCKS,
            1.0F,
            1.0F
        );

        player.sendOverlayMessage(
            Component.translatable(
                "message.mms_metro.veil_shows",
                shown.label()
            )
        );

        return InteractionResult.SUCCESS;
    }

    private void spread(ServerLevel world, BlockPos start, VeilDimension shown) {
        BlockPos.breadthFirstTraversal(
            start,
            Integer.MAX_VALUE,
            SPREAD_LIMIT,
            (pos, queue) -> around(pos).forEach(near -> queue.accept(near.immutable())),
            pos -> this.show(
                world,
                pos,
                shown
            )
        );
    }

    private BlockPos.TraversalNodeStatus show(ServerLevel world, BlockPos pos, VeilDimension shown) {
        if (!world.isLoaded(pos)) {
            return BlockPos.TraversalNodeStatus.SKIP;
        }

        BlockState state = world.getBlockState(pos);

        if (!state.is(this)) {
            return BlockPos.TraversalNodeStatus.SKIP;
        }

        world.setBlock(
            pos,
            state.setValue(DIMENSION, shown),
            Block.UPDATE_CLIENTS
        );

        return BlockPos.TraversalNodeStatus.ACCEPT;
    }

    private static Iterable<BlockPos> around(BlockPos pos) {
        return BlockPos.betweenClosed(
            pos.subtract(REACH),
            pos.offset(REACH)
        );
    }
}
