package com.yourname.radaraddon.munition;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.block.AntiairmissilelauncherleftBlock;
import com.yourname.radaraddon.bread.block.AntiairmissilelauncherrightBlock;
import com.yourname.radaraddon.bread.cannon.AaLauncherAmmo;
import com.yourname.radaraddon.bread.cannon.AntiairLauncherTriad;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.bread.cannon.MountedAntiairLauncherContraption;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.ordnance.OrdinanceTelFcr;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.fleet.FleetLauncherKind;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 挂架 10s 装填、防空待发管、垂发燃油。状态写 BE ForgeData，内存表给组装件/扫描用。
 */
public final class MunitionLoad {

    public static final int RACK_ARM_TICKS = 200;
    public static final int ROCKET_SHOT_TICKS = 10;
    public static final int AA_CD_TICKS = 120;
    public static final int AA_STEP_TICKS = 30;
    public static final int VLS_FULL_TICKS = 600;
    public static final int FUEL_MILLI_MAX = 100_000;
    public static final int AA_WATCH_CAP = 256;

    public static final String ARM_UNTIL = "radar_arm_until";
    public static final String ARM_START = "radar_arm_start";
    public static final String AA_READY = "radar_aa_ready";
    public static final String AA_CD = "radar_aa_cd_until";
    public static final String AA_NEXT = "radar_aa_next";
    public static final String VLS_MILLI = "radar_vls_fuel_milli";
    public static final String VLS_HAS = "radar_vls_fuel_set";

    private MunitionLoad() {}

    private static final Map<MunitionLoadWatchKey, CompoundTag> MEM = new ConcurrentHashMap<>();
    private static final Map<Integer, Set<BlockPos>> AA_WATCH = new ConcurrentHashMap<>();

    public static int aaCap(BlockState state) {
        if (state == null) return 4;
        Block b = state.getBlock();
        if (b instanceof AntiairmissilelauncherleftBlock || b instanceof AntiairmissilelauncherrightBlock) {
            return 2;
        }
        return 4;
    }

    public static boolean isVlsKind(int kind) {
        int k = kind & 0xFF;
        return k == 10 || k == 11 || k == 12;
    }

    public static boolean isAaKind(int kind) {
        return (kind & 0xFF) == 21;
    }

    public static int rangeOfFuelPct(int pct) {
        return rangeOfFuelPct(10, pct);
    }

    public static int rangeOfFuelPct(int kind, int pct) {
        pct = Mth.clamp(pct, 0, 100);
        return Math.round(CombatRangeConfig.vlsFullFly(kind) * (pct / 100f));
    }

