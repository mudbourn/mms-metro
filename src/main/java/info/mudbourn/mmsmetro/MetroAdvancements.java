package info.mudbourn.mmsmetro;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

public enum MetroAdvancements {
    METRO_BOARD,
    METRO_1KM,
    METRO_10KM,
    METRO_100KM,
    METRO_STATIONS;

    private final Identifier id = Identifier.fromNamespaceAndPath(
        "mms_gameplay",
        "tools/" + name().toLowerCase(Locale.ROOT)
    );

    public void grant(ServerPlayer player) {
        AdvancementHolder advancement = player.level().getServer().getAdvancements().get(this.id);

        if (advancement == null) return;

        PlayerAdvancements advancements = player.getAdvancements();

        for (String criterion : advancements.getOrStartProgress(advancement).getRemainingCriteria()) {
            advancements.award(
                advancement,
                criterion
            );
        }
    }
}
