package info.mudbourn.mmsmetro.block;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public enum VeilDimension implements StringRepresentable {

    OVERWORLD(
        "overworld",
        "minecraft:overworld",
        null
    ),

    NETHER(
        "nether",
        "minecraft:the_nether",
        "minecraft:flint_and_steel"
    ),

    END(
        "end",
        "minecraft:the_end",
        "minecraft:ender_pearl"
    ),

    AERIAL_HELL(
        "aerial_hell",
        "aerialhell:aerial_hell",
        "aerialhell:stellar_lighter"
    ),

    DUNGEON(
        "dungeon",
        "mms_dungeons:dungeon",
        "mms_dungeons:recovery_cross"
    );

    private final String name;

    private final ResourceKey<Level> level;

    @Nullable
    private final Identifier igniter;

    VeilDimension(String name, String level, @Nullable String igniter) {
        this.name = name;

        this.level = ResourceKey.create(
            Registries.DIMENSION,
            Identifier.parse(level)
        );

        this.igniter = igniter == null ? null : Identifier.parse(igniter);
    }

    @Nullable
    public static VeilDimension litBy(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }

        Identifier item = BuiltInRegistries.ITEM.getKey(stack.getItem());

        for (VeilDimension dimension : values()) {
            if (item.equals(dimension.igniter)) {
                return dimension;
            }
        }

        return null;
    }

    public ResourceKey<Level> level() {
        return this.level;
    }

    public Component label() {
        return Component.translatable("veil.mms_metro." + this.name);
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }
}
