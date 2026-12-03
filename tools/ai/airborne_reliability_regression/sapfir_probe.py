#!/usr/bin/env python3
"""Compile real Sapfir integration classes against explicit, narrow API fixtures.

This is NOT a Forge/GeckoLib binary ABI or game test. The API fixtures below cover
the public signatures used by the real new block, BE, model, renderer and client
registration. The production parent block, radar profile and creative-tab rules
are compiled as well. The production Aesa BE is source-checked for the extension
contract, but its world/VS implementation is not executed here.

Exit 0: checks pass and required art is present; exit 1: a regression fails;
exit 2: code/wiring checks pass, but the approved art is still BLOCKED.
No placeholder geometry/texture is created. All Java fixtures live in a temp dir.
An isolated real Git checkout with core.autocrlf=true checks the two exact-byte
runtime assets, including an unprotected negative control. Current Git settings
and the working tree are not changed.
"""

from __future__ import annotations

import argparse
import binascii
import hashlib
import json
import importlib.util
import os
import re
import struct
import subprocess
import tempfile
from pathlib import Path


PRODUCTION = (
    "block/AesaArrayBlock.java",
    "block/Sapfir23Block.java",
    "block/entity/Sapfir23BlockEntity.java",
    "client/Sapfir23Model.java",
    "client/Sapfir23Renderer.java",
    "client/Sapfir23ItemClient.java",
    "client/Sapfir23ItemRenderer.java",
    "item/Sapfir23BlockItem.java",
    "block/N001Block.java",
    "block/entity/N001BlockEntity.java",
    "client/N001Model.java",
    "client/N001Renderer.java",
    "client/N001ItemClient.java",
    "client/N001ItemRenderer.java",
    "item/N001BlockItem.java",
    "block/AirborneRadarHardware.java",
    "block/TieredAirborneRadarBlock.java",
    "block/entity/TieredAirborneRadarBlockEntity.java",
    "client/TieredAirborneRadarModels.java",
    "client/TieredAirborneRadarRenderer.java",
    "client/TieredAirborneRadarItemClient.java",
    "client/TieredAirborneRadarItemRenderer.java",
    "item/TieredAirborneRadarBlockItem.java",
    "radar/AirborneRadarProfile.java",
    "ctab/CreativeSubTab.java",
    "ctab/CreativeSubTabRules.java",
    "RadarAddonClientEvents.java",
)

