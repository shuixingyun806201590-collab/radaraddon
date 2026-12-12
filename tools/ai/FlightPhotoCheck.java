package com.yourname.radaraddon.testflight.craft.client;

/** Run with assertions enabled alongside FlightPhotoMotion. */
public final class FlightPhotoCheck {
    public static void main(String[] args) {
        FlightPhotoMotion p = new FlightPhotoMotion();
        long ms = 1_000_000L, start = 6000 * ms;
        assert !p.input(true,true,start);
        assert !p.input(false,false,start+1499*ms);
        assert p.selected;
        start += 1499*ms;
        double last = 0;
        for (int i=0;i<=420;i++) {
            double amount = p.blend(start+i*ms);
            assert amount >= last && amount <= 1;
            last=amount;
        }
        assert last==1;
        p.scroll(.25,start+450*ms);
        p.scroll(.5,start+460*ms);
        assert p.zoom(start+470*ms)==1;
        p.scroll(.25,start+480*ms);
        assert p.zoom(start+490*ms)>1;
        p.scroll(100,start+500*ms);
        p.scroll(Double.NaN,start+501*ms);
        for(int i=502;i<4000;i+=16)p.zoom(start+i*ms);
        double angle=p.fov(90,start+4000*ms);
        assert Math.abs(Math.tan(Math.toRadians(angle/2))-.25)<1e-9;
        start+=5000*ms;
        assert !p.input(true,false,start);
        assert !p.selected && p.blend(start)==1;
        double partial=p.blend(start+160*ms);
        assert !p.input(true,false,start+160*ms);
        assert p.selected && p.blend(start+160*ms)==partial;
        p.reset();
        assert !p.selected && p.zoom(start)==1;
        for(int frame=1;frame<=100;frame++){
            p.reset();
            int count=0;
            for(int i=0;i<3000;i+=frame)
                if(p.input(true,true,start+i*ms))count++;
            assert count==1 && !p.input(false,false,start+3000*ms) && !p.selected;
        }
        p.reset();
        assert !p.input(true,true,start);
        assert p.input(false,false,start+1500*ms) && !p.selected;
        assert !p.input(true,true,start+1600*ms);
        p.reset();
        assert !p.input(false,false,start+3200*ms) && !p.selected;
        System.out.println("PASS short tap, hold boundary, 100 polling intervals, focus reset, reverse transition, zoom clamp and perspective");
    }
}
