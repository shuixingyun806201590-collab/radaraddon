#!/usr/bin/env python3
"""Compile actual dependency-free demand and stall sampler policies with Java 17+."""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[2]
base=root/"src/main/java/com/yourname/radaraddon/dhground/client"
java="""package com.yourname.radaraddon.dhground.client;
import java.util.Set;
public class TracePolicyCheck {
 static int n;
 static void ok(boolean v) { n++; if(!v) throw new AssertionError(n); }
 public static void main(String[] args) {
  var old=new DhGroundColourDemand(Set.of(1L,2L),Set.of(3L));
  var now=new DhGroundColourDemand(Set.of(4L),Set.of(2L));
  ok(old.needs(1)&&old.needs(3)&&!old.needs(4));
  ok(!now.needs(1)&&now.needs(2)&&now.needs(4)&&!now.needs(3));
  for(long s=1;s<=1000;s++) {
   ok(!DhGroundStallSampler.eligible(0,s+100000000,0));
   ok(!DhGroundStallSampler.eligible(s,s+79999999,0));
   ok(DhGroundStallSampler.eligible(s,s+80000000,0));
   ok(DhGroundStallSampler.eligible(s,s+1999999999,255));
   ok(!DhGroundStallSampler.eligible(s,s+2000000000,0));
   ok(!DhGroundStallSampler.eligible(s,s+80000000,256));
  }
  var sampler=new DhGroundStallSampler(Thread.currentThread(),System.nanoTime());
  ok(sampler.report().contains("Captured 0"));
  System.out.println("PASS "+n+" assertions");
 }
}"""
with tempfile.TemporaryDirectory() as d:
 p=Path(d)/"TracePolicyCheck.java";p.write_text(java)
 subprocess.run(["javac","-d",d,str(base/"DhGroundColourDemand.java"),str(base/"DhGroundStallSampler.java"),str(base.parents[1]/"debug/StallCaptureGate.java"),str(base.parent/"DhGroundMemoryGuard.java"),str(p)],check=True)
 subprocess.run(["java","-cp",d,"com.yourname.radaraddon.dhground.client.TracePolicyCheck"],check=True)
