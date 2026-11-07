"""Exercise production playback time, lock lines and hit/loss geometry with real JOML. GPU boundary only."""
from pathlib import Path
import os
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
PROBE = r'''
package com.yourname.radaraddon.client.observer;
import java.util.*;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.observer.ReplayCombatEvent;
import com.yourname.radaraddon.client.observer.replay.ReplayBattleTimeline;
class RunBattleOverlay {
    static int checks;
    static void ok(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
    static ReplayCombatEvent event(long t,int kind,String sensor,long target){
        return new ReplayCombatEvent(t,kind,sensor,1,target,kind==3?new UUID(1,2):null,
            1000050,90,300,1000090,91,300);
    }
    static void render(ReplayBattleTimeline timeline,long time,BufferBuilder b){
        b.count=0;timeline.seek(time);
        ReplayBattleOverlay.draw(b,new Matrix4f(),new Vector3d(1000000,0,0),
            Map.of(1L,new ReplayScreenPose(1,new Vector3d(1000050,90,300)),
                   2L,new ReplayScreenPose(2,new Vector3d(1000090,91,300))),timeline,time,360);
    }
    public static void main(String[] args){
        var data=List.of(event(100,1,"rA",2),event(800,1,"rB",2),event(1000,2,"rA",2),
            event(1100,3,"",2),event(1400,2,"rB",2),event(1450,4,"",2));
        var t=new ReplayBattleTimeline(data);var b=new BufferBuilder();
        render(t,99,b);ok(b.count==0,"no future lock");
        render(t,200,b);int one=b.count;ok(one>=6&&one<=80,"dashed lock anchored to both ships");
        render(t,800,b);ok(t.locks().size()==2,"separate sensors on same target");
        render(t,1001,b);ok(t.locks().size()==1,"dropping one emitter preserves other lock");
        render(t,1130,b);ok(t.headline().kind()==3&&b.count>one+96,"visible verified hit burst");
        render(t,1500,b);ok(t.headline().kind()==4&&t.effects().size()==2&&t.locks().isEmpty(),"loss and related hit have distinct overlays");
        int paused=b.count;render(t,1500,b);ok(b.count==paused,"paused effect is stable");
        render(t,3000,b);ok(t.effects().size()==1&&t.headline().kind()==4,"short hit fades before loss");
        render(t,4850,b);ok(b.count==0&&t.headline()==null,"loss fades completely");
        render(t,1100,b);ok(t.locks().size()==1&&t.effects().size()==1,"rewind rebuilds lock and impact state");
        render(t,0,b);ok(b.count==0,"rewind before first event clears all");
        byte[] marks=t.marks(101,5000);ok(marks[22]==3&&marks[29]==4,"timeline marks at recorded times");
        ok(t.marks(101,5000)==marks,"timeline caches by width");
        ok(t.marks(2,5000)[0]==4,"destruction wins a coincident pixel");
        List<ReplayCombatEvent> crowd=new ArrayList<>();crowd.add(event(0,4,"",7));
        for(int i=0;i<45;i++)crowd.add(event(i+1,3,"",i+10));
        var crowded=new ReplayBattleTimeline(crowd);crowded.seek(50);
        ok(crowded.effects().size()==32&&crowded.headline().targetShip()==7,"many hits cannot crowd out a recent confirmed loss");
        var old=new ReplayBattleTimeline(List.of());render(old,3000,b);
        ok(b.count==0&&old.headline()==null,"old file without facts cannot invent destruction");
        System.out.println("PASS "+checks+" battle overlay playback/geometry checks; real JOML; GL NOT_RUN");
    }
}
'''
def main():
    javac, java = java_tools()
    cache = Path(os.environ.get("GRADLE_USER_HOME",Path.home()/".gradle"))/"caches/modules-2/files-2.1/org.joml/joml/1.10.5"
    joml = next(p for p in cache.glob("*/joml-1.10.5.jar"))
    with tempfile.TemporaryDirectory(prefix="replay-overlay-") as tmp:
        work=Path(tmp)
        stub=work/"BufferBuilder.java"
        stub.write_text("""package com.mojang.blaze3d.vertex; import org.joml.Matrix4f;
public class BufferBuilder{public int count;
public BufferBuilder vertex(Matrix4f m,float x,float y,float z){if(!Float.isFinite(x+y+z)||Math.abs(x)>1000)throw new AssertionError("world point not rebased");return this;}
public BufferBuilder color(float r,float g,float b,float a){if(a<0||a>1||!Float.isFinite(a))throw new AssertionError("invalid opacity");return this;}public void endVertex(){count++;}}""",encoding="utf8")
        pose=work/"ReplayScreenPose.java"
        pose.write_text("package com.yourname.radaraddon.client.observer;import org.joml.Vector3d;record ReplayScreenPose(long id,Vector3d position){}",encoding="utf8")
        probe=work/"RunBattleOverlay.java"
        probe.write_text(PROBE,encoding="utf8")
        production=[SRC/"observer/ReplayCombatEvent.java",SRC/"client/observer/replay/ReplayBattleTimeline.java",SRC/"client/observer/ReplayBattleOverlay.java"]
        subprocess.run([str(javac),"-encoding","UTF-8","-cp",str(joml),"-d",str(work),*map(str,[*production,stub,pose,probe])],check=True)
        subprocess.run([str(java),"-cp",str(work)+os.pathsep+str(joml),"com.yourname.radaraddon.client.observer.RunBattleOverlay"],check=True)

if __name__=="__main__":
    main()
