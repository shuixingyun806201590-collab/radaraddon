package com.yourname.radaraddon.client;
import com.google.gson.*;
import java.nio.file.*;

/** Runs the verbatim production partition methods on the unchanged shipped green model. */
public final class ModelPartitionTest {
    static int assertions;
    static void yes(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception {
        JsonObject source=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
        String before=source.toString();JsonArray[] parts=RcwsLegacyPartsExtract.legacyParts(source);
        yes(parts!=null,"real shipped model loads");
        yes(parts[0].size()==5&&parts[1].size()==29&&parts[2].size()==23,"all original base/support/gun elements preserved");
        yes(before.equals(source.toString()),"original model source is never mutated");
        JsonArray all=source.getAsJsonArray("elements");int index=0;
        for(JsonArray group:parts)for(JsonElement part:group){
            JsonObject expected=all.get(index++).getAsJsonObject().deepCopy();
            for(var face:expected.getAsJsonObject("faces").entrySet())face.getValue().getAsJsonObject().addProperty("texture","#0");
            yes(expected.equals(part),"element "+(index-1)+" retains original geometry/rotation/UV");
        }
        yes(index==57,"no missing or duplicate original cube");
        JsonObject duplicated=source.deepCopy();duplicated.getAsJsonArray("groups").get(1).getAsJsonObject().getAsJsonArray("children").add(34);
        yes(RcwsLegacyPartsExtract.legacyParts(duplicated)==null,"duplicate element rejects incomplete rendering state");
        JsonObject omitted=source.deepCopy();omitted.getAsJsonArray("groups").get(1).getAsJsonObject().getAsJsonArray("children").remove(0);
        yes(RcwsLegacyPartsExtract.legacyParts(omitted)==null,"missing element rejects incomplete rendering state");
        yes(RcwsLegacyPartsExtract.legacyParts(null)==null,"absent resource is handled");
        System.out.println("PASS legacy model "+assertions+" assertions; exact production methods with actual Gson and shipped model; OpenGL baking not simulated");
    }
}
