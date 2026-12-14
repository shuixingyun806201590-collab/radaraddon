package com.yourname.radaraddon.client.perf;

public class UploadTunerCheck {
    private static int feed(UploadTuner.Lane lane, int n, int base, int trial) {
        int used = 0;
        for (int i = 0; i < n; i++) {
            boolean fast = lane.choose();
            if (fast) used++;
            int bytes = (i % 3 == 0) ? 1536 : 1024;
            lane.record(fast, bytes, i%103==7 ? 100_000_000L : (long)bytes*(fast ? trial : base));
        }
        return used;
    }
    public static void main(String[] args) {
        var spikes = new UploadTuner();
        var lane = spikes.lane(65536);
        for(int i=0;i<18;i++){
            boolean fast=lane.choose();
            lane.record(fast,65536,fast ? 11000 : i==2 || i==10 ? 9000000 : 10000);
        }
        assert spikes.selectedMask()!=0;
        var tuner = new UploadTuner();
        var small = tuner.lane(1024);
        var large = tuner.lane(5<<20);
        assert small != large && small == tuner.lane(2047);
        assert tuner.lane(64)!=tuner.lane(128);
        assert tuner.lane(Integer.MAX_VALUE)!=null;
        assert feed(small,18,100,65)==9;
        assert feed(small,610,100,65)==600;
        assert feed(large,18,100,180)==9;
        assert feed(large,610,100,180)==10;
        assert tuner.selectedMask()==16;
        assert feed(small,610,100,220)<35;
        assert feed(large,610,100,50)>240;
        var tie=tuner.lane(8192);
        assert feed(tie,628,100,95)==19;
        for(int i=0;i<3;i++)large.unavailable();
        for(int i=0;i<90;i++){assert !large.choose();large.record(false,1024,100);}
        assert large.choose();
        assert ClientCapacity.page(4,15360)==2<<20;
        assert ClientCapacity.page(16,3072)==2<<20;
        assert ClientCapacity.page(16,6144)==4<<20;
        assert ClientCapacity.page(32,15360)==8<<20;
        assert !ClientCapacity.pressure(false,810,1000);
        assert ClientCapacity.pressure(false,880,1000);
        assert ClientCapacity.pressure(true,810,1000);
        assert !ClientCapacity.pressure(true,750,1000);
        System.out.println("PASS size, learning, switching, outliers, cooldown, memory");
    }
}