# API fixtures deliberately contain no RF, world observation, VS transforms,
# actual Forge registries, Gecko bone animation, GPU drawing or packet code.
FIXTURES = {
    "org.jetbrains.annotations.Nullable": """
        package org.jetbrains.annotations;
        import java.lang.annotation.*;
        @Target({ElementType.METHOD,ElementType.PARAMETER,ElementType.TYPE_USE})
        public @interface Nullable {}""",
    "javax.annotation.Nullable": """
        package javax.annotation;
        import java.lang.annotation.*;
        @Target({ElementType.METHOD,ElementType.PARAMETER,ElementType.TYPE_USE})
        public @interface Nullable {}""",
    "net.minecraft.ChatFormatting": """
        package net.minecraft;
        public enum ChatFormatting { GRAY, DARK_GRAY }""",
    "net.minecraft.core.BlockPos": """
        package net.minecraft.core;
        public record BlockPos(int x,int y,int z) { public static final BlockPos ZERO=new BlockPos(0,0,0); }""",
    "net.minecraft.core.Direction": """
        package net.minecraft.core;
        public enum Direction {
            NORTH(180), EAST(270), SOUTH(0), WEST(90);
            private final float yaw;
            Direction(float yaw){this.yaw=yaw;}
            public float toYRot(){return yaw;}
        }""",
    "net.minecraft.network.chat.Component": """
        package net.minecraft.network.chat;
        import net.minecraft.ChatFormatting;
        public final class Component {
            public final String key;
            private Component(String key){this.key=key;}
            public static Component translatable(String key){return new Component(key);}
            public Component withStyle(ChatFormatting style){return this;}
        }""",
    "net.minecraft.resources.ResourceLocation": """
        package net.minecraft.resources;
        public record ResourceLocation(String namespace,String path) {
            @Override public String toString(){return namespace+":"+path;}
        }""",
    "net.minecraft.world.item.ItemStack": """
        package net.minecraft.world.item;
        public final class ItemStack {
            public static final ItemStack EMPTY=new ItemStack();
            private final Item item;
            public ItemStack(){item=null;}
            public ItemStack(Item item){this.item=item;}
            public Item getItem(){return item;}
        }""",
    "net.minecraft.world.item.TooltipFlag": """
        package net.minecraft.world.item;
        public interface TooltipFlag {}""",
    "net.minecraft.world.item.context.BlockPlaceContext": """
        package net.minecraft.world.item.context;
        import net.minecraft.core.Direction;
        public final class BlockPlaceContext {
            private final Direction facing;
            public BlockPlaceContext(Direction facing){this.facing=facing;}
            public Direction getHorizontalDirection(){return facing;}
        }""",
    "net.minecraft.world.level.BlockGetter": """
        package net.minecraft.world.level;
        public interface BlockGetter {}""",
    "net.minecraft.world.level.Level": """
        package net.minecraft.world.level;
        public class Level implements BlockGetter {}""",
    "net.minecraft.world.level.block.state.BlockBehaviour": """
        package net.minecraft.world.level.block.state;
        public class BlockBehaviour {
            public static class Properties { public static Properties of(){return new Properties();} }
        }""",
    "net.minecraft.world.level.block.state.properties.DirectionProperty": """
        package net.minecraft.world.level.block.state.properties;
        public final class DirectionProperty {}""",
    "net.minecraft.world.level.block.state.properties.BlockStateProperties": """
        package net.minecraft.world.level.block.state.properties;
        public final class BlockStateProperties {
            public static final DirectionProperty HORIZONTAL_FACING=new DirectionProperty();
        }""",
    "net.minecraft.world.level.block.state.BlockState": """
        package net.minecraft.world.level.block.state;
        import net.minecraft.core.Direction;
        import net.minecraft.world.level.block.Rotation;
        import net.minecraft.world.level.block.state.properties.DirectionProperty;
        public final class BlockState {
            private final Direction facing;
            public BlockState(){this(Direction.NORTH);}
            private BlockState(Direction facing){this.facing=facing;}
            public BlockState setValue(DirectionProperty prop,Direction value){return new BlockState(value);}
            public Direction getValue(DirectionProperty prop){return facing;}
            public BlockState rotate(Rotation rotation){return new BlockState(rotation.rotate(facing));}
        }""",
    "net.minecraft.world.level.block.state.StateDefinition": """
        package net.minecraft.world.level.block.state;
        import net.minecraft.world.level.block.state.properties.DirectionProperty;
        public final class StateDefinition<O,S> {
            @SuppressWarnings("unchecked") public S any(){return (S)new BlockState();}
            public static final class Builder<O,S> {
                public Builder<O,S> add(DirectionProperty prop){return this;}
            }
        }""",
    "net.minecraft.world.level.block.Rotation": """
        package net.minecraft.world.level.block;
        import net.minecraft.core.Direction;
        public enum Rotation {
            NONE(0),CLOCKWISE_90(1),CLOCKWISE_180(2),COUNTERCLOCKWISE_90(3);
            private final int turns;
            Rotation(int turns){this.turns=turns;}
            public Direction rotate(Direction facing){return Direction.values()[(facing.ordinal()+turns)%4];}
        }""",
    "net.minecraft.world.level.block.Mirror": """
        package net.minecraft.world.level.block;
        import net.minecraft.core.Direction;
        public enum Mirror {
            NONE, LEFT_RIGHT, FRONT_BACK;
            public Rotation getRotation(Direction facing){return Rotation.NONE;}
        }""",
    "net.minecraft.world.level.block.RenderShape": """
        package net.minecraft.world.level.block;
        public enum RenderShape { MODEL, ENTITYBLOCK_ANIMATED }""",
    "net.minecraft.world.phys.shapes.VoxelShape": """
        package net.minecraft.world.phys.shapes;
        public final class VoxelShape {
            public final double[] bounds;
            public VoxelShape(double... values){bounds=values;}
        }""",
    "net.minecraft.world.phys.shapes.CollisionContext": """
        package net.minecraft.world.phys.shapes;
        public interface CollisionContext {}""",
    "net.minecraft.world.level.block.Block": """
        package net.minecraft.world.level.block;
        import java.util.List;
        import net.minecraft.core.BlockPos;
        import net.minecraft.network.chat.Component;
        import net.minecraft.world.item.*;
        import net.minecraft.world.item.context.BlockPlaceContext;
        import net.minecraft.world.level.BlockGetter;
        import net.minecraft.world.level.block.state.*;
        import net.minecraft.world.phys.shapes.*;
        public class Block extends BlockBehaviour {
            protected final StateDefinition<Block,BlockState> stateDefinition=new StateDefinition<>();
            private BlockState defaultState=new BlockState();
            public Block(Properties properties){}
            protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){}
            protected void registerDefaultState(BlockState state){defaultState=state;}
            public BlockState defaultBlockState(){return defaultState;}
            public static VoxelShape box(double a,double b,double c,double d,double e,double f){return new VoxelShape(a/16,b/16,c/16,d/16,e/16,f/16);}
            public BlockState getStateForPlacement(BlockPlaceContext context){return defaultState;}
            public BlockState rotate(BlockState state,Rotation rotation){return state;}
            public BlockState mirror(BlockState state,Mirror mirror){return state;}
            public RenderShape getRenderShape(BlockState state){return RenderShape.MODEL;}
            public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext context){return new VoxelShape();}
            public void appendHoverText(ItemStack stack,BlockGetter level,List<Component> tooltip,TooltipFlag flag){}
        }""",
    "net.minecraft.world.level.block.BaseEntityBlock": """
        package net.minecraft.world.level.block;
        import net.minecraft.core.BlockPos;
        import net.minecraft.world.level.Level;
        import net.minecraft.world.level.block.entity.*;
        import net.minecraft.world.level.block.state.BlockState;
        public abstract class BaseEntityBlock extends Block {
            protected BaseEntityBlock(Properties properties){super(properties);}
            public abstract BlockEntity newBlockEntity(BlockPos pos,BlockState state);
            public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level,BlockState state,BlockEntityType<T> type){return null;}
            @SuppressWarnings("unchecked")
            protected static <E extends BlockEntity,A extends BlockEntity> BlockEntityTicker<A> createTickerHelper(
                    BlockEntityType<A> actual,BlockEntityType<E> expected,BlockEntityTicker<? super E> ticker){
                return actual==expected?(BlockEntityTicker<A>)ticker:null;
            }
        }""",
    "net.minecraft.world.level.block.entity.BlockEntity": """
        package net.minecraft.world.level.block.entity;
        import net.minecraft.core.BlockPos;
        import net.minecraft.world.level.block.state.BlockState;
        public class BlockEntity {
            private final BlockEntityType<?> type;
            private final BlockState state;
            public BlockEntity(BlockEntityType<?> type,BlockPos pos,BlockState state){this.type=type;this.state=state;}
            public BlockEntityType<?> getType(){return type;}
            public BlockState getBlockState(){return state;}
        }""",
    "net.minecraft.world.level.block.entity.BlockEntityType": """
        package net.minecraft.world.level.block.entity;
        public final class BlockEntityType<T extends BlockEntity> {}""",
    "net.minecraft.world.level.block.entity.BlockEntityTicker": """
        package net.minecraft.world.level.block.entity;
        import net.minecraft.core.BlockPos;
        import net.minecraft.world.level.Level;
        import net.minecraft.world.level.block.state.BlockState;
        @FunctionalInterface public interface BlockEntityTicker<T extends BlockEntity> {
            void tick(Level level,BlockPos pos,BlockState state,T be);
        }""",
    "net.minecraft.world.phys.Vec3": """
        package net.minecraft.world.phys;
        public record Vec3(double x,double y,double z) {public static final Vec3 ZERO=new Vec3(0,0,0);}""",
    "net.minecraft.client.renderer.MultiBufferSource": """
        package net.minecraft.client.renderer;
        public interface MultiBufferSource {}""",
    "net.minecraft.client.renderer.RenderType": """
        package net.minecraft.client.renderer;
        import net.minecraft.resources.ResourceLocation;
        public record RenderType(ResourceLocation texture) {
            public static RenderType entityCutoutNoCull(ResourceLocation texture){return new RenderType(texture);}
        }""",
    "net.minecraft.client.renderer.blockentity.BlockEntityRenderer": """
        package net.minecraft.client.renderer.blockentity;
        import net.minecraft.world.level.block.entity.BlockEntity;
        import net.minecraft.world.phys.Vec3;
        import com.mojang.blaze3d.vertex.PoseStack;
        import net.minecraft.client.renderer.MultiBufferSource;
        public interface BlockEntityRenderer<T extends BlockEntity> {
            void render(T be,float tick,PoseStack pose,MultiBufferSource buffers,int light,int overlay);
            default boolean shouldRenderOffScreen(T be){return false;}
            default boolean shouldRender(T be,Vec3 pos){return pos.x()*pos.x()+pos.y()*pos.y()+pos.z()*pos.z()<=getViewDistance()*getViewDistance();}
            default int getViewDistance(){return 64;}
        }""",
    "net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider": """
        package net.minecraft.client.renderer.blockentity;
        import net.minecraft.world.level.block.entity.BlockEntity;
        @FunctionalInterface public interface BlockEntityRendererProvider<T extends BlockEntity> {
            BlockEntityRenderer<T> create(Context context);
            final class Context {}
        }""",
    "software.bernie.geckolib.core.animation.AnimatableManager": """
        package software.bernie.geckolib.core.animation;
        public final class AnimatableManager {
            public static final class ControllerRegistrar {public int additions;public void add(Object value){additions++;}}
        }""",
    "software.bernie.geckolib.core.animatable.GeoAnimatable": """
        package software.bernie.geckolib.core.animatable;
        import software.bernie.geckolib.core.animation.AnimatableManager;
        public interface GeoAnimatable {void registerControllers(AnimatableManager.ControllerRegistrar controllers);}""",
    "software.bernie.geckolib.animatable.GeoBlockEntity": """
        package software.bernie.geckolib.animatable;
        public interface GeoBlockEntity extends software.bernie.geckolib.core.animatable.GeoAnimatable {}""",
    "software.bernie.geckolib.model.GeoModel": """
        package software.bernie.geckolib.model;
        import net.minecraft.resources.ResourceLocation;
        import software.bernie.geckolib.core.animatable.GeoAnimatable;
        public abstract class GeoModel<T extends GeoAnimatable> {
            public abstract ResourceLocation getModelResource(T animatable);
            public abstract ResourceLocation getTextureResource(T animatable);
            public abstract ResourceLocation getAnimationResource(T animatable);
        }""",
    "software.bernie.geckolib.renderer.GeoBlockRenderer": """
        package software.bernie.geckolib.renderer;
        import net.minecraft.client.renderer.*;
        import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
        import net.minecraft.resources.ResourceLocation;
        import net.minecraft.world.level.block.entity.BlockEntity;
        import software.bernie.geckolib.animatable.GeoBlockEntity;
        import software.bernie.geckolib.model.GeoModel;
        public class GeoBlockRenderer<T extends BlockEntity & GeoBlockEntity> implements BlockEntityRenderer<T> {
            private final GeoModel<T> model;
            public GeoBlockRenderer(GeoModel<T> model){this.model=model;}
            public ResourceLocation getTextureLocation(T be){return model.getTextureResource(be);}
            public RenderType getRenderType(T be,ResourceLocation texture,MultiBufferSource source,float tick){return null;}
        }""",
    "com.yourname.radaraddon.block.entity.AesaArrayBlockEntity": """
        package com.yourname.radaraddon.block.entity;
        import com.yourname.radaraddon.RadarAddonMod;
        import com.yourname.radaraddon.radar.AirborneRadarProfile;
        import net.minecraft.core.BlockPos;
        import net.minecraft.world.level.Level;
        import net.minecraft.world.level.block.entity.*;
        import net.minecraft.world.level.block.state.BlockState;
        import software.bernie.geckolib.animatable.GeoBlockEntity;
        import software.bernie.geckolib.core.animation.AnimatableManager;
        public class AesaArrayBlockEntity extends BlockEntity implements GeoBlockEntity {
            public static int ticks;
            public AesaArrayBlockEntity(BlockPos pos,BlockState state){this(RadarAddonMod.AESA_ARRAY_ENTITY.get(),pos,state);}
            protected AesaArrayBlockEntity(BlockEntityType<?> type,BlockPos pos,BlockState state){super(type,pos,state);}
            public AirborneRadarProfile radarProfile(){return AirborneRadarProfile.AESA;}
            public static void tick(Level level,BlockPos pos,BlockState state,AesaArrayBlockEntity be){ticks++;}
            public void registerControllers(AnimatableManager.ControllerRegistrar controllers){controllers.add("idle");}
        }""",
    "net.minecraftforge.registries.RegistryObject": """
        package net.minecraftforge.registries;
        public final class RegistryObject<T> {
            private final T value;
            public RegistryObject(T value){this.value=value;}
            public T get(){return value;}
        }""",
    "com.yourname.radaraddon.RadarAddonMod": """
        package com.yourname.radaraddon;
        import com.yourname.radaraddon.block.entity.*;
        import net.minecraft.world.level.block.entity.BlockEntityType;
        import net.minecraft.world.entity.*;
        import net.minecraftforge.registries.RegistryObject;
        public final class RadarAddonMod {
            public static final String MOD_ID="radaraddon";
            public static final RegistryObject<BlockEntityType<AesaArrayBlockEntity>> AESA_ARRAY_ENTITY=new RegistryObject<>(new BlockEntityType<>());
            public static final RegistryObject<BlockEntityType<Sapfir23BlockEntity>> SAPFIR_23_ENTITY=new RegistryObject<>(new BlockEntityType<>());
            public static final RegistryObject<BlockEntityType<N001BlockEntity>> N001_ENTITY=new RegistryObject<>(new BlockEntityType<>());
            public static final RegistryObject<BlockEntityType<TieredAirborneRadarBlockEntity>> ZHUK_ME_ENTITY=new RegistryObject<>(new BlockEntityType<>());
            public static final RegistryObject<BlockEntityType<TieredAirborneRadarBlockEntity>> N011M_BARS_ENTITY=new RegistryObject<>(new BlockEntityType<>());
            public static final RegistryObject<BlockEntityType<TieredAirborneRadarBlockEntity>> N035_IRBIS_ENTITY=new RegistryObject<>(new BlockEntityType<>());
            public static final RegistryObject<BlockEntityType<TieredAirborneRadarBlockEntity>> N036_BYELKA_ENTITY=new RegistryObject<>(new BlockEntityType<>());
            public static final RegistryObject<EntityType<Entity>> GUIDED_SHELL_ENTITY=new RegistryObject<>(new EntityType<>());
        }""",
    "net.minecraftforge.api.distmarker.Dist": """
        package net.minecraftforge.api.distmarker;
        public enum Dist {CLIENT,DEDICATED_SERVER}""",
    "net.minecraftforge.eventbus.api.SubscribeEvent": """
        package net.minecraftforge.eventbus.api;
        import java.lang.annotation.*;
        @Target(ElementType.METHOD) public @interface SubscribeEvent {}""",
    "net.minecraftforge.fml.common.Mod": """
        package net.minecraftforge.fml.common;
        import java.lang.annotation.*;
        import net.minecraftforge.api.distmarker.Dist;
        public @interface Mod {
            @Target(ElementType.TYPE) @interface EventBusSubscriber {
                String modid();Bus bus();Dist[] value();
                enum Bus {MOD,FORGE}
            }
        }""",
    "net.minecraft.world.entity.Entity": """
        package net.minecraft.world.entity;
        public class Entity {}""",
    "net.minecraft.world.entity.EntityType": """
        package net.minecraft.world.entity;
        public final class EntityType<T extends Entity> {}""",
    "net.minecraft.client.renderer.entity.EntityRenderer": """
        package net.minecraft.client.renderer.entity;
        import net.minecraft.world.entity.Entity;
        public class EntityRenderer<T extends Entity> {}""",
    "net.minecraft.client.renderer.entity.EntityRendererProvider": """
        package net.minecraft.client.renderer.entity;
        import net.minecraft.world.entity.Entity;
        @FunctionalInterface public interface EntityRendererProvider<T extends Entity> {
            EntityRenderer<T> create(Context context);
            final class Context {}
        }""",
    "rbasamoyai.createbigcannons.munitions.big_cannon.BigCannonProjectileRenderer": """
        package rbasamoyai.createbigcannons.munitions.big_cannon;
        import net.minecraft.client.renderer.entity.*;
        import net.minecraft.world.entity.Entity;
        public final class BigCannonProjectileRenderer<T extends Entity> extends EntityRenderer<T> {
            public BigCannonProjectileRenderer(EntityRendererProvider.Context context){}
        }""",
    "net.minecraftforge.client.event.EntityRenderersEvent": """
        package net.minecraftforge.client.event;
        import net.minecraft.client.renderer.blockentity.*;
        import net.minecraft.client.renderer.entity.*;
        import net.minecraft.world.level.block.entity.*;
        import net.minecraft.world.entity.*;
        public final class EntityRenderersEvent {
            public static final class RegisterRenderers {
                public BlockEntityType<?> registeredType;
                public BlockEntityRenderer<?> renderer;
                public final java.util.Map<BlockEntityType<?>,BlockEntityRenderer<?>> renderers=new java.util.HashMap<>();
                public <T extends BlockEntity> void registerBlockEntityRenderer(BlockEntityType<T> type,BlockEntityRendererProvider<T> provider){
                    registeredType=type;renderer=provider.create(new BlockEntityRendererProvider.Context());
                    renderers.put(type,renderer);
                }
                public <T extends Entity> void registerEntityRenderer(EntityType<T> type,EntityRendererProvider<T> provider){
                    provider.create(new EntityRendererProvider.Context());
                }
            }
        }""",
}

