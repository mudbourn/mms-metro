package info.mudbourn.mmsmetro.block;

import info.mudbourn.mmsmetro.block.entity.StationBlockEntity;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

// A placed station marker that trains register against and dwell at.
public class StationBlock extends BaseEntityBlock {

    public StationBlock(Properties settings) {
        super(settings);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StationBlockEntity(pos, state);
    }

    // Right-clicking opens the station editor for operators, where every field is edited at once.
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos,
                                 Player player, BlockHitResult hit) {
        // Only operators edit the metro markers; everyone else interacts with it as a plain block.
        if (!MetroNetworking.canOperate(player)) {
            return InteractionResult.PASS;
        }
        if (world.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer
            && world.getBlockEntity(pos) instanceof StationBlockEntity station) {
            MetroNetworking.openStation(serverPlayer, pos, station);
        }
        return InteractionResult.SUCCESS;
    }
}
