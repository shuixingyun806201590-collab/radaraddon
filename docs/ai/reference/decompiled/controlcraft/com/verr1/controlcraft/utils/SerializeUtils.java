/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.NbtIo
 *  net.minecraft.nbt.Tag
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSFixedOrientationConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSHingeOrientationConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSSlideConstraint
 */
package com.verr1.controlcraft.utils;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.constraint.ConnectContext;
import com.verr1.controlcraft.foundation.data.links.BlockPort;
import com.verr1.controlcraft.foundation.vsapi.VSJointPose;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.Serializer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collector;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.constraints.VSFixedOrientationConstraint;
import org.valkyrienskies.core.apigame.constraints.VSHingeOrientationConstraint;
import org.valkyrienskies.core.apigame.constraints.VSSlideConstraint;

public class SerializeUtils {
    public static HashMap<Class<?>, Serializer<?>> EnumSerializerCache = new HashMap();
    public static Serializer<Double> DOUBLE = SerializeUtils.of(SerializeUtils::ofDouble, tag -> tag.m_128459_("value"));
    public static Serializer<Float> FLOAT = SerializeUtils.of(SerializeUtils::ofFloat, tag -> Float.valueOf(tag.m_128457_("value")));
    public static Serializer<Integer> INT = SerializeUtils.of(SerializeUtils::ofInt, tag -> tag.m_128451_("value"));
    public static Serializer<Long> LONG = SerializeUtils.of(SerializeUtils::ofLong, tag -> tag.m_128454_("value"));
    public static Serializer<Boolean> BOOLEAN = SerializeUtils.of(SerializeUtils::ofBoolean, tag -> tag.m_128471_("value"));
    public static Serializer<String> STRING = SerializeUtils.of(SerializeUtils::ofString, tag -> tag.m_128461_("value"));
    public static Serializer<CompoundTag> UNIT = SerializeUtils.of(tag -> tag, tag -> tag);
    public static Serializer<BlockPort> BLOCK_PORT = SerializeUtils.of(BlockPort::serialize, BlockPort::deserialize);
    public static Serializer<BlockPos> BLOCK_POS = SerializeUtils.of(bp -> LONG.serialize(bp.m_121878_()), l -> BlockPos.m_122022_((long)LONG.deserialize((CompoundTag)l)));
    public static Serializer<Vector3dc> VECTOR3DC = SerializeUtils.of(vec -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128347_("x", vec.x());
        tag.m_128347_("y", vec.y());
        tag.m_128347_("z", vec.z());
        return tag;
    }, tag -> new Vector3d(tag.m_128459_("x"), tag.m_128459_("y"), tag.m_128459_("z")));
    public static Serializer<Quaterniondc> QUATERNION4DC = SerializeUtils.of(quat -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128347_("x", quat.x());
        tag.m_128347_("y", quat.y());
        tag.m_128347_("z", quat.z());
        tag.m_128347_("w", quat.w());
        return tag;
    }, tag -> new Quaterniond(tag.m_128459_("x"), tag.m_128459_("y"), tag.m_128459_("z"), tag.m_128459_("w")));
    public static Serializer<Vector3d> VECTOR3D = SerializeUtils.of(vec -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128347_("x", vec.x());
        tag.m_128347_("y", vec.y());
        tag.m_128347_("z", vec.z());
        return tag;
    }, tag -> new Vector3d(tag.m_128459_("x"), tag.m_128459_("y"), tag.m_128459_("z")));
    public static Serializer<Quaterniond> QUATERNION4D = SerializeUtils.of(quat -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128347_("x", quat.x());
        tag.m_128347_("y", quat.y());
        tag.m_128347_("z", quat.z());
        tag.m_128347_("w", quat.w());
        return tag;
    }, tag -> new Quaterniond(tag.m_128459_("x"), tag.m_128459_("y"), tag.m_128459_("z"), tag.m_128459_("w")));
    public static Serializer<VSJointPose> JOINT_POSE = SerializeUtils.of(pose -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("p", (Tag)VECTOR3DC.serialize(pose.getPos()));
        tag.m_128365_("q", (Tag)QUATERNION4DC.serialize(pose.getRot()));
        return tag;
    }, tag -> new VSJointPose(VECTOR3DC.deserialize(tag.m_128469_("p")), QUATERNION4DC.deserialize(tag.m_128469_("q"))));
    public static Serializer<ConnectContext> CONNECT_CONTEXT = SerializeUtils.of(context -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("self", (Tag)JOINT_POSE.serialize(context.self()));
        tag.m_128365_("comp", (Tag)JOINT_POSE.serialize(context.comp()));
        tag.m_128365_("dirty", (Tag)BOOLEAN.serialize(context.isDirty()));
        return tag;
    }, tag -> new ConnectContext(JOINT_POSE.deserialize(tag.m_128469_("self")), JOINT_POSE.deserialize(tag.m_128469_("comp")), BOOLEAN.deserialize(tag.m_128469_("dirty"))));
    public static Serializer<VSConstraint> CONSTRAINT = SerializeUtils.of(joint -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("ship_id_0", (Tag)LONG.serialize(Optional.of(joint.getShipId0()).orElse(-1L)));
        tag.m_128365_("ship_id_1", (Tag)LONG.serialize(Optional.of(joint.getShipId1()).orElse(-1L)));
        tag.m_128365_("compliance", (Tag)DOUBLE.serialize(joint.getCompliance()));
        return tag;
    }, tag -> null);
    public static Serializer<VSAttachmentConstraint> ATTACH = SerializeUtils.of(joint -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("joint", (Tag)CONSTRAINT.serialize((VSConstraint)joint));
        tag.m_128365_("p_0", (Tag)VECTOR3DC.serialize(joint.getLocalPos0()));
        tag.m_128365_("p_1", (Tag)VECTOR3DC.serialize(joint.getLocalPos1()));
        tag.m_128365_("m_f", (Tag)DOUBLE.serialize(joint.getMaxForce()));
        tag.m_128365_("d", (Tag)DOUBLE.serialize(joint.getFixedDistance()));
        return tag;
    }, tag -> {
        CompoundTag commonJoint = tag.m_128469_("joint");
        return new VSAttachmentConstraint(LONG.deserialize(commonJoint.m_128469_("ship_id_0")).longValue(), LONG.deserialize(commonJoint.m_128469_("ship_id_1")).longValue(), DOUBLE.deserialize(commonJoint.m_128469_("compliance")).doubleValue(), VECTOR3DC.deserialize(tag.m_128469_("p_0")), VECTOR3DC.deserialize(tag.m_128469_("p_1")), DOUBLE.deserialize(tag.m_128469_("m_f")).doubleValue(), DOUBLE.deserialize(tag.m_128469_("d")).doubleValue());
    });
    public static Serializer<VSHingeOrientationConstraint> ORIENT = SerializeUtils.of(joint -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("joint", (Tag)CONSTRAINT.serialize((VSConstraint)joint));
        tag.m_128365_("q_0", (Tag)QUATERNION4DC.serialize(joint.getLocalRot0()));
        tag.m_128365_("q_1", (Tag)QUATERNION4DC.serialize(joint.getLocalRot1()));
        tag.m_128365_("m_t", (Tag)DOUBLE.serialize(joint.getMaxTorque()));
        return tag;
    }, tag -> {
        CompoundTag commonJoint = tag.m_128469_("joint");
        return new VSHingeOrientationConstraint(LONG.deserialize(commonJoint.m_128469_("ship_id_0")).longValue(), LONG.deserialize(commonJoint.m_128469_("ship_id_1")).longValue(), DOUBLE.deserialize(commonJoint.m_128469_("compliance")).doubleValue(), QUATERNION4DC.deserialize(tag.m_128469_("q_0")), QUATERNION4DC.deserialize(tag.m_128469_("q_1")), DOUBLE.deserialize(tag.m_128469_("m_t")).doubleValue());
    });
    public static Serializer<VSFixedOrientationConstraint> FIXED_ORIENT = SerializeUtils.of(joint -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("joint", (Tag)CONSTRAINT.serialize((VSConstraint)joint));
        tag.m_128365_("q_0", (Tag)QUATERNION4DC.serialize(joint.getLocalRot0()));
        tag.m_128365_("q_1", (Tag)QUATERNION4DC.serialize(joint.getLocalRot1()));
        tag.m_128365_("m_t", (Tag)DOUBLE.serialize(joint.getMaxTorque()));
        return tag;
    }, tag -> {
        CompoundTag commonJoint = tag.m_128469_("joint");
        return new VSFixedOrientationConstraint(LONG.deserialize(commonJoint.m_128469_("ship_id_0")).longValue(), LONG.deserialize(commonJoint.m_128469_("ship_id_1")).longValue(), DOUBLE.deserialize(commonJoint.m_128469_("compliance")).doubleValue(), QUATERNION4DC.deserialize(tag.m_128469_("q_0")), QUATERNION4DC.deserialize(tag.m_128469_("q_1")), DOUBLE.deserialize(tag.m_128469_("m_t")).doubleValue());
    });
    public static Serializer<VSSlideConstraint> SLIDE = SerializeUtils.of(joint -> {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("joint", (Tag)CONSTRAINT.serialize((VSConstraint)joint));
        tag.m_128365_("p_0", (Tag)VECTOR3DC.serialize(joint.getLocalPos0()));
        tag.m_128365_("p_1", (Tag)VECTOR3DC.serialize(joint.getLocalPos1()));
        tag.m_128365_("m_f", (Tag)DOUBLE.serialize(joint.getMaxForce()));
        tag.m_128365_("axis", (Tag)VECTOR3DC.serialize(joint.getLocalSlideAxis0()));
        tag.m_128365_("m_d", (Tag)DOUBLE.serialize(joint.getMaxDistBetweenPoints()));
        return tag;
    }, tag -> {
        CompoundTag commonJoint = tag.m_128469_("joint");
        return new VSSlideConstraint(LONG.deserialize(commonJoint.m_128469_("ship_id_0")).longValue(), LONG.deserialize(commonJoint.m_128469_("ship_id_1")).longValue(), DOUBLE.deserialize(commonJoint.m_128469_("compliance")).doubleValue(), VECTOR3DC.deserialize(tag.m_128469_("p_0")), VECTOR3DC.deserialize(tag.m_128469_("p_1")), DOUBLE.deserialize(tag.m_128469_("m_f")).doubleValue(), VECTOR3DC.deserialize(tag.m_128469_("axis")), DOUBLE.deserialize(tag.m_128469_("m_d")).doubleValue());
    });

    public static <T, A, C extends Collection<T>> Serializer<Collection<T>> ofCollection(final Serializer<T> elementSerializer, final Collector<T, A, C> collector) {
        return new Serializer<Collection<T>>(){

            @Override
            public CompoundTag serialize(@NotNull Collection<T> obj) {
                AtomicInteger count = new AtomicInteger();
                CompoundTagBuilder builder2 = new CompoundTagBuilder().withLong("count", Long.valueOf(obj.size()));
                obj.forEach(d -> builder2.withCompound("element_" + count.getAndIncrement(), elementSerializer.serialize(d)));
                return builder2.build();
            }

            @Override
            @NotNull
            public Collection<T> deserialize(CompoundTag tag) {
                Object container = collector.supplier().get();
                long count = tag.m_128454_("count");
                for (long i = 0L; i < count; ++i) {
                    CompoundTag elementTag = tag.m_128469_("element_" + i);
                    Object element = elementSerializer.deserialize(elementTag);
                    collector.accumulator().accept(container, element);
                }
                return (Collection)collector.finisher().apply(container);
            }
        };
    }

    public static <K, V> Serializer<Map<K, V>> ofMap(final Serializer<K> keySerializer, final Serializer<V> valueSerializer) {
        return new Serializer<Map<K, V>>(){

            @Override
            public CompoundTag serialize(@NotNull Map<K, V> map) {
                CompoundTagBuilder builder2 = new CompoundTagBuilder();
                builder2.withLong("count", Long.valueOf(map.size()));
                int index = 0;
                for (Map.Entry entry : map.entrySet()) {
                    CompoundTag keyTag = keySerializer.serialize(entry.getKey());
                    CompoundTag valueTag = valueSerializer.serialize(entry.getValue());
                    builder2.withCompound("key_" + index, keyTag);
                    builder2.withCompound("value_" + index, valueTag);
                    ++index;
                }
                return builder2.build();
            }

            @Override
            @NotNull
            public HashMap<K, V> deserialize(CompoundTag tag) {
                long count = tag.m_128454_("count");
                HashMap map = new HashMap();
                for (long i = 0L; i < count; ++i) {
                    CompoundTag keyTag = tag.m_128469_("key_" + i);
                    CompoundTag valueTag = tag.m_128469_("value_" + i);
                    Object key = keySerializer.deserialize(keyTag);
                    Object value = valueSerializer.deserialize(valueTag);
                    map.put(key, value);
                }
                return map;
            }
        };
    }

    public static <V> Serializer<Set<V>> ofSet(final Serializer<V> elementSerializer) {
        return new Serializer<Set<V>>(){

            @Override
            public CompoundTag serialize(@NotNull Set<V> set) {
                CompoundTagBuilder builder2 = new CompoundTagBuilder();
                builder2.withLong("count", Long.valueOf(set.size()));
                int index = 0;
                for (Object element : set) {
                    CompoundTag elementTag = elementSerializer.serialize(element);
                    builder2.withCompound("element_" + index, elementTag);
                    ++index;
                }
                return builder2.build();
            }

            @Override
            @NotNull
            public Set<V> deserialize(CompoundTag tag) {
                long count = tag.m_128454_("count");
                HashSet set = new HashSet();
                for (long i = 0L; i < count; ++i) {
                    CompoundTag elementTag = tag.m_128469_("element_" + i);
                    Object element = elementSerializer.deserialize(elementTag);
                    set.add(element);
                }
                return set;
            }
        };
    }

    public static <F, S> Serializer<Pair<F, S>> ofPair(final Serializer<F> firstSerializer, final Serializer<S> secondSerializer) {
        return new Serializer<Pair<F, S>>(){

            @Override
            public CompoundTag serialize(@NotNull Pair<F, S> pair) {
                CompoundTag tag = new CompoundTag();
                tag.m_128365_("first", (Tag)firstSerializer.serialize(pair.getFirst()));
                tag.m_128365_("second", (Tag)secondSerializer.serialize(pair.getSecond()));
                return tag;
            }

            @Override
            @NotNull
            public Pair<F, S> deserialize(CompoundTag tag) {
                Object first = firstSerializer.deserialize(tag.m_128469_("first"));
                Object second = secondSerializer.deserialize(tag.m_128469_("second"));
                return new Pair(first, second);
            }
        };
    }

    public static <T> Serializer<Pair<T, T>> ofPair(final Serializer<T> serializer) {
        return new Serializer<Pair<T, T>>(){

            @Override
            public CompoundTag serialize(@NotNull Pair<T, T> pair) {
                CompoundTag tag = new CompoundTag();
                tag.m_128365_("first", (Tag)serializer.serialize(pair.getFirst()));
                tag.m_128365_("second", (Tag)serializer.serialize(pair.getSecond()));
                return tag;
            }

            @Override
            @NotNull
            public Pair<T, T> deserialize(CompoundTag tag) {
                Object first = serializer.deserialize(tag.m_128469_("first"));
                Object second = serializer.deserialize(tag.m_128469_("second"));
                return new Pair(first, second);
            }
        };
    }

    public static <V> Serializer<List<V>> ofList(final Serializer<V> elementSerializer) {
        return new Serializer<List<V>>(){

            @Override
            public CompoundTag serialize(@NotNull List<V> list) {
                CompoundTagBuilder builder2 = new CompoundTagBuilder();
                builder2.withLong("count", Long.valueOf(list.size()));
                for (int i = 0; i < list.size(); ++i) {
                    Object element = list.get(i);
                    CompoundTag elementTag = elementSerializer.serialize(element);
                    builder2.withCompound("element_" + i, elementTag);
                }
                return builder2.build();
            }

            @Override
            @NotNull
            public List<V> deserialize(CompoundTag tag) {
                long count = tag.m_128454_("count");
                ArrayList list = new ArrayList();
                for (long i = 0L; i < count; ++i) {
                    CompoundTag elementTag = tag.m_128469_("element_" + i);
                    Object element = elementSerializer.deserialize(elementTag);
                    list.add(element);
                }
                return list;
            }
        };
    }

    public static <T extends Enum<?>> Serializer<T> ofEnum(final Class<T> enumClazz) {
        return EnumSerializerCache.computeIfAbsent(enumClazz, clazz_ -> new Serializer<T>(){
            final Class<T> clazz;
            {
                this.clazz = enumClazz;
            }

            @Override
            public CompoundTag serialize(@NotNull T obj) {
                return INT.serialize(((Enum)obj).ordinal());
            }

            @Override
            @NotNull
            public T deserialize(CompoundTag tag) {
                int ordinal = INT.deserialize(tag);
                Enum validValue = ((Enum[])this.clazz.getEnumConstants())[0];
                try {
                    validValue = ((Enum[])this.clazz.getEnumConstants())[ordinal];
                }
                catch (IndexOutOfBoundsException e) {
                    ControlCraft.LOGGER.error("receive ordinal: {}, but class {} does not contain that much elements", (Object)ordinal, this.clazz);
                }
                return validValue;
            }
        });
    }

    public static <T> Serializer<T> of(final Function<T, CompoundTag> serializer, final Function<CompoundTag, T> deserializer) {
        return new Serializer<T>(){

            @Override
            public CompoundTag serialize(@NotNull T obj) {
                return (CompoundTag)serializer.apply(obj);
            }

            @Override
            @NotNull
            public T deserialize(CompoundTag tag) {
                return deserializer.apply(tag);
            }
        };
    }

    public static CompoundTag ofDouble(double d) {
        CompoundTag tag = new CompoundTag();
        tag.m_128347_("value", d);
        return tag;
    }

    public static CompoundTag ofFloat(float f) {
        CompoundTag tag = new CompoundTag();
        tag.m_128350_("value", f);
        return tag;
    }

    public static CompoundTag ofInt(int i) {
        CompoundTag tag = new CompoundTag();
        tag.m_128405_("value", i);
        return tag;
    }

    public static CompoundTag ofBoolean(boolean b) {
        CompoundTag tag = new CompoundTag();
        tag.m_128379_("value", b);
        return tag;
    }

    public static CompoundTag ofString(String s) {
        CompoundTag tag = new CompoundTag();
        tag.m_128359_("value", s);
        return tag;
    }

    public static CompoundTag ofLong(long l) {
        CompoundTag tag = new CompoundTag();
        tag.m_128356_("value", l);
        return tag;
    }

    public static byte[] compress(CompoundTag tag) throws IOException {
        ByteArrayOutputStream byteOutput = new ByteArrayOutputStream();
        try (GZIPOutputStream gzipOutput = new GZIPOutputStream(byteOutput);
             DataOutputStream dataOutput = new DataOutputStream(gzipOutput);){
            NbtIo.m_128941_((CompoundTag)tag, (DataOutput)dataOutput);
        }
        return byteOutput.toByteArray();
    }

    public static CompoundTag decompress(byte[] compressedData) throws IOException {
        try (GZIPInputStream gzipInput = new GZIPInputStream(new ByteArrayInputStream(compressedData));){
            CompoundTag compoundTag;
            try (DataInputStream dataInput = new DataInputStream(gzipInput);){
                compoundTag = NbtIo.m_128928_((DataInput)dataInput);
            }
            return compoundTag;
        }
    }

    public static class ReadWriteExecutor {
        Consumer<CompoundTag> onRead;
        Consumer<CompoundTag> onWrite;
        NetworkKey key;

        public NetworkKey getKey() {
            return this.key;
        }

        protected ReadWriteExecutor(Consumer<CompoundTag> onRead, Consumer<CompoundTag> onWrite, NetworkKey key) {
            this.onRead = onRead;
            this.onWrite = onWrite;
            this.key = key;
        }

        public static ReadWriteExecutor of(Consumer<CompoundTag> onRead, Consumer<CompoundTag> onWrite, NetworkKey key) {
            return new ReadWriteExecutor(onRead, onWrite, key);
        }

        public void onReadWithKey(CompoundTag t) {
            if (!t.m_128441_(this.key.m_7912_())) {
                return;
            }
            this.onRead.accept(t.m_128469_(this.key.m_7912_()));
        }

        public void onReadDefault(CompoundTag t) {
            this.onRead.accept(t);
        }

        public void onWriteDefault(CompoundTag t) {
            this.onWrite.accept(t);
        }

        public void onWriteWithKey(CompoundTag t) {
            CompoundTag tag = new CompoundTag();
            this.onWrite.accept(tag);
            t.m_128365_(this.key.m_7912_(), (Tag)tag);
        }
    }

    public static class ReadWriter<T>
    extends ReadWriteExecutor {
        private final Supplier<T> supplier;
        private final Consumer<T> consumer;
        private final Serializer<T> serializer;
        private final NetworkKey key;

        private ReadWriter(Supplier<T> supplier, Consumer<T> consumer, Serializer<T> serializer, NetworkKey key) {
            super(tag -> consumer.accept(serializer.deserialize((CompoundTag)tag)), tag -> tag.m_128365_(key.m_7912_(), (Tag)serializer.serialize(supplier.get())), key);
            this.supplier = supplier;
            this.consumer = consumer;
            this.serializer = serializer;
            this.key = key;
        }

        public static <T> ReadWriter<T> of(Supplier<T> supplier, Consumer<T> consumer, Serializer<T> serializer, NetworkKey key) {
            return new ReadWriter<T>(supplier, consumer, serializer, key);
        }

        @Override
        public NetworkKey getKey() {
            return this.key;
        }

        @Override
        public void onReadWithKey(CompoundTag tag) {
            if (!tag.m_128441_(this.key.m_7912_())) {
                return;
            }
            this.consumer.accept(this.serializer.deserialize(tag.m_128469_(this.key.m_7912_())));
        }

        @Override
        public void onReadDefault(CompoundTag tag) {
            this.consumer.accept(this.serializer.deserialize(tag.m_128469_(this.key.m_7912_())));
        }

        @Override
        public void onWriteDefault(CompoundTag tag) {
            tag.m_128365_(this.key.m_7912_(), (Tag)this.serializer.serialize(this.supplier.get()));
        }
    }
}