# Native BB rendering is compiled against explicit API fixtures; geometry/UV
# preservation is checked independently against the approved source below.
for unused in ("software.bernie.geckolib.model.GeoModel", "software.bernie.geckolib.renderer.GeoBlockRenderer"):
    del FIXTURES[unused]
FIXTURES.update({
    "com.google.gson.JsonObject": """
        package com.google.gson;
        public final class JsonObject { public JsonObject getAsJsonObject(){return this;} }""",
    "com.google.gson.JsonParser": """
        package com.google.gson;
        import java.io.Reader;
        public final class JsonParser {public static JsonObject parseReader(Reader reader){return new JsonObject();}}""",
    "org.joml.Quaternionf": """
        package org.joml;
        public record Quaternionf(float yaw) {}""",
    "com.mojang.math.Axis": """
        package com.mojang.math;
        import org.joml.Quaternionf;
        public final class Axis {
            public static final Axis YP=new Axis();
            public Quaternionf rotationDegrees(float value){return new Quaternionf(value);}
        }""",
    "com.mojang.blaze3d.vertex.PoseStack": """
        package com.mojang.blaze3d.vertex;
        import java.util.ArrayDeque;
        import org.joml.Quaternionf;
        public final class PoseStack {
            private final ArrayDeque<double[]> stack=new ArrayDeque<>();
            public double[] current={0,0,0,0};
            public int depth;
            public void pushPose(){stack.push(current.clone());depth++;}
            public void popPose(){current=stack.pop();depth--;}
            public void translate(double x,double y,double z){current[0]+=x;current[1]+=y;current[2]+=z;}
            public void mulPose(Quaternionf rotation){current[3]+=rotation.yaw();}
        }""",
    "net.minecraft.util.profiling.ProfilerFiller": """
        package net.minecraft.util.profiling;
        public interface ProfilerFiller {}""",
    "net.minecraft.server.packs.resources.Resource": """
        package net.minecraft.server.packs.resources;
        import java.io.*;
        public final class Resource {
            public BufferedReader openAsReader() throws IOException{return new BufferedReader(new StringReader("{}"));}
        }""",
    "net.minecraft.server.packs.resources.ResourceManager": """
        package net.minecraft.server.packs.resources;
        import java.io.IOException;
        import net.minecraft.resources.ResourceLocation;
        public interface ResourceManager {Resource getResourceOrThrow(ResourceLocation id) throws IOException;}""",
    "net.minecraft.server.packs.resources.SimplePreparableReloadListener": """
        package net.minecraft.server.packs.resources;
        import net.minecraft.util.profiling.ProfilerFiller;
        public abstract class SimplePreparableReloadListener<T> {
            protected abstract T prepare(ResourceManager resources,ProfilerFiller profiler);
            protected abstract void apply(T data,ResourceManager resources,ProfilerFiller profiler);
            public final void load(ResourceManager resources){apply(prepare(resources,null),resources,null);}
        }""",
    "net.minecraftforge.client.event.RegisterClientReloadListenersEvent": """
        package net.minecraftforge.client.event;
        import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
        public final class RegisterClientReloadListenersEvent {
            public SimplePreparableReloadListener<?> listener;
            public final java.util.List<SimplePreparableReloadListener<?>> listeners=new java.util.ArrayList<>();
            public void registerReloadListener(SimplePreparableReloadListener<?> value){listener=value;listeners.add(value);}
        }""",
    "com.yourname.radaraddon.client.bb.BBModel": """
        package com.yourname.radaraddon.client.bb;
        import com.google.gson.JsonObject;
        import net.minecraft.resources.ResourceLocation;
        public final class BBModel {
            public final ResourceLocation id;
            public BBModel(JsonObject data,ResourceLocation id){this.id=id;}
        }""",
    "com.yourname.radaraddon.client.bb.BBModelRenderer": """
        package com.yourname.radaraddon.client.bb;
        import com.mojang.blaze3d.vertex.PoseStack;
        import net.minecraft.client.renderer.MultiBufferSource;
        public final class BBModelRenderer {
            public static BBModel lastModel;
            public static MultiBufferSource lastBuffers;
            public static int calls,lastLight;
            public static double[] lastPose;
            public static float lastTime;
            public static void renderModel(BBModel model,PoseStack pose,MultiBufferSource buffers,int light,
                    float time,float r,float g,float b,float alpha){
                calls++;lastModel=model;lastPose=pose.current.clone();lastBuffers=buffers;lastLight=light;lastTime=time;
            }
        }""",
    "net.minecraft.world.item.Item": """
        package net.minecraft.world.item;
        import java.util.function.Consumer;
        import net.minecraftforge.client.extensions.common.IClientItemExtensions;
        public class Item {
            public static final class Properties {}
            public Item(Properties properties){}
            public void initializeClient(Consumer<IClientItemExtensions> consumer){}
        }""",
    "net.minecraft.world.item.BlockItem": """
        package net.minecraft.world.item;
        import net.minecraft.world.level.block.Block;
        public class BlockItem extends Item {
            public final Block block;
            public BlockItem(Block block,Properties properties){super(properties);this.block=block;}
        }""",
    "net.minecraft.world.item.ItemDisplayContext": """
        package net.minecraft.world.item;
        public enum ItemDisplayContext {GUI,FIXED,GROUND,FIRST_PERSON_RIGHT_HAND} """,
    "net.minecraft.client.Minecraft": """
        package net.minecraft.client;
        public final class Minecraft {
            private static final Minecraft INSTANCE=new Minecraft();
            public static Minecraft getInstance(){return INSTANCE;}
            public Object getBlockEntityRenderDispatcher(){return this;}
            public Object getEntityModels(){return this;}
        }""",
    "net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer": """
        package net.minecraft.client.renderer;
        import com.mojang.blaze3d.vertex.PoseStack;
        import net.minecraft.world.item.*;
        public class BlockEntityWithoutLevelRenderer {
            public BlockEntityWithoutLevelRenderer(Object dispatcher,Object models){}
            public void renderByItem(ItemStack stack,ItemDisplayContext context,PoseStack pose,MultiBufferSource buffers,int light,int overlay){}
        }""",
    "net.minecraftforge.client.extensions.common.IClientItemExtensions": """
        package net.minecraftforge.client.extensions.common;
        import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
        public interface IClientItemExtensions {BlockEntityWithoutLevelRenderer getCustomRenderer();}""",
})

