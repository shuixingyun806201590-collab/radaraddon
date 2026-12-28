package com.yourname.radaraddon.factory;

import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.ItemStackHandler;

import java.util.UUID;

final class DispatchTerminalEntity extends BlockEntity {
    private static final int SIZE = 9;
    private static final String DEFAULT_NAME = "物流一体出货终端";
    private UUID owner;
    private UUID id = UUID.randomUUID();
    private String name = DEFAULT_NAME;
    private boolean closed;
    private final Buffer input = new Buffer(true);
    private final Buffer output = new Buffer(false);
    private LazyOptional<IItemHandler> automation = LazyOptional.of(Port::new);

    DispatchTerminalEntity(BlockPos pos, BlockState state) {
        super(FactoryBlocks.DISPATCH.get(), pos, state);
    }

    @Override public boolean onlyOpCanSetNbt() { return true; }

    void place(UUID who, String label) {
        owner = who;
        id = UUID.randomUUID();
        rename(label);
        setChanged();
    }

    void rename(String value) {
        if (value == null) return;
        StringBuilder clean = new StringBuilder();
        value.codePoints().filter(c -> c != '§' && !Character.isISOControl(c) && Character.getType(c) != Character.FORMAT)
                .limit(24).forEach(clean::appendCodePoint);
        String next = clean.toString().strip();
        if (!next.isEmpty() && !next.equals(name)) {
            name = next;
            setChanged();
        }
    }

    UUID owner() { return owner; }
    UUID id() { return id; }
    String name() { return name; }

    boolean present() {
        return !closed && !isRemoved() && level instanceof ServerLevel server
                && server.getServer().isSameThread() && ExistingBlockEntities.get(server, worldPosition) == this;
    }

    IItemHandler ingredients() { return input; }

    int receive(ItemStack goods) {
        return ItemHandlerHelper.insertItemStacked(output, goods.copy(), false).getCount();
    }

    void preview(CompoundTag tag) {
        tag.put("input", input.preview());
        tag.put("output", output.preview());
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (owner != null) tag.putUUID("owner", owner);
        // BlockEntity.saveWithFullMetadata writes the registry name into the reserved "id" field.
        tag.putUUID("portId", id);
        tag.putString("name", name);
        tag.put("input", input.serializeNBT());
        tag.put("output", output.serializeNBT());
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        id = tag.hasUUID("portId") ? tag.getUUID("portId") : UUID.randomUUID();
        name = DEFAULT_NAME;
        rename(tag.getString("name"));
        input.read(tag.getCompound("input"));
        output.read(tag.getCompound("output"));
    }

    @Override public void onLoad() {
        super.onLoad();
        lights();
    }

    private void lights() {
        if (!present()) return;
        BlockState old = getBlockState();
        if (!old.is(FactoryBlocks.TERMINAL.get())) return;
        BlockState next = old.setValue(DispatchTerminalBlock.INPUT, input.nonempty())
                .setValue(DispatchTerminalBlock.OUTPUT, output.nonempty());
        if (next != old) level.setBlock(worldPosition, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    void spill(ServerLevel server) {
        if (closed) return;
        closed = true;
        automation.invalidate();
        input.drop(server);
        output.drop(server);
    }

    @Override public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction face) {
        if (capability == ForgeCapabilities.ITEM_HANDLER && !closed && !isRemoved()) return automation.cast();
        return super.getCapability(capability, face);
    }

    @Override public void invalidateCaps() {
        super.invalidateCaps();
        automation.invalidate();
    }

    @Override public void reviveCaps() {
        super.reviveCaps();
        automation = LazyOptional.of(Port::new);
    }

    private final class Buffer extends ItemStackHandler {
        private final boolean materials;
        Buffer(boolean materials) {
            super(SIZE);
            this.materials = materials;
        }

        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return !closed && !isRemoved() && !stack.isEmpty() && (!materials || FactorySupply.isMaterial(stack));
        }

        @Override protected void onContentsChanged(int slot) {
            if (closed) return;
            setChanged();
            lights();
        }

        boolean nonempty() {
            for (ItemStack stack : stacks) if (!stack.isEmpty()) return true;
            return false;
        }

        void read(CompoundTag tag) {
            CompoundTag data = tag.copy();
            data.putInt("Size", SIZE);
            deserializeNBT(data);
        }

        ListTag preview() {
            ListTag list = new ListTag();
            for (ItemStack stack : stacks) {
                // No container payloads, capability data or private tags belong in the screen snapshot.
                CompoundTag entry = new CompoundTag();
                if (!stack.isEmpty()) new ItemStack(stack.getItem(), stack.getCount()).save(entry);
                list.add(entry);
            }
            return list;
        }

        void drop(ServerLevel server) {
            for (int slot = 0; slot < SIZE; slot++) {
                ItemStack stack = stacks.set(slot, ItemStack.EMPTY);
                if (!stack.isEmpty()) Containers.dropItemStack(server, worldPosition.getX() + 0.5,
                        worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, stack);
            }
        }
    }

    /** Never expose either writable buffer, even to callers asking for the unsided capability. */
    private final class Port implements IItemHandler {
        private final LazyOptional<IItemHandler> epoch = automation;
        private boolean active() { return epoch == automation && epoch.isPresent() && present(); }

        @Override public int getSlots() { return 2 * SIZE; }

        @Override public ItemStack getStackInSlot(int slot) {
            if (slot < 0 || slot >= 2 * SIZE || !active()) return ItemStack.EMPTY;
            return (slot < SIZE ? input : output).getStackInSlot(slot % SIZE).copy();
        }

        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return slot >= 0 && slot < SIZE && input.isItemValid(slot, stack);
        }

        @Override public int getSlotLimit(int slot) { return 64; }

        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (!isItemValid(slot, stack) || !active()) return stack;
            return input.insertItem(slot, stack.copy(), simulate);
        }

        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (slot < SIZE || slot >= 2 * SIZE || amount <= 0 || !active()) return ItemStack.EMPTY;
            return output.extractItem(slot - SIZE, amount, simulate);
        }
    }
}