    public static MunitionLoadHud hud(LevelAccessor level, BlockPos pos, byte kind, int count) {
        if (level == null || pos == null) return MunitionLoadHud.NONE;
        var sam=samAt(level,pos);
        if(sam!=null)return new MunitionLoadHud((byte)100,(byte)(sam.busy()?0:sam.ammo()),(byte)sam.kind().cells,(byte)(sam.busy()||sam.ammo()==0?0:100),(byte)100);
        int k = kind & 0xFF;
        CompoundTag data = dataOf(level, pos);
        long now = level instanceof Level lv ? lv.getGameTime() : 0L;
        if (isVlsKind(k)) {
            int milli = vlsMilli(data, true);
            int pct = milliToPct(milli);
            return new MunitionLoadHud((byte) 100, (byte) (pct > 0 ? 1 : 0), (byte) 1, (byte) pct, (byte) 100);
        }
        if (k == LaserPodRackScan.KIND_ORDINANCE) {
            int pct = com.yourname.radaraddon.ordnance.OrdinanceBuild.fuelPctAtCore(level, pos);
            net.minecraft.world.level.block.entity.BlockEntity at = null;
            if (level instanceof Level lv) {
                at = com.yourname.radaraddon.world.ExistingBlockEntities.get(lv, pos);
            }
            if (at instanceof com.yourname.radaraddon.ordnance.OrdinanceTankBlockEntity tank) {
                pct = milliToPct(tank.milli());
                if (!tank.needsFuel() && tank.dieselQuota() <= 0) pct = 100;
            }
            return new MunitionLoadHud((byte) 100, (byte) (pct >= 100 ? 1 : 0), (byte) 1, (byte) Mth.clamp(pct, 0, 100), (byte) 100);
        }
        if (isAaKind(k)) {
            if (level instanceof Level lv) {
                MunitionLoadHud mount = hudMountedAa(lv, pos);
                if (mount != null) return mount;
            }
            int ammo = Math.max(count, ammoOf(level, pos, data));
            int cap = aaCap(level instanceof Level lv ? ExistingBlockEntities.blockState(lv, pos) : null);
            int ready = aaReady(data, ammo);
            return new MunitionLoadHud((byte) 100, (byte) Mth.clamp(ready, 0, 127), (byte) Mth.clamp(cap, 0, 127),
                    (byte) -1, (byte) -1);
        }
        if (LaserPodRackScan.isLineChargeKind(kind)) {
            // UR-77 bay: ready whenever loaded (no arming timer; LOADED is block state).
            int ammo = Math.max(0, count);
            return new MunitionLoadHud((byte) 100, (byte) (ammo > 0 ? 1 : 0), (byte) 1, (byte) -1, (byte) -1);
        }
        if (LaserPodRackScan.isDecoyKind(kind)) {
            int ammo = Math.max(0, count);
            return new MunitionLoadHud((byte) 100, (byte) (ammo > 0 ? 1 : 0), (byte) 1, (byte) -1, (byte) -1);
        }
        if (kind == LaserPodRackScan.KIND_VIKHR || kind == LaserPodRackScan.KIND_LMUR_QUAD) {
            int cap = kind == LaserPodRackScan.KIND_LMUR_QUAD ? 4 : FleetLauncherKind.VIKHR_APU6.cells;
            int pct = armingPct(data, now);
            int ready = pct >= 100 ? Mth.clamp(count, 0, cap) : 0;
            return new MunitionLoadHud((byte) pct, (byte) ready, (byte) cap, (byte) -1, (byte) -1);
        }
        if (RocketpodOps.isRocketKind(kind)) {
            int ammo = Math.max(0, count);
            int cap = (kind & 0xFF) == RocketpodOps.KIND_MEDIUM ? RocketpodOps.MEDIUM_FULL : RocketpodOps.LIGHT_FULL;
            int pct = armingPct(data, now);
            int ready = pct >= 100 ? ammo : 0;
            return new MunitionLoadHud((byte) pct,
                    (byte) Mth.clamp(ready, 0, 127),
                    (byte) Mth.clamp(cap, 0, 127),
                    (byte) -1, (byte) -1);
        }
        if (count <= 0) {
            LaserPodRackScan.Slot slot = slotAt(level, pos);
            if (slot == null || !slot.loaded()) {
                return new MunitionLoadHud((byte) 100, (byte) 0, (byte) 0, (byte) -1, (byte) -1);
            }
        }
        int pct = armingPct(data, now);
        return new MunitionLoadHud((byte) pct, (byte) (pct >= 100 ? 1 : 0), (byte) 1, (byte) -1, (byte) -1);
    }

    @Nullable
    private static MunitionLoadHud hudMountedAa(Level level, BlockPos pos) {
        BlockEntity be = beOf(level, pos);
        var poce = CannonScopeAim.contraptionOf(be);
        if (poce == null) poce = OrdinanceTelFcr.firstAa(be);
        if (poce == null || !(poce.getContraption() instanceof MountedAntiairLauncherContraption aa)) {
            return null;
        }
        int ready = 0;
        int tubes = 0;
        for (BlockEntity launcher : aa.presentBlockEntities.values()) {
            if (!AntiairLauncherTriad.isLauncherBe(launcher)) continue;
            int ammo = AaLauncherAmmo.ammoCount(launcher);
            ready += aaReady(launcher.getPersistentData(), ammo);
            tubes += aaCap(launcher.getBlockState());
        }
        return new MunitionLoadHud((byte) 100, (byte) Mth.clamp(ready, 0, 127), (byte) Mth.clamp(Math.max(tubes, 1), 0, 127),
                (byte) -1, (byte) -1);
    }

