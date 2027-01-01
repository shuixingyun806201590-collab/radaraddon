package com.yourname.radaraddon.campaign.soldier;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class SoldierFlashPoseTest {
    private static final long NOW=1L<<34;

    /** The authored shoulder and weapon pivots vary across kits. Use the actual SamNode hierarchy. */
    private static final class Model {
        final SoldierRigState rig=new SoldierRigState();
        final Map<String,Integer> index=new LinkedHashMap<>();
        final Vector3f[] pivot=new Vector3f[64];

        Model(int kind) throws IOException {
            rig.kind=kind;
            rig.rests=new float[pivot.length*3];
            String path="/assets/radaraddon/sam_models/"+SoldierRigPlan.model(kind,SoldierRigPlan.LOW_READY)+".json";
            try (var input=getClass().getResourceAsStream(path)) {
                assertNotNull(path,input);
                read(JsonParser.parseReader(new InputStreamReader(input,StandardCharsets.UTF_8)).getAsJsonObject()
                        .getAsJsonArray("nodes"));
            }
            rig.frame=new float[9*index.size()];
            rig.spine=index.get("spine");
            rig.pelvis=index.get("pelvis");
            rig.torso=index.get("torso");
            rig.leftForearm=index.get("left_forearm");
            rig.rightForearm=index.get("right_forearm");
            String[] names={"right_leg","left_leg","right_shin","left_shin","right_arm","left_arm","weapon","head"};
            for (int i=0;i<names.length;i++) rig.proneNodes[i]=index.get(names[i]);
        }

        void read(JsonArray nodes) {
            for (var node:nodes) {
                JsonObject n=node.getAsJsonObject();
                int i=index.size();
                index.put(n.get("name").getAsString(),i);
                var p=n.getAsJsonArray("p");
                pivot[i]=new Vector3f(p.get(0).getAsFloat(),p.get(1).getAsFloat(),p.get(2).getAsFloat());
                for (int axis=0;axis<3;axis++) rig.rests[i*3+axis]=n.getAsJsonArray("r").get(axis).getAsFloat();
                if (n.has("children")) read(n.getAsJsonArray("children"));
            }
        }

        float angle(int i,int axis) {
            return (float)Math.toRadians(rig.rests[3*i+axis]+rig.frame[9*i+3+axis]);
        }

        Matrix4f bone(int i) {
            var p=pivot[i];
            return new Matrix4f().translate(p).translate(rig.frame[9*i],rig.frame[9*i+1],rig.frame[9*i+2])
                    .rotateZYX(angle(i,2),angle(i,1),angle(i,0)).translate(-p.x,-p.y,-p.z);
        }
    }

    @Test public void allFiveRigsCoverEyesLowerGripAndBreatheInStandingAndCrouching() throws IOException {
        for (int kind=0;kind<SoldierKind.COUNT;kind++) {
            var model=new Model(kind);
            var r=model.rig;
            int[] b=r.proneNodes;
            var field=new SoldierField();
            for (int pose:new int[]{SoldierPose.HOLD,SoldierPose.CROUCH}) {
                float min=Float.MAX_VALUE,max=-Float.MAX_VALUE;
                for (int tick=0;tick<40;tick++) {
                    Arrays.fill(r.frame,0);
                    r.frame[r.pelvis*9+1]=pose==SoldierPose.CROUCH?-.30f:0;
                    // Simulate a previous aimed frame, including the recoil/cheek offsets.
                    r.frame[b[7]*9]=.072f;
                    r.frame[b[6]*9+1]=.12f;
                    field.flashClock(r,NOW+tick,NOW+70,0,tick==0?-1:1,pose,false);
                    field.shieldEyes(r,tick,kind);
                    assertEquals(1,r.flashWeight,0);
                    var head=model.bone(b[7]);
                    var forearm=head.invert().mul(model.bone(b[5])).mul(model.bone(r.leftForearm));
                    // In head space, the eye line crosses y=1.75. The face ends at z=-.25,
                    // the helmet brim at -.30625 and the nose at -.375.
                    var tip=forearm.transformPosition(new Vector3f(.375f,.75f,0));
                    assertEquals(0,tip.x,.065f);
                    assertEquals(1.75f,tip.y,.035f);
                    for (float x:new float[]{.25f,.50f}) for (float z:new float[]{-.125f,.125f}) {
                        assertTrue(forearm.transformPosition(new Vector3f(x,1.125f,z)).z<-.31f);
                        assertTrue(forearm.transformPosition(new Vector3f(x,.75f,z)).z<-.375f);
                    }
                    var hand=model.bone(b[4]).mul(model.bone(r.rightForearm))
                            .transformPosition(new Vector3f(-.375f,.83f,0));
                    var weapon=model.bone(b[6]);
                    assertTrue(hand.distance(weapon.transformPosition(new Vector3f(model.pivot[b[6]])))<.045f);
                    assertTrue(weapon.transformDirection(new Vector3f(0,0,-1)).y<-.15f);
                    assertTrue(model.angle(b[7],0)<0 && model.angle(r.spine,0)<0);
                    assertTrue(model.angle(r.torso,1)+model.angle(b[7],1)>0);
                    min=Math.min(min,r.frame[r.torso*9+1]);
                    max=Math.max(max,r.frame[r.torso*9+1]);
                }
                assertTrue(max-min>.012f);
            }
        }
    }

    @Test public void entryLateTrackingAndExitUseWorldTimeAndTheirOwnActionBit() throws IOException {
        var r=new Model(SoldierKind.RIFLE).rig;
        var field=new SoldierField();
        field.receive(SoldierField.BLIND_HIGH,99);
        int ordinary=field.actionKey(100);
        float last=0;
        for (int i=0;i<=20;i++) {
            Arrays.fill(r.frame,0);
            field.flashClock(r,NOW+i,NOW+20,0,1,SoldierPose.AIM,false);
            field.apply(r,SoldierPose.AIM,1,100+i,1,false,false,false,1);
            field.shieldEyes(r,100+i,1);
            assertEquals(i<20 ? 128 : 0,ordinary^field.actionKey(100+i));
            if (i<3) assertTrue(r.flashWeight>last);
            if (i==1) assertTrue(r.frame[r.proneNodes[5]*9]>.045f);
            if (i>=3 && i<=15) assertEquals(1,r.flashWeight,0);
            if (i>15) assertTrue(r.flashWeight<last);
            assertTrue(r.frame[r.proneNodes[6]*9+1]<=0);
            last=r.flashWeight;
        }
        assertEquals(0,last,0);
        assertEquals(0,r.frame[r.leftForearm*9+5],0);
        field.flashClock(r,NOW,NOW+20,0,-1,SoldierPose.CROUCH,false);
        assertEquals(1,r.flashWeight,0);
        field.flashClock(r,NOW+18,NOW+20,.5f,1,SoldierPose.CROUCH,false);
        assertEquals(.3f,r.flashWeight,1e-6f);
        field.flashClock(r,NOW+18,NOW+20,.5f,0,SoldierPose.CROUCH,false);
        assertEquals(.3f,r.flashWeight,1e-6f);
    }

    @Test public void deathBleedingAndCrawlingNeverReceiveTheUpperBodyOverlay() throws IOException {
        var r=new Model(SoldierKind.RIFLE).rig;
        var field=new SoldierField();
        for (int i=0;i<5;i++) {
            field.casualty(false,0);
            r.flat=0;
            field.flashClock(r,NOW,NOW+80,0,-1,SoldierPose.HOLD,false);
            assertEquals(1,r.flashWeight,0);
            field.casualty(i==1,0);
            if (i==4) r.flat=.8f;
            int pose=i==2 ? SoldierPose.DOWNED : i==3 ? SoldierPose.PRONE : SoldierPose.HOLD;
            field.flashClock(r,NOW+1,NOW+80,0,1,pose,i==0);
            field.shieldEyes(r,40,1);
            assertEquals(0,field.actionKey(40)&128);
            assertEquals(0,r.flashWeight,0);
            assertArrayEquals(new float[r.frame.length],r.frame,0);
        }
    }
}
