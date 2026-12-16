package info.mudbourn.mmsmetro.item;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.path.RailPath;
import info.mudbourn.mmsmetro.train.Consist;
import info.mudbourn.mmsmetro.train.ConsistManager;
import info.mudbourn.mmsmetro.train.TrainParts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.BaseRailBlock;

// Right-clicking a rail with the wrench places a parked train there, as long as the carried minecarts, chains and blast furnaces allow up to the configured size.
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
        TrainParts parts = new TrainParts(MmsMetro.config().trainCars(), true);
        boolean free = player == null || player.getAbilities().instabuild;

        if (!free) {
            Inventory inventory = player.getInventory();
            Component missing = missingParts(
                shortfall(inventory, Items.BLAST_FURNACE, 1),
                shortfall(inventory, Items.IRON_CHAIN, TrainParts.MIN_CARS - 1),
                shortfall(inventory, Items.MINECART, TrainParts.MIN_CARS));
            if (missing != null) {
                player.sendOverlayMessage(Component.translatable("message.mms_metro.wrench_needs", missing));
                return InteractionResult.FAIL;
            }
            parts = TrainParts.fit(inventory, parts.cars());
        }

        RailPath path = ConsistManager.pathFrom(world, pos, facing);
        if (path == null) {
            if (player != null) {
                player.sendOverlayMessage(Component.translatable("message.mms_metro.wrench_no_path"));
            }
            return InteractionResult.FAIL;
        }
        if (!ConsistManager.hasRoom(world, path, parts.cars(), MmsMetro.config())) {
            if (player != null) {
                player.sendOverlayMessage(Component.translatable("message.mms_metro.wrench_no_room", parts.cars()));
            }
            return InteractionResult.FAIL;
        }

        Consist train = ConsistManager.spawn(world, path, parts.cars(), MmsMetro.config(), false, parts.tailFurnace());
        if (player != null) {
            train.setOwner(player.getUUID());
        }
        if (!free) {
            train.setPaid(parts.furnaces());
            parts.takeFrom(player.getInventory());
            context.getItemInHand().hurtAndBreak(1, player, context.getHand());
        }
        return InteractionResult.SUCCESS;
    }

    // How many of an item the inventory lacks for an amount, as "count name", or null when it has enough.
    private static Component shortfall(Inventory inventory, Item item, int needed) {
        int lacking = needed - inventory.countItem(item);
        return lacking > 0 ? Component.literal(lacking + " ").append(item.getDefaultInstance().getHoverName()) : null;
    }

    // The shortfalls joined by commas, or null when nothing is missing.
    private static Component missingParts(Component... parts) {
        MutableComponent joined = null;
        for (Component part : parts) {
            if (part != null) {
                joined = joined == null ? Component.empty().append(part) : joined.append(", ").append(part);
            }
        }
        return joined;
    }
}
