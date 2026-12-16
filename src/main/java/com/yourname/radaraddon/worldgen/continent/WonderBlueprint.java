package com.yourname.radaraddon.worldgen.continent;

import java.io.DataInputStream;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** Immutable Y-major templates baked by tools/ai/wonders58/structures. Zero is untouched air. */
final class WonderBlueprint {
    private final int rx,rz,high;
    private final List<String> keys;
    private final byte[] body;

    private static final class Library {
        static final WonderBlueprint[] MODELS={null,load(1),load(2),load(3),load(4)};
    }
    static WonderBlueprint get(int kind){return Library.MODELS[kind];}
    int radiusX(){return rx;}
    int radiusZ(){return rz;}
    int height(){return high;}
    Iterable<String> palette(){return keys;}
    String block(int x,int y,int z){
        if(x< -rx||x>rx||z< -rz||z>rz||y< -3||y>high)return null;
        int id=body[((z+rz)*(2*rx+1)+x+rx)*(high+4)+y+3]&255;
        return id==0?null:keys.get(id-1);
    }
    private static WonderBlueprint load(int kind){
        String path="/data/radaraddon/wonders58/"+kind+".bin.gz";
        try(var stream=WonderBlueprint.class.getResourceAsStream(path)){
            if(stream==null)throw new IOException("Missing template");
            try(var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)))){
                return new WonderBlueprint(in);
            }
        }catch(IOException e){throw new IllegalStateException("Invalid wonder template "+path,e);}
    }
    private WonderBlueprint(DataInputStream in)throws IOException{
        rx=in.readUnsignedShort();rz=in.readUnsignedShort();high=in.readUnsignedShort();
        int n=in.readUnsignedShort();
        if(rx>47||rz>32||high>100||n==0||n>255)throw new IOException("Bad dimensions or palette");
        String[] names=new String[n];
        for(int i=0;i<n;i++)names[i]=in.readUTF();
        keys=List.of(names);
        body=new byte[(rx*2+1)*(rz*2+1)*(high+4)];
        in.readFully(body);
        for(byte b:body)if((b&255)>n)throw new IOException("Unknown template material");
        if(in.read()!=-1)throw new IOException("Unexpected bytes following template");
    }
}