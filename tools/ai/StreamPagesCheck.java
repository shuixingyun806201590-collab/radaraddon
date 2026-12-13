package com.yourname.radaraddon.client.perf;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public class StreamPagesCheck {
    public static void main(String[] args) throws Exception {
        var pages = new StreamPages();
        int size = 4_624_128;
        for(int i=0;i<2;i++) pages.record(0,size,0,9_000_000);
        assert pages.mask()==0;
        pages.record(0,size,0,400_000);
        for(int i=0;i<2;i++) pages.record(0,size,0,9_000_000);
        assert pages.mask()==0;
        pages.record(0,size,0,9_000_000);
        assert pages.parked(0,30_008_999_999L);
        assert !pages.parked(0,30_009_000_000L);
        pages.record(0,size,0,400_000);
        assert pages.mask()==0;
        for(int i=0;i<4;i++) pages.record(2,8192,0,10_000_000);
        assert pages.mask()==0;
        var lines=Files.readAllLines(Path.of(args[0]));
        var header=Arrays.asList(lines.get(0).split(","));
        int b=header.indexOf("quad_stream_bytes"),t=header.indexOf("quad_stream_ns");
        int n=0,first=-1;
        // Observed order only. No timing is assigned to hypothetical replacement draws.
        for(String line:lines.subList(1,lines.size())) {
            String[] row=line.split(",");
            if(Integer.parseInt(row[b])!=size)continue;
            long time=Long.parseLong(row[t]);
            pages.record(n%4,size,0,time);
            n++;
            if(first<0 && pages.mask()==3)first=n;
        }
        System.out.printf("observations=%d firstPair=%d finalMask=%d%n",n,first,pages.mask());
        assert n==778 && first>0 && first<=20 && pages.mask()==3;
    }
}
