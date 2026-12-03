#!/usr/bin/env python3
"""Execute the real AirborneScanWire codec with a big-endian byte-buffer fixture.

Compiles production AirborneScanWire and AirborneRadarTarget, not a rewritten
codec. FriendlyByteBuf and Vec3 are explicit API fixtures. This checks field
order, quantisation, count limits, consumption and truncated input; it does not
prove Netty/Forge ABI compatibility or exercise the whole cockpit/FCR packet.
"""

from __future__ import annotations

import argparse
import subprocess
import tempfile
from pathlib import Path


BUFFER = r"""
package net.minecraft.network;
import java.io.*;
public final class FriendlyByteBuf {
    private final ByteArrayOutputStream bytes;
    private final DataOutputStream output;
    private final ByteArrayInputStream inputBytes;
    private final DataInputStream input;
    public FriendlyByteBuf(){bytes=new ByteArrayOutputStream();output=new DataOutputStream(bytes);inputBytes=null;input=null;}
    public FriendlyByteBuf(byte[] data){bytes=null;output=null;inputBytes=new ByteArrayInputStream(data);input=new DataInputStream(inputBytes);}
    private static RuntimeException bad(IOException error){return new IndexOutOfBoundsException(error.toString());}
    public FriendlyByteBuf writeFloat(float v){try{output.writeFloat(v);return this;}catch(IOException e){throw bad(e);}}
    public FriendlyByteBuf writeByte(int v){try{output.writeByte(v);return this;}catch(IOException e){throw bad(e);}}
    public FriendlyByteBuf writeBoolean(boolean v){try{output.writeBoolean(v);return this;}catch(IOException e){throw bad(e);}}
    public FriendlyByteBuf writeLong(long v){try{output.writeLong(v);return this;}catch(IOException e){throw bad(e);}}
    public FriendlyByteBuf writeShort(int v){try{output.writeShort(v);return this;}catch(IOException e){throw bad(e);}}
    public float readFloat(){try{return input.readFloat();}catch(IOException e){throw bad(e);}}
    public int readUnsignedByte(){try{return input.readUnsignedByte();}catch(IOException e){throw bad(e);}}
    public boolean readBoolean(){try{return input.readBoolean();}catch(IOException e){throw bad(e);}}
    public long readLong(){try{return input.readLong();}catch(IOException e){throw bad(e);}}
    public int readUnsignedShort(){try{return input.readUnsignedShort();}catch(IOException e){throw bad(e);}}
    public int readableBytes(){return inputBytes.available();}
    public byte[] bytes(){return bytes.toByteArray();}
}
"""

VECTOR = r"""
package net.minecraft.world.phys;
public final class Vec3 {
    public static final Vec3 ZERO=new Vec3(0,0,0);
    public final double x,y,z;
    public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
}
"""

