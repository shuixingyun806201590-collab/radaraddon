package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.CannonSupplyItem;
import com.yourname.radaraddon.cannon.seat.CannonAudioPacket;
import com.yourname.radaraddon.vs2.ShipAnchor;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.function.IntPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.turret.TurretFrames;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

public final class DualTurretEntity extends BlockEntity {
    public static final double AXIS = 9.0 / 16;
    private final DualTurretFeed feed;
    private final QuadTurretCycle quad;
    private LazyOptional<IItemHandler> items;
    private final DualTurretCycle cycle = new DualTurretCycle();
    private final IntPredicate launcher = this::launch;
    private final AABB bounds;
    private float yaw, pitch;
    private final long[] loadSoundAt = new long[2];

    public DualTurretEntity(BlockPos pos, BlockState state) {
        super(((DualTurretBlock)state.getBlock()).quad ? RadarAddonMod.QUAD_TURRET_BE.get()
                : RadarAddonMod.DUAL_TURRET_BE.get(), pos, state);
        quad = ((DualTurretBlock)state.getBlock()).quad ? new QuadTurretCycle() : null;
        if(quad!=null)pitch=-QuadTurretCycle.ELEVATION;
        feed = new DualTurretFeed(MianbaosModernwarfareModItems.MACHINEGUN_NORMAL_AMMUNITION.get(),
                MianbaosModernwarfareModItems.AMMOBOX_1.get(), RadarAddonMod.TURRET_FRAGMENT.get(),
                this::changed, quad != null);
        items = LazyOptional.of(() -> feed);
        bounds = new AABB(pos).inflate(1.35);
    }

