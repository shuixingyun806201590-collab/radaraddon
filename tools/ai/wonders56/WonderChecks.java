package com.yourname.radaraddon.worldgen.continent;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Run with saved guide paths. Compare generated density spans across chunk boundaries,
 * sample normal dispatch, assert valid anchors and log actual distribution per world. */
public final class WonderChecks {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static List<int[]> peaks(ContinentGuide g) {
        var layout=WonderLayout.forGuide(g);
        var points=new ArrayList<int[]>();
        int[] counts=new int[64];
        int wet=0,protectedColumns=0;
        double[] body=new double[6];
        var col=new WonderColumn();
        int size=WonderLayout.CELL;
        for(int x=Math.floorDiv((int)g.x0,size)*size;x<=g.x0+g.nx*g.cell;x+=size)
            for(int z=Math.floorDiv((int)g.z0,size)*size;z<=g.z0+g.nz*g.cell;z+=size){
                var site=layout.at(x+size/2,z+size/2,size/2);
                if(site==null)continue;
                counts[site.index()]++;
                int r=site.radius();
                int[] peak={site.x(),site.z(),0,site.index()};
                for(int a=-r;a<=r;a+=9)for(int b=-r;b<=r;b+=9){
                    int wx=site.x()+a,wz=site.z()+b;
                    check(layout.at(wx,wz,0)==site,"cell crossing");
                    boolean water=g.water(wx,wz,body);
                    col.sample(site,wx,wz,WonderLayout.bank(water,body));
                    if(water){
                        wet++;
                        if(body[0]<6){
                            protectedColumns++;
                            check(col.top<WonderColumn.FLOOR,"wet overlap");
                        }
                    }
                    if(col.top>peak[2]){peak[0]=wx;peak[1]=wz;peak[2]=col.top;}
                    check(col.top<=WonderColumn.CEILING,"world height");
                }
                if(peak[2]<120)throw new AssertionError(site.name()+" peak "+peak[2]);
                points.add(peak);
            }
        int types=0;
        for(int k:counts)if(k>0)types++;
        System.out.println("seed="+g.seed+" sites="+points.size()+" types="+types+" edges="+wet+
                " protected="+protectedColumns+" distribution="+Arrays.toString(counts));
        return points;
    }
    public static void main(String[] args)throws Exception{
        for(String file:args){
            try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(file))))){
                var g=ContinentGuide.read(in);
                var peaks=peaks(g);
                check(!peaks.isEmpty(),"no wonder sites");
            }
        }
    }
}
