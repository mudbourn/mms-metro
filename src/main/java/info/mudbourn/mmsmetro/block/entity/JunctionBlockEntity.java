package info.mudbourn.mmsmetro.block.entity;

import info.mudbourn.mmsmetro.block.FacingMarkerBlock;
import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Holds a junction's routing relative to the block's facing, so a rotated paste keeps the same routes: for each side a train may approach from, the turn the path walker takes instead of following the rail greedily.
public class JunctionBlockEntity extends BlockEntity {

    // Turn choices; an empty turn means follow the track.
    private static final String[] TURNS = {"", "straight", "left", "right"};
    // NBT keys of the approach slots, named by the train's heading relative to the junction's facing.
    private static final String[] KEYS = {"Ahead", "Right", "Back", "Left"};
    // Pre-facing NBT keys, which held a world exit per world travel direction.
    private static final String[] LEGACY_KEYS = {"North", "South", "East", "West"};

    private static final String YIELDS_KEY = "Yields";

    private final String[] turns = {
        "straight",
        "straight",
        "straight",
        "straight"
    };

    private int yields;

    // The rail a junction shows: its type and the world direction that type points.
    public record Look(JunctionType type, Direction direction) {
    }

    public JunctionBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.JUNCTION, pos, state);
    }

    // Exit for a train entering travelling in the given world direction, or null to let the walker pick greedily.
    public Direction getExit(Direction travel) {
        int slot = slot(travel);
        if (slot < 0) {
            return null;
        }
        return switch (this.turns[slot]) {
            case "straight" -> travel;
            case "left" -> travel.getCounterClockWise();
            case "right" -> travel.getClockWise();
            default -> null;
        };
    }

    // The type and direction the turns spell, or a custom type along the facing when they match none.
    public Look look() {
        Direction direction = facing();
        for (int quarters = 0; quarters < 4; quarters++) {
            for (JunctionType type : JunctionType.choices()) {
                if (type.matches(this.turns, quarters)) {
                    return new Look(type, direction);
                }
            }
            direction = direction.getClockWise();
        }
        return new Look(JunctionType.CUSTOM, facing());
    }

    public boolean yields(Direction travel) {
        int slot = slot(travel);

        return slot >= 0 && (this.yields & 1 << slot) != 0;
    }

    public int yieldingHeadings() {
        int headings = 0;

        for (Direction travel : Direction.Plane.HORIZONTAL) {
            if (yields(travel)) {
                headings |= headingBit(travel);
            }
        }

        return headings;
    }

    public static int headingBit(Direction travel) {
        return 1 << travel.get2DDataValue();
    }

    public void configure(
        JunctionType type,
        Direction direction,
        int yieldingHeadings
    ) {
        BlockState state = this.getBlockState().setValue(
            FacingMarkerBlock.FACING,
            direction
        );

        this.level.setBlock(
            this.worldPosition,
            state,
            Block.UPDATE_CLIENTS
        );

        this.yields = 0;

        for (Direction travel : Direction.Plane.HORIZONTAL) {
            if ((yieldingHeadings & headingBit(travel)) != 0) {
                this.yields |= 1 << slot(travel);
            }
        }

        if (type != JunctionType.CUSTOM) {
            for (int i = 0; i < 4; i++) {
                this.turns[i] = type.turn(i);
            }
        }

        this.setChanged();

        this.level.sendBlockUpdated(
            this.worldPosition,
            state,
            state,
            Block.UPDATE_CLIENTS
        );
    }

    // Hands the look to the chunk mesher, which reads it for the rail above.
    @Override
    public Object getRenderData() {
        return look();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // The junction's facing, north when the state has none.
    private Direction facing() {
        BlockState state = this.getBlockState();
        return state.hasProperty(FacingMarkerBlock.FACING) ? state.getValue(FacingMarkerBlock.FACING) : Direction.NORTH;
    }

    // Approach slot for a world travel direction, or -1 for a non-horizontal one.
    private int slot(Direction travel) {
        if (!travel.getAxis().isHorizontal()) {
            return -1;
        }
        Direction facing = facing();
        for (int i = 0; i < 4; i++) {
            if (travel == facing) {
                return i;
            }
            facing = facing.getClockWise();
        }
        return -1;
    }

    // The turn a name spells, or empty when it names none.
    private static String parseTurn(String name) {
        String turn = name.trim().toLowerCase(java.util.Locale.ROOT);
        for (String known : TURNS) {
            if (known.equals(turn)) {
                return known;
            }
        }
        return "";
    }

    // The turn that takes a train travelling one way out another, or empty when it is no forward exit.
    private static String turnBetween(Direction travel, Direction exit) {
        if (exit == travel) {
            return "straight";
        }
        if (exit == travel.getCounterClockWise()) {
            return "left";
        }
        return exit == travel.getClockWise() ? "right" : "";
    }

    @Override
    protected void loadAdditional(ValueInput view) {
        super.loadAdditional(view);

        this.yields = view.getIntOr(
            YIELDS_KEY,
            0
        );

        for (int i = 0; i < 4; i++) {
            this.turns[i] = parseTurn(view.getStringOr(KEYS[i], ""));
        }
        Direction[] legacyTravel = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        for (int i = 0; i < 4; i++) {
            Direction exit = Direction.byName(view.getStringOr(LEGACY_KEYS[i], "").trim().toLowerCase(java.util.Locale.ROOT));
            if (exit != null) {
                this.turns[slot(legacyTravel[i])] = turnBetween(legacyTravel[i], exit);
            }
        }
        if (this.level != null && this.level.isClientSide()) {
            this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_IMMEDIATE);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput view) {
        super.saveAdditional(view);
        for (int i = 0; i < 4; i++) {
            view.putString(
                KEYS[i],
                this.turns[i]
            );
        }

        view.putInt(
            YIELDS_KEY,
            this.yields
        );
    }
}
