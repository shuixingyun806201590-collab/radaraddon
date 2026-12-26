"""No Minecraft process, Gradle cache or world files required."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
ACTUAL = [SRC / "campaign/ArmorParking.java", SRC / "ai/coordination/RegionGoal.java",
          SRC / "ai/coordination/Participant.java"]
PROBE = """
package com.yourname.radaraddon.campaign;
import java.util.*;
import com.yourname.radaraddon.ai.coordination.*;

public class Parking100 {
    static int checks;
    static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        checks++;
    }
    static Participant vehicle(String id,double x,double z){
        return new Participant(id,null,-1,Participant.VEHICLE,x,z,1,true,true);
    }
    public static void main(String[] args){
        var target=new RegionGoal(-32548,99713,-1,-1);
        var group=new ArrayList<Participant>();
        check(ArmorParking.assign(group,target,0,0).isEmpty(),"no vehicle");
        group.add(vehicle("a",2,2));
        check(ArmorParking.assign(group,target,20,26).isEmpty(),"one vehicle uses the click");
        var rng=new Random(100);
        for(int n=2;n<=8;n++)for(int angle=0;angle<360;angle+=3)for(int size=0;size<2;size++){
            double width=size==0?7:20,length=size==0?15:26;
            double fx=Math.cos(Math.toRadians(angle)),fz=Math.sin(Math.toRadians(angle));
            group.clear();
            for(int i=0;i<n;i++){
                double side=20*(i-(n-1)*.5);
                group.add(vehicle("T"+i,target.x()+.5-500*fx-side*fz,target.z()+.5-500*fz+side*fx));
            }
            var slots=ArmorParking.assign(group,target,width,length);
            check(slots.size()==n,"slot count");
            Collections.shuffle(group,rng);
            check(slots.equals(ArmorParking.assign(group,target,width,length)),"selection order");
            for(int i=0;i<n;i++){
                var a=slots.get("T"+i);
                for(int j=i+1;j<n;j++){
                    var b=slots.get("T"+j);
                    double dx=b.x()-a.x(),dz=b.z()-a.z();
                    double side=dz*fx-dx*fz,along=dx*fx+dz*fz;
                    check(side>=-1.5,"crossing");
                    check(side>=width+13 || Math.abs(along)>=length+13,"overlap after stop tolerance");
                }
            }
        }
        group.clear();
        for(int i=0;i<8;i++)group.add(vehicle("T"+i,target.x()+.5,target.z()+.5));
        var slots=ArmorParking.assign(group,target,20,26);
        check(new HashSet<>(slots.values()).size()==8,"degenerate centroid");
        System.out.println("Parking checks "+checks);
    }
}
"""

if __name__ == "__main__":
    with tempfile.TemporaryDirectory() as tmp:
        test = Path(tmp) / "Parking100.java"
        test.write_text(PROBE, encoding="utf-8")
        subprocess.run(["javac", "-J-Xmx96m", "-proc:none", "-encoding", "UTF-8",
                        "-d", tmp, *ACTUAL, test], check=True)
        subprocess.run(["java", "-Xmx32m", "-cp", tmp, "com.yourname.radaraddon.campaign.Parking100"], check=True)