    public static boolean aaReadyToFire(@Nullable BlockEntity be) {
        if (be == null) return false;
        CompoundTag data = be.getPersistentData();
        int ammo = AaLauncherAmmo.ammoCount(be);
        return aaReady(data, ammo) >= 1;
    }

    public static boolean canFire(LevelAccessor level, BlockPos pos) {
        if (level == null || pos == null) return false;
        LaserPodRackScan.Slot slot = slotAt(level, pos);
        if (slot == null || !slot.loaded()) return false;
        return hud(level, pos, slot.kind(), slot.count()).fireReady(slot.kind(), true);
    }

    public static boolean canFireBe(@Nullable BlockEntity be, BlockPos worldPos) {
        if (be == null) return false;
        if(be instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity sam&&sam.kind().sam())return !sam.busy()&&sam.ammo()>0;
        Level lv = be.getLevel();
        BlockPos p = worldPos != null ? worldPos : be.getBlockPos();
        if (lv == null) return false;
        LaserPodRackScan.Slot slot = LaserPodRackScan.classify(be.getBlockState(), p, be);
        if (slot == null || !slot.loaded()) return false;
        return hud(lv, p, slot.kind(), slot.count()).fireReady(slot.kind(), true);
    }

    public static String denyReason(LevelAccessor level, BlockPos pos) {
        return denyReason(level, pos, null);
    }

    /** {@code known} 来自清单扫描：组装挂架世界格已空气，不能再只按世界格判空。 */
    public static String denyReason(LevelAccessor level, BlockPos pos, @Nullable LaserPodRackScan.Slot known) {
        if (level == null || pos == null) return "§c武器不可用";
        var sam=samAt(level,pos);
        if(sam!=null)return sam.busy()?"§e发射程序运行中":sam.ammo()==0?"§c发射筒为空":null;
        LaserPodRackScan.Slot slot = (known != null && known.loaded()) ? known : slotAt(level, pos);
        if (slot == null || !slot.loaded()) return "§c挂架为空";
        MunitionLoadHud h = hud(level, pos, slot.kind(), slot.count());
        if (h.fireReady(slot.kind(), true)) return null;
        int k = slot.kind() & 0xFF;
        if (isVlsKind(k)) return "§e垂发未注油";
        if (k == LaserPodRackScan.KIND_ORDINANCE) return "§eWAIT FUEL";
        if (isAaKind(k)) return "§e防空待发中";
        if (LaserPodRackScan.isDecoyKind(slot.kind())) return "§c热诱弹已空";
        return "§e装填中 " + (h.armingPct() & 0xFF) + "%";
    }

    @Nullable
    private static LaserPodRackScan.Slot slotAt(LevelAccessor level, BlockPos pos) {
        BlockState st = level instanceof Level lv ? ExistingBlockEntities.blockState(lv, pos) : null;
        BlockEntity be = beOf(level, pos);
        // On a VS hull the medium pod's rounds live in its block entity. The general lookup
        // omits shipyard positions. Read only the block entity in this already resident chunk.
        if (be == null && st != null && (RocketpodOps.isMedium(st.getBlock())
                || com.yourname.radaraddon.bread.cannon.CountermeasureLauncherOps.isLauncher(st.getBlock()))
                && level instanceof Level lv)
            be = ExistingBlockEntities.get(lv, pos);
        LaserPodRackScan.Slot slot = LaserPodRackScan.classify(st, pos, be);
        if (slot != null) return slot;
        if (level instanceof Level lv) {
            slot = ContraptionRackAccess.classifyAt(lv, pos);
            if (slot != null) return slot;
        }
        be = beOf(level, pos);
        if (be == null) return null;
        return LaserPodRackScan.classify(be.getBlockState(), pos, be);
    }

