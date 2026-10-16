package com.yourname.radaraddon.carrier;

import com.yourname.radaraddon.network.CarrierPlaneSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 起飞/着舰均走弧长路径；盘旋为解析圆周。一方块一会话（见 CarrierSessionManager）。
 */
public final class CarrierSession {

    private final int sessionId;
    private final CarrierSessionManager.Key blockKey;

    private final List<CarrierSimPlane> planes = new CopyOnWriteArrayList<>();
    private CarrierPattern pattern;
    private Vec3 deckOrigin = Vec3.ZERO;
    private Vec3 deckForward = new Vec3(0, 0, 1);
    private Vec3 deckRight = new Vec3(1, 0, 0);
    private float deckYaw;
    private ResourceLocation dim = new ResourceLocation("minecraft", "overworld");
    private int tick;
    private int nextId = 1;
    /** 中队 HUD 需刷新（着舰完成等） */
    private boolean hudDirty;

    /** 投弹点临时强加载区块（ESC 退出后玩家远离，否则实体刷不出来） */
    private final List<DropChunkLease> dropChunkLeases = new ArrayList<>();
    /**
     * 租约用自有票（不落盘）：setChunkForced 会写进 ForcedChunksSavedData，
     * 关服时租约在内存里丢了就永久强加载；到期解强制还会误解玩家自己 /forceload 的块。
     */
    private static final TicketType<ChunkPos> DROP_TICKET = TicketType.create(
            "radaraddon_carrier_drop", Comparator.comparingLong(ChunkPos::toLong));
    private static final int DROP_TICKET_RADIUS = 2;

    private static final class DropChunkLease {
        final int cx, cz;
        int untilTick;

        DropChunkLease(int cx, int cz, int untilTick) {
            this.cx = cx;
            this.cz = cz;
            this.untilTick = untilTick;
        }
    }

    private BlockPos boundBlock;
    /** 0 = 陆地固定甲板；非 0 = VS 舰船 ID（船坞坐标经 transform 跟船） */
    private long carrierShipId;
    private Vec3 shipyardOrigin = Vec3.ZERO;
    private Vec3 shipyardForward = new Vec3(0, 0, 1);
    private Vec3 shipyardRight = new Vec3(1, 0, 0);
    /** true=原点在飞行甲板方块上，不再 AABB 抬升 */
    private boolean deckAnchor;

    /** 本会话弹种/引信（不写全局 volatile） */
    private String bombKind = CarrierConfig.BOMB_HE;
    private int fuzeMode = CarrierConfig.FUZE_IMPACT;

    CarrierSession(int sessionId, CarrierSessionManager.Key blockKey) {
        this.sessionId = sessionId;
        this.blockKey = blockKey;
        if (blockKey != null) {
            this.boundBlock = blockKey.pos();
            this.dim = blockKey.dim();
        }
    }

    public int getSessionId() {
        return sessionId;
    }

    /** 调试/GhostLog：只读遍历机队 */
    public Iterable<CarrierSimPlane> debugPlanes() {
        return planes;
    }

    public void setBombKind(String kind) {
        this.bombKind = CarrierConfig.normalizeBombKind(kind);
    }

    public String getBombKind() {
        return bombKind == null || bombKind.isEmpty() ? CarrierConfig.BOMB_HE : bombKind;
    }

    public void setFuzeMode(int mode) {
        this.fuzeMode = mode == CarrierConfig.FUZE_TIMED ? CarrierConfig.FUZE_TIMED : CarrierConfig.FUZE_IMPACT;
    }

    public int getFuzeMode() {
        return fuzeMode == CarrierConfig.FUZE_TIMED ? CarrierConfig.FUZE_TIMED : CarrierConfig.FUZE_IMPACT;
    }

    public BlockPos getBoundBlock() {
        return boundBlock;
    }

    public boolean isBoundTo(BlockPos pos) {
        return boundBlock != null && boundBlock.equals(pos);
    }

    public boolean isActive() {
        return !planes.isEmpty();
    }

    public int planeCount() {
        return planes.size();
    }

    public boolean isShipBound() {
        return carrierShipId != 0;
    }

    public long getCarrierShipId() {
        return carrierShipId;
    }

    public String statusLine() {
        int d = 0, l = 0, c = 0, a = 0, r = 0;
        for (CarrierSimPlane p : planes) {
            switch (p.state) {
                case DECK -> d++;
                case LAUNCH -> l++;
                case CRUISE -> c++;
                case ATTACK -> a++;
                case RETURN, APPROACH, RECOVER -> r++;
            }
        }
        String ship = carrierShipId != 0 ? ("ship#" + carrierShipId) : "land";
        return String.format("planes=%d · deck=%d launch=%d orbit=%d attack=%d landing=%d · %s",
                planes.size(), d, l, c, a, r, ship);
    }

    /** 调试：各机 course/yaw/xfer/mocap 摘要 */
    public String orbitAttitudeStatus() {
        if (planes.isEmpty()) return "§e[Carrier] 无飞机";
        StringBuilder sb = new StringBuilder("§b[Carrier] orbit debug=");
        sb.append(CarrierConfig.DEBUG_ORBIT ? "ON" : "OFF");
        for (CarrierSimPlane p : planes) {
            if (p.state == CarrierPlaneState.DECK) continue;
            float body = CarrierSteer.toBodyYaw(p.yaw);
            float dYaw = CarrierSteer.shortestDeltaYaw(p.course, body);
            sb.append(String.format(
                    "\n§7#%d %s sq=%d transit=%s stage=%d kind=%s course=%.0f yawBody=%.0f Δ=%.0f r=%.0f",
                    p.id, p.state, p.squadronId,
                    p.orbitTransit ? "Y" : "N",
                    p.xferStage,
                    p.xferKind == null || p.xferKind.isEmpty() ? "-" : p.xferKind,
                    p.course, body, dYaw, p.radius));
            if (p.orbitTransit) {
                sb.append(String.format(" exit=(%.0f,%.0f) entry=(%.0f,%.0f) leg=%.0f",
                        p.xferExitX, p.xferExitZ, p.xferEntryX, p.xferEntryZ, p.xferLegCourse));
            }
            if (p.mocapBound || p.state == CarrierPlaneState.ATTACK
                    || p.state == CarrierPlaneState.RETURN
                    || p.state == CarrierPlaneState.APPROACH
                    || p.state == CarrierPlaneState.RECOVER) {
                sb.append(String.format(" mocap t=%.2f step=%.2f joined=%s scale=%.2f",
                        p.mocapTick, p.mocapStep, p.mocapJoined ? "Y" : "N", p.attackScale));
            }
        }
        return sb.toString();
    }

    /** 粒子：圆心/半径/切点/航迹方向 */
    private void debugOrbitVisuals(ServerLevel level) {
        if (tick % 5 != 0) return;
        DustParticleOptions cyan = new DustParticleOptions(new Vector3f(0.2f, 0.85f, 1f), 1.1f);
        DustParticleOptions amber = new DustParticleOptions(new Vector3f(1f, 0.7f, 0.15f), 1.2f);
        DustParticleOptions lime = new DustParticleOptions(new Vector3f(0.35f, 1f, 0.35f), 1.2f);
        DustParticleOptions magenta = new DustParticleOptions(new Vector3f(1f, 0.3f, 0.9f), 1.0f);
        for (CarrierSimPlane p : planes) {
            if (p.state != CarrierPlaneState.CRUISE && p.state != CarrierPlaneState.LAUNCH) continue;
            double cx = Double.isFinite(p.orbitCx) ? p.orbitCx : (deckOrigin != null ? deckOrigin.x : p.x);
            double cz = Double.isFinite(p.orbitCz) ? p.orbitCz : (deckOrigin != null ? deckOrigin.z : p.z);
            double cy = p.y;
            double r = Math.max(8.0, p.orbitTransit ? p.targetRadius : p.radius);
            int steps = 24;
            for (int i = 0; i < steps; i++) {
                double a = (Math.PI * 2.0 * i) / steps;
                level.sendParticles(cyan,
                        cx + Math.cos(a) * r, cy, cz + Math.sin(a) * r,
                        1, 0, 0, 0, 0);
            }
            level.sendParticles(ParticleTypes.END_ROD, cx, cy + 0.5, cz, 1, 0, 0.05, 0, 0);

            if (p.orbitTransit) {
                if (Double.isFinite(p.xferExitX)) {
                    level.sendParticles(amber, p.xferExitX, cy, p.xferExitZ, 3, 0.15, 0.15, 0.15, 0);
                }
                if (Double.isFinite(p.xferEntryX)) {
                    level.sendParticles(lime, p.xferEntryX, cy, p.xferEntryZ, 3, 0.15, 0.15, 0.15, 0);
                }
                // 航渡线段采样
                if (Double.isFinite(p.xferExitX) && Double.isFinite(p.xferEntryX)) {
                    for (int i = 1; i <= 6; i++) {
                        double t = i / 7.0;
                        double lx = Mth.lerp(t, p.xferExitX, p.xferEntryX);
                        double lz = Mth.lerp(t, p.xferExitZ, p.xferEntryZ);
                        level.sendParticles(magenta, lx, cy, lz, 1, 0, 0, 0, 0);
                    }
                }
            }

            // 机头/航迹短箭头
            double[] dir = new double[2];
            CarrierSteer.dirFromYaw(p.course, dir);
            for (int i = 1; i <= 4; i++) {
                level.sendParticles(ParticleTypes.CRIT,
                        p.x + dir[0] * i * 2.5, p.y, p.z + dir[1] * i * 2.5,
                        1, 0, 0, 0, 0);
            }
        }
    }

    public String spawnDeck(ServerPlayer player, ResourceLocation modelId, int count) {
        releaseAllDropChunkLeases(resolveLevel(player.server));
        clear();
        dropChunkLeases.clear();
        if (blockKey == null) boundBlock = null;
        dim = player.serverLevel().dimension().location();
        setupDeckFromPlayer(player);
        return finishSpawnDeck(player.server, modelId, count);
    }

    /** 航母方块：按方块朝向铺甲板（FACING = 舰艏方向）；若在 VS 船上则跟船运动 */
    public String spawnDeckFromBlock(ServerLevel level, BlockPos blockPos, Direction facing,
                                     ResourceLocation modelId, int count) {
        releaseAllDropChunkLeases(resolveLevel(level.getServer()));
        clear();
        dropChunkLeases.clear();
        boundBlock = blockPos.immutable();
        dim = level.dimension().location();
        setupDeckFromFacing(level, blockPos, facing);
        return finishSpawnDeck(level.getServer(), modelId, count);
    }

    private String finishSpawnDeck(MinecraftServer server, ResourceLocation modelId, int count) {
        int n = Math.max(1, Math.min(CarrierConfig.MAX_SLOTS, count));
        ResourceLocation model = modelId != null ? modelId : parseModel(CarrierConfig.DEFAULT_MODEL);
        for (int i = 0; i < n; i++) {
            CarrierSimPlane p = new CarrierSimPlane();
            p.id = nextId++;
            p.modelId = model;
            p.slot = i;
            p.state = CarrierPlaneState.DECK;
            p.turnaroundTicks = 0;
            p.reservedBomb = false;
            p.bombsLoaded = 0;
            p.gunAmmo = 0;
            p.reloadTicks = CarrierConfig.BOMB_RELOAD_TICKS;
            placeOnDeck(p);
            planes.add(p);
        }
        if (server != null) syncAll(server);
        String bind = carrierShipId != 0
                ? ("§bVS舰#" + carrierShipId + " · 甲板跟船")
                : "§7陆地甲板";
        return "§a[Carrier] 甲板 " + n + "/" + CarrierConfig.MAX_SLOTS + " 机位 · " + bind;
    }

    /**
     * 补机：不拆现有编队，向空机位补到 {@code capacity}（≤MAX_SLOTS）。
     */
    public String topUpDeck(ServerLevel level, BlockPos blockPos, Direction facing,
                            ResourceLocation modelId, int capacity) {
        if (blockKey != null) boundBlock = blockKey.pos();
        dim = level.dimension().location();
        setupDeckFromFacing(level, blockPos, facing, true);
        int cap = Math.max(1, Math.min(CarrierConfig.MAX_SLOTS, capacity));
        boolean[] used = new boolean[CarrierConfig.MAX_SLOTS];
        for (CarrierSimPlane p : planes) {
            if (p.slot >= 0 && p.slot < used.length) used[p.slot] = true;
        }
        ResourceLocation model = modelId != null ? modelId : parseModel(CarrierConfig.DEFAULT_MODEL);
        int added = 0;
        for (int slot = 0; slot < cap; slot++) {
            if (used[slot]) continue;
            if (planes.size() >= cap) break;
            CarrierSimPlane p = new CarrierSimPlane();
            p.id = nextId++;
            p.modelId = model;
            p.slot = slot;
            p.state = CarrierPlaneState.DECK;
            p.turnaroundTicks = 0;
            p.squadronId = 0;
            p.bombsLoaded = 0;
            p.gunAmmo = 0;
            p.reloadTicks = 0;
            placeOnDeck(p);
            planes.add(p);
            added++;
        }
        if (level.getServer() != null) syncAll(level.getServer());
        if (added == 0) return "§e机位已满（" + occupiedSlots() + "/" + cap + "）";
        return "§a[Carrier] 补机 +" + added + " · 占用 " + occupiedSlots() + "/" + cap;
    }

    /**
     * 将舰队裁到 capacity：优先拆未编队甲板机，再拆其它甲板机（高机位优先）。
     * 空中机不拆。返回实际拆除数。
     */
    public int trimToCapacity(int capacity) {
        int cap = Math.max(1, Math.min(CarrierConfig.MAX_SLOTS, capacity));
        int removed = 0;
        while (planes.size() > cap) {
            CarrierSimPlane victim = pickTrimVictim(true);
            if (victim == null) victim = pickTrimVictim(false);
            if (victim == null) break;
            planes.remove(victim);
            removed++;
            hudDirty = true;
        }
        return removed;
    }

    private CarrierSimPlane pickTrimVictim(boolean unassignedOnly) {
        CarrierSimPlane best = null;
        for (CarrierSimPlane p : planes) {
            if (p.state != CarrierPlaneState.DECK) continue;
            if (unassignedOnly && p.squadronId != 0) continue;
            if (best == null || p.slot > best.slot || (p.slot == best.slot && p.id > best.id)) {
                best = p;
            }
        }
        return best;
    }

    /**
     * 渐进组装：每次只加 1 架到空机位。
     * 总机数（甲板+空中）不超过 capacity；已上天占用的机位不补。
     * @return 1=成功加一架；0=已满/无需；-1=未就绪
     */
    public int assembleOnePlane(ServerLevel level, BlockPos blockPos, Direction facing,
                                ResourceLocation modelId, int capacity) {
        if (level == null) return -1;
        // boundBlock 必须始终是指挥台（会话 Key），甲板只用于 setup 原点
        if (blockKey != null) boundBlock = blockKey.pos();
        dim = level.dimension().location();
        setupDeckFromFacing(level, blockPos, facing, true);
        int cap = Math.max(1, Math.min(CarrierConfig.MAX_SLOTS, capacity));
        if (planes.size() >= cap) return 0;
        boolean[] used = new boolean[CarrierConfig.MAX_SLOTS];
        for (CarrierSimPlane p : planes) {
            if (p.slot >= 0 && p.slot < used.length) used[p.slot] = true;
        }
        int free = -1;
        for (int slot = 0; slot < cap; slot++) {
            if (!used[slot]) { free = slot; break; }
        }
        if (free < 0) return 0;
        ResourceLocation model = modelId != null ? modelId : parseModel(CarrierConfig.DEFAULT_MODEL);
        CarrierSimPlane p = new CarrierSimPlane();
        p.id = nextId++;
        p.modelId = model;
        p.slot = free;
        p.state = CarrierPlaneState.DECK;
        p.turnaroundTicks = 0;
        p.squadronId = 0;
        p.bombsLoaded = 0;
        p.gunAmmo = 0;
        // 立刻开始补第一枚（下一 tick 若弹库有弹就装上）
        p.reloadTicks = 0;
        placeOnDeck(p);
        planes.add(p);
        if (level.getServer() != null) syncAll(level.getServer());
        return 1;
    }

    public int countUnassignedDeck() {
        int n = 0;
        for (CarrierSimPlane p : planes) {
            if (p.state == CarrierPlaneState.DECK && p.squadronId == 0 && p.turnaroundTicks <= 0) n++;
        }
        return n;
    }

    /** HUD：显示到已占用中队号；有未编队甲板机时露出「下一空号」预览槽（勿用 maxId+1 造空洞幽灵队） */
    public int visibleSquadronCount() {
        int maxId = 0;
        int unassignedDeck = 0;
        for (CarrierSimPlane p : planes) {
            if (p.squadronId >= 1 && p.squadronId <= CarrierSquadron.MAX) {
                maxId = Math.max(maxId, p.squadronId);
            } else if (p.state == CarrierPlaneState.DECK) {
                unassignedDeck++;
            }
        }
        int preview = unassignedDeck > 0 ? nextPreviewSquadronId() : 0;
        int visible = Math.max(1, Math.max(maxId, preview));
        return Math.max(1, Math.min(CarrierSquadron.MAX, visible));
    }

    /** 下一支尚无所属机的中队（未编队甲板机的 UI 预览归属） */
    public int nextPreviewSquadronId() {
        boolean[] used = new boolean[CarrierSquadron.MAX + 1];
        for (CarrierSimPlane p : planes) {
            if (p.squadronId >= 1 && p.squadronId <= CarrierSquadron.MAX) {
                used[p.squadronId] = true;
            }
        }
        for (int id = 1; id <= CarrierSquadron.MAX; id++) {
            if (!used[id]) return id;
        }
        return 1;
    }

    public int occupiedSlots() {
        return planes.size();
    }

    /** bit i = 机位 i 有机 */
    public int slotMask() {
        int m = 0;
        for (CarrierSimPlane p : planes) {
            if (p.slot >= 0 && p.slot < CarrierConfig.MAX_SLOTS) m |= (1 << p.slot);
        }
        return m;
    }

    public int countReadyToLaunch() {
        int n = 0;
        for (CarrierSimPlane p : planes) {
            if (p.state == CarrierPlaneState.DECK && p.turnaroundTicks <= 0) n++;
        }
        return n;
    }

    public String startTest(ServerPlayer player, ResourceLocation modelId, int count) {
        releaseAllDropChunkLeases(resolveLevel(player.server));
        clear();
        dropChunkLeases.clear();
        setupDeckFromPlayer(player);
        int n = Math.max(1, Math.min(12, count));
        ResourceLocation model = modelId != null ? modelId : parseModel(CarrierConfig.DEFAULT_MODEL);
        for (int i = 0; i < n; i++) {
            CarrierSimPlane p = new CarrierSimPlane();
            p.id = nextId++;
            p.modelId = model;
            p.slot = i;
            p.state = CarrierPlaneState.CRUISE;
            p.phase = (float) (i * (Math.PI * 2.0 / n));
            p.radius = CarrierConfig.ORBIT_RADIUS + (i % 3) * 5.0;
            p.orbitAlt = CarrierConfig.ORBIT_ALT + (i % 4) * 2.0;
            p.targetRadius = p.radius;
            p.targetOrbitAlt = p.orbitAlt;
            p.moveSpeed = CarrierConfig.SPEED_ORBIT;
            p.targetMoveSpeed = CarrierConfig.SPEED_ORBIT;
            updateOrbitPose(p);
            planes.add(p);
        }
        syncAll(player.server);
        return "§a[Carrier] 圆周盘旋 " + n + " 架";
    }

    public String launchAll() {
        return launchWave(Integer.MAX_VALUE);
    }

    /** 中队起飞：从甲板取 size 架就绪机编入该队并滑跑 */
    public String launchSquadron(CarrierSquadron sq) {
        if (sq == null) return "§c无效中队";
        if (planes.isEmpty() || pattern == null) return "§c先组装甲板";
        // 已有本队空中机则不再从甲板抽（避免一队拆两次）
        int airborne = 0;
        for (CarrierSimPlane p : planes) {
            if (p.squadronId == sq.id && p.state != CarrierPlaneState.DECK) airborne++;
        }
        if (airborne > 0) {
            return "§e中队" + sq.id + " 已在空中（" + airborne + "）· 先召回再起飞";
        }
        int limit = Math.max(1, Math.min(8, sq.size));
        List<CarrierSimPlane> ready = new ArrayList<>();
        int cooling = 0;
        for (CarrierSimPlane p : planes) {
            if (p.state != CarrierPlaneState.DECK) continue;
            if (p.turnaroundTicks > 0) {
                cooling++;
                continue;
            }
            // 未编队或同队甲板机
            if (p.squadronId != 0 && p.squadronId != sq.id) continue;
            ready.add(p);
        }
        ready.sort(Comparator.comparingInt(p -> p.slot));
        if (ready.isEmpty()) {
            if (cooling > 0) return "§e甲板机周转中（" + cooling + " 架冷却）";
            return "§e没有可起飞的飞机";
        }
        if (ready.size() > limit) ready = ready.subList(0, limit);
        beginLaunch(ready, sq.id, sq.bombKind, sq.fuzeMode);
        return String.format("§a[Carrier] 中队%d 起飞 %d 架 · %s/%s",
                sq.id, ready.size(),
                CarrierConfig.bombKindShort(sq.bombKind),
                sq.fuzeMode == CarrierConfig.FUZE_TIMED ? "延时" : "碰炸");
    }

    /** 从甲板起飞至多 {@code max} 架（分波）；跳过周转冷却中 */
    public String launchWave(int max) {
        if (planes.isEmpty()) return "§c先组装甲板";
        if (pattern == null) return "§c先组装甲板";
        int limit = Math.max(1, max);
        List<CarrierSimPlane> ready = new ArrayList<>();
        int cooling = 0;
        for (CarrierSimPlane p : planes) {
            if (p.state != CarrierPlaneState.DECK) continue;
            if (p.turnaroundTicks > 0) {
                cooling++;
                continue;
            }
            ready.add(p);
        }
        ready.sort(Comparator.comparingInt(p -> p.slot));
        if (ready.isEmpty()) {
            if (cooling > 0) return "§e甲板机周转中（" + cooling + " 架冷却）";
            return "§e没有可起飞的飞机";
        }
        if (ready.size() > limit) ready = ready.subList(0, limit);
        beginLaunch(ready, 0, getBombKind(), getFuzeMode());
        int left = countReadyToLaunch();
        return String.format("§a[Carrier] 起飞 %d 架%s%s", ready.size(),
                left > 0 ? (" · 可再飞 " + left) : "",
                cooling > 0 ? (" · 冷却 " + cooling) : "");
    }

    private void beginLaunch(List<CarrierSimPlane> ready, int squadronId, String kind, int fuze) {
        int stagger = 0;
        double bow = bowAlong();
        String bomb = CarrierConfig.normalizeBombKind(kind);
        for (CarrierSimPlane p : ready) {
            if (squadronId > 0) p.squadronId = squadronId;
            p.bombKind = bomb;
            p.fuzeMode = fuze == CarrierConfig.FUZE_TIMED ? CarrierConfig.FUZE_TIMED : CarrierConfig.FUZE_IMPACT;
            // 鱼雷机一机一雷：起飞时裁掉多余机弹退回不在此做（甲板已按上限补）
            int cap = CarrierConfig.bombsPerPlane(bomb);
            if (p.bombsLoaded > cap) p.bombsLoaded = cap;
            p.state = CarrierPlaneState.LAUNCH;
            p.launchDelay = stagger * CarrierConfig.LAUNCH_STAGGER;
            p.launchSpool = CarrierConfig.LAUNCH_SPOOL_TICKS;
            p.gearState = 1f;
            p.pendingRecall = false;
            p.recallDelay = 0;
            p.orbitCx = Double.NaN;
            p.orbitCz = Double.NaN;
            p.trackShipId = 0;
            p.path = pattern.buildLaunchPath(deckSlotPos(p.slot), bow);
            p.pathDist = 0;
            p.rollDistEnd = estimateRollEnd(p.path);
            p.moveSpeed = CarrierConfig.SPEED_ROLL_START;
            p.targetMoveSpeed = CarrierConfig.SPEED_FLIGHT;
            stagger++;
        }
    }

    public String recallSquadron(int squadronId) {
        if (planes.isEmpty() || pattern == null) return "§c没有飞机";
        List<CarrierSimPlane> air = new ArrayList<>();
        for (CarrierSimPlane p : planes) {
            if (p.squadronId != squadronId) continue;
            if (p.state == CarrierPlaneState.CRUISE || p.state == CarrierPlaneState.LAUNCH
                    || p.state == CarrierPlaneState.ATTACK) {
                air.add(p);
            }
        }
        if (air.isEmpty()) return "§e中队" + squadronId + " 无可召回";
        for (CarrierSimPlane p : air) {
            if (p.state == CarrierPlaneState.ATTACK) {
                restoreReservedBomb(p);
                // 先退出攻击态，再统一改航回本舰
                p.state = CarrierPlaneState.CRUISE;
                p.mocapBound = false;
                p.mocapJoined = false;
                p.torpedoRun = false;
                p.strafeRun = false;
            }
            markRecallHome(p);
        }
        return String.format("§a[Carrier] 中队%d 召回 %d 架", squadronId, air.size());
    }

