package com.yourname.radaraddon.client.worldmap;

import com.yourname.radaraddon.ai.coordination.RadioMoves;
import com.yourname.radaraddon.client.RegionLink;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import java.util.*;
import static com.yourname.radaraddon.client.screen.RadarWorkstationUi.*;

/** Camera and map-only feedback. A probe never acquires an order or moves a unit. */
final class RadioMovement {
    private final WorldMapView view;
    private final Map<String,int[]> tracks=new HashMap<>();
    void sample(List<CompoundTag> rows){
        Set<String> seen=new HashSet<>();
        for(var u:rows){
            if(u.getInt("type")<4)continue;
            String key=u.getString("key");seen.add(key);
            int[] line=tracks.getOrDefault(key,new int[0]);
            int a=(int)Math.floor(u.getDouble("x")),b=(int)Math.floor(u.getDouble("z"));
            if(line.length>0){
                double dist=Math.hypot(line[line.length-2]-a,line[line.length-1]-b);
                if(dist<2)continue;
                if(dist>256)line=new int[0];
            }
            int[] next=Arrays.copyOfRange(line,Math.max(0,line.length-46),line.length+2);
            next[next.length-2]=a;next[next.length-1]=b;
            tracks.put(key,next);
        }
        tracks.keySet().retainAll(seen);
    }
    void paths(GuiGraphics g,CompoundTag u){
        if(u.getInt("type")>=4)trail(g,tracks.getOrDefault(u.getString("key"),new int[0]),MIL_PHOS_DIM);
        if(u.contains("heading")){
            int[] p=pixel(u.getDouble("x"),u.getDouble("z"));
            double angle=u.getDouble("heading"),dx=Math.cos(angle),dz=Math.sin(angle);
            int a=p[0]+(int)(25*dx),b=p[1]+(int)(25*dz);
            if(inside(p[0],p[1]) && inside(a,b)){
                RadioCopChrome.line(g,p[0],p[1],a,b,MIL_FRIEND);
                for(int side:new int[]{-1,1})RadioCopChrome.line(g,a,b,a+(int)(-6*dx+side*4*dz),b+(int)(-6*dz-side*4*dx),MIL_FRIEND);
            }
        }
        if(u.contains("road"))trail(g,u.getIntArray("road"),MIL_AMBER);
        if(u.contains("drive"))trail(g,u.getIntArray("drive"),MIL_FRIEND);
        if(u.contains("walk"))trail(g,u.getIntArray("walk"),MIL_FRIEND);
    }
    private int x,y,w,h,edgeTicks,hover,lastQuery=-100,dx,dz;
    private BlockPos cursor,anchor;
    private String probeKey="",dragKeys="";
    private List<Integer> counts=List.of();
    private boolean append;
    boolean follow,edge=true;
    RadioMovement(WorldMapView view){this.view=view;}
    int inset;
    void layout(int x,int y,int w,int h){
        this.x=x;this.y=y;this.w=w;this.h=h;cancel();
    }
    String keys(){return dragKeys;}
    boolean dragging(){return anchor!=null;}
    void cancel(){anchor=null;cursor=null;hover=edgeTicks=0;probeKey="";}
    void start(double a,double b,String keys,List<Integer> sizes,boolean shift){
        var pos=view.screenToWorld(a,b,x,y,w,h);
        if(pos==null)return;
        anchor=BlockPos.containing(pos);append=shift;counts=List.copyOf(sizes);dragKeys=keys;
        dx=dz=0;
    }
    private boolean inside(double a,double b){return a>=x && a<x+w-inset && b>=y && b<y+h-19;}
    private void vector(double a,double b){
        double vx=view.camX+(a-x-w*.5)/view.pxPerBlock-anchor.getX()-.5;
        double vz=view.camZ+(b-y-h*.5)/view.pxPerBlock-anchor.getZ()-.5;
        double scale=Math.max(1,Math.hypot(vx,vz)/180);
        dx=(int)Math.round(vx/scale);dz=(int)Math.round(vz/scale);
    }
    MapOrder finish(double a,double b,int mode){
        vector(a,b);
        var result=inside(a,b) && (dx!=0 || dz!=0)?new MapOrder(append?"lineAdd":"line",anchor,dragKeys+"|"+dx+"|"+dz+"|"+mode):null;
        cancel();return result;
    }
    void tick(int age,int a,int b,boolean free,List<CompoundTag> selected,RegionLink link,boolean preview){
        if(!free || dragging()){hover=edgeTicks=0;return;}
        if(follow && !selected.isEmpty()){
            double cx=0,cz=0;
            for(var u:selected){cx+=u.getDouble("x");cz+=u.getDouble("z");}
            view.center(view.camX+(cx/selected.size()+inset*.5/view.pxPerBlock-view.camX)*.27,view.camZ+(cz/selected.size()-view.camZ)*.27);
        }else if(edge && inside(a,b)){
            int ax=a<x+5?1:a>=x+w-inset-5?-1:0,ay=b<y+5?1:b>=y+h-24?-1:0;
            if(ax==0 && ay==0)edgeTicks=0;
            else if(++edgeTicks>=5){
                double step=Math.min(10,2+(edgeTicks-5)*.5);
                view.panPixels(step*ax,step*ay);
            }
        }else edgeTicks=0;
        if(!preview || !inside(a,b) || selected.isEmpty() || selected.get(0).getInt("type")>2){
            cursor=null;hover=0;return;
        }
        String key=selected.get(0).getString("key");
        BlockPos at=new BlockPos((int)Math.floor(view.camX+(a-x-w*.5)/view.pxPerBlock),0,
            (int)Math.floor(view.camZ+(b-y-h*.5)/view.pxPerBlock));
        if(!at.equals(cursor) || !probeKey.equals(key)){
            cursor=at;probeKey=key;hover=0;link.preview=new CompoundTag();
        }
        if(++hover>=5 && age-lastQuery>=10 && (hover<=15 || age-lastQuery>=40) && !link.busy()){
            link.probe(at,key);lastQuery=age;
        }
    }
    private int[] pixel(double a,double b){return view.worldToScreen(a,b,x,y,w,h);}
    private void text(GuiGraphics g,Font f,int a,int b,String label,int col){
        String s=f.plainSubstrByWidth(label,w-inset-12);
        int left=Math.max(x+5,Math.min(x+w-inset-f.width(s)-5,a+10)),top=Math.max(y+4,Math.min(y+h-32,b-20));
        g.fill(left-3,top-2,left+f.width(s)+3,top+11,0xf2101418);
        g.drawString(f,s,left,top,col,false);
    }
    void trail(GuiGraphics g,int[] nodes,int color){
        int[] last=null;
        for(int i=0;i+1<nodes.length;i+=2){
            int[] at=pixel(nodes[i]+.5,nodes[i+1]+.5);
            if(last!=null && Math.max(last[0],at[0])>=x && Math.min(last[0],at[0])<x+w
                && Math.max(last[1],at[1])>=y && Math.min(last[1],at[1])<y+h-19){
                double dx=(double)at[0]-last[0],dz=(double)at[1]-last[1];
                int steps=Math.min(w+h,Math.max(1,(int)Math.hypot(dx,dz)));
                for(int j=0;j<=steps;j++){
                    int px=(int)(last[0]+dx*j/steps),pz=(int)(last[1]+dz*j/steps);
                    if(inside(px,pz) && (color!=MIL_AMBER || j%7<3))g.fill(px,pz,px+2,pz+2,color);
                }
            }
            last=at;
        }
    }
    void draw(GuiGraphics g,Font f,int a,int b,RegionLink link,int number){
        if(dragging()){
            vector(a,b);
            var goals=RadioMoves.line(anchor.getX(),anchor.getZ(),dx,dz,counts);
            if(goals.isEmpty())return;
            int[] first=null,last=null;
            for(int j=0;j<goals.size();j++){
                var goal=goals.get(j);int size=counts.get(j);
                for(int i=0;i<size;i++){
                    int[] p=pixel(goal.slotX(i,size),goal.slotZ(i,size));
                    if(first==null)first=p;
                    if(last!=null)RadioCopChrome.line(g,last[0],last[1],p[0],p[1],MIL_PHOS_DIM);
                    g.fill(p[0]-2,p[1]-2,p[0]+3,p[1]+3,i==0?MIL_AMBER:MIL_PHOS);
                    last=p;
                }
            }
            int cx=(first[0]+last[0])/2,cy=(first[1]+last[1])/2;
            double n=Math.hypot(dx,dz);
            int tx=(int)Math.round(cx+dz*17/n),ty=(int)Math.round(cy-dx*17/n);
            RadioCopChrome.line(g,cx,cy,tx,ty,MIL_PHOS);
            for(int k:new int[]{-1,1})RadioCopChrome.line(g,tx,ty,tx+(int)((k*dx-dz)*5/n),ty+(int)((k*dz+dx)*5/n),MIL_PHOS);
            text(g,f,a,b,inside(a,b)?"松开部署  "+Math.round(Math.hypot(last[0]-first[0],last[1]-first[1])/view.pxPerBlock)+"m":"松开取消",MIL_AMBER);
        }else if(cursor!=null && number>0 && inside(a,b) && hover>=5){
            var t=link.preview;
            if(!probeKey.equals(t.getString("probe")) || cursor.getX()!=t.getInt("x") || cursor.getZ()!=t.getInt("z"))return;
            int[] nodes=t.getIntArray("path");
            boolean road=t.getBoolean("road");
            int col=nodes.length==0 || road?MIL_AMBER:MIL_PHOS;
            trail(g,nodes,col);
            text(g,f,a,b,"#"+number+"  "+(nodes.length==0?road?"无合适公路":"路径未确认":road?"公路规划":"步行预览"),col);
        }
    }
}