    private static com.yourname.radaraddon.fleet.FleetLauncherBlockEntity samAt(LevelAccessor level,BlockPos pos){
        if(!(level instanceof Level lv)||pos==null||!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(lv))return null;
        BlockEntity be=ExistingBlockEntities.get(lv,pos);
        if(!(be instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity))be=ContraptionRackAccess.blockEntityAt(lv,pos);
        return be instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity sam&&sam.intact()&&sam.kind().sam()?sam:null; // intact: a launcher entity left under another block crashed the pod tick (KH38, 10-25)
    }

    /** Any intact fleet launcher at a world or structure rack position (FCR weapon row cell picture, FCR-W1). */
    @Nullable
    public static com.yourname.radaraddon.fleet.FleetLauncherBlockEntity fleetAt(LevelAccessor level,BlockPos pos){
        if(!(level instanceof Level lv)||pos==null||!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(lv))return null;
        BlockEntity be=ExistingBlockEntities.get(lv,pos);
        if(!(be instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity))be=ContraptionRackAccess.blockEntityAt(lv,pos);
        return be instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity f&&f.intact()?f:null; // intact: a launcher entity left under another block crashed the pod tick (KH38, 10-25)
    }

    public static void onInserted(LevelAccessor level, BlockPos pos) {
        if(samAt(level,pos)!=null)return; // Sealed SAM rounds carry their own fuel; no legacy VLS filling stage.
        if (level == null || pos == null || (level instanceof Level lv && lv.isClientSide)) return;
        BlockEntity be = beOf(level, pos);
        BlockState st = level instanceof Level lv ? lv.getBlockState(pos) : (be != null ? be.getBlockState() : null);
        // A mounted rack's original position is air. Use its newly fitted entity for the arming clock.
        if (st != null && st.isAir() && be != null
                && be.getBlockState().getBlock() instanceof com.yourname.radaraddon.bread.block.Lmur305RackBlock)
            st = be.getBlockState();
        LaserPodRackScan.Slot slot = LaserPodRackScan.classify(st, pos, be);
        if (slot == null) return;
        if (LaserPodRackScan.isLmurKind(slot.kind()) && be == null && level instanceof Level lv)
            be = ExistingBlockEntities.get(lv, pos);
        CompoundTag data = writable(level, pos, be);
        long now = level instanceof Level lv ? lv.getGameTime() : 0L;
        int k = slot.kind() & 0xFF;
        if (isVlsKind(k)) {
            data.putBoolean(VLS_HAS, true);
            data.putInt(VLS_MILLI, 0);
            flush(level, pos, be);
            return;
        }
        if (LaserPodRackScan.isDecoyKind(slot.kind())) {
            return;
        }
        if (isAaKind(k)) {
            if (be != null) {
                onAaInsertedAt(be, pos, data, now);
            } else {
                if (!data.contains(AA_READY)) {
                    data.putInt(AA_READY, 0);
                }
                if (data.getLong(AA_CD) <= now && data.getLong(AA_NEXT) <= 0L) {
                    data.putLong(AA_CD, now + AA_CD_TICKS);
                }
                remember(level, pos, data);
                watchAa(level, pos);
            }
            return;
        }
        if (!slot.loaded()) return;
        if (LaserPodRackScan.isLmurKind(slot.kind())) LaserPodRackScan.invalidateCacheNear(pos);
        // 火箭巢补弹不重新计时：只有从空巢装进第一发才走准备时间（原来每装一发都重等 10 秒，漏斗补弹时永远打不出去）
        if (RocketpodOps.isRocketKind(slot.kind()) && slot.count() > 1) return;
        beginArm(data, now, RACK_ARM_TICKS);
        flush(level, pos, be);
    }

