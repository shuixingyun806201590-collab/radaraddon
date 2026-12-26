package com.yourname.radaraddon.limb;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server collision field. Take transforms once per tick and do all substeps in primitive buffers. */
final class LimbCapsuleWorld implements LimbCapsuleField {
    private static final ThreadLocal<LimbCapsuleTiles> CACHE = ThreadLocal.withInitial(LimbCapsuleTiles::new);
    private final LimbCapsuleBox box = new LimbCapsuleBox();
    private final double[] result = new double[5];
    private final double[] own = {0,0,0, 1,0,0, 0,1,0, 0,0,1, 1};
    private final double[] terrain = new double[13];
    private double[][] foreign = new double[0][];
    private AABB[] bounds = new AABB[0];
    private int count;
    private double rootX, rootY, rootZ;
    private double[] world;
    private ServerLevel level;
    private LimbCapsuleTiles tiles;
    private long base;
    private S50TailSocket socket;
    private LimbCapsulePose seated;

    void begin(ServerLevel level, Object ship, BlockPos pos, double reach, LimbCapsulePose pose,boolean inSocket) {
        seated=inSocket ? pose : null;
        if (inSocket && socket==null) socket=new S50TailSocket();
        double[] root=pose.point[0];
        this.level = level;
        base = pos.asLong();
        tiles = CACHE.get();
        tiles.begin(level);
        rootX = root[0]; rootY = root[1]; rootZ = root[2];
        own[0] = pos.getX(); own[1] = pos.getY(); own[2] = pos.getZ();
        double[] frame = ship == null ? null : LimbTentacleClearance.frame(ship, pos);
        world = own;
        count = 0;
        if (ship != null && frame == null) return; // no valid way to interpret shipyard points as world coordinates
        if (frame != null) {
            System.arraycopy(frame,0,terrain,0,12);
            terrain[12] = scale(terrain);
            world = terrain;
        }
        Vec3 origin = new Vec3(world[0], world[1], world[2]);
        var nearby = LimbSpace.near(level, origin, (reach+10)*world[12], ship);
        if (nearby.size() > foreign.length) {
            foreign = Arrays.copyOf(foreign,nearby.size());
            bounds = Arrays.copyOf(bounds,nearby.size());
        }
        for (var space : nearby) {
            // Compose arm->world->shipyard once. The transpose maps contact normals back.
            Vec3 o = space.local(world[0],world[1],world[2]);
            if (foreign[count] == null) foreign[count] = new double[13];
            double[] m = foreign[count];
            m[0] = o.x; m[1] = o.y; m[2] = o.z;
            for (int i=3; i<6; i++) {
                Vec3 p = space.local(world[0]+world[i], world[1]+world[i+3], world[2]+world[i+6]);
                m[i] = p.x-o.x; m[i+3] = p.y-o.y; m[i+6] = p.z-o.z;
            }
            m[12] = scale(m);
            if (m[12] > 1.e-9 && Double.isFinite(m[12])) bounds[count++] = space.bounds;
        }
    }

    // Keep up to 64 transforms between ticks. Denser scenes still test every nearby ship.
    void end() {
        if (foreign.length>64) {
            foreign=Arrays.copyOf(foreign,64);
            bounds=new AABB[64];
        } else Arrays.fill(bounds,0,count,null);
        level=null;
        count=0;
    }

    private static double scale(double[] m) {
        double length2 = 0;
        for (int i=3; i<6; i++) length2 = Math.max(length2, m[i]*m[i]+m[i+3]*m[i+3]+m[i+6]*m[i+6]);
        return Math.sqrt(length2);
    }

    @Override
    public void nearest(double[] a, double[] b, double radius, double margin, double[] hit) {
        hit[0] = margin;
        hit[1] = hit[2] = hit[3] = hit[4] = 0;
        boolean fixed = Math.abs(a[0]-rootX)+Math.abs(a[1]-rootY)+Math.abs(a[2]-rootZ) < 1.e-8;
        query(own,a,b,radius,margin,fixed,hit);
        if (world != own) query(world,a,b,radius,margin,fixed,hit);
        if (count==0) return;
        double ax = project(world,0,a), ay = project(world,1,a), az = project(world,2,a);
        double bx = project(world,0,b), by = project(world,1,b), bz = project(world,2,b);
        double pad = (radius+margin)*world[12];
        for (int i=0; i<count; i++) {
            if (bounds[i].intersects(Math.min(ax,bx)-pad,Math.min(ay,by)-pad,Math.min(az,bz)-pad,
                    Math.max(ax,bx)+pad,Math.max(ay,by)+pad,Math.max(az,bz)+pad)) {
                query(foreign[i],a,b,radius,margin,fixed,hit);
            }
        }
    }

