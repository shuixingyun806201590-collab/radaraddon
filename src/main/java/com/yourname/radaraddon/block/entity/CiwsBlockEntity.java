package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ActiveMissileSnap;
import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.aps.ApsMode;
import com.yourname.radaraddon.aps.CiwsVsTargeting;
import com.yourname.radaraddon.block.CiwsBlock;
import com.yourname.radaraddon.bread.BombFallAudio;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.energy.InsertOnlyEnergy;
import com.yourname.radaraddon.energy.RadarFeBuffer;
import com.yourname.radaraddon.firecontrol.FireControlShellTrace;
import com.yourname.radaraddon.menu.CiwsMenu;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 近防炮：平滑指向来袭弹，转管开火。命中用 hitscan（不注册面包 CIWStanshe，避免协议/实体表膨胀）。
 * 工作需持续 FE；每发消耗弹链（铁块+火药合成）。
 */
public class CiwsBlockEntity extends BlockEntity implements MenuProvider, CiwsTurretAnim {

    public static final String NBT_HITS = "radar_ciws_hits";
    private static final float MUZZLE = 6.0f;
    /** 方位约 160°/s、俯仰约 120°/s，跟踪/回正同一套恒定转速，不再指数爬行。 */
    private static final float SLEW_YAW = 8f;
    private static final float SLEW_PITCH = 6f;
    /** 丢目标后先停一下再回正，避免扫描空窗把炮拧回去。 */
    private static final int REST_HOLD_TICKS = 12;
    /** 面包仰角 sin ∈ [-0.5736, 0.9962] → MC pitch 约 +35°俯～-85°仰 */
    private static final float PITCH_MIN = -85f;
    private static final float PITCH_MAX = 35f;

    public static final int ENERGY_CAP = 240_000;
    /** CCA 交流发电机约 5000 FE/t，IO 要盖过其单次 push / 我们主动抽。 */
    public static final int ENERGY_MAX_IO = 16_384;
    public static final int ENERGY_STANDBY = 800;
    /** 锁定/跟踪与待机同档，避免把进来的 FE 抽光导致永远充不到开火阈值。 */
    public static final int ENERGY_TRACK = ENERGY_STANDBY;
    /** 开火约两台 CCA 交流发电机；内部缓冲仍可短时顶住。 */
    public static final int ENERGY_FIRE = 9_600;
    public static final int SLOT_IRON = 0;
    public static final int SLOT_POWDER = 1;
    public static final int ROUNDS_PER_BELT = 32;
    public static final int MAG_MAX = 256;
    /** 仍 1 tick 打 1 发，只是弹链按 3 发扣（画面不变）。 */
    public static final int AMMO_PER_SHOT = 3;
    public static final int DATA_COUNT = 12;

    private float yawDeg;
    private float pitchDeg;
    private boolean firing;
    private UUID assigned;
    private long assignedShipId;
    private boolean engageHostileVs;
    private ApsMode ecsMode = ApsMode.AUTO;
    private int ecsBeat;
    /** The current {@link #assigned} came from an ECS console (may be any indexed munition, not only missiles). */
    private boolean ecsAssigned;
    private int fireAge;
    /** 起转+开火整段约 3.46s，过后再播连续开火，禁止重播起转。 */
    private static final int FIRE_START_HOLD = 66;
    /** 连续开火 clip 约 3.63s，略重叠以免空窗。 */
    private static final int FIRE_LOOP_PERIOD = 70;
    private int fireSfxCool;
    private int syncCooldown;
    private int restHold;
    private float lastSentYaw;
    private float lastSentPitch;
    private UUID losUuid;
    private long losShipId;
    private long losUntil;
    private boolean losLast;

    /** 客户端插值 */
    private float renderYaw = Float.NaN;
    private float prevRenderYaw;
    private float renderPitch;
    private float prevRenderPitch;
    private float clientFireAge;
    private boolean lastFiring;
    /** 客户端曳光：同一 gameTime 只喷一次（BER 每帧都会走） */
    public long lastClientTracerGameTime = Long.MIN_VALUE;
    /** Client only: fake rounds of the renderer (aps.CiwsTracerBurst), and the synced distance to the current target (0 = none). */
    public com.yourname.radaraddon.aps.CiwsTracerBurst clientTracers;
    public float clientTargetDist;

    private int magazineRounds;
    private int lastDemand;
    private int lastDist10;
    private int beltFlash;
    private boolean redstoneHold;
    private int iffCode;