    /** 右键：选中中队飞往目标点再入盘旋（切线进出场，不瞬移） */
    public String orbitSquadron(int squadronId, Vec3 center) {
        if (center == null) return "§c无效坐标";
        if (planes.isEmpty() || pattern == null) return "§c没有飞机";
        int n = 0;
        for (CarrierSimPlane p : planes) {
            if (p.squadronId != squadronId) continue;
            if (!isAirborneState(p)) continue;
            if (p.state == CarrierPlaneState.ATTACK) {
                if (p.reservedBomb && !p.bombReleased) {
                    p.bombsLoaded = Math.min(CarrierConfig.bombsPerPlane(p.bombKind), p.bombsLoaded + 1);
                }
                p.reservedBomb = false;
                p.bombReleased = false;
                p.mocapBound = false;
            }
            double newCx = center.x;
            double newCz = center.z;
            p.trackShipId = 0;
            p.pendingRecall = false;
            p.forceLand = false;
            p.clearSquadronOnLand = false;
            p.targetRadius = CarrierConfig.ORBIT_RADIUS + (p.slot % 3) * 5.0;
            p.targetOrbitAlt = CarrierConfig.ORBIT_ALT + (p.slot % 4) * 2.0;
            p.targetMoveSpeed = CarrierConfig.SPEED_TRANSIT;
            if (p.moveSpeed < 0.2) p.moveSpeed = CarrierConfig.SPEED_FLIGHT * 0.5;
            p.state = CarrierPlaneState.CRUISE;
            p.path = null;
            p.yaw = Mth.wrapDegrees(p.yaw);
            if (!Float.isFinite(p.course)) {
                p.course = CarrierSteer.toBodyYaw(p.yaw);
            } else {
                p.course = Mth.wrapDegrees(p.course);
            }
            // 改航：从当前位置重算进场；已在 transit 也强制 entryOnly（begin 内判断）
            beginOrbitTransfer(p, newCx, newCz, !p.orbitTransit);
            n++;
        }
        if (n == 0) return "§e中队" + squadronId + " 无空中机可盘旋";
        return String.format("§a[Carrier] 中队%d 改航盘旋 (%.0f, %.0f) · %d 架",
                squadronId, center.x, center.z, n);
    }

    private static boolean isAirborneState(CarrierSimPlane p) {
        return p.state == CarrierPlaneState.CRUISE
                || p.state == CarrierPlaneState.LAUNCH
                || p.state == CarrierPlaneState.ATTACK;
    }

    public boolean hasAirborne(int squadronId) {
        for (CarrierSimPlane p : planes) {
            if (p.squadronId == squadronId && p.state != CarrierPlaneState.DECK) return true;
        }
        return false;
    }

    /** 作战中（起飞/盘旋/攻击）——着陆中允许改挂载/编制 */
    public boolean hasCombatAirborne(int squadronId) {
        for (CarrierSimPlane p : planes) {
            if (p.squadronId != squadronId) continue;
            if (p.state == CarrierPlaneState.LAUNCH
                    || p.state == CarrierPlaneState.CRUISE
                    || p.state == CarrierPlaneState.ATTACK) {
                return true;
            }
        }
        return false;
    }

    /** 中队俯冲轰炸 / 鱼雷攻击：优先跟踪 VS 船；立刻同步。approachYawDeg 已废弃（鱼雷自判航向） */
    public StrikeResult strikeSquadron(ServerLevel level, CarrierSquadron sq, Vec3 hint,
                                       long shipId, int ammoAvailable, float approachYawDeg) {
        if (sq == null) return new StrikeResult("§c无效中队", 0, 0);
        if (planes.isEmpty() || pattern == null) {
            return new StrikeResult("§c先组装甲板并起飞", 0, 0);
        }

        Vec3 target = hint;
        long track = shipId;
        if (level != null && track == 0 && hint != null) {
            track = nearestShipId(level, hint, 56.0);
        }
        if (level != null && track != 0) {
            var opt = VsShipCache.get(level, track);
            if (opt.isPresent()) target = opt.get().pos();
            else track = 0;
        }
        if (target == null) return new StrikeResult("§c无有效目标", 0, 0);

        boolean torpedo = CarrierConfig.isTorpedo(sq.bombKind);
        boolean gun = CarrierConfig.isGun(sq.bombKind);
        boolean lowRun = torpedo || gun;

        // 本队盘旋且有对应弹药；航弹/鱼雷无弹不再改走机炮
        List<CarrierSimPlane> ready = new ArrayList<>();
        for (CarrierSimPlane p : planes) {
            if (p.state != CarrierPlaneState.CRUISE || p.pendingRecall) continue;
            if (p.squadronId != sq.id) continue;
            if (gun) {
                if (p.gunAmmo > 0) ready.add(p);
            } else if (p.bombsLoaded > 0) {
                ready.add(p);
            }
        }
        ready.sort(Comparator.comparingInt(p -> p.slot));
        if (ready.isEmpty()) {
            if (gun) {
                return new StrikeResult("§e中队" + sq.id + " 无机炮弹 · 请等甲板补弹后再出击", 0, 0);
            }
            return new StrikeResult(torpedo
                    ? ("§e中队" + sq.id + " 鱼雷未挂载 · 请等甲板补弹后再出击")
                    : ("§e中队" + sq.id + " 无可出击机（需本队盘旋且有弹）"), 0, 0);
        }
        int limit = Math.min(ready.size(), Math.max(1, sq.size));
        if (ready.size() > limit) ready = ready.subList(0, limit);

        setBombKind(sq.bombKind);
        setFuzeMode(sq.fuzeMode);
        int stagger = 0;
        int ammoUsed = 0;
        for (CarrierSimPlane p : ready) {
            p.squadronId = sq.id;
            p.bombKind = CarrierConfig.normalizeBombKind(sq.bombKind);
            p.fuzeMode = sq.fuzeMode;
            p.orbitTransit = false;
            p.orbitSoftTicks = 0;
            p.state = CarrierPlaneState.ATTACK;
            p.strafeRun = false;
            p.strafeShots = 0;
            p.strafeFireCooldown = 0;
            if (gun) {
                // 机炮：与鱼雷同对正 + 同攻击直线（mocap），直线上连射
                p.attackStage = 0;
                p.torpedoRun = false;
                p.strafeRun = true;
                p.attackApproachYaw = 0f;
                p.reservedBomb = false;
                p.bombReleased = true;
                ammoUsed++;
            } else {
                // 航弹/鱼雷：stage0=外拉对正（弧线改出），禁止瞬转贴目标
                p.attackStage = 0;
                p.torpedoRun = torpedo;
                p.attackApproachYaw = 0f;
                p.bombsLoaded = Math.max(0, p.bombsLoaded - 1);
                p.reservedBomb = true;
                p.bombReleased = false;
                p.strafeRun = false;
                ammoUsed++;
            }
            p.attackDelay = stagger * (lowRun
                    ? Math.max(12, CarrierConfig.ATTACK_STAGGER / 2)
                    : CarrierConfig.ATTACK_STAGGER);
            p.targetX = target.x;
            p.targetY = target.y;
            p.targetZ = target.z;
            p.trackShipId = track;
            p.attackClosestHoriz = -1;
            p.attackPhaseTicks = 0;
            p.mocapTick = 0;
            p.mocapBound = false;
            p.mocapJoined = false;
            p.dubinsPath = null;
            p.dubinsS = 0;
            p.targetMoveSpeed = CarrierConfig.SPEED_ATTACK;
            // 不在此 faceToward：瞬转是角状弯/抽搐的主因
            stagger++;
        }
        if (level != null && level.getServer() != null) syncAll(level.getServer());
        String tgt = track != 0
                ? ("船#" + track)
                : String.format("(%.0f, %.0f, %.0f)", target.x, target.y, target.z);
        String mode = gun ? "机炮扫射" : (torpedo ? "鱼雷攻击" : "俯冲轰炸");
        return new StrikeResult(
                String.format("§a[Carrier] 中队%d %s %d 架 → %s · 机弹-%d",
                        sq.id, mode, ready.size(), tgt, ammoUsed),
                ammoUsed, ready.size());
    }

    /** 兼容旧调用 */
    public StrikeResult strikeSquadron(ServerLevel level, CarrierSquadron sq, Vec3 hint,
                                       long shipId, int ammoAvailable) {
        return strikeSquadron(level, sq, hint, shipId, ammoAvailable, 0f);
    }

    private static void faceToward(CarrierSimPlane p, double dx, double dz) {
        float body = CarrierSteer.yawFromDir(dx, dz);
        // 仅姿态：朝向目标，不位移（调用方自己推进）
        CarrierSteer.alignBankAttitude(p, body, 0f, CarrierConfig.TURN_RADIUS_TRANSIT);
    }

    /** 攻击结束/中止时：未投下的 reserved 机弹退回机上 */
    private static void restoreReservedBomb(CarrierSimPlane p) {
        if (p.reservedBomb && !p.bombReleased) {
            int cap = CarrierConfig.bombsPerPlane(p.bombKind);
            p.bombsLoaded = Math.min(cap, p.bombsLoaded + 1);
        }
        p.reservedBomb = false;
        p.bombReleased = false;
    }

    public int abortSquadronRefundAmmo(int squadronId) {
        int refund = 0;
        for (CarrierSimPlane p : planes) {
            if (p.squadronId != squadronId) continue;
            if (p.state == CarrierPlaneState.ATTACK) {
                if (p.reservedBomb && !p.bombReleased) {
                    p.bombsLoaded = Math.min(CarrierConfig.bombsPerPlane(p.bombKind), p.bombsLoaded + 1);
                    refund++; // 仅作消息计数，不再退弹库
                }
                p.reservedBomb = false;
                p.trackShipId = 0;
                p.strafeRun = false;
                enterOrbitFromCurrent(p);
                p.bombReleased = false;
                p.mocapBound = false;
            } else if (p.state == CarrierPlaneState.RETURN
                    || p.state == CarrierPlaneState.APPROACH
                    || p.state == CarrierPlaneState.RECOVER) {
                enterOrbitFromCurrent(p);
            }
            if (p.pendingRecall) {
                p.pendingRecall = false;
                p.recallDelay = 0;
            }
            p.forceLand = false;
            p.clearSquadronOnLand = false;
        }
        return refund;
    }

    /**
     * 解散中队：仅允许全员在甲板（未起飞）。空中编制请用召回/中止。
     */
    public String disbandSquadron(CarrierSquadron sq) {
        if (sq == null) return "§c无效中队";
        if (hasAirborne(sq.id)) {
            return "§c中队" + sq.id + " 有飞机在空中 · 解散仅用于未起飞中队 · 请先召回";
        }
        int n = 0;
        for (CarrierSimPlane p : planes) {
            if (p.squadronId != sq.id) continue;
            if (p.state != CarrierPlaneState.DECK) continue;
            p.squadronId = 0;
            p.forceLand = false;
            p.clearSquadronOnLand = false;
            p.pendingRecall = false;
            n++;
        }
        sq.size = 2;
        sq.status = CarrierSquadron.ST_READY;
        sq.liveCount = 0;
        sq.readyCount = 0;
        sq.coolCount = 0;
        sq.ammoLoaded = 0;
        sq.ammoMax = sq.size * CarrierConfig.ammoPerPlane(sq.bombKind);
        hudDirty = true;
        if (n == 0) return "§e中队" + sq.id + " 无甲板机 · 已清空编制槽";
        return String.format("§a[Carrier] 中队%d 已解散 · %d 架甲板机改未编队", sq.id, n);
    }

    /**
     * 并入：源队全部机改挂目标队。甲板/空中/俯冲中均可；
     * 不改 bombsLoaded / reservedBomb / bombReleased / 弹库。
     */
    public String mergeSquadron(CarrierSquadron src, CarrierSquadron dst) {
        if (src == null || dst == null) return "§c无效中队";
        if (src.id == dst.id) return "§e不能并入自己";
        int moved = 0;
        int air = 0;
        int deck = 0;
        int atk = 0;
        for (CarrierSimPlane p : planes) {
            if (p.squadronId != src.id) continue;
            p.squadronId = dst.id;
            moved++;
            if (p.state == CarrierPlaneState.DECK) deck++;
            else if (p.state == CarrierPlaneState.ATTACK) atk++;
            else if (isAirborneState(p)) air++;
        }
        if (moved == 0) {
            return "§e中队" + src.id + " 无所属机可并入";
        }
        int dstLive = 0;
        for (CarrierSimPlane p : planes) {
            if (p.squadronId == dst.id) dstLive++;
        }
        dst.size = Math.max(dst.size, Math.min(8, Math.max(1, dstLive)));
        src.size = 2;
        src.status = CarrierSquadron.ST_READY;
        src.liveCount = 0;
        src.readyCount = 0;
        src.coolCount = 0;
        src.ammoLoaded = 0;
        src.ammoMax = src.size * CarrierConfig.ammoPerPlane(src.bombKind);
        hudDirty = true;
        return String.format(
                "§a[Carrier] 中队%d → 中队%d · 并入 %d 架（甲板%d/空中%d/俯冲%d）· 机弹原样 · 编制%d",
                src.id, dst.id, moved, deck, air, atk, dst.size);
    }

    /** 刷新中队槽运行时统计（供 HUD） */
    public void fillSquadronRuntime(CarrierSquadron sq) {
        if (sq == null) return;
        int live = 0, ready = 0, cool = 0, air = 0, atk = 0, recall = 0;
        int ammo = 0;
        for (CarrierSimPlane p : planes) {
            if (p.squadronId != sq.id) continue;
            live++;
            if (CarrierConfig.isGun(sq.bombKind)) {
                ammo += Math.max(0, p.gunAmmo);
            } else {
                ammo += Math.max(0, p.bombsLoaded);
            }
            switch (p.state) {
                case DECK -> {
                    if (p.turnaroundTicks > 0) cool++;
                    else ready++;
                }
                case LAUNCH, CRUISE -> air++;
                case ATTACK -> atk++;
                case RETURN, APPROACH, RECOVER -> recall++;
            }
            if (p.pendingRecall && p.state == CarrierPlaneState.CRUISE) recall++;
        }
        // 未编队甲板机：归属「下一支待飞中队」预览；只计编制 size 架，避免鱼雷弹数显示成全甲板库存
        if (live == 0) {
            int preview = nextPreviewSquadronId();
            if (sq.id == preview) {
                int take = 0;
                int capPer = CarrierConfig.ammoPerPlane(sq.bombKind);
                boolean gun = CarrierConfig.isGun(sq.bombKind);
                for (CarrierSimPlane p : planes) {
                    if (p.state != CarrierPlaneState.DECK || p.squadronId != 0) continue;
                    if (take >= Math.max(1, sq.size)) break;
                    take++;
                    live++;
                    ammo += Math.max(0, Math.min(capPer, gun ? p.gunAmmo : p.bombsLoaded));
                    if (p.turnaroundTicks > 0) cool++;
                    else ready++;
                }
            }
        }
        sq.liveCount = live;
        sq.readyCount = ready;
        sq.coolCount = cool;
        sq.ammoLoaded = ammo;
        // 待飞预览 / 有机：按实机；空洞槽：按编制×单机挂载
        int planeCap = live > 0 ? live : Math.max(1, sq.size);
        sq.ammoMax = planeCap * CarrierConfig.ammoPerPlane(sq.bombKind);
        // 全员已在甲板 → 待命/周转（不要卡在「召回」）
        if (live > 0 && air == 0 && atk == 0 && recall == 0) {
            sq.status = (cool > 0 && ready == 0)
                    ? CarrierSquadron.ST_COOL
                    : CarrierSquadron.ST_READY;
        } else if (atk > 0) {
            sq.status = CarrierSquadron.ST_ATTACK;
        } else if (recall > 0) {
            sq.status = CarrierSquadron.ST_RECALL;
        } else if (air > 0) {
            sq.status = CarrierSquadron.ST_AIR;
        } else if (cool > 0 && ready == 0) {
            sq.status = CarrierSquadron.ST_COOL;
        } else {
            sq.status = CarrierSquadron.ST_READY;
        }
    }

    /**
     * 甲板补弹：航弹/鱼雷从弹库按上限补；机炮挂载只补机炮弹。
     * @return 本 tick 是否有变化（需推送 HUD）
     */
    public boolean tickDeckReload(com.yourname.radaraddon.block.entity.CarrierBlockEntity be) {
        if (be == null) return false;
        boolean changed = false;
        for (CarrierSimPlane p : planes) {
            if (p.state != CarrierPlaneState.DECK) continue;
            // 机弹种优先用本机，其次归属中队；未编队跟待飞预览队
            String kind = p.bombKind;
            if (p.squadronId > 0 && be.getSquadron(p.squadronId) != null) {
                kind = be.getSquadron(p.squadronId).bombKind;
                p.bombKind = CarrierConfig.normalizeBombKind(kind);
            } else if (p.squadronId == 0) {
                CarrierSquadron preview = be.getSquadron(nextPreviewSquadronId());
                if (preview != null) {
                    kind = preview.bombKind;
                    p.bombKind = CarrierConfig.normalizeBombKind(kind);
                }
            }
            kind = CarrierConfig.normalizeBombKind(kind);
            if (CarrierConfig.isGun(kind)) {
                // 机炮挂载：清空航弹/鱼雷，补满机炮弹
                if (p.bombsLoaded > 0) {
                    be.bombStock = Math.min(CarrierConfig.BOMB_STOCK_MAX, be.bombStock + p.bombsLoaded);
                    p.bombsLoaded = 0;
                    changed = true;
                }
                if (p.gunAmmo < CarrierConfig.STRAFE_AMMO_PER_PLANE) {
                    p.gunAmmo = CarrierConfig.STRAFE_AMMO_PER_PLANE;
                    p.reloadTicks = 0;
                    changed = true;
                }
                continue;
            }
            // 航弹/鱼雷：无机炮回退弹药
            if (p.gunAmmo != 0) {
                p.gunAmmo = 0;
                changed = true;
            }
            int cap = CarrierConfig.bombsPerPlane(kind);
            if (p.bombsLoaded > cap) {
                be.bombStock = Math.min(CarrierConfig.BOMB_STOCK_MAX,
                        be.bombStock + (p.bombsLoaded - cap));
                p.bombsLoaded = cap;
                changed = true;
            }
            if (p.bombsLoaded >= cap) {
                p.reloadTicks = 0;
                continue;
            }
            // 测试无限弹库：不检查、不扣减
            if (!CarrierConfig.BOMB_STOCK_INFINITE && be.bombStock <= 0) continue;
            if (p.reloadTicks > 0) {
                p.reloadTicks--;
                continue;
            }
            p.bombsLoaded++;
            if (!CarrierConfig.BOMB_STOCK_INFINITE) {
                be.bombStock = Math.max(0, be.bombStock - 1);
            }
            p.reloadTicks = p.bombsLoaded >= cap ? 0 : CarrierConfig.BOMB_RELOAD_TICKS;
            changed = true;
        }
        return changed;
    }

    /** 切换弹种/引信：退回机上弹到库，重新读秒，并同步机弹种/上限 */
    public void resetDeckMunition(int squadronId, com.yourname.radaraddon.block.entity.CarrierBlockEntity be) {
        if (be == null) return;
        CarrierSquadron sq = be.getSquadron(squadronId);
        String kind = sq != null ? CarrierConfig.normalizeBombKind(sq.bombKind) : CarrierConfig.BOMB_HE;
        int preview = nextPreviewSquadronId();
        for (CarrierSimPlane p : planes) {
            if (p.state != CarrierPlaneState.DECK) continue;
            // 本队机，或未编队且本槽是待飞预览队（勿改其它中队甲板）
            boolean mine = p.squadronId == squadronId
                    || (p.squadronId == 0 && squadronId == preview);
            if (!mine) continue;
            if (p.bombsLoaded > 0) {
                be.bombStock = Math.min(CarrierConfig.BOMB_STOCK_MAX, be.bombStock + p.bombsLoaded);
                p.bombsLoaded = 0;
            }
            p.bombKind = kind;
            if (CarrierConfig.isGun(kind)) {
                p.gunAmmo = CarrierConfig.STRAFE_AMMO_PER_PLANE;
                p.reloadTicks = 0;
            } else {
                p.gunAmmo = 0;
                p.reloadTicks = CarrierConfig.BOMB_RELOAD_TICKS;
            }
        }
        be.setChanged();
    }

    private static long nearestShipId(ServerLevel level, Vec3 near, double radius) {
        if (level == null || near == null) return 0;
        var list = VsShipCache.query(level, BlockPos.containing(near), radius, near.y - 40);
        if (list.isEmpty()) return 0;
        long best = 0;
        double bestD = radius * radius;
        for (var ship : list) {
            double d = ship.pos().distanceToSqr(near);
            if (d < bestD) {
                bestD = d;
                best = ship.id();
            }
        }
        return best;
    }

    /** 滑跑段终点弧长（并线+贴地），用于速度曲线 */
    private double estimateRollEnd(CarrierPath path) {
        if (path.isEmpty()) return 10;
        return Math.min(path.length() * 0.22, 8 + CarrierConfig.GROUND_ROLL_DIST);
    }

    public String recallAll() {
        return recallWave(Integer.MAX_VALUE);
    }

    /** 标记至多 {@code max} 架盘旋/起飞中的飞机进场 */
    public String recallWave(int max) {
        if (planes.isEmpty() || pattern == null) return "§c没有飞机";
        int limit = Math.max(1, max);
        List<CarrierSimPlane> air = new ArrayList<>();
        for (CarrierSimPlane p : planes) {
            if (p.state == CarrierPlaneState.CRUISE || p.state == CarrierPlaneState.LAUNCH) {
                if (!p.pendingRecall) air.add(p);
            }
        }
        air.sort(Comparator.comparingInt(p -> p.slot));
        if (air.isEmpty()) return "§e空中无可召回飞机";
        if (air.size() > limit) air = air.subList(0, limit);
        for (CarrierSimPlane p : air) {
            markRecallHome(p);
        }
        return String.format("§a[Carrier] 进场队列 +%d 架（前机停稳后下一架）", air.size());
    }

    /**
     * 召回：盘旋中心改回本舰，并重算切线进场；禁止只翻 orbitTransit 却沿用旧 entry（会直飞不停、无法着陆）。
     */
    private void markRecallHome(CarrierSimPlane p) {
        p.pendingRecall = true;
        p.recallDelay = 0;
        p.trackShipId = 0;
        p.targetRadius = CarrierConfig.ORBIT_RADIUS + (p.slot % 3) * 5.0;
        p.targetOrbitAlt = CarrierConfig.ORBIT_ALT + (p.slot % 4) * 2.0;
        if (deckOrigin == null) return;
        if (p.state == CarrierPlaneState.LAUNCH) {
            p.state = CarrierPlaneState.CRUISE;
        }
        if (p.state != CarrierPlaneState.CRUISE) return;
        p.yaw = Mth.wrapDegrees(p.yaw);
        if (!Float.isFinite(p.course)) {
            p.course = CarrierSteer.toBodyYaw(p.yaw);
        } else {
            p.course = Mth.wrapDegrees(p.course);
        }
        p.targetMoveSpeed = CarrierConfig.SPEED_TRANSIT;
        if (p.moveSpeed < 0.2) p.moveSpeed = CarrierConfig.SPEED_FLIGHT * 0.5;
        // 从当前位置进本舰圆；已在本舰盘旋则不必改航，等 along 到位直接进场
        boolean nearHomeOrbit = true;
        if (Double.isFinite(p.orbitCx) && Double.isFinite(p.orbitCz)) {
            double hx = p.orbitCx - deckOrigin.x;
            double hz = p.orbitCz - deckOrigin.z;
            nearHomeOrbit = hx * hx + hz * hz < 28.0 * 28.0;
        }
        if (!nearHomeOrbit || p.orbitTransit) {
            beginOrbitTransfer(p, deckOrigin.x, deckOrigin.z, false);
        } else {
            p.orbitCx = deckOrigin.x;
            p.orbitCz = deckOrigin.z;
        }
    }

    /**
     * 盘旋中的飞机对目标点挂弹攻击（错峰离场，投弹后回盘旋）。
     */
    public String strikeAt(Vec3 target) {
        return strikeWave(target, Integer.MAX_VALUE, Integer.MAX_VALUE).message();
    }

    public record StrikeResult(String message, int ammoUsed, int planesSent) {}