HARNESS = r"""
import java.util.*;
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.block.*;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.client.*;
import com.yourname.radaraddon.client.bb.BBModelRenderer;
import com.yourname.radaraddon.item.Sapfir23BlockItem;
import com.yourname.radaraddon.ctab.*;
import com.yourname.radaraddon.radar.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import com.mojang.blaze3d.vertex.PoseStack;
import software.bernie.geckolib.core.animation.AnimatableManager;

public final class SapfirIntegrationProbe {
    private static int checks;
    private static void require(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
    private static void near(double a,double b,String label){require(Math.abs(a-b)<1e-8,label+" "+a+" != "+b);}
    public static void main(String[] args){
        Sapfir23Block block=new Sapfir23Block(BlockBehaviour.Properties.of());
        BlockState state=block.getStateForPlacement(new BlockPlaceContext(Direction.EAST));
        require(state.getValue(AesaArrayBlock.FACING)==Direction.EAST,"mount facing");
        require(block.rotate(state,Rotation.CLOCKWISE_90).getValue(AesaArrayBlock.FACING)==Direction.SOUTH,"rotated mount");
        require(block.getRenderShape(state)==RenderShape.ENTITYBLOCK_ANIMATED,"native BE render shape");
        BlockEntity entity=block.newBlockEntity(BlockPos.ZERO,state);
        require(entity instanceof Sapfir23BlockEntity,"factory uses Sapfir BE");
        Sapfir23BlockEntity be=(Sapfir23BlockEntity)entity;
        require(be.getType()==RadarAddonMod.SAPFIR_23_ENTITY.get(),"dedicated BE registry type");
        require(be.radarProfile()==AirborneRadarProfile.SAPFIR_23,"Sapfir RF profile");
        require(be.radarProfile()!=AirborneRadarProfile.AESA,"no inherited AESA profile");
        BlockEntityTicker<Sapfir23BlockEntity> ticker=block.getTicker(new Level(),state,RadarAddonMod.SAPFIR_23_ENTITY.get());
        require(ticker!=null,"Sapfir ticker wiring");
        require(block.getTicker(new Level(),state,RadarAddonMod.AESA_ARRAY_ENTITY.get())==null,"wrong BE type rejected");
        ticker.tick(new Level(),BlockPos.ZERO,state,be);
        require(AesaArrayBlockEntity.ticks==1,"shared antenna ticker invoked");
        List<Component> tooltip=new ArrayList<>();
        block.appendHoverText(ItemStack.EMPTY,null,tooltip,null);
        require(tooltip.size()==2,"two usage hints");
        require(tooltip.stream().allMatch(c->c.key.startsWith("block.radaraddon.sapfir_23.")),"Sapfir tooltip keys");
        AnimatableManager.ControllerRegistrar controllers=new AnimatableManager.ControllerRegistrar();
        be.registerControllers(controllers);
        require(controllers.additions==0,"no assumed AESA animation clip");

        Sapfir23Model model=Sapfir23Model.INSTANCE;
        require(model.MODEL.toString().equals("radaraddon:models/meshes/sapfir_23.bbmodel"),"free mesh resource");
        require(model.TEXTURE.toString().equals("radaraddon:textures/block/sapfir_23.png"),"texture resource");
        PoseStack pose=new PoseStack();MultiBufferSource buffers=new MultiBufferSource(){};
        model.render(pose,buffers,123,Direction.NORTH);
        require(BBModelRenderer.calls==0&&pose.depth==0,"not-yet-loaded mesh does not corrupt pose");
        RegisterClientReloadListenersEvent reload=new RegisterClientReloadListenersEvent();
        RadarAddonClientEvents.onRegisterReloadListeners(reload);
        require(reload.listeners.contains(model),"client resource reload registration");
        model.load(id->{require(id.equals(model.MODEL),"resource lookup path");return new Resource();});
        Sapfir23Renderer renderer=new Sapfir23Renderer(new BlockEntityRendererProvider.Context());
        require(renderer.shouldRenderOffScreen(be)&&renderer.shouldRender(be,Vec3.ZERO),"authored mesh rendering bounds");
        require(renderer.shouldRender(be,new Vec3(30000000,0,30000000)),"existing VS shipyard visibility override");
        require(renderer.getViewDistance()==160,"existing antenna draw distance");
        for(Direction facing:Direction.values()){
            BlockState facingState=block.defaultBlockState().setValue(AesaArrayBlock.FACING,facing);
            renderer.render(new Sapfir23BlockEntity(BlockPos.ZERO,facingState),.5f,pose,buffers,123,0);
            require(BBModelRenderer.lastModel.id.equals(model.MODEL),"native renderer uses loaded asset");
            require(BBModelRenderer.lastBuffers==buffers&&BBModelRenderer.lastLight==123,"caller buffer and light forwarded");
            near(BBModelRenderer.lastPose[0],.5,"mount x");near(BBModelRenderer.lastPose[2],.5,"mount z");
            near(BBModelRenderer.lastPose[1],-Sapfir23Block.MODEL_BASE_Y,"mount base only translation");
            near(BBModelRenderer.lastPose[3],180-facing.toYRot(),"front -Z aligned with facing");
            require(pose.depth==0&&BBModelRenderer.lastTime==0,"static art and balanced pose stack");
            VoxelShape shape=block.getShape(facingState,null,BlockPos.ZERO,null);
            near(shape.bounds[1],0,"collision bottom at mount");
            near(shape.bounds[4],0.9407478813559323,"collision approved height");
            boolean side=facing==Direction.EAST||facing==Direction.WEST;
            near(shape.bounds[3]-shape.bounds[0],side?1.5:0.92265799031477,"collision x extent");
            near(shape.bounds[5]-shape.bounds[2],side?0.92265799031477:1.5,"collision z extent");
        }
        EntityRenderersEvent.RegisterRenderers event=new EntityRenderersEvent.RegisterRenderers();
        RadarAddonClientEvents.onRegisterRenderers(event);
        require(event.renderers.containsKey(RadarAddonMod.SAPFIR_23_ENTITY.get()),"client renderer registration type");
        require(event.renderers.get(RadarAddonMod.SAPFIR_23_ENTITY.get()) instanceof Sapfir23Renderer,"client renderer registration factory");
        require(event.renderers.get(RadarAddonMod.N001_ENTITY.get()) instanceof N001Renderer,"both hardware renderers coexist");
        ArrayList<IClientItemExtensions> extensions=new ArrayList<>();
        new Sapfir23BlockItem(block,new Item.Properties()).initializeClient(extensions::add);
        require(extensions.size()==1&&extensions.get(0) instanceof Sapfir23ItemClient,"item native client extension");
        var itemRenderer=extensions.get(0).getCustomRenderer();
        require(itemRenderer instanceof Sapfir23ItemRenderer&&itemRenderer==extensions.get(0).getCustomRenderer(),"cached item renderer");
        itemRenderer.renderByItem(ItemStack.EMPTY,ItemDisplayContext.GUI,pose,buffers,321,0);
        require(BBModelRenderer.lastLight==321&&BBModelRenderer.lastBuffers==buffers,"item buffer/light forwarding");
        near(BBModelRenderer.lastPose[3],0,"inventory front uses same source -Z");
        require(pose.depth==0,"item pose restored");

        require(CreativeSubTabRules.classify("sapfir_23")==CreativeSubTab.SENSORS,"production creative category");
        require(CreativeSubTabRules.section(CreativeSubTab.SENSORS,"sapfir_23").equals("radar"),"production creative section");
        require(CreativeSubTabRules.classify("aesa_array")==CreativeSubTab.SENSORS,"existing AESA category");
        System.out.println("PASS "+checks+" Sapfir boundary/classification assertions (explicit API fixtures)");
    }
}
"""


