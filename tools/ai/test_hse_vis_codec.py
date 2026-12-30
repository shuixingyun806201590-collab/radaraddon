"""Exercise production packet codecs using a bounded byte-buffer double (not Forge integration)."""
from pathlib import Path
import argparse
import subprocess
import tempfile

parser=argparse.ArgumentParser()
parser.add_argument('--source',type=Path,default=Path(__file__).resolve().parents[2]/'src/main/java')
args=parser.parse_args()
base='com/yourname/radaraddon/'
files=[base+'munition/runtime/net/MunitionEventPacket.java']
echo=(args.source/(base+'weaponecho/WeaponEchoPacket.java')).exists()
if echo:files += [base+'weaponecho/'+n+'.java' for n in ['WeaponEchoPacket','WeaponEchoRow','WeaponEchoPose','WeaponEchoPolicy']]
native=(args.source/(base+'weaponecho/NativeFlightPacket.java')).exists()
if native:files += [base+'weaponecho/'+n+'.java' for n in ['NativeFlightPacket','NativeFlightSample']]
stubs={
'net/minecraft/resources/ResourceLocation.java':'''package net.minecraft.resources; public record ResourceLocation(String value){}''',
'io/netty/handler/codec/DecoderException.java':'''package io.netty.handler.codec; public class DecoderException extends RuntimeException{public DecoderException(String s){super(s);}}''',
'net/minecraftforge/network/NetworkEvent.java':'''package net.minecraftforge.network; public class NetworkEvent{public static class Context{public void enqueueWork(Runnable r){r.run();}public void setPacketHandled(boolean b){}}}''',
base+'munition/runtime/net/MunitionClientBridge.java':'''package com.yourname.radaraddon.munition.runtime.net; public class MunitionClientBridge{public static void acceptEvent(MunitionEventPacket p){}'''+('public static void acceptEcho(com.yourname.radaraddon.weaponecho.WeaponEchoPacket p){}' if echo else '')+('public static void acceptNativeFlight(com.yourname.radaraddon.weaponecho.NativeFlightPacket p){}' if native else '')+'}',
'net/minecraft/network/FriendlyByteBuf.java':r'''package net.minecraft.network;
import java.io.*;import java.util.UUID;import net.minecraft.resources.ResourceLocation;
public final class FriendlyByteBuf{
 final ByteArrayOutputStream bytes=new ByteArrayOutputStream();final DataOutputStream out=new DataOutputStream(bytes);DataInputStream in;
 public FriendlyByteBuf(){}public FriendlyByteBuf(byte[] data){in=new DataInputStream(new ByteArrayInputStream(data));}
 public byte[] bytes(){return bytes.toByteArray();}
 public void writeByte(int x){try{out.writeByte(x);}catch(IOException e){throw new IllegalArgumentException(e);}}
 public int readUnsignedByte(){try{return in.readUnsignedByte();}catch(IOException e){throw new IllegalArgumentException(e);}}
 public void writeVarInt(int n){while((n&~127)!=0){writeByte(n&127|128);n>>>=7;}writeByte(n);}
 public int readVarInt(){int n=0;for(int s=0;s<35;s+=7){int b=readUnsignedByte();n|=(b&127)<<s;if((b&128)==0)return n;}throw new IllegalArgumentException("varint");}
 public void writeLong(long n){try{out.writeLong(n);}catch(IOException e){throw new IllegalArgumentException(e);}}
 public long readLong(){try{return in.readLong();}catch(IOException e){throw new IllegalArgumentException(e);}}
 public void writeDouble(double n){writeLong(Double.doubleToRawLongBits(n));}public double readDouble(){return Double.longBitsToDouble(readLong());}
 public void writeFloat(float n){int v=Float.floatToRawIntBits(n);for(int s=24;s>=0;s-=8)writeByte(v>>>s);}
 public float readFloat(){int n=0;for(int i=0;i<4;i++)n=n<<8|readUnsignedByte();return Float.intBitsToFloat(n);}
 public void writeUUID(UUID id){writeLong(id.getMostSignificantBits());writeLong(id.getLeastSignificantBits());}public UUID readUUID(){return new UUID(readLong(),readLong());}
 public void writeResourceLocation(ResourceLocation r){try{out.writeUTF(r.value());}catch(IOException e){throw new IllegalArgumentException(e);}}
 public ResourceLocation readResourceLocation(){try{return new ResourceLocation(in.readUTF());}catch(IOException e){throw new IllegalArgumentException(e);}}
}'''
}
main=r'''import java.util.*;import net.minecraft.network.FriendlyByteBuf;import net.minecraft.resources.ResourceLocation;
import com.yourname.radaraddon.munition.runtime.net.*;
public class CodecChecks{
 static int checks;static void ok(boolean v){if(!v)throw new AssertionError();checks++;}
 static void reject(Runnable r){try{r.run();}catch(RuntimeException ex){checks++;return;}throw new AssertionError("accepted invalid packet");}
 static final ResourceLocation D=new ResourceLocation("minecraft:overworld");static final UUID U=new UUID(1,2);
 static MunitionEventPacket event(long t,int k,byte e,double x,float r){return new MunitionEventPacket(D,t,U,k,e,x,2,3,r);}
 static byte[] encode(MunitionEventPacket p){var b=new FriendlyByteBuf();MunitionEventPacket.encode(p,b);return b.bytes();}
 public static void main(String[] args){
  for(int kind:new int[]{-1,0,3,5,300})for(byte type=1;type<=3;type++){
   var p=event(19,kind,type,1000.5,64);ok(p.equals(MunitionEventPacket.decode(new FriendlyByteBuf(encode(p)))));
  }
  for(var p:List.of(event(-1,0,(byte)1,1,1),event(1,-2,(byte)1,1,1),event(1,0,(byte)0,1,1),event(1,0,(byte)4,1,1),event(1,0,(byte)1,Double.NaN,1),event(1,0,(byte)1,3e7+1,1),event(1,0,(byte)1,1,Float.NaN),event(1,0,(byte)1,1,-1),event(1,0,(byte)1,1,4097)))reject(()->encode(p));
  byte[] good=encode(event(1,0,(byte)1,1,1));
  for(int n=0;n<good.length;n++){byte[] truncated=Arrays.copyOf(good,n);reject(()->MunitionEventPacket.decode(new FriendlyByteBuf(truncated)));}
  byte[] bad=good.clone();Arrays.fill(bad,bad.length-4,bad.length,(byte)0xff);reject(()->MunitionEventPacket.decode(new FriendlyByteBuf(bad)));
  System.out.println("VIS-1 event codec: "+checks+" assertions passed");
 }
}'''
echo_main=r'''import java.util.*;import net.minecraft.network.FriendlyByteBuf;import net.minecraft.resources.ResourceLocation;import com.yourname.radaraddon.weaponecho.*;
public class EchoCodecChecks{
 static int checks;static void ok(boolean v){if(!v)throw new AssertionError();checks++;}
 static void reject(Runnable r){try{r.run();}catch(RuntimeException ex){checks++;return;}throw new AssertionError("accepted invalid packet");}
 static final ResourceLocation D=new ResourceLocation("minecraft:overworld");static final UUID U=new UUID(1,2);
 static WeaponEchoRow row(UUID id){return new WeaponEchoRow(id,7,100,200,300,1,2,3,4,5,(byte)1);}
 static byte[] encode(WeaponEchoPacket p){var b=new FriendlyByteBuf();WeaponEchoPacket.encode(p,b);return b.bytes();}
 static WeaponEchoPacket decode(byte[] p){return WeaponEchoPacket.decode(new FriendlyByteBuf(p));}
 public static void main(String[] args){
  for(int n:new int[]{0,1,16,64}){var rows=new ArrayList<WeaponEchoRow>();var removed=new ArrayList<UUID>();for(int i=0;i<n;i++){rows.add(row(new UUID(1,i)));removed.add(new UUID(2,i));}var p=new WeaponEchoPacket(D,7,rows,removed);ok(p.equals(decode(encode(p))));}
  reject(()->new WeaponEchoPacket(D,7,Collections.nCopies(65,row(U)),List.of()));
  reject(()->new WeaponEchoPacket(D,7,List.of(),Collections.nCopies(65,U)));
  reject(()->new WeaponEchoPacket(D,-1,List.of(),List.of()));
  reject(()->decode(encode(new WeaponEchoPacket(D,1,List.of(row(U),row(U)),List.of()))));
  reject(()->decode(encode(new WeaponEchoPacket(D,1,List.of(row(U)),List.of(U)))));
  reject(()->decode(encode(new WeaponEchoPacket(D,1,List.of(),List.of(U,U)))));
  for(var bad:List.of(new WeaponEchoRow(U,-1,0,0,0,1,2,3,4,5,(byte)0),new WeaponEchoRow(U,1,Double.NaN,0,0,1,2,3,4,5,(byte)0),new WeaponEchoRow(U,1,0,0,0,Float.NaN,2,3,4,5,(byte)0),new WeaponEchoRow(U,1,0,0,0,1,2,3,4,5,(byte)2)))reject(()->encode(new WeaponEchoPacket(D,1,List.of(bad),List.of())));
  for(int n:new int[]{-1,65,1000000}){var b=new FriendlyByteBuf();b.writeResourceLocation(D);b.writeLong(1);b.writeVarInt(n);reject(()->decode(b.bytes()));}
  var good=encode(new WeaponEchoPacket(D,1,List.of(row(U)),List.of(new UUID(3,4))));
  for(int n=0;n<good.length;n++){byte[] t=Arrays.copyOf(good,n);reject(()->decode(t));}
  System.out.println("VIS-2 echo codec: "+checks+" assertions passed");
 }
}'''
if echo and 'whistleTier' in (args.source/(base+'weaponecho/WeaponEchoRow.java')).read_text(encoding='utf-8'):
    echo_main=echo_main.replace('  var good=encode(', '''  for (byte code=0;code<=4;code++) {
   var r=new WeaponEchoRow(U,7,1,2,3,4,5,6,7,8,(byte)1,code);
   var wire=encode(new WeaponEchoPacket(D,1,List.of(r),List.of()));
   ok(wire[wire.length-2]==code && decode(wire).rows().get(0).snapshot().equals(r));
   for (byte invalid:new byte[]{-1,5}) {
    wire[wire.length-2]=invalid;reject(()->decode(wire));
   }
  }
  var good=encode(''')
