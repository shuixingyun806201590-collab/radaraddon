package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.eventplatform.EventPlatform;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The client can suggest a horizontal point. The server owns elevation and checks the entire rotated footprint. */
final class EventFleetPlacement {
    Vec3 center;
    double yaw;
    AABB bounds;
    private long support;
    private AABB occupied;

    static double extent(double a,double b,double yaw) {
        return Math.abs(Math.cos(yaw))*a + Math.abs(Math.sin(yaw))*b;
    }

    String check(ServerPlayer p, CompoundTag entry, CompoundTag request) {
        var level = p.serverLevel();
        var base = EventPlatform.base(p.server, EventPlatform.team(p));
        var eye = VsPhysics.viewerPosition(p);
        double x = request.getDouble("x"), z = request.getDouble("z"), angle = request.getDouble("yaw");
        double hy = entry.getDouble("hy");
        if (!Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(angle) || angle % 15 != 0
                || !request.contains("x") || !request.contains("z") || Math.hypot(x-eye.x,z-eye.z) > 128)
            return "放置位置或转角无效";
        yaw = Math.toRadians(angle % 360);
        double hx = extent(entry.getDouble("hx"),entry.getDouble("hz"),yaw);
        double hz = extent(entry.getDouble("hz"),entry.getDouble("hx"),yaw);
        if (!(hx > 0 && hy > 0 && hz > 0) || hy * 2 > level.getHeight()) return "蓝图尺寸无效";
        Vec3 from = new Vec3(x,eye.y+5,z);
        Vec3 to = new Vec3(x,eye.y-72,z);
        if (base==null || !base.contains(level,from.add(-hx,0,-hz)) || !base.contains(level,from.add(hx,0,hz))
                || !base.contains(level,from.add(-hx,0,hz)) || !base.contains(level,from.add(hx,0,-hz)))
            return "超出本方召唤区";
        if (!level.getWorldBorder().isWithinBounds(BlockPos.containing(from.add(-hx,0,-hz)))
                || !level.getWorldBorder().isWithinBounds(BlockPos.containing(from.add(hx,0,hz)))) return "超出世界边界";
        if (level.getChunkSource().getChunkNow(Mth.floor(x)>>4,Mth.floor(z)>>4)==null) return "跑道区块未加载";
        var floor = WorldShipRayClip.clip(level,from,to,0);
        if (floor.miss()) return "下方无可用跑道或甲板";
        if (floor.shipId() > 0 && EventFleet.owner(p.server,floor.shipId()) != null) return "与活动载具重叠";
        if (floor.location().y > eye.y + .5) return "上方有障碍物";
        support = floor.shipId();
        center = floor.location().add(0, hy + .08, 0);
        bounds = new AABB(center.x-hx, center.y-hy, center.z-hz, center.x+hx, center.y+hy, center.z+hz);
        return clearance(level,java.util.Set.of());
    }

    void include(AABB actual) {
        if (!Double.isFinite(actual.minX+actual.minY+actual.minZ+actual.maxX+actual.maxY+actual.maxZ)
                || !bounds.inflate(.5).contains(actual.getCenter())) throw EventLoadout.bad("部署位置不匹配");
        occupied=occupied==null ? actual : occupied.minmax(actual);
    }

    String recheck(ServerPlayer p, java.util.Set<Long> placed) {
        var level=p.serverLevel();
        var base=EventPlatform.base(p.server,EventPlatform.team(p));
        var eye=VsPhysics.viewerPosition(p);
        if (base==null || occupied==null || Math.hypot(center.x-eye.x,center.z-eye.z)>128) return "部署位置已超出范围";
        double floorY=bounds.minY-.08;
        bounds=bounds.minmax(occupied);
        for (double x : new double[]{bounds.minX,bounds.maxX}) for (double z : new double[]{bounds.minZ,bounds.maxZ}) {
            var corner=new Vec3(x,center.y,z);
            if (!base.contains(level,corner) || !level.getWorldBorder().isWithinBounds(BlockPos.containing(corner)))
                return "部署区域已变化";
        }
        var from=new Vec3(center.x,floorY+.07,center.z);
        var floor=WorldShipRayClip.clip(level,from,from.add(0,-.15,0),0);
        if (floor.miss() || floor.shipId()!=support || Math.abs(floor.location().y-floorY)>.025)
            return "跑道或甲板已变动";
        return clearance(level,placed);
    }