    private final RadarFeBuffer energy = new RadarFeBuffer(ENERGY_CAP, ENERGY_MAX_IO, ENERGY_CAP, this::setChanged);
    private final IEnergyStorage insertOnly = new InsertOnlyEnergy(energy);
    private final ItemStackHandler items = new CiwsItemHandler(this::setChanged);
    private LazyOptional<IEnergyStorage> energyOpt = LazyOptional.of(() -> insertOnly);
    private LazyOptional<ItemStackHandler> itemOpt = LazyOptional.of(() -> items);

    private final ContainerData dataAccess = new CiwsBlockData(this);

    int dataGet(int index) {
        return switch (index) {
            case 0 -> energy.getEnergyStored();
            case 1 -> ENERGY_CAP;
            case 2 -> magazineRounds;
            case 3 -> MAG_MAX;
            case 4 -> lastDemand;
            case 5 -> packStatus();
            case 6 -> Math.round(yawDeg * 10f);
            case 7 -> Math.round(pitchDeg * 10f);
            case 8 -> fireAge & 0xFFFF;
            case 9 -> lastDist10;
            case 10 -> engageHostileVs ? 1 : 0;
            case 11 -> iffCode;
            default -> 0;
        };
    }

    void dataSet(int index, int value) {
        switch (index) {
            case 0 -> energy.setStored(value);
            case 2 -> magazineRounds = Mth.clamp(value, 0, MAG_MAX);
            case 4 -> lastDemand = value;
            case 6 -> yawDeg = value / 10f;
            case 7 -> pitchDeg = value / 10f;
            case 8 -> fireAge = value & 0xFFFF;
            case 9 -> lastDist10 = value;
            default -> {
            }
        }
    }

