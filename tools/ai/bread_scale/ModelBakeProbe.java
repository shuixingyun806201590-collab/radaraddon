import com.google.gson.*;
import com.mojang.math.Transformation;
import com.yourname.radaraddon.client.model.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;
import net.minecraft.client.renderer.block.model.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.model.*;
import net.minecraftforge.client.model.geometry.*;
import org.joml.Vector3f;

/** Headless resource/bake probe. Uses a dummy atlas only; never boots a world or uploads GL data. */
public class ModelBakeProbe {
    static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    static void field(Object o,String key,Object value) throws Exception {
        var f=o.getClass().getDeclaredField(key);f.setAccessible(true);f.set(o,value);
    }
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var config=com.electronwill.nightconfig.core.CommentedConfig.inMemory();
        var specField=net.minecraftforge.common.ForgeConfig.class.getDeclaredField("clientSpec");specField.setAccessible(true);
        var spec=(net.minecraftforge.common.ForgeConfigSpec)specField.get(null);
        spec.correct(config);spec.setConfig(config);
        var uf=sun.misc.Unsafe.class.getDeclaredField("theUnsafe");uf.setAccessible(true);
        var unsafe=(sun.misc.Unsafe)uf.get(null);
        var contents=(SpriteContents)unsafe.allocateInstance(SpriteContents.class);
        field(contents,"width",16);field(contents,"height",16);
        var sprite=(TextureAtlasSprite)unsafe.allocateInstance(TextureAtlasSprite.class);
        field(sprite,"contents",contents);field(sprite,"u1",1f);field(sprite,"v1",1f);
        var loader=new MountedOrdnanceLoader();
        var gson=ExtendedBlockModelDeserializer.INSTANCE.newBuilder()
                .registerTypeAdapter(MountedOrdnanceGeometry.class,(JsonDeserializer<MountedOrdnanceGeometry>)
                    (json,type,context)->loader.read(json.getAsJsonObject(),context)).create();
        var add=MountedOrdnanceGeometry.class.getDeclaredMethod("addQuads",IGeometryBakingContext.class,
                IModelBuilder.class,ModelBaker.class,Function.class,ModelState.class,ResourceLocation.class);
        add.setAccessible(true);
        var report=JsonParser.parseString(Files.readString(Path.of("docs/ai/reference/bread-mounted-scale.json"))).getAsJsonObject();
        int count=0,quads=0;
        for(var value:report.getAsJsonArray("models")) {
            String path=value.getAsJsonObject().get("path").getAsString();
            var json=JsonParser.parseString(Files.readString(Path.of(path))).getAsJsonObject();
            var geometry=gson.fromJson(json,MountedOrdnanceGeometry.class);
            var plain=json.deepCopy();plain.remove("loader");plain.remove("scale_parts");
            var parent=BlockModel.fromString(plain.toString());
            String parentKey="radaraddon:custom/"+Path.of(path).getFileName().toString().replace(".json","");
            BlockModel child=null;
            try(var files=Files.walk(Path.of("src/main/resources/assets/radaraddon/models/item"),1)) {
                for(var p:files.filter(p->p.toString().endsWith(".json")).toList()) {
                    var j=JsonParser.parseString(Files.readString(p).replace("\uFEFF","")).getAsJsonObject();
                    if(j.has("parent")&&j.get("parent").getAsString().equals(parentKey)) {child=BlockModel.fromString(j.toString());break;}
                }
            }
            if(child==null) try(var files=Files.walk(Path.of("src/main/resources/assets/radaraddon/models/block"),1)) {
                for(var p:files.filter(p->p.toString().endsWith(".json")).toList()) {
                    var j=JsonParser.parseString(Files.readString(p).replace("\uFEFF","")).getAsJsonObject();
                    if(j.has("parent")&&j.get("parent").getAsString().equals(parentKey)) {child=BlockModel.fromString(j.toString());break;}
                }
            }
            check(child!=null,path+" child missing");child.parent=parent;
            Transformation[] transforms=new Transformation[parent.getElements().size()];
            for(var p:json.getAsJsonArray("scale_parts")) for(var idx:p.getAsJsonObject().getAsJsonArray("elements"))
                transforms[idx.getAsInt()]=gson.fromJson(p.getAsJsonObject().get("transform"),Transformation.class);
            for(var rotation:BlockModelRotation.values()) {
                var result=new ArrayList<BakedQuad>();
                Function<Material,TextureAtlasSprite> textures=material->{
                    check(!material.texture().getPath().equals("missingno"),path+" missing inherited texture");return sprite;};
                add.invoke(geometry,child.customData,IModelBuilder.collecting(result),null,textures,rotation,new ResourceLocation("radaraddon","probe"));
                int qi=0;
                for(int ei=0;ei<parent.getElements().size();ei++) {
                    var element=parent.getElements().get(ei);
                    for(var face:element.faces.entrySet()) {
                        var actual=result.get(qi++);
                        var before=BlockModel.bakeFace(element,face.getValue(),sprite,face.getKey(),rotation,new ResourceLocation("radaraddon","probe"));
                        var orientation=rotation.getRotation().applyOrigin(new Vector3f(.5f,.5f,.5f));
                        var matrix=transforms[ei]==null?Transformation.identity():orientation.compose(transforms[ei]).compose(orientation.inverse());
                        int[] a=actual.getVertices(),b=before.getVertices();int stride=a.length/4;
                        for(int vertex=0;vertex<4;vertex++) {
                            int at=vertex*stride;
                            Vector3f expected=new Vector3f(Float.intBitsToFloat(b[at]),Float.intBitsToFloat(b[at+1]),Float.intBitsToFloat(b[at+2]));
                            matrix.getMatrix().transformPosition(expected);
                            Vector3f got=new Vector3f(Float.intBitsToFloat(a[at]),Float.intBitsToFloat(a[at+1]),Float.intBitsToFloat(a[at+2]));
                            check(got.isFinite()&&got.distance(expected)<.00003,path+" incorrect rotated geometry");
                            check(a[at+4]==b[at+4]&&a[at+5]==b[at+5],path+" UV changed");
                        }
                        if(transforms[ei]==null)check(Arrays.equals(a,before.getVertices()),path+" rack changed");
                    }
                }
                check(qi==result.size(),path+" quad count");quads+=qi;count++;
            }
            var bad=json.deepCopy();var first=bad.getAsJsonArray("scale_parts").get(0).getAsJsonObject().getAsJsonArray("elements");first.add(first.get(0));
            boolean rejected=false;try{gson.fromJson(bad,MountedOrdnanceGeometry.class);}catch(JsonParseException ex){rejected=true;}
            check(rejected,path+" duplicate transform accepted");
        }
        System.out.println("PASS: "+count+" oriented model bakes; "+quads+" quads; inherited textures, UVs, unchanged racks and invalid-index rejection.");
    }
}