    private String clearance(ServerLevel level,java.util.Set<Long> placed) {
        if (bounds.minY < level.getMinBuildHeight() || bounds.maxY > level.getMaxBuildHeight()) return "超出建筑高度";
        if (VsPhysics.inShipyard(level,center)) return "无效部署区域";
        for (ServerPlayer other : level.players()) {
            if (!other.isSpectator() && bounds.intersects(other.getBoundingBox())) return "部署区域内有玩家";
        }
        if (EventFleet.reserved(level,bounds)) return "有载具正在此处部署";
        String blocked = terrain(level,bounds);
        if (blocked != null) return blocked;
        long[] nearby = new long[64+placed.size()];
        int count = VsPhysics.loadedShipsIn(level,bounds,nearby,0);
        if (count > nearby.length) return "部署区域过于拥挤";
        for (int i=0; i<count; ++i) {
            if (placed.contains(nearby[i])) continue;
            if (nearby[i] != support) return "与其他载具重叠";
            AABB hull = VsPhysics.worldBounds(VsPhysics.loadedShipById(level,nearby[i]));
            if (hull == null) return "甲板状态已变动";
            if (!hull.intersects(bounds)) continue;
            // A deck can have a tower above the landing surface. Test the overlapping deck columns.
            AABB overlap = hull.intersect(bounds);
            for (double px = overlap.minX; px < overlap.maxX; px += .75) {
                for (double pz = overlap.minZ; pz < overlap.maxZ; pz += .75) {
                    var a = new Vec3(px,overlap.minY,pz);
                    var hit=WorldShipRayClip.clipShip(level,support,a,new Vec3(px,overlap.maxY,pz));
                    if (hit!=null && !hit.miss())
                        return "甲板上方有障碍物";
                }
            }
        }
        return null;
    }

    private static String terrain(ServerLevel level,AABB box) {
        int x0=Mth.floor(box.minX), x1=Mth.ceil(box.maxX)-1;
        int y0=Mth.floor(box.minY), y1=Mth.ceil(box.maxY)-1;
        int z0=Mth.floor(box.minZ), z1=Mth.ceil(box.maxZ)-1;
        var pos = new BlockPos.MutableBlockPos();
        for (int cx=x0>>4;cx<=x1>>4;cx++) for (int cz=z0>>4;cz<=z1>>4;cz++) {
            var chunk = level.getChunkSource().getChunkNow(cx,cz);
            if (chunk==null) return "放置区域尚未加载";
            for (int sy=y0>>4; sy<=y1>>4; sy++) {
                var section=chunk.getSection(level.getSectionIndexFromSectionY(sy));
                if (section.hasOnlyAir()) continue;
                for (int y=Math.max(sy<<4,y0);y<=Math.min((sy<<4)+15,y1);y++)
                    for (int x=Math.max(cx<<4,x0);x<=Math.min((cx<<4)+15,x1);x++)
                        for (int z=Math.max(cz<<4,z0);z<=Math.min((cz<<4)+15,z1);z++) {
                            var state=section.getBlockState(x&15,y&15,z&15);
                            if (state.isAir() || state.canBeReplaced()) continue;
                            for (var part:state.getCollisionShape(level,pos.set(x,y,z)).toAabbs())
                                if (part.move(x,y,z).intersects(box)) return "被跑道障碍物阻挡";
                        }
            }
        }
        return null;
    }
}
