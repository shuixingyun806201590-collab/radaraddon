package com.yourname.radaraddon.block.entity;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.foundation.utility.ServerSpeedProvider;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.RadarFeedBlock;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.radar.AntennaBindOps;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.RadarAntennaMotion;
import com.yourname.radaraddon.radar.RadarAperture;
import com.yourname.radaraddon.radar.RadarDishScan;
import com.yourname.radaraddon.radar.RadarFeedOps;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Create 机械轴承 + TAOV 雷达顶盖。
 * SCAN：圆周转；TWS/SCR：绕选定方位左右扇扫；火控锁定：盯目标。
 */
public class RadarAntennaBlockEntity extends MechanicalBearingBlockEntity {

    public static final float DEFAULT_BEAM_HALF = 60.0f;
    /** 火控持续照射优先于搜索/机载。 */
    public static final int PRI_TRACK_STARE = 50;
    public static final int PRI_SEARCH_TWS = 30;
    public static final int PRI_SEARCH_SCAN = 20;
    public static final int PRI_AIRBORNE_STT = 40;
    public static final int PRI_AIRBORNE_SCR = 15;
    public static final int PRI_AIRBORNE_TWS = 5;

    public enum Drive { SPIN, SECTOR, STARE, IDLE }

    /**
     * 旧版火控盯视相对 {@code left} 轴硬加 90°，馈源朝向一变就侧对/背对目标。
     * 现在扫描向量跟馈源喇叭走，不再加偏置。
     */
    public static final float STARE_FACE_OFFSET_DEG = 0.0f;

    private float beamHalfDeg = DEFAULT_BEAM_HALF;
    private Drive drive = Drive.IDLE;
    private float cmdHeading;
    private float cmdHalf = 75.0f;
    private int cmdPri = -1;
    private long cmdGameTime = Long.MIN_VALUE;
    /** Server: last pose packet and a deferred one (sends are throttled, never dropped; 10-21). */
    private long lastPoseSend = Long.MIN_VALUE / 4;
    private boolean posePending;
    /** Fast heading changes (stare on a moving target) send at most every POSE_SEND_GAP ticks; a running dish resyncs every POSE_RESYNC. */
    private static final long POSE_SEND_GAP = 4L, POSE_RESYNC = 40L;
    /** Bearing degrees per tick never exceed this, whatever the heading-to-bearing ratio. */
    private static final float MAX_BEARING_STEP = 20.0f;
    /** 火控盯视前的搜索/机载运动。脱锁后交还这个，不要一律转圈。 */
    private Drive resumeDrive = Drive.SPIN;
    private float resumeHeading;
    private float resumeHalf = 75.0f;

    private String dishCallsign = "";
    private int apertureBlocks = 1;
    private int apertureW = 1;
    private int apertureH = 1;
    private float feedGhz = com.yourname.radaraddon.radar.RadarFeedOps.DEFAULT_GHZ;
    private float feedHpbw = com.yourname.radaraddon.radar.RadarFeedOps.DEFAULT_HPBW;
    private float feedAlong = 4f;
    private boolean feedOk;
    @Nullable
    private BlockPos feedLocal;
    @Nullable
    private Direction feedFacing;
    private int lastContraptionCount = -1;
    private long cachedShipId;
    private long nextShipLookupGt = Long.MIN_VALUE;
    @Nullable
    private BlockPos exclOwner;
    private AntennaBindOps.Kind exclKind = AntennaBindOps.Kind.SEARCH;
    private final List<BlockPos> softUsers = new ArrayList<>();
    /** 上次查过重名的呼号；变了才立刻再查，否则 100 tick 一次。 */
    @Nullable
    private String callsignChecked;

    public RadarAntennaBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public RadarAntennaBlockEntity(BlockPos pos, BlockState state) {
        this(RadarAddonMod.RADAR_ANTENNA_ENTITY.get(), pos, state);
    }

    private boolean crewRadarOn = true;
    public boolean crewRadarOn() { return crewRadarOn; }
    public com.yourname.radaraddon.turret.TurretRingBlockEntity crewCarrier() {
        var ring = com.yourname.radaraddon.turret.TurretFrames.ringAt(level, worldPosition);
        return ring != null && ring.crewAutomatic() ? ring : null;
    }
    public boolean crewOperational() { var ring=crewCarrier(); return ring==null || crewRadarOn && !ring.stowing(); }
    private long crewSwitchAt=Long.MIN_VALUE/2;
    public long crewSwitchAt() { return crewSwitchAt; }
    public void setCrewRadarOn(boolean on) { crewRadarOn=on; crewSwitchAt=level==null?0:level.getGameTime();
        if(!on && level instanceof net.minecraft.server.level.ServerLevel sl) for(var console:linkConsoles()) {
            com.yourname.radaraddon.radar.SensorHalt.haltRadar(sl,console);
            var be=com.yourname.radaraddon.world.ExistingBlockEntities.get(sl,console);
            if(be instanceof TrackingRadarBlockEntity track) track.unlock();
        }
        setChanged(); sendData(); }
    @Override public float getSpeed() { return crewCarrier()!=null ? (crewOperational()?16f:0f) : super.getSpeed(); }
    @Override public float calculateStressApplied() { if(crewCarrier()!=null) { lastStressApplied=0; return 0; } return super.calculateStressApplied(); }

    public float beamHalfDeg() {
        return beamHalfDeg;
    }

    public boolean hasFeed() {
        return crewOperational() && feedOk && movedContraption != null && movedContraption.isAlive();
    }

    public int apertureBlocks() {
        return Math.max(1, apertureBlocks);
    }

    public int apertureW() {
        return Math.max(1, apertureW);
    }

    public int apertureH() {
        return Math.max(1, apertureH);
    }

    public float feedGhz() {
        return feedGhz;
    }

    public float feedHpbw() {
        return feedHpbw;
    }

    public float feedAlong() {
        return feedAlong;
    }

    public float illuminEta() {
        double dish = Math.sqrt(apertureBlocks());
        double req = RadarAperture.requiredIllumDeg(dish, feedAlong);
        return RadarAperture.illuminEfficiency(feedHpbw, req);
    }

    public double effectiveArea() {
        return RadarAperture.effectiveAreaBlocks(apertureBlocks(), illuminEta());
    }

