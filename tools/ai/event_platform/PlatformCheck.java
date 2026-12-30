package com.yourname.radaraddon.eventplatform;
import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
public class PlatformCheck{
    public static void main(String[] args) throws Exception {
        URL[] urls=Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator)).map(s->{
            try{return new File(s).toURI().toURL();}catch(Exception ex){throw new IllegalStateException(ex);}
        }).toArray(URL[]::new);
        if (args.length == 0) throw new AssertionError("No server types");
        var parent = Thread.currentThread().getContextClassLoader();
        try(var only=new URLClassLoader(urls,ClassLoader.getPlatformClassLoader()){
            public Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException{
                if(name.startsWith("net.minecraft.client.") || name.startsWith("net.minecraftforge.client.event.")
                        ||name.startsWith("com.yourname.radaraddon.") && name.contains(".client."))throw new AssertionError(name);
                return super.loadClass(name,resolve);
            }
        }){
            Thread.currentThread().setContextClassLoader(only);
            for(String n:args){
                // The legacy channel needs a transformed event bus to register. Resolve its descriptors only.
                boolean initialize = !n.equals("eventveh.net.EventVehNetwork") && !n.equals("eventplatform.EventNetwork");
                var k=Class.forName("com.yourname.radaraddon."+n,initialize,only);
                k.getDeclaredMethods();
                k.getDeclaredConstructors();
                k.getDeclaredFields();
                System.out.println("server signatures OK "+n);
            }
        } finally {
            Thread.currentThread().setContextClassLoader(parent);
        }
        FriendlyByteBuf buf=new FriendlyByteBuf(Unpooled.buffer());
        var t=new net.minecraft.nbt.CompoundTag();
        t.putString("type","banner");
        t.putString("team","red");
        t.putString("kind","long");
        var wire=new EventRequest("air_place",t);
        EventRequest.encode(wire,buf);
        if(!wire.equals(EventRequest.decode(buf)))throw new AssertionError();
        EventUpdate.encode(new EventUpdate("panel",t),buf);
        if(!t.equals(EventUpdate.decode(buf).data()))throw new AssertionError();
        buf.release();
        System.out.println("PASS command and NBT roundtrips");
    }
}
