package com.yourname.radaraddon.cannon;

import com.simibubi.create.content.contraptions.ContraptionType;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.yourname.radaraddon.aam.MountedShiftTarget;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.aam.RackVisualShiftEvents;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.CBCCannonContraptionTypes;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.ICannonContraptionType;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.forge.mixin_interface.GetItemStorage;
import rbasamoyai.createbigcannons.multiloader.NetworkPlatform;
import rbasamoyai.createbigcannons.network.ClientboundAnimateCannonContraptionPacket;

/** One carried block. The magazine and settings belong to its local block entity. */
public final class MountedAircraftCannonContraption extends AbstractMountedCannonContraption implements GetItemStorage, MountedShiftTarget {
    private static final BlockPos CELL = BlockPos.ZERO;
    private final MountedCannonTransform projection = this::rotateOffset;
    private long stepped = Long.MIN_VALUE, fired = Long.MIN_VALUE, rising = Long.MIN_VALUE;
    private boolean powered, pulse, dirty;
    private float extraSpread;

    @Override public boolean assemble(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof AircraftCannonBlock)) return false;
        CompoundTag tag = getBlockEntityNBT(level, pos);
        if (tag == null || !(BlockEntity.loadStatic(CELL, state, tag) instanceof AircraftCannonBlockEntity gun))
            return false;
        anchor = pos.immutable();
        startPos = CELL;
        initialOrientation = state.getValue(AircraftCannonBlock.FACING);
        frontExtensionLength = backExtensionLength = 0;
        getBlocks().clear();
        presentBlockEntities.clear();
        gun.setLevel(level);
        getBlocks().put(CELL, new StructureBlockInfo(CELL, state, tag));
        presentBlockEntities.put(CELL, gun);
        updateBounds(gun);
        return true;
    }

    private void updateBounds(AircraftCannonBlockEntity gun) {
        // Bound the swept barrel, including its saved offset, without collecting neighbouring blocks.
        // Enclose every editable position, including diagonal offsets, even before the first client update.
        double radius = Math.sqrt(3) * AircraftCannonBlock.SHIFT_LIMIT / 16
                + (gun == null || gun.profile.range >= 36 ? 5 : 4);
        bounds = new AABB(CELL).inflate(radius);
    }

    @Override public AABB createInitialLightingBounds() { return bounds; }

    private AircraftCannonBlockEntity gun() {
        return presentBlockEntities.get(CELL) instanceof AircraftCannonBlockEntity gun ? gun : null;
    }

    private Vec3 rotateOffset(Vec3 offset, float partial) { return entity.applyRotation(offset,partial); }

    @Override public net.minecraft.world.level.block.state.BlockState shiftState() {
        var info = getBlocks().get(CELL);
        return info == null ? null : info.state();
    }

    @Override public int shiftPacked() { return RackVisualShift.readForge(gun()); }

    @Override public void applyShift(int packed) {
        var gun = gun();
        if (gun == null || !(gun.getBlockState().getBlock() instanceof AircraftCannonBlock block)) return;
        int value = RackVisualShift.clamp(gun.getBlockState(), block, packed);
        RackVisualShift.writeForge(gun, value);
        if (gun.getLevel() instanceof ServerLevel) sync(gun);
    }

    public boolean openShift(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !SensorDisplayWrench.held(player)
                || entity == null || !entity.isAlive() || entity.level() != player.level()) return false;
        return player.level().isClientSide || player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                && RackVisualShiftEvents.openMounted(serverPlayer, anchor, entity.getId());
    }

    public int rounds() {
        var gun = gun();
        return gun == null ? 0 : gun.rounds();
    }

    public void setExtraSpread(float value) {
        extraSpread = Float.isFinite(value) ? Math.max(0, Math.min(value, 45)) : 0;
    }

    @Override public void onRedstoneUpdate(ServerLevel level, PitchOrientedContraptionEntity mount,
                                            boolean toggle, int power, ControlPitchContraption controller) {
        boolean next = power > 0;
        if (next && !powered) rising = level.getGameTime();
        if (!next && powered) {
            // A controller can send both edges in the same tick. A sustained signal stops on release.
            pulse = rising == level.getGameTime() && fired != rising;
        }
        powered = next;
    }

    public boolean triggerPowered() { return powered; }

    public int coolingPercent() {
        var gun = gun();
        return gun == null || gun.cooling() <= 0 ? 0 :
                Math.max(1, (int)Math.ceil(100.0 * gun.cooling() / Math.max(1, gun.profile.cooldown)));
    }

    public void releaseTrigger(ServerLevel level, PitchOrientedContraptionEntity mount, ControlPitchContraption controller) {
        if (powered) onRedstoneUpdate(level, mount, true, 0, controller);
        pulse = false;
    }

    @Override public void fireShot(ServerLevel level, PitchOrientedContraptionEntity mount) {
        if (fired == level.getGameTime()) return;
        pulse = true;
        advance(level, mount);
    }

    @Override public void tick(Level level, PitchOrientedContraptionEntity mount) {
        if (level instanceof ServerLevel server) advance(server, mount);
    }

    private void advance(ServerLevel level, PitchOrientedContraptionEntity mount) {
        if (stepped == level.getGameTime()) return;
        var gun = gun();
        if (gun == null || entity != mount || !mount.isAlive()) return;
        stepped = level.getGameTime();
        int n = gun.tickMounted(level, mount, anchor, powered || pulse, extraSpread, projection);
        if (n >= 0) pulse = false; // keep a single command alive only through rotor spin-up
        if (n > 0) {
            dirty = true;
            fired = stepped;
            NetworkPlatform.sendToClientTracking(new ClientboundAnimateCannonContraptionPacket(mount), mount);
        } else if (dirty && (!powered || gun.cooling() > 0 || gun.rounds() == 0)) {
            sync(gun);
        }
    }

    @Override public void animate() {
        var gun = gun();
        if (gun != null && gun.rounds() > 0)
            gun.triggerEvent(1, Math.min(gun.profile.volley, gun.rounds()));
    }

    private void sync(AircraftCannonBlockEntity gun) {
        var info = getBlocks().get(CELL);
        if (info != null && entity instanceof PitchOrientedContraptionEntity mount && mount.isAlive()) {
            BigCannonBlock.writeAndSyncSingleBlockData(gun, info, mount, this);
            dirty = false;
        }
    }

    public ItemStack insertFromMount(ItemStack offer, boolean simulate) {
        var gun = gun();
        if (gun == null || !(gun.getLevel() instanceof ServerLevel server)
                || !gun.loadFromMount(offer, simulate)) return offer;
        if (!simulate) {
            // The box is committed. A failed notification must not return it to the arm.
            try {
                sync(gun);
                if (entity != null) gun.mountedLoadSound(server, anchor, entity, projection);
            } catch (RuntimeException | LinkageError failure) {
                dirty = true;
                com.mojang.logging.LogUtils.getLogger().warn("Mounted feed notification failed at {}", anchor, failure);
            }
        }
        return ItemStack.EMPTY;
    }

    /** A partial box retains its other tags. Simulation must not mutate the caller's stack. */
    public ItemStack insert(ItemStack offer, boolean simulate) {
        var gun = gun();
        if (gun == null || offer.getCount() != 1 || !(gun.getLevel() instanceof ServerLevel server)) return offer;
        int accepted = gun.loadMounted(offer, simulate);
        if (accepted <= 0) return offer;
        int left = CannonSupplyItem.rounds(offer) - accepted;
        if (!simulate) {
            sync(gun);
            if (entity != null) gun.mountedLoadSound(server, anchor, entity, projection);
        }
        if (left <= 0) return ItemStack.EMPTY;
        ItemStack rest = offer.copy();
        rest.getOrCreateTag().putInt("ammo", left);
        return rest;
    }

    public boolean loadByHand(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!(held.getItem() instanceof CannonSupplyItem supply) || !player.mayBuild() || player.isSpectator())
            return false;
        if (player.level().isClientSide) return true;
        var gun = gun();
        if (gun == null || entity == null || !entity.isAlive() || entity.level() != player.level()) return false;
        if (!gun.profile.accepts(supply.type)) {
            player.displayClientMessage(Component.translatable("tooltip.radaraddon.cannon_vt_unsupported"), true);
        } else if (gun.rounds() >= gun.profile.capacity) {
            player.displayClientMessage(Component.translatable("tooltip.radaraddon.cannon_full"), true);
        } else {
            var remaining = insert(held, false);
            if (!player.getAbilities().instabuild) player.setItemInHand(hand, remaining);
            player.displayClientMessage(Component.translatable("tooltip.radaraddon.cannon_ammo",
                    gun.rounds(), gun.profile.capacity, gun.nextAmmo() == null ? "—" : gun.nextAmmo().label), true);
        }
        return true;
    }

    @Override protected boolean customBlockPlacement(LevelAccessor level, BlockPos pos, BlockState state) {
        // Obstructed disassembly normally rolls loot without the live block entity.
        if (level instanceof ServerLevel server && state.getBlock() instanceof AircraftCannonBlock
                && level.getBlockState(pos).getDestroySpeed(level, pos) == -1 && gun() != null) {
            BlockPos drop = pos.getY() == level.getMinBuildHeight() ? pos.above() : pos;
            server.levelEvent(2001, drop, Block.getId(state));
            Block.dropResources(state, server, drop, gun());
            return true;
        }
        return super.customBlockPlacement(level, pos, state);
    }

    @Override public void addBlocksToWorld(Level level, StructureTransform transform) {
        var gun = gun();
        if (gun != null && level instanceof ServerLevel server) {
            gun.stopMounted(server);
            // A zero reset must not be replaced by the stale pre-assembly world cache.
            RackVisualShift.forgetWorld(server, anchor);
            // Dismantling may precede the end-of-burst checkpoint. Always use the live belt and cooling state.
            CompoundTag tag = gun.saveWithFullMetadata();
            tag.remove("x");
            tag.remove("y");
            tag.remove("z");
            getBlocks().put(CELL, new StructureBlockInfo(CELL, gun.getBlockState(), tag));
        }
        super.addBlocksToWorld(level, transform);
    }

    @Override public CompoundTag writeNBT(boolean spawn) {
        var tag = super.writeNBT(spawn);
        tag.putBoolean("aircraftPowered", powered);
        return tag;
    }

    @Override public void readNBT(Level level, CompoundTag tag, boolean spawn) {
        super.readNBT(level, tag, spawn);
        powered = tag.getBoolean("aircraftPowered");
        updateBounds(gun());
    }

    @Override public float maximumDepression(ControlPitchContraption controller) { return 90; }
    @Override public float maximumElevation(ControlPitchContraption controller) { return 90; }
    @Override public float getWeightForStress() { return 2; }
    @Override public Vec3 getInteractionVec(PitchOrientedContraptionEntity mount) {
        return com.yourname.radaraddon.contraption.weapon.TaovCompanionPose.toGlobalVector(mount, Vec3.atCenterOf(CELL), 1f);
    }
    @Override public ICannonContraptionType getCannonType() { return CBCCannonContraptionTypes.AUTOCANNON; }
    @Override public ContraptionType getType() { return RadarAddonContraptionTypes.MOUNTED_AIRCRAFT_CANNON; }
    @Override public LazyOptional<IItemHandler> getItemStorage() { return LazyOptional.empty(); }
}
