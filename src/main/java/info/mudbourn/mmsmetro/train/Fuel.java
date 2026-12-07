package info.mudbourn.mmsmetro.train;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// Fuel values for furnace cars.
public final class Fuel {

    // Burn ticks of one coal, 20 minutes.
    private static final int COAL_TICKS = 20 * 60 * 20;

    // Burn ticks of one coal block, 160 minutes.
    private static final int COAL_BLOCK_TICKS = 8 * COAL_TICKS;

    // The most fuel a furnace car holds in ticks, 1280 minutes or 64 coal.
    public static final int CAP = 64 * COAL_TICKS;

    private Fuel() {
    }

    // Burn ticks a furnace car gets from one item, 0 when the item is not a furnace fuel.
    public static int burnTicks(ItemStack stack) {
        if (stack.is(Items.COAL)) {
            return COAL_TICKS;
        }
        if (stack.is(Items.COAL_BLOCK)) {
            return COAL_BLOCK_TICKS;
        }
        return 0;
    }
}