def run(command: list[str], *, cwd: Path | None = None, env: dict[str, str] | None = None) -> str:
    result = subprocess.run(command, text=True, capture_output=True, cwd=cwd, env=env)
    if result.returncode:
        raise AssertionError(" ".join(command[:8]) + " ...\n" + result.stdout + result.stderr)
    return result.stdout.strip()


def compile_boundary(root: Path, java: str, harness_source: str = HARNESS,
                     harness_class: str = "SapfirIntegrationProbe", fixture_overrides: dict[str, str] | None = None) -> None:
    source = root / "src/main/java/com/yourname/radaraddon"
    with tempfile.TemporaryDirectory(prefix="sapfir-boundary-") as directory:
        temp = Path(directory)
        files = [source / name for name in PRODUCTION]
        fixtures = dict(FIXTURES)
        if fixture_overrides:
            fixtures.update(fixture_overrides)
        for name, content in fixtures.items():
            file = temp / "fixture" / (name.replace(".", "/") + ".java")
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text(content, encoding="utf-8")
            files.append(file)
        harness = temp / (harness_class + ".java")
        harness.write_text(harness_source, encoding="utf-8")
        files.append(harness)
        classes = temp / "classes"
        classes.mkdir()
        run([java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-encoding", "UTF-8",
             "-source", "17", "-target", "17", "-proc:none", "-d", str(classes),
             *(str(file) for file in files)])
        print(run([java, "-cp", str(classes), harness_class]))


