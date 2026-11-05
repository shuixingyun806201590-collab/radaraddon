package com.yourname.radaraddon.munitions.kg;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;

/** The same exported geometry drives both picking and collision, clipped to each reserved cell. */
public final class KgBayShapes {
    private KgBayShapes() {}
    private static final Map<KgBombType, JsonArray> DATA = new EnumMap<>(KgBombType.class);
    private static final Map<String,VoxelShape> CACHE = new HashMap<>();
    private static JsonArray data(KgBombType t) {
        return DATA.computeIfAbsent(t, k -> {
            try (InputStream in=KgBayShapes.class.getResourceAsStream("/assets/radaraddon/kg_bay_shapes/"+k.id+".json")) {
                if (in==null) throw new IllegalStateException("Missing bay geometry "+k.id);
                return JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonArray();
            } catch (IOException e) { throw new IllegalStateException("Cannot read bay geometry "+k.id,e); }
        });
    }
    public static synchronized VoxelShape shape(BlockState state,int part,boolean collision,CollisionContext context) {
        if (collision && context instanceof EntityCollisionContext ec && (ec.getEntity() instanceof KgBombtansheEntity
                || ec.getEntity() instanceof KgFireBombtansheEntity || ec.getEntity() instanceof KgClusterBombtansheEntity)) return Shapes.empty();
        KgBombType type=state.getValue(KgBayBlock.BOMB_TYPE);
        int ammo=state.getValue(KgBayBlock.AMMO); Direction face=state.getValue(KgBayBlock.FACING);
        String key=type.id+":"+face+":"+ammo+":"+part+":"+collision;
        return CACHE.computeIfAbsent(key,k->make(type,face,ammo,part,collision));
    }
    private static VoxelShape make(KgBombType type,Direction face,int ammo,int part,boolean collision) {
        int y=part/24,r=part/6%4,b=part%6;
        Direction right=face.getClockWise(),back=face.getOpposite();
        double cellX=right.getStepX()*r+back.getStepX()*b,cellZ=right.getStepZ()*r+back.getStepZ()*b;
        VoxelShape result=Shapes.empty();
        for (JsonElement element:data(type)) {
            JsonObject e=element.getAsJsonObject(); int slot=e.get("slot").getAsInt(),kind=e.get("kind").getAsInt();
            boolean empty=slot>=0 && slot<KgDrop.firstLoaded(ammo);
            if (kind==1 && (collision || empty)) continue;
            double[] lo=new double[3],hi=new double[3];
            for(int j=0;j<3;j++){lo[j]=e.getAsJsonArray("min").get(j).getAsDouble();hi[j]=e.getAsJsonArray("max").get(j).getAsDouble();}
            if(empty && (kind==2 || kind==3)) {
                double sign=slot%2==0?-1:1;
                if(kind==2){lo[2]+=sign*.88;hi[2]+=sign*.88;}
                else {double pivot=sign*1.79,scale=(1.79-.70-.88)/(1.79-.70);lo[2]=pivot+(lo[2]-pivot)*scale;hi[2]=pivot+(hi[2]-pivot)*scale;}
            }
            double minX=Double.POSITIVE_INFINITY,minZ=minX,maxX=Double.NEGATIVE_INFINITY,maxZ=maxX;
            for(double x:new double[]{lo[0],hi[0]}) for(double z:new double[]{lo[2],hi[2]}) {
                double wx=.5+right.getStepX()*(1.5-z)+back.getStepX()*(2.5+x)-cellX;
                double wz=.5+right.getStepZ()*(1.5-z)+back.getStepZ()*(2.5+x)-cellZ;
                minX=Math.min(minX,wx);maxX=Math.max(maxX,wx);minZ=Math.min(minZ,wz);maxZ=Math.max(maxZ,wz);
            }
            minX=Math.max(0,minX);maxX=Math.min(1,maxX);minZ=Math.max(0,minZ);maxZ=Math.min(1,maxZ);
            double minY=Math.max(0,lo[1]-y),maxY=Math.min(1,hi[1]-y);
            if(maxX>minX && maxY>minY && maxZ>minZ) result=Shapes.or(result,Shapes.box(minX,minY,minZ,maxX,maxY,maxZ));
        }
        return result.optimize();
    }
}
