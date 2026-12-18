package info.mudbourn.mmsmetro.block.entity;

import info.mudbourn.mmsmetro.block.CirculationBlock;
import info.mudbourn.mmsmetro.network.MetroNetworking;
import info.mudbourn.mmsmetro.registry.ModBlockEntities;
import info.mudbourn.mmsmetro.station.CirculationIndex;
import info.mudbourn.mmsmetro.train.DepotReport;
import info.mudbourn.mmsmetro.train.Dispatcher;
import info.mudbourn.mmsmetro.train.Fuel;
import info.mudbourn.mmsmetro.train.TrainParts;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

// A named, owned store of train parts and how many trains it should keep running.
public class CirculationBlockEntity extends BaseContainerBlockEntity implements WorldlyContainer {

    private static final int SLOTS = 27;

    private static final int MINECART_SLOTS = 15;

    private static final int OTHER_SLOTS = 3;

    private static final int[] ALL_SLOTS = IntStream.range(0, SLOTS).toArray();

    private static final int[] NO_SLOTS = {};

    private NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);

    @Nullable
    private UUID owner;

    private String name = "";

    // Trains to keep running, 0 to stop releasing or Dispatcher.AUTOMATIC.
    private int target = Dispatcher.AUTOMATIC;

    // True when trains cost no parts or fuel.
    private boolean free;

    // Game time until which the front shows a release.
    private long releasingUntil;

    private long collectingUntil;

    // Chunks asked for while the line is baked, not saved.
    private final LongSet route = new LongOpenHashSet();

    private DepotReport report = DepotReport.OFF;

    // Items held at the last look and when that number last changed, not saved.
    private int lastCount;

    private long lastChange;

    public CirculationBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CIRCULATION, pos, state);
    }

    // Makes a player the owner, taking a free name when the block came with none or a used one.
    public void claim(UUID player) {
        this.owner = player;
        if (this.level instanceof ServerLevel world && !CirculationIndex.isFree(world, this.name, this.worldPosition)) {
            this.name = CirculationIndex.freeName(world);
        }
        saved();
        this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // True for the owner and any operator.
    public boolean mayUse(Player player) {
        return player.getUUID().equals(this.owner) || MetroNetworking.canOperate(player);
    }

    @Nullable
    public UUID owner() {
        return this.owner;
    }

    public String depotName() {
        return this.name;
    }

    public void setDepotName(String name) {
        this.name = name;
        saved();
    }

    public int target() {
        return this.target;
    }

    public void setTarget(int target) {
        this.target = target;
        saved();
    }

    public boolean isFree() {
        return this.free;
    }

    public void setFree(boolean free) {
        this.free = free;
        saved();
    }

    public long releasingUntil() {
        return this.releasingUntil;
    }

    // Shows a release until a game time.
    public void released(long until) {
        this.releasingUntil = until;
    }

    public long collectingUntil() {
        return this.collectingUntil;
    }

    public void collected(long until) {
        this.collectingUntil = until;
    }

    // True once no parts came or went for a number of ticks.
    public boolean isSettled(long now, int ticks) {
        int count = this.items.stream().mapToInt(ItemStack::getCount).sum();
        if (count != this.lastCount) {
            this.lastCount = count;
            this.lastChange = now;
        }
        return now - this.lastChange >= ticks;
    }

    public boolean store(List<ItemStack> stacks) {
        SimpleContainer stock = new SimpleContainer(SLOTS);
        for (int slot = 0; slot < SLOTS; slot++) {
            stock.setItem(slot, getItem(slot).copy());
        }

        for (ItemStack stack : stacks) {
            if (!stock.addItem(stack).isEmpty()) {
                return false;
            }
        }

        for (int slot = 0; slot < SLOTS; slot++) {
            setItem(slot, stock.getItem(slot));
        }

        this.lastCount += stacks.stream().mapToInt(ItemStack::getCount).sum();

        return true;
    }

    public LongSet route() {
        return this.route;
    }

    public DepotReport report() {
        return this.report;
    }

    // Notes what the block is doing and shows it on the front.
    public void setReport(DepotReport report) {
        this.report = report;
        BlockState state = getBlockState();
        if (state.getValue(CirculationBlock.STATUS) != report.status()) {
            this.level.setBlock(this.worldPosition,
                state.setValue(CirculationBlock.STATUS, report.status()),
                Block.UPDATE_CLIENTS);
        }
    }

    // Saves a change the index also keeps.
    private void saved() {
        setChanged();
        if (this.level instanceof ServerLevel world) {
            CirculationIndex.record(this, world);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (this.level instanceof ServerLevel world) {
            CirculationIndex.forget(world, pos);
        }
    }

    @Override
    public int getContainerSize() {
        return SLOTS;
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return this.items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> items) {
        this.items = items;
    }

    @Override
    protected Component getDefaultName() {
        return this.name.isEmpty() ? getBlockState().getBlock().getName() : Component.literal(this.name);
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return ChestMenu.threeRows(id, inventory, this);
    }

    @Override
    public boolean canOpen(Player player) {
        return mayUse(player) && super.canOpen(player);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return TrainParts.isPart(stack) || Fuel.burnTicks(stack) > 0;
    }

    // Parts go in through the depot door on top.
    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.UP ? ALL_SLOTS : NO_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        return side == Direction.UP
            && canPlaceItem(slot, stack)
            && (!getItem(slot).isEmpty() || slotsHolding(stack) < slotLimit(stack));
    }

    // Most slots one item may fill through the door, so no item crowds out the others.
    private static int slotLimit(ItemStack stack) {
        return stack.is(Items.MINECART) ? MINECART_SLOTS : OTHER_SLOTS;
    }

    private long slotsHolding(ItemStack stack) {
        return this.items.stream().filter(held -> held.is(stack.getItem())).count();
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return false;
    }

    // Tells the client the owner only, so it can refuse mining the way the server does.
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag nbt = new CompoundTag();
        nbt.storeNullable("Owner", UUIDUtil.CODEC, this.owner);
        return nbt;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void loadAdditional(ValueInput view) {
        super.loadAdditional(view);
        this.items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(view, this.items);
        this.owner = view.read("Owner", UUIDUtil.CODEC).orElse(null);
        this.name = view.getStringOr("Name", "");
        this.target = view.getIntOr("Trains", 1);
        this.free = view.getBooleanOr("Free", false);
    }

    @Override
    protected void saveAdditional(ValueOutput view) {
        super.saveAdditional(view);
        ContainerHelper.saveAllItems(view, this.items);
        view.storeNullable("Owner", UUIDUtil.CODEC, this.owner);
        view.putString("Name", this.name);
        view.putInt("Trains", this.target);
        view.putBoolean("Free", this.free);
    }
}