HARNESS = r"""
import java.util.*;
import com.yourname.radaraddon.network.AirborneScanWire;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

public final class AirborneWireProbe {
    private static int checks;
    private static void require(boolean condition,String name){checks++;if(!condition)throw new AssertionError(name);}
    private static void near(float a,float b,float tolerance,String name){require(Math.abs(a-b)<=tolerance,name+" "+a+" != "+b);}
    private static AirborneRadarTarget target(int n,int age,float quality,int state){
        return new AirborneRadarTarget(n+1,new Vec3(n,200,20),Vec3.ZERO,100,false,false,age,quality,state);
    }
    private static byte[] encode(AirborneScanWire wire,List<AirborneRadarTarget> targets){
        FriendlyByteBuf output=new FriendlyByteBuf();AirborneScanWire.write(output,wire,targets);return output.bytes();
    }
    private static AirborneScanWire read(byte[] data,int[] ages,float[] quality,int[] state){
        FriendlyByteBuf input=new FriendlyByteBuf(data);
        AirborneScanWire decoded=AirborneScanWire.read(input,ages,quality,state);
        require(input.readableBytes()==0,"tail fully consumed");return decoded;
    }
    private static AirborneScanWire wire(boolean interleaved){
        return wire(3,interleaved);
    }
    private static AirborneScanWire wire(int profile,boolean interleaved){
        return new AirborneScanWire(123.5f,-6.75f,45,15,45,15,19,true,true,
                0x1020304050607080L,1234,profile,true,interleaved,250f,-12f);
    }
    public static void main(String[] args){
        for(boolean interleaved:new boolean[]{false,true}){
            List<AirborneRadarTarget> targets=List.of(target(0,0,1,0),target(1,80,.37f,2),target(2,160,0,3));
            int[] ages=new int[3],states=new int[3];float[] qualities=new float[3];
            byte[] encoded=encode(wire(interleaved),targets);
            require(encoded.length==49+3*3,"header and observation width");
            AirborneScanWire decoded=read(encoded,ages,qualities,states);
            near(decoded.volAzWorld,123.5f,0,"world azimuth");
            near(decoded.volElWorld,-6.75f,0,"world elevation");
            near(decoded.volAzHalf,45,0,"active azimuth width");near(decoded.volElHalf,15,0,"active elevation width");
            near(decoded.userAzHalf,45,0,"user azimuth width");near(decoded.userElHalf,15,0,"user elevation width");
            require(decoded.stagger==19&&decoded.following&&decoded.eoAim,"flags and phase");
            require(decoded.eoLockId==0x1020304050607080L&&decoded.ownIff==1234,"EO and IFF");
            require(decoded.profileId==3&&decoded.rfReady,"actual RF profile/readiness");
            require(decoded.interleaved==interleaved,"interleaved flag");
            near(decoded.userAzWorld,250f,0,"broad search world azimuth");
            near(decoded.userElWorld,-12f,0,"broad search world elevation");
            for(int i=0;i<3;i++){
                require(ages[i]==targets.get(i).memoryAge(),"observation age order "+i);
                near(qualities[i],targets.get(i).quality(),.5f/255f+1e-7f,"quality quantisation "+i);
                require(states[i]==targets.get(i).trackState(),"observation state order "+i);
            }
        }

        AirborneScanWire oldCtor=new AirborneScanWire(1,2,3,4,5,6,7,false,false,0,8);
        require(oldCtor.profileId==0&&!oldCtor.rfReady&&!oldCtor.interleaved,"legacy constructor neutral metadata");
        AirborneScanWire previousCtor=new AirborneScanWire(1,2,3,4,5,6,7,false,false,0,8,2,true);
        require(previousCtor.profileId==2&&previousCtor.rfReady&&!previousCtor.interleaved,"13-argument constructor");
        AirborneScanWire interleavedCtor=new AirborneScanWire(1,2,3,4,5,6,7,false,false,0,8,2,true,true);
        require(interleavedCtor.interleaved&&interleavedCtor.userAzWorld==1&&interleavedCtor.userElWorld==2,"14-argument constructor broad center defaults");
        require(oldCtor.userAzWorld==1&&oldCtor.userElWorld==2&&previousCtor.userAzWorld==1&&previousCtor.userElWorld==2,"legacy broad center defaults");
        AirborneScanWire empty=read(encode(null,null),null,null,null);
        require(Float.isNaN(empty.volAzWorld)&&empty.profileId==0&&!empty.rfReady&&!empty.interleaved,"empty wire");
        require(encode(null,List.of()).length==49,"empty tail size");
        for(int profile:new int[]{0,1,2,3,4,5,6,7,8}){
            AirborneScanWire decoded=read(encode(wire(profile,false),List.of()),null,null,null);
            require(decoded.profileId==profile,"all installed profile IDs survive wire "+profile);
        }
        for(int invalid:new int[]{9,255}){
            AirborneScanWire constructed=read(encode(wire(invalid,false),List.of()),null,null,null);
            require(constructed.profileId==0,"invalid constructor profile stays unknown "+invalid);
            byte[] badProfile=encode(wire(4,true),List.of(target(0,83,.37f,2)));
            badProfile[37]=(byte)invalid;
            int[] badAges=new int[1],badStates=new int[1];float[] badQualities=new float[1];
            AirborneScanWire decoded=read(badProfile,badAges,badQualities,badStates);
            require(decoded.profileId==0&&decoded.rfReady&&decoded.interleaved,
                    "invalid received profile stays unknown without flag misalignment "+invalid);
            require(badAges[0]==83&&badStates[0]==2,"bad profile leaves observation order intact "+invalid);
            near(badQualities[0],.37f,.5f/255f+1e-7f,"bad profile leaves quality intact "+invalid);
            near(decoded.userAzWorld,250f,0,"bad profile leaves broad center intact "+invalid);
        }
        require(read(encode(wire(-1,false),List.of()),null,null,null).profileId==0,
                "negative constructor profile stays unknown");

        ArrayList<AirborneRadarTarget> crowded=new ArrayList<>();
        for(int i=0;i<120;i++)crowded.add(target(i,i,i/119f,i%4));
        byte[] full=encode(wire(true),crowded);
        require(full.length==49+96*3,"96 target cap");
        int[] ages=new int[96],states=new int[96];float[] qualities=new float[96];
        read(full,ages,qualities,states);
        for(int i=0;i<96;i++){
            require(ages[i]==i&&states[i]==i%4,"capped observation order "+i);
            near(qualities[i],i/119f,.5f/255f+1e-7f,"capped quality "+i);
        }
        int[] shortAges=new int[1],shortStates=new int[2];float[] shortQualities=new float[3];
        read(full,shortAges,shortQualities,shortStates);
        require(shortAges[0]==0&&shortStates[1]==1,"short output arrays stay aligned");
        FriendlyByteBuf legacyRead=new FriendlyByteBuf(full);
        AirborneScanWire.read(legacyRead,new int[96]);
        require(legacyRead.readableBytes()==0,"old read overload consumes all new fields");

        ArrayList<AirborneRadarTarget> unusual=new ArrayList<>();
        unusual.add(null);unusual.add(target(1,999,Float.NaN,99));unusual.add(target(2,-10,-1,-1));
        ages=new int[3];states=new int[3];qualities=new float[3];
        read(encode(wire(false),unusual),ages,qualities,states);
        require(ages[0]==0&&qualities[0]==0&&states[0]==3,"null metadata stays untrusted");
        require(ages[1]==255&&qualities[1]==0&&states[1]==3,"large age and NaN quality sanitised");
        require(ages[2]==0&&qualities[2]==0&&states[2]==0,"negative target fields sanitised");
        for(int count:new int[]{97,255}){
            byte[] invalid=encode(wire(true),List.of());invalid[48]=(byte)count;
            boolean rejected=false;
            try{AirborneScanWire.read(new FriendlyByteBuf(invalid),null,null,null);}catch(IllegalArgumentException expected){rejected=true;}
            require(rejected,"oversized observation count rejected "+count);
        }
        byte[] complete=encode(wire(true),List.of(target(0,10,.6f,1),target(1,20,.3f,2)));
        for(int size:new int[]{0,1,10,39,40,41,44,46,48,49,52,54}){
            boolean rejected=false;
            try{AirborneScanWire.read(new FriendlyByteBuf(Arrays.copyOf(complete,size)),null,null,null);}
            catch(IndexOutOfBoundsException expected){rejected=true;}
            require(rejected,"truncated tail rejected "+size);
        }
        System.out.println("PASS "+checks+" production scan-wire roundtrip/count/quantisation/truncation assertions");
    }
}
"""