    @Override public AABB getRenderBoundingBox() { return bounds; }
    @Override public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        return cap == ForgeCapabilities.ITEM_HANDLER ? items.cast() : super.getCapability(cap, side);
    }
    @Override public void invalidateCaps() { super.invalidateCaps(); items.invalidate(); }
    @Override public void reviveCaps() { super.reviveCaps(); items = LazyOptional.of(() -> feed); }

    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
    public float mgRecoil(float partial) { return cycle.recoil(0, partial); }
    public float glRecoil(float partial) { return cycle.recoil(1, partial); }
    public float barrelRecoil(int barrel, float partial) { return quad.recoil(barrel, partial); }
    public void animateShot(byte weapon) {
        if (level == null || !level.isClientSide) return;
        if (quad != null && RcwsRound.quad(weapon)) quad.kick(weapon - RcwsRound.QUAD_FIRST);
        else if (quad == null && !RcwsRound.quad(weapon)) cycle.kick(RcwsRound.grenade(weapon) ? 1 : 0);
    }

    /** Relative to the placed facing, degrees clockwise and positive down. */
    public void setTargetPose(float yaw, float pitch) {
        if (!(level instanceof ServerLevel server) || !Float.isFinite(yaw) || !Float.isFinite(pitch)) return;
        float y = Mth.wrapDegrees(yaw), p = Mth.clamp(pitch, quad==null?-60:-85, quad==null?12:-5);
        if (this.yaw == y && this.pitch == p) return;
        this.yaw = y;
        this.pitch = p;
        setChanged();
        server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    private long trigger=Long.MIN_VALUE;
    public String loadedLabel(){return feed.ready(0)?(quad!=null?"HE-I":"12.7"):"EMPTY";}
    public boolean quad(){return quad!=null;}
    public void triggerQuad(){if(level instanceof ServerLevel)trigger=level.getGameTime();}
    public Vec3 shotTip(){return quadMuzzle(worldPosition,heading(),quad==null?0:quad.next(),pitch);}
    public Vec3 shotAxis(){return axis(heading(),pitch);}
    public boolean fireMg() { return fire(0); }
    public boolean fireGl() { return fire(1); }
    private boolean fire(int slot) {
        return quad == null && !isRemoved() && level instanceof ServerLevel && VsPhysics.isLiveLevel(level)
                && cycle.fire(slot, feed, launcher);
    }

    static void tick(Level level, BlockPos pos, BlockState state, DualTurretEntity be) {
        if (be.quad != null) {
            if (level.isClientSide) be.quad.advance();
            else if (level instanceof ServerLevel && VsPhysics.isLiveLevel(level))
                be.quad.tick(be.trigger==level.getGameTime()-1 ? 15 : level.getBestNeighborSignal(pos), be.feed, be.launcher);
            return;
        }
        be.cycle.advance();
        if (!(level instanceof ServerLevel) || !VsPhysics.isLiveLevel(level)) return;
        int mask = DualTurretCycle.selection(level.getBestNeighborSignal(pos));
        if ((mask & 1) != 0) be.fireMg();
        if ((mask & 2) != 0) be.fireGl();
    }

    public float heading() { return RcwsMountPose.faceYaw(getBlockState().getValue(DualTurretBlock.FACING)) + yaw; }

    static Vec3 axis(float heading, float pitch) {
        double h = Math.toRadians(heading), p = Math.toRadians(pitch);
        return new Vec3(Math.sin(h)*Math.cos(p), -Math.sin(p), -Math.cos(h)*Math.cos(p));
    }

    static Vec3 muzzle(BlockPos pos, float heading, float pitch, boolean gl, float recoil) {
        double h = Math.toRadians(heading);
        double offset = (gl ? -10.45 : 3.25) / 16;
        return Vec3.atBottomCenterOf(pos).add(Math.cos(h)*offset, AXIS, Math.sin(h)*offset)
                .add(axis(heading, pitch).scale(((gl ? 16.4 : 23.66) - recoil)/16));
    }

    static Vec3 quadMuzzle(BlockPos pos, float heading, int barrel) {
        return quadMuzzle(pos,heading,barrel,-QuadTurretCycle.ELEVATION);
    }
    private static Vec3 quadMuzzle(BlockPos pos,float heading,int barrel,float p){
        Vec3 right = axis(heading + 90, 0);
        return Vec3.atBottomCenterOf(pos).add(0, QuadTurretCycle.PIVOT_Y, 0)
                .add(axis(heading, 0).scale(.5 - QuadTurretCycle.PIVOT_Z))
                .add(right.scale(((barrel & 1) == 0 ? 1.75 : -1.75) / 16))
                .add(axis(heading, p - 90).scale((barrel < 2 ? 1.29 : -1.29) / 16))
                .add(axis(heading, p).scale(7.47 / 16));
    }

    private boolean launch(int slot) {
        ServerLevel server = (ServerLevel)level;
        boolean gl = slot == 1;
        float h = heading();
        Vec3 tip = quad != null ? quadMuzzle(worldPosition, h, slot,pitch) : muzzle(worldPosition, h, pitch, gl, cycle.recoil(slot, 0));
        tip=TurretFrames.point(server,worldPosition,tip,1);
        Vec3 localTip = tip;
        Vec3 right = TurretFrames.direction(server,worldPosition,axis(h + 90,0),1);
        Vec3 dir = TurretFrames.direction(server,worldPosition,axis(h,pitch),1);
        Object ship = VsPhysics.shipAt(server, worldPosition);
        if (ship == null && VsPhysics.isShipyardBlock(server, worldPosition)) return false;
        if (ship != null) {
            tip = VsPhysics.pointToWorld(ship, tip, false);
            dir = VsPhysics.directionToWorld(ship, dir, false);
            right = VsPhysics.directionToWorld(ship, right, false);
        }
        if (tip == null || dir == null || !(dir.lengthSqr() > 1e-8)) return false;
        if (quad != null) return RcwsRoundService.launchTurret(server, worldPosition, localTip, tip, dir.normalize(), right,
                VsPhysics.pointVelocity(ship, tip), ship == null ? 0 : VsPhysics.shipId(ship),
                (byte)(RcwsRound.QUAD_FIRST + slot));
        return RcwsRoundService.launchDual(server, worldPosition, localTip, tip, dir.normalize(), right,
                VsPhysics.pointVelocity(ship, tip), ship == null ? 0 : VsPhysics.shipId(ship), gl);
    }

    public ItemStack insert(ItemStack stack, boolean simulate) {
        int slot = feed.slot(stack);
        return slot < 0 ? stack : feed.insertItem(slot, stack, simulate);
    }

    private void changed(int slot) {
        if (slot < 0) { setChanged(); return; }
        if (!(level instanceof ServerLevel server) || !VsPhysics.isLiveLevel(server) || server.getGameTime() < loadSoundAt[slot]) return;
        var anchor = ShipAnchor.at(server, Vec3.atCenterOf(worldPosition));
        if (anchor == null) return;
        loadSoundAt[slot] = server.getGameTime() + 12;
        var profile = quad != null || slot == DualTurretFeed.GL ? AircraftCannonProfile.SINGLE_40 : AircraftCannonProfile.HMG_127;
        new CannonAudioPacket(server.dimension().location(), worldPosition.asLong(), profile,
                CannonAudioPacket.LOAD, anchor).broadcast(server);
    }

    void refill(Player player, ItemStack stack) {
        if (!(stack.getItem() instanceof CannonSupplyItem supply)) return;
        int taken = feed.refill(quad != null ? 0 : DualTurretFeed.manualSlot(supply.type, player.isShiftKeyDown()), stack);
        if (taken == 0 || player.getAbilities().instabuild) return;
        int left = CannonSupplyItem.rounds(stack) - taken;
        if (left == 0) stack.shrink(1);
        else stack.getOrCreateTag().putInt("ammo", left);
    }

    void unload(Player player) {
        for (int i = 0; i < feed.getSlots(); i++) give(player, feed.unload(i));
        for (ItemStack s = feed.drainBelt(); !s.isEmpty(); s = feed.drainBelt()) give(player, s);
    }

    private static void give(Player player, ItemStack s) {
        if (!s.isEmpty() && !player.getInventory().add(s)) player.drop(s, false);
    }

    void dropContents() {
        for (int i=0; i<feed.getSlots(); i++) Block.popResource(level, worldPosition, feed.unload(i));
        for (ItemStack s = feed.drainBelt(); !s.isEmpty(); s = feed.drainBelt()) Block.popResource(level, worldPosition, s);
    }

    @Override public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("yaw", yaw);
        tag.putFloat("pitch", pitch);
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override protected void saveAdditional(CompoundTag t) {
        super.saveAdditional(t);
        t.merge(getUpdateTag());
        t.put("inventory", feed.serializeNBT());
        if (quad != null) quad.save(t); else cycle.save(t);
    }
    @Override public void load(CompoundTag t) {
        super.load(t);
        yaw = Mth.wrapDegrees(t.getFloat("yaw"));
        pitch = quad==null?Mth.clamp(t.getFloat("pitch"), -60, 12):t.getFloat("pitch")<0?Mth.clamp(t.getFloat("pitch"),-85,-5):-QuadTurretCycle.ELEVATION;
        if (t.contains("inventory")) {
            feed.deserializeNBT(t.getCompound("inventory"));
            if (quad != null) quad.load(t); else cycle.load(t);
        }
    }
}