    public double detectRange() {
        if (!hasFeed()) {
            return CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        }
        return RadarAperture.detectRangeBlocks(apertureBlocks(), CombatRangeConfig.SEARCH_MAX);
    }

    public double searchRange(RadarBand band, int displayCap) {
        if (!hasFeed()) {
            return CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        }
        return RadarAperture.detectRangeBlocks(apertureBlocks(), displayCap);
    }

    public float searchHalfDeg(RadarBand band) {
        double dish = Math.sqrt(apertureBlocks());
        boolean spill = RadarAperture.spillover(feedHpbw,
                RadarAperture.requiredIllumDeg(dish, feedAlong));
        return RadarAperture.halfDeg(band, effectiveArea(),
                (float) com.yourname.radaraddon.radar.SensorRf.lambdaGhz(feedGhz), spill);
    }

    public void refreshAperturePublic() {
        lastContraptionCount = -1;
        refreshAperture();
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public Vec3 feedWorldPos() {
        Vec3 dish = dishWorldCenter();
        if (!hasFeed() || feedLocal == null || movedContraption == null) return dish;
        try {
            Vec3 local = new Vec3(feedLocal.getX() + 0.5, feedLocal.getY() + 0.5, feedLocal.getZ() + 0.5);
            Vec3 w = movedContraption.toGlobalVector(local, 0f);
            if(crewCarrier()!=null && w!=null && com.yourname.radaraddon.vs2.VsPhysics.isShipyardBlock(level,BlockPos.containing(w))) {
                Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,worldPosition);
                if(ship!=null) w=com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,w,false);
            }
            // VS 船上 Create 有时仍吐船坞坐标；和碟心差太远就当变换失败。
            if (w != null && (dish == null || w.distanceToSqr(dish) <= 512.0 * 512.0)) {
                return w;
            }
        } catch (Throwable ignored) {
        }
        return dish;
    }

    private Vec3 dishWorldCenter() {
        if (level == null) return Vec3.atCenterOf(worldPosition);
        if (crewCarrier()!=null) {
            var p=com.yourname.radaraddon.turret.TurretFrames.point(level,worldPosition,Vec3.atCenterOf(worldPosition),1);
            var ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,worldPosition);
            return ship==null?p:com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,p,false);
        }
        if (level instanceof net.minecraft.server.level.ServerLevel sl) return VsShipCache.getBlockWorldPos(sl, worldPosition);
        return Vec3.atCenterOf(worldPosition);
    }

    public void refreshAperture() {
        ControlledContraptionEntity ent = movedContraption;
        int n = 0;
        Contraption c = null;
        if (ent != null && ent.isAlive()) {
            c = ent.getContraption();
            if (c != null && c.getBlocks() != null) n = c.getBlocks().size();
        }
        if (n == lastContraptionCount && lastContraptionCount > 0 && feedPresent(c)) {
            refreshFeedNbt(c);
            return;
        }
        lastContraptionCount = n;
        int prevA = apertureBlocks;
        boolean prevFeed = feedOk;
        BlockPos prevLocal = feedLocal;
        Direction prevFace = feedFacing;
        apertureBlocks = 1;
        apertureW = 1;
        apertureH = 1;
        feedOk = false;
        feedLocal = null;
        feedFacing = null;
        Direction facing = Direction.UP;
        BlockState st = getBlockState();
        if (st.hasProperty(BearingBlock.FACING)) facing = st.getValue(BearingBlock.FACING);
        apertureBlocks = RadarDishScan.count(level, worldPosition, facing, c);
        int side = Math.max(1, (int) Math.round(Math.sqrt(apertureBlocks)));
        apertureW = RadarAperture.clampDim(side);
        apertureH = RadarAperture.clampDim(Math.max(1, (apertureBlocks + side - 1) / side));
        if (c == null || c.getBlocks() == null || c.getBlocks().isEmpty()) {
            notifyApertureIfChanged(prevA, prevFeed, prevLocal, prevFace);
            return;
        }
        BlockPos bestFeed = null;
        Direction bestFeedFacing = null;
        CompoundTag bestFeedNbt = null;
        double bestAlong = 4.0;
        double bestScore = Double.MAX_VALUE;
        for (var e : c.getBlocks().entrySet()) {
            BlockPos local = e.getKey();
            if (local == null) continue;
            BlockState bs = structureState(e.getValue());
            if (bs == null || !(bs.getBlock() instanceof RadarFeedBlock)) continue;
            double along = local.getX() * facing.getStepX() + local.getY() * facing.getStepY()
                    + local.getZ() * facing.getStepZ();
            double dist = Math.sqrt(local.distSqr(BlockPos.ZERO));
            boolean axisStrict = along >= 0.5;
            if (dist > RadarAperture.FEED_MAX + 0.51) continue;
            double score = (axisStrict ? 0.0 : 80.0) + Math.abs(dist - 4.0);
            if (score < bestScore) {
                bestScore = score;
                bestFeed = local.immutable();
                bestFeedFacing = bs.hasProperty(RadarFeedBlock.FACING)
                        ? bs.getValue(RadarFeedBlock.FACING) : Direction.NORTH;
                bestAlong = Math.max(0.75, Math.abs(along) > 0.2 ? Math.abs(along) : dist);
                StructureBlockInfo s = e.getValue();
                if (s != null) {
                    bestFeedNbt = s.nbt();
                }
            }
        }
        feedLocal = bestFeed;
        feedFacing = bestFeed != null ? bestFeedFacing : null;
        feedOk = bestFeed != null;
        feedAlong = (float) bestAlong;
        applyFeedNbt(bestFeedNbt);
        notifyApertureIfChanged(prevA, prevFeed, prevLocal, prevFace);
    }

    @Nullable
    private static BlockState structureState(Object info) {
        if (info == null) return null;
        if (info instanceof StructureBlockInfo s) return s.state();
        try {
            var m = info.getClass().getMethod("state");
            Object o = m.invoke(info);
            if (o instanceof BlockState bs) return bs;
        } catch (Throwable ignored) {
        }
        try {
            Field f = info.getClass().getField("state");
            Object o = f.get(info);
            if (o instanceof BlockState bs) return bs;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void applyFeedNbt(@Nullable CompoundTag nbt) {
        feedGhz = RadarFeedOps.ghzOf(nbt);
        feedHpbw = RadarFeedOps.hpbwOf(nbt);
    }

    private void refreshFeedNbt(Contraption c) {
        if (c == null || c.getBlocks() == null || feedLocal == null) return;
        Object info = c.getBlocks().get(feedLocal);
        CompoundTag nbt = info instanceof StructureBlockInfo s ? s.nbt() : null;
        applyFeedNbt(nbt);
    }

    /** 块数没变也要重扫：第一次组装时常还认不出馈源，不能把「没有馈源」缓存死。 */
    private boolean feedPresent(@Nullable Contraption c) {
        if (!feedOk || feedLocal == null || c == null || c.getBlocks() == null) return false;
        BlockState bs = structureState(c.getBlocks().get(feedLocal));
        return bs != null && bs.getBlock() instanceof RadarFeedBlock;
    }

    private void notifyApertureIfChanged(int prevA, boolean prevFeed, @Nullable BlockPos prevLocal,
                                        @Nullable Direction prevFace) {
        if (level == null || level.isClientSide) return;
        if (prevA != apertureBlocks || prevFeed != feedOk
                || !java.util.Objects.equals(prevLocal, feedLocal)
                || prevFace != feedFacing) {
            sendData();
        }
    }

    public void commandSpin(int priority) {
        commandSpin(priority, null);
    }

    /** 控制台关机：停软件空转，不再默认同 SPIN。 */
    public void park() {
        if (drive == Drive.IDLE && cmdGameTime == Long.MIN_VALUE) return;
        drive = Drive.IDLE;
        cmdPri = -1;
        cmdGameTime = Long.MIN_VALUE;
        if (level != null && !level.isClientSide) sendData();
    }

    /**
     * 火控脱锁：立刻放开盯视。已绑定的碟交还盯视前的圆周/扇扫。
     * 船坞上 Create 同步被关掉，客户端必须自己放开，不能等方块包。
     */
    public void endStare() {
        if (drive != Drive.STARE) return;
        restoreResume();
        if (level != null && !level.isClientSide) sendData();
    }

    public void commandSpin(int priority, @Nullable BlockPos from) {
        if (!mayCommand(from)) return;
        accept(priority, Drive.SPIN, cmdHeading, cmdHalf);
    }

    public void commandSector(int priority, float headingDeg, float halfDeg) {
        commandSector(priority, headingDeg, halfDeg, null);
    }

    public void commandSector(int priority, float headingDeg, float halfDeg, @Nullable BlockPos from) {
        if (!mayCommand(from)) return;
        accept(priority, Drive.SECTOR, headingDeg, halfDeg);
    }

    public void commandStare(int priority, float headingDeg) {
        commandStare(priority, headingDeg, null);
    }

    public void commandStare(int priority, float headingDeg, @Nullable BlockPos from) {
        if (!mayCommand(from)) return;
        accept(priority, Drive.STARE, headingDeg, 0f);
    }

    public String effectiveCallsign() {
        if (dishCallsign != null && !dishCallsign.isEmpty()) return dishCallsign;
        return AntennaBindOps.defaultCallsign(worldPosition);
    }

    public void setDishCallsign(String raw) {
        this.dishCallsign = AntennaBindOps.sanitizeCallsign(raw);
        setChanged();
        if (level != null && !level.isClientSide) sendData();
    }

    public boolean isExclusive() {
        return exclOwner != null;
    }

    public boolean isOwner(BlockPos console) {
        return console != null && exclOwner != null && exclOwner.equals(console);
    }

    public boolean isShareUser(BlockPos console) {
        if (console == null) return false;
        for (BlockPos p : softUsers) {
            if (p.equals(console)) return true;
        }
        return false;
    }

    public boolean mayCommand(@Nullable BlockPos from) {
        if (exclOwner == null) return true;
        return from != null && exclOwner.equals(from);
    }

    @Nullable
    public BlockPos exclusiveOwner() {
        return exclOwner;
    }

    public List<BlockPos> linkConsoles() {
        List<BlockPos> out = new ArrayList<>();
        if (exclOwner != null) out.add(exclOwner.immutable());
        for (BlockPos p : softUsers) {
            if (exclOwner == null || !p.equals(exclOwner)) out.add(p.immutable());
        }
        return out;
    }

    public String occupantLabel(Level level) {
        if (exclOwner != null) {
            return "EXCL " + switch (exclKind) {
                case FCR -> "FC";
                case AIRBORNE -> "AB";
                case ECS -> "ECS";
                default -> "SR";
            };
        }
        if (softUsers.isEmpty()) return "-";
        StringBuilder sb = new StringBuilder();
        for (BlockPos p : softUsers) {
            String tag = "??";
            if (level != null) {
                BlockEntity be = AntennaIndex.existingBlockEntity(level, p);
                if (be instanceof TrackingRadarBlockEntity) tag = "FC";
                else if (be instanceof SearchRadarBlockEntity) tag = "SR";
                else if (be instanceof AirborneRadarBlockEntity) tag = "AB";
                else if (be instanceof MissileWarningBlockEntity) tag = "ECS";
            }
            if (sb.length() > 0) sb.append('+');
            sb.append(tag);
            if (sb.length() > 12) break;
        }
        return sb.toString();
    }

    public boolean tryShare(BlockPos console) {
        if (console == null) return false;
        if (exclOwner != null && !exclOwner.equals(console)) return false;
        if (exclOwner != null && exclOwner.equals(console)) {
            exclOwner = null;
        }
        if (!isShareUser(console)) {
            if (softUsers.size() >= 8) return false;
            softUsers.add(console.immutable());
        }
        setChanged();
        if (level != null && !level.isClientSide) sendData();
        return true;
    }

    public boolean tryExclusive(BlockPos console, AntennaBindOps.Kind kind) {
        if (console == null) return false;
        if (exclOwner != null && !exclOwner.equals(console)) return false;
        List<BlockPos> prev = new ArrayList<>(softUsers);
        if (exclOwner != null) prev.add(exclOwner);
        exclOwner = console.immutable();
        exclKind = kind == null ? AntennaBindOps.Kind.SEARCH : kind;
        softUsers.clear();
        softUsers.add(console.immutable());
        if (level != null) {
            for (BlockPos p : prev) {
                if (p.equals(console)) continue;
                // 只读已加载区块；没加载的控制台回来后由 findForConsole 的登记检查判成未绑
                BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(level, p);
                if (be instanceof MissileWarningBlockEntity e && worldPosition.equals(e.getBoundAntennaPos())) {
                    e.setAntennaBind(null, false);
                    if (!level.isClientSide) {
                        level.sendBlockUpdated(p, be.getBlockState(), be.getBlockState(), 3);
                    }
                } else if (be instanceof SearchRadarBlockEntity s && worldPosition.equals(s.getBoundAntennaPos())) {
                    s.setAntennaBind(null, false);
                    if (!level.isClientSide) {
                        level.sendBlockUpdated(p, be.getBlockState(), be.getBlockState(), 3);
                    }
                } else if (be instanceof TrackingRadarBlockEntity t && worldPosition.equals(t.getBoundAntennaPos())) {
                    t.setAntennaBind(null, false);
                    if (!level.isClientSide) {
                        level.sendBlockUpdated(p, be.getBlockState(), be.getBlockState(), 3);
                    }
                } else if (be instanceof AirborneRadarBlockEntity a && worldPosition.equals(a.getBoundAntennaPos())) {
                    a.setAntennaBind(null, false);
                    if (!level.isClientSide) {
                        level.sendBlockUpdated(p, be.getBlockState(), be.getBlockState(), 3);
                    }
                }
            }
        }
        setChanged();
        if (level != null && !level.isClientSide) sendData();
        return true;
    }

    /**
     * 自愈：独占主人 / 共享用户所在区块已加载，但那里不是绑回本碟的控制台（拆了、存船放出后坐标变了、
     * VS 重组/分裂、重启丢了 PENDING_UNBIND）就去掉。区块没加载的不动。
     */
    public void dropStaleClaims() {
        if (level == null || level.isClientSide || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        boolean changed = false;
        if (exclOwner != null && staleClaim(exclOwner)) {
            exclOwner = null;
            changed = true;
        }
        Iterator<BlockPos> it = softUsers.iterator();
        while (it.hasNext()) {
            if (staleClaim(it.next())) {
                it.remove();
                changed = true;
            }
        }
        if (changed) {
            setChanged();
            sendData();
        }
    }

    private boolean staleClaim(BlockPos console) {
        if (level == null || console == null) return false;
        if (!(level.getChunkSource().getChunkNow(console.getX() >> 4, console.getZ() >> 4)
                instanceof net.minecraft.world.level.chunk.LevelChunk)) {
            return false;
        }
        BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(level, console);
        // 方块还在、BE 暂时没挂上（区块刚载入）不算失效
        if (be == null) {
            return !com.yourname.radaraddon.world.ExistingBlockEntities.blockState(level, console).hasBlockEntity();
        }
        return !worldPosition.equals(AntennaBindOps.boundOf(be));
    }

    public void unbindConsole(BlockPos console) {
        if (console == null) return;
        boolean changed = false;
        if (exclOwner != null && exclOwner.equals(console)) {
            exclOwner = null;
            changed = true;
        }
        Iterator<BlockPos> it = softUsers.iterator();
        while (it.hasNext()) {
            if (it.next().equals(console)) {
                it.remove();
                changed = true;
            }
        }
        if (changed) {
            setChanged();
            if (level != null && !level.isClientSide) sendData();
        }
    }

    /**
     * 世界目标点 → 碟面 headingDeg 同一套船坞/世界水平方位（atan2(z,x)）。
     * 舰船偏航时不能直接拿世界方位去盯，否则天线和 PPI 会对不上。
     */
    public float headingToward(Vec3 worldTarget) {
        if(level==null || worldTarget==null) return (float)ScanContext.normalizeAngle(headingDeg());
        Vec3 origin=dishWorldCenter();
        if(origin==null) return (float)ScanContext.normalizeAngle(headingDeg());
        Vec3 to=worldTarget.subtract(origin);
        Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,worldPosition);
        if(ship!=null) to=com.yourname.radaraddon.vs2.VsPhysics.directionToLocal(ship,to,false);
        if(to==null) return (float)ScanContext.normalizeAngle(headingDeg());
        to=com.yourname.radaraddon.turret.TurretFrames.directionToBuilt(level,worldPosition,to,1);
        return (float)ScanContext.normalizeAngle(Math.toDegrees(Math.atan2(to.z,to.x)));
    }

    /**
     * 10-21: the old guard returned for every shipyard position (|x|,|z| > 100 000), so a dish on a ship never synced its
     * drive and the client spun open-loop. Now every position syncs; bursts are throttled to one packet per
     * {@link #POSE_SEND_GAP} ticks and the last one is sent late instead of dropped.
     */
    @Override
    public void sendData() {
        if (level == null || level.isClientSide) {
            super.sendData();
            return;
        }
        long gt = level.getGameTime();
        if (gt - lastPoseSend < POSE_SEND_GAP) {
            posePending = true;
            return;
        }
        lastPoseSend = gt;
        posePending = false;
        super.sendData();
    }

    private void accept(int priority, Drive mode, float heading, float half) {
        if (level == null) return;
        long t = level.getGameTime();
        // 火控盯视未过期时，搜索即使先 tick 也不能把天线打回转圈
        if (mode != Drive.STARE && drive == Drive.STARE && priority < PRI_TRACK_STARE
                && cmdGameTime != Long.MIN_VALUE && t - cmdGameTime <= 8L) {
            return;
        }
        if (t != cmdGameTime) {
            cmdGameTime = t;
            cmdPri = -1;
        }
        if (priority < cmdPri) return;
        cmdPri = priority;
        heading = (float) ScanContext.normalizeAngle(heading);
        boolean changed = drive != mode
                || Math.abs(ScanContext.normalizeAngle(cmdHeading - heading)) > 2.5
                || Math.abs(cmdHalf - half) > 0.5f;
        drive = mode;
        cmdHeading = heading;
        cmdHalf = half;
        if (mode == Drive.SPIN || mode == Drive.SECTOR) {
            resumeDrive = mode;
            resumeHeading = heading;
            resumeHalf = half > 0.5f ? half : 75.0f;
        }
        if (changed && !level.isClientSide) sendData();
    }

    public Vec3 viewVector() {
        return viewVectorAt(angle);
    }

    /**
     * 扫描/PPI 用世界系指向。伺服角仍是船坞 {@link #headingDeg()}，
     * 舰船偏航后不能拿船坞向量去套世界目标，否则扇面扫空。
     */
    public Vec3 viewVectorWorld() {
        return viewVectorWorldAt(angle);
    }

    public Vec3 viewVectorWorldAt(float bearingAngle) {
        Vec3 local = com.yourname.radaraddon.turret.TurretFrames.direction(level,worldPosition,viewVectorAt(bearingAngle),1);
        Object ship=level==null?null:com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,worldPosition);
        Vec3 world=ship==null?local:com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship,local,false);
        return world==null || world.lengthSqr()<1e-8?local:world.normalize();
    }

    /**
     * 扫描/伺服指向跟馈源喇叭口走（组装朝向任意都能对准目标）。
     * 喇叭几乎贴轴承轴时退回旧的 left 径向。
     */
    private Vec3 viewVectorAt(float bearingAngle) {
        BlockState state = getBlockState();
        if (!state.hasProperty(BearingBlock.FACING)) return new Vec3(1, 0, 0);
        Direction facing = state.getValue(BearingBlock.FACING);
        Vec3 axis = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Vec3 radial = dishRadial(facing);
        return rotateAround(radial, axis, Math.toRadians(bearingAngle));
    }

    private Vec3 dishRadial(Direction bearingFacing) {
        Direction horn = liveFeedFacing();
        if (horn != null) {
            Vec3 h = new Vec3(horn.getStepX(), horn.getStepY(), horn.getStepZ());
            Vec3 ax = new Vec3(bearingFacing.getStepX(), bearingFacing.getStepY(), bearingFacing.getStepZ());
            if (ax.lengthSqr() > 1e-8 && Math.abs(h.normalize().dot(ax.normalize())) < 0.92) {
                return h;
            }
        }
        Direction left = bearingFacing.getAxis().isHorizontal()
                ? bearingFacing.getClockWise(Direction.Axis.Y)
                : bearingFacing.getClockWise(Direction.Axis.X);
        return new Vec3(left.getStepX(), left.getStepY(), left.getStepZ());
    }

    @Nullable
    private Direction liveFeedFacing() {
        if (movedContraption != null && movedContraption.isAlive() && feedLocal != null) {
            try {
                Contraption c = movedContraption.getContraption();
                if (c != null && c.getBlocks() != null) {
                    BlockState bs = structureState(c.getBlocks().get(feedLocal));
                    if (bs != null && bs.hasProperty(RadarFeedBlock.FACING)) {
                        feedFacing = bs.getValue(RadarFeedBlock.FACING);
                        return feedFacing;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return feedFacing;
    }

    /** 船坞伺服方位：0=+X 东，90=+Z 南。扫描扇面请用 {@link #headingDegWorld()}。 */
    public double headingDeg() {
        return headingFromBearing(angle);
    }

    public double headingDegWorld() {
        return headingDegWorld(angle);
    }

    public double headingDegWorld(float bearingAngle) {
        Vec3 v = viewVectorWorldAt(bearingAngle);
        if (v.horizontalDistanceSqr() < 1.0e-8) return headingFromBearing(bearingAngle);
        return Math.toDegrees(Math.atan2(v.z, v.x));
    }

    /** PPI/TWS 世界方位 → 碟面船坞伺服角。 */
    public float headingFromWorldAzimuth(double worldAzimuthDeg) {
        Vec3 dir=ScanContext.headingToDir(ScanContext.normalizeAngle(worldAzimuthDeg));
        Object ship=level==null?null:com.yourname.radaraddon.vs2.VsPhysics.shipAt(level,worldPosition);
        if(ship!=null) dir=com.yourname.radaraddon.vs2.VsPhysics.directionToLocal(ship,dir,false);
        if(dir==null) return (float)worldAzimuthDeg;
        dir=com.yourname.radaraddon.turret.TurretFrames.directionToBuilt(level,worldPosition,dir,1);
        return (float)ScanContext.normalizeAngle(Math.toDegrees(Math.atan2(dir.z,dir.x)));
    }

    public double headingFromBearing(float bearingAngle) {
        Vec3 v = viewVectorAt(bearingAngle);
        if (v.horizontalDistanceSqr() < 1.0e-8) return 0.0;
        return Math.toDegrees(Math.atan2(v.z, v.x));
    }

    @Override
    public float getInterpolatedAngle(float partialTicks) {
        if (isVirtual()) return super.getInterpolatedAngle(partialTicks);
        float angularSpeed = getAngularSpeed();
        if (sequencedAngleLimit >= 0.0) {
            angularSpeed = (float) Mth.clamp(angularSpeed, -sequencedAngleLimit, sequencedAngleLimit);
        }
        return Mth.lerp(partialTicks, angle, angle + angularSpeed);
    }

    @Override
    public float getAngularSpeed() {
        var ring = crewCarrier();
        if (ring != null && ring.stowing()) return Mth.clamp(-Mth.wrapDegrees(angle), -6f, 6f);
        if (!crewOperational()) return 0f;
        if (ring != null && (activeDrive()==Drive.IDLE || activeDrive()==Drive.SPIN)) return RadarAntennaMotion.SPIN_DEG_PER_TICK;
        Drive mode = activeDrive();
        if (mode == Drive.IDLE) {
            if (isRunning() && Math.abs(getSpeed()) > 0.001f) {
                return super.getAngularSpeed();
            }
            return 0f;
        }
        if (mode == Drive.SPIN) {
            if (isRunning() && Math.abs(getSpeed()) > 0.001f) {
                return super.getAngularSpeed();
            }
            float idle = headingDeltaToAngularSpeed(RadarAntennaMotion.SPIN_DEG_PER_TICK);
            if (Math.abs(idle) < 1.0e-4f) {
                idle = RadarAntennaMotion.SPIN_DEG_PER_TICK;
            }
            if (level != null && level.isClientSide) {
                idle *= ServerSpeedProvider.get();
                idle += clientAngleDiff / 3.0f;
            }
            return idle;
        }
        long t = level != null ? level.getGameTime() : 0L;
        float desired = mode == Drive.SECTOR
                ? RadarAntennaMotion.sectorHeading(cmdHeading, cmdHalf, t)
                : (float) ScanContext.normalizeAngle(cmdHeading);
        float err = (float) ScanContext.normalizeAngle(desired - headingDeg());
        if (mode == Drive.STARE && Math.abs(err) < 0.75f) {
            return 0f;
        }
        float maxStep = mode == Drive.STARE
                ? (Math.abs(err) > 12f ? RadarAntennaMotion.SERVO_STARE_DEG_PER_TICK : 8.0f)
                : RadarAntennaMotion.SERVO_MAX_DEG_PER_TICK;
        float step = Mth.clamp(err, -maxStep, maxStep);
        float speed = headingDeltaToAngularSpeed(step);
        if (Math.abs(speed) < 1.0e-4f && Math.abs(step) > 0.75f) {
            speed = step;
        }
        // Servo modes (stare / sector) converge on the same target heading on both sides: no ServerSpeedProvider
        // scaling (it overshot the clamped step) and no clientAngleDiff pull (it fought the local servo).
        return speed;
    }

    public Drive driveMode() {
        return activeDrive();
    }

    /** 当前方位变化（度/tick），给 PPI 余晖/扫弧用。 */
    public float headingRateDegPerTick() {
        float as = getAngularSpeed();
        if (Math.abs(as) < 1.0e-4f) return 0f;
        double h0 = headingFromBearing(angle);
        double h1 = headingFromBearing(angle + as);
        return (float) ScanContext.normalizeAngle(h1 - h0);
    }

    /**
     * Pure read. 10-21: this used to expire STARE itself, and it runs from getters on both sides (render included):
     * the client's stale cmdGameTime dropped STARE on its own, spun, then snapped back on the next packet.
     * Expiry is now server-only ({@link #expireStare()}); the client shows the synced drive.
     */
    private Drive activeDrive() {
        return drive;
    }

    /** Server tick: a fire-control stare that was not refreshed for 8 ticks hands the dish back to search. */
    private void expireStare() {
        if (drive == Drive.STARE && level != null && !level.isClientSide
                && cmdGameTime != Long.MIN_VALUE && level.getGameTime() - cmdGameTime > 8L) {
            restoreResume();
            sendData();
        }
    }

    private void restoreResume() {
        boolean claimed = exclOwner != null || !softUsers.isEmpty();
        if (!claimed) {
            drive = Drive.IDLE;
            cmdPri = -1;
            cmdGameTime = Long.MIN_VALUE;
            return;
        }
        drive = resumeDrive == Drive.SECTOR ? Drive.SECTOR : Drive.SPIN;
        cmdHeading = resumeHeading;
        cmdHalf = resumeHalf > 0.5f ? resumeHalf : 75.0f;
        cmdPri = -1;
        cmdGameTime = level != null ? level.getGameTime() : cmdGameTime;
    }

    /**
     * Create {@code angle} 增加 1° 时 heading 的变化，用来把「方位误差」换成轴承角速度。
     */
    private float headingDeltaToAngularSpeed(float headingDelta) {
        if (Math.abs(headingDelta) < 1.0e-4f) return 0f;
        float saved = angle;
        double h0 = headingDeg();
        angle = saved + 1.0f;
        double h1 = headingDeg();
        angle = saved;
        double dh = ScanContext.normalizeAngle(h1 - h0);
        // Feed almost on the bearing axis / tilted bearing: the ratio blows up (or flips). Fall back to 1:1 and cap.
        if (Math.abs(dh) < 0.05) return Mth.clamp(headingDelta, -MAX_BEARING_STEP, MAX_BEARING_STEP);
        return Mth.clamp(headingDelta / (float) dh, -MAX_BEARING_STEP, MAX_BEARING_STEP);
    }

    @Override
    public void tick() {
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        if (crewCarrier()!=null) assembleNextTick=false;
        if (level != null && !level.isClientSide) {
            expireStare();
            long gt = level.getGameTime();
            // Deferred packet from a throttled burst, and a periodic resync while the dish moves (SPIN is open-loop on the client).
            if ((posePending && gt - lastPoseSend >= POSE_SEND_GAP) || (drive != Drive.IDLE && gt - lastPoseSend >= POSE_RESYNC)) {
                lastPoseSend = gt - POSE_SEND_GAP;
                sendData();
            }
        }
        super.tick();
        if (level == null) return;
        Drive mode = activeDrive();
        if (!isRunning() && mode != Drive.IDLE) {
            float spd = getAngularSpeed();
            angle = (angle + spd) % 360.0f;
            if (angle < 0.0f) angle += 360.0f;
            applyRotation();
        }
        long sid = cachedShipId;
        long lookupEvery = mode == Drive.IDLE ? 80L : 20L;
        if (VS2ReflectionHelper.isVS2Present()) {
            long gt = level.getGameTime();
            if (gt >= nextShipLookupGt) {
                Object ship = VS2ReflectionHelper.getLoadedShipManagingPos(level, worldPosition);
                if (ship == null) {
                    ship = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
                }
                sid = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
                cachedShipId = sid;
                nextShipLookupGt = gt + lookupEvery;
            }
        }
        if (!level.isClientSide) {
            // 查重名是全维度遍历：呼号变了立刻查，否则 100 tick 一次（按坐标错开）
            boolean empty = dishCallsign == null || dishCallsign.isEmpty();
            long gt = level.getGameTime();
            boolean due = empty || !dishCallsign.equals(callsignChecked)
                    || Math.floorMod(gt + worldPosition.asLong(), 100L) == 0L;
            if (due) {
                callsignChecked = dishCallsign;
                if (empty || AntennaIndex.callsignTaken(level, effectiveCallsign(), worldPosition)) {
                    String next = AntennaBindOps.allocateCallsign(level, worldPosition);
                    if (!next.equals(dishCallsign)) {
                        dishCallsign = next;
                        setChanged();
                        sendData();
                    }
                    callsignChecked = dishCallsign;
                }
            }
            if (Math.floorMod(gt + worldPosition.asLong(), 40L) == 0L) dropStaleClaims();
        }
        AntennaIndex.upsert(level, worldPosition, sid, true, effectiveCallsign());
        if (!level.isClientSide) AntennaIndex.drainPendingUnbinds(level, this);
        if (level.isClientSide) expandContraptionCullBox();
    }

    /**
     * Create 把机械动力 AABB 钉在未旋转的局部盒上。细长锅转出盒外会被视锥裁掉。
     * 只关裁剪，不要 {@code setBoundingBox}：那是碰撞盒，F3+B 紫框会卡死旁边的人。
     */
    private void expandContraptionCullBox() {
        ControlledContraptionEntity ent = movedContraption;
        if (ent == null || !ent.isAlive()) return;
        ent.noCulling = true;
    }

    /**
     * 结构里除馈源外还有方块（铁板/AESA 等）才算玩家自己的锅，此时不再叠 TAOV {@code radar_top}。
     */
    public boolean hasBakedVisualDish() {
        ControlledContraptionEntity ent = movedContraption;
        if (ent == null || !ent.isAlive()) return false;
        Contraption c = ent.getContraption();
        if (c == null || c.getBlocks() == null || c.getBlocks().isEmpty()) return false;
        for (var e : c.getBlocks().entrySet()) {
            BlockState bs = structureState(e.getValue());
            if (bs == null) continue;
            if (bs.getBlock() instanceof RadarFeedBlock) continue;
            return true;
        }
        return false;
    }

    @Override
    protected AABB createRenderBoundingBox() {
        return super.createRenderBoundingBox().inflate(8.0);
    }

    /**
     * Create 轴承 {@code assemble()} 不看是否已有实体。区块加载 / 应力重连 / 入库后再组
     * 都会再 spawn 一份 {@code ControlledContraptionEntity}，旧的仍挂在同一锚点。
     */
    @Override
    public void assemble() {
        if (level != null && !level.isClientSide && reclaimExistingContraption()) {
            return;
        }
        super.assemble();
    }

    @Override
    public void attach(ControlledContraptionEntity contraption) {
        if (level != null && !level.isClientSide && contraption != null
                && movedContraption != null && movedContraption.isAlive()
                && movedContraption != contraption) {
            if (contraptionSize(contraption) > contraptionSize(movedContraption)) {
                discardDuplicateContraption(movedContraption);
            } else {
                discardDuplicateContraption(contraption);
                return;
            }
        }
        super.attach(contraption);
        lastContraptionCount = -1;
        refreshAperture();
    }

    @Override
    public void lazyTick() {
        super.lazyTick();
        if (level == null) return;
        if (!level.isClientSide) dedupOwnedContraptions();
        refreshAperture();
    }

    @Override
    public void remove() {
        if (level != null) AntennaIndex.remove(level, worldPosition);
        super.remove();
    }

    @Override
    public void write(CompoundTag tag, boolean clientPacket) {
        tag.putBoolean("CrewRadarOn",crewRadarOn);
        super.write(tag, clientPacket);
        tag.putFloat("BeamHalf", beamHalfDeg);
        tag.putString("Drive", drive.name());
        tag.putFloat("CmdHdg", cmdHeading);
        tag.putFloat("CmdHalf", cmdHalf);
        tag.putLong("CmdTime", cmdGameTime);
        tag.putInt("CmdPri", cmdPri);
        tag.putString("ResumeDrive", resumeDrive.name());
        tag.putFloat("ResumeHdg", resumeHeading);
        tag.putFloat("ResumeHalf", resumeHalf);
        tag.putString("DishCs", dishCallsign == null ? "" : dishCallsign);
        tag.putBoolean("HasExcl", exclOwner != null);
        if (exclOwner != null) {
            tag.putInt("ExclX", exclOwner.getX());
            tag.putInt("ExclY", exclOwner.getY());
            tag.putInt("ExclZ", exclOwner.getZ());
            tag.putString("ExclKind", exclKind.name());
        }
        ListTag users = new ListTag();
        for (BlockPos p : softUsers) {
            CompoundTag t = new CompoundTag();
            t.putInt("x", p.getX());
            t.putInt("y", p.getY());
            t.putInt("z", p.getZ());
            users.add(t);
        }
        tag.put("SoftUsers", users);
        tag.putInt("ApA", apertureBlocks);
        tag.putInt("ApW", apertureW);
        tag.putInt("ApH", apertureH);
        tag.putFloat("FeedGhz", feedGhz);
        tag.putFloat("FeedHpbw", feedHpbw);
        tag.putFloat("FeedAlong", feedAlong);
        tag.putBoolean("FeedOk", feedOk);
        if (feedLocal != null) {
            tag.putInt("FeedX", feedLocal.getX());
            tag.putInt("FeedY", feedLocal.getY());
            tag.putInt("FeedZ", feedLocal.getZ());
        }
        if (feedFacing != null) {
            tag.putString("FeedFace", feedFacing.getSerializedName());
        }
    }

    @Override
    protected void read(CompoundTag tag, boolean clientPacket) {
        crewRadarOn=!tag.contains("CrewRadarOn") || tag.getBoolean("CrewRadarOn");
        super.read(tag, clientPacket);
        if (tag.contains("BeamHalf")) {
            beamHalfDeg = Mth.clamp(tag.getFloat("BeamHalf"), 10.0f, 180.0f);
        }
        if (tag.contains("Drive")) {
            try {
                drive = Drive.valueOf(tag.getString("Drive"));
            } catch (IllegalArgumentException ignored) {
                drive = Drive.SPIN;
            }
        }
        if (tag.contains("CmdHdg")) cmdHeading = tag.getFloat("CmdHdg");
        if (tag.contains("CmdHalf")) cmdHalf = tag.getFloat("CmdHalf");
        if (tag.contains("CmdTime")) cmdGameTime = tag.getLong("CmdTime");
        if (tag.contains("CmdPri")) cmdPri = tag.getInt("CmdPri");
        if (tag.contains("ResumeDrive")) {
            try {
                Drive r = Drive.valueOf(tag.getString("ResumeDrive"));
                resumeDrive = r == Drive.SECTOR ? Drive.SECTOR : Drive.SPIN;
            } catch (IllegalArgumentException ignored) {
                resumeDrive = Drive.SPIN;
            }
        }
        if (tag.contains("ResumeHdg")) resumeHeading = tag.getFloat("ResumeHdg");
        if (tag.contains("ResumeHalf")) resumeHalf = tag.getFloat("ResumeHalf");
        if (tag.contains("DishCs")) {
            dishCallsign = AntennaBindOps.sanitizeCallsign(tag.getString("DishCs"));
        }
        if (tag.getBoolean("HasExcl")) {
            exclOwner = new BlockPos(tag.getInt("ExclX"), tag.getInt("ExclY"), tag.getInt("ExclZ"));
            try {
                exclKind = AntennaBindOps.Kind.valueOf(tag.getString("ExclKind"));
            } catch (IllegalArgumentException ignored) {
                exclKind = AntennaBindOps.Kind.SEARCH;
            }
        } else {
            exclOwner = null;
        }
        softUsers.clear();
        if (tag.contains("SoftUsers", Tag.TAG_LIST)) {
            ListTag users = tag.getList("SoftUsers", Tag.TAG_COMPOUND);
            for (int i = 0; i < users.size(); i++) {
                CompoundTag t = users.getCompound(i);
                softUsers.add(new BlockPos(t.getInt("x"), t.getInt("y"), t.getInt("z")));
            }
        }
        if (tag.contains("ApA")) apertureBlocks = RadarAperture.clampA(tag.getInt("ApA"));
        if (tag.contains("ApW")) apertureW = RadarAperture.clampDim(tag.getInt("ApW"));
        if (tag.contains("ApH")) apertureH = RadarAperture.clampDim(tag.getInt("ApH"));
        if (tag.contains("FeedGhz")) feedGhz = RadarFeedOps.clampGhz(tag.getFloat("FeedGhz"));
        if (tag.contains("FeedHpbw")) feedHpbw = RadarFeedOps.clampHpbw(tag.getFloat("FeedHpbw"));
        if (tag.contains("FeedAlong")) feedAlong = Math.max(0.75f, tag.getFloat("FeedAlong"));
        feedOk = tag.getBoolean("FeedOk");
        if (tag.contains("FeedX")) {
            feedLocal = new BlockPos(tag.getInt("FeedX"), tag.getInt("FeedY"), tag.getInt("FeedZ"));
        } else {
            feedLocal = null;
        }
        if (tag.contains("FeedFace")) {
            feedFacing = Direction.byName(tag.getString("FeedFace"));
        } else {
            feedFacing = null;
        }
    }

    private boolean reclaimExistingContraption() {
        if (movedContraption != null && movedContraption.isAlive()) {
            return true;
        }
        ControlledContraptionEntity found = findBestOwnedContraption(null);
        if (found == null) return false;
        attach(found);
        return movedContraption == found && found.isAlive();
    }

    private void dedupOwnedContraptions() {
        if (level == null) return;
        List<ControlledContraptionEntity> owned = findOwnedContraptions();
        if (owned.isEmpty()) return;
        ControlledContraptionEntity keep = findBestOwnedContraption(owned);
        if (keep == null) return;
        if (movedContraption != keep) {
            attach(keep);
        }
        for (ControlledContraptionEntity extra : owned) {
            if (extra != keep) discardDuplicateContraption(extra);
        }
    }

    @Nullable
    private ControlledContraptionEntity findBestOwnedContraption(
            @Nullable List<ControlledContraptionEntity> owned) {
        if (owned == null) owned = findOwnedContraptions();
        if (owned.isEmpty()) return null;
        ControlledContraptionEntity best = null;
        int bestSize = -1;
        for (ControlledContraptionEntity e : owned) {
            int n = contraptionSize(e);
            if (e == movedContraption) n += 1;
            if (n > bestSize) {
                bestSize = n;
                best = e;
            }
        }
        return best;
    }

    private List<ControlledContraptionEntity> findOwnedContraptions() {
        if (level == null) return List.of();
        List<ControlledContraptionEntity> found = level.getEntitiesOfClass(
                ControlledContraptionEntity.class,
                new AABB(worldPosition).inflate(12.0),
                this::ownsContraptionEntity);
        return found == null ? List.of() : found;
    }

    private boolean ownsContraptionEntity(ControlledContraptionEntity entity) {
        if (entity == null || !entity.isAlive()) return false;
        Contraption c = entity.getContraption();
        if (!(c instanceof BearingContraption)) return false;
        BlockState state = getBlockState();
        if (!state.hasProperty(BearingBlock.FACING)) return false;
        BlockPos anchor = worldPosition.relative(state.getValue(BearingBlock.FACING));
        return entity.blockPosition().distManhattan(anchor) <= 1;
    }

    private static int contraptionSize(ControlledContraptionEntity entity) {
        if (entity == null || entity.getContraption() == null) return 0;
        return entity.getContraption().getBlocks().size();
    }

    /** 丢掉重复实体，但不要 {@code disassemble()}（否则会把方块再吐回世界叠一层）。 */
    private void discardDuplicateContraption(ControlledContraptionEntity entity) {
        if (entity == null || !entity.isAlive()) return;
        if (movedContraption == entity) {
            movedContraption = null;
        }
        markContraptionDisassembled(entity);
        entity.discard();
    }

    private static void markContraptionDisassembled(ControlledContraptionEntity entity) {
        try {
            Contraption c = entity.getContraption();
            if (c == null) return;
            for (Class<?> cl = c.getClass(); cl != null && cl != Object.class; cl = cl.getSuperclass()) {
                try {
                    Field f = cl.getDeclaredField("disassembled");
                    f.setAccessible(true);
                    if (f.getType() == boolean.class) {
                        f.setBoolean(c, true);
                    }
                    return;
                } catch (NoSuchFieldException ignored) {}
            }
        } catch (Exception ignored) {}
    }

    private static Vec3 rotateAround(Vec3 v, Vec3 axis, double rad) {
        Vec3 k = axis.normalize();
        double c = Math.cos(rad);
        double s = Math.sin(rad);
        Vec3 cross = k.cross(v);
        double dot = k.dot(v);
        return v.scale(c).add(cross.scale(s)).add(k.scale(dot * (1.0 - c)));
    }
}