    public static void onAaInserted(@Nullable BlockEntity be) {
        if (be == null || be.getLevel() == null || be.getLevel().isClientSide) return;
        onAaInsertedAt(be, be.getBlockPos(), writable(be.getLevel(), be.getBlockPos(), be), be.getLevel().getGameTime());
    }

    private static void onAaInsertedAt(BlockEntity be, BlockPos worldPos, CompoundTag data, long now) {
        int ammo = AaLauncherAmmo.ammoCount(be);
        if (!data.contains(AA_READY)) {
            data.putInt(AA_READY, 0);
        }
        int ready = data.getInt(AA_READY);
        if (ammo > ready && data.getLong(AA_CD) <= now && data.getLong(AA_NEXT) <= 0L) {
            data.putLong(AA_CD, now + AA_CD_TICKS);
            data.putLong(AA_NEXT, 0L);
        }
        flush(be.getLevel(), worldPos, be);
        watchAa(be.getLevel(), worldPos);
    }

    public static void onFired(LevelAccessor level, BlockPos pos) {
        if (level == null || pos == null || (level instanceof Level lv && lv.isClientSide)) return;
        BlockEntity be = beOf(level, pos);
        BlockState st = level instanceof Level lv ? lv.getBlockState(pos) : (be != null ? be.getBlockState() : null);
        LaserPodRackScan.Slot slot = LaserPodRackScan.classify(st, pos, be);
        CompoundTag data = writable(level, pos, be);
        long now = level instanceof Level lv ? lv.getGameTime() : 0L;
        if (slot != null && isAaKind(slot.kind())) {
            int ammo = ammoOf(level, pos, data);
            int prev = data.contains(AA_READY) ? data.getInt(AA_READY) : ammo + 1;
            data.putInt(AA_READY, Mth.clamp(prev - 1, 0, ammo));
            data.putLong(AA_CD, now + AA_CD_TICKS);
            data.putLong(AA_NEXT, 0L);
            flush(level, pos, be);
            watchAa(level, pos);
            return;
        }
        data.putLong(ARM_UNTIL, 0L);
        data.putLong(ARM_START, 0L);
        flush(level, pos, be);
    }

    public static void onRocketFired(LevelAccessor level, BlockPos pos, int remaining) {
        if (level == null || pos == null || (level instanceof Level lv && lv.isClientSide)) return;
        BlockEntity be = beOf(level, pos);
        CompoundTag data = writable(level, pos, be);
        long now = level instanceof Level lv ? lv.getGameTime() : 0L;
        if (remaining > 0) {
            beginArm(data, now, ROCKET_SHOT_TICKS);
        } else {
            data.putLong(ARM_UNTIL, 0L);
            data.putLong(ARM_START, 0L);
        }
        flush(level, pos, be);
    }

    public static void onAaFiredBe(@Nullable BlockEntity be, @Nullable BlockPos worldPos) {
        if (be == null || be.getLevel() == null || be.getLevel().isClientSide) return;
        BlockPos p = worldPos;
        if (p == null || beOf(be.getLevel(), p) != be) {
            var poce = CannonScopeAim.contraptionOf(be);
            if (poce != null && poce.getContraption() != null && poce.getContraption().anchor != null) {
                p = poce.getContraption().anchor.offset(be.getBlockPos());
            } else {
                p = be.getBlockPos();
            }
        }
        onFired(be.getLevel(), p);
    }

    public static void markVlsEmpty(@Nullable BlockEntity be) {
        if (be == null) return;
        CompoundTag data = be.getPersistentData();
        data.putBoolean(VLS_HAS, true);
        data.putInt(VLS_MILLI, 0);
        flush(be.getLevel(), be.getBlockPos(), be);
    }

