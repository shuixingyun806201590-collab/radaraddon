package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.network.CannonScopeSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlock;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannon_control.fixed_cannon_mount.FixedCannonMountBlockEntity;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 炮镜贴装：存炮架坐标 + 左右侧（玩家从哪边安装就挂哪边）。
 */
public final class CannonScopeAttachments {

    /** side: -1=炮左侧（相对开火方向），+1=右侧 */
    public record Attachment(ItemStack stack, byte side) {
        public boolean isEmpty() {
            return stack == null || stack.isEmpty();
        }

        public boolean left() {
            return side < 0;
        }
    }

    /** 炮镜模型相对炮身中心的侧向/上偏移（渲染与镜头共用） */
    public static final double MODEL_SIDE_OFFSET = 0.72;
    public static final double MODEL_UP_OFFSET = 0.12;
    /** 与 {@code CannonScopeWorldRenderer} 一致的模型缩放 */
    public static final float MODEL_SCALE = 0.92f;
    /**
     * 眼点相对模型中心沿开火方向前移。
     * 物镜约在模型 −Z 0.425（块坐标），再乘 {@link #MODEL_SCALE}。
     */
    public static final double EYE_FORWARD = 0.425 * MODEL_SCALE;

    /**
     * POCE 局部挂点（与 {@code CannonScopeWorldRenderer} 一致）：组装格中心 + 侧挂。
     */
    public static Vec3 localAttachOnPoce(Direction fire, double side) {
        Direction f = fire != null ? fire : Direction.SOUTH;
        Vec3 localRight = sideRight(f);
        Vec3 localUp = new Vec3(0, 1, 0);
        Vec3 fwd = new Vec3(f.getStepX(), f.getStepY(), f.getStepZ());
        if (Math.abs(fwd.dot(localUp)) > 0.95) {
            localRight = new Vec3(0, 0, 1);
            localUp = localRight.cross(fwd).normalize();
            localRight = fwd.cross(localUp).normalize();
        }
        return new Vec3(0.5, 0.5, 0.5)
                .add(localRight.scale(side * MODEL_SIDE_OFFSET))
                .add(localUp.scale(MODEL_UP_OFFSET));
    }

