#!/usr/bin/env python3
"""Compile the actual dependency-free landing pacer and exercise its policy."""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[2]
source=root/"src/main/java/com/yourname/radaraddon/dhground/client/DhGroundUploadPacer.java"
java="""package com.yourname.radaraddon.dhground.client;
public class LandingCheck {
 static int n;
 static void ok(boolean v) { n++; if(!v) throw new AssertionError(n); }
 public static void main(String[] args) {
  ok(DhGroundUploadPacer.transition(3,2,100,100));
  ok(DhGroundUploadPacer.transition(2,2,100,75));
  ok(!DhGroundUploadPacer.transition(2,2,10,0));
  ok(!DhGroundUploadPacer.pressured(16_000_000,16_000_000,true));
  ok(DhGroundUploadPacer.pressured(40_000_000,16_000_000,true));
  ok(DhGroundUploadPacer.pressured(60_000_000,20_000_000,false));
  ok(!DhGroundUploadPacer.pressured(60_000_000,60_000_000,false));
  for(long normal=375000;normal<=20000000;normal+=125000) {
   for(long spent=0;spent<=3000000;spent+=125000) {
    long b=DhGroundUploadPacer.budget(normal,spent);
    ok(b>=250000 && b<=1000000 && b<=normal);
    if(spent>=750000) ok(b==250000);
   }
  }
  int lane=0; int[] visits=new int[3];
  for(int i=0;i<300;i++) { visits[lane]++; lane=DhGroundUploadPacer.next(lane); }
  for(int i:visits) ok(i==100);
  System.out.println("PASS "+n+" assertions");
 }
}"""
with tempfile.TemporaryDirectory() as d:
 p=Path(d)/"LandingCheck.java"
 p.write_text(java)
 subprocess.run(["javac","-d",d,str(source),str(p)],check=True)
 subprocess.run(["java","-cp",d,"com.yourname.radaraddon.dhground.client.LandingCheck"],check=True)