with tempfile.TemporaryDirectory() as folder:
    tmp=Path(folder);src=tmp/'src';out=tmp/'out'
    stubs['CodecChecks.java']=main
    if echo:stubs['EchoCodecChecks.java']=echo_main
    if native:stubs['NativeCodecChecks.java']='''
import com.yourname.radaraddon.weaponecho.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
public class NativeCodecChecks {
 static void reject(Runnable call) {
    try {call.run();} catch(RuntimeException expected){return;}
    throw new AssertionError("accepted invalid batch");
 }
 public static void main(String[] args){
    var dim=new ResourceLocation("minecraft:overworld");
    var row=new NativeFlightSample(391, new UUID(3,17), 304.1,-42.3,7201,-14,3,2.5f);
    var rows=new ArrayList<NativeFlightSample>();rows.add(row);
    var packet=new NativeFlightPacket(dim,2874,rows);rows.clear();
    var buf=new FriendlyByteBuf();NativeFlightPacket.encode(packet,buf);
    if(!packet.equals(NativeFlightPacket.decode(new FriendlyByteBuf(buf.bytes()))))throw new AssertionError();
    for(int i=0;i<buf.bytes().length;i++){var trunc=Arrays.copyOf(buf.bytes(),i);reject(()->NativeFlightPacket.decode(new FriendlyByteBuf(trunc)));}
    for(int n:new int[]{-1,0,65,1000000}){var bad=new FriendlyByteBuf();bad.writeResourceLocation(dim);bad.writeLong(1);bad.writeVarInt(n);reject(()->NativeFlightPacket.decode(new FriendlyByteBuf(bad.bytes())));}
    var nan=new NativeFlightSample(3,row.uuid(),Double.NaN,0,0,1,0,1);
    var bad=new FriendlyByteBuf();NativeFlightPacket.encode(new NativeFlightPacket(dim,2,List.of(nan)),bad);
    reject(()->NativeFlightPacket.decode(new FriendlyByteBuf(bad.bytes())));
    System.out.println("Native stamped flight codec passed bounded roundtrip and truncation checks");
 }
}'''
    for name,code in stubs.items():
        p=src/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(code,encoding='utf-8')
    subprocess.run(['javac','--release','17','-d',str(out),*[str(args.source/n) for n in files],*[str(src/n) for n in stubs]],check=True)
    subprocess.run(['java','-cp',str(out),'CodecChecks'],check=True)
    if echo:subprocess.run(['java','-cp',str(out),'EchoCodecChecks'],check=True)
    if native:subprocess.run(['java','-cp',str(out),'NativeCodecChecks'],check=True)
