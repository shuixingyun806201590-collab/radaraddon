package com.yourname.radaraddon.vehicle.ladder;

import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

/**
 * Aircraft boarding ladder (BL-1, user 10-26: "实体的话又不好做碰撞箱让玩家踩上去，方块的话又会阻碍 vs 实体，而且还要能推着移动，
 * 又要能升降调节高度"; GPT art on art/boarding-ladder-20261026).
 * <ul>
 * <li>An entity, so VS ships never collide with it (a block would stop an aircraft taxiing; a ship would fight the
 * aircraft's own collision). Players stand on it through BoardingLadderPart collision cells: the cart, the entrance tread,
 * seven treads (each rise at most 0.32, under the 0.6 step), the platform deck and its side rails.</li>
 * <li>Platform height 1-3 blocks, eased at the art's 0.5 block/s; whoever stands on a moving cell is carried with it (as a
 * shulker lid lifts what sits on it), on both sides.</li>
 * <li>Click the ladder (treads, deck, rails): dock - it looks just ahead of the deck's front edge for a door sill or deck at
 * that level with headroom (the world or a VS ship, WorldShipRayClip) and sets the platform to it; with nothing in reach it steps up half a block (back to 1 after
 * 3). Sneak-click the ladder: down a quarter block. Click the cart or the entrance tread on it: take hold and push it (it
 * rolls ahead of you, facing where you look, feet up, wheels turning); while pushing, a click anywhere on it lets go, as
 * does walking off. Sneak-click the cart: fold it back into the item. A held use key counts once (CLICK_GAP).</li>
 * </ul>
 * Synced: platform height, target height, rolling (vanilla entity data); position and heading by the vanilla tracker,
 * eased on the client. Saved: Height, Target. Top-level class.
 */