    public CiwsBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.CIWS_ENTITY.get(), pos, state);
        this.yawDeg = restYaw(state);
        this.lastSentYaw = this.yawDeg;
    }

    public static boolean isIronLoad(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(Items.IRON_BLOCK);
    }

    public static boolean isPowderLoad(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(Items.GUNPOWDER);
    }

    public ItemStackHandler getItems() {
        return items;
    }

    public ContainerData containerData() {
        return dataAccess;
    }

    public UUID assignedThreat() {
        return assigned;
    }

    public boolean engageHostileVs() {
        return engageHostileVs;
    }

    public int iffCode() {
        return iffCode;
    }

    public void setIffCode(int code, long shipId) {
        this.iffCode = IffRegistry.clamp(code);
        setChanged();
        if (!(level instanceof ServerLevel sl)) return;
        long sid = shipId;
        if (sid == 0L && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            if (ship != null) sid = VS2ReflectionHelper.getShipId(ship);
        }
        if (sid != 0L) IffRegistry.setByPlayer(sl, sid, this.iffCode, "ciws@ship=" + sid, null);
        sync();
    }

    private void rebindIffRegistry() {
        if (!(level instanceof ServerLevel sl)) return;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
        if (id == 0L) return;
        int adopted = IffRegistry.adopt(sl, id, iffCode, "ciws@ship=" + id);
        if (adopted != iffCode) {
            iffCode = adopted;
            setChanged();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        rebindIffRegistry();
    }

    public void applyEcsVsPolicy(boolean engageHostileVs) {
        applyEcsVsPolicy(engageHostileVs, false);
    }

    /**
     * ECS policy per scan. {@code engageUnknownVs} ("近防打未知VS") lasts {@link #UNKNOWN_VS_HOLD} ticks after the last ECS scan
     * that set it: a gun the console no longer reaches falls back to TAOV-AI targets only.
     */
    public void applyEcsVsPolicy(boolean engageHostileVs, boolean engageUnknownVs) {
        this.engageHostileVs = engageHostileVs;
        this.unknownVsUntil = engageUnknownVs && level != null ? level.getGameTime() + UNKNOWN_VS_HOLD : 0L;
    }

    static final long UNKNOWN_VS_HOLD = 60L;
    private long unknownVsUntil;

    public boolean engageUnknownVs() {
        return level != null && level.getGameTime() < unknownVsUntil;
    }

    public void notifyEcs(ApsMode mode, UUID threatId) {
        this.ecsMode = mode == null ? ApsMode.OFF : mode;
        this.ecsBeat = 40;
        this.assigned = threatId;
        this.ecsAssigned = threatId != null;
        if (threatId != null) assignedShipId = 0L;
        setChanged();
    }

    /** ECS 不再占这座炮：下一拍回到本地自主选目标（ECS-2 E0：未绑天线/雷达失效不得压哑近防炮）。 */
    public void releaseEcs() {
        if (ecsBeat == 0 && !ecsAssigned) return;
        this.ecsBeat = 0;
        if (ecsAssigned) this.assigned = null;
        this.ecsAssigned = false;
        setChanged();
    }

    /** ECS 是否正占着这座炮（武器面板显示）。 */
    public boolean ecsHeld() {
        return ecsBeat > 0;
    }

    public float yawDeg() {
        return yawDeg;
    }

    public int magazineRounds() {
        return magazineRounds;
    }

    /** Bus above standby: the gun can track (ECS-2 weapon panel). */
    public boolean powered() {
        return energy.getEnergyStored() >= ENERGY_STANDBY;
    }

    public float yawRad(float partial) {
        return Mth.DEG_TO_RAD * Mth.rotLerp(partial, prevRenderYaw, renderYaw);
    }

    public float pitchRad(float partial) {
        return Mth.DEG_TO_RAD * Mth.lerp(partial, prevRenderPitch, renderPitch);
    }

    public boolean firing() {
        return firing;
    }

    public float fireAge(float partial) {
        return clientFireAge + (firing ? partial : 0f);
    }

    public long clientTracerGameTime() {
        return lastClientTracerGameTime;
    }

    public void setClientTracerGameTime(long t) {
        lastClientTracerGameTime = t;
    }

    @Override
    public com.yourname.radaraddon.aps.CiwsTracerBurst clientTracers() {
        return clientTracers;
    }

    @Override
    public void setClientTracers(com.yourname.radaraddon.aps.CiwsTracerBurst burst) {
        clientTracers = burst;
    }

    @Override
    public float clientTargetDist() {
        return clientTargetDist;
    }

    public void notifyPlayer(Player player) {
        String ecs = ecsBeat > 0 ? ecsMode.label() : "LOCAL";
        String st = firing ? "开火" : (assigned != null ? "跟踪" : "待机");
        int fe = energy.getEnergyStored();
        player.displayClientMessage(Component.literal(
                "§6近防炮 §f" + st + " §7ECS=" + ecs
                        + " §e" + fe + "FE §7弹链 " + magazineRounds), true);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.radaraddon.ciws");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new CiwsMenu(id, inv, worldPosition);
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(2.5, 3.0, 2.5);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, CiwsBlockEntity be) {
        if (level.isClientSide) {
            be.tickClient();
            return;
        }
        if (!(level instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (sl.getGameTime() % 80L == 0L) {
            be.rebindIffRegistry();
        }
        be.tickServer(sl, pos, state);
    }

    private void tickClient() {
        if (Float.isNaN(renderYaw)) {
            renderYaw = yawDeg;
            prevRenderYaw = yawDeg;
            renderPitch = pitchDeg;
            prevRenderPitch = pitchDeg;
        }
        prevRenderYaw = renderYaw;
        prevRenderPitch = renderPitch;
        renderYaw = slewYaw(renderYaw, yawDeg, SLEW_YAW);
        renderPitch = slewPitch(renderPitch, pitchDeg, SLEW_PITCH);
        if (firing) clientFireAge++;
        else clientFireAge = Math.max(0f, clientFireAge - 2f);
    }

    private void tickServer(ServerLevel level, BlockPos pos, BlockState state) {
        if (ecsBeat > 0) ecsBeat--;
        if (beltFlash > 0) beltFlash--;
        pullEnergyFromNeighbors(level);
        tryLoadBelt();

        redstoneHold = level.hasNeighborSignal(pos);
        boolean bus = energy.getEnergyStored() >= ENERGY_STANDBY;
        boolean wantFire = false;
        lastDemand = 0;
        if (redstoneHold || !bus) {
            assigned = null; ecsAssigned = false;
            assignedShipId = 0L;
            lastDist10 = 0;
            if (++restHold >= REST_HOLD_TICKS) {
                slewTo(restYaw(state), 0f);
            }
        } else {
            Entity threat = resolveThreat(level, pos);
            CiwsVsTargeting.Aim shipAim = threat == null ? resolveShipAim(level, pos) : null;
            int stored = energy.getEnergyStored();
            boolean trackOk = stored >= ENERGY_TRACK;
            boolean fireOk = stored >= ENERGY_FIRE && magazineRounds >= AMMO_PER_SHOT;
            if (threat != null && trackOk) {
                restHold = 0;
                lastDist10 = (int) Mth.clamp(threat.position().distanceTo(muzzleWorld(level, pos)) * 10.0, 0, 32000);
                wantFire = trackAndMaybeFire(level, pos, threat, fireOk);
                lastDemand = wantFire ? ENERGY_FIRE : ENERGY_TRACK;
            } else if (shipAim != null && trackOk) {
                restHold = 0;
                lastDist10 = (int) Mth.clamp(shipAim.dist() * 10.0, 0, 32000);
                wantFire = trackAndMaybeFireShip(level, pos, shipAim, fireOk);
                lastDemand = wantFire ? ENERGY_FIRE : ENERGY_TRACK;
            } else {
                lastDist10 = 0;
                if (++restHold >= REST_HOLD_TICKS) {
                    slewTo(restYaw(state), 0f);
                }
                lastDemand = ENERGY_STANDBY;
            }
            if (lastDemand > 0) {
                energy.extractEnergy(lastDemand, false);
            }
        }
        // 抽完立刻回灌：CCA 交流发电机只 push、锁定时若等下一拍再抽会被开火档吃光。
        pullEnergyFromNeighbors(level);
        boolean fireChanged = wantFire != lastFiring;
        lastFiring = wantFire;
        firing = wantFire;
        if (firing) fireAge++;
        else fireAge = 0;
        playFiringSounds(level, pos, fireChanged);
        if (syncCooldown > 0) syncCooldown--;
        boolean moving = Math.abs(Mth.wrapDegrees(yawDeg - lastSentYaw)) > 0.35f
                || Math.abs(pitchDeg - lastSentPitch) > 0.35f;
        if (fireChanged || (syncCooldown == 0 && (firing || moving || level.getGameTime() % 10 == 0))) {
            sync();
            syncCooldown = firing ? 4 : 2;
        }
    }

    private void playFiringSounds(ServerLevel level, BlockPos pos, boolean fireChanged) {
        Vec3 muzzle = muzzleWorld(level, pos);
        if (firing) {
            if (fireChanged) {
                float pitch = (float) Mth.nextDouble(level.random, 0.97, 1.03);
                level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        ModSounds.CIWS_FIRE.get(), SoundSource.BLOCKS, 1.25f, pitch);
                level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        ModSounds.CIWS_FIRE_FAR.get(), SoundSource.BLOCKS, 1.15f, pitch);
                fireSfxCool = FIRE_START_HOLD;
            } else if (fireSfxCool <= 0) {
                float pitch = (float) Mth.nextDouble(level.random, 0.98, 1.02);
                level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        ModSounds.CIWS_FIRE_LOOP.get(), SoundSource.BLOCKS, 1.2f, pitch);
                level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        ModSounds.CIWS_FIRE_LOOP_FAR.get(), SoundSource.BLOCKS, 1.1f, pitch);
                fireSfxCool = FIRE_LOOP_PERIOD;
            } else {
                fireSfxCool--;
            }
        } else {
            if (fireChanged) {
                level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                        ModSounds.CIWS_SPINDOWN.get(), SoundSource.BLOCKS, 1.2f, 1.0f);
            }
            fireSfxCool = 0;
        }
    }

    private void tryLoadBelt() {
        while (magazineRounds + ROUNDS_PER_BELT <= MAG_MAX) {
            ItemStack iron = items.getStackInSlot(SLOT_IRON);
            ItemStack powder = items.getStackInSlot(SLOT_POWDER);
            if (!isIronLoad(iron) || iron.getCount() < 1) break;
            if (!isPowderLoad(powder) || powder.getCount() < 1) break;
            iron.shrink(1);
            powder.shrink(1);
            items.setStackInSlot(SLOT_IRON, iron);
            items.setStackInSlot(SLOT_POWDER, powder);
            magazineRounds += ROUNDS_PER_BELT;
            beltFlash = 8;
            setChanged();
        }
    }

    private boolean consumeShot() {
        if (magazineRounds < AMMO_PER_SHOT) tryLoadBelt();
        if (magazineRounds < AMMO_PER_SHOT) return false;
        magazineRounds -= AMMO_PER_SHOT;
        setChanged();
        return true;
    }

    private int packStatus() {
        int s = 0;
        if (firing) s |= 1;
        if (energy.getEnergyStored() >= ENERGY_STANDBY) s |= 2;
        if (energy.getEnergyStored() >= ENERGY_FIRE) s |= 4;
        if (magazineRounds > 0) s |= 8;
        if (redstoneHold) s |= 16;
        if (assigned != null || assignedShipId != 0L) s |= 32;
        s |= (ecsMode.ordinal() & 7) << 6;
        if (beltFlash > 0) s |= 512;
        if (ecsBeat == 0 && assigned == null && assignedShipId == 0L && (s & 2) != 0) s |= 1024;
        if (engageHostileVs) s |= 2048;
        return s;
    }

    /**
     * CCA 交流发电机只在自己 firstTick 缓存邻居 FE；后放的近防炮永远吃不到它的 push。
     * 每 tick 从邻接 IEnergyStorage 抽，兼容 alternator / 接线器 / 蓄电池。
     */
    private void pullEnergyFromNeighbors(ServerLevel sl) {
        int room = energy.getMaxEnergyStored() - energy.getEnergyStored();
        if (room <= 0) return;
        for (Direction d : Direction.values()) {
            room = energy.getMaxEnergyStored() - energy.getEnergyStored();
            if (room <= 0) return;
            BlockEntity n = ExistingBlockEntities.get(sl, worldPosition.relative(d));
            if (n == null || n instanceof CiwsBlockEntity) continue;
            IEnergyStorage src = n.getCapability(ForgeCapabilities.ENERGY, d.getOpposite()).orElse(null);
            if (src == null) {
                src = n.getCapability(ForgeCapabilities.ENERGY, null).orElse(null);
            }
            if (src == null || !src.canExtract()) continue;
            int want = Math.min(ENERGY_MAX_IO, room);
            int sim = src.extractEnergy(want, true);
            if (sim <= 0) continue;
            int take = energy.receiveEnergy(sim, true);
            if (take <= 0) continue;
            int got = src.extractEnergy(take, false);
            if (got > 0) energy.receiveEnergy(got, false);
        }
    }

    public void dropContents(Level level, BlockPos pos) {
        if (level == null || pos == null) return;
        for (int i = 0; i < items.getSlots(); i++) {
            ItemStack s = items.getStackInSlot(i);
            if (!s.isEmpty()) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), s);
                items.setStackInSlot(i, ItemStack.EMPTY);
            }
        }
    }

    private Entity resolveThreat(ServerLevel level, BlockPos pos) {
        if (assigned != null) {
            Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, assigned);
            if (isUsableThreat(level, pos, e)) return e;
            assigned = null; ecsAssigned = false;
        }
        if (ecsBeat > 0) return null;
        Vec3 muzzle = muzzleWorld(level, pos);
        List<ActiveMissileSnap> hits = new ArrayList<>(ActiveMissileIndex.query(level, muzzle, CombatRangeConfig.CIWS_RANGE));
        if (hits.size() > 24) {
            hits.sort(Comparator.comparingDouble(s -> s.pos().distanceToSqr(muzzle)));
            hits = hits.subList(0, 24);
        }
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        for (var entry : hits) {
            Entity e = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, entry.id());
            if (!isUsableThreat(level, pos, e)) continue;
            double dist = e.position().distanceTo(muzzle);
            Vec3 toMuzzle = muzzle.subtract(e.position());
            double closing = 0.0;
            Vec3 vel = e.getDeltaMovement();
            if (vel.lengthSqr() > 1.0e-8 && toMuzzle.lengthSqr() > 1.0e-8) {
                closing = vel.normalize().dot(toMuzzle.normalize());
            }
            double score = dist - closing * 80.0;
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        if (best != null) { assigned = best.getUUID(); ecsAssigned = false; }
        return best;
    }

    private CiwsVsTargeting.Aim resolveShipAim(ServerLevel level, BlockPos pos) {
        Vec3 muzzle = muzzleWorld(level, pos);
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        long ownId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        CiwsVsTargeting.Aim aim = CiwsVsTargeting.pick(level, muzzle, ownId, assignedShipId, engageHostileVs, this.iffCode, engageUnknownVs());
        assignedShipId = aim != null ? aim.shipId() : 0L;
        return aim;
    }

    private boolean isUsableThreat(ServerLevel level, BlockPos pos, Entity e) {
        if (e == null || !e.isAlive()) return false;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        Vec3 muzzle = muzzleWorld(level, pos);
        // IFF-1: the gun's own code is the station code (ground guns have no hull code); the shared rule compares the launcher.
        if (IncomingMunitionFilter.ignoreForWarnAndAps(level, shipId, muzzle, e, this.iffCode)) return false;
        if (IncomingMunitionFilter.matchesMunitionIff(e, this.iffCode)) return false;
        boolean ecsMunition = ecsAssigned && e.getUUID().equals(assigned)
                && com.yourname.radaraddon.combat.RwrScan.isMunition(e);
        if (!ApsInterceptorGuidance.isValidThreat(e) && !FireControlShellTrace.isCiwsCannonShell(e) && !ecsMunition) {
            return false;
        }
        return e.position().distanceTo(muzzle) <= CombatRangeConfig.CIWS_RANGE + 8;
    }

    private boolean trackAndMaybeFire(ServerLevel level, BlockPos pos, Entity threat, boolean allowFire) {
        Vec3 muzzleW = muzzleWorld(level, pos);
        Vec3 aimW = leadPoint(muzzleW, threat);
        Vec3 aimLocal = toShipyard(level, pos, aimW);
        Vec3 muzzleLocal = toShipyard(level, pos, muzzleW);
        Vec3 dir = aimLocal.subtract(muzzleLocal);
        double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        if (horiz < 1e-4 && Math.abs(dir.y) < 1e-4) return false;
        float targetYaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
        float targetPitch = (float) (Mth.atan2(-dir.y, horiz) * (180.0 / Math.PI));
        targetPitch = Mth.clamp(targetPitch, PITCH_MIN, PITCH_MAX);
        slewTo(targetYaw, targetPitch);

        float elevSin = (float) (dir.y / Math.max(1e-4, dir.length()));
        if (elevSin > 0.9994f || elevSin < -0.64f) return false;
        if (Math.abs(Mth.wrapDegrees(targetYaw - yawDeg)) > 6.5f) return false;
        if (Math.abs(targetPitch - pitchDeg) > 6.5f) return false;
        if (!losClear(level, muzzleW, aimW, threat.getUUID(), 0L, false)) return false;
        if (!allowFire) return false;

        return fireRound(level, muzzleW, aimW, threat);
    }

    private boolean trackAndMaybeFireShip(ServerLevel level, BlockPos pos, CiwsVsTargeting.Aim threat,
                                          boolean allowFire) {
        Vec3 muzzleW = muzzleWorld(level, pos);
        Vec3 aimW = leadPoint(muzzleW, threat.pos(), threat.velTick());
        Vec3 aimLocal = toShipyard(level, pos, aimW);
        Vec3 muzzleLocal = toShipyard(level, pos, muzzleW);
        Vec3 dir = aimLocal.subtract(muzzleLocal);
        double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        if (horiz < 1e-4 && Math.abs(dir.y) < 1e-4) return false;
        float targetYaw = (float) (Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI));
        float targetPitch = (float) (Mth.atan2(-dir.y, horiz) * (180.0 / Math.PI));
        targetPitch = Mth.clamp(targetPitch, PITCH_MIN, PITCH_MAX);
        slewTo(targetYaw, targetPitch);

        float elevSin = (float) (dir.y / Math.max(1e-4, dir.length()));
        if (elevSin > 0.9998f) return false;
        if (elevSin < -0.82f) return false;
        if (Math.abs(Mth.wrapDegrees(targetYaw - yawDeg)) > 16f) return false;
        if (Math.abs(targetPitch - pitchDeg) > 16f) return false;
        if (!losClear(level, muzzleW, threat.pos(), null, threat.shipId(), true)) return false;
        if (!allowFire) return false;

        return fireRoundShip(level, muzzleW, aimW, threat);
    }

    private boolean fireRound(ServerLevel level, Vec3 muzzle, Vec3 aim, Entity threat) {
        if (aim.subtract(muzzle).lengthSqr() < 1e-8) return false;
        if (!consumeShot()) return false;
        // 曳光由客户端 CiwsBlockEntityRenderer 画；服务端按玩家循环 sendParticles 会在饱和交战时把 tick 打穿
        var spark = MianbaosModernwarfareModParticleTypes.SPARK.get();
        if (spark != null) {
            level.sendParticles(spark, muzzle.x, muzzle.y, muzzle.z, 2, 0.12, 0.12, 0.12, 0.04);
        }
        level.sendParticles(ParticleTypes.POOF, muzzle.x, muzzle.y, muzzle.z, 1, 0.08, 0.08, 0.08, 0.02);

        double dist = threat.position().distanceTo(muzzle);
        boolean bomb = isBombThreat(threat);
        boolean shell = FireControlShellTrace.isCiwsCannonShell(threat);
        int need = bomb ? CombatRangeConfig.CIWS_HITS_BOMB
                : (shell ? CombatRangeConfig.CIWS_HITS_SHELL : CombatRangeConfig.CIWS_HITS_MISSILE);
        float pk = Mth.clamp((float) (0.88 - dist / CombatRangeConfig.CIWS_RANGE * 0.62), 0.18f, 0.9f);
        if (bomb) pk *= CombatRangeConfig.CIWS_PK_BOMB_SCALE;
        if (level.random.nextFloat() > pk) return true;
        int hits = threat.getPersistentData().getInt(NBT_HITS) + 1;
        threat.getPersistentData().putInt(NBT_HITS, hits);
        if (hits < need) return true;
        Vec3 p = threat.position();
        if (spark != null) {
            level.sendParticles(spark, p.x, p.y, p.z, 6, 0.3, 0.3, 0.3, 0.08);
        }
        level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 4, 0.25, 0.25, 0.25, 0.02);
        level.sendParticles(ParticleTypes.EXPLOSION, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        level.playSound(null, BlockPos.containing(p), net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,
                SoundSource.BLOCKS, 2.4f, 1.15f);
        com.yourname.radaraddon.aps.ApsDiagLog.event(level, worldPosition, "FIRE",
                "CIWS kill tgt=" + threat.getUUID() + " hits=" + hits);
        com.yourname.radaraddon.ecs2.EcsHitReceipts.record(level.dimension().location().toString(), threat.getUUID(),
                com.yourname.radaraddon.ecs2.EcsShooterKind.CIWS, 0, level.getGameTime());
        ActiveMissileIndex.remove(level, threat.getUUID());
        MissileChaseChunkSupport.notifyDestroyed(level, threat.getId());
        threat.discard();
        assigned = null; ecsAssigned = false;
        return true;
    }

    private boolean fireRoundShip(ServerLevel level, Vec3 muzzle, Vec3 aim, CiwsVsTargeting.Aim threat) {
        if (aim.subtract(muzzle).lengthSqr() < 1e-8) return false;
        if (!consumeShot()) return false;
        var spark = MianbaosModernwarfareModParticleTypes.SPARK.get();
        if (spark != null) {
            level.sendParticles(spark, muzzle.x, muzzle.y, muzzle.z, 2, 0.12, 0.12, 0.12, 0.04);
        }
        level.sendParticles(ParticleTypes.POOF, muzzle.x, muzzle.y, muzzle.z, 1, 0.08, 0.08, 0.08, 0.02);
        double dist = threat.dist();
        float pk = Mth.clamp((float) (0.92 - dist / CombatRangeConfig.CIWS_AIR_RANGE * 0.28), 0.58f, 0.95f);
        if (!threat.aircraft()) pk *= 0.85f;
        if (level.random.nextFloat() > pk) return true;
        Vec3 p = threat.pos();
        if (spark != null) {
            level.sendParticles(spark, p.x, p.y, p.z, 4, 0.25, 0.25, 0.25, 0.08);
        }
        level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 3, 0.2, 0.2, 0.2, 0.02);
        CiwsVsTargeting.applyHit(level, muzzle, p, threat.shipId(), threat.aircraft());
        return true;
    }

    private static boolean isBombThreat(Entity e) {
        if (BombFallAudio.isBombClass(e)) return true;
        if (e == null) return false;
        String n = (e.getType().toShortString() + " " + e.getClass().getSimpleName()).toLowerCase();
        return (n.contains("bomb") || n.contains("jdam") || n.contains("highresistance"))
                && !n.contains("cruise");
    }

    private static Vec3 leadPoint(Vec3 muzzle, Entity threat) {
        Vec3 tgt = threat.position().add(0, threat.getBbHeight() * 0.5, 0);
        return leadPoint(muzzle, tgt, threat.getDeltaMovement());
    }

    private static Vec3 leadPoint(Vec3 muzzle, Vec3 tgt, Vec3 vel) {
        Vec3 rel = tgt.subtract(muzzle);
        double t = interceptTime(rel, vel, MUZZLE);
        return tgt.add(vel.scale(t));
    }

    private static double interceptTime(Vec3 rel, Vec3 vel, double muzzle) {
        double a = vel.lengthSqr() - muzzle * muzzle;
        double b = 2.0 * rel.dot(vel);
        double c = rel.lengthSqr();
        if (Math.abs(a) < 1e-6) {
            if (Math.abs(b) < 1e-6) return 0;
            double t = -c / b;
            return t > 0 ? t : 0;
        }
        double disc = b * b - 4 * a * c;
        if (disc < 0) return 0;
        double s = Math.sqrt(disc);
        double t1 = (-b + s) / (2 * a);
        double t2 = (-b - s) / (2 * a);
        double t = Double.POSITIVE_INFINITY;
        if (t1 > 0.05) t = t1;
        if (t2 > 0.05 && t2 < t) t = t2;
        return Double.isFinite(t) ? t : 0;
    }

    private boolean losClear(ServerLevel level, Vec3 from, Vec3 to, UUID threatUuid, long shipId, boolean vsShip) {
        long now = level.getGameTime();
        boolean same = vsShip
                ? (shipId != 0L && shipId == losShipId)
                : (threatUuid != null && threatUuid.equals(losUuid));
        if (same && now < losUntil) return losLast;
        boolean ok;
        if (vsShip) {
            Object own = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
            long ownId = own != null ? VS2ReflectionHelper.getShipId(own) : 0L;
            ok = CiwsVsTargeting.clearLos(level, from, to, ownId, shipId);
        } else {
            WorldShipRayHit hit = WorldShipRayClip.clipWorld(level, from, to);
            ok = hit.miss() || hit.location().distanceToSqr(to) < 2.25;
        }
        losUuid = vsShip ? null : threatUuid;
        losShipId = vsShip ? shipId : 0L;
        losUntil = now + 4;
        losLast = ok;
        return ok;
    }

    private static Vec3 muzzleWorld(ServerLevel level, BlockPos pos) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5);
            if (w != null) return w;
        }
        return VsShipCache.getBlockWorldPos(level, pos).add(0, 1.0, 0);
    }

    private static Vec3 toShipyard(ServerLevel level, BlockPos pos, Vec3 world) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship != null) {
            Vec3 y = VS2ReflectionHelper.worldPosToShipyard(ship, world.x, world.y, world.z);
            if (y != null) return y;
        }
        return world;
    }

    public static float restYaw(BlockState state) {
        if (state == null || !state.hasProperty(CiwsBlock.FACING)) return 180f;
        Direction d = state.getValue(CiwsBlock.FACING);
        return switch (d) {
            case SOUTH -> 0f;
            case WEST -> 90f;
            case EAST -> -90f;
            default -> 180f;
        };
    }

    private void slewTo(float targetYaw, float targetPitch) {
        yawDeg = slewYaw(yawDeg, targetYaw, SLEW_YAW);
        pitchDeg = slewPitch(pitchDeg, Mth.clamp(targetPitch, PITCH_MIN, PITCH_MAX), SLEW_PITCH);
    }

    private static float slewYaw(float current, float target, float maxStep) {
        float d = Mth.wrapDegrees(target - current);
        if (Math.abs(d) <= maxStep) return Mth.wrapDegrees(target);
        return Mth.wrapDegrees(current + Math.signum(d) * maxStep);
    }

    private static float slewPitch(float current, float target, float maxStep) {
        float d = target - current;
        if (Math.abs(d) <= maxStep) return target;
        return current + Math.signum(d) * maxStep;
    }

    private void sync() {
        lastSentYaw = yawDeg;
        lastSentPitch = pitchDeg;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        energyOpt.invalidate();
        itemOpt.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        energyOpt = LazyOptional.of(() -> insertOnly);
        itemOpt = LazyOptional.of(() -> items);
    }

    @Override
    public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ENERGY) {
            if (!energyOpt.isPresent()) energyOpt = LazyOptional.of(() -> insertOnly);
            return energyOpt.cast();
        }
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            if (!itemOpt.isPresent()) itemOpt = LazyOptional.of(() -> items);
            return itemOpt.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putFloat("Yaw", yawDeg);
        tag.putFloat("Pitch", pitchDeg);
        tag.putBoolean("Fire", firing);
        tag.putInt("fe", energy.getEnergyStored());
        tag.putInt("Mag", magazineRounds);
        tag.putInt("iff_code", iffCode);
        tag.put("inv", items.serializeNBT());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("Yaw")) yawDeg = tag.getFloat("Yaw");
        if (tag.contains("Pitch")) pitchDeg = tag.getFloat("Pitch");
        firing = tag.contains("Fire") && tag.getBoolean("Fire");
        energy.setStored(tag.getInt("fe"));
        magazineRounds = Mth.clamp(tag.getInt("Mag"), 0, MAG_MAX);
        if (tag.contains("iff_code")) iffCode = IffRegistry.clamp(tag.getInt("iff_code"));
        if (tag.contains("inv")) items.deserializeNBT(tag.getCompound("inv"));
        if (tag.contains("TgtD")) clientTargetDist = tag.getFloat("TgtD");
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putFloat("Yaw", yawDeg);
        tag.putFloat("Pitch", pitchDeg);
        tag.putBoolean("Fire", firing);
        tag.putInt("fe", energy.getEnergyStored());
        tag.putInt("Mag", magazineRounds);
        tag.putInt("iff_code", iffCode);
        // client sync only (not saved): where the fake rounds of the renderer end
        tag.putFloat("TgtD", lastDist10 / 10f);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
