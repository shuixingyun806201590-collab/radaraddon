"""Driver input edges and measured movement with delayed hull observations."""
import subprocess
import tempfile
from pathlib import Path

root=Path(__file__).resolve().parents[3]
with tempfile.TemporaryDirectory() as out:
    subprocess.run(["javac","-encoding","UTF-8","-d",out,"-sourcepath","src/main/java",
                    "tools/ai/limb/core/CoreSim.java","tools/ai/limb/ManeuverTest.java",
                    "tools/ai/limb/SlideTest.java"],cwd=root,check=True)
    for test in ["ManeuverTest","SlideTest"]:
        subprocess.run(["java","-ea","-cp",out,test],cwd=root,check=True)
    for name, speed, side, extra in [
            ("strafe",0,4,[]),("sprint",0,7,[]),("diag",4,3,[]),("back",-5,0,[]),
            ("dash",0,9,[]),("spin",0,0,["turn=80@2"]),("hop",5,0,["jump@3"]),
            ("fastHop",12,0,["jump@3"]),("trench",5,0,["terrain=gap"]),
            ("bank",5,0,["terrain=diagonal"]),("turn",18,0,["turn=19@4"])]:
        lines=subprocess.check_output(["java","-Dmanual=true","-Dstrafe="+str(side),
            "-Ddash="+str(name=="dash").lower(),"-cp",out,
            "com.yourname.radaraddon.limb.core.CoreSim","layout=longside","legs3",
            "speed="+str(speed),"secs=9","stop=6","lagjit=2",*extra],cwd=root,text=True).splitlines()
        x,z,v,tilt,jump=map(float,lines[-2].split()[1:])
        row=lines[-1].split()
        print(name,x,z,v,tilt,jump,row[3],row[8],row[-1],flush=True)
        assert jump==0 and tilt<32 and float(row[3])<38 and row[19]=="0"
        if side: assert x>(2 if name=="dash" else 9)
        if speed>0: assert z>10
        if speed<0: assert z < -10
        if name in ("hop","fastHop"): assert 10<float(row[11])<20
        if name=="spin": assert float(row[-1])>50
        if name=="turn": assert float(row[-1])>8

    for layout in ("four","longside","hexside"):
        for speed in (4,7,10):
            lines=subprocess.check_output(["java","-Dmanual=true","-cp",out,
                "com.yourname.radaraddon.limb.core.CoreSim","layout="+layout,"legs3",
                "terrain=village","speed="+str(speed),"secs=15","lagjit=2"],cwd=root,text=True).splitlines()
            row=lines[-1].split()
            print("village",layout,speed,"progress",row[17],"tilt",row[3],"overlap",row[8],flush=True)
            assert float(row[17])>44 and float(row[3])<15 and row[19]=="0"
            assert float(row[8])<0.01