    public static Vec3 sideRight(Direction fire) {
        if (fire.getAxis().isHorizontal()) {
            return horizontalRight(fire);
        }
        Vec3 fwd = new Vec3(fire.getStepX(), fire.getStepY(), fire.getStepZ());
        Vec3 right = fwd.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-8) right = new Vec3(1, 0, 0);
        return right.normalize();
    }

    /** 已组装：炮镜模型中心世界坐标（不含眼点前移）。 */
    public static Vec3 scopeWorldOnPoce(PitchOrientedContraptionEntity poce, double side, float pt) {
        return scopeWorldOnPoce(poce, side, pt, null);
    }

    /**
     * 已组装：炮镜世界坐标。
     * {@code lookWorld != null} 时再沿视线前移到物镜外作眼点（必须是世界方向）。
     */
    public static Vec3 scopeWorldOnPoce(PitchOrientedContraptionEntity poce, double side, float pt, @Nullable Vec3 lookWorld) {
        Direction fire = poce.getInitialOrientation();
        Vec3 local = localAttachOnPoce(fire, side);
        Vec3 world = poce.toGlobalVector(local, pt);
        world = ensureWorldCoords(poce.level(), mountHintFromPoce(poce), world);
        if (lookWorld != null && lookWorld.lengthSqr() > 1e-8) {
            world = world.add(lookWorld.normalize().scale(EYE_FORWARD));
        }
        return world;
    }

    /** 眼点 = 模型中心 + 世界开火方向 × {@link #EYE_FORWARD}。 */
    public static Vec3 eyeWorldOnPoce(PitchOrientedContraptionEntity poce, double side, float pt, Vec3 lookWorld) {
        Vec3 attach = scopeWorldOnPoce(poce, side, pt, null);
        if (lookWorld == null || lookWorld.lengthSqr() < 1e-8) return attach;
        return attach.add(lookWorld.normalize().scale(EYE_FORWARD));
    }

    /** 未组装：炮座上方第二格侧挂点（世界/船系）。 */
    public static Vec3 scopeWorldLoose(Level level, BlockPos mountPos, double side) {
        Direction aim = aimFacing(level, mountPos);
        BlockPos body = cannonBodyPos(level, mountPos);
        Vec3 right = horizontalRight(aim);
        double lx = body.getX() + 0.5 + right.x * side * MODEL_SIDE_OFFSET;
        double ly = body.getY() + 0.5 + MODEL_UP_OFFSET;
        double lz = body.getZ() + 0.5 + right.z * side * MODEL_SIDE_OFFSET;
        return blockPosToWorld(level, lx, ly, lz, mountPos);
    }

    /** |x|/|z| 过大视为 VS 船坞坐标。 */
    public static boolean looksShipyard(double x, double z) {
        return Math.abs(x) > 10000.0 || Math.abs(z) > 10000.0;
    }

    public static boolean looksShipyard(Vec3 v) {
        return v != null && looksShipyard(v.x, v.z);
    }

    /**
     * 若 {@code maybeWorld} 仍是船坞坐标，经管理该方块的船变换到世界；否则原样返回。
     */
    public static Vec3 ensureWorldCoords(@Nullable Level level, @Nullable BlockPos shipyardHint, Vec3 maybeWorld) {
        if (maybeWorld == null) return Vec3.ZERO;
        if (!looksShipyard(maybeWorld)) return maybeWorld;
        if (level == null) return maybeWorld;
        BlockPos hint = shipyardHint;
        if (hint == null) {
            hint = BlockPos.containing(maybeWorld.x, maybeWorld.y, maybeWorld.z);
        }
        return blockPosToWorld(level, maybeWorld.x, maybeWorld.y, maybeWorld.z, hint);
    }

    public static Vec3 blockPosToWorld(Level level, double sx, double sy, double sz, @Nullable BlockPos hint) {
        Object ship = null;
        if (hint != null) {
            ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(level, hint);
            if (ship == null) ship = com.yourname.radaraddon.vs2.VSCompat.getShipAt(level, hint);
        }
        if (ship == null && looksShipyard(sx, sz)) {
            // 无 hint 时仍尝试用坐标找船
            BlockPos p = BlockPos.containing(sx, sy, sz);
            ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipManagingPos(level, p);
            if (ship == null) ship = com.yourname.radaraddon.vs2.VSCompat.getShipAt(level, p);
        }
        if (ship != null) {
            Vec3 w = com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyardPosToWorld(ship, sx, sy, sz);
            if (w != null) return w;
        }
        return new Vec3(sx, sy, sz);
    }

    @Nullable
    private static BlockPos mountHintFromPoce(PitchOrientedContraptionEntity poce) {
        try {
            return com.yourname.radaraddon.cannon.CannonScopeInteract.mountFromPoce(poce);
        } catch (Throwable t) {
            return null;
        }
    }

    private static final Map<String, ConcurrentHashMap<Long, Attachment>> CLIENT = new ConcurrentHashMap<>();

    private CannonScopeAttachments() {}

    public static boolean has(Level level, BlockPos mountPos) {
        Attachment a = peek(level, mountPos);
        return a != null && !a.isEmpty();
    }

    @Nullable
    public static Attachment peek(Level level, BlockPos mountPos) {
        if (level.isClientSide) {
            Map<Long, Attachment> m = CLIENT.get(dimKey(level));
            if (m == null) return null;
            Attachment a = m.get(mountPos.asLong());
            return a == null || a.isEmpty() ? null : a;
        }
        return get((ServerLevel) level).peek(mountPos);
    }

    public static boolean install(ServerLevel level, BlockPos mountPos, ItemStack stack, byte side) {
        if (stack.isEmpty()) return false;
        Data data = get(level);
        if (data.has(mountPos)) return false;
        ItemStack copy = stack.copy();
        copy.setCount(1);
        Attachment att = new Attachment(copy, side < 0 ? (byte) -1 : (byte) 1);
        data.put(mountPos, att);
        data.setDirty();
        syncPos(level, mountPos, att);
        return true;
    }

    @Nullable
    public static ItemStack remove(ServerLevel level, BlockPos mountPos) {
        Data data = get(level);
        Attachment removed = data.remove(mountPos);
        if (removed == null || removed.isEmpty()) return null;
        data.setDirty();
        syncPos(level, mountPos, new Attachment(ItemStack.EMPTY, (byte) 1));
        return removed.stack();
    }

    /** 扳手切换左右挂边；成功返回新 side，失败返回 0。 */
    public static byte flipSide(ServerLevel level, BlockPos mountPos) {
        Data data = get(level);
        Attachment att = data.peek(mountPos);
        if (att == null || att.isEmpty()) return 0;
        byte next = (byte) (att.side() < 0 ? 1 : -1);
        Attachment flipped = new Attachment(att.stack().copy(), next);
        data.put(mountPos, flipped);
        data.setDirty();
        syncPos(level, mountPos, flipped);
        return next;
    }

    /** 写入贴装炮镜的射程零位并持久化/同步。 */
    public static boolean updateRangeZero(ServerLevel level, BlockPos mountPos, int rangeZero) {
        Data data = get(level);
        Attachment att = data.peek(mountPos);
        if (att == null || att.isEmpty()) return false;
        ItemStack stack = att.stack().copy();
        CannonScopeSettings.writeRangeZero(stack, rangeZero);
        Attachment next = new Attachment(stack, att.side());
        data.put(mountPos, next);
        data.setDirty();
        syncPos(level, mountPos, next);
        return true;
    }

    public static Map<Long, Attachment> allClient(Level level) {
        Map<Long, Attachment> m = CLIENT.get(dimKey(level));
        return m == null ? Map.of() : Collections.unmodifiableMap(m);
    }

    /** 客户端/服务端统一遍历：BlockPos → Attachment。 */
    public static java.util.List<Map.Entry<BlockPos, Attachment>> allEntries(Level level) {
        java.util.ArrayList<Map.Entry<BlockPos, Attachment>> out = new java.util.ArrayList<>();
        Map<Long, Attachment> raw;
        if (level.isClientSide) {
            raw = CLIENT.get(dimKey(level));
            if (raw == null) return out;
        } else if (level instanceof ServerLevel sl) {
            raw = get(sl).map;
        } else {
            return out;
        }
        for (var e : raw.entrySet()) {
            Attachment a = e.getValue();
            if (a == null || a.isEmpty()) continue;
            out.add(Map.entry(BlockPos.of(e.getKey()), a));
        }
        return out;
    }

    public static void clientApply(String dimKey, long posKey, ItemStack stack, byte side) {
        ConcurrentHashMap<Long, Attachment> map = CLIENT.computeIfAbsent(dimKey, k -> new ConcurrentHashMap<>());
        if (stack == null || stack.isEmpty()) map.remove(posKey);
        else map.put(posKey, new Attachment(stack.copy(), side < 0 ? (byte) -1 : (byte) 1));
    }

    public static void clientClearDim(String dimKey) {
        CLIENT.remove(dimKey);
    }

    public static void syncAllTo(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) return;
        Data data = get(level);
        String dim = dimKey(level);
        for (var e : data.map.entrySet()) {
            Attachment a = e.getValue();
            RadarAddonNetwork.INSTANCE.send(
                    PacketDistributor.PLAYER.with(() -> player),
                    new CannonScopeSyncPacket(dim, e.getKey(), a.stack().copy(), a.side()));
        }
    }

    /**
     * 根据玩家相对<strong>火炮开火方向</strong>的左右判断挂边。
     * 优先用已组装炮的 {@code initialOrientation}（CBC 可正反装），否则退回炮座水平朝向。
     * 这样 side 与渲染局部系一致，避免正反装时左右/俯仰对调。
     */
    public static byte sideFromPlayer(Level level, BlockPos mountPos, Player player) {
        Direction facing = aimFacing(level, mountPos);
        Vec3 mountWorld = blockCenterWorld(level, mountPos);
        Vec3 playerWorld = player.position().add(0, player.getEyeHeight() * 0.5, 0);
        Vec3 right = horizontalRight(facing);
        Vec3 toPlayer = playerWorld.subtract(mountWorld);
        double dot = toPlayer.x * right.x + toPlayer.z * right.z;
        return dot >= 0 ? (byte) 1 : (byte) -1;
    }

    /**
     * 炮镜左右/朝向的参考方向：已组装用炮管开火方向，未组装用炮座水平朝向。
     */
    public static Direction aimFacing(Level level, BlockPos mountPos) {
        BlockEntity be = level.getBlockEntity(mountPos);
        PitchOrientedContraptionEntity poce = CannonScopeAim.contraptionOf(be);
        if (poce != null && poce.isAlive()) {
            Direction fire = poce.getInitialOrientation();
            if (fire != null && fire.getAxis().isHorizontal()) return fire;
        }
        if (be instanceof CannonMountBlockEntity mount) {
            try {
                Direction d = mount.getContraptionDirection();
                if (d != null && d.getAxis().isHorizontal()) return d;
            } catch (Throwable ignored) {
            }
        }
        if (be instanceof FixedCannonMountBlockEntity fixed) {
            try {
                Direction d = fixed.getContraptionDirection();
                if (d != null && d.getAxis().isHorizontal()) return d;
            } catch (Throwable ignored) {
            }
        }
        return mountFacing(level, mountPos);
    }

    public static Direction mountFacing(Level level, BlockPos mountPos) {
        BlockState state = level.getBlockState(mountPos);
        if (state.hasProperty(CannonMountBlock.HORIZONTAL_FACING)) {
            return state.getValue(CannonMountBlock.HORIZONTAL_FACING);
        }
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        }
        if (state.hasProperty(BlockStateProperties.FACING)) {
            Direction d = state.getValue(BlockStateProperties.FACING);
            if (d.getAxis().isHorizontal()) return d;
        }
        BlockEntity be = level.getBlockEntity(mountPos);
        if (be instanceof CannonMountBlockEntity mount) {
            try {
                return mount.getContraptionDirection();
            } catch (Throwable ignored) {
            }
        }
        if (be instanceof FixedCannonMountBlockEntity fixed) {
            try {
                return fixed.getContraptionDirection();
            } catch (Throwable ignored) {
            }
        }
        return Direction.NORTH;
    }

    /**
     * CBC 组装点：底座 {@code FACING} 反方向第 2 格（直立炮座 = 上方第二格）。
     * 与 {@code CannonMountBlockEntity} 里 {@code relative(facing, -2)} 一致。
     */
    public static BlockPos cannonBodyPos(Level level, BlockPos mountPos) {
        BlockState state = level.getBlockState(mountPos);
        if (state.hasProperty(BlockStateProperties.FACING)) {
            Direction v = state.getValue(BlockStateProperties.FACING);
            return mountPos.relative(v, -2);
        }
        return mountPos.above(2);
    }

    /** 炮座水平朝向的右侧（与 {@link #sideFromPlayer} 同一套）。 */
    public static Vec3 horizontalRight(Direction facing) {
        Vec3 forward = new Vec3(facing.getStepX(), 0, facing.getStepZ());
        if (forward.lengthSqr() < 1e-6) forward = new Vec3(0, 0, 1);
        else forward = forward.normalize();
        return new Vec3(-forward.z, 0, forward.x);
    }

    public static Vec3 blockCenterWorld(Level level, BlockPos pos) {
        return blockPosToWorld(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, pos);
    }

    private static void syncPos(ServerLevel level, BlockPos pos, Attachment att) {
        String dim = dimKey(level);
        ItemStack stack = att.isEmpty() ? ItemStack.EMPTY : att.stack().copy();
        CannonScopeSyncPacket pkt = new CannonScopeSyncPacket(dim, pos.asLong(), stack, att.side());
        RadarAddonNetwork.INSTANCE.send(
                PacketDistributor.TRACKING_CHUNK.with(() -> level.getChunkAt(pos)), pkt);
        Vec3 world;
        try {
            world = com.yourname.radaraddon.vs2.VsShipCache.getBlockWorldPos(level, pos);
        } catch (Throwable t) {
            world = new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        }
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(world) < 96 * 96) {
                RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> p), pkt);
            }
        }
    }

    public static String dimKey(Level level) {
        return level.dimension().location().toString();
    }

    public static Data get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Data::load, Data::new, Data.NAME);
    }

    public static final class Data extends SavedData {
        public static final String NAME = "radaraddon_cannon_scopes";
        private final ConcurrentHashMap<Long, Attachment> map = new ConcurrentHashMap<>();

        public Data() {}

        public static Data load(CompoundTag tag) {
            Data d = new Data();
            ListTag list = tag.getList("Scopes", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag e = list.getCompound(i);
                long key = e.getLong("Pos");
                ItemStack stack = ItemStack.of(e.getCompound("Item"));
                byte side = e.contains("Side") ? e.getByte("Side") : (byte) 1;
                if (!stack.isEmpty()) d.map.put(key, new Attachment(stack, side < 0 ? (byte) -1 : (byte) 1));
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag list = new ListTag();
            for (var e : map.entrySet()) {
                CompoundTag c = new CompoundTag();
                c.putLong("Pos", e.getKey());
                c.put("Item", e.getValue().stack().save(new CompoundTag()));
                c.putByte("Side", e.getValue().side());
                list.add(c);
            }
            tag.put("Scopes", list);
            return tag;
        }

        boolean has(BlockPos pos) {
            Attachment a = map.get(pos.asLong());
            return a != null && !a.isEmpty();
        }

        @Nullable
        Attachment peek(BlockPos pos) {
            Attachment a = map.get(pos.asLong());
            return a == null || a.isEmpty() ? null : a;
        }

        void put(BlockPos pos, Attachment att) {
            map.put(pos.asLong(), att);
        }

        @Nullable
        Attachment remove(BlockPos pos) {
            return map.remove(pos.asLong());
        }
    }
}