def source_contract(root: Path) -> None:
    java = root / "src/main/java/com/yourname/radaraddon"
    parent = (java / "block/entity/AesaArrayBlockEntity.java").read_text(encoding="utf-8")
    assert re.search(r"protected\s+AesaArrayBlockEntity\s*\([^)]*BlockEntityType", parent), "base BE typed constructor missing"
    assert re.search(r"public\s+(?:com\.yourname\.radaraddon\.radar\.)?AirborneRadarProfile\s+radarProfile\s*\(", parent), "base BE profile extension method missing"
    registry = (java / "RadarAddonMod.java").read_text(encoding="utf-8")
    for kind, group in (("BLOCK", "BLOCKS"), ("ITEM", "ITEMS"), ("ENTITY", "BLOCK_ENTITIES")):
        assert re.search(r"SAPFIR_23_" + kind + r"\s*=\s*" + group + r'\.register\(\s*"sapfir_23"', registry), "registration " + kind
    assert "Sapfir23BlockEntity::new" in registry, "registered factory missing"
    assert re.search(r'Sapfir23BlockItem\([^;]*SAPFIR_23_BLOCK', registry), "native item must use the registered block"
    assert "RadarAddonMod.SAPFIR_23_ITEM" in (java / "RadarAddonCreativeTabs.java").read_text(encoding="utf-8"), "creative entry missing"
    gate = (root / "gradle/sapfir23-assets.gradle").read_text(encoding="utf-8")
    assert "apply from: 'gradle/sapfir23-assets.gradle'" in (root / "build.gradle").read_text(encoding="utf-8"), "build gate not applied"
    assert "tasks.named('processResources')" in gate and "dependsOn tasks.named('verifySapfir23Assets')" in gate, "packaging gate not connected"
    print("PASS source extension/registry/native-item/creative/build-gate contracts")