    private static double project(double[] m, int axis, double[] p) {
        int k = 3+3*axis;
        return m[axis]+m[k]*p[0]+m[k+1]*p[1]+m[k+2]*p[2];
    }

    private void query(double[] m, double[] a, double[] b, double radius, double margin, boolean fixed, double[] hit) {
        int spar=m!=own || seated==null ? -1 : a==seated.point[0] ? 0 : a==seated.point[1] ? 1 : -1;
        if (spar>=0) socket.prepare(seated,spar);
        double ax = project(m,0,a), ay = project(m,1,a), az = project(m,2,a);
        double bx = project(m,0,b), by = project(m,1,b), bz = project(m,2,b);
        double r = radius*m[12], pad = r + margin*m[12] + .5; // tall wall/fence shapes
        double start = hit[0]*m[12];
        result[0] = start;
        double dx = bx-ax, dy = by-ay, dz = bz-az;
        // Split long diagonals for the broadphase only. Each candidate still uses the whole segment.
        int slices = Math.max(1,(int)Math.ceil(Math.max(Math.abs(dx),Math.max(Math.abs(dy),Math.abs(dz)))/16));
        for (int i=0; i<slices; i++) {
            double u = (double)i/slices, v = (double)(i+1)/slices;
            int x0 = tile(ax+Math.min(dx*u,dx*v)-pad), x1 = tile(ax+Math.max(dx*u,dx*v)+pad);
            int y0 = tile(ay+Math.min(dy*u,dy*v)-pad), y1 = tile(ay+Math.max(dy*u,dy*v)+pad);
            int z0 = tile(az+Math.min(dz*u,dz*v)-pad), z1 = tile(az+Math.max(dz*u,dz*v)+pad);
            for (int x=x0; x<=x1; x+=4) for (int y=y0; y<=y1; y+=4) for (int z=z0; z<=z1; z+=4) {
                int range = tiles.lookup(level,x,y,z);
                int first = range>>8, end = first+(range&127);
                // Merge only exact rectangular runs of full cubes. Do not introduce phantom
                // faces in doorways, on slabs or where we must exclude the base itself.
                if (spar<0 && (range&128)!=0 && (m!=own || (BlockPos.getX(base)&~3)!=x
                        || (BlockPos.getY(base)&~3)!=y || (BlockPos.getZ(base)&~3)!=z)) {
                    long lo = tiles.positions[first], hi = tiles.positions[end-1];
                    box.test(ax,ay,az,bx,by,bz,r,BlockPos.getX(lo),BlockPos.getY(lo),BlockPos.getZ(lo),
                            BlockPos.getX(hi)+1,BlockPos.getY(hi)+1,BlockPos.getZ(hi)+1,fixed,result);
                    continue;
                }
                for (int j=first; j<end; j++) {
                    long key = tiles.positions[j];
                    if (m==own && key==base) continue;
                    int px = BlockPos.getX(key), py = BlockPos.getY(key), pz = BlockPos.getZ(key);
                    if (spar>=0) {
                        int sx=px-BlockPos.getX(base), sy=py-BlockPos.getY(base), sz=pz-BlockPos.getZ(base);
                        if (S50TailSocket.slot(sx,sy,sz)) {
                            for (AABB shape:tiles.shapes[j])
                                socket.test(sx+shape.minX,sy+shape.minY,sz+shape.minZ,
                                        sx+shape.maxX,sy+shape.maxY,sz+shape.maxZ,result);
                            continue;
                        }
                    }
                    for (AABB shape : tiles.shapes[j]) {
                        box.test(ax,ay,az,bx,by,bz,r,px+shape.minX,py+shape.minY,pz+shape.minZ,
                                px+shape.maxX,py+shape.maxY,pz+shape.maxZ,fixed,result);
                    }
                }
            }
        }
        if (result[0] >= start) return;
        double x = result[1], y = result[2], z = result[3];
        double nx = m[3]*x+m[6]*y+m[9]*z, ny = m[4]*x+m[7]*y+m[10]*z, nz = m[5]*x+m[8]*y+m[11]*z;
        double length = Math.sqrt(nx*nx+ny*ny+nz*nz);
        if (length < 1.e-12) return;
        hit[0] = result[0]/m[12];
        hit[1] = nx/length; hit[2] = ny/length; hit[3] = nz/length; hit[4] = result[4];
    }

    private static int tile(double value) {
        return (int)Math.floor(value) & ~3;
    }
}