    /**
     * @param maxPlanes 分波上限
     * @param ammoAvailable 忽略（兼容旧 GUI）；实际扣机上 bombsLoaded
     */
    public StrikeResult strikeWave(Vec3 target, int maxPlanes, int ammoAvailable) {
        if (planes.isEmpty() || pattern == null) {
            return new StrikeResult("§c先组装甲板并起飞", 0, 0);
        }
        if (target == null) return new StrikeResult("§c无有效目标", 0, 0);
        int limit = Math.max(1, maxPlanes);
        List<CarrierSimPlane> ready = new ArrayList<>();
        for (CarrierSimPlane p : planes) {
            if (p.state != CarrierPlaneState.CRUISE || p.pendingRecall) continue;
            if (p.bombsLoaded <= 0) continue;
            ready.add(p);
        }
        ready.sort(Comparator.comparingInt(p -> p.slot));
        if (ready.isEmpty()) {
            return new StrikeResult("§e无可出击机（需盘旋且机上有弹 · 甲板从弹库补弹）", 0, 0);
        }
        if (ready.size() > limit) ready = ready.subList(0, limit);
        int stagger = 0;
        int ammoUsed = 0;
        for (CarrierSimPlane p : ready) {
            p.state = CarrierPlaneState.ATTACK;
            p.attackStage = 0;
            p.bombReleased = false;
            p.bombsLoaded = Math.max(0, p.bombsLoaded - 1);
            p.reservedBomb = true;
            ammoUsed++;
            p.attackDelay = stagger * CarrierConfig.ATTACK_STAGGER;
            p.targetX = target.x;
            p.targetY = target.y;
            p.targetZ = target.z;
            p.attackClosestHoriz = -1;
            p.attackPhaseTicks = 0;
            p.mocapTick = 0;
            p.mocapBound = false;
            p.targetMoveSpeed = CarrierConfig.SPEED_ATTACK;
            stagger++;
        }
        CarrierMocapClip clip = CarrierMocapClip.get();
        String msg = String.format(
                "§a[Carrier] mocap出击 %d 架 → (%.0f, %.0f, %.0f) · 机弹-%d\n§7轨=%s · %d帧 · 投弹tick=%d",
                ready.size(), target.x, target.y, target.z, ammoUsed,
                clip.id, clip.length(), clip.releaseTick);
        return new StrikeResult(msg, ammoUsed, ready.size());
    }

    public String strikeWave(Vec3 target, int max) {
        return strikeWave(target, max, Integer.MAX_VALUE).message();
    }

    /** @return 退回机上的枚数（消息用）；不改弹库 */
    public int abortMissionsRefundAmmo() {
        if (planes.isEmpty()) return 0;
        int refund = 0;
        for (CarrierSimPlane p : planes) {
            if (p.state == CarrierPlaneState.ATTACK) {
                int before = p.bombsLoaded;
                restoreReservedBomb(p);
                if (p.bombsLoaded > before) refund++;
                enterOrbitFromCurrent(p);
                p.mocapBound = false;
            } else if (p.state == CarrierPlaneState.RETURN
                    || p.state == CarrierPlaneState.APPROACH
                    || p.state == CarrierPlaneState.RECOVER) {
                enterOrbitFromCurrent(p);
            }
            if (p.pendingRecall) {
                p.pendingRecall = false;
                p.recallDelay = 0;
            }
        }
        return refund;
    }

    /** 清空前：机上弹 + 未投预留 → 应退回弹库的总数 */
    public int reclaimAllPlaneAmmo() {
        int refund = 0;
        for (CarrierSimPlane p : planes) {
            if (p.reservedBomb && !p.bombReleased) {
                refund++;
                p.reservedBomb = false;
            }
            refund += Math.max(0, p.bombsLoaded);
            p.bombsLoaded = 0;
            p.bombReleased = false;
        }
        return refund;
    }

    /** @deprecated 用 {@link #reclaimAllPlaneAmmo()} */
    @Deprecated
    public int reclaimReservedAmmo() {
        return reclaimAllPlaneAmmo();
    }

    /** 中止出击回盘旋；取消待进场；进场中断回盘旋 */
    public String abortMissions() {
        if (planes.isEmpty()) return "§c没有飞机";
        int before = 0;
        for (CarrierSimPlane p : planes) {
            if (p.state == CarrierPlaneState.ATTACK
                    || p.state == CarrierPlaneState.RETURN
                    || p.state == CarrierPlaneState.APPROACH
                    || p.state == CarrierPlaneState.RECOVER
                    || p.pendingRecall) before++;
        }
        int refund = abortMissionsRefundAmmo();
        if (before == 0) return "§e无可中止任务";
        return "§a[Carrier] 已中止 · 回盘旋/取消进场"
                + (refund > 0 ? (" · 退弹 " + refund) : "");
    }

    public int countState(CarrierPlaneState state) {
        int n = 0;
        for (CarrierSimPlane p : planes) {
            if (p.state == state) n++;
        }
        return n;
    }

    public int countLanding() {
        int n = 0;
        for (CarrierSimPlane p : planes) {
            if (p.state == CarrierPlaneState.RETURN
                    || p.state == CarrierPlaneState.APPROACH
                    || p.state == CarrierPlaneState.RECOVER) n++;
        }
        return n;
    }

    public int countPendingRecall() {
        int n = 0;
        for (CarrierSimPlane p : planes) {
            if (p.pendingRecall) n++;
        }
        return n;
    }

    public void clear() {
        planes.clear();
        tick = 0;
        pattern = null;
        // 方块绑定会话：保留 boundBlock / dim；临时命令会话可清绑定
        if (blockKey == null) {
            boundBlock = null;
        } else {
            boundBlock = blockKey.pos();
            dim = blockKey.dim();
        }
        carrierShipId = 0;
        shipyardOrigin = Vec3.ZERO;
        shipyardForward = new Vec3(0, 0, 1);
        shipyardRight = new Vec3(1, 0, 0);
        // dropChunkLeases 须经 releaseAllDropChunkLeases(level) 再清；无 level 时勿瞎 clear
    }

