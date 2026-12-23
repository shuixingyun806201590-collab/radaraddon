package com.yourname.radaraddon.fleet.client;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.texture.OverlayTexture;
import java.nio.file.*;
import java.util.ArrayList;

/** Run with FleetPayloadCheck. Compare every vertex to the old dynamic renderer. */
public final class SamRigidCheck {
    public static void main(String[] args) throws Exception {
        int tests=0;
        for(String id:new String[]{"s400_missile_40n6","s400_missile_48n6","s400_missile_9m96e2",
                "patriot_missile_pac2","patriot_missile_pac3_mse","kh32","kh35u","air_medium_antiship"}) {
            var json=Files.readString(Path.of("src/main/resources/assets/radaraddon/sam_models",id+".json"));
            var model=new ArrayList<SamNode>();
            for(var node:JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("nodes"))
                model.add(new SamNode(node.getAsJsonObject()));
            float[] box={Float.MAX_VALUE,Float.MAX_VALUE,Float.MAX_VALUE,-Float.MAX_VALUE,-Float.MAX_VALUE,-Float.MAX_VALUE};
            for(var node:model)node.extent(box);
            float size=Math.max(box[3]-box[0],Math.max(box[4]-box[1],box[5]-box[2]));
            for(var node:model)node.lod(size/64f);
            for(boolean lod:new boolean[]{false,true}) {
                var buffer=FleetPayloadCheck.buffer;
                var baked=FleetPayloadCheck.bytes(SamRigidMesh.build(model,buffer,lod));
                for(int i=0;i<9;i++) {
                    var p=new PoseStack();
                    p.translate(1.25,-.75,4.125);
                    p.mulPose(Axis.YP.rotationDegrees(i*37f));
                    p.mulPose(Axis.XP.rotationDegrees(i*16f-90));
                    if((i&1)==0)p.scale(.82f,.82f,.82f);
                    buffer.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
                    for(var node:model)node.draw(p,buffer,FleetPayloadCheck.light,OverlayTexture.NO_OVERLAY,-1,null,lod);
                    FleetPayloadCheck.check(baked,FleetPayloadCheck.bytes(buffer.end()),p.last());
                    tests++;
                }
            }
        }
        System.out.printf("PASS %d poses %d vertices maxPos=%g maxNormal=%g%n",tests,FleetPayloadCheck.total,
                FleetPayloadCheck.maxPos,FleetPayloadCheck.maxNormal);
    }
}
