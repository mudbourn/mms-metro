package info.mudbourn.mmsmetro.item;

import info.mudbourn.mmsmetro.MmsMetro;
import info.mudbourn.mmsmetro.train.Consist;
import info.mudbourn.mmsmetro.train.ConsistManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.BaseRailBlock;

// Right-clicking a rail with the wrench places a parked train there, two blast furnaces, a chain per link and a minecart per car paid from the inventory outside creative.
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
        int cars = MmsMetro.config().trainCars();
        boolean free = player == null || player.getAbilities().instabuild;

        int minecarts = cars;
        int chains = cars - 1;
        int furnaces = 2;
        if (!free) {
            Inventory inventory = player.getInventory();
            Component missing = missingParts(
                shortfall(inventory, Items.BLAST_FURNACE, furnaces),
                shortfall(inventory, Items.IRON_CHAIN, chains),
                shortfall(inventory, Items.MINECART, minecarts));
            if (missing != null) {
                player.sendOverlayMessage(Component.translatable("message.mms_metro.wrench_needs", missing));
                return InteractionResult.FAIL;
            }
        }

        Consist train = ConsistManager.spawn(world, pos, facing, cars, MmsMetro.config(), false);
        if (train == null) {
            if (player != null) {
                player.sendOverlayMessage(Component.translatable("message.mms_metro.wrench_no_path"));
            }
            return InteractionResult.FAIL;
        }

        if (player != null) {
            train.setOwner(player.getUUID());
        }
        if (!free) {
            train.setPaid(true);
            Inventory inventory = player.getInventory();
            take(inventory, Items.MINECART, minecarts);
            take(inventory, Items.BLAST_FURNACE, furnaces);
            take(inventory, Items.IRON_CHAIN, chains);
            context.getItemInHand().hurtAndBreak(1, player, context.getHand());
        }
        return InteractionResult.SUCCESS;
    }

    // How many of an item the inventory lacks for an amount, as "count name", or null when it has enough.
    private static Component shortfall(Inventory inventory, Item item, int needed) {
        int lacking = needed - count(inventory, item);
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

    // Items of one kind across the whole inventory.
    private static int count(Inventory inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    // Removes an amount of one item kind from the inventory.
    private static void take(Inventory inventory, Item item, int amount) {
        int left = amount;
        for (int slot = 0; slot < inventory.getContainerSize() && left > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(item)) {
                int used = Math.min(left, stack.getCount());
                stack.shrink(used);
                left -= used;
            }
        }
    }
}
