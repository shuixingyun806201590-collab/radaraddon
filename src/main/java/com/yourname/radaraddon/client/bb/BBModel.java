package com.yourname.radaraddon.client.bb;

import com.google.gson.JsonObject;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;

public class BBModel {
    public final BBMeta meta;
    public final List<BBTexture> textures = new LinkedList<>();
    public final LinkedList<BBObject> root;
    public final HashMap<String, BBObject> objects;
    public final HashMap<String, BBObject> objectsByName;
    public final List<BBAnimation> animations = new LinkedList<>();
    public final float textureWidth;
    public final float textureHeight;
    public final ResourceLocation id;

    public BBModel(JsonObject model, ResourceLocation identifier) {
        this.meta = new BBMeta(model.get("meta"));
        this.root = new LinkedList<>();
        this.objects = new HashMap<>();
        this.objectsByName = new HashMap<>();
        this.id = identifier;
        JsonObject resolution = model.get("resolution").getAsJsonObject();
        this.textureWidth = resolution.getAsJsonPrimitive("width").getAsFloat();
        this.textureHeight = resolution.getAsJsonPrimitive("height").getAsFloat();
        model.get("textures").getAsJsonArray().forEach(element -> {
            BBTexture texture = new BBTexture(element.getAsJsonObject(), identifier);
            this.textures.add(texture);
        });
        model.get("elements").getAsJsonArray().forEach(element -> {
            String type = element.getAsJsonObject().get("type").getAsString();
            if (type.equals("cube")) {
                BBObject object = new BBCube(element.getAsJsonObject(), this);
                this.objects.put(object.uuid, object);
                this.objectsByName.put(object.name, object);
            } else if (type.equals("mesh")) {
                BBObject object = new BBMesh(element.getAsJsonObject(), this);
                this.objects.put(object.uuid, object);
                this.objectsByName.put(object.name, object);
            } else {
                RadarAddonMod.LOGGER.warn("Unknown object type {}", type);
            }
        });
        model.get("outliner").getAsJsonArray().forEach(element -> {
            if (element.isJsonPrimitive()) {
                BBObject object = this.objects.get(element.getAsString());
                if (object != null) {
                    this.root.add(object);
                } else {
                    RadarAddonMod.LOGGER.warn("Object with uuid {} not found", element.getAsString());
                }
            } else {
                BBObject bone = new BBBone(element.getAsJsonObject(), this);
                this.root.add(bone);
                this.objects.put(bone.uuid, bone);
                this.objectsByName.put(bone.name, bone);
            }
        });
        if (model.has("animations")) {
            model.get("animations").getAsJsonArray().forEach(element -> {
                BBAnimation animation = new BBAnimation(element.getAsJsonObject());
                this.animations.add(animation);
            });
        }
    }

    public float getTextureWidth(BBTexture texture) {
        return this.meta.modelFormat.equals("free") ? (float) texture.uvWidth : this.textureWidth;
    }

    public float getTextureHeight(BBTexture texture) {
        return this.meta.modelFormat.equals("free") ? (float) texture.uvHeight : this.textureHeight;
    }

    public BBTexture getTexture(int id) {
        return id < this.textures.size() ? this.textures.get(id) : BBTexture.MISSING;
    }
}
