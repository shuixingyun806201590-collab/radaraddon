#!/usr/bin/env python3
"""Compile the exact cache key and verify that every geometry input invalidates it."""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[2]
source=root/"src/main/java/com/yourname/radaraddon/dhground/client/DhGroundCloudKey.java"
java="""package com.yourname.radaraddon.dhground.client;
public class CloudKeyCheck {
 static int n;
 static void ok(boolean b) { n++; if(!b) throw new AssertionError(n); }
 public static void main(String[] a) {
  DhGroundCloudKey k=new DhGroundCloudKey();
  ok(!k.matches(256,64000,100,1e-7,512,0));
  for(int i=0;i<1000;i++) {
   double h=i*.125;
   k.set(256,64000,h,1e-7,512,0);
   ok(k.matches(256,64000,h,1e-7,512,0));
   ok(!k.matches(257,64000,h,1e-7,512,0));
   ok(!k.matches(256,64001,h,1e-7,512,0));
   ok(!k.matches(256,64000,Math.nextUp(h),1e-7,512,0));
   ok(!k.matches(256,64000,h,Math.nextUp(1e-7),512,0));
   ok(!k.matches(256,64000,h,1e-7,513,0));
   ok(!k.matches(256,64000,h,1e-7,512,Math.nextUp(0f)));
  }
  k.clear(); ok(!k.matches(256,64000,999*.125,1e-7,512,0));
  k.set(256,64000,Double.NaN,1e-7,512,0);
  ok(!k.matches(256,64000,Double.NaN,1e-7,512,0));
  System.out.println("PASS "+n+" assertions");
 }
}"""
with tempfile.TemporaryDirectory() as d:
 p=Path(d)/"CloudKeyCheck.java"; p.write_text(java)
 subprocess.run(["javac","-d",d,str(source),str(p)],check=True)
 subprocess.run(["java","-cp",d,"com.yourname.radaraddon.dhground.client.CloudKeyCheck"],check=True)