    public static int vlsFuelPct(LevelAccessor level, BlockPos pos) {
        return milliToPct(vlsMilli(dataOf(level, pos), true));
    }

    public static int vlsMilliOf(LevelAccessor level, BlockPos pos) {
        if (level != null && pos != null) {
            BlockEntity be = beOf(level, pos);
            if (be instanceof com.yourname.radaraddon.ordnance.OrdinanceTankBlockEntity tank) {
                return tank.milli();
            }
        }
        return vlsMilli(dataOf(level, pos), true);
    }

    public static void setVlsMilli(LevelAccessor level, BlockPos pos, int milli) {
        BlockEntity be = beOf(level, pos);
        CompoundTag data = writable(level, pos, be);
        data.putBoolean(VLS_HAS, true);
        data.putInt(VLS_MILLI, Mth.clamp(milli, 0, FUEL_MILLI_MAX));
        flush(level, pos, be);
    }

    public static boolean addVlsMilli(LevelAccessor level, BlockPos pos, int add, int targetPct) {
        if (add <= 0 || level == null || pos == null) return false;
        BlockEntity be = null;
        if (level instanceof Level lv) {
            be = ExistingBlockEntities.get(lv, pos);
        }
        if (be == null) be = beOf(level, pos);
        return pourInto(be, add, targetPct);
    }

    /** 写到已经拿到的方块实体上。船坞格不走 {@code beOf}，避免写到一块空标签上。 */
    public static boolean pourInto(@Nullable BlockEntity be, int add, int targetPct) {
        if (be == null || add <= 0) return false;
        if (be instanceof com.yourname.radaraddon.ordnance.OrdinanceTankBlockEntity tank) {
            return tank.addMilli(add, targetPct);
        }
        int tgt = Mth.clamp(targetPct, 0, 100) * 1000;
        CompoundTag data = be.getPersistentData();
        int cur = vlsMilli(data, false);
        if (cur >= tgt || cur >= FUEL_MILLI_MAX) return false;
        int next = Math.min(FUEL_MILLI_MAX, Math.min(tgt, cur + add));
        if (next == cur) return false;
        data.putBoolean(VLS_HAS, true);
        data.putInt(VLS_MILLI, next);
        be.setChanged();
        flush(be.getLevel(), be.getBlockPos(), be);
        return true;
    }

    public static void tickLevel(ServerLevel sl) {
        if (sl == null) return;
        if ((sl.getGameTime() & 1L) != 0L) return;
        Set<BlockPos> watch = AA_WATCH.get(System.identityHashCode(sl));
        if (watch == null || watch.isEmpty()) return;
        int n = 0;
        Iterator<BlockPos> it = watch.iterator();
        while (it.hasNext()) {
            BlockPos p = it.next();
            if (++n > AA_WATCH_CAP) break;
            boolean yard = Math.abs(p.getX()) > 100_000 || Math.abs(p.getZ()) > 100_000;
            BlockEntity be = beOf(sl, p);
            if (be == null) {
                // 未加载 / 船坞格：绝不能 getBlockEntity 把 chunk 拉进来。
                // 组装件上的发射器 BE 在 POCE 里，世界格经常是空气。
                if (!yard && sl.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null) {
                    it.remove();
                    MEM.remove(new MunitionLoadWatchKey(System.identityHashCode(sl), p.asLong()));
                }
                continue;
            }
            tickAa(sl, p, be);
            ContraptionRackAccess.flushBe(sl, p);
        }
    }

    public static void rehydrate(Level level, BlockPos pos, BlockEntity be) {
        if (level == null || pos == null || be == null) return;
        remember(level, pos, be.getPersistentData());
        if (AaLauncherAmmo.ammoCount(be) > 0) {
            watchAa(level, pos);
        }
    }

