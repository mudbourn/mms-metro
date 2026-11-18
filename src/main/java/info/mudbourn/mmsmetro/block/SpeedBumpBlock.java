package info.mudbourn.mmsmetro.block;

import info.mudbourn.mmsmetro.block.entity.SpeedBumpBlockEntity;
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

// A trackside trigger that announces the upcoming stop and arms the ease-down braking; it stores an editable direction so it only heralds stops on its own side of the track. Terminus status is owned solely by the station block.
public class SpeedBumpBlock extends BaseEntityBlock {

    public SpeedBumpBlock(Properties settings) {
        super(settings);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SpeedBumpBlockEntity(pos, state);
    }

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
            && world.getBlockEntity(pos) instanceof SpeedBumpBlockEntity bump) {
            MetroNetworking.openBump(serverPlayer, pos, bump.getDirection(), bump.getStationKey());
        }
        return InteractionResult.SUCCESS;
    }
}
