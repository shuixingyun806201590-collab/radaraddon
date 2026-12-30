package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.CampaignBodies;
import com.yourname.radaraddon.cannon.AircraftCannonBlock;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Server-only schematic admission. Client data contains geometry and statistics, never block NBT. */
final class EventBlueprint {
    static final int POINTS = 8192;
    private final int[] points = new int[POINTS * 3];
    private int blocks, engines, weapons, count, stride = 1;
    private double mass, hx, hy, hz;
    private final Map<Integer,Integer> remap = new HashMap<>();
    private final Map<Integer,BlockState> states = new HashMap<>();

    static boolean owns(ServerPlayer p, ServerLevel level, long shipId, boolean connected) {
        if (shipId <= 0 || EventVehIndex.isEventShip(shipId) || EventFleet.owner(p.server, shipId) != null
                || CampaignBodies.member(level, shipId)) return false;
        if (EventVehOps.isOp(p)) return true;
        var yard = ShipYardSavedData.get(level);
        boolean proof = connected || p.server.isSingleplayerOwner(p.getGameProfile());
        for (UUID claim : new UUID[]{yard.worldClaims.get(shipId), yard.insuredLive.get(shipId), ShipCores.ownerOf(level, shipId)}) {
            if (claim == null) continue;
            if (!p.getUUID().equals(claim)) return false;
            proof = true;
        }
        return proof;
    }

    static byte[] sanitize(byte[] bytes, CompoundTag entry, ServerPlayer submitter, long main) throws ReflectiveOperationException {
        if (bytes == null || bytes.length == 0 || bytes.length > EventVehRules.MAX_FILE_BYTES)
            throw new IllegalArgumentException("蓝图大小无效");
        var backend = (EventVehVModBackend)EventVehOps.BACKEND;
        String problem = backend.unavailableReason();
        if (problem != null) throw new IllegalArgumentException(problem);
        Object schem = backend.load(bytes);
        if (schem == null) throw new IllegalArgumentException("蓝图不可读");
        EventBlueprint b = new EventBlueprint();
        b.inspect(schem, submitter, main);
        var result = backend.describe(schem, true);
        if (result.error != null) throw new IllegalArgumentException(result.error);
        if (b.blocks < 1 || result.ships < 1) throw new IllegalArgumentException("空蓝图");
        entry.putInt("blocks", b.blocks);
        entry.putInt("engines", b.engines);
        entry.putInt("weapons", b.weapons);
        if (submitter != null) entry.putDouble("mass", b.mass);
        entry.putDouble("hx", b.hx);
        entry.putDouble("hy", b.hy);
        entry.putDouble("hz", b.hz);
        entry.putIntArray("points", b.points());
        entry.putBoolean("clean",true);
        return result.data;
    }

    private static Object get(Object owner, String name) throws ReflectiveOperationException {
        return owner.getClass().getMethod(name).invoke(owner);
    }

    @SuppressWarnings("unchecked")
    private void inspect(Object schem, ServerPlayer submitter, long main) throws ReflectiveOperationException {
        // Dropped stacks, item frames and other saved entities cannot be smuggled in via the entity list.
        ((Map<?,?>)get(schem,"getEntityData")).clear();
        List<CompoundTag> tags = (List<CompoundTag>)get(schem,"getFlatTagData");
        tags.replaceAll(EventLoadout::clean);
        Object palette = get(schem,"getBlockPalette");
        Map<?,?> all = (Map<?,?>)get(schem,"getBlockData");
        boolean found = false;
        for (Object part : (List<?>)get(get(schem,"getInfo"),"getShipsInfo")) {
            long id = (Long)get(part,"getId");
            if (submitter != null) {
                var level = submitter.serverLevel();
                Object ship = VsPhysics.loadedShipById(level,id);
                if (ship == null || !owns(submitter,level,id,id != main))
                    throw new IllegalArgumentException("投稿只能包含本人持有的载具及其附属结构");
                found |= id == main;
                double weight = VsPhysics.mass(ship);
                if (Double.isFinite(weight) && weight > 0) mass += weight;
            }
            Object grid = all.get(id);
            if (grid == null) throw new IllegalArgumentException("蓝图子船数据不完整");
            scan(part,grid,palette,tags);
        }
        if (submitter != null && !found) throw new IllegalArgumentException("投稿目标已变化");
        if (!Double.isFinite(hx + hy + hz)) throw new IllegalArgumentException("蓝图尺寸无效");
    }

