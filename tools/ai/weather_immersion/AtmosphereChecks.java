package com.yourname.radaraddon.weather.client;

/** Standalone check against the production coefficients, no client or mock renderer required. */
public final class AtmosphereChecks {
    private static void check(boolean pass) {
        if (!pass) throw new AssertionError();
    }
    private static void close(float value, float expected) {
        check(Math.abs(value - expected) < .0001f);
    }
    public static void main(String[] args) {
        AtmosphereMixer m = new AtmosphereMixer();
        float[][] anchors = {{.2f,90,180,178,184,190,.72f,.86f},{.5f,48,128,124,139,153,.56f,.75f},
                             {.9f,30,100,88,105,124,.43f,.65f}};
        for (float[] a : anchors) {
            m.set(a[0],0,0,1,0,0);
            close(m.near,a[1]); close(m.far,a[2]);
            close(m.red*255,a[3]); close(m.green*255,a[4]); close(m.blue*255,a[5]);
            close(m.saturation,a[6]); close(m.brightness,a[7]);
            m.set(a[0],0,0,1,1,0);
            check(m.far > a[2] && m.rainWeight < 1);
            m.set(a[0],0,0,1,0,1);
            // The rain pass retains its own range; ash uses its own optical depth.
            close(m.fogEnd(512,0),a[2]); close(m.fogStart(400,a[2],0),a[1]);
            close(m.fogStart(400,m.fogEnd(512,1),1),8);
            close(m.ashWeight,1); close(m.sunWeight,1);
            check(m.red > m.blue && m.brightness < a[7]);
        }
        m.set(.2f,0,0,1,0,.001f);
        check(m.far > 179 && m.near > 89);
        m.set(0,1,1,0,0,0);
        close(m.weight,0); close(m.fogEnd(320,0),320); close(m.brightness,1);
        m.set(0,0,0,1,0,1);
        float limit = m.fogEnd(320,1);
        close(m.fogStart(200,limit,1),8);
        close((limit-8)*.5f, (float)Math.sqrt(Math.log(2))*105f);
        close(m.red,.438f); close(m.green,.389f); close(m.blue,.320f);
        m.set(0,0,0,0,0,1);
        close(m.red,.100f); close(m.green,.087f); close(m.blue,.078f);
        for (float rain : new float[]{0,.2f,.5f,1}) {
            m.set(rain,0,0,0,0,1);
            check(m.red > .05 && m.green > .045 && m.blue > .04);
            check(m.red < .14 && m.green < .14 && m.blue < .14);
        }
        m.set(1,1,1,1,0,0);
        check(m.near > 25 && m.near < 50 && m.far > 80 && m.blue > m.green && m.green > m.red);
        check(m.fogEnd(48,0)==48 && m.fogEnd(160,0)>80);
        int samples = 0;
        for (int ash=0; ash<=10; ash++) for(int roof=0; roof<=2; roof++) {
            float last = 512, lastWeight = 0, lastRed = 0;
            for (int i=0; i<=10000; i++) {
                float h=ash*.1f;
                m.set(i/10000f,.6f,.8f,.7f,roof*.5f,h);
                float end = m.fogEnd(512,h);
                check(end > 0 && end <= last+.0002f && (i == 0 || end > last-2));
                check(m.fogStart(380,end,h) < end && m.fogEnd(4,h) <= 4);
                check(m.weight >= 0 && m.weight <= 1 && m.rainWeight <= m.weight+.00001f);
                check(i == 0 || Math.abs(m.red*m.weight-lastRed) < .002f && Math.abs(m.weight-lastWeight)<.002f);
                last = end; lastWeight = m.weight; lastRed = m.red*m.weight; samples++;
            }
        }
        System.out.println("PASS rain, ash, shelter, close fog and continuous transitions, samples=" + samples);
    }
}