    public void clearAndNotify(MinecraftServer server) {
        ResourceLocation keep = dim;
        ServerLevel level = server != null ? resolveLevel(server) : null;
        releaseAllDropChunkLeases(level);
        clear();
        dropChunkLeases.clear();
        dim = keep;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            if (!sp.level().dimension().location().equals(dim)) continue;
            RadarAddonNetwork.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> sp),
                    new CarrierPlaneSyncPacket(sessionId, List.of(), true));
        }
    }

    public void serverTick(MinecraftServer server) {
        if (planes.isEmpty() && dropChunkLeases.isEmpty()) return;
        tick++;
        ServerLevel level = resolveLevel(server);
        if (level != null) tickDropChunkLeases(level);
        if (planes.isEmpty()) return;
        refreshDeckWorldFrame(level);
        for (CarrierSimPlane p : planes) tickPlane(level, p);
        if (CarrierConfig.DEBUG_ORBIT && level != null) debugOrbitVisuals(level);
        int syncEvery = CarrierConfig.SYNC_INTERVAL;
        // tick 卡时降同步频率：少发包省 MSPT，客户端靠外推补帧
        float mspt = server.getAverageTickTime();
        if (mspt >= CarrierConfig.SYNC_DEGRADE_HARD_MSPT) syncEvery = Math.max(syncEvery, 3);
        else if (mspt >= CarrierConfig.SYNC_DEGRADE_MSPT) syncEvery = Math.max(syncEvery, 2);
        if (tick % syncEvery == 0) syncAll(server);
    }

    /** 供 GhostAircraftRegistry 每 tick 重建接触点 */
    public void publishRadarContacts(Map<Long, GhostAircraftRegistry.Contact> into) {
        if (planes.isEmpty() || dim == null) return;
        for (CarrierSimPlane p : planes) {
            long id = GhostAircraftRegistry.makeId(sessionId, p.id);
            double vx = p.x - p.prevX;
            double vy = p.y - p.prevY;
            double vz = p.z - p.prevZ;
            into.put(id, new GhostAircraftRegistry.Contact(
                    id, sessionId, p.id, carrierShipId, dim, p.modelId,
                    new Vec3(p.x, p.y, p.z),
                    new Vec3(vx, vy, vz).scale(20.0), // 帧间格/tick → 雷达统一的 m/s
                    p.yaw, p.state.id));
            AircraftEchoSilhouette.ensureProjected(id, p.modelId);
        }
    }

    private ServerLevel resolveLevel(MinecraftServer server) {
        for (ServerLevel l : server.getAllLevels()) {
            if (l.dimension().location().equals(dim)) return l;
        }
        return server.overworld();
    }

    private void tickPlane(ServerLevel level, CarrierSimPlane p) {
        p.prevX = p.x;
        p.prevY = p.y;
        p.prevZ = p.z;
        // 各阶段常把 engineRot 写成 5~20 的「假转速」；渲染需要的是累加角度，否则螺旋桨会抽搐
        float propAngle = p.engineRot;
        switch (p.state) {
            case DECK -> {
                if (p.turnaroundTicks > 0) {
                    p.turnaroundTicks--;
                    if (p.turnaroundTicks == 0) hudDirty = true;
                }
                placeOnDeck(p);
            }
            case LAUNCH -> tickLaunch(p);
            case CRUISE -> tickCruise(p);
            case ATTACK -> tickAttack(level, p);
            case RETURN, APPROACH, RECOVER -> tickLanding(p);
        }
        applyPropellerSpin(p, propAngle);
        updateGearState(p);
        CarrierGhostFlightLogger.get().afterPlaneTick(this, p);
    }

    /**
     * 起落架平滑收放：甲板/滑跑/进近放下，离地与巡航/攻击收起。
     * WW 模型 {@code variable.gear_state}：1=轮子可见，0=收起。
     */
    private static void updateGearState(CarrierSimPlane p) {
        float want;
        switch (p.state) {
            case DECK, RECOVER -> want = 1f;
            case LAUNCH -> {
                boolean airborne = p.launchDelay <= 0 && p.launchSpool <= 0
                        && p.path != null
                        && p.pathDist >= p.rollDistEnd + CarrierConfig.GEAR_RETRACT_AFTER_ROLL;
                want = airborne ? 0f : 1f;
            }
            case RETURN, APPROACH -> want = 1f;
            default -> want = 0f; // CRUISE / ATTACK
        }
        float rate = CarrierConfig.GEAR_SLEW;
        if (p.state == CarrierPlaneState.LAUNCH && want < p.gearState) {
            rate = CarrierConfig.GEAR_SLEW * 0.85f;
        }
        if ((p.state == CarrierPlaneState.RETURN || p.state == CarrierPlaneState.APPROACH)
                && want > p.gearState) {
            rate = CarrierConfig.GEAR_SLEW * 1.15f;
        }
        if (want > p.gearState) {
            p.gearState = Math.min(want, p.gearState + rate);
        } else if (want < p.gearState) {
            p.gearState = Math.max(want, p.gearState - rate);
        }
    }

    /**
     * 把状态机写入的 engineRot（油门暗示 0~20，或旧版 tick*0.55 大数）转成累加桨叶角。
     * 甲板停车保持 0；滑跑暖机用小油门。
     */
    private static void applyPropellerSpin(CarrierSimPlane p, float angleBefore) {
        float hint = p.engineRot;
        if (p.state == CarrierPlaneState.DECK && hint <= 0.01f && p.launchDelay <= 0) {
            p.engineRot = 0f;
            return;
        }
        float throttle;
        if (hint <= 0.01f) {
            throttle = 0f;
        } else if (hint < 40f) {
            throttle = Mth.clamp(hint / 15f, 0.12f, 1.15f);
        } else {
            // 旧「tick * 0.55」写法：已是大角度，按巡航油门继续转
            throttle = 0.85f;
        }
        p.engineRot = angleBefore;
        if (throttle < 0.02f) {
            return;
        }
        float deg = Mth.lerp(Mth.clamp(throttle, 0f, 1f),
                CarrierConfig.PROP_DEG_PER_TICK_MIN, CarrierConfig.PROP_DEG_PER_TICK_MAX);
        if (throttle > 1f) {
            deg *= throttle;
        }
        p.engineRot += deg;
        // 防止 float 过大；保留连续相位（勿每 tick wrap 到 360，否则同步插值会抖）
        if (p.engineRot > 1_000_000f) {
            p.engineRot -= 1_000_000f;
        }
    }

    private void tickLaunch(CarrierSimPlane p) {
        // 错峰等待：停机位、轮放下、怠速
        if (p.launchDelay > 0) {
            p.launchDelay--;
            placeOnDeck(p);
            p.engineRot = 3.5f;
            p.gearState = 1f;
            return;
        }
        // 暖车开场：带刹加油门，桨叶爬升，仍停在机位
        if (p.launchSpool > 0) {
            placeOnDeck(p);
            float u = 1f - (p.launchSpool / (float) Math.max(1, CarrierConfig.LAUNCH_SPOOL_TICKS));
            u = u * u * (3f - 2f * u);
            p.engineRot = 4f + u * 12f;
            p.pitch = Mth.lerp(u, 0f, -1.2f);
            p.roll = 0f;
            p.moveSpeed = 0;
            p.gearState = 1f;
            p.launchSpool--;
            if (p.launchSpool == 0) {
                // 松刹：给一点初速，避免从静止硬拽
                p.moveSpeed = CarrierConfig.SPEED_ROLL_START * 1.15;
            }
            return;
        }
        if (p.path == null || p.path.isEmpty()) {
            enterOrbitFromCurrent(p);
            return;
        }

        // 滑跑加速；离地后继续缓加速到巡航，禁止段末突然跳速
        if (p.moveSpeed <= 0) p.moveSpeed = CarrierConfig.SPEED_ROLL_START;
        double targetSpd = CarrierConfig.SPEED_FLIGHT;
        if (p.pathDist < p.rollDistEnd) {
            float k = (float) Mth.clamp(p.pathDist / Math.max(1.0, p.rollDistEnd), 0, 1);
            // 松刹后前段稍猛，模拟全油滑跑
            float kick = k < 0.35f ? 1.12f : 1f;
            targetSpd = Mth.lerp(k, CarrierConfig.SPEED_ROLL_START * kick, CarrierConfig.SPEED_FLIGHT);
        }
        p.moveSpeed = approachSpeed(p.moveSpeed, targetSpd);
        double spd = p.moveSpeed;

        p.pathDist = Math.min(p.path.length(), p.pathDist + spd);
        CarrierPath.Sample s = p.path.sample(p.pathDist);
        p.x = s.x;
        p.y = Math.max(deckOrigin.y + 0.15, s.y);
        p.z = s.z;
        p.course = s.yaw;
        p.yaw = CarrierSteer.toRenderYaw(s.yaw);
        // 轮上略平，离地后跟路径俯仰
        if (p.pathDist < p.rollDistEnd) {
            p.pitch = Mth.lerp(0.15f, p.pitch, Mth.clamp(s.pitch * 0.35f, -4f, 1f));
        } else {
            p.pitch = Mth.clamp(s.pitch, -12f, 2f);
        }

        float bank = 0f;
        if (Math.abs(s.signedCurvature) > 0.002f) {
            bank = Mth.clamp(s.signedCurvature * 350f * (float) spd,
                    -CarrierConfig.ORBIT_BANK - 4f, CarrierConfig.ORBIT_BANK + 4f);
        }
        p.roll = bank;
        p.engineRot = 10f + (float) (spd * 7f);

        if (p.pathDist >= p.path.length() - 0.05) {
            enterOrbitFromCurrent(p);
        }
    }

    /**
     * 攻击结束接入盘旋：位置不瞬移；姿态限速交接（保留出攻击瞬间机头/航迹，不硬贴 attackFwd）。
     */
    private void enterOrbitFromCurrent(CarrierSimPlane p) {
        double cx = Double.isFinite(p.orbitCx) ? p.orbitCx : deckOrigin.x;
        double cz = Double.isFinite(p.orbitCz) ? p.orbitCz : deckOrigin.z;
        double dx = p.x - cx;
        double dz = p.z - cz;
        double rad = Math.sqrt(dx * dx + dz * dz);
        if (rad < 5) {
            rad = CarrierConfig.ORBIT_RADIUS;
            p.phase = 0;
        } else {
            p.phase = (float) Math.atan2(dz, dx);
        }
        p.radius = Math.max(8.0, rad);
        p.targetRadius = CarrierConfig.ORBIT_RADIUS + (p.slot % 3) * 5.0;
        p.orbitAlt = Math.max(10, p.y - deckOrigin.y);
        p.targetOrbitAlt = CarrierConfig.ORBIT_ALT + (p.slot % 4) * 2.0;
        if (p.moveSpeed < 0.15) p.moveSpeed = CarrierConfig.SPEED_FLIGHT;
        p.moveSpeed = Mth.clamp(p.moveSpeed, 0.35, CarrierConfig.SPEED_TRANSIT);
        p.targetMoveSpeed = CarrierConfig.SPEED_TRANSIT;
        p.orbitRejoinTicks = 0;
        p.state = CarrierPlaneState.CRUISE;
        p.path = null;
        p.trackShipId = 0;
        p.torpedoRun = false;
        p.strafeRun = false;
        p.strafeShots = 0;
        p.strafeFireCooldown = 0;
        p.mocapBound = false;
        p.mocapJoined = false;
        p.mocapTick = 0;
        // 用当前机头作航迹角，禁止用 attackFwd 拧 yaw
        p.yaw = Mth.wrapDegrees(p.yaw);
        p.course = CarrierSteer.toBodyYaw(p.yaw);
        // 俯仰/滚转限速靠向巡航，避免俯冲末瞬间拍平
        float cruisePitch = -4f;
        float cruiseRoll = 0f;
        p.pitch += Mth.clamp(cruisePitch - p.pitch, -8f, 8f);
        p.roll += Mth.clamp(cruiseRoll - p.roll, -10f, 10f);
        beginOrbitTransfer(p, cx, cz, false);
    }

    /**
     * @param fromExistingOrbit true=从当前盘旋圆切出再进新圆；false=仅进场
     */
    private void beginOrbitTransfer(CarrierSimPlane p, double newCx, double newCz, boolean fromExistingOrbit) {
        double wantR = Math.max(8.0, p.targetRadius);
        float courseBody = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        p.course = courseBody;

        CarrierOrbitTransfer.Plan plan;
        if (fromExistingOrbit && !p.orbitTransit && p.xferStage == 0
                && Double.isFinite(p.orbitCx) && Double.isFinite(p.orbitCz)
                && p.state == CarrierPlaneState.CRUISE) {
            double oldR = Math.max(8.0, p.radius);
            plan = CarrierOrbitTransfer.compute(
                    p.orbitCx, p.orbitCz, oldR,
                    newCx, newCz, wantR,
                    p.x, p.z, courseBody, CarrierConfig.ORBIT_CCW);
            p.xferOldCx = p.orbitCx;
            p.xferOldCz = p.orbitCz;
            p.xferOldR = oldR;
        } else {
            plan = CarrierOrbitTransfer.entryOnly(
                    newCx, newCz, wantR, p.x, p.z, courseBody, CarrierConfig.ORBIT_CCW);
            p.xferOldCx = Double.NaN;
            p.xferOldCz = Double.NaN;
            p.xferOldR = 0;
        }

        p.orbitCx = newCx;
        p.orbitCz = newCz;
        p.orbitTransit = true;
        p.orbitSoftTicks = 0;
        p.xferTicks = 0;
        p.xferKind = plan.kind;
        p.xferExitX = plan.exitX;
        p.xferExitZ = plan.exitZ;
        p.xferEntryX = plan.entryX;
        p.xferEntryZ = plan.entryZ;
        p.xferLegCourse = Mth.wrapDegrees(plan.legCourseDeg);
        p.xferExitPhase = plan.exitPhase;
        p.xferEntryPhase = plan.entryPhase;

        double nowDist = Math.sqrt((p.x - newCx) * (p.x - newCx) + (p.z - newCz) * (p.z - newCz));
        double entryDist = plan.valid
                ? Math.sqrt((plan.entryX - p.x) * (plan.entryX - p.x) + (plan.entryZ - p.z) * (plan.entryZ - p.z))
                : 0;
        double minLeg = CarrierSteer.turnRadiusFor(p) * 0.85;
        // 圆内 / 过近 / 切点太近：泪滴外拉再切线（ICAO offset / teardrop），禁止硬贴圆
        boolean tooTight = !plan.valid
                || "INSIDE".equals(plan.kind)
                || nowDist < wantR * 0.92
                || (plan.valid && entryDist < minLeg);
        if (tooTight) {
            armTeardropOutbound(p, newCx, newCz, wantR);
            return;
        }

        boolean needExitArc = fromExistingOrbit
                && Double.isFinite(p.xferOldCx)
                && !"POINT_TANGENT".equals(plan.kind)
                && !"INSIDE".equals(plan.kind);
        if (needExitArc) {
            p.xferStage = 1;
            p.dubinsPath = null;
            p.dubinsS = 0;
        } else {
            p.xferStage = 2;
            armDubinsToEntry(p);
        }

        if (CarrierConfig.DEBUG_ORBIT) {
            RadarAddonMod.LOGGER.info(
                    "[CarrierOrbit] plane#{} {} stage={} dubins={} exit=({}, {}) entry=({}, {}) leg={} score={}",
                    p.id, plan.kind, p.xferStage,
                    p.dubinsPath != null && p.dubinsPath.valid ? p.dubinsPath.word : "-",
                    String.format("%.1f", p.xferExitX), String.format("%.1f", p.xferExitZ),
                    String.format("%.1f", p.xferEntryX), String.format("%.1f", p.xferEntryZ),
                    String.format("%.1f", p.xferLegCourse), String.format("%.1f", plan.score));
        }
    }

    /** 为进场点生成 Dubins 轨（当前位姿 → 进场点+切向航向） */
    private void armDubinsToEntry(CarrierSimPlane p) {
        float courseBody = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        double rho = CarrierSteer.turnRadiusFor(p);
        p.dubinsPath = CarrierDubins.shortest(
                p.x, p.z, courseBody,
                p.xferEntryX, p.xferEntryZ, p.xferLegCourse,
                rho);
        p.dubinsS = 0;
        if (p.dubinsPath.valid) {
            p.xferKind = (p.xferKind == null ? "" : p.xferKind) + "+DUBINS:" + p.dubinsPath.word;
        }
    }

    /**
     * 圆内/过近：沿径向偏置 30° 外拉（ICAO offset / FAA teardrop 精神），
     * 飞出到 wantR×{@code ORBIT_TEARDROP_OUT_FRAC} 后再算切线+Dubins。
     */
    private void armTeardropOutbound(CarrierSimPlane p, double cx, double cz, double wantR) {
        p.orbitCx = cx;
        p.orbitCz = cz;
        p.orbitTransit = true;
        p.xferStage = 3;
        p.xferTicks = 0;
        p.dubinsPath = null;
        p.dubinsS = 0;
        double dx = p.x - cx;
        double dz = p.z - cz;
        double dist = Math.sqrt(dx * dx + dz * dz);
        float radialOut;
        if (dist > 1e-3) {
            radialOut = CarrierSteer.yawFromDir(dx, dz);
        } else {
            radialOut = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        }
        // holding side 30°：CCW 盘旋取 −30°，CW 取 +30°
        float offset = CarrierConfig.ORBIT_CCW ? -30f : 30f;
        p.xferLegCourse = Mth.wrapDegrees(radialOut + offset);
        p.xferKind = "TEARDROP";
        double outR = wantR * CarrierConfig.ORBIT_TEARDROP_OUT_FRAC;
        double go = Math.max(outR - dist + 24.0, wantR * 0.55);
        double[] d = new double[2];
        CarrierSteer.dirFromYaw(p.xferLegCourse, d);
        p.xferExitX = p.x;
        p.xferExitZ = p.z;
        p.xferEntryX = p.x + d[0] * go;
        p.xferEntryZ = p.z + d[1] * go;
        p.phase = (float) Math.atan2(p.z - cz, p.x - cx);
        p.radius = Math.max(1.0, dist);
        if (CarrierConfig.DEBUG_ORBIT) {
            RadarAddonMod.LOGGER.info(
                    "[CarrierOrbit] plane#{} TEARDROP out course={} dist={}/{}",
                    p.id, String.format("%.1f", p.xferLegCourse),
                    String.format("%.1f", dist), String.format("%.1f", outR));
        }
    }

    /** 泪滴外拉：飞出保护区后再切线进场 */
    private void tickTeardropOutbound(CarrierSimPlane p) {
        double cx = Double.isFinite(p.orbitCx) ? p.orbitCx : deckOrigin.x;
        double cz = Double.isFinite(p.orbitCz) ? p.orbitCz : deckOrigin.z;
        double wantR = Math.max(8.0, p.targetRadius);
        double dist = Math.sqrt((p.x - cx) * (p.x - cx) + (p.z - cz) * (p.z - cz));
        double outR = wantR * CarrierConfig.ORBIT_TEARDROP_OUT_FRAC;

        p.targetMoveSpeed = CarrierConfig.SPEED_TRANSIT;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed, CarrierConfig.SPEED_TRANSIT_ACCEL);
        CarrierSteer.flyBankToTurn(p, p.xferLegCourse, CarrierSteer.turnRadiusFor(p), CarrierConfig.ORBIT_BANK);

        double wantY = deckOrigin.y + p.targetOrbitAlt;
        p.y = Mth.lerp(0.06, p.y, wantY);
        p.orbitAlt = Math.max(10, p.y - deckOrigin.y);
        p.pitch = Mth.lerp(0.12f, p.pitch, -4f);
        p.engineRot = 10f + (float) (p.moveSpeed * 6f);
        p.phase = (float) Math.atan2(p.z - cz, p.x - cx);
        p.radius = Math.max(1.0, dist);

        boolean farEnough = dist >= outR;
        boolean timedOut = p.xferTicks >= CarrierConfig.ORBIT_TEARDROP_MAX_TICKS;
        if (!farEnough && !timedOut) {
            return;
        }

        float courseBody = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        CarrierOrbitTransfer.Plan plan = CarrierOrbitTransfer.entryOnly(
                cx, cz, wantR, p.x, p.z, courseBody, CarrierConfig.ORBIT_CCW);
        if (!plan.valid || "INSIDE".equals(plan.kind)) {
            // 仍偏紧：再延一段外拉
            armTeardropOutbound(p, cx, cz, wantR);
            p.xferTicks = Math.min(p.xferTicks, CarrierConfig.ORBIT_TEARDROP_MAX_TICKS / 2);
            return;
        }
        p.xferKind = "TEARDROP→" + plan.kind;
        p.xferExitX = plan.exitX;
        p.xferExitZ = plan.exitZ;
        p.xferEntryX = plan.entryX;
        p.xferEntryZ = plan.entryZ;
        p.xferLegCourse = Mth.wrapDegrees(plan.legCourseDeg);
        p.xferExitPhase = plan.exitPhase;
        p.xferEntryPhase = plan.entryPhase;
        p.xferStage = 2;
        armDubinsToEntry(p);
        if (CarrierConfig.DEBUG_ORBIT) {
            RadarAddonMod.LOGGER.info(
                    "[CarrierOrbit] plane#{} teardrop→entry {} dubins={}",
                    p.id, plan.kind,
                    p.dubinsPath != null && p.dubinsPath.valid ? p.dubinsPath.word : "-");
        }
    }

    private void tickCruise(CarrierSimPlane p) {
        // 召回：允许从 transit 直接切进场（大转弯半径时入轨可能卡住，不能干等）
        if (p.pendingRecall && isNextLandingCandidate(p) && canBeginLanding(p)) {
            p.pendingRecall = false;
            p.orbitTransit = false;
            p.xferStage = 0;
            beginLanding(p);
            return;
        }
        if (p.orbitTransit) {
            tickOrbitTransit(p);
            // transit 过久仍召回：强制就近进场，避免永远转圈
            if (p.pendingRecall && p.xferTicks > CarrierConfig.LAND_RECALL_TRANSIT_MAX
                    && isNextLandingCandidate(p)) {
                p.pendingRecall = false;
                p.orbitTransit = false;
                p.xferStage = 0;
                beginLanding(p);
            }
            return;
        }
        // 入轨软混合：自由飞靠半径/坡度，禁止瞬切盘旋动画
        if (p.orbitSoftTicks > 0) {
            tickOrbitSoftJoin(p);
            p.engineRot = tick * 0.55f;
            return;
        }
        p.radius = Mth.lerp(CarrierConfig.ORBIT_RADIUS_LERP, p.radius, p.targetRadius);
        p.orbitAlt = Mth.lerp(CarrierConfig.ORBIT_RADIUS_LERP, p.orbitAlt, p.targetOrbitAlt);
        p.targetMoveSpeed = CarrierConfig.SPEED_ORBIT;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
        double r = Math.max(8.0, p.radius);
        p.phase += (float) (p.moveSpeed / r) * (CarrierConfig.ORBIT_CCW ? 1f : -1f);
        updateOrbitPose(p);
        p.engineRot = tick * 0.55f;
    }

    /** 切线进出场：EXIT_ARC → LEG → 切向并入；圆内走 TEARDROP */
    private void tickOrbitTransit(CarrierSimPlane p) {
        p.xferTicks++;
        double cx = Double.isFinite(p.orbitCx) ? p.orbitCx : deckOrigin.x;
        double cz = Double.isFinite(p.orbitCz) ? p.orbitCz : deckOrigin.z;
        double wantR = Math.max(8.0, p.targetRadius);

        if (p.xferStage == 3) {
            tickTeardropOutbound(p);
            return;
        }

        if (p.xferStage == 1 && Double.isFinite(p.xferOldCx)) {
            tickTransferExitArc(p);
            return;
        }

        // stage 2 (or default): fly toward entry along leg course
        double adx = p.xferEntryX - p.x;
        double adz = p.xferEntryZ - p.z;
        double alen = Math.sqrt(adx * adx + adz * adz);

        double rdx = p.x - cx;
        double rdz = p.z - cz;
        double dist = Math.sqrt(rdx * rdx + rdz * rdz);
        float tangBody = tangentialCourse(p.phase, CarrierConfig.ORBIT_CCW);
        float courseBody = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        float courseErr = Math.abs(CarrierSteer.shortestDeltaYaw(courseBody, tangBody));

        boolean nearRadially = Math.abs(dist - wantR) <= CarrierConfig.ORBIT_JOIN_SLACK && dist > 4.0;
        boolean nearEntry = alen < Math.max(6.0, CarrierConfig.ORBIT_JOIN_SLACK * 0.65);
        boolean courseOk = courseErr <= CarrierConfig.ORBIT_JOIN_COURSE_OK;

        // 必须靠近目标半径才允许入轨（禁止远距离 alen≈0 假入轨）
        double radialBand = Math.max(wantR * CarrierConfig.ORBIT_JOIN_RADIAL_FRAC,
                CarrierConfig.ORBIT_JOIN_SLACK * 2.0);
        boolean nearWantR = Math.abs(dist - wantR) <= radialBand && dist > 4.0;

        double[] legDir = new double[2];
        CarrierSteer.dirFromYaw(p.xferLegCourse, legDir);
        double pastEntry = (p.x - p.xferEntryX) * legDir[0] + (p.z - p.xferEntryZ) * legDir[1];
        boolean overshot = pastEntry > 4.0 && nearWantR && courseOk;
        // 禁止 courseErr≤55 / alen<40 假入轨：必须切向对准
        boolean radialCatch = nearRadially && courseOk && nearWantR;
        boolean closeToEntry = alen < 5.0 && nearWantR && courseOk;

        if (radialCatch || (nearEntry && courseOk && nearWantR) || closeToEntry || overshot) {
            tryJoinOrbit(p, cx, cz, wantR);
            return;
        }

        // 进场卡住（过近又对不准）：改泪滴外拉重规划
        if (p.xferTicks > 160 && dist < wantR * 1.25 && !courseOk) {
            armTeardropOutbound(p, cx, cz, wantR);
            return;
        }

        double joinBand = Math.max(24.0, CarrierConfig.ORBIT_JOIN_SLACK * 4.0);
        float nearT = (float) Mth.clamp(1.0 - Math.abs(dist - wantR) / joinBand, 0.0, 1.0);
        p.targetMoveSpeed = Mth.lerp(nearT, CarrierConfig.SPEED_TRANSIT, CarrierConfig.SPEED_ORBIT);
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed, CarrierConfig.SPEED_TRANSIT_ACCEL);

        double turnR = CarrierSteer.turnRadiusFor(p);
        float wantCourse;
        if (p.dubinsPath != null && p.dubinsPath.valid && p.dubinsS < p.dubinsPath.total - 0.5) {
            double[] lx = new double[2];
            float[] ly = new float[1];
            CarrierDubins.lookahead(p.dubinsPath, p.dubinsS, CarrierConfig.DUBINS_LOOKAHEAD, lx, ly);
            double ldx = lx[0] - p.x;
            double ldz = lx[1] - p.z;
            if (ldx * ldx + ldz * ldz > 0.25) {
                wantCourse = CarrierSteer.yawFromDir(ldx, ldz);
            } else {
                wantCourse = ly[0];
            }
            // 接近终点：贴切向
            if (p.dubinsS > p.dubinsPath.total - CarrierConfig.DUBINS_LOOKAHEAD * 1.5) {
                wantCourse = CarrierSteer.blendYaw(wantCourse, tangBody, 0.45f);
            }
            CarrierSteer.flyBankToTurn(p, wantCourse, turnR, CarrierConfig.ORBIT_BANK);
            p.dubinsS = Math.min(p.dubinsPath.total, p.dubinsS + p.moveSpeed);
        } else {
            if (alen > 1e-3) {
                wantCourse = p.xferLegCourse;
                if (alen < 28.0) {
                    float blend = (float) Mth.clamp(1.0 - alen / 28.0, 0, 1);
                    wantCourse = p.xferLegCourse + CarrierSteer.shortestDeltaYaw(p.xferLegCourse, tangBody) * blend;
                }
            } else {
                wantCourse = tangBody;
            }
            CarrierSteer.flyBankToTurn(p, wantCourse, turnR, CarrierConfig.ORBIT_BANK);
        }

        double wantY = deckOrigin.y + p.targetOrbitAlt;
        p.y = Mth.lerp(0.06, p.y, wantY);
        p.orbitAlt = Math.max(10, p.y - deckOrigin.y);

        p.pitch = Mth.lerp(0.12f, p.pitch, -4f);
        p.engineRot = 10f + (float) (p.moveSpeed * 6f);

        // 刷新相位估计（供切向计算）
        p.phase = (float) Math.atan2(p.z - cz, p.x - cx);
    }

    /** 沿旧圆盘旋到出场点 */
    private void tickTransferExitArc(CarrierSimPlane p) {
        double ocx = p.xferOldCx;
        double ocz = p.xferOldCz;
        double or = Math.max(8.0, p.xferOldR);
        p.targetMoveSpeed = CarrierConfig.SPEED_ORBIT;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
        p.phase += (float) (p.moveSpeed / or) * (CarrierConfig.ORBIT_CCW ? 1f : -1f);

        p.x = ocx + Math.cos(p.phase) * or;
        p.z = ocz + Math.sin(p.phase) * or;
        p.y = Mth.lerp(0.08, p.y, deckOrigin.y + p.targetOrbitAlt);
        p.orbitAlt = Math.max(10, p.y - deckOrigin.y);

        float tang = tangentialCourse(p.phase, CarrierConfig.ORBIT_CCW);
        float wantBank = CarrierConfig.ORBIT_CCW ? CarrierConfig.ORBIT_BANK : -CarrierConfig.ORBIT_BANK;
        CarrierSteer.alignBankAttitude(p, tang, wantBank, or);
        p.pitch = Mth.lerp(0.15f, p.pitch, -3f);
        p.engineRot = tick * 0.55f;

        if (CarrierOrbitTransfer.nearPhase(p.phase, p.xferExitPhase, CarrierConfig.ORBIT_EXIT_PHASE_SLACK)) {
            p.xferStage = 2;
            armDubinsToEntry(p);
            float legBank = Mth.clamp(
                    CarrierSteer.shortestDeltaYaw(p.course, p.xferLegCourse) * CarrierConfig.BANK_ERR_GAIN,
                    -CarrierConfig.ORBIT_BANK, CarrierConfig.ORBIT_BANK);
            CarrierSteer.alignBankAttitude(p, p.xferLegCourse, legBank, CarrierSteer.turnRadiusFor(p));
            if (CarrierConfig.DEBUG_ORBIT) {
                RadarAddonMod.LOGGER.info("[CarrierOrbit] plane#{} exit→leg dubins={}",
                        p.id, p.dubinsPath != null && p.dubinsPath.valid ? p.dubinsPath.word : "-");
            }
        }
    }

    private void tryJoinOrbit(CarrierSimPlane p, double cx, double cz, double wantR) {
        // 禁止径向瞬移：保持当前水平位，进入软混合靠拢半径/坡度
        p.phase = (float) Math.atan2(p.z - cz, p.x - cx);
        p.radius = Math.max(8.0, Math.sqrt((p.x - cx) * (p.x - cx) + (p.z - cz) * (p.z - cz)));
        p.targetRadius = wantR;
        p.orbitAlt = Math.max(10, p.y - deckOrigin.y);
        p.orbitTransit = false;
        p.xferStage = 0;
        p.dubinsPath = null;
        p.dubinsS = 0;
        p.orbitSoftTicks = CarrierConfig.ORBIT_SOFT_JOIN_TICKS;
        p.targetMoveSpeed = CarrierConfig.SPEED_ORBIT;
        float tang = tangentialCourse(p.phase, CarrierConfig.ORBIT_CCW);
        if (!Float.isFinite(p.course)) {
            p.course = Mth.wrapDegrees(tang);
        } else {
            p.course = Mth.wrapDegrees(CarrierSteer.stepYaw(p.course, tang,
                    CarrierSteer.courseRateFromRadius(p.moveSpeed, CarrierConfig.TURN_RADIUS_TRANSIT) * 2f));
        }
        // 入轨瞬间只轻压坡，完整盘旋坡度留给 soft join
        float wantBank = CarrierConfig.ORBIT_CCW ? CarrierConfig.ORBIT_BANK : -CarrierConfig.ORBIT_BANK;
        CarrierSteer.alignBankAttitude(p, tang, wantBank * 0.4f, CarrierConfig.TURN_RADIUS_CRUISE);
        p.pitch = Mth.lerp(0.2f, p.pitch, -3f);
        p.engineRot = tick * 0.55f;
    }

    /**
     * 入轨后软混合：bank-to-turn 贴切向 + 径向修正，逐渐压满盘旋坡度。
     * 参照飞行员建立盘旋——切线进场后慢慢改姿态，不是一帧切到录像姿态。
     */
    private void tickOrbitSoftJoin(CarrierSimPlane p) {
        p.orbitSoftTicks--;
        double cx = Double.isFinite(p.orbitCx) ? p.orbitCx : deckOrigin.x;
        double cz = Double.isFinite(p.orbitCz) ? p.orbitCz : deckOrigin.z;
        double wantR = Math.max(8.0, p.targetRadius);
        double dist = Math.sqrt((p.x - cx) * (p.x - cx) + (p.z - cz) * (p.z - cz));
        p.phase = (float) Math.atan2(p.z - cz, p.x - cx);
        p.radius = Math.max(1.0, dist);

        float tang = tangentialCourse(p.phase, CarrierConfig.ORBIT_CCW);
        double radialErr = dist - wantR;
        float wantCourse = tang;
        if (Math.abs(radialErr) > 2.0) {
            float blend = (float) Mth.clamp(Math.abs(radialErr) / Math.max(12.0, wantR * 0.35), 0.0, 0.38);
            if (radialErr > 0) {
                // 偏外：略朝圆心
                float radialIn = CarrierSteer.yawFromDir(cx - p.x, cz - p.z);
                wantCourse = CarrierSteer.blendYaw(tang, radialIn, blend);
            } else {
                // 偏内：略朝外
                float radialOut = CarrierSteer.yawFromDir(p.x - cx, p.z - cz);
                wantCourse = CarrierSteer.blendYaw(tang, radialOut, blend);
            }
        }

        float softT = 1f - (p.orbitSoftTicks / (float) Math.max(1, CarrierConfig.ORBIT_SOFT_JOIN_TICKS));
        float fullBank = CarrierConfig.ORBIT_CCW ? CarrierConfig.ORBIT_BANK : -CarrierConfig.ORBIT_BANK;
        float wantBank = fullBank * Mth.lerp(softT, 0.35f, 1f);

        p.targetMoveSpeed = CarrierConfig.SPEED_ORBIT;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
        CarrierSteer.flyBankToTurn(p, wantCourse, CarrierSteer.turnRadiusFor(p), Math.abs(fullBank));
        // 切向大致对准后压住稳态盘旋坡度（避免 bank-to-turn 在小误差时把翼放平）
        float courseBody = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        float courseErr = Math.abs(CarrierSteer.shortestDeltaYaw(courseBody, tang));
        if (courseErr < 30f) {
            p.roll = CarrierSteer.stepToward(p.roll, wantBank, CarrierConfig.BANK_RATE);
        }

        double wantY = deckOrigin.y + p.targetOrbitAlt;
        p.y = Mth.lerp(0.08, p.y, wantY);
        p.orbitAlt = Math.max(10, p.y - deckOrigin.y);
        p.pitch = Mth.lerp(0.15f, p.pitch, -3f);

        // 提前结束：已贴半径且切向对准
        if (Math.abs(dist - wantR) < 4.0 && courseErr < 14f && p.orbitSoftTicks < 25) {
            p.orbitSoftTicks = 0;
        }
        if (p.orbitSoftTicks <= 0) {
            // 切到 on-rails：用当前位定相/半径，避免瞬移
            p.phase = (float) Math.atan2(p.z - cz, p.x - cx);
            p.radius = Math.max(8.0, dist);
        }
    }

    private static float tangentialCourse(float phase, boolean ccw) {
        double tx = -Math.sin(phase);
        double tz = Math.cos(phase);
        if (!ccw) {
            tx = -tx;
            tz = -tz;
        }
        return CarrierSteer.yawFromDir(tx, tz);
    }

    /** 是否有飞机正在着舰流程中 */
    private boolean anyLandingInProgress() {
        for (CarrierSimPlane q : planes) {
            if (q.state == CarrierPlaneState.RETURN
                    || q.state == CarrierPlaneState.APPROACH
                    || q.state == CarrierPlaneState.RECOVER) {
                return true;
            }
        }
        return false;
    }

    /**
     * 下一架应从盘旋离场着陆的候选：slot 最小且 pendingRecall，且无人正在着陆。
     * transit 中也可以成为候选（否则大转弯半径入不了轨时永远不着陆）。
     */
    private boolean isNextLandingCandidate(CarrierSimPlane p) {
        if (!p.pendingRecall || p.state != CarrierPlaneState.CRUISE) return false;
        if (anyLandingInProgress()) return false;
        CarrierSimPlane next = null;
        for (CarrierSimPlane q : planes) {
            if (!q.pendingRecall || q.state != CarrierPlaneState.CRUISE) continue;
            if (next == null || q.slot < next.slot) next = q;
        }
        return next == p;
    }

    /** 舰尾/侧后方再进场；forceLand（解散强制返航）跳过沿舰门禁 */
    private boolean canBeginLanding(CarrierSimPlane p) {
        if (p.forceLand) return true;
        if (pattern == null) return true;
        double along = pattern.alongOf(new Vec3(p.x, p.y, p.z));
        if (along <= CarrierConfig.LAND_WAIT_ALONG) return true;
        if (deckOrigin != null) {
            double dx = p.x - deckOrigin.x;
            double dz = p.z - deckOrigin.z;
            double dist = Math.sqrt(dx * dx + dz * dz);
            // 本舰附近：aft/侧后即可进场；召回 transit 超时由 tickCruise 强制
            if (dist < 120.0 && along < 40.0) return true;
            if (p.xferTicks >= CarrierConfig.LAND_RECALL_TRANSIT_MAX && dist < 200.0) return true;
        }
        return false;
    }

    private static double approachSpeed(double cur, double target) {
        if (cur < target) return Math.min(target, cur + CarrierConfig.SPEED_ACCEL);
        if (cur > target) return Math.max(target, cur - CarrierConfig.SPEED_DECEL);
        return target;
    }

    private static double approachSpeed(double cur, double target, double rate) {
        if (cur < target) return Math.min(target, cur + rate);
        if (cur > target) return Math.max(target, cur - rate);
        return target;
    }

    private void updateOrbitPose(CarrierSimPlane p) {
        double cx = Double.isFinite(p.orbitCx) ? p.orbitCx : deckOrigin.x;
        double cz = Double.isFinite(p.orbitCz) ? p.orbitCz : deckOrigin.z;
        p.x = cx + Math.cos(p.phase) * p.radius;
        p.y = deckOrigin.y + p.orbitAlt;
        p.z = cz + Math.sin(p.phase) * p.radius;
        float tang = tangentialCourse(p.phase, CarrierConfig.ORBIT_CCW);
        // 盘旋稳态：位置在圆上，坡度稳定压住，航迹贴切向（禁止用瞬时 dCourse 抖 roll）
        float wantBank = CarrierConfig.ORBIT_BANK;
        double r = Math.max(8.0, p.radius);
        float dynBank = (float) Mth.clamp(Math.toDegrees(Math.atan((p.moveSpeed * p.moveSpeed) / (r * 0.08))),
                CarrierConfig.ORBIT_BANK * 0.7f, CarrierConfig.ORBIT_BANK + 6f);
        wantBank = Math.max(wantBank, dynBank);
        if (!CarrierConfig.ORBIT_CCW) wantBank = -wantBank;
        CarrierSteer.alignBankAttitude(p, tang, wantBank, r);
        p.pitch = -3f;
    }

    /**
     * mocap 回放攻击：把录制轨按「当前点→目标」重定向。
     * 帧字段：along/cross/alt(相对目标高)/dYaw/pitch/roll（IA 符号：正俯仰=低头）。
     */
    private void tickAttack(ServerLevel level, CarrierSimPlane p) {
        // 跟踪 VS 船：每 tick 刷新目标点（船在动）
        if (p.trackShipId != 0 && level != null) {
            var opt = VsShipCache.get(level, p.trackShipId);
            if (opt.isPresent()) {
                Vec3 sp = opt.get().pos();
                p.targetX = sp.x;
                p.targetY = sp.y;
                p.targetZ = sp.z;
            }
        }
        if (p.attackDelay > 0) {
            p.attackDelay--;
            if (p.torpedoRun || p.strafeRun) {
                // 鱼雷/扫射错峰：保持攻击距离，切向盘住，禁止直冲目标
                tickTorpedoStaggerHold(p);
            } else {
                // 俯冲错峰：朝目标缓飞
                double tdx = p.targetX - p.x;
                double tdz = p.targetZ - p.z;
                double tlen = Math.sqrt(tdx * tdx + tdz * tdz);
                if (tlen > 1) {
                    double nx = tdx / tlen, nz = tdz / tlen;
                    p.targetMoveSpeed = CarrierConfig.SPEED_ORBIT;
                    p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
                    p.x += nx * p.moveSpeed * 0.55;
                    p.z += nz * p.moveSpeed * 0.55;
                    faceToward(p, nx, nz);
                    CarrierSteer.steerRenderYaw(p,
                            CarrierSteer.toRenderYaw(CarrierSteer.yawFromDir(nx, nz)),
                            CarrierConfig.YAW_RATE_ATTACK * 0.5f);
                }
            }
            p.engineRot = tick * 0.55f;
            return;
        }

        // 鱼雷 / 机炮：先低空对正，再进攻击段
        if ((p.torpedoRun || p.strafeRun) && p.attackStage == 0) {
            tickTorpedoTransition(p);
            return;
        }

        // 航弹：盘旋改出 — 先弧线外拉/对正，禁止角状瞬转进 mocap
        if (!p.torpedoRun && !p.strafeRun && p.attackStage == 0) {
            tickBombEgressAlign(p);
            return;
        }

        // 机炮扫射：匀速直线，不走 mocap（尾段录制侧偏/高度会抽搐）
        if (p.strafeRun && p.attackStage == 1) {
            tickStrafeStraight(level, p);
            return;
        }

        CarrierMocapClip clip;
        if (p.torpedoRun) {
            // 绑轨后锁定 approachYaw / 选轨，禁止每 tick 重算导致模型抽搐
            clip = CarrierMocapClip.getTorpedo(p.attackApproachYaw);
        } else {
            clip = CarrierMocapClip.get();
        }
        if (clip.length() <= 1) {
            // 无轨则回盘旋；未投下的机弹退回，避免弹数卡死
            restoreReservedBomb(p);
            enterOrbitFromCurrent(p);
            return;
        }

        if (!p.mocapBound) {
            if (p.torpedoRun) {
                double adx = p.targetX - p.x;
                double adz = p.targetZ - p.z;
                if (adx * adx + adz * adz > 1.0) {
                    p.attackApproachYaw = (float) Math.toDegrees(Math.atan2(-adx, adz));
                }
                clip = CarrierMocapClip.getTorpedo(p.attackApproachYaw);
                bindLowApproachMocap(p, clip);
            } else {
                bindMocapPlayback(p, clip, false);
            }
        }

        if (p.mocapTick >= clip.length() - 1) {
            // 鱼雷/航弹：轨走完仍未投则强制投，避免「飞了但不扣弹」
            if (p.reservedBomb && !p.bombReleased) {
                float yaw = p.attackApproachYaw;
                releaseBombOnPullout(level, p, yaw);
                p.bombReleased = true;
                p.reservedBomb = false;
            } else {
                restoreReservedBomb(p);
            }
            p.attackStage = 0;
            p.mocapBound = false;
            p.mocapJoined = false;
            p.mocapTick = 0;
            p.mocapAltBias = 0;
            p.torpedoRun = false;
            p.strafeRun = false;
            enterOrbitFromCurrent(p);
            return;
        }

        CarrierMocapClip.Sample f = clip.sample(p.mocapTick);
        double along = f.along * p.attackScale;
        // 鱼雷/机炮：压低录制侧偏，航迹贴目标线；航弹保留录制 cross
        double crossMul = (p.torpedoRun || p.strafeRun) ? 0.06 : 1.0;
        double cross = f.cross * Math.min(1.0, p.attackScale) * crossMul + p.attackCrossBias;
        double mx = p.attackOriginX + p.attackFwdX * along + p.attackRightX * cross;
        double mz = p.attackOriginZ + p.attackFwdZ * along + p.attackRightZ * cross;
        double recAlt = f.alt;
        double my;
        if (p.strafeRun) {
            // 扫射：高度几乎持平，避免俯仰映射把机头抽搐抬放
            double flatY = Math.max(p.targetY + 14.0, p.attackOriginY - 6.0);
            my = Mth.lerp(0.08, p.y, flatY);
        } else if (p.torpedoRun) {
            my = mapLowApproachAlt(p, clip, recAlt, f.along);
        } else {
            double climbSpan = Math.max(8.0, p.mocapApexAlt - p.mocapRecStartAlt);
            double climbU = Mth.clamp((recAlt - p.mocapRecStartAlt) / climbSpan, 0.0, 1.0);
            boolean hasClimb = (p.mocapApexAlt - p.mocapRecStartAlt) > 10.0;
            if (hasClimb && (f.along >= clip.targetAlong * 0.82 || recAlt >= p.mocapApexAlt - 1.0)) {
                climbU = 1.0;
            }
            my = p.targetY + recAlt + p.mocapAltBias * (1.0 - climbU);
        }

        float wantYaw;
        float wantPitch;
        float wantRoll;
        if (p.torpedoRun || p.strafeRun) {
            // 完全锁死姿态：不跟 dYaw / 高度差分，杜绝扫射段抽搐
            wantYaw = Mth.wrapDegrees(p.attackApproachYaw + CarrierConfig.yawOffset());
            wantPitch = p.strafeRun ? -6f : Mth.clamp(f.pitch, -18f, 12f);
            wantRoll = 0f;
        } else {
            float bodyYaw = p.attackApproachYaw + f.dYaw;
            wantYaw = Mth.wrapDegrees(bodyYaw + CarrierConfig.yawOffset());
            wantPitch = f.pitch;
            wantRoll = f.roll;
        }

        // 进场空间 join：惯性飞向轨位，禁止瞬移贴轨
        if (!p.mocapJoined) {
            double jdx = mx - p.x;
            double jdz = mz - p.z;
            double jHoriz = Math.sqrt(jdx * jdx + jdz * jdz);
            double jy0 = my - p.y;
            double joinDist0 = Math.sqrt(jdx * jdx + jy0 * jy0 + jdz * jdz);
            // 已对齐（geo-commit snap 后）：只混姿态，禁止再 bank 飞出走位
            if (joinDist0 < 6.0) {
                p.pitch = Mth.lerp(0.14f, p.pitch, wantPitch);
                p.roll = CarrierSteer.stepToward(p.roll, wantRoll, CarrierConfig.BANK_RATE);
                float yawRate = CarrierSteer.yawRateForSpeed(
                        CarrierConfig.YAW_RATE_ATTACK * 0.55f, Math.max(0.6, p.moveSpeed));
                CarrierSteer.steerRenderYaw(p, wantYaw, yawRate);
                p.course = Mth.wrapDegrees(CarrierSteer.toBodyYaw(p.yaw));
                p.y += Mth.clamp(my - p.y, -1.2, 1.2) * 0.2;
                p.engineRot = 12f + Math.abs(p.pitch) * 0.04f;
                p.attackPhaseTicks++;
                if (p.attackPhaseTicks >= 12 || joinDist0 < 2.0) {
                    snapMocapOriginToPlane(p, clip, p.mocapTick);
                    p.mocapJoined = true;
                }
                return;
            }
            float wantCourse = jHoriz < 14.0
                    ? p.attackApproachYaw
                    : CarrierSteer.yawFromDir(jdx, jdz);
            p.moveSpeed = approachSpeed(p.moveSpeed, CarrierConfig.SPEED_ATTACK);
            double maxStep = CarrierConfig.ATTACK_MOCAP_JOIN_MAX_STEP;
            if (p.moveSpeed > maxStep) {
                p.moveSpeed = maxStep;
            }
            CarrierSteer.flyBankToTurn(p, wantCourse, CarrierSteer.turnRadiusFor(p), CarrierConfig.ORBIT_BANK);
            double dy = my - p.y;
            if (Math.abs(dy) > maxStep) dy = Math.signum(dy) * maxStep;
            p.y += dy * CarrierConfig.ATTACK_MOCAP_BLEND * 2.0;
            p.pitch = Mth.lerp(CarrierConfig.ATTACK_MOCAP_BLEND, p.pitch, wantPitch);
            double jx = mx - p.x;
            double jy = my - p.y;
            double jz = mz - p.z;
            double joinDist = Math.sqrt(jx * jx + jy * jy + jz * jz);
            if (joinDist > 48.0 && p.attackPhaseTicks >= p.mocapReseekAt) {
                p.mocapReseekAt = p.attackPhaseTicks + CarrierConfig.MOCAP_MATCH_RESEEK;
                reseekAttackMocap(p, clip);
            }
            p.engineRot = 12f + Math.abs(p.pitch) * 0.04f;
            p.attackPhaseTicks++;
            float joinCourseErr = Math.abs(CarrierSteer.shortestDeltaYaw(
                    Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw),
                    p.attackApproachYaw));
            double joinArrive = Math.max(CarrierConfig.ATTACK_MOCAP_JOIN_DIST,
                    CarrierSteer.turnRadiusFor(p) * 0.22);
            if (joinDist < joinArrive && joinCourseErr < 40f) {
                p.mocapJoined = true;
            }
            return;
        }

        double mvx = mx - p.x;
        double mvy = my - p.y;
        double mvz = mz - p.z;
        double mlen = Math.sqrt(mvx * mvx + mvy * mvy + mvz * mvz);
        double maxFollow = CarrierConfig.ATTACK_MOCAP_FOLLOW_MAX_STEP;
        if (mlen > maxFollow && mlen > 1e-6) {
            double s = maxFollow / mlen;
            p.x += mvx * s;
            p.y += mvy * s;
            p.z += mvz * s;
            mvx *= s;
            mvy *= s;
            mvz *= s;
        } else {
            p.x = mx;
            p.y = my;
            p.z = mz;
        }

        float blend = (p.torpedoRun || p.strafeRun) ? 0.12f : 0.18f;
        // 进攻击全程限速拧头（断箭式进线），前 ATTITUDE_BLEND tick 更慢
        float yawRate = CarrierSteer.yawRateForSpeed(
                CarrierConfig.YAW_RATE_ATTACK * ((p.torpedoRun || p.strafeRun) ? 1.0f : 0.75f),
                Math.max(0.6, p.moveSpeed));
        if (p.attackPhaseTicks < CarrierConfig.ATTACK_MOCAP_ATTITUDE_BLEND) {
            yawRate *= 0.55f;
        }
        CarrierSteer.steerRenderYaw(p, wantYaw, yawRate);
        p.yaw = Mth.wrapDegrees(p.yaw);
        p.course = Mth.wrapDegrees(CarrierSteer.toBodyYaw(p.yaw));
        p.pitch = Mth.lerp(blend, p.pitch, wantPitch);
        // 限速收翼/跟录制 roll，避免 lerp 在航向修正时左右抽
        p.roll = CarrierSteer.stepToward(p.roll, wantRoll, CarrierConfig.BANK_RATE);
        p.engineRot = 12f + Math.abs(p.pitch) * 0.04f;

        // 攻击段速度只用于表现，严格钳制（禁止把超大位移写进 moveSpeed）
        if (p.mocapTick > 0) {
            double raw = Math.sqrt(mvx * mvx + mvy * mvy + mvz * mvz);
            p.moveSpeed = Mth.clamp(raw, 0.45, CarrierConfig.SPEED_ATTACK * 1.25);
        }

        // 结束：鱼雷掠过目标即收；机炮按弹着中心+半带收尾
        double alongWorld = f.along * p.attackScale;
        double tgtWorld = clip.targetAlong * p.attackScale;
        double fireCenter = tgtWorld - (p.strafeRun ? CarrierConfig.STRAFE_IMPACT_LEAD : 0.0);
        double endAlong = p.strafeRun
                ? (fireCenter + CarrierConfig.STRAFE_BAND_HALF + 12.0)
                : (tgtWorld + 8.0);
        if ((p.torpedoRun || p.strafeRun) && alongWorld >= endAlong) {
            if (p.reservedBomb && !p.bombReleased) {
                releaseBombOnPullout(level, p, aimYawToTarget(p));
                p.bombReleased = true;
                p.reservedBomb = false;
            }
            p.attackStage = 0;
            p.mocapBound = false;
            p.mocapJoined = false;
            p.mocapTick = 0;
            p.mocapAltBias = 0;
            p.torpedoRun = false;
            p.strafeRun = false;
            enterOrbitFromCurrent(p);
            return;
        }

        // 浮点时间推进 + 限步；扫描越过的投放点
        double fromT = p.mocapTick;
        double maxDt = (p.torpedoRun || p.strafeRun)
                ? CarrierConfig.ATTACK_MOCAP_MAX_DT_LOW
                : CarrierConfig.ATTACK_MOCAP_MAX_DT;
        double dt = Math.min(Math.max(0.05, p.mocapStep), maxDt);
        double toT = Math.min(clip.length() - 1.0, fromT + dt);
        if (!p.bombReleased && p.reservedBomb && clip.crossedRelease(fromT, toT)) {
            float releaseYaw = (p.torpedoRun || p.strafeRun)
                    ? aimYawToTarget(p)
                    : (p.attackApproachYaw + f.dYaw);
            releaseBombOnPullout(level, p, releaseYaw);
            p.bombReleased = true;
            p.reservedBomb = false;
        }

        // 机炮：开火窗中心相对目标后移（补偿 25° 下压弹着超前）
        if (p.strafeRun) {
            tickStrafeFireOnMocap(level, p, p.attackApproachYaw, alongWorld, fireCenter);
        }

        p.mocapTick = toT;
        p.attackPhaseTicks++;
    }

    /**
     * 航弹盘旋改出：按转弯半径 + 航向差 + 投放剖面智能算进线距，
     * Dubins 弧线飞到 IP；无时间硬限，几何就绪才绑 mocap。
     */
    private void tickBombEgressAlign(CarrierSimPlane p) {
        CarrierMocapClip clip = CarrierMocapClip.get();
        double rho = Math.max(16.0, CarrierConfig.TURN_RADIUS_ATTACK);
        double dx = p.targetX - p.x;
        double dz = p.targetZ - p.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        float bearing = dist > 1e-3
                ? CarrierSteer.yawFromDir(dx, dz)
                : (Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw));
        float course = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        float courseErr = Math.abs(CarrierSteer.shortestDeltaYaw(course, bearing));

        double needRun = smartAttackNeedRun(clip, rho, courseErr, dist);
        double[] fwd = new double[2];
        CarrierSteer.dirFromYaw(bearing, fwd);
        double ipX = p.targetX - fwd[0] * needRun;
        double ipZ = p.targetZ - fwd[1] * needRun;

        double toIpX = p.x - ipX;
        double toIpZ = p.z - ipZ;
        double distIp = Math.sqrt(toIpX * toIpX + toIpZ * toIpZ);
        // 沿进线轴：>0 = 已越过 IP 朝目标（空间不够改出）
        double pastIp = toIpX * fwd[0] + toIpZ * fwd[1];

        // 几何就绪容差：随转弯半径缩放，不是固定秒数
        double arriveR = Math.max(12.0, rho * 0.32);
        float courseOk = (float) Mth.clamp(
                Math.toDegrees(Math.max(0.55, p.moveSpeed) / rho) * 10.0, 14.0, 30.0);
        boolean geoReady = distIp <= arriveR
                && courseErr <= courseOk
                && pastIp >= -arriveR
                && pastIp <= rho * 0.85;
        boolean dubinsDone = p.dubinsPath != null && p.dubinsPath.valid
                && p.dubinsS >= p.dubinsPath.total - 2.0;
        // Dubins 走完且大致到位：略放宽，避免终点差几格永远不 commit
        boolean dubinsArrive = dubinsDone
                && distIp <= arriveR * 1.85
                && courseErr <= courseOk * 1.45
                && pastIp <= rho * 1.1;

        if (geoReady || dubinsArrive) {
            commitBombMocapFromIp(p, clip, bearing, needRun);
            return;
        }

        // 夹在 IP~目标之间 / 过近：先拉到「needRun+2.2R」外的 rally，再 Dubins 回 IP
        boolean needOutbound = pastIp > rho * 0.45 || dist < needRun * 0.78;
        double goalX;
        double goalZ;
        float goalYaw = bearing;
        if (needOutbound) {
            double outAlong = needRun + 2.2 * rho;
            goalX = p.targetX - fwd[0] * outAlong;
            goalZ = p.targetZ - fwd[1] * outAlong;
            // 外拉终点朝向：先背离再转入，用当前到 rally 的切向更稳
            double rdx = goalX - p.x;
            double rdz = goalZ - p.z;
            if (rdx * rdx + rdz * rdz > 4.0) {
                goalYaw = CarrierSteer.yawFromDir(rdx, rdz);
            } else {
                goalYaw = Mth.wrapDegrees(bearing + 180f);
            }
        } else {
            goalX = ipX;
            goalZ = ipZ;
            goalYaw = bearing;
        }

        ensureAttackDubins(p, goalX, goalZ, goalYaw, rho);
        followAttackDubins(p, goalYaw, rho);

        double holdY = Math.max(p.y, p.targetY + Math.max(36.0, clip.frame(0).alt * 0.3));
        p.y += Mth.clamp(holdY - p.y, -1.2, 1.2) * 0.16;
        p.pitch = Mth.lerp(0.1f, p.pitch, needOutbound ? -8f : -3f);
        p.engineRot = 10f + (float) (p.moveSpeed * 6f);
    }

    /** 智能进线距：转弯余量 + 投放剖面，已够远则就地缩短，禁止无脑拉到 300+ */
    private static double smartAttackNeedRun(CarrierMocapClip clip, double rho,
                                             float courseErrDeg, double distToTgt) {
        double turnSlack = rho * (1.1 + courseErrDeg / 55.0);
        double releaseAlong = Math.max(48.0, clip.releaseAlong());
        // 剖面只需覆盖到投放，不必整条 400 录制长
        double profile = Math.min(releaseAlong, Math.max(2.4 * rho, 110.0));
        double need = Math.max(turnSlack + rho, profile);
        if (distToTgt > need * 1.05) {
            // 已经在外侧：IP 放在当前距离的 82%，只 Dubins 对正
            need = Math.max(2.0 * rho, distToTgt * 0.82);
        }
        return Math.min(need, 260.0);
    }

    private void ensureAttackDubins(CarrierSimPlane p, double x1, double z1, float yaw1, double rho) {
        float course = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        boolean replan = p.dubinsPath == null || !p.dubinsPath.valid;
        if (!replan) {
            double[] end = new double[2];
            float[] ey = new float[1];
            CarrierDubins.sample(p.dubinsPath, p.dubinsPath.total, end, ey);
            double edx = end[0] - x1;
            double edz = end[1] - z1;
            if (edx * edx + edz * edz > 64.0) replan = true;
            if (Math.abs(CarrierSteer.shortestDeltaYaw(ey[0], yaw1)) > 35f) replan = true;
        }
        if (replan) {
            p.dubinsPath = CarrierDubins.shortest(p.x, p.z, course, x1, z1, yaw1, rho);
            p.dubinsS = 0;
            if (CarrierConfig.DEBUG_ORBIT) {
                RadarAddonMod.LOGGER.info("[CarrierAttack] dubins {} len={} → ({}, {}) yaw={}",
                        p.dubinsPath.valid ? p.dubinsPath.word : "FAIL",
                        p.dubinsPath.valid ? (int) p.dubinsPath.total : -1,
                        (int) x1, (int) z1, (int) yaw1);
            }
        }
    }

    private void followAttackDubins(CarrierSimPlane p, float fallbackYaw, double rho) {
        p.targetMoveSpeed = CarrierConfig.SPEED_ORBIT;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
        float wantCourse = fallbackYaw;
        if (p.dubinsPath != null && p.dubinsPath.valid && p.dubinsS < p.dubinsPath.total - 0.5) {
            double[] lx = new double[2];
            float[] ly = new float[1];
            CarrierDubins.lookahead(p.dubinsPath, p.dubinsS, CarrierConfig.DUBINS_LOOKAHEAD, lx, ly);
            double ldx = lx[0] - p.x;
            double ldz = lx[1] - p.z;
            if (ldx * ldx + ldz * ldz > 0.25) {
                wantCourse = CarrierSteer.yawFromDir(ldx, ldz);
            } else {
                wantCourse = ly[0];
            }
            if (p.dubinsS > p.dubinsPath.total - CarrierConfig.DUBINS_LOOKAHEAD * 1.5) {
                wantCourse = CarrierSteer.blendYaw(wantCourse, fallbackYaw, 0.4f);
            }
            CarrierSteer.flyBankToTurn(p, wantCourse, rho, CarrierConfig.ORBIT_BANK);
            p.dubinsS = Math.min(p.dubinsPath.total, p.dubinsS + p.moveSpeed);
        } else {
            CarrierSteer.flyBankToTurn(p, wantCourse, rho, CarrierConfig.ORBIT_BANK);
        }
    }

    /** 几何到位：以当前位置为轨头绑 mocap，XY/高度对齐后再跟飞，避免开播瞬移 */
    private void commitBombMocapFromIp(CarrierSimPlane p, CarrierMocapClip clip,
                                      float bearing, double needRun) {
        p.attackApproachYaw = bearing;
        p.attackStage = 1;
        p.dubinsPath = null;
        p.dubinsS = 0;
        // 当前位置 = 轨头（along≈0），不要 forceApproachYaw 重算远处原点
        bindMocapPlayback(p, clip, false);
        p.mocapTick = 0;
        // 编队侧偏吃进原点，保证 sample(0) 世界坐标 == 飞机现在
        p.attackOriginX -= p.attackRightX * p.attackCrossBias;
        p.attackOriginZ -= p.attackRightZ * p.attackCrossBias;
        snapMocapOriginToPlane(p, clip, 0);
        // 短软衔接：位置已对齐，只让姿态/高度用 join 缓混，避免硬切 pitch
        p.mocapJoined = false;
        p.attackPhaseTicks = 0;
        p.mocapReseekAt = Integer.MAX_VALUE;
        RadarAddonMod.LOGGER.info(
                "[CarrierAttack] geo-commit plane#{} needRun={} scale={} originSnap",
                p.id, (int) needRun, String.format("%.2f", p.attackScale));
    }

    /** 微调攻击原点与 altBias，使指定帧的世界位姿贴住飞机当前位置 */
    private static void snapMocapOriginToPlane(CarrierSimPlane p, CarrierMocapClip clip, double tick) {
        if (clip == null || clip.length() < 2) return;
        CarrierMocapClip.Sample f = clip.sample(tick);
        double along = f.along * p.attackScale;
        double cross = f.cross * Math.min(1.0, p.attackScale) + p.attackCrossBias;
        p.attackOriginX = p.x - p.attackFwdX * along - p.attackRightX * cross;
        p.attackOriginZ = p.z - p.attackFwdZ * along - p.attackRightZ * cross;
        p.attackOriginY = p.y;
        // climbU≈0 时 my = targetY + alt + bias → bias 令 my=p.y
        p.mocapAltBias = (p.y - p.targetY) - f.alt;
        p.mocapRecStartAlt = f.alt;
    }

    private static double findClipAlongIndex(CarrierMocapClip clip, double wantAlong) {
        if (clip == null || clip.length() < 2) return 0;
        int best = 0;
        double bestD = Double.MAX_VALUE;
        // 只在投放前半段搜，避免一下子跳到俯冲末
        int hi = clip.releaseTick > 0 ? clip.releaseTick : clip.length() - 1;
        hi = Math.min(hi, clip.length() - 1);
        for (int i = 0; i <= hi; i++) {
            double d = Math.abs(clip.frame(i).along - wantAlong);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private static float aimYawToTarget(CarrierSimPlane p) {
        double dx = p.targetX - p.x;
        double dz = p.targetZ - p.z;
        if (dx * dx + dz * dz < 1e-6) return p.attackApproachYaw;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /**
     * 航弹几何俯冲（非 mocap 回放）：
     * stage0 爬到入口高度并飞向 IP → stage1 陡俯冲进线投放 → stage2 拉起改出回盘。
     * 剖面参照 NACA ACR-248 / SBD 程序（陡角→低空投放→拉起），尺度按 MC 压缩。
     */
    private void tickAttackKinematic(ServerLevel level, CarrierSimPlane p) {
        double tdx = p.targetX - p.x;
        double tdz = p.targetZ - p.z;
        double horiz = Math.sqrt(tdx * tdx + tdz * tdz);
        if (horiz > 1.0) {
            p.attackApproachYaw = CarrierSteer.yawFromDir(tdx, tdz);
        }
        float runCourse = p.attackApproachYaw;
        double[] fwd = new double[2];
        CarrierSteer.dirFromYaw(runCourse, fwd);

        double entryY = p.targetY + CarrierConfig.ATTACK_KIN_ENTRY_ALT;
        double releaseY = p.targetY + CarrierConfig.ATTACK_KIN_RELEASE_ALT;
        double ipX = p.targetX - fwd[0] * CarrierConfig.ATTACK_KIN_STANDOFF;
        double ipZ = p.targetZ - fwd[1] * CarrierConfig.ATTACK_KIN_STANDOFF;
        double turnR = CarrierSteer.turnRadiusFor(p);

        if (p.attackStage <= 0) {
            // —— 入口：爬高 + 飞向目标后方 IP ——
            double idx = ipX - p.x;
            double idz = ipZ - p.z;
            double ilen = Math.sqrt(idx * idx + idz * idz);
            float wantCourse = ilen > 1.0
                    ? CarrierSteer.yawFromDir(idx, idz)
                    : runCourse;
            if (ilen < 55.0) {
                float blend = (float) Mth.clamp(1.0 - ilen / 55.0, 0, 1);
                wantCourse = CarrierSteer.blendYaw(wantCourse, runCourse, blend);
            }
            p.targetMoveSpeed = CarrierConfig.SPEED_ATTACK;
            p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
            CarrierSteer.flyBankToTurn(p, wantCourse, turnR, CarrierConfig.ORBIT_BANK);

            p.y = Mth.lerp(0.08, p.y, entryY);
            float climbPitch = p.y < entryY - 8.0 ? 8f : -3f;
            p.pitch = Mth.lerp(0.12f, p.pitch, climbPitch);
            p.engineRot = 12f + (float) (p.moveSpeed * 5f);
            p.attackPhaseTicks++;

            boolean atIp = ilen < 22.0;
            boolean pastIp = (p.x - ipX) * fwd[0] + (p.z - ipZ) * fwd[1] > 10.0;
            boolean highEnough = p.y >= entryY - 10.0;
            boolean linedUp = Math.abs(CarrierSteer.shortestDeltaYaw(
                    Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw), runCourse)) < 22f;
            if (((atIp || pastIp) && highEnough && linedUp)
                    || (highEnough && horiz < CarrierConfig.ATTACK_KIN_STANDOFF * 0.65)
                    || p.attackPhaseTicks > 320) {
                p.attackStage = 1;
                p.attackPhaseTicks = 0;
                p.attackClosestHoriz = horiz;
            }
            return;
        }

        if (p.attackStage == 1) {
            // —— 俯冲：航迹角≈姿态角指向目标，高度沿 tan(dive) 剖面 ——
            float wantCourse = horiz > 1.0 ? CarrierSteer.yawFromDir(tdx, tdz) : runCourse;
            p.targetMoveSpeed = CarrierConfig.SPEED_ATTACK * 1.05;
            p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
            CarrierSteer.flyBankToTurn(p, wantCourse, turnR, CarrierConfig.ATTACK_KIN_DIVE_BANK);

            float divePitch = CarrierConfig.ATTACK_KIN_DIVE_PITCH;
            // 接近投放点略收浅（SBD 投放前从近垂直收到约 70°）
            if (horiz < CarrierConfig.ATTACK_KIN_RELEASE_DIST * 1.8) {
                float shallow = (float) Mth.clamp(
                        1.0 - horiz / (CarrierConfig.ATTACK_KIN_RELEASE_DIST * 1.8), 0, 1);
                divePitch = Mth.lerp(shallow, divePitch, divePitch * 0.72f);
            }
            p.pitch = Mth.lerp(0.16f, p.pitch, divePitch);

            // 几何高度：目标上方 = 投放高 + horiz·tan(|pitch|)
            double pathAng = Math.toRadians(Math.abs(Mth.clamp(p.pitch, -70f, -8f)));
            double wantY = releaseY + horiz * Math.tan(pathAng);
            wantY = Mth.clamp(wantY, releaseY, entryY + 8.0);
            // 用俯仰驱动下沉，避免只 lerp 高度变成「平飞慢慢降」
            double sink = Math.sin(pathAng) * p.moveSpeed;
            if (p.y > wantY + 1.5) {
                p.y -= Math.min(sink, p.y - wantY);
            } else {
                p.y = Mth.lerp(0.18, p.y, wantY);
            }
            p.engineRot = 14f + Math.abs(p.pitch) * 0.06f;
            p.attackPhaseTicks++;

            if (p.attackClosestHoriz < 0 || horiz < p.attackClosestHoriz) {
                p.attackClosestHoriz = horiz;
            }

            boolean inRelease = horiz <= CarrierConfig.ATTACK_KIN_RELEASE_DIST
                    && p.y <= releaseY + 18.0;
            boolean overshot = p.attackClosestHoriz > 0
                    && horiz > p.attackClosestHoriz + 5.0
                    && p.attackClosestHoriz < CarrierConfig.ATTACK_KIN_RELEASE_DIST * 1.4;
            if ((inRelease || overshot) && p.reservedBomb && !p.bombReleased) {
                releaseBombOnPullout(level, p, aimYawToTarget(p));
                p.bombReleased = true;
                p.reservedBomb = false;
                p.attackStage = 2;
                p.attackPhaseTicks = 0;
            } else if (p.attackPhaseTicks > 240) {
                if (p.reservedBomb && !p.bombReleased) {
                    releaseBombOnPullout(level, p, aimYawToTarget(p));
                    p.bombReleased = true;
                    p.reservedBomb = false;
                } else {
                    restoreReservedBomb(p);
                }
                p.attackStage = 2;
                p.attackPhaseTicks = 0;
            }
            return;
        }

        // —— 改出：拉起 + 侧向脱离，再泪滴/Dubins 回盘 ——
        float pullT = Mth.clamp(p.attackPhaseTicks / (float) CarrierConfig.ATTACK_KIN_PULLOUT_TICKS, 0f, 1f);
        float escapeCourse = Mth.wrapDegrees(runCourse + (CarrierConfig.ORBIT_CCW ? -75f : 75f));
        if (horiz < 36.0) {
            escapeCourse = CarrierSteer.yawFromDir(p.x - p.targetX, p.z - p.targetZ);
        }
        p.targetMoveSpeed = CarrierConfig.SPEED_TRANSIT;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed, CarrierConfig.SPEED_TRANSIT_ACCEL);
        CarrierSteer.flyBankToTurn(p, escapeCourse, turnR, CarrierConfig.ORBIT_BANK);

        float pullPitch = Mth.lerp(pullT, Math.min(p.pitch, -20f), 6f);
        p.pitch = Mth.lerp(0.18f, p.pitch, pullPitch);
        double pullY = Math.max(p.targetY + 55.0, deckOrigin.y + p.targetOrbitAlt);
        // 拉起初期仍可能偏低：用正俯仰爬升
        if (p.pitch > 0) {
            p.y += Math.sin(Math.toRadians(p.pitch)) * p.moveSpeed * 0.85;
        }
        p.y = Mth.lerp(0.06, p.y, Math.max(p.y, pullY));
        p.engineRot = 12f + (float) (p.moveSpeed * 5f);
        p.attackPhaseTicks++;

        if (p.attackPhaseTicks >= CarrierConfig.ATTACK_KIN_PULLOUT_TICKS && (p.y > pullY - 12.0 || horiz > 90.0)) {
            p.attackStage = 0;
            p.mocapBound = false;
            p.mocapJoined = false;
            p.mocapTick = 0;
            p.torpedoRun = false;
            p.strafeRun = false;
            enterOrbitFromCurrent(p);
        }
    }

    /**
     * 鱼雷/机炮高度：把录制的高起点→低投放曲线，映射到「进线高度 → 安全投放高度」，
     * 避免进攻击直线时被绝对高度砸进地/水下。
     */
    private static double mapLowApproachAlt(CarrierSimPlane p, CarrierMocapClip clip, double recAlt, double along) {
        double rec0 = p.mocapRecStartAlt;
        double recRel = p.mocapReleaseAlt;
        double span = Math.max(8.0, rec0 - recRel);
        double diveU = Mth.clamp((rec0 - recAlt) / span, 0.0, 1.0);
        double releaseY = Math.max(p.targetY + CarrierConfig.TORPEDO_RELEASE_ALT,
                p.attackOriginY - CarrierConfig.TORPEDO_MAX_DESCEND);
        releaseY = Math.max(releaseY, p.targetY + 6.0);
        double releaseAlong = clip.releaseAlong();
        if (along >= releaseAlong || recAlt <= recRel + 0.5) {
            // 投放后：跟录制爬升差，但限制幅度
            double climb = Math.max(0.0, recAlt - recRel);
            return releaseY + Math.min(climb, 40.0);
        }
        return Mth.lerp(diveU, p.attackOriginY, releaseY);
    }

    /** 机炮在弹着中心带内开火（fireCenter 已含下压超前补偿） */
    private void tickStrafeFireOnMocap(ServerLevel level, CarrierSimPlane p, float bodyYawDeg,
                                      double alongWorld, double fireCenter) {
        if (p.strafeFireCooldown > 0) p.strafeFireCooldown--;
        int barrels = CarrierConfig.STRAFE_BARRELS;
        boolean canFire = p.gunAmmo >= barrels && p.strafeShots < CarrierConfig.STRAFE_MAX_SHOTS;
        double half = CarrierConfig.STRAFE_BAND_HALF;
        boolean inBand = Math.abs(alongWorld - fireCenter) <= half;
        if (inBand && canFire && p.strafeFireCooldown <= 0) {
            fireStrafeVolley(level, p, bodyYawDeg);
            p.strafeFireCooldown = CarrierConfig.STRAFE_FIRE_INTERVAL;
            p.strafeShots++;
            p.gunAmmo = Math.max(0, p.gunAmmo - barrels);
        }
    }

    /**
     * 鱼雷/扫射对正：飞向「目标后方入口」，对正后进攻击段。
     * 禁止长时间背离目标空转；鱼雷超时强制进轨，扫射超时才中止。
     */
    private void tickTorpedoTransition(CarrierSimPlane p) {
        final double standoff = 280.0;
        final double minRun = 180.0;
        final double maxRun = 560.0;

        double dx = p.targetX - p.x;
        double dz = p.targetZ - p.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        float bodyYaw = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        float bearing = dist > 1e-3
                ? CarrierSteer.yawFromDir(dx, dz)
                : bodyYaw;

        // 入口：当前指向目标的反方向拉开 standoff（始终朝向「可进入直线」的位置）
        double inv = dist > 1e-3 ? 1.0 / dist : 1.0;
        double fx = dx * inv;
        double fz = dz * inv;
        double entryX = p.targetX - fx * standoff;
        double entryZ = p.targetZ - fz * standoff;
        // 若已大致对正且距离够，入口改用机头后方点，减少横切
        float errToTgt = CarrierSteer.shortestDeltaYaw(bodyYaw, bearing);
        if (Math.abs(errToTgt) < 35f && dist > minRun) {
            double yawRad = Math.toRadians(bodyYaw);
            entryX = p.targetX + Math.sin(yawRad) * standoff;
            entryZ = p.targetZ - Math.cos(yawRad) * standoff;
        }

        double edx = entryX - p.x;
        double edz = entryZ - p.z;
        double elen = Math.sqrt(edx * edx + edz * edz);
        float wantBody;
        if (elen > 8.0) {
            wantBody = CarrierSteer.yawFromDir(edx, edz);
        } else {
            wantBody = bearing; // 已到入口附近：对准目标
        }
        boolean nearEntry = elen < 40.0;
        p.targetMoveSpeed = nearEntry ? CarrierConfig.SPEED_ATTACK : CarrierConfig.SPEED_TRANSIT;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
        CarrierSteer.flyBankToTurn(p, wantBody, CarrierConfig.TURN_RADIUS_ATTACK, CarrierConfig.ORBIT_BANK + 8f);
        bodyYaw = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);

        double wantY = Mth.clamp(p.targetY + 36.0, p.y - 18.0, p.y + 24.0);
        double climb = Mth.clamp(wantY - p.y, -0.4, 0.4) * 0.5;
        p.y += climb;
        p.pitch = Mth.lerp(0.16f, p.pitch, (float) Mth.clamp(climb * 28.0, -12.0, 14.0));
        p.engineRot = 10f + (float) (p.moveSpeed * 6f);
        p.attackPhaseTicks++;

        // 更新相对目标几何
        dx = p.targetX - p.x;
        dz = p.targetZ - p.z;
        dist = Math.sqrt(dx * dx + dz * dz);
        if (dist > 1e-3) {
            bearing = (float) Math.toDegrees(Math.atan2(-dx, dz));
        }
        float aimErr = Mth.wrapDegrees(bearing - bodyYaw);
        boolean aligned = Math.abs(aimErr) <= 22f;
        boolean rangeOk = dist >= minRun && dist <= maxRun;
        boolean ready = aligned && rangeOk;

        // 超时：靠近入口才强制进直线；禁止远处/贴脸硬切导致瞬移
        if (!ready && p.attackPhaseTicks > 220) {
            boolean nearGate = elen < 55.0 && dist >= minRun * 0.75;
            if (nearGate && Math.abs(aimErr) < 45f) {
                ready = true;
            } else if (p.attackPhaseTicks > 420 && dist >= minRun && dist <= maxRun) {
                ready = true;
            }
        }
        if (ready) {
            // 机炮：机头对准目标；鱼雷：保持对正后的航向
            if (p.strafeRun) {
                p.attackApproachYaw = bearing;
                p.strafeAlong = 0;
                p.strafeTgtDist = dist;
                p.strafeFlatY = p.y;
            } else {
                p.attackApproachYaw = bodyYaw;
            }
            p.attackStage = 1;
            p.mocapBound = false;
            p.mocapTick = 0;
            p.mocapCarry = 0;
            p.attackPhaseTicks = 0;
            p.strafeShots = 0;
            p.strafeFireCooldown = 0;
            p.roll = Mth.lerp(0.55f, p.roll, 0f);
            p.pitch = Mth.lerp(0.4f, p.pitch, -6f);
        }
    }

    /**
     * 机炮攻击直线：恒速、恒高、锁航向。
     * 不采样 mocap，避免录制尾段侧偏/高度把后半段抽成抖。
     */
    private void tickStrafeStraight(ServerLevel level, CarrierSimPlane p) {
        // 只刷新目标点用于弹着瞄准；不改飞行轴（否则后半段跟着船抖）
        double aimX = p.targetX;
        double aimY = p.targetY;
        double aimZ = p.targetZ;
        if (p.trackShipId != 0 && level != null) {
            var opt = VsShipCache.get(level, p.trackShipId);
            if (opt.isPresent()) {
                Vec3 sp = opt.get().pos();
                aimX = sp.x;
                aimY = sp.y;
                aimZ = sp.z;
                p.targetX = aimX;
                p.targetY = aimY;
                p.targetZ = aimZ;
            }
        }

        float bodyYaw = p.attackApproachYaw;
        p.course = bodyYaw;
        p.yaw = CarrierSteer.toRenderYaw(bodyYaw);
        p.pitch = Mth.lerp(0.2f, p.pitch, -6f);
        p.roll = CarrierSteer.stepToward(p.roll, 0f, CarrierConfig.BANK_RATE);

        double speed = CarrierConfig.SPEED_ATTACK;
        p.targetMoveSpeed = speed;
        p.moveSpeed = speed;
        // 直线段：航迹锁死，几乎不压坡
        CarrierSteer.flyBankToTurn(p, bodyYaw, CarrierConfig.TURN_RADIUS_ATTACK * 1.4, 6f);
        p.course = bodyYaw;
        p.yaw = CarrierSteer.toRenderYaw(bodyYaw);
        p.roll = CarrierSteer.stepToward(p.roll, 0f, CarrierConfig.BANK_RATE);

        double flatY = Double.isFinite(p.strafeFlatY) ? p.strafeFlatY
                : Math.max(aimY + 14.0, p.y);
        // 锁进线高度，不跟船高抖动
        p.y = Mth.lerp(0.15, p.y, flatY);
        p.engineRot = 12f + (float) (speed * 5f);

        p.strafeAlong += speed;
        p.attackPhaseTicks++;

        double fireCenter = Math.max(40.0, p.strafeTgtDist - CarrierConfig.STRAFE_IMPACT_LEAD);
        double half = CarrierConfig.STRAFE_BAND_HALF;
        if (p.strafeFireCooldown > 0) p.strafeFireCooldown--;
        int barrels = CarrierConfig.STRAFE_BARRELS;
        boolean canFire = p.gunAmmo >= barrels && p.strafeShots < CarrierConfig.STRAFE_MAX_SHOTS;
        boolean inBand = Math.abs(p.strafeAlong - fireCenter) <= half;
        if (inBand && canFire && p.strafeFireCooldown <= 0) {
            // 水平仍朝当前目标，俯仰用机头-25°
            float fireYaw = aimYawToTarget(p);
            fireStrafeVolley(level, p, fireYaw);
            p.strafeFireCooldown = CarrierConfig.STRAFE_FIRE_INTERVAL;
            p.strafeShots++;
            p.gunAmmo = Math.max(0, p.gunAmmo - barrels);
        }

        if (p.strafeAlong >= fireCenter + half + 12.0
                || p.strafeShots >= CarrierConfig.STRAFE_MAX_SHOTS
                || (p.gunAmmo < barrels && p.strafeShots > 0)) {
            p.strafeRun = false;
            p.attackStage = 0;
            p.mocapBound = false;
            enterOrbitFromCurrent(p);
        }
    }

    private void fireStrafeVolley(ServerLevel level, CarrierSimPlane p, float bodyYawDeg) {
        if (level == null) return;
        // 机头姿态跟攻击轨；弹道相对机头再下压 25°
        float firePitch = p.pitch - CarrierConfig.STRAFE_FIRE_DEPRESS_DEG;

        double yawRad = Math.toRadians(bodyYawDeg);
        double pitchRad = Math.toRadians(firePitch);
        double cosP = Math.cos(pitchRad);
        double speed = CarrierConfig.STRAFE_MUZZLE;
        double vx = -Math.sin(yawRad) * cosP * speed;
        double vy = Math.sin(pitchRad) * speed;
        double vz = Math.cos(yawRad) * cosP * speed;

        double fx = -Math.sin(yawRad);
        double fz = Math.cos(yawRad);
        double rx = -fz;
        double rz = fx;

        // 双枪口左右翼（同 tick 4 发易卡顿抽搐）
        double[] rightOff = {-1.6, 1.6};
        double[] upOff = {-0.25, -0.35};
        // 区块租约隔几次再刷，扫射连射时少做强制加载
        if ((p.strafeShots % 4) == 0) {
            leaseDropChunks(level, p.x + fx * 48.0, p.z + fz * 48.0, CarrierConfig.STRAFE_PROJECTILE_LIFE + 20);
            leaseDropChunks(level, p.x, p.z, CarrierConfig.STRAFE_PROJECTILE_LIFE + 20);
        }
        for (int i = 0; i < CarrierConfig.STRAFE_BARRELS; i++) {
            double bx = p.x + fx * 0.8 + rx * rightOff[i % rightOff.length];
            double by = p.y + upOff[i % upOff.length];
            double bz = p.z + fz * 0.8 + rz * rightOff[i % rightOff.length];
            double spread = (level.random.nextDouble() - 0.5) * 0.04;
            double svx = vx + rx * spread * speed;
            double svz = vz + rz * spread * speed;
            // 只播一次开火声，减轻 tick 卡顿
            boolean playSound = i == 0;
            if (!com.yourname.radaraddon.compat.cbcat.CbcAtAutocannonCompat.fireApdsfs(
                    level, bx, by, bz, svx, vy, svz, playSound)) {
                if (playSound) {
                    var sound = net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(
                            new net.minecraft.resources.ResourceLocation("radaraddon", "auto_cannon_fire"));
                    if (sound != null) {
                        level.playSound(null, bx, by, bz, sound,
                                net.minecraft.sounds.SoundSource.BLOCKS, 2.0f,
                                0.9f + level.random.nextFloat() * 0.2f);
                    }
                }
            }
        }
    }

    private void fireStrafeRound(ServerLevel level, CarrierSimPlane p, float bodyYawDeg) {
        fireStrafeVolley(level, p, bodyYawDeg);
    }

    /** 鱼雷错峰等待：在目标外围切向保持距离 */
    private void tickTorpedoStaggerHold(CarrierSimPlane p) {
        double dx = p.targetX - p.x;
        double dz = p.targetZ - p.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        float bodyYaw = p.yaw - CarrierConfig.yawOffset();
        float bearing = dist > 1e-3
                ? (float) Math.toDegrees(Math.atan2(-dx, dz))
                : bodyYaw;

        final double hold = 320.0;
        float wantBody;
        if (dist < hold * 0.85) {
            // 太近：背离目标
            wantBody = Mth.wrapDegrees(bearing + 180f);
        } else if (dist > hold * 1.25) {
            // 太远：朝目标缓靠
            wantBody = bearing;
        } else {
            // 合适：切向盘住
            float tangA = Mth.wrapDegrees(bearing + 90f);
            float tangB = Mth.wrapDegrees(bearing - 90f);
            wantBody = Math.abs(Mth.wrapDegrees(tangA - bodyYaw))
                    <= Math.abs(Mth.wrapDegrees(tangB - bodyYaw)) ? tangA : tangB;
        }
        p.targetMoveSpeed = CarrierConfig.SPEED_ORBIT;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
        CarrierSteer.flyBankToTurn(p, wantBody, CarrierConfig.TURN_RADIUS_ATTACK, CarrierConfig.ORBIT_BANK);
        p.pitch = Mth.lerp(0.12f, p.pitch, -3f);
        p.engineRot = 10f + (float) (p.moveSpeed * 6f);
    }

    /** 以离场瞬间位置为起点，缩放 along 使录制「目标 along」对齐本次目标 */
    /**
     * 鱼雷/机炮进攻击直线：从当前位置起绑轨，航轴向目标。
     * scale 使录制 targetAlong 落在真实目标上，避免偏几十格。
     */
    private void bindLowApproachMocap(CarrierSimPlane p, CarrierMocapClip clip) {
        double dx = p.targetX - p.x;
        double dz = p.targetZ - p.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        if (horiz < 8.0) {
            double yawRad = Math.toRadians(p.attackApproachYaw);
            dx = -Math.sin(yawRad) * 200.0;
            dz = Math.cos(yawRad) * 200.0;
            horiz = 200.0;
            p.attackOriginX = p.targetX - dx;
            p.attackOriginZ = p.targetZ - dz;
        } else {
            p.attackOriginX = p.x;
            p.attackOriginZ = p.z;
        }
        p.attackOriginY = p.y;
        p.attackFwdX = dx / horiz;
        p.attackFwdZ = dz / horiz;
        p.attackRightX = -p.attackFwdZ;
        p.attackRightZ = p.attackFwdX;
        p.attackApproachYaw = (float) Math.toDegrees(Math.atan2(-p.attackFwdX, p.attackFwdZ));

        // 录制目标 along 对齐真实目标距离
        p.attackScale = horiz / Math.max(1.0, clip.targetAlong);
        // 帧步进：压缩轨加速播放，拉伸轨减速；再被 MAX_DT 钳制
        p.mocapStep = 1.0 / Math.max(0.55, Math.min(1.6, p.attackScale));
        p.mocapStep = Math.min(p.mocapStep, CarrierConfig.ATTACK_MOCAP_MAX_DT_LOW);
        p.mocapCarry = 0;
        // 编队微侧偏即可，过大直接打飞
        p.attackCrossBias = (p.slot - 1.5) * 2.5;

        p.mocapRecStartAlt = clip.frame(0).alt;
        p.mocapApexAlt = p.mocapRecStartAlt;
        p.mocapReleaseAlt = clip.releaseTick >= 0 ? clip.frame(clip.releaseTick).alt : p.mocapRecStartAlt;
        for (int i = 0; i < clip.length(); i++) {
            float a = clip.frame(i).alt;
            if (a > p.mocapApexAlt) p.mocapApexAlt = a;
            if (clip.releaseTick < 0 || i <= clip.releaseTick) {
                if (a < p.mocapReleaseAlt) p.mocapReleaseAlt = a;
            }
        }
        p.mocapAltBias = (p.y - p.targetY) - p.mocapRecStartAlt;
        p.mocapTick = 0;
        p.mocapBound = true;
        p.mocapJoined = false;
        if (p.reservedBomb) {
            p.bombReleased = false;
        } else {
            p.bombReleased = true;
        }
    }

    private void bindMocapPlayback(CarrierSimPlane p, CarrierMocapClip clip) {
        bindMocapPlayback(p, clip, false);
    }

    private void bindMocapPlayback(CarrierSimPlane p, CarrierMocapClip clip, boolean forceApproachYaw) {
        if (forceApproachYaw) {
            double yawRad = Math.toRadians(p.attackApproachYaw);
            p.attackFwdX = -Math.sin(yawRad);
            p.attackFwdZ = Math.cos(yawRad);
            p.attackRightX = -p.attackFwdZ;
            p.attackRightZ = p.attackFwdX;
            double toPx = p.x - p.targetX;
            double toPz = p.z - p.targetZ;
            double behind = -(toPx * p.attackFwdX + toPz * p.attackFwdZ);
            double dist = Math.sqrt(toPx * toPx + toPz * toPz);
            double horiz = Math.max(40.0, Math.max(behind, dist));
            p.attackScale = horiz / Math.max(1.0, clip.targetAlong);
            p.attackOriginX = p.targetX - p.attackFwdX * (clip.targetAlong * p.attackScale);
            p.attackOriginY = p.y;
            p.attackOriginZ = p.targetZ - p.attackFwdZ * (clip.targetAlong * p.attackScale);
        } else {
            p.attackOriginX = p.x;
            p.attackOriginY = p.y;
            p.attackOriginZ = p.z;
            double dx = p.targetX - p.x;
            double dz = p.targetZ - p.z;
            double horiz = Math.sqrt(dx * dx + dz * dz);
            if (horiz < 8.0) {
                dx = deckForward.x * Math.max(40.0, clip.targetAlong * 0.5);
                dz = deckForward.z * Math.max(40.0, clip.targetAlong * 0.5);
                p.attackOriginX = p.targetX - dx;
                p.attackOriginZ = p.targetZ - dz;
                horiz = Math.sqrt(dx * dx + dz * dz);
            }
            p.attackScale = horiz / Math.max(1.0, clip.targetAlong);
            p.attackFwdX = dx / horiz;
            p.attackFwdZ = dz / horiz;
            p.attackRightX = -p.attackFwdZ;
            p.attackRightZ = p.attackFwdX;
            p.attackApproachYaw = (float) Math.toDegrees(Math.atan2(-p.attackFwdX, p.attackFwdZ));
        }
        // 帧步进：压缩轨加速播放，拉伸轨减速，近似保持录制空速；MAX_DT 防跳帧
        p.mocapStep = 1.0 / Math.max(0.35, Math.min(2.5, p.attackScale));
        p.mocapStep = Math.min(p.mocapStep, CarrierConfig.ATTACK_MOCAP_MAX_DT);
        p.mocapCarry = 0;
        // 多机平行错开，减轻同航线穿模
        p.attackCrossBias = (p.slot - 1.5) * CarrierConfig.ATTACK_SLOT_CROSS;
        p.mocapRecStartAlt = clip.frame(0).alt;
        p.mocapApexAlt = p.mocapRecStartAlt;
        p.mocapReleaseAlt = clip.releaseTick >= 0 ? clip.frame(clip.releaseTick).alt : p.mocapRecStartAlt;
        for (int i = 0; i < clip.length(); i++) {
            float a = clip.frame(i).alt;
            if (a > p.mocapApexAlt) p.mocapApexAlt = a;
            // 投放前最低点，避免 release 帧偏高时映射失真
            if (clip.releaseTick < 0 || i <= clip.releaseTick) {
                if (a < p.mocapReleaseAlt) p.mocapReleaseAlt = a;
            }
        }
        // 盘旋高度对齐录制首帧，爬升中淡出 bias，避免瞬移到录制巡航高
        p.mocapAltBias = (p.y - p.targetY) - p.mocapRecStartAlt;
        // 低空进线：记下真实世界进线高度，供高度映射
        p.attackOriginY = p.y;
        p.mocapTick = 0;
        p.mocapBound = true;
        p.mocapJoined = false;
        p.mocapReseekAt = CarrierConfig.MOCAP_MATCH_RESEEK;
        // 无 reserved 机弹的跟飞机：保持已「释放」标记，避免 mocap 假投弹
        if (p.reservedBomb) {
            p.bombReleased = false;
        } else {
            p.bombReleased = true;
        }
    }

    /**
     * Motion Matching 重搜攻击轨起始帧（join 阶段）。
     * 参照 Ubisoft Learned Motion Matching：用当前姿态+期望轨迹选库中最近帧。
     */
    private void reseekAttackMocap(CarrierSimPlane p, CarrierMocapClip clip) {
        if (clip == null || clip.length() < 4 || p.mocapJoined) return;
        float courseBody = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        CarrierMocapMatch.Query q = new CarrierMocapMatch.Query();
        q.x = p.x;
        q.y = p.y;
        q.z = p.z;
        q.courseBody = courseBody;
        q.maxAlong = clip.targetAlong * 0.55;
        q.minAlong = -20.0;
        CarrierMocapMatch.fillStraightFuture(q, p.x, p.z, p.attackApproachYaw,
                Math.max(0.7, p.moveSpeed), 5, 10.0);
        int best = CarrierMocapMatch.findBest(clip, q, (idx, out) -> {
            CarrierMocapClip.Frame f = clip.frame(idx);
            out[0] = (float) (p.attackOriginX + p.attackFwdX * (f.along * p.attackScale)
                    + p.attackRightX * (f.cross + p.attackCrossBias));
            out[1] = (float) (p.targetY + f.alt + p.mocapAltBias);
            out[2] = (float) (p.attackOriginZ + p.attackFwdZ * (f.along * p.attackScale)
                    + p.attackRightZ * (f.cross + p.attackCrossBias));
            out[3] = Mth.wrapDegrees(p.attackApproachYaw + f.dYaw);
        }, Mth.clamp((int) p.mocapTick, 0, clip.length() - 1));
        // 只允许向前小幅跳，避免倒带
        if (best > p.mocapTick - 2 && best < p.mocapTick + 40) {
            p.mocapTick = best;
        }
    }

    private void releaseBombOnPullout(ServerLevel level, CarrierSimPlane p, float bodyYawDeg) {
        if (level == null || level.isClientSide) return;
        if (!p.reservedBomb) return;
        double yawRad = Math.toRadians(bodyYawDeg);
        double pitchRad = Math.toRadians(p.pitch);
        double cosP = Math.cos(pitchRad);
        boolean torpedo = p.torpedoRun || CarrierConfig.isTorpedo(p.bombKind);
        double inherit = torpedo
                ? Math.min(1.15, Math.max(0.55, p.moveSpeed * 0.9))
                : Math.min(0.4, Math.max(0.15, p.moveSpeed * 0.3));
        double vx = -Math.sin(yawRad) * cosP * inherit;
        double vy = torpedo
                ? -0.12
                : (Math.sin(pitchRad) * inherit * 0.35 - 0.2);
        double vz = Math.cos(yawRad) * cosP * inherit;

        double bx = p.x;
        double by = p.y - 0.4;
        double bz = p.z;
        // ESC 退出 RTS 后玩家回到指挥台，投弹点区块可能未加载 → 先强加载再刷实体
        leaseDropChunks(level, bx, bz, torpedo ? 600 : 200);

        String kind = CarrierConfig.normalizeBombKind(
                (p.bombKind != null && !p.bombKind.isEmpty()) ? p.bombKind : getBombKind());
        int fuzeMode = p.fuzeMode == CarrierConfig.FUZE_TIMED
                ? CarrierConfig.FUZE_TIMED : CarrierConfig.FUZE_IMPACT;
        double fall = Math.max(4.0, p.y - p.targetY);
        int timedTicks = Mth.clamp((int) (fall / 0.7), 12, 80);
        if (com.yourname.radaraddon.compat.cbcms.CbcMoreShellsBombCompat.dropBomb(
                level, kind, fuzeMode, timedTicks, bx, by, bz, vx, vy, vz)) {
            return;
        }
        // 无 CBC More Shells：回退 TNT
        PrimedTnt bomb = new PrimedTnt(level, bx, by, bz, null);
        bomb.setDeltaMovement(vx, vy, vz);
        bomb.setFuse(timedTicks);
        level.addFreshEntity(bomb);
    }

    /** 投弹点 3×3 区块临时强制加载，到期释放 */
    private void leaseDropChunks(ServerLevel level, double x, double z, int durationTicks) {
        if (level == null) return;
        int cx = SectionPos.blockToSectionCoord(Mth.floor(x));
        int cz = SectionPos.blockToSectionCoord(Mth.floor(z));
        int until = tick + Math.max(40, durationTicks);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int tx = cx + dx;
                int tz = cz + dz;
                level.getChunk(tx, tz);
                boolean found = false;
                for (DropChunkLease lease : dropChunkLeases) {
                    if (lease.cx == tx && lease.cz == tz) {
                        lease.untilTick = Math.max(lease.untilTick, until);
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    ChunkPos cp = new ChunkPos(tx, tz);
                    level.getChunkSource().addRegionTicket(DROP_TICKET, cp, DROP_TICKET_RADIUS, cp, true);
                    dropChunkLeases.add(new DropChunkLease(tx, tz, until));
                }
            }
        }
    }

    private void tickDropChunkLeases(ServerLevel level) {
        if (level == null || dropChunkLeases.isEmpty()) return;
        boolean expired = false;
        for (int i = dropChunkLeases.size() - 1; i >= 0; i--) {
            DropChunkLease lease = dropChunkLeases.get(i);
            if (tick < lease.untilTick) continue;
            unleaseChunk(level, lease);
            dropChunkLeases.remove(i);
            expired = true;
        }
        // 到期解强制可能误伤指挥台 RTS 强加载 → 若仍有人在俯视则补回
        if (expired) reforceCarrierChunksIfRts(level);
    }

    private void releaseAllDropChunkLeases(ServerLevel level) {
        if (dropChunkLeases.isEmpty()) return;
        if (level != null) {
            for (DropChunkLease lease : dropChunkLeases) {
                unleaseChunk(level, lease);
            }
            reforceCarrierChunksIfRts(level);
        }
        dropChunkLeases.clear();
    }

    private static void unleaseChunk(ServerLevel level, DropChunkLease lease) {
        ChunkPos cp = new ChunkPos(lease.cx, lease.cz);
        level.getChunkSource().removeRegionTicket(DROP_TICKET, cp, DROP_TICKET_RADIUS, cp, true);
    }

    /** 关服：释放本会话的投弹区块票（在会话自己的维度上） */
    public void releaseChunkLeases(MinecraftServer server) {
        releaseAllDropChunkLeases(server != null ? resolveLevel(server) : null);
    }

    private void reforceCarrierChunksIfRts(ServerLevel level) {
        if (level == null || boundBlock == null || level.getServer() == null) return;
        long key = boundBlock.asLong();
        for (ServerPlayer sp : level.getServer().getPlayerList().getPlayers()) {
            if (!sp.getPersistentData().getBoolean("carrier_rts_mode")) continue;
            if (sp.getPersistentData().getLong("carrier_rts_block") != key) continue;
            CarrierRtsSupport.forceCarrierChunks(level, boundBlock, true);
            return;
        }
    }

    private void beginLanding(CarrierSimPlane p) {
        p.path = null;
        p.pathDist = 0;
        p.landStage = 0;
        p.mocapBound = false;
        p.mocapTick = 0;
        p.mocapStep = 1.0;
        p.mocapCarry = 0;
        p.mocapJoined = false;
        p.mocapAltBias = 0;
        p.orbitRejoinTicks = 0;
        p.orbitTransit = false;
        p.orbitSoftTicks = 0;
        p.xferStage = 0;
        p.landExtendTicks = 0;
        p.dubinsPath = null;
        p.dubinsS = 0;
        double along = pattern != null ? pattern.alongOf(new Vec3(p.x, p.y, p.z)) : 0;
        // 无 mocap 时仍用旧拉出；有 mocap 则走 Dubins 对准（禁止超时瞬贴）
        boolean hasLandMocap = CarrierMocapClip.getLand().length() > 10;
        p.extending = !hasLandMocap && along > CarrierConfig.LAND_FINAL_START;
        p.approachAlt = Math.max(p.y, deckOrigin.y + CarrierConfig.LAND_APPROACH_ALT);
        p.glideStartAlong = 0;
        p.glideStartY = p.approachAlt;
        p.targetMoveSpeed = CarrierConfig.SPEED_APPROACH;
        if (p.moveSpeed <= 0.05) p.moveSpeed = CarrierConfig.SPEED_ORBIT;
        p.state = CarrierPlaneState.RETURN;
    }

    /**
     * 优先 mocap 降落：先 Dubins 大弯对准进近点，几何就绪再绑轨；
     * 无 mocap 时走旧 EXTEND → ALIGN → GLIDE。
     */
    private void tickLanding(CarrierSimPlane p) {
        if (pattern == null) {
            p.state = CarrierPlaneState.DECK;
            placeOnDeck(p);
            return;
        }
        if (p.extending) {
            tickLandingExtendOutbound(p);
            return;
        }
        CarrierMocapClip landClip = CarrierMocapClip.getLand();
        if (landClip.length() > 10) {
            if (!p.mocapBound) {
                tickLandingAlignDubins(p, landClip);
            } else {
                tickLandingMocap(p, landClip);
            }
            return;
        }
        tickLandingKinematic(p);
    }

    /**
     * 着舰拉出：飞向舰尾后的进近点（沿中线），不是只拧机头。
     * along 到位、靠近航点、或超时 → 结束拉出。
     */
    private void tickLandingExtendOutbound(CarrierSimPlane p) {
        p.landExtendTicks++;
        double along = pattern.alongOf(new Vec3(p.x, p.y, p.z));
        double right = pattern.rightOf(new Vec3(p.x, p.y, p.z));

        p.state = CarrierPlaneState.RETURN;
        p.y = Mth.lerp(0.06, p.y, p.approachAlt);
        p.pitch = -1.5f;

        double wpAlong = CarrierConfig.LAND_FINAL_START - 12.0;
        double wpRight = Mth.clamp(-right * 0.15, -8.0, 8.0);
        Vec3 wp = pattern.local(wpAlong, wpRight, p.approachAlt - pattern.deckY);
        float wantCourse = CarrierSteer.yawFromDir(wp.x - p.x, wp.z - p.z);

        p.targetMoveSpeed = CarrierConfig.SPEED_APPROACH;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
        CarrierSteer.flyBankToTurn(p, wantCourse, CarrierSteer.turnRadiusFor(p), CarrierConfig.ORBIT_BANK);
        p.engineRot = 11f;

        along = pattern.alongOf(new Vec3(p.x, p.y, p.z));
        double wdx = wp.x - p.x;
        double wdz = wp.z - p.z;
        double wdist = Math.sqrt(wdx * wdx + wdz * wdz);
        if (along <= CarrierConfig.LAND_FINAL_START
                || wdist < 18.0
                || p.landExtendTicks >= CarrierConfig.LAND_EXTEND_MAX_TICKS) {
            p.extending = false;
            p.landExtendTicks = 0;
        }
    }

    /**
     * 着舰对准：Dubins 飞到中线进近点（LAND_IP_ALONG）并对正甲板航向。
     * 过近/横在甲板上先外拉，禁止超时硬绑 / 直角拧入 / 远处瞬贴。
     */
    private void tickLandingAlignDubins(CarrierSimPlane p, CarrierMocapClip clip) {
        double rho = Math.max(22.0, CarrierConfig.TURN_RADIUS_LAND);
        double ipAlong = CarrierConfig.LAND_IP_ALONG;
        Vec3 ip = pattern.local(ipAlong, 0.0, p.approachAlt - pattern.deckY);

        double along = pattern.alongOf(new Vec3(p.x, p.y, p.z));
        double right = pattern.rightOf(new Vec3(p.x, p.y, p.z));
        float course = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        float courseErr = Math.abs(CarrierSteer.shortestDeltaYaw(course, deckYaw));

        double dx = ip.x - p.x;
        double dz = ip.z - p.z;
        double distIp = Math.sqrt(dx * dx + dz * dz);

        // along 越大越靠舰首：超过 IP 或侧偏过大 → 先外拉到 IP 后方再转入
        boolean needOutbound = along > ipAlong + rho * 0.35
                || (along > ipAlong - rho * 0.5 && Math.abs(right) > Math.max(18.0, rho * 0.45));

        double goalX;
        double goalZ;
        float goalYaw;
        if (needOutbound) {
            double rallyAlong = ipAlong - 2.4 * rho;
            double rallyRight = Mth.clamp(-right * 0.25, -20.0, 20.0);
            Vec3 rally = pattern.local(rallyAlong, rallyRight, p.approachAlt - pattern.deckY);
            goalX = rally.x;
            goalZ = rally.z;
            double rdx = goalX - p.x;
            double rdz = goalZ - p.z;
            if (rdx * rdx + rdz * rdz > 16.0) {
                goalYaw = CarrierSteer.yawFromDir(rdx, rdz);
            } else {
                goalYaw = Mth.wrapDegrees(deckYaw + 180f);
            }
        } else {
            goalX = ip.x;
            goalZ = ip.z;
            goalYaw = deckYaw;
        }

        ensureAttackDubins(p, goalX, goalZ, goalYaw, rho);
        followLandDubins(p, goalYaw, rho);

        p.y += Mth.clamp(p.approachAlt - p.y, -1.0, 1.0) * 0.12;
        p.pitch = Mth.lerp(0.1f, p.pitch, needOutbound ? -4f : -1.5f);
        p.engineRot = 10f + (float) (p.moveSpeed * 6f);
        p.state = CarrierPlaneState.RETURN;
        p.landStage = 0;

        along = pattern.alongOf(new Vec3(p.x, p.y, p.z));
        right = pattern.rightOf(new Vec3(p.x, p.y, p.z));
        course = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        courseErr = Math.abs(CarrierSteer.shortestDeltaYaw(course, deckYaw));
        dx = ip.x - p.x;
        dz = ip.z - p.z;
        distIp = Math.sqrt(dx * dx + dz * dz);

        double arriveR = Math.max(14.0, rho * 0.38);
        float courseOk = Math.max(CarrierConfig.LAND_ALIGN_YAW_OK, 12f);
        boolean geoReady = !needOutbound
                && distIp <= arriveR
                && courseErr <= courseOk
                && Math.abs(right) <= CarrierConfig.LAND_ALIGN_SIDE_OK
                && along <= ipAlong + arriveR
                && along >= ipAlong - rho * 1.35;

        boolean dubinsDone = p.dubinsPath != null && p.dubinsPath.valid
                && p.dubinsS >= p.dubinsPath.total - 2.0;
        boolean dubinsArrive = !needOutbound && dubinsDone
                && distIp <= arriveR * 1.7
                && courseErr <= courseOk * 1.35
                && Math.abs(right) <= CarrierConfig.LAND_ALIGN_SIDE_OK * 1.4;

        if (!(geoReady || dubinsArrive)) {
            return;
        }

        Vec3 slot = deckSlotPos(p.slot);
        double parkY = Math.max(deckOrigin.y + 0.15, slot.y);
        int nearestIdx = findNearestLandFrame(p, clip, slot, parkY);
        CarrierMocapClip.Frame gate = clip.frame(nearestIdx);
        double gx = slot.x + deckForward.x * gate.along + deckRight.x * gate.cross;
        double gz = slot.z + deckForward.z * gate.along + deckRight.z * gate.cross;
        double gy = Math.max(parkY, parkY + gate.alt);
        double dist3 = Math.sqrt(
                (gx - p.x) * (gx - p.x) + (gy - p.y) * (gy - p.y) + (gz - p.z) * (gz - p.z));
        if (dist3 > CarrierConfig.LAND_MOCAP_CATCH_DIST * 1.25) {
            // 几何到了 IP，但轨帧仍远：继续中线平飞靠近，不绑
            float want = Mth.wrapDegrees(deckYaw + (float) Mth.clamp(-right * 0.35, -12.0, 12.0));
            CarrierSteer.flyBankToTurn(p, want, rho, CarrierConfig.ORBIT_BANK * 0.7f);
            return;
        }

        p.mocapTick = nearestIdx;
        p.mocapBound = true;
        p.mocapJoined = false;
        p.mocapStep = 1.0;
        p.landStage = 1;
        p.landExtendTicks = 0;
        p.dubinsPath = null;
        p.dubinsS = 0;
    }

    /** 着舰 Dubins 跟随：进近速度 + 着陆转弯半径 */
    private void followLandDubins(CarrierSimPlane p, float fallbackYaw, double rho) {
        p.targetMoveSpeed = CarrierConfig.SPEED_APPROACH;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
        float wantCourse = fallbackYaw;
        if (p.dubinsPath != null && p.dubinsPath.valid && p.dubinsS < p.dubinsPath.total - 0.5) {
            double[] lx = new double[2];
            float[] ly = new float[1];
            CarrierDubins.lookahead(p.dubinsPath, p.dubinsS, CarrierConfig.DUBINS_LOOKAHEAD, lx, ly);
            double ldx = lx[0] - p.x;
            double ldz = lx[1] - p.z;
            if (ldx * ldx + ldz * ldz > 0.25) {
                wantCourse = CarrierSteer.yawFromDir(ldx, ldz);
            } else {
                wantCourse = ly[0];
            }
            if (p.dubinsS > p.dubinsPath.total - CarrierConfig.DUBINS_LOOKAHEAD * 1.5) {
                wantCourse = CarrierSteer.blendYaw(wantCourse, fallbackYaw, 0.45f);
            }
            CarrierSteer.flyBankToTurn(p, wantCourse, rho, CarrierConfig.ORBIT_BANK);
            p.dubinsS = Math.min(p.dubinsPath.total, p.dubinsS + p.moveSpeed);
        } else {
            CarrierSteer.flyBankToTurn(p, wantCourse, rho, CarrierConfig.ORBIT_BANK);
        }
    }

    /**
     * 录制轨相对停机位：along/cross/alt。
     * 已几何对准后绑轨；切入时限速混合，禁止远处瞬贴。
     */
    private void tickLandingMocap(CarrierSimPlane p, CarrierMocapClip clip) {
        Vec3 slot = deckSlotPos(p.slot);
        double parkY = Math.max(deckOrigin.y + 0.15, slot.y);

        if (p.mocapTick >= clip.length() - 1) {
            finishLandingOnDeck(p);
            return;
        }

        CarrierMocapClip.Sample f = clip.sample(p.mocapTick);
        double nx = slot.x + deckForward.x * f.along + deckRight.x * f.cross;
        double nz = slot.z + deckForward.z * f.along + deckRight.z * f.cross;
        double ny = Math.max(parkY, parkY + f.alt);

        double jx = nx - p.x;
        double jy = ny - p.y;
        double jz = nz - p.z;
        double joinDist = Math.sqrt(jx * jx + jy * jy + jz * jz);

        float bodyYaw = deckYaw + f.dYaw;
        float wantYaw = Mth.wrapDegrees(bodyYaw + CarrierConfig.yawOffset());
        float wantPitch = f.pitch;
        float wantRoll = f.roll;
        if (f.along > -8.0) {
            float t = (float) Mth.clamp((f.along + 8.0) / 8.0, 0, 1);
            wantPitch = Mth.lerp(t, f.pitch, 0f);
            wantRoll = Mth.lerp(t, f.roll, 0f);
        }

        if (!p.mocapJoined) {
            // 仍偏远：运动学飞向轨点，绝不大比例 lerp 瞬移
            if (joinDist > CarrierConfig.LAND_MOCAP_JOIN_DIST * 1.6) {
                p.state = CarrierPlaneState.RETURN;
                p.targetMoveSpeed = CarrierConfig.SPEED_APPROACH;
                p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
                float wantCourse = CarrierSteer.yawFromDir(jx, jz);
                double maxStep = Math.min(p.moveSpeed, CarrierConfig.LAND_MOCAP_JOIN_MAX_STEP);
                CarrierSteer.flyBankToTurn(p, wantCourse,
                        Math.max(22.0, CarrierConfig.TURN_RADIUS_LAND), CarrierConfig.ORBIT_BANK * 0.75f);
                double climb = ny - p.y;
                p.y += Mth.clamp(climb, -maxStep, maxStep) * 0.35;
                p.pitch = (float) Mth.clamp(-Math.toDegrees(Math.atan2(climb, Math.max(8.0, joinDist))), -10f, 6f);
                p.engineRot = 11f;
                if (joinDist < CarrierConfig.LAND_MOCAP_JOIN_DIST) {
                    p.mocapJoined = true;
                }
                return;
            }
            float b = CarrierConfig.LAND_MOCAP_BLEND;
            double maxStep = CarrierConfig.LAND_MOCAP_JOIN_MAX_STEP;
            if (joinDist > maxStep) {
                double s = maxStep / joinDist;
                p.x += jx * s;
                p.y += jy * s;
                p.z += jz * s;
            } else {
                p.x = Mth.lerp(b, p.x, nx);
                p.y = Mth.lerp(b, p.y, ny);
                p.z = Mth.lerp(b, p.z, nz);
            }
            p.yaw = Mth.wrapDegrees(CarrierSteer.blendYaw(p.yaw, wantYaw, b));
            p.course = Mth.wrapDegrees(CarrierSteer.toBodyYaw(p.yaw));
            p.pitch = Mth.lerp(b, p.pitch, wantPitch);
            p.roll = Mth.lerp(b, p.roll, wantRoll);
            p.moveSpeed = approachSpeed(p.moveSpeed, CarrierConfig.SPEED_APPROACH);
            p.engineRot = 10f;
            p.state = CarrierPlaneState.RETURN;
            if (joinDist < CarrierConfig.LAND_MOCAP_JOIN_DIST) {
                p.mocapJoined = true;
            }
            return;
        }

        // 按进近/拉平目标速度推进（录制常掉帧，1帧/tick 会像瞬移）
        double touch = clip.touchAlong;
        double wantSpd = CarrierConfig.SPEED_APPROACH;
        if (f.along >= touch - 8.0) {
            float se = (float) Mth.clamp((f.along - (touch - 8.0)) / Math.max(8.0, -touch + 8.0), 0, 1);
            wantSpd = Mth.lerp(se, CarrierConfig.SPEED_APPROACH, CarrierConfig.SPEED_FLARE);
        }
        if (f.along > -3.0) {
            wantSpd = Math.min(wantSpd, CarrierConfig.SPEED_FLARE);
        }
        CarrierMocapClip.Sample peek = clip.sample(Math.min(clip.length() - 1.0, p.mocapTick + 1.0));
        double spacing = Math.sqrt(
                (peek.along - f.along) * (peek.along - f.along)
                        + (peek.cross - f.cross) * (peek.cross - f.cross)
                        + (peek.alt - f.alt) * (peek.alt - f.alt));
        double dt = wantSpd / Math.max(0.12, spacing);
        dt = Mth.clamp(dt, 0.05, CarrierConfig.LAND_MOCAP_MAX_DT);
        p.mocapStep = dt;
        p.moveSpeed = wantSpd;

        p.x = nx;
        p.z = nz;
        p.y = ny;
        p.yaw = wantYaw;
        p.course = Mth.wrapDegrees(CarrierSteer.toBodyYaw(p.yaw));
        p.pitch = wantPitch;
        p.roll = wantRoll;
        p.engineRot = (float) (4.0 + Math.min(10.0, p.moveSpeed * 8.0));

        if (f.along < touch - 5.0) {
            p.state = CarrierPlaneState.RETURN;
        } else if (f.along < -3.0) {
            p.state = CarrierPlaneState.APPROACH;
        } else {
            p.state = CarrierPlaneState.RECOVER;
        }

        p.mocapTick = Math.min(clip.length() - 1.0, p.mocapTick + dt);
        if (p.mocapTick >= clip.length() - 1
                || (f.along > -1.5 && f.alt < 0.8 && p.moveSpeed < 0.05)) {
            finishLandingOnDeck(p);
        }
    }

    private int findNearestLandFrame(CarrierSimPlane p, CarrierMocapClip clip, Vec3 slot, double parkY) {
        float courseBody = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
        CarrierMocapMatch.Query q = new CarrierMocapMatch.Query();
        q.x = p.x;
        q.y = p.y;
        q.z = p.z;
        q.courseBody = courseBody;
        q.maxAlong = -6.0;
        q.minAlong = -900.0;
        CarrierMocapMatch.fillStraightFuture(q, p.x, p.z, deckYaw, Math.max(0.6, p.moveSpeed), 5, 8.0);
        // 期望轨迹沿甲板中线向停机位
        for (int i = 0; i < q.futX.length; i++) {
            double along = CarrierConfig.LAND_IP_ALONG + (i + 1) * 12.0;
            Vec3 wp = pattern.local(along, 0, p.approachAlt - pattern.deckY);
            q.futX[i] = wp.x;
            q.futZ[i] = wp.z;
            q.futY[i] = wp.y;
        }
        return CarrierMocapMatch.findBest(clip, q, (idx, out) -> {
            CarrierMocapClip.Frame f = clip.frame(idx);
            out[0] = (float) (slot.x + deckForward.x * f.along + deckRight.x * f.cross);
            out[1] = (float) Math.max(parkY, parkY + f.alt);
            out[2] = (float) (slot.z + deckForward.z * f.along + deckRight.z * f.cross);
            out[3] = Mth.wrapDegrees(deckYaw + f.dYaw);
        }, 0);
    }

    private void seekLandMocapGate(CarrierSimPlane p, double gx, double gy, double gz, double dist3) {
        p.state = CarrierPlaneState.RETURN;
        p.targetMoveSpeed = CarrierConfig.SPEED_APPROACH;
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
        float wantCourse = CarrierSteer.yawFromDir(gx - p.x, gz - p.z);
        double maxStep = Math.min(p.moveSpeed, dist3 * 0.28);
        if (p.moveSpeed > maxStep) p.moveSpeed = maxStep;
        CarrierSteer.flyBankToTurn(p, wantCourse, CarrierSteer.turnRadiusFor(p), CarrierConfig.ORBIT_BANK);
        double climb = gy - p.y;
        double stepY = Mth.clamp(climb, -maxStep, maxStep);
        p.y += stepY * 0.35;
        p.pitch = (float) Mth.clamp(-Math.toDegrees(Math.atan2(climb, Math.max(8.0, dist3))), -12f, 8f);
        p.engineRot = 11f;
        p.landStage = 0;
    }

    private void finishLandingOnDeck(CarrierSimPlane p) {
        p.state = CarrierPlaneState.DECK;
        placeOnDeck(p);
        p.moveSpeed = 0;
        p.targetMoveSpeed = 0;
        p.engineRot = 0;
        p.landStage = 0;
        p.extending = false;
        p.pendingRecall = false;
        p.forceLand = false;
        p.mocapBound = false;
        p.mocapJoined = false;
        p.mocapTick = 0;
        p.orbitTransit = false;
        p.orbitCx = Double.NaN;
        p.orbitCz = Double.NaN;
        p.turnaroundTicks = CarrierConfig.TURNAROUND_TICKS;
        p.reservedBomb = false;
        if (p.clearSquadronOnLand) {
            p.squadronId = 0;
            p.clearSquadronOnLand = false;
        }
        // 着舰后开始补弹读秒；机炮挂载回满机炮弹，其它挂载清零机炮
        if (CarrierConfig.isGun(p.bombKind)) {
            p.gunAmmo = CarrierConfig.STRAFE_AMMO_PER_PLANE;
            p.bombsLoaded = 0;
            p.reloadTicks = 0;
        } else {
            p.gunAmmo = 0;
            if (p.bombsLoaded < CarrierConfig.bombsPerPlane(p.bombKind)) {
                p.reloadTicks = CarrierConfig.BOMB_RELOAD_TICKS;
            }
        }
        hudDirty = true;
    }

    public boolean consumeHudDirty() {
        if (!hudDirty) return false;
        hudDirty = false;
        return true;
    }

    public void markHudDirty() {
        hudDirty = true;
    }

    /** 无降落 mocap 时的旧运动学：EXTEND/ALIGN → GLIDE → BRAKE */
    private void tickLandingKinematic(CarrierSimPlane p) {
        Vec3 slot = deckSlotPos(p.slot);
        double parkAlong = pattern.alongOf(slot);
        double parkY = Math.max(deckOrigin.y + 0.15, slot.y);
        double touchAlong = parkAlong - CarrierConfig.LAND_TOUCH_BEFORE_PARK;
        double along = pattern.alongOf(new Vec3(p.x, p.y, p.z));
        double right = pattern.rightOf(new Vec3(p.x, p.y, p.z));
        float bodyYaw = p.yaw - CarrierConfig.yawOffset();

        if (p.landStage == 0) {
            // 拉出已在 tickLandingExtendOutbound；此处只做对准后进浅降
            if (p.extending) {
                tickLandingExtendOutbound(p);
                return;
            }
            p.state = CarrierPlaneState.RETURN;
            p.y = Mth.lerp(0.06, p.y, p.approachAlt);
            p.pitch = -1.5f;

            // 对正甲板航向 + 朝中线微调瞄准角
            float wantCourse = Mth.wrapDegrees(deckYaw + (float) Mth.clamp(-right * 0.4, -16.0, 16.0));
            p.targetMoveSpeed = CarrierConfig.SPEED_APPROACH;
            p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);
            CarrierSteer.flyBankToTurn(p, wantCourse, CarrierSteer.turnRadiusFor(p), CarrierConfig.ORBIT_BANK);
            p.engineRot = 11f;

            along = pattern.alongOf(new Vec3(p.x, p.y, p.z));
            right = pattern.rightOf(new Vec3(p.x, p.y, p.z));
            float courseBody = Float.isFinite(p.course) ? p.course : CarrierSteer.toBodyYaw(p.yaw);
            float yawErr = CarrierSteer.shortestDeltaYaw(courseBody, deckYaw);

            if (Math.abs(yawErr) <= CarrierConfig.LAND_ALIGN_YAW_OK
                    && Math.abs(right) <= CarrierConfig.LAND_ALIGN_SIDE_OK) {
                p.landStage = 1;
                p.glideStartAlong = along;
                p.glideStartY = Math.max(p.y, deckOrigin.y + CarrierConfig.LAND_APPROACH_ALT);
                p.roll = CarrierSteer.stepToward(p.roll, 0f, CarrierConfig.BANK_RATE);
                if (along >= touchAlong) {
                    p.landStage = 2;
                }
            }
            return;
        }

        if (p.landStage == 1) {
            p.state = CarrierPlaneState.APPROACH;
            p.course = Float.isFinite(p.course) ? p.course : deckYaw;

            double start = p.glideStartAlong;
            double span = Math.max(40.0, touchAlong - start);
            if (touchAlong - along < 35) {
                span = Math.max(span, 55.0);
                start = touchAlong - span;
            }
            double remain = touchAlong - along;
            double u = 1.0 - Mth.clamp(remain / span, 0.0, 1.0);

            float su = (float) Mth.clamp(u, 0.0, 1.0);
            float se = su * su * (3f - 2f * su);
            p.targetMoveSpeed = Mth.lerp(se, CarrierConfig.SPEED_APPROACH, CarrierConfig.SPEED_FLARE);
            p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed);

            double yStart = p.glideStartY;
            double yFlare = parkY + 2.0;
            double yTouch = parkY + 0.2;
            double flareU = 1.0 - CarrierConfig.LAND_FLARE_REMAIN_FRAC;
            if (u < flareU) {
                float t = (float) (u / flareU);
                float te = t * t * (3f - 2f * t);
                te = te * te;
                p.y = Mth.lerp(te, yStart, yFlare);
                double drop = yStart - yFlare;
                double horiz = span * flareU;
                float slopeDeg = (float) Math.toDegrees(Math.atan2(drop, Math.max(1.0, horiz)));
                p.pitch = Mth.clamp(-slopeDeg, -7f, -2f);
            } else {
                float t = (float) Mth.clamp((u - flareU) / Math.max(1e-3, 1.0 - flareU), 0, 1);
                p.y = Mth.lerp(t, yFlare, yTouch);
                p.pitch = Mth.lerp(t, -2f, CarrierConfig.FLARE_PITCH);
            }

            // 浅降：沿甲板航向飞，轻微朝中线修正
            float wantCourse = Mth.wrapDegrees(deckYaw + (float) Mth.clamp(-right * 0.25, -10.0, 10.0));
            CarrierSteer.flyBankToTurn(p, wantCourse, CarrierConfig.TURN_RADIUS_LAND, CarrierConfig.ORBIT_BANK * 0.55f);
            p.roll = CarrierSteer.stepToward(p.roll, 0f, CarrierConfig.BANK_RATE * 0.6f);
            right = pattern.rightOf(new Vec3(p.x, p.y, p.z));
            p.y = Math.max(parkY, p.y);
            p.engineRot = 8f;

            along = pattern.alongOf(new Vec3(p.x, p.y, p.z));
            if (along >= touchAlong) {
                p.landStage = 2;
            }
            return;
        }

        p.state = CarrierPlaneState.RECOVER;
        p.yaw = deckYaw + CarrierConfig.yawOffset();
        p.pitch = Mth.lerp(0.2f, p.pitch, 0f);
        p.roll = 0;
        p.y = parkY;

        double dx = slot.x - p.x;
        double dz = slot.z - p.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        float k = (float) Mth.clamp(1.0 - dist / 28.0, 0, 1);
        float ke = k * k * (3f - 2f * k);
        p.targetMoveSpeed = Mth.lerp(ke, CarrierConfig.SPEED_BRAKE_START, CarrierConfig.SPEED_BRAKE_END);
        p.moveSpeed = approachSpeed(p.moveSpeed, p.targetMoveSpeed, CarrierConfig.SPEED_DECEL * 1.4);

        if (dist < 0.55 || (p.moveSpeed < 0.07 && dist < 2.0)) {
            finishLandingOnDeck(p);
            return;
        }
        double inv = 1.0 / dist;
        p.x += dx * inv * p.moveSpeed;
        p.z += dz * inv * p.moveSpeed;
        p.engineRot = (float) (3.5 * Mth.clamp(dist / 25.0, 0, 1));
    }

    private void advanceAlongHeading(CarrierSimPlane p, float bodyYawDeg, double speed) {
        p.moveSpeed = speed;
        CarrierSteer.flyBankToTurn(p, bodyYawDeg, CarrierConfig.TURN_RADIUS_LAND, CarrierConfig.ORBIT_BANK);
    }

    private void setupDeckFromPlayer(ServerPlayer player) {
        float yRot = player.getYRot();
        double fx = -Math.sin(Math.toRadians(yRot));
        double fz = Math.cos(Math.toRadians(yRot));
        shipyardForward = new Vec3(fx, 0, fz).normalize();
        shipyardRight = new Vec3(-fz, 0, fx).normalize();
        shipyardOrigin = player.position().add(shipyardForward.scale(10)).add(0, 1.2, 0);
        carrierShipId = 0;
        // 命令甲板：若玩家站在船上，也跟船
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(player.serverLevel(),
                    BlockPos.containing(player.position()));
            if (ship != null) {
                carrierShipId = VS2ReflectionHelper.getShipId(ship);
                // 玩家世界坐标 → 船坞：用反变换近似存船坞原点
                // 简化：把当前世界原点当作「已是世界」；仅当 shipId!=0 时每 tick 用方块绑定更准
                // 命令路径无方块：不跟船，保持陆地帧
                carrierShipId = 0;
            }
        }
        applyWorldFrame(shipyardOrigin, shipyardForward, shipyardRight);
    }

    /** FACING = 舰艏；甲板原点。isDeckAnchor=true 时原点在飞行甲板方块表面。 */
    public void setupDeckFromFacing(ServerLevel level, BlockPos blockPos, Direction facing) {
        setupDeckFromFacing(level, blockPos, facing, false);
    }

    public void setupDeckFromFacing(ServerLevel level, BlockPos blockPos, Direction facing, boolean isDeckAnchor) {
        shipyardForward = new Vec3(facing.getStepX(), 0, facing.getStepZ()).normalize();
        shipyardRight = new Vec3(-shipyardForward.z, 0, shipyardForward.x).normalize();
        this.deckAnchor = isDeckAnchor;
        if (isDeckAnchor) {
            shipyardOrigin = Vec3.atCenterOf(blockPos).add(0, CarrierConfig.DECK_ANCHOR_Y, 0);
        } else {
            shipyardOrigin = Vec3.atCenterOf(blockPos)
                    .add(shipyardForward.scale(10.0))
                    .add(0, CarrierConfig.DECK_SURFACE_OFFSET, 0);
        }
        carrierShipId = 0;
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, blockPos);
            if (ship != null) {
                carrierShipId = VS2ReflectionHelper.getShipId(ship);
            }
        }
        refreshDeckWorldFrame(level);
    }

    /** GUI / 命令在 tick 间隙调用时，先刷新跟船甲板帧 */
    public void ensureDeckFrame(ServerLevel level) {
        if (level != null) refreshDeckWorldFrame(level);
    }

    /**
     * 把甲板原点抬到可见飞行甲板附近。
     * VS：指挥台常在舰岛/机库，+1 格仍在船体内部 → 按世界 AABB 顶抬升。
     * 陆地：从原点向上扫，找最高「实心+上方空气」作为甲板面。
     */
    private Vec3 liftDeckToSurface(ServerLevel level, Vec3 origin) {
        if (origin == null) return Vec3.ZERO;
        // 已绑定飞行甲板方块：高度即甲板面，不再抬到舰顶
        if (deckAnchor) return origin;
        if (carrierShipId != 0 && level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipById(level, carrierShipId);
            AABB box = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
            if (box == null) {
                var opt = VsShipCache.get(level, carrierShipId);
                if (opt.isPresent()) {
                    var s = opt.get();
                    double top = s.pos().y + s.dy() * 0.5;
                    if (top > origin.y + CarrierConfig.DECK_LIFT_IF_SHIP_TOP_ABOVE) {
                        return new Vec3(origin.x, top - CarrierConfig.DECK_BELOW_SHIP_TOP, origin.z);
                    }
                }
            } else if (box.maxY > origin.y + CarrierConfig.DECK_LIFT_IF_SHIP_TOP_ABOVE) {
                return new Vec3(origin.x, box.maxY - CarrierConfig.DECK_BELOW_SHIP_TOP, origin.z);
            }
            return origin;
        }
        if (level == null) return origin;
        int base = Mth.floor(origin.y);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // 取指挥台前方柱子上「最低」的可站立面，避免扫到桅杆顶
        for (int dy = 0; dy <= 48; dy++) {
            m.set(Mth.floor(origin.x), base + dy, Mth.floor(origin.z));
            if (!level.getBlockState(m).isAir() && level.getBlockState(m.above()).isAir()) {
                return new Vec3(origin.x, m.getY() + 1.05, origin.z);
            }
        }
        return origin;
    }

    /** 每 tick：船坞甲板帧 → 世界；船丢失则保持上次世界帧（禁止把船坞坐标当世界用） */
    private void refreshDeckWorldFrame(ServerLevel level) {
        if (shipyardOrigin == null) return;
        // 晚绑定：指挥台后来才挂到 VS 船
        if (carrierShipId == 0 && boundBlock != null && level != null
                && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, boundBlock);
            if (ship != null) {
                carrierShipId = VS2ReflectionHelper.getShipId(ship);
            }
        }
        if (carrierShipId != 0 && level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipById(level, carrierShipId);
            if (ship != null) {
                Vec3 o = VS2ReflectionHelper.shipyardPosToWorld(
                        ship, shipyardOrigin.x, shipyardOrigin.y, shipyardOrigin.z);
                Vec3 fw = VS2ReflectionHelper.transformDirectionToWorld(ship, shipyardForward);
                if (o != null && fw != null) {
                    Vec3 fH = new Vec3(fw.x, 0, fw.z);
                    if (fH.lengthSqr() < 1e-8) fH = shipyardForward;
                    fH = fH.normalize();
                    Vec3 rH = new Vec3(-fH.z, 0, fH.x);
                    applyWorldFrame(liftDeckToSurface(level, o), fH, rH);
                    return;
                }
            }
            // 变换失败：保留上次好帧；没有则用方块世界坐标应急
            if (pattern != null) return;
            if (boundBlock != null) {
                Vec3 bw = VsShipCache.getBlockWorldPos(level, boundBlock);
                Vec3 o = bw.add(shipyardForward.scale(10.0)).add(0, CarrierConfig.DECK_SURFACE_OFFSET, 0);
                applyWorldFrame(liftDeckToSurface(level, o), shipyardForward, shipyardRight);
                return;
            }
        }
        applyWorldFrame(liftDeckToSurface(level, shipyardOrigin), shipyardForward, shipyardRight);
    }

    private void applyWorldFrame(Vec3 origin, Vec3 forward, Vec3 right) {
        deckOrigin = origin;
        deckForward = forward.normalize();
        deckRight = right.normalize();
        deckYaw = (float) Math.toDegrees(Math.atan2(-deckForward.x, deckForward.z));
        pattern = new CarrierPattern(deckOrigin, deckForward, deckRight, deckYaw);
    }

    private double bowAlong() {
        return (CarrierConfig.MAX_SLOTS - 1) * CarrierConfig.DECK_SLOT_SPACING;
    }

    /**
     * 固定机位布局（按 MAX_SLOTS），禁止依赖当前架数——否则每组装一架全体甲板机挪位导致剧烈抖动。
     */
    private Vec3 deckSlotPos(int slot) {
        int s = Math.max(0, Math.min(CarrierConfig.MAX_SLOTS - 1, slot));
        double along = (CarrierConfig.MAX_SLOTS - 1 - s) * CarrierConfig.DECK_SLOT_SPACING;
        double side = (s % 2 == 0) ? -2.8 : 2.8;
        return deckOrigin.add(deckForward.scale(along)).add(deckRight.scale(side));
    }

    private void placeOnDeck(CarrierSimPlane p) {
        Vec3 slot = deckSlotPos(p.slot);
        p.x = slot.x;
        p.y = slot.y;
        p.z = slot.z;
        p.yaw = deckYaw + CarrierConfig.yawOffset();
        p.pitch = 0;
        p.roll = 0;
        p.engineRot = 0;
        p.gearState = 1f;
    }

    public void syncAll(MinecraftServer server) {
        ServerLevel level = resolveLevel(server);
        List<CarrierGhostPlane> snap = snapshot(level);
        Vec3 syncCenter = deckOrigin;
        if ((syncCenter == null || syncCenter.lengthSqr() < 1e-6) && boundBlock != null && level != null) {
            syncCenter = VsShipCache.getBlockWorldPos(level, boundBlock);
        }
        if (syncCenter == null) syncCenter = Vec3.ZERO;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            if (!sp.level().dimension().location().equals(dim)) continue;
            if (sp.position().distanceToSqr(syncCenter) > CarrierConfig.VIEW_RANGE * CarrierConfig.VIEW_RANGE) {
                continue;
            }
            RadarAddonNetwork.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> sp),
                    new CarrierPlaneSyncPacket(sessionId, snap, false));
        }
    }

    private List<CarrierGhostPlane> snapshot(ServerLevel level) {
        // 始终发世界坐标。船坞局部同步曾导致客户端变换失败时甲板机“消失”、起飞才瞬移出现。
        // SYNC_INTERVAL=1 时世界坐标跟船已足够稳。
        List<CarrierGhostPlane> out = new ArrayList<>(planes.size());
        for (CarrierSimPlane s : planes) {
            CarrierGhostPlane g = new CarrierGhostPlane();
            g.sessionId = sessionId;
            g.id = s.id;
            g.modelId = s.modelId;
            g.x = s.x;
            g.y = s.y;
            g.z = s.z;
            g.yaw = s.yaw;
            g.pitch = s.pitch;
            g.roll = s.roll;
            g.engineRot = s.engineRot;
            g.gearState = s.gearState;
            g.state = s.state.id;
            g.shipId = carrierShipId;
            g.flags = 0;
            g.squadronId = s.squadronId;
            boolean airborne = s.state != CarrierPlaneState.DECK;
            if (airborne && Double.isFinite(s.orbitCx) && Double.isFinite(s.orbitCz)) {
                g.flags |= CarrierGhostPlane.FLAG_ORBIT;
                g.orbitCx = s.orbitCx;
                g.orbitCz = s.orbitCz;
                double r = s.orbitTransit ? s.targetRadius : s.radius;
                g.orbitRadius = (float) Math.max(8.0, r);
            }
            if (airborne && s.orbitTransit
                    && Double.isFinite(s.xferEntryX) && Double.isFinite(s.xferExitX)) {
                g.flags |= CarrierGhostPlane.FLAG_XFER;
                g.xferExitX = s.xferExitX;
                g.xferExitZ = s.xferExitZ;
                g.xferEntryX = s.xferEntryX;
                g.xferEntryZ = s.xferEntryZ;
            } else if (airborne && s.orbitTransit && Double.isFinite(s.xferEntryX)) {
                // entryOnly：无出场点，用当前位置作起点
                g.flags |= CarrierGhostPlane.FLAG_XFER;
                g.xferExitX = s.x;
                g.xferExitZ = s.z;
                g.xferEntryX = s.xferEntryX;
                g.xferEntryZ = s.xferEntryZ;
            }
            out.add(g);
        }
        return out;
    }

    public static ResourceLocation parseModel(String s) {
        if (s == null || s.isBlank()) return new ResourceLocation(CarrierConfig.DEFAULT_MODEL);
        ResourceLocation rl = ResourceLocation.tryParse(s.trim());
        return rl != null ? rl : new ResourceLocation(CarrierConfig.DEFAULT_MODEL);
    }

    /** 持久化编队（位姿 + 粗状态；攻击中回盘旋待命） */
    public CompoundTag saveFleetNbt() {
        CompoundTag root = new CompoundTag();
        root.putInt("nextId", nextId);
        root.putLong("shipId", carrierShipId);
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (CarrierSimPlane p : planes) {
            CompoundTag t = new CompoundTag();
            t.putInt("id", p.id);
            t.putInt("slot", p.slot);
            t.putInt("squadronId", p.squadronId);
            t.putString("bombKind", p.bombKind == null ? CarrierConfig.BOMB_HE : p.bombKind);
            t.putInt("fuzeMode", p.fuzeMode);
            t.putString("model", p.modelId != null ? p.modelId.toString() : CarrierConfig.DEFAULT_MODEL);
            // 飞行中攻击态存盘时降为盘旋，避免重载卡 mocap
            CarrierPlaneState st = p.state;
            if (st == CarrierPlaneState.ATTACK) st = CarrierPlaneState.CRUISE;
            if (st == CarrierPlaneState.LAUNCH) st = CarrierPlaneState.CRUISE;
            if (st == CarrierPlaneState.RETURN || st == CarrierPlaneState.APPROACH
                    || st == CarrierPlaneState.RECOVER) st = CarrierPlaneState.CRUISE;
            t.putByte("state", st.id);
            t.putDouble("x", p.x);
            t.putDouble("y", p.y);
            t.putDouble("z", p.z);
            t.putFloat("yaw", p.yaw);
            t.putFloat("pitch", p.pitch);
            t.putFloat("roll", p.roll);
            t.putFloat("course", p.course);
            t.putFloat("phase", p.phase);
            t.putDouble("radius", p.radius);
            t.putDouble("orbitAlt", p.orbitAlt);
            t.putDouble("targetRadius", p.targetRadius);
            t.putDouble("targetOrbitAlt", p.targetOrbitAlt);
            t.putDouble("moveSpeed", p.moveSpeed);
            if (Double.isFinite(p.orbitCx)) t.putDouble("orbitCx", p.orbitCx);
            if (Double.isFinite(p.orbitCz)) t.putDouble("orbitCz", p.orbitCz);
            t.putBoolean("orbitTransit", p.orbitTransit);
            t.putLong("trackShipId", p.trackShipId);
            t.putInt("turnaround", p.turnaroundTicks);
            t.putInt("bombsLoaded", p.bombsLoaded);
            t.putInt("gunAmmo", p.gunAmmo);
            t.putInt("reloadTicks", p.reloadTicks);
            t.putBoolean("pendingRecall", false);
            t.putBoolean("reservedBomb", false);
            list.add(t);
        }
        root.put("planes", list);
        return root;
    }

    public void loadFleetNbt(ServerLevel level, BlockPos blockPos, Direction facing, CompoundTag root) {
        releaseAllDropChunkLeases(resolveLevel(level.getServer()));
        clear();
        dropChunkLeases.clear();
        // 会话绑定指挥台 Key；blockPos 可能是飞行甲板锚点
        if (blockKey != null) boundBlock = blockKey.pos();
        else boundBlock = blockPos.immutable();
        dim = level.dimension().location();
        setupDeckFromFacing(level, blockPos, facing, true);
        nextId = Math.max(1, root.getInt("nextId"));
        net.minecraft.nbt.ListTag list = root.getList("planes", 10);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            CarrierSimPlane p = new CarrierSimPlane();
            p.id = t.getInt("id");
            p.slot = t.getInt("slot");
            p.squadronId = t.contains("squadronId") ? t.getInt("squadronId") : 0;
            if (t.contains("bombKind")) p.bombKind = t.getString("bombKind");
            if (t.contains("fuzeMode")) p.fuzeMode = t.getInt("fuzeMode");
            p.modelId = parseModel(t.getString("model"));
            p.state = CarrierPlaneState.byId(t.getByte("state"));
            p.x = t.getDouble("x");
            p.y = t.getDouble("y");
            p.z = t.getDouble("z");
            p.yaw = t.getFloat("yaw");
            p.pitch = t.getFloat("pitch");
            p.roll = t.getFloat("roll");
            p.course = t.contains("course") ? t.getFloat("course") : CarrierSteer.toBodyYaw(p.yaw);
            p.phase = t.getFloat("phase");
            p.radius = t.contains("radius") ? t.getDouble("radius") : CarrierConfig.ORBIT_RADIUS;
            p.orbitAlt = t.contains("orbitAlt") ? t.getDouble("orbitAlt") : CarrierConfig.ORBIT_ALT;
            p.targetRadius = t.contains("targetRadius") ? t.getDouble("targetRadius") : p.radius;
            p.targetOrbitAlt = t.contains("targetOrbitAlt") ? t.getDouble("targetOrbitAlt") : p.orbitAlt;
            p.moveSpeed = t.contains("moveSpeed") ? t.getDouble("moveSpeed") : CarrierConfig.SPEED_ORBIT;
            p.targetMoveSpeed = p.state == CarrierPlaneState.DECK ? 0 : CarrierConfig.SPEED_ORBIT;
            p.orbitCx = t.contains("orbitCx") ? t.getDouble("orbitCx") : Double.NaN;
            p.orbitCz = t.contains("orbitCz") ? t.getDouble("orbitCz") : Double.NaN;
            p.orbitTransit = t.contains("orbitTransit") && t.getBoolean("orbitTransit");
            // 重载后清半截切线状态，下一 tick 若需改航会重新求解
            if (p.orbitTransit) {
                p.orbitTransit = false;
                p.xferStage = 0;
            }
            p.trackShipId = t.contains("trackShipId") ? t.getLong("trackShipId") : 0L;
            p.turnaroundTicks = t.getInt("turnaround");
            p.bombsLoaded = t.contains("bombsLoaded") ? t.getInt("bombsLoaded") : 0;
            p.gunAmmo = t.contains("gunAmmo") ? t.getInt("gunAmmo") : 0;
            p.reloadTicks = t.contains("reloadTicks") ? t.getInt("reloadTicks") : 0;
            p.pendingRecall = false;
            p.reservedBomb = false;
            if (p.state == CarrierPlaneState.DECK) {
                placeOnDeck(p);
            } else {
                p.gearState = 0f;
            }
            planes.add(p);
            if (p.id >= nextId) nextId = p.id + 1;
        }
        if (level.getServer() != null) syncAll(level.getServer());
    }

}