    private void scan(Object part, Object grid, Object palette, List<CompoundTag> tags) throws ReflectiveOperationException {
        var offset = (Vector3dc)get(part,"getRelPositionToCenter");
        var rotation = (Quaterniondc)get(part,"getRotation");
        var middle = (Vector3dc)get(part,"getPreviousCenterPosition");
        var scale = (Double)get(part,"getShipScale");
        if (!Double.isFinite(scale) || scale <= 0) throw new IllegalArgumentException("蓝图比例无效");
        Vector3d v = new Vector3d();
        double dx = middle.x() - Math.floor(middle.x()), dy = middle.y() - Math.floor(middle.y());
        double dz = middle.z() - Math.floor(middle.z());
        var matrix = new org.joml.Matrix3d().set(rotation);
        double rx = scale * (Math.abs(matrix.m00()) + Math.abs(matrix.m10()) + Math.abs(matrix.m20())) * .5;
        double ry = scale * (Math.abs(matrix.m01()) + Math.abs(matrix.m11()) + Math.abs(matrix.m21())) * .5;
        double rz = scale * (Math.abs(matrix.m02()) + Math.abs(matrix.m12()) + Math.abs(matrix.m22())) * .5;
        var from = palette.getClass().getMethod("fromId",int.class);
        var to = palette.getClass().getMethod("toId",BlockState.class);
        var lookup = MethodHandles.publicLookup();
        var item = Class.forName(grid.getClass().getPackageName()+".BlockItem");
        var read = lookup.findVirtual(item,"getPaletteId", MethodType.methodType(int.class));
        var write = lookup.findVirtual(item,"setPaletteId", MethodType.methodType(void.class,int.class));
        var tag = lookup.findVirtual(item,"getExtraDataId", MethodType.methodType(int.class));
        var assign = lookup.findVirtual(item,"setExtraDataId", MethodType.methodType(void.class,int.class));
        try {
            for (var ch : ((Map<?,?>)get(grid,"getBlocks")).entrySet()) {
                BlockPos chunk = (BlockPos)ch.getKey();
                for (var cell : ((Map<?,?>)ch.getValue()).entrySet()) {
                    BlockPos pos = (BlockPos)cell.getKey();
                    Object data = cell.getValue();
                    int key = (int)read.invoke(data);
                    BlockState state = states.get(key);
                    if (state == null) {
                        BlockState original = (BlockState)from.invoke(palette,key);
                        state = EventLoadout.empty(original);
                        states.put(key,state);
                        if (state != original) remap.put(key,(Integer)to.invoke(palette,state));
                    }
                    if (remap.containsKey(key)) {
                        write.invoke(data,remap.get(key).intValue());
                        assign.invoke(data,-1);
                    }
                    if (state.isAir()) continue;
                    if (state.getBlock() instanceof AircraftCannonBlock) {
                        int i = (int)tag.invoke(data);
                        if (i < 0) {
                            i = tags.size();
                            tags.add(new CompoundTag());
                            assign.invoke(data,i);
                        }
                        tags.get(i).putInt("ammo",0);
                        weapons++;
                    } else if (LaserPodRackScan.kindOf(state) >= 0) weapons++;
                    var id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
                    if (id != null) {
                        String path = id.getPath();
                        if (path.contains("engine") || path.contains("propeller") || path.contains("thruster")
                                || path.contains("rotor") || path.contains("turbine")) engines++;
                    }
                    v.set((chunk.getX()<<4)+pos.getX()-dx, pos.getY()-dy, (chunk.getZ()<<4)+pos.getZ()-dz);
                    rotation.transform(v.mul(scale)).add(offset);
                    hx = Math.max(hx,Math.abs(v.x)+rx);
                    hy = Math.max(hy,Math.abs(v.y)+ry);
                    hz = Math.max(hz,Math.abs(v.z)+rz);
                    sample(v.x,v.y,v.z);
                }
            }
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new ReflectiveOperationException(failure);
        }
    }

    // Even sampling over every component, including sub-ships, in at most 96 KiB.
    int[] points() { return Arrays.copyOf(points,count*3); }

    void sample(double x,double y,double z) {
        if (blocks++ % stride != 0) return;
        if (count == POINTS) {
            for (int i = 0; i < POINTS/2; ++i) System.arraycopy(points,6*i,points,3*i,3);
            count /= 2;
            stride *= 2;
        }
        points[count*3] = (int)Math.round(x*16);
        points[count*3+1] = (int)Math.round(y*16);
        points[count*3+2] = (int)Math.round(z*16);
        count++;
    }
}