def run(command: list[str]) -> str:
    result = subprocess.run(command, text=True, capture_output=True)
    if result.returncode:
        raise AssertionError(" ".join(command[:8]) + " ...\n" + result.stdout + result.stderr)
    return result.stdout.strip()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--java", default="java")
    args = parser.parse_args()
    root = args.root.resolve()
    base = root / "src/main/java/com/yourname/radaraddon"
    try:
        with tempfile.TemporaryDirectory(prefix="airborne-wire-") as directory:
            temp = Path(directory)
            sources = [base / "network/AirborneScanWire.java", base / "block/entity/AirborneRadarTarget.java",
                       base / "radar/AirborneRadarProfile.java"]
            for name, source in (("net/minecraft/network/FriendlyByteBuf", BUFFER),
                                 ("net/minecraft/world/phys/Vec3", VECTOR),
                                 ("AirborneWireProbe", HARNESS)):
                path = temp / (name + ".java")
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(source, encoding="utf-8")
                sources.append(path)
            classes = temp / "classes"
            classes.mkdir()
            run([args.java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
                 "-source", "17", "-target", "17", "-proc:none", "-d", str(classes),
                 *(str(path) for path in sources)])
            print(run([args.java, "-cp", str(classes), "AirborneWireProbe"]))
        print("NOT_RUN whole AirborneRadarDataPacket/FCR roundtrip, real Netty/Forge ABI and live multiplayer")
        return 0
    except (AssertionError, OSError) as error:
        print("FAIL wire boundary: " + str(error))
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
