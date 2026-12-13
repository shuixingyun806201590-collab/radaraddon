package com.yourname.radaraddon.client.perf;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;

public final class FrameTailCheck {
    public static void main(String[] args) throws Exception {
        var tail = new FrameTail();
        var random = new Random(70);
        for (int n : new int[]{1, 99, 128, 150, 1200, 12849, 12850}) {
            tail.reset(true);
            long[] values = new long[n];
            for(int i=0;i<n;i++) tail.record(values[i]=random.nextInt(80_000_000)+1);
            Arrays.sort(values);
            int k=Math.max(1,(int)Math.round(n*0.01));
            double expected=k>128?-1:k*1e9/Arrays.stream(values,n-k,n).sum();
            assert tail.low()==expected;
        }
        tail.reset(true);
        tail.record(14_285_714);
        assert tail.misses()==0;
        tail.record(14_285_715);
        assert tail.misses()==1;
        tail.reset(true);
        tail.record(600_000_000);
        tail.reset(false);
        tail.record(400_000_000);
        assert tail.minimum()==2;
        tail.record(600_000_000);
        tail.reset(true);
        tail.record(400_000_000);
        assert tail.minimum()==-1;
        AtlasBudget.frame(true);
        AtlasBudget.begin(5);
        AtlasBudget.begin(10);
        assert AtlasBudget.end(30)==0;
        assert AtlasBudget.end(400_005)==400_000;
        assert !AtlasBudget.exhaustedAt(1_000_000);
        AtlasBudget.begin(2_000_000);
        assert !AtlasBudget.exhaustedAt(2_449_999);
        assert AtlasBudget.exhaustedAt(2_450_000);
        AtlasBudget.frame(false);
        AtlasBudget.begin(1);
        assert !AtlasBudget.exhaustedAt(3_000_000);
        AtlasBudget.frame(true);
        AtlasBudget.begin(5);
        assert !AtlasBudget.exhaustedAt(100);
        tail.reset(true);
        var lines=Files.readAllLines(Path.of(args[0]));
        for(String line:lines.subList(1,lines.size()))
            tail.record(Math.round(Double.parseDouble(line.split(",",3)[1])*1e6));
        System.out.printf("low1 %.2f minSecond %.2f below70 %d%n",tail.low(),tail.minimum(),tail.misses());
    }
}
