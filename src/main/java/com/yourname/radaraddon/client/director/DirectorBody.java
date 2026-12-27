package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import com.yourname.radaraddon.client.observer.replay.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import java.io.IOException;
import java.util.*;
import static com.yourname.radaraddon.client.director.DirectorJson.check;

/** A recorded assembly uses shipyard coordinates. Detached debris uses world coordinates.
 * Geometry is written once. There are no executable NBT payloads for blocks or block entities. */
final class DirectorBody {
    final String id, kind;
    final long ship;
    final long owner;
    final List<ReplayBlock> blocks;
    final byte[] spawn;
    final int smoke;
    long skinBytes;
    private final ArrayList<DirectorBodyPose> poses = new ArrayList<>();
    ReplayBody mesh;
    int removed = Integer.MAX_VALUE;
    int born;

    DirectorBody(String id, String kind, long ship, long owner, List<ReplayBlock> blocks, byte[] spawn, int smoke) {
        this.id=id; this.kind=kind; this.ship=ship; this.owner=owner;
        this.blocks=blocks; this.spawn=spawn; this.smoke=smoke;
    }

    boolean assembly() { return ship > 0; }
    void sample(int t, Vec3 p, Quaterniond q) {
        check(t > last() && t < 6000 && Double.isFinite(p.lengthSqr()) && Math.abs(p.x)<=32e6 &&
              Math.abs(p.z)<=32e6 && Math.abs(p.y)<=32e6 && Math.abs(q.lengthSquared()-1)<.02, "破坏轨迹");
        poses.add(new DirectorBodyPose(t,p,q.normalize()));
    }
    int size(){ return poses.size(); }
    int first(){ return poses.get(0).tick(); }
    int last(){ return poses.isEmpty() ? -1 : poses.get(poses.size()-1).tick(); }
    DirectorBodyPose at(double tick) {
        if (poses.isEmpty() || tick < born || tick < first() || tick >= removed) return null;
        if (tick >= last()+1)
            return assembly() && removed-last()<=13 ? poses.get(poses.size()-1) : null;
        int a=0, b=poses.size();
        while (a+1<b) {
            int m=(a+b)>>>1;
            if (poses.get(m).tick()<=tick) a=m; else b=m;
        }
        DirectorBodyPose left=poses.get(a);
        if (tick >= left.tick()+1) return null;
        if (b==poses.size() || poses.get(b).tick()!=left.tick()+1 || tick==left.tick()) return left;
        DirectorBodyPose right=poses.get(b);
        double f=tick-left.tick();
        return new DirectorBodyPose(left.tick(),left.pos().lerp(right.pos(),f),
                new Quaterniond(left.q()).slerp(right.q(),f).normalize());
    }

    void write(JsonWriter w) throws IOException {
        w.beginArray().value(id).value(kind).value(ship).value(owner).value(smoke);
        w.value(Base64.getEncoder().encodeToString(spawn));
        w.beginArray();
        for (ReplayBlock cell : blocks) {
            w.beginArray().value(cell.x()).value(cell.y()).value(cell.z()).value(cell.state());
            if(!cell.materials().isEmpty()) {
                w.beginObject();
                for(var paint:cell.materials().entrySet())w.name(paint.getKey()).value(paint.getValue());
                w.endObject();
            }
            w.endArray();
        }
        w.endArray().beginArray();
        for (var p:poses) {
            var q=p.q();
            w.beginArray().value(p.tick()).value(p.pos().x).value(p.pos().y).value(p.pos().z)
             .value((float)q.x).value((float)q.y).value((float)q.z).value((float)q.w).endArray();
        }
        w.endArray().endArray();
    }

    static DirectorBody read(JsonReader r,int room,int cells,int bytes) throws IOException {
        return read(r,room,cells,bytes,DirectorSkins.LIMIT);
    }

    static DirectorBody read(JsonReader r,int room,int cells,int bytes,long skinRoom) throws IOException {
        r.beginArray();
        String id=UUID.fromString(r.nextString()).toString(), kind=r.nextString();
        long ship=r.nextLong(), owner=r.nextLong();
        int smoke=r.nextInt();
        check(smoke>=0 && smoke<=6000 && (ship>0 && (kind.equals("joint") || kind.equals("mount"))
                || ship==0 && (kind.equals("limb") || kind.equals("wreck"))), "部件类别");
        String encoded=r.nextString();
        check(encoded.length()<=1_400_000, "残骸数据过大");
        byte[] spawn=Base64.getDecoder().decode(encoded);
        check(spawn.length<=bytes && (ship>0)==(spawn.length==0), "残骸数据预算");
        var blocks=new ArrayList<ReplayBlock>();
        long skinBytes=0;
        r.beginArray();
        while (r.hasNext()) {
            check(blocks.size()<Math.min(4096,cells) && ship>0,"部件方块预算");
            r.beginArray();
            int x=r.nextInt(),y=r.nextInt(),z=r.nextInt();
            String state=r.nextString();
            check(Math.max(Math.abs((long)x),Math.max(Math.abs((long)y),Math.abs((long)z)))<=4096
                  && state.length()<=1024,"部件局部坐标或方块");
            Map<String,String> skin=Map.of();
            if(r.hasNext()) {
                skin=new LinkedHashMap<>();
                r.beginObject();
                while(r.hasNext()) {
                    String key=r.nextName(), value=r.nextString();
                    check(skin.size()<32 && DirectorSkins.KEY.matcher(key).matches() && value.length()<=1024
                            && skin.putIfAbsent(key,value)==null,"炮塔伪装字段");
                }
                r.endObject();
                skinBytes+=com.yourname.radaraddon.observer.ReplayMaterialCapture.retainedBytes(skin);
                check(skinBytes<=skinRoom,"炮塔伪装预算");
            }
            blocks.add(new ReplayBlock(x,y,z,state,skin));
            r.endArray();
        }
        r.endArray();
        check(ship==0 || !blocks.isEmpty(),"空部件");
        DirectorBody body=new DirectorBody(id,kind,ship,owner,blocks,spawn,smoke);
        body.skinBytes=skinBytes;
        r.beginArray();
        while(r.hasNext()) {
            check(body.size()<room,"部件姿态预算");
            r.beginArray();
            int t=r.nextInt();
            body.sample(t,new Vec3(r.nextDouble(),r.nextDouble(),r.nextDouble()),
                    new Quaterniond(r.nextDouble(),r.nextDouble(),r.nextDouble(),r.nextDouble()));
            r.endArray();
        }
        r.endArray();
        r.endArray();
        check(body.size()>0,"空轨迹");
        return body;
    }
}

record DirectorBodyPose(int tick, Vec3 pos, Quaterniond q) {}
