package info.mudbourn.mmsmetro.item;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.train.ConsistManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.BaseRailBlock;

// Right-clicking a rail with this spawns a train there.
public class MetroSpawnerItem extends Item {

    public MetroSpawnerItem(Properties settings) {
        super(settings);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel world)) {
            return InteractionResult.SUCCESS;
        }

        BlockPos pos = context.getClickedPos();
        if (!BaseRailBlock.isRail(world, pos)) {
            return InteractionResult.PASS;
        }

        Player player = context.getPlayer();
        Direction facing = player != null ? player.getDirection() : Direction.NORTH;
        ConsistManager.spawn(world, pos, facing, MmsMetro.config().carsPerTrain, MmsMetro.config());
        return InteractionResult.SUCCESS;
    }
}
