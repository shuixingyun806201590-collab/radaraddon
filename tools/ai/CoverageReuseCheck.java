package com.yourname.radaraddon.dhground.client;

import java.util.Arrays;
import java.util.Random;

public final class CoverageReuseCheck {
    public static void main(String[] args) {
        var a=new DhGroundDhCoverageAtlas();
        var random=new Random(157);
        int[] input=new int[4096*3];
        for(int i=0;i<4096;i++){
            input[i*3]=random.nextInt(256)*16;
            input[i*3+1]=random.nextInt(256)*16;
            input[i*3+2]=16;
        }
        if(!a.update(input,4096,8192,4096))throw new AssertionError();
        int[] expected=a.pixels().clone();
        for(int j=0;j<200;j++)if(a.update(input,4096,8192,4096))throw new AssertionError();
        long start=System.nanoTime();
        for(int j=0;j<3000;j++)if(a.update(input,4096,8192,4096))throw new AssertionError();
        System.out.println("stable ns/call="+(System.nanoTime()-start)/3000);
        if(!Arrays.equals(expected,a.pixels()))throw new AssertionError();
        for(int k=0;k<3;k++){int b=input[k];input[k]=input[3+k];input[3+k]=b;}
        if(a.update(input,4096,8192,4096))throw new AssertionError("order");
        if(!a.update(input,4096,8192,0,4096))throw new AssertionError("owner boundary");
        input[0]=-16;
        if(!a.update(input,4096,8192,0,4096)||a.owners(-1,input[1]/16)!=2)throw new AssertionError("changed");
        a.invalidate();
        if(!a.update(input,4096,8192,0,4096))throw new AssertionError("invalidated");
        try {a.update(input,4096,64,0,4096);throw new AssertionError("limit");}
        catch(IllegalArgumentException expectedLimit){}
        if(!a.update(input,4096,8192,0,4096) || a.owners(-1,input[1]/16)!=2)throw new AssertionError("recovery");
        if(!a.update(input,0,8192,0))throw new AssertionError("empty");
        System.out.println("PASS coverage");
    }
}
