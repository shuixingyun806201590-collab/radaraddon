package com.yourname.radaraddon.cannon.giant;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.CBCCannonContraptionTypes;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.ICannonContraptionType;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.forge.mixin_interface.GetItemStorage;

import java.util.ArrayList;
import java.util.List;

/**
 * ROT-2b P2: a formed giant rotary cannon on a CBC cannon mount. CBC assembles the block at mount + 2 = the mount adapter
 * ({@code MixinCannonMountGiantAssembly}); this collects the whole formed gun (loader, power inputs, spine, barrel
 * placeholders, feeder, adapter) and the magazine around the feeder, anchored at the adapter, so CBC pitches it about the
 * adapter's centre and yaws it with the mount. No shaft: while the mount's fire signal is on the rotor spins itself up
 * and feeds / fires like a placed gun ({@link GiantMaster#step}); a fire request (the signal's rising edge, a fireShot, TAOV's
 * controller pulsing 15 then 0 in one tick) fires a short burst of {@link #BURST_ROUNDS} even if the signal is gone (a cold
 * rotor needs ~1.6 s for its first round: 20 ticks alone fired nothing). The master casing and the ammo boxes live in presentBlockEntities on both sides; their
 * block infos are rewritten after every feed / shot (CBC's writeAndSyncSingleBlockData), so disassembly and clients get the
 * current shells. Top-level class.
 */
public class MountedGiantContraption extends AbstractMountedCannonContraption implements GetItemStorage {
    /** One fire request = this many rounds, or until {@link #BURST_TICKS} pass (cold start included). */
    static final int BURST_ROUNDS = 4, BURST_TICKS = 60;
    static final int SYNC_TICKS = 40;

    BlockPos masterLocal = BlockPos.ZERO;
    final List<BlockPos> magazineLocal = new ArrayList<>();
    boolean firing;
    int burstRounds, burstTicks, syncAge, prevMask;
    float sentRpm = Float.NaN;

    @Override
    public boolean assemble(Level level, BlockPos pos) throws AssemblyException {
        if (!(level.getBlockState(pos).getBlock() instanceof GiantAdapterBlock)) return false;
        GiantCasingBlockEntity m = level.getBlockEntity(pos.above()) instanceof GiantCasingBlockEntity c && c.masterPos() != null
                && level.getBlockEntity(c.masterPos()) instanceof GiantCasingBlockEntity mm && mm.isMaster() ? mm : null;
        if (m == null) throw new AssemblyException(Component.literal("巨型转管机炮还没成型（右键外壳看缺什么）"));
        GiantLayout lay = m.layout();
        GiantFrame f = lay.frame(m.getBlockPos());
        if (lay.adapterZ < 0 || !f.pos(0, GiantRules.ADAPTER_CY, lay.adapterZ).equals(pos))
            throw new AssemblyException(Component.literal("炮座接口不在这门炮的底面正中下面"));
        BlockState mount = level.getBlockState(pos.below(2));             // CBC skips silently when the axes differ
        if (mount.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                && mount.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() != lay.forward.getAxis())
            throw new AssemblyException(Component.literal("炮座朝向和炮管不在一条轴上：把炮座转 90° 再装"));
        List<BlockPos> world = new ArrayList<>();
        for (GiantCell c : lay.cells()) world.add(f.pos(c));
        List<BlockPos> mags = GiantMaster.magazine(level, f, lay);
        world.addAll(mags);
        this.anchor = pos;
        this.startPos = BlockPos.ZERO;
        this.initialOrientation = lay.forward;
        this.frontExtensionLength = 0;
        this.backExtensionLength = 0;
        getBlocks().clear();
        presentBlockEntities.clear();
        for (BlockPos wp : world) {
            BlockState state = level.getBlockState(wp);
            if (state.isAir()) continue;
            CompoundTag nbt = getBlockEntityNBT(level, wp);
            BlockPos local = wp.subtract(pos);
            getBlocks().put(local, new StructureBlockInfo(local, state, nbt));
            if (nbt != null) {
                BlockEntity be = BlockEntity.loadStatic(local, state, nbt);
                if (be != null) {
                    be.setLevel(level);
                    presentBlockEntities.put(local, be);
                }
            }
        }
        masterLocal = m.getBlockPos().subtract(pos);
        magazineLocal.clear();
        for (BlockPos p : mags) magazineLocal.add(p.subtract(pos));
        bounds = boundsOfBlocks();
        return true;
    }

    AABB boundsOfBlocks() {
        AABB bb = new AABB(BlockPos.ZERO);
        for (BlockPos p : getBlocks().keySet()) bb = bb.minmax(new AABB(p));
        return bb;
    }

    @Nullable
    GiantCasingBlockEntity master() {
        return presentBlockEntities.get(masterLocal) instanceof GiantCasingBlockEntity m && m.isMaster() ? m : null;
    }

