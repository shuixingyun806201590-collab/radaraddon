#!/usr/bin/env python3
"""Compile the dependency-free horizon sampler against synthetic rolled perspective rays."""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[2]
source=root/"src/main/java/com/yourname/radaraddon/dhground/client/DhGroundHorizonSampler.java"
java="""package com.yourname.radaraddon.dhground.client;
import java.util.function.DoubleBinaryOperator;
public class HorizonCheck {
 static int checks;
 static void ok(boolean v) { checks++; if(!v) throw new AssertionError(checks); }
 public static void main(String[] args) {
  for(int roll=-180;roll<=180;roll++) {
   double r=Math.toRadians(roll),sx=Math.sin(r),sy=Math.cos(r);
   for(double target:new double[]{-.15,0,.15}) {
    DoubleBinaryOperator e=(x,y)->Math.asin((sx*x+sy*y)/Math.sqrt(1+x*x+y*y));
    float[] pts=new float[16],up=new float[2];
    int count=DhGroundHorizonSampler.sample(e,target,pts,up);
    ok(count>=4&&count<=8);
    ok(up[0]*sx+up[1]*sy>.99);
    for(int k=0;k<count;k++) {
     double x=2*pts[2*k]-1,y=2*pts[2*k+1]-1;
     ok(Math.abs(x)<=1 && Math.abs(y)<=1);
     ok(Math.abs(e.applyAsDouble(x,y)-target)<.001);
    }
   }
  }
  ok(DhGroundHorizonSampler.sample((x,y)->Double.NaN,0,new float[16],new float[2])==0);
  System.out.println("PASS "+checks+" assertions");
 }
}"""
with tempfile.TemporaryDirectory() as d:
 p=Path(d)/"HorizonCheck.java"; p.write_text(java)
 subprocess.run(["javac","-d",d,str(source),str(p)],check=True)
 subprocess.run(["java","-cp",d,"com.yourname.radaraddon.dhground.client.HorizonCheck"],check=True)