def resource_wiring(root: Path) -> None:
    resource = root / "src/main/resources"
    assets = resource / "assets/radaraddon"
    data = resource / "data/radaraddon"
    def read(path: Path):
        return json.loads(path.read_text(encoding="utf-8"))
    variants = read(assets / "blockstates/sapfir_23.json")["variants"]
    assert set(variants) == {"facing=" + facing for facing in ("north", "east", "south", "west")}, "four facing variants"
    assert all(value["model"] == "radaraddon:block/sapfir_23" for value in variants.values()), "block model links"
    assert read(assets / "models/item/sapfir_23.json")["parent"] == "builtin/entity", "native item model parent"
    assert read(assets / "models/block/sapfir_23.json")["textures"]["particle"] == "radaraddon:block/sapfir_23", "particle texture link"
    for language in ("en_us", "zh_cn"):
        path = assets / "lang" / (language + ".json")
        raw = path.read_text(encoding="utf-8")
        entries = json.loads(raw)
        for key in ("block.radaraddon.sapfir_23", "item.radaraddon.sapfir_23",
                    "block.radaraddon.sapfir_23.tooltip", "block.radaraddon.sapfir_23.tooltip2"):
            assert entries.get(key) and raw.count('"' + key + '"') == 1, (language, key)
    recipe = read(data / "recipes/sapfir_23.json")
    assert recipe["result"]["item"] == "radaraddon:sapfir_23", "recipe output"
    assert {cell for row in recipe["pattern"] for cell in row if cell != " "} == set(recipe["key"]), "recipe symbols"
    assert read(data / "advancements/recipes/sapfir_23.json")["rewards"]["recipes"] == ["radaraddon:sapfir_23"], "recipe unlock"
    assert read(data / "loot_tables/blocks/sapfir_23.json")["pools"][0]["entries"][0]["name"] == "radaraddon:sapfir_23", "loot output"
    assert "radaraddon:sapfir_23" in read(resource / "data/minecraft/tags/blocks/mineable/pickaxe.json")["values"], "pickaxe tag"
    print("PASS JSON links, four facings, bilingual keys, recipe/unlock, self-drop and pickaxe tag")


def verify_png(path: Path) -> tuple[int, int]:
    content = path.read_bytes()
    assert content[:8] == b"\x89PNG\r\n\x1a\n", "PNG signature"
    offset = 8
    dimensions = None
    found_data = False
    while offset + 12 <= len(content):
        length = struct.unpack_from(">I", content, offset)[0]
        chunk = content[offset + 4:offset + 8]
        end = offset + 8 + length
        assert end + 4 <= len(content), "truncated PNG chunk"
        payload = content[offset + 8:end]
        expected = struct.unpack_from(">I", content, end)[0]
        assert binascii.crc32(chunk + payload) & 0xffffffff == expected, "PNG chunk CRC"
        if chunk == b"IHDR":
            assert dimensions is None and length == 13, "PNG IHDR"
            dimensions = struct.unpack_from(">II", payload)
            assert min(dimensions) > 0, "PNG dimensions"
        elif chunk == b"IDAT":
            found_data = True
        elif chunk == b"IEND":
            assert dimensions is not None and found_data, "PNG content"
            return dimensions
        offset = end + 4
    raise AssertionError("PNG IEND missing")


def art_assets(root: Path) -> list[Path]:
    assets = root / "src/main/resources/assets/radaraddon"
    geometry = assets / "models/meshes/sapfir_23.bbmodel"
    texture = assets / "textures/block/sapfir_23.png"
    receipt = assets / "models/meshes/sapfir_23.import.json"
    original = root / "art/sapfir23/v1.2/Sapfir-23.bbmodel"
    manifest = root / "art/sapfir23/v1.2/asset-manifest.json"
    missing = [path for path in (geometry, texture, receipt, original, manifest) if not path.is_file()]
    if missing:
        for path in missing:
            print("BLOCKED approved V1.2 art missing: " + str(path.relative_to(root)))
        return missing
    spec = importlib.util.spec_from_file_location("sapfir_import", root / "tools/ai/import_sapfir23_art.py")
    importer = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(importer)
    for path, expected in importer.expected(root).items():
        assert path.read_bytes() == expected, "runtime asset differs from exact approved derivation: " + str(path)
    document = json.loads(geometry.read_text(encoding="utf-8"))
    assert len(document["elements"]) == 91 and document["meta"]["model_format"] == "free"
    faces = [face for element in document["elements"] for face in element["faces"].values()]
    assert len(faces) == 832 and all(len(face["vertices"]) == 4 for face in faces), "quad draw API compatibility"
    assert all(len(face["vertices"]) == len(set(face["vertices"])) or face["vertices"][-1] == face["vertices"][-2] for face in faces)
    assert sum(len(set(face["vertices"])) - 2 for face in faces) == 1600, "visible triangle count"
    assert all(all(0 <= value <= 256 for value in uv) for face in faces for uv in face["uv"].values()), "atlas UV bounds"
    assert all(t["uv_width"] == 256 and t["uv_height"] == 256 and t["name"] == "radaraddon:textures/block/sapfir_23.png" for t in document["textures"])
    width, height = verify_png(texture)
    assert (width, height) == (256, 256)
    print(f"PASS approved V1.2 source/hash/exact derivation: 91 meshes, 1600 visible triangles, unchanged PNG {width}x{height}, UV bounds")
    return []