    @Override
    public void tick(Level level, PitchOrientedContraptionEntity entity) {
        bounds = boundsOfBlocks();
        GiantCasingBlockEntity m = master();
        if (m == null) return;
        GiantFrame f = new GiantFrame(masterLocal, m.layout().forward);
        if (level.isClientSide) {
            m.prevAngle = m.angle;
            m.angle = GiantMaster.wrap(m.angle + m.rpm * 0.3f);
            int mask = m.loadedMask();                                    // a shell gone from a column = a round fired
            for (int s = 0; s < 8; s++)
                if ((prevMask >> s & 1) != 0 && (mask >> s & 1) == 0) m.recentShots.add(new long[]{level.getGameTime(), s});
            prevMask = mask;
            com.yourname.radaraddon.cannon.giant.client.GiantClientHooks.tick(level, f, m, entity);
            return;
        }
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        boolean trigger = firing || (burstRounds > 0 && burstTicks > 0);
        if (burstTicks > 0) burstTicks--;
        int before = m.shots;
        boolean changed = GiantMaster.step(m, f, trigger ? GiantRules.ROTOR_MAX_RPM : 0, trigger, new GiantMountHost(sl, entity, this));
        if (burstRounds > 0) burstRounds = Math.max(0, burstRounds - (m.shots - before));
        if (changed || Math.abs(m.rpm - sentRpm) > 1f || (sentRpm != 0 && m.rpm == 0) || m.trigger != m.sentTrigger || ++syncAge >= SYNC_TICKS
                || Float.isNaN(sentRpm)) {
            sentRpm = m.rpm;
            m.sentTrigger = m.trigger;
            syncAge = 0;
            sync(masterLocal, entity);
        }
    }

    /** Writes a block entity of the contraption back into its block info and to the clients that track it. */
    void sync(BlockPos local, PitchOrientedContraptionEntity entity) {
        BlockEntity be = presentBlockEntities.get(local);
        StructureBlockInfo info = getBlocks().get(local);
        if (be != null && info != null) BigCannonBlock.writeAndSyncSingleBlockData(be, info, entity, this);
    }

    @Override
    public void onRedstoneUpdate(ServerLevel level, PitchOrientedContraptionEntity entity, boolean togglePower, int firePower, ControlPitchContraption controller) {
        firing = firePower > 0;
        if (togglePower && firePower > 0) burst();
    }

    @Override
    public void fireShot(ServerLevel level, PitchOrientedContraptionEntity entity) {
        burst();
    }

    void burst() {
        burstRounds = BURST_ROUNDS;
        burstTicks = BURST_TICKS;
    }

    /**
     * TAOV reload (bread.cannon.MountReload, reached from the TAOV mixin by reflection): CBCMS standard shells into the carried
     * ammo boxes, one per free slot. Returns what is left; simulate changes nothing.
     */
    public ItemStack insertShells(PitchOrientedContraptionEntity entity, ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || !GiantShells.isShell(stack)) return stack;
        ItemStack left = stack.copy();
        for (BlockPos p : magazineLocal) {
            if (left.isEmpty()) break;
            if (!(presentBlockEntities.get(p) instanceof GiantAmmoBoxBlockEntity box)) continue;
            int free = GiantAmmoBoxBlockEntity.CAPACITY - box.count();
            if (free <= 0) continue;
            if (simulate) left.shrink(Math.min(free, left.getCount()));
            else if (box.insert(left, false) > 0) sync(p, entity);
        }
        return left;
    }

    @Override
    public float maximumDepression(ControlPitchContraption controller) {
        return 30f;
    }

    @Override
    public float maximumElevation(ControlPitchContraption controller) {
        return 85f;                         // CBC's yoke never touches the gun within +-85 (art validation.json)
    }

    @Override
    public float getWeightForStress() {
        return Math.max(1f, getBlocks().size() * 2.5f);
    }

    @Override
    public Vec3 getInteractionVec(PitchOrientedContraptionEntity poce) {
        return poce.toGlobalVector(Vec3.atCenterOf(masterLocal), 1f);
    }

    @Override
    public ICannonContraptionType getCannonType() {
        return CBCCannonContraptionTypes.BIG_CANNON;
    }

    @Override
    public ContraptionType getType() {
        return GiantContraptionTypes.MOUNTED_GIANT;
    }

    @Override
    public LazyOptional<IItemHandler> getItemStorage() {
        return LazyOptional.empty();
    }

    @Override
    public CompoundTag writeNBT(boolean spawnPacket) {
        CompoundTag tag = super.writeNBT(spawnPacket);
        tag.putLong("GiantMaster", masterLocal.asLong());
        ListTag mags = new ListTag();
        for (BlockPos p : magazineLocal) mags.add(LongTag.valueOf(p.asLong()));
        tag.put("GiantMagazine", mags);
        tag.putBoolean("GiantFiring", firing);
        return tag;
    }

    @Override
    public void readNBT(Level world, CompoundTag tag, boolean spawnData) {
        super.readNBT(world, tag, spawnData);
        masterLocal = BlockPos.of(tag.getLong("GiantMaster"));
        magazineLocal.clear();
        for (Tag t : tag.getList("GiantMagazine", Tag.TAG_LONG)) magazineLocal.add(BlockPos.of(((LongTag) t).getAsLong()));
        firing = tag.getBoolean("GiantFiring");
        bounds = boundsOfBlocks();
    }
}
