package com.yourname.radaraddon.audio;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/** Decode the shipped samples through the same resolver and downmixer used by the client. */
public final class FrontAudioChecks {
    public static void main(String[] args) throws Exception {
        Path root=Path.of("src/main/resources/assets");
        var catalog=new RadarSoundCatalog((ns,path)->Files.newInputStream(root.resolve(ns).resolve(path)),new Random(0));
        for(String key:new String[]{"incoming","impact","debris","flak","flyby","distant"}){
            var clip=catalog.load("front."+key,false);
            int peak=0;
            for(short v:clip.samples())peak=Math.max(peak,Math.abs((int)v));
            if(peak==0||clip.samples().length==0||clip.range()<100||catalog.load("front."+key,false).samples()!=clip.samples())
                throw new AssertionError(key);
            System.out.println(key+" samples="+clip.samples().length+" peak="+peak+" range="+clip.range());
        }
    }
}