    public static void afterInteract(LevelAccessor level, BlockPos pos, BlockState before, int ammoBefore) {
        if (level == null || pos == null || (level instanceof Level lv && lv.isClientSide)) return;
        BlockState after = level instanceof Level lv ? lv.getBlockState(pos) : before;
        int ammoAfter = physicalAmmo(level, pos);
        boolean blockChanged = after != null && before != null && after.getBlock() != before.getBlock();
        if (blockChanged || ammoAfter > ammoBefore) {
            onInserted(level, pos);
        }
    }

    public static int physicalAmmo(LevelAccessor level, BlockPos pos) {
        BlockEntity be = beOf(level, pos);
        BlockState st = null;
        if (level instanceof Level lv) {
            st = ExistingBlockEntities.blockState(lv, pos);
        } else if (be != null) {
            st = be.getBlockState();
        }
        if (st != null) {
            if (st.getBlock() instanceof com.yourname.radaraddon.bread.block.Lmur305RackBlock)
                return com.yourname.radaraddon.bread.block.Lmur305RackBlock.rounds(st);
            if (RocketpodOps.isLight(st.getBlock())) return RocketpodOps.lightAmmo(st.getBlock());
            if (RocketpodOps.isMedium(st.getBlock())) {
                return RocketpodOps.mediumAmmo(be);
            }
        }
        if (be == null) return 0;
        if (RocketpodOps.isMedium(be.getBlockState().getBlock())) {
            return RocketpodOps.mediumAmmo(be);
        }
        if (RocketpodOps.isLight(be.getBlockState().getBlock())) return RocketpodOps.lightAmmo(be.getBlockState().getBlock());
        int aa = AaLauncherAmmo.ammoCount(be);
        if (aa > 0) return aa;
        CompoundTag d = be.getPersistentData();
        return (int) Math.floor(d.getDouble("missile1ammo") + d.getDouble("missile2ammo"));
    }

    public static void forget(Level level, BlockPos pos) {
        if (level == null || pos == null) return;
        MEM.remove(new MunitionLoadWatchKey(System.identityHashCode(level), pos.asLong()));
        Set<BlockPos> w = AA_WATCH.get(System.identityHashCode(level));
        if (w != null) w.remove(pos);
    }

    private static void tickAa(ServerLevel sl, BlockPos pos, BlockEntity be) {
        CompoundTag data = writable(sl, pos, be);
        int ammo = AaLauncherAmmo.ammoCount(be);
        if (ammo <= 0) {
            data.putInt(AA_READY, 0);
            data.putLong(AA_NEXT, 0L);
            flush(sl, pos, be);
            return;
        }
        if (!data.contains(AA_READY)) {
            data.putInt(AA_READY, ammo);
            flush(sl, pos, be);
            return;
        }
        int ready = Mth.clamp(data.getInt(AA_READY), 0, ammo);
        long now = sl.getGameTime();
        if (ready >= ammo) {
            data.putInt(AA_READY, ammo);
            data.putLong(AA_NEXT, 0L);
            flush(sl, pos, be);
            return;
        }
        if (now < data.getLong(AA_CD)) return;
        long next = data.getLong(AA_NEXT);
        if (next <= 0L || now >= next) {
            ready++;
            data.putInt(AA_READY, ready);
            data.putLong(AA_NEXT, ready < ammo ? now + AA_STEP_TICKS : 0L);
            flush(sl, pos, be);
        }
    }

    private static void beginArm(CompoundTag data, long now, int ticks) {
        int span = Math.max(1, ticks);
        data.putLong(ARM_START, now);
        data.putLong(ARM_UNTIL, now + span);
    }

    private static int armingPct(CompoundTag data, long now) {
        long until = data.getLong(ARM_UNTIL);
        if (until <= 0L || now >= until) return 100;
        long start = data.getLong(ARM_START);
        if (start <= 0L || start >= until) {
            start = until - RACK_ARM_TICKS;
        }
        if (now <= start) return 0;
        long span = Math.max(1L, until - start);
        return Mth.clamp((int) ((now - start) * 100L / span), 0, 99);
    }