public class BoardingLadderEntity extends Entity {
    static final EntityDataAccessor<Float> HEIGHT = SynchedEntityData.defineId(BoardingLadderEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Float> TARGET = SynchedEntityData.defineId(BoardingLadderEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Boolean> ROLLING = SynchedEntityData.defineId(BoardingLadderEntity.class, EntityDataSerializers.BOOLEAN);
    /** Pushing: the ladder's centre this far ahead of the pusher; top speed (blocks/tick); turn rate (deg/tick); let go beyond. */
    static final double PUSH_AHEAD = 2.1, PUSH_SPEED = .3, PUSH_TURN = 9, PUSH_REACH = 5;
    /** A thing counts as standing on a cell when its feet are this close to the cell top. */
    static final double STAND = .06;
    private static final Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    private final BoardingLadderPart[] parts;
    private final AABB[] boxes;
    /** The union of the cells (placeParts), null until first placed: LadderPartIndex skips the parts of a ladder this misses (BL-4). */
    private AABB partBounds;
    private UUID pusher;
    /** The last click on this ladder (server, not saved): a held use key's repeats are ignored. */
    private UUID lastClicker;
    private long lastClick;
    // client: eased pose and the renderer's state
    private int lerpSteps;
    private double lerpX, lerpY, lerpZ, lerpYaw;
    public float prevHeight = 1, renderHeight = 1, prevFeet, feet, prevWheel, wheel;

    public BoardingLadderEntity(EntityType<? extends BoardingLadderEntity> type, Level level) {
        super(type, level);
        double[][] cells = BoardingLadderGeometry.cells(BoardingLadderGeometry.MIN_H);
        parts = new BoardingLadderPart[cells.length];
        boxes = new AABB[cells.length];
        for (int i = 0; i < cells.length; i++) parts[i] = new BoardingLadderPart(this, i, (int) cells[i][BoardingLadderGeometry.KIND]);
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);   // the parts take the ids after it, on both sides (as the ender dragon)
        blocksBuilding = true;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(HEIGHT, 1f);
        entityData.define(TARGET, 1f);
        entityData.define(ROLLING, false);
    }

    public float height() { return entityData.get(HEIGHT); }

    public float target() { return entityData.get(TARGET); }

    public boolean rolling() { return entityData.get(ROLLING); }

    void setTarget(double h) { entityData.set(TARGET, (float) BoardingLadderGeometry.clampHeight(h)); }

    @Override
    public void setId(int id) {
        super.setId(id);
        if (parts != null) for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    /** The union of this ladder's cells as last placed, or null before the first placement (LadderPartIndex, BL-4). */
    AABB partBounds() { return partBounds; }

    /**
     * Forge multipart, but the Server/ClientLevel tracking callbacks ask LadderPartIndex.trackStart/trackEnd instead, which keep
     * the parts out of Forge's global part table (BL-4).
     */
    @Override
    public boolean isMultipartEntity() { return true; }

    @Override
    public PartEntity<?>[] getParts() { return parts; }

    // ------------------------------------------------------------------ tick

    @Override
    public void tick() {
        super.tick();
        prevHeight = renderHeight;
        prevFeet = feet;
        prevWheel = wheel;
        double ox = getX(), oz = getZ();
        if (level().isClientSide) clientMove();
        else serverMove();
        float h = height();
        if (!level().isClientSide && h != target()) {
            float t = target();
            entityData.set(HEIGHT, (float) (h + Mth.clamp(t - h, -BoardingLadderGeometry.RATE, BoardingLadderGeometry.RATE)));
        }
        renderHeight = height();
        feet = (float) Mth.approach(feet, rolling() ? (float) BoardingLadderGeometry.FOOT_LIFT : 0f, .02f);
        double fx = -Math.sin(Math.toRadians(getYRot())), fz = Math.cos(Math.toRadians(getYRot()));
        wheel -= (float) (((getX() - ox) * fx + (getZ() - oz) * fz) / BoardingLadderGeometry.WHEEL_R);
        placeParts(true);
    }

    private void serverMove() {
        Player p = pusher == null ? null : level().getPlayerByUUID(pusher);
        if (pusher != null && (p == null || !p.isAlive() || p.isSpectator() || p.distanceToSqr(this) > PUSH_REACH * PUSH_REACH)) letGo(p);
        Vec3 v = getDeltaMovement();
        double vx = 0, vz = 0;
        if (p != null && pusher != null) {
            float look = p.getYRot();
            double ax = p.getX() - Math.sin(Math.toRadians(look)) * PUSH_AHEAD, az = p.getZ() + Math.cos(Math.toRadians(look)) * PUSH_AHEAD;
            vx = (ax - getX()) * .35;
            vz = (az - getZ()) * .35;
            double sp = Math.sqrt(vx * vx + vz * vz);
            if (sp > PUSH_SPEED) { vx *= PUSH_SPEED / sp; vz *= PUSH_SPEED / sp; }
            setYRot(getYRot() + (float) Mth.clamp(Mth.wrapDegrees(look - getYRot()), -PUSH_TURN, PUSH_TURN));
        }
        double vy = onGround() ? -.04 : Math.max(v.y - .08, -1.5);
        move(MoverType.SELF, new Vec3(vx, vy, vz));
        setDeltaMovement(vx, onGround() ? 0 : vy, vz);
        entityData.set(ROLLING, pusher != null);
        snapToNet();
    }

    /**
     * Keeps the pose on what the client decodes from the entity packets (BoardingLadderGeometry.netYaw / netPos, BL-3), so the
     * collision cells are identical on both sides and the server's move check never sees an edge the client did not.
     */
    void snapToNet() {
        float yaw = BoardingLadderGeometry.netYaw(getYRot());
        if (yaw != getYRot()) setYRot(yaw);
        double x = BoardingLadderGeometry.netPos(getX(), false), y = BoardingLadderGeometry.netPos(getY(), true), z = BoardingLadderGeometry.netPos(getZ(), false);
        if (x != getX() || y != getY() || z != getZ()) setPos(x, y, z);
    }

    private void clientMove() {
        if (lerpSteps == 1) {
            // the last step lands exactly on the server pose (a + (b - a) need not equal b): the cells must match it (BL-3)
            setPos(lerpX, lerpY, lerpZ);
            setYRot((float) lerpYaw);
            lerpSteps = 0;
        } else if (lerpSteps > 1) {
            setPos(getX() + (lerpX - getX()) / lerpSteps, getY() + (lerpY - getY()) / lerpSteps, getZ() + (lerpZ - getZ()) / lerpSteps);
            setYRot(getYRot() + (float) Mth.wrapDegrees(lerpYaw - getYRot()) / lerpSteps);
            lerpSteps--;
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpYaw = yRot;
        lerpSteps = teleport ? 1 : 3;
    }

    /** Puts every collision cell where the geometry says; with carry, whoever stood on a cell moves with it. */
    void placeParts(boolean carry) {
        double[][] cells = BoardingLadderGeometry.cells(height());
        AABB[] before = carry ? boxes.clone() : null;
        AABB all = null;
        for (int i = 0; i < parts.length; i++) {
            double[] b = BoardingLadderGeometry.worldBox(cells[i], getX(), getY(), getZ(), getYRot());
            AABB box = new AABB(b[0], b[1], b[2], b[3], b[4], b[5]);
            boxes[i] = box;
            BoardingLadderPart part = parts[i];
            part.xo = part.getX();
            part.yo = part.getY();
            part.zo = part.getZ();
            part.setPos((b[0] + b[3]) / 2, b[1], (b[2] + b[5]) / 2);
            part.setBoundingBox(box);
            all = all == null ? box : all.minmax(box);
        }
        partBounds = all;
        if (before != null && before[0] != null) carry(before);
    }

    /**
     * Moves whatever stands on a cell by that cell's own move this tick (both sides, as the shulker's lid). A server player
     * standing on it is grounded for the flight check: vanilla only counts blocks under a player (noBlocksAround), so a
     * dedicated server without allow-flight would kick someone waiting 1-3 blocks up on the deck after 4 s.
     */
    private void carry(AABB[] before) {
        AABB area = before[0];
        for (AABB b : before) area = area.minmax(b);
        List<Entity> on = level().getEntities(this, area.inflate(.1, .3, .1));
        for (Entity e : on) {
            if (e instanceof BoardingLadderPart || e.noPhysics || e.isPassenger()) continue;
            AABB eb = e.getBoundingBox();
            int best = -1;
            for (int i = 0; i < before.length; i++) {
                AABB c = before[i];
                if (eb.maxX <= c.minX || eb.minX >= c.maxX || eb.maxZ <= c.minZ || eb.minZ >= c.maxZ) continue;
                if (Math.abs(eb.minY - c.maxY) > STAND) continue;
                if (best < 0 || c.maxY > before[best].maxY) best = i;
            }
            if (best < 0) continue;
            if (e instanceof ServerPlayer sp) ground(sp);
            AABB a = before[best], b = boxes[best];
            Vec3 d = new Vec3((b.minX + b.maxX - a.minX - a.maxX) / 2, b.maxY - a.maxY, (b.minZ + b.maxZ - a.minZ - a.maxZ) / 2);
            if (d.lengthSqr() > 1e-8) e.move(MoverType.SHULKER, d);
        }
    }

    /** ServerGamePacketListenerImpl.aboveGroundTickCount (SRG f_9737_; remapped in dev): the ticks a player floats before the fly kick. */
    private static Field aboveGround;
    private static boolean aboveGroundMissing;

    private static void ground(ServerPlayer p) {
        if (p.connection == null || aboveGroundMissing) return;
        try {
            if (aboveGround == null) aboveGround = ObfuscationReflectionHelper.findField(ServerGamePacketListenerImpl.class, "f_9737_");
            aboveGround.setInt(p.connection, 0);
        } catch (RuntimeException | IllegalAccessException ex) {
            aboveGroundMissing = true;
            LOGGER.warn("[BoardingLadder] cannot reset the fly-kick counter; players on a ladder need allow-flight on dedicated servers", ex);
        }
    }

    // ------------------------------------------------------------------ clicks

    InteractionResult interactPart(BoardingLadderPart part, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        // A held use key repeats every 4 ticks: one action per press (BL-2, user 10-26 "松手右键判定有问题").
        long now = level().getGameTime();
        if (player.getUUID().equals(lastClicker) && now - lastClick < BoardingLadderGeometry.CLICK_GAP) { lastClick = now; return InteractionResult.CONSUME; }
        lastClicker = player.getUUID();
        lastClick = now;
        // Whoever pushes it lets go with any click: from behind, the treads fill the view and used to take the click as a height step.
        if (pusher != null && pusher.equals(player.getUUID())) {
            letGo(player);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .5f, 1.2f);
            return InteractionResult.CONSUME;
        }
        boolean cart = BoardingLadderGeometry.grip(part.index);
        if (cart && player.isShiftKeyDown()) fold(player);
        else if (cart) togglePush(player);
        else if (player.isShiftKeyDown()) {
            setTarget(target() - .25);
            tell(player, "登机梯 ▼ " + fmt(target()) + " 格");
        } else {
            double dock = probeDock();
            if (!Double.isNaN(dock) && Math.abs(dock - target()) > .03) {
                setTarget(dock);
                tell(player, "登机梯对准舱门 · " + fmt(target()) + " 格");
            } else {
                setTarget(BoardingLadderGeometry.nextStep(target()));
                tell(player, "登机梯 ▲ " + fmt(target()) + " 格");
            }
        }
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .5f, cart ? 1.2f : .8f);
        return InteractionResult.CONSUME;
    }

    private void togglePush(Player player) {
        if (pusher != null) { tell(player, "已有人在推这架登机梯"); return; }
        if (occupied(player)) { tell(player, "梯上有人，不能推"); return; }
        pusher = player.getUUID();
        tell(player, "推着登机梯 · 朝看的方向走；再右键底盘松手");
    }

    private void letGo(Player p) {
        pusher = null;
        entityData.set(ROLLING, false);
        if (p != null) tell(p, "登机梯已停稳");
    }

    private void fold(Player player) {
        if (occupied(player)) { tell(player, "梯上有人，不能收起"); return; }
        if (!player.getAbilities().instabuild && !player.addItem(getPickResult())) spawnAtLocation(getPickResult());
        discard();
    }

    /** Somebody other than this player is standing on the treads or deck. */
    private boolean occupied(Player except) {
        for (AABB b : boxes) {
            if (b == null) continue;
            for (Entity e : level().getEntities(this, b.expandTowards(0, STAND, 0).inflate(-.01, 0, -.01)))
                if (e != except && !(e instanceof BoardingLadderPart) && Math.abs(e.getBoundingBox().minY - b.maxY) <= STAND) return true;
        }
        return false;
    }

    /**
     * A door sill or deck just ahead of the platform's front edge, as a platform height; NaN when none. For each candidate
     * height (highest first) a short ray looks down at the deck's front edge for that height for a surface (world blocks or a
     * VS ship, WorldShipRayClip) at about that level, then up for headroom to step in.
     */
    double probeDock() {
        for (double h : BoardingLadderGeometry.probeHeights()) {
            double x = BoardingLadderGeometry.frontX(h) + BoardingLadderGeometry.PROBE_AHEAD, sill = BoardingLadderGeometry.SILL;
            Vec3 a = point(x, h + sill), b = point(x, h - sill);
            WorldShipRayHit down = WorldShipRayClip.clip(level(), a, b, 0L);
            if (down == null || down.miss()) continue;
            double top = down.location().y - getY(), dock = BoardingLadderGeometry.dockHeight(h, top);
            if (Double.isNaN(dock)) continue;
            WorldShipRayHit up = WorldShipRayClip.clip(level(), point(x, top + .05), point(x, top + BoardingLadderGeometry.HEADROOM), 0L);
            if (up == null || up.miss()) return dock;
        }
        return Double.NaN;
    }

    private Vec3 point(double modelX, double up) {
        double[] w = BoardingLadderGeometry.world(modelX, up, 0, getX(), getY(), getZ(), getYRot());
        return new Vec3(w[0], w[1], w[2]);
    }

    boolean hurtPart(DamageSource source) {
        if (level().isClientSide || isRemoved()) return false;
        if (source.getEntity() instanceof Player p && p.getAbilities().instabuild) { discard(); return true; }
        if (source.getEntity() instanceof Player p) tell(p, "潜行右键底盘收起登机梯");
        return false;
    }

    private static void tell(Player p, String s) { p.displayClientMessage(Component.literal(s), true); }

    private static String fmt(double h) { return String.format(java.util.Locale.ROOT, "%.2f", h); }

    // ------------------------------------------------------------------ entity plumbing

    @Override
    public boolean canCollideWith(Entity other) {
        return !(other instanceof BoardingLadderPart part && part.getParent() == this) && super.canCollideWith(other);
    }

    @Override
    public boolean isPickable() { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    public ItemStack getPickResult() { return new ItemStack(BoardingLadderRegistry.ITEM.get()); }

    @Override
    public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(1.5, 0, 1.5).expandTowards(0, 4.5, 0); }

    @Override
    public boolean shouldRenderAtSqrDistance(double d2) { return d2 < 128 * 128; }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        float h = (float) BoardingLadderGeometry.clampHeight(tag.contains("Height") ? tag.getFloat("Height") : 1f);
        entityData.set(HEIGHT, h);
        entityData.set(TARGET, (float) BoardingLadderGeometry.clampHeight(tag.contains("Target") ? tag.getFloat("Target") : h));
        renderHeight = prevHeight = h;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("Height", height());
        tag.putFloat("Target", target());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (HEIGHT.equals(key) && level().isClientSide && tickCount == 0) renderHeight = prevHeight = height();
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() { return new ClientboundAddEntityPacket(this); }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        placeParts(false);   // the cells stand from the first frame, before the first tick
    }
}
