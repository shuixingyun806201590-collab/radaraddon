package com.yourname.radaraddon.weather;

/** Fixed memory and shader work. The same ordered snapshot is sent to every player in a dimension. */
public final class WeatherTimeline {
    public static final int LIMIT=8;
    private final WeatherImpulse[] entries=new WeatherImpulse[LIMIT];
    private static final WeatherImpulse[] EMPTY=new WeatherImpulse[0];
    private volatile WeatherImpulse[] published=EMPTY;
    private int size;
    private long nextId=1;
    public int size(){return published.length;}
    public WeatherImpulse get(int index){if(index<0||index>=size)throw new IndexOutOfBoundsException(index);return entries[index];}
    public void clear(){java.util.Arrays.fill(entries,null);size=0;published=EMPTY;}
    public void expire(long tick){
        int write=0;
        for(int i=0;i<size;i++)if(entries[i].alive(tick))entries[write++]=entries[i];
        java.util.Arrays.fill(entries,write,size,null);size=write;publish();
    }
    public void add(long tick,double x,double y,double z,float power){
        expire(tick);
        float strength=(float)Math.max(.5,Math.min(1.5,Math.sqrt(Math.max(1,power)/36.)));
        WeatherImpulse impulse=new WeatherImpulse(nextId++,tick,x,y,z,1800*strength,strength);
        if(size==LIMIT){System.arraycopy(entries,1,entries,0,LIMIT-1);size--;}
        entries[size++]=impulse;publish();
    }
    private void publish(){published=size==0?EMPTY:java.util.Arrays.copyOf(entries,size);}
    public WeatherImpulse[] snapshot(){return java.util.Arrays.copyOf(entries,size);}
    public void replace(WeatherImpulse[] snapshot){
        if(snapshot.length>LIMIT)throw new IllegalArgumentException("Too many weather impulses");
        clear();System.arraycopy(snapshot,0,entries,0,snapshot.length);size=snapshot.length;publish();
    }
    public void sample(long tick,double partial,double x,double y,double z,WeatherImpulseSample out){
        out.reset();WeatherImpulse[] stable=published;for(WeatherImpulse event:stable)out.add(event,tick,partial,x,y,z);out.finish();
    }
}