    private static int aaReady(CompoundTag data, int ammo) {
        if (!data.contains(AA_READY)) return ammo;
        return Mth.clamp(data.getInt(AA_READY), 0, Math.max(0, ammo));
    }

    private static int ammoOf(LevelAccessor level, BlockPos pos, CompoundTag data) {
        BlockEntity be = beOf(level, pos);
        if (be != null) return AaLauncherAmmo.ammoCount(be);
        return (int) Math.max(0, Math.floor(data.getDouble(AaLauncherAmmo.AMMO_KEY)));
    }

    private static int vlsMilli(CompoundTag data, boolean legacyFull) {
        if (data.contains(VLS_HAS) || data.contains(VLS_MILLI)) {
            return Mth.clamp(data.getInt(VLS_MILLI), 0, FUEL_MILLI_MAX);
        }
        return legacyFull ? FUEL_MILLI_MAX : 0;
    }

    public static int milliToPct(int milli) {
        return Mth.clamp((milli + 500) / 1000, 0, 100);
    }

    @Nullable
    public static BlockEntity beOf(LevelAccessor level, BlockPos pos) {
        if (level == null || pos == null) return null;
        if (!(level instanceof Level lv)) return null;
        // 船坞格禁止 getChunkNow/getBlockEntity：HvDB3lktFn 上 beOf→m_7702_ 占 18% 线程并加载 9 万块。
        boolean yard = Math.abs(pos.getX()) > 100_000 || Math.abs(pos.getZ()) > 100_000;
        if (!yard) {
            BlockEntity be = ExistingBlockEntities.get(lv, pos);
            if (be != null) return be;
        }
        return ContraptionRackAccess.blockEntityAt(lv, pos);
    }

    private static CompoundTag dataOf(LevelAccessor level, BlockPos pos) {
        if (level != null && pos != null) {
            CompoundTag mem = MEM.get(new MunitionLoadWatchKey(System.identityHashCode(level), pos.asLong()));
            if (mem != null) return mem;
        }
        BlockEntity be = beOf(level, pos);
        if (be != null) return be.getPersistentData();
        return new CompoundTag();
    }

    private static CompoundTag writable(LevelAccessor level, BlockPos pos, @Nullable BlockEntity be) {
        CompoundTag data = be != null ? be.getPersistentData() : new CompoundTag();
        remember(level, pos, data);
        return data;
    }

    private static void remember(LevelAccessor level, BlockPos pos, CompoundTag data) {
        if (level == null || pos == null || data == null) return;
        MEM.put(new MunitionLoadWatchKey(System.identityHashCode(level), pos.asLong()), data);
    }

    private static void flush(LevelAccessor level, BlockPos pos, @Nullable BlockEntity be) {
        if (be != null) {
            be.setChanged();
            Level lv = be.getLevel();
            if (lv instanceof ServerLevel sl && ExistingBlockEntities.get(sl, be.getBlockPos()) == be) {
                BlockState st = be.getBlockState();
                sl.sendBlockUpdated(be.getBlockPos(), st, st, 3);
            }
        }
        if (be != null) {
            remember(level, pos, be.getPersistentData());
        }
        if (level instanceof ServerLevel sl) {
            ContraptionRackAccess.flushBe(sl, pos);
        }
    }

    private static void watchAa(LevelAccessor level, BlockPos pos) {
        if (!(level instanceof Level) || pos == null) return;
        AA_WATCH.computeIfAbsent(System.identityHashCode(level), k -> ConcurrentHashMap.newKeySet())
                .add(pos.immutable());
    }

    public static void clearLevel(Level level) {
        if (level == null) return;
        try {
            int id = System.identityHashCode(level);
            AA_WATCH.remove(id);
            MEM.keySet().removeIf(k -> k.dim() == id);
        } catch (Throwable ignored) {
        }
    }
}
