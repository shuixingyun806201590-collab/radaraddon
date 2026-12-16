package com.yourname.radaraddon.campaign;

import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** Compare the new negative filter with the original exhaustive ownership lookup on synthetic city data. */
public class FixtureChecks {
    static boolean reference(CampaignCityData d, long pos, boolean[] undo, int skip) {
        for (int i=0; i<d.state.length; i++)
            if (i!=skip && (d.state[i]==3 || d.state[i]==4) && !undo[i] && d.fixtures[i].contains(pos)) return true;
        return false;
    }
    public static void main(String[] args) {
        Random r = new Random(61262);
        var data = new CampaignCityData();
        int count=data.state.length;
        long[][] models = new long[count][];
        boolean[] undo = new boolean[count];
        for (int k=0;k<count;k++) {
            long[] m = models[k] = new long[113];
            for (int j=0;j<m.length;j++) m[j]=BlockPos.asLong(k*2000-64000+r.nextInt(700),r.nextInt(384)-64,r.nextInt(1000)-500);
            m[0]=BlockPos.asLong(-1234,75,-151);
            data.state[k]=4;
            data.fixtures(k,m);
        }
        int checks=0;
        for(int pass=0;pass<4;pass++) {
            if (pass==1) data=CampaignCityData.load(data.save(new CompoundTag()));
            for(int i=0;i<count;i++) {
                if(pass==2 && i%3==1)data.fixtures(i,models[(i+1)%count]);
                if(pass==3) {data.state[i]=i%6;undo[i]=i%7==0;}
            }
            for(int t=0;t<100000;t++){
                long pos = t%3==0 ? r.nextLong() : models[r.nextInt(count)][r.nextInt(113)];
                int skip = r.nextInt(count+1)-1;
                if(data.fixture(pos,undo,skip)!=reference(data,pos,undo,skip))throw new AssertionError("position "+pos);
                checks++;
            }
        }
        System.out.println("PASS fixture filter checks="+checks+" slots="+count);
    }
}
