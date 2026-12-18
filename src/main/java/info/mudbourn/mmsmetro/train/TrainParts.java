package info.mudbourn.mmsmetro.train;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// The largest train the parts in a container can build, and the parts it costs.
public record TrainParts(int cars, boolean tailFurnace) {

    // Cars in the smallest train: one furnace car and one passenger car.
    public static final int MIN_CARS = 2;

    // The train a container's parts allow up to a size, or null when they do not make the smallest one.
    public static TrainParts fit(Container container, int maxCars) {
        int furnaces = container.countItem(Items.BLAST_FURNACE);
        int cars = Math.min(maxCars, Math.min(container.countItem(Items.MINECART), container.countItem(Items.IRON_CHAIN) + 1));
        return furnaces < 1 || cars < MIN_CARS ? null : new TrainParts(cars, cars > MIN_CARS && furnaces >= 2);
    }

    // True for the items a train is built from.
    public static boolean isPart(ItemStack stack) {
        return stack.is(Items.MINECART) || stack.is(Items.IRON_CHAIN) || stack.is(Items.BLAST_FURNACE);
    }

    // True when more parts would not make a better train of at most a number of cars.
    public boolean isFull(int maxCars) {
        return this.cars == maxCars && (this.tailFurnace || maxCars == MIN_CARS);
    }

    public int furnaces() {
        return this.tailFurnace ? 2 : 1;
    }

    // Removes the parts of this train from a container.
    public void takeFrom(Container container) {
        take(container, Items.MINECART, this.cars);
        take(container, Items.BLAST_FURNACE, furnaces());
        take(container, Items.IRON_CHAIN, this.cars - 1);
    }

    static List<ItemStack> refund(int cars, int furnaces) {
        List<ItemStack> stacks = new ArrayList<>();

        addStacks(
            stacks,
            Items.MINECART,
            cars
        );

        addStacks(
            stacks,
            Items.IRON_CHAIN,
            cars - 1
        );

        addStacks(
            stacks,
            Items.BLAST_FURNACE,
            furnaces
        );

        return stacks;
    }

    private static void addStacks(List<ItemStack> stacks, Item item, int amount) {
        int size = item.getDefaultInstance().getMaxStackSize();
        for (int left = amount; left > 0; left -= size) {
            stacks.add(new ItemStack(
                item,
                Math.min(size, left)
            ));
        }
    }

    // Removes an amount of one item kind from a container.
    static void take(Container container, Item item, int amount) {
        int left = amount;
        for (int slot = 0; slot < container.getContainerSize() && left > 0; slot++) {
            if (container.getItem(slot).is(item)) {
                left -= container.removeItem(slot, left).getCount();
            }
        }
    }
}