def git_checkout_bytes(root: Path, asset_id: str = "sapfir_23", label: str = "Sapfir",
                       protected_sources: tuple[Path, ...] = ()) -> None:
    """Exercise Git's actual CRLF conversion without touching the project repo."""
    relative = Path("src/main/resources/assets/radaraddon/models/meshes")
    names = (asset_id + ".bbmodel", asset_id + ".import.json")
    originals = {name: (root / relative / name).read_bytes() for name in names}
    source_originals = {path: (root / path).read_bytes() for path in protected_sources}
    for name, content in originals.items():
        assert b"\n" in content and b"\r\n" not in content, "approved derived asset must retain LF bytes: " + name
    attributes = (root / relative / ".gitattributes").read_bytes()

    # Ignore ambient Git repository/config variables; preserve the normal process
    # environment, including HOME. Every Git mutation is inside this temp tree.
    environment = {key: value for key, value in os.environ.items() if not key.startswith("GIT_")}
    environment.update(GIT_CONFIG_NOSYSTEM="1", GIT_CONFIG_GLOBAL=os.devnull, GIT_TERMINAL_PROMPT="0")
    with tempfile.TemporaryDirectory(prefix="sapfir-git-checkout-") as directory:
        temp = Path(directory)
        seed = temp / "seed"
        seed.mkdir()
        run(["git", "init", "--quiet"], cwd=seed, env=environment)
        for key, value in (("core.autocrlf", "false"), ("core.safecrlf", "false"),
                           ("user.name", "Sapfir checkout probe"),
                           ("user.email", "sapfir-checkout-probe@example.invalid"),
                           ("commit.gpgsign", "false")):
            run(["git", "config", "--local", key, value], cwd=seed, env=environment)
        assets = seed / relative
        assets.mkdir(parents=True)
        for name, content in originals.items():
            (assets / name).write_bytes(content)
        (assets / ".gitattributes").write_bytes(attributes)
        for path, content in source_originals.items():
            target = seed / path
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(content)
        run(["git", "add", "--", str(relative), *(str(path) for path in source_originals)], cwd=seed, env=environment)
        run(["git", "commit", "--quiet", "-m", "Protect exact Sapfir asset bytes"], cwd=seed, env=environment)

        for protected in (True, False):
            if not protected:
                (assets / ".gitattributes").unlink()
                run(["git", "add", "-u"], cwd=seed, env=environment)
                run(["git", "commit", "--quiet", "-m", "Negative control without byte protection"], cwd=seed, env=environment)
            checkout = temp / ("protected" if protected else "unprotected")
            run(["git", "clone", "--quiet", "--no-checkout", str(seed), str(checkout)], cwd=temp, env=environment)
            run(["git", "config", "--local", "core.autocrlf", "true"], cwd=checkout, env=environment)
            run(["git", "config", "--local", "core.safecrlf", "false"], cwd=checkout, env=environment)
            run(["git", "checkout", "--quiet", "--force", "HEAD"], cwd=checkout, env=environment)
            assert run(["git", "config", "--local", "--get", "core.autocrlf"], cwd=checkout, env=environment) == "true"
            for name, original in originals.items():
                path = relative / name
                attribute = run(["git", "check-attr", "text", "--", str(path)], cwd=checkout, env=environment)
                actual = (checkout / path).read_bytes()
                same_hash = hashlib.sha256(actual).digest() == hashlib.sha256(original).digest()
                if protected:
                    assert attribute.endswith(": text: unset"), "runtime -text rule missing: " + name
                    assert same_hash and actual == original, "autocrlf changed protected asset bytes: " + name
                else:
                    assert attribute.endswith(": text: unspecified"), "negative control still protected: " + name
                    assert not same_hash and b"\r\n" in actual, "negative control did not reproduce CRLF conversion: " + name
                    assert actual.replace(b"\r\n", b"\n") == original, "negative control changed more than line endings: " + name
            for path, original in source_originals.items():
                attribute = run(["git", "check-attr", "text", "--", str(path)], cwd=checkout, env=environment)
                actual = (checkout / path).read_bytes()
                assert attribute.endswith(": text: unset"), "source -text rule missing: " + str(path)
                assert hashlib.sha256(actual).digest() == hashlib.sha256(original).digest() and actual == original, "source checkout changed approved bytes: " + str(path)
    print(f"PASS {label} real Git core.autocrlf=true checkout: model/receipt SHA preserved by -text; removed-rule control reproduces both CRLF/hash changes; {len(source_originals)} protected source files preserved")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--java", default="java")
    args = parser.parse_args()
    root = args.root.resolve()
    failures = []
    for name, check in (("Java fixture boundary", lambda: compile_boundary(root, args.java)),
                        ("production extension source", lambda: source_contract(root)),
                        ("resource wiring", lambda: resource_wiring(root))):
        try:
            check()
        except (AssertionError, OSError, ValueError) as error:
            failures.append(name)
            print("FAIL " + name + ": " + str(error))
    try:
        missing = art_assets(root)
    except (AssertionError, OSError, ValueError) as error:
        failures.append("art validity")
        missing = []
        print("FAIL art validity: " + str(error))
    if not missing and "art validity" not in failures:
        try:
            git_checkout_bytes(root)
        except (AssertionError, OSError, ValueError) as error:
            failures.append("Git checkout byte preservation")
            print("FAIL Git checkout byte preservation: " + str(error))
    print("NOT_RUN real Forge/GeckoLib ABI, Gradle execution, GPU pose/UV inspection and game runtime")
    if failures:
        print("RESULT FAIL: " + ", ".join(failures))
        return 1
    if missing:
        print("RESULT BLOCKED: code/wiring verified; approved V1.2 geometry and texture are still required")
        return 2
    print("RESULT PASS: offline code/wiring/assets checks only; runtime remains NOT_RUN")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
