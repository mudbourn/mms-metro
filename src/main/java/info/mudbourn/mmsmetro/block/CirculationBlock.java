package info.mudbourn.mmsmetro.block;

import info.mudbourn.mmsmetro.block.entity.CirculationBlockEntity;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import info.mudbourn.mmsmetro.train.Dispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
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
import org.jetbrains.annotations.Nullable;

// Placed beside a rail, this builds trains from the parts it holds and releases them one at a time onto the line the way it faces.
public class CirculationBlock extends FacingMarkerBlock {

    public static final EnumProperty<CirculationStatus> STATUS = EnumProperty.create("status", CirculationStatus.class);

    public CirculationBlock(Properties settings) {
        super(settings);
        registerDefaultState(defaultBlockState().setValue(STATUS, CirculationStatus.IDLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(STATUS);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CirculationBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world, BlockState state, BlockEntityType<T> type) {
        return world instanceof ServerLevel server
            ? createTickerHelper(type, ModBlockEntities.CIRCULATION, (level, pos, at, depot) -> Dispatcher.tick(server, depot))
            : null;
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(world, pos, state, placer, stack);
        if (placer instanceof ServerPlayer player && world.getBlockEntity(pos) instanceof CirculationBlockEntity depot) {
            depot.claim(player.getUUID());
        }
    }

    // Opens the parts chest, or the settings when the player sneaks, for the owner or an operator.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos,
                                 Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer server) || !(world.getBlockEntity(pos) instanceof CirculationBlockEntity depot)) {
            return InteractionResult.SUCCESS;
        }
        if (!depot.mayUse(player)) {
            player.sendOverlayMessage(Component.translatable("message.mms_metro.depot_locked"));
        } else if (player.isSecondaryUseActive()) {
            MetroNetworking.openCirculation(server, depot);
        } else {
            player.openMenu(depot);
        }
        return InteractionResult.SUCCESS;
    }

    // Only the owner or an operator can mine it.
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter world, BlockPos pos) {
        return world.getBlockEntity(pos) instanceof CirculationBlockEntity depot && !depot.mayUse(player)
            ? 0.0F
            : super.getDestroyProgress(state, player, world, pos);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel world, BlockPos pos, boolean movedByPiston) {
        Containers.updateNeighboursAfterDestroy(state, world, pos);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level world, BlockPos pos, Direction side) {
        return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(world.getBlockEntity(pos));
    }
}
