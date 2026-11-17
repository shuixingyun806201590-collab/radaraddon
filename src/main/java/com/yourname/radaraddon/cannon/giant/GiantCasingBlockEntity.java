package com.yourname.radaraddon.cannon.giant;

import com.simibubi.create.content.contraptions.ITransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * ROT-2b loader casing. Every casing of a formed gun knows its master (offset); the master (cell (0,0,0)) also holds the
 * layout and the rotor: angle, rpm, the shell lying in each column between the feeder and the firing point. The master's
 * data goes to clients through the vanilla block-entity update packet (no mod channel); each shot is a block event
 * ({@link #EVENT_SHOT}, param = slot) for the client effects. Top-level class.
 */
public class GiantCasingBlockEntity extends BlockEntity implements ITransformableBlockEntity {
    public static final int EVENT_SHOT = 1;

    /** Offset to the master, or null when not formed. Zero on the master itself. */
    @Nullable
    BlockPos master;
    /** Master only: */
    @Nullable
    GiantLayout layout;
    float angle, rpm;
    boolean jam, mismatch;
    final ItemStack[] loaded = new ItemStack[8];
    /** -1 = poll the loader's redstone again; 0 / 1 = trigger off / on. */
    int redstone = -1;
    /** Server bookkeeping. */
    List<BlockPos> magazine = new ArrayList<>();
    int magazineAge, syncAge, shots;
    float sentRpm = Float.NaN;
    int sentMask = -1;
    /** The trigger as the rotor last saw it (synced, so clients end the firing sound the moment it is let go). */
    public boolean trigger;
    boolean sentTrigger;
    /** Client: angle at the last tick (for partial ticks) and recent shots (game time, slot) for the effects. */
    float prevAngle;
    public final List<long[]> recentShots = new ArrayList<>();
    /** Client only: the rotor loop playing for this gun. */
    public Object clientSound;
    /** Client only: rotor speed last tick (NaN = not yet), game time of the newest round seen (-1 = none), the firing loop. */
    public float clientRpm = Float.NaN;
    public long clientLastShot = -1;
    public Object clientFireSound;

    public GiantCasingBlockEntity(BlockPos pos, BlockState state) {
        super(GiantRegistry.CASING_BE.get(), pos, state);
        Arrays.fill(loaded, ItemStack.EMPTY);
    }

    public boolean isMaster() {
        return master != null && master.equals(BlockPos.ZERO) && layout != null;
    }

    @Nullable
    public BlockPos masterPos() {
        return master == null ? null : worldPosition.offset(master);
    }

    @Nullable
    public GiantLayout layout() {
        return layout;
    }

    public float angle() {
        return angle;
    }

    public float prevAngle() {
        return prevAngle;
    }

    public float rpm() {
        return rpm;
    }

    public ItemStack loaded(int slot) {
        return loaded[slot];
    }

    public int loadedMask() {
        int m = 0;
        for (int i = 0; i < 8; i++) if (!loaded[i].isEmpty()) m |= 1 << i;
        return m;
    }

    void redstoneDirty() {
        BlockPos m = masterPos();
        if (m != null && level != null && level.getBlockEntity(m) instanceof GiantCasingBlockEntity be) be.redstone = -1;
    }

    void setFormed(@Nullable BlockPos masterOffset, @Nullable GiantLayout layout) {
        this.master = masterOffset;
        this.layout = layout;
        if (layout == null) {
            angle = rpm = 0;
            Arrays.fill(loaded, ItemStack.EMPTY);
            magazine.clear();
        }
        redstone = -1;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        writeShared(tag, false);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        readShared(tag, level != null && level.isClientSide);   // a CBC contraption update loads the client copy too
    }

    private void writeShared(CompoundTag tag, boolean client) {
        if (master != null) tag.putLong("GiantMaster", master.asLong());
        if (layout == null) return;
        tag.put("GiantLayout", layout.save());
        tag.putFloat("GiantAngle", angle);
        tag.putFloat("GiantRpm", rpm);
        tag.putBoolean("GiantJam", jam);
        tag.putBoolean("GiantTrigger", trigger);
        tag.putBoolean("GiantMismatch", mismatch);
        ListTag shells = new ListTag();
        for (int i = 0; i < 8; i++) {
            if (loaded[i].isEmpty()) continue;
            CompoundTag s = loaded[i].save(new CompoundTag());
            s.putByte("GiantSlot", (byte) i);
            shells.add(s);
        }
        tag.put("GiantLoaded", shells);
    }

    private void readShared(CompoundTag tag, boolean client) {
        master = tag.contains("GiantMaster") ? BlockPos.of(tag.getLong("GiantMaster")) : null;
        layout = tag.contains("GiantLayout") ? GiantLayout.load(tag.getCompound("GiantLayout")) : null;
        Arrays.fill(loaded, ItemStack.EMPTY);
        if (layout == null) return;
        float a = tag.getFloat("GiantAngle");
        if (!client || Math.abs(wrap180(a - angle)) > 20f) angle = prevAngle = a;  // clients keep their own smooth angle
        rpm = tag.getFloat("GiantRpm");
        jam = tag.getBoolean("GiantJam");
        trigger = tag.getBoolean("GiantTrigger");
        mismatch = tag.getBoolean("GiantMismatch");
        for (net.minecraft.nbt.Tag x : tag.getList("GiantLoaded", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag s = (CompoundTag) x;
            int i = s.getByte("GiantSlot");
            if (i >= 0 && i < 8) loaded[i] = ItemStack.of(s);
        }
    }

    static float wrap180(float d) {
        d %= 360f;
        if (d >= 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    /**
     * Put down by a contraption turned about Y (a bearing; CBC's mount always puts the gun back unturned): the master offset and
     * the facing turn with it, the rest of the layout is gun-local. Mirrored or laid on its side the grid no longer fits: left
     * as it was (P3: unform with the shells kept).
     */
    @Override
    public void transform(StructureTransform t) {
        if (!GiantMoved.turnsAboutY(t)) return;
        if (master != null) master = GiantMoved.turn(t, master);
        if (layout != null) layout = layout.withForward(t.rotateFacing(layout.forward));
        setChanged();
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag t = new CompoundTag();
        writeShared(t, true);
        return t;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        readShared(tag, true);
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection net, ClientboundBlockEntityDataPacket pkt) {
        CompoundTag t = pkt.getTag();
        readShared(t == null ? new CompoundTag() : t, true);
    }

    @Override
    public boolean triggerEvent(int id, int param) {
        if (id == EVENT_SHOT) {
            if (level != null && level.isClientSide) recentShots.add(new long[]{level.getGameTime(), param});
            return true;
        }
        return super.triggerEvent(id, param);
    }

    @Override
    public AABB getRenderBoundingBox() {
        if (layout == null || !isMaster()) return new AABB(worldPosition);
        GiantFrame f = layout.frame(worldPosition);
        int len = Math.max(layout.longest(), layout.spine);
        Vec3 a = f.point(-1.6, -2.6, GiantRules.RL + .6), b = f.point(1.6, 2.6, -len - 1.6);
        return new AABB(a, b).inflate(1.0);
    }
}
