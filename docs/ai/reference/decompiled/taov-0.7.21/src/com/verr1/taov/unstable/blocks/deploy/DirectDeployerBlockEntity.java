package com.verr1.taov.unstable.blocks.deploy;

import com.verr1.controlcraft.foundation.data.control.ImmutablePhysPose;
import com.verr1.controlcraft.foundation.data.control.ImmutableVel;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.blocks.schematic.SchematicBlockEntity;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;

public class DirectDeployerBlockEntity extends AbstractDeployerBlockEntity {
   private String namespace = "";
   private String name = "";
   private boolean transformWithLocal = false;
   private boolean inheritVelOmg = false;
   private Vector3d offset = new Vector3d();
   private Vector3d ypr = new Vector3d();
   private boolean deployNextTick = false;

   public boolean inherit() {
      return this.inheritVelOmg;
   }

   public void setInherit(boolean inheritVelOmg) {
      this.inheritVelOmg = inheritVelOmg;
   }

   public String name() {
      return this.name;
   }

   public void setName(String name) {
      this.name = name;
   }

   public String namespace() {
      return this.namespace;
   }

   public void setNamespace(String namespace) {
      this.namespace = namespace;
   }

   public DirectDeployerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.buildRegistry(SchematicBlockEntity.NAMESPACE)
         .withBasic(SerializePort.of(this::namespace, this::setNamespace, SerializeUtils.STRING))
         .withClient((ClientBuffer)ClientBuffer.STRING.get())
         .register();
      this.buildRegistry(SchematicBlockEntity.NAME)
         .withBasic(SerializePort.of(this::name, this::setName, SerializeUtils.STRING))
         .withClient((ClientBuffer)ClientBuffer.STRING.get())
         .register();
      this.buildRegistry(SharedAIKeys.ROT)
         .withBasic(SerializePort.of(this::ypr, this::setYpr, SerializeUtils.VECTOR3D))
         .withClient((ClientBuffer)ClientBuffer.VECTOR3D.get())
         .register();
      this.buildRegistry(SharedAIKeys.POS)
         .withBasic(SerializePort.of(this::offset, this::setOffset, SerializeUtils.VECTOR3D))
         .withClient((ClientBuffer)ClientBuffer.VECTOR3D.get())
         .register();
      this.buildRegistry(SharedAIKeys.LOC)
         .withBasic(SerializePort.of(this::transformWithLocal, this::setTransformWithLocal, SerializeUtils.BOOLEAN))
         .withClient((ClientBuffer)ClientBuffer.BOOLEAN.get())
         .register();
      this.buildRegistry(SharedAIKeys.IHR)
         .withBasic(SerializePort.of(this::inherit, this::setInherit, SerializeUtils.BOOLEAN))
         .withClient((ClientBuffer)ClientBuffer.BOOLEAN.get())
         .register();
      this.panel().registerUnit(SharedAIKeys.ACTION, this::deploy);
   }

   public void deploy() {
      this.deployNextTick = true;
   }

   public Vector3d offset() {
      return this.offset;
   }

   public void setOffset(Vector3d offset) {
      this.offset = new Vector3d(offset);
   }

   public Vector3d ypr() {
      return this.ypr;
   }

   public void setYpr(Vector3d ypr) {
      this.ypr = new Vector3d(ypr);
   }

   public boolean transformWithLocal() {
      return this.transformWithLocal;
   }

   public void setTransformWithLocal(boolean transformWithLocal) {
      this.transformWithLocal = transformWithLocal;
   }

   @Override
   protected SchematicKey nextType() {
      return new SchematicKey(this.namespace, this.name);
   }

   @Override
   protected void onTickEnd() {
      this.deployNextTick = false;
   }

   @Override
   protected ImmutablePhysPose nextPose() {
      Vector3dc offset_wc = this.transformWithLocal() ? this.readSelf().s2wTransform().transformDirection(this.offset, new Vector3d()) : this.offset;
      Quaterniondc rot = this.transformWithLocal() ? new Quaterniond(this.readSelf().quaternion()) : new Quaterniond();
      return new ImmutablePhysPose(this.position().add(offset_wc), rot.mul(this.getOffsetRotation(), new Quaterniond()));
   }

   @Override
   protected ImmutableVel nextVel() {
      return this.inherit() ? new ImmutableVel(this.getBaseVelocity(), this.readSelf().omega()) : ImmutableVel.ZERO;
   }

   public Quaterniond getOffsetRotation() {
      return new Quaterniond().rotationYXZ(Math.toRadians(this.ypr.y), Math.toRadians(this.ypr.x), Math.toRadians(this.ypr.z));
   }

   @Override
   protected boolean shouldDeploy() {
      return this.deployNextTick;
   }

   @Override
   protected void onDeploy(@NotNull ServerShip ship, @Nullable AIBlockNetwork network, @NotNull SchematicKey type) {
      this.deployNextTick = false;
   }

   @Override
   protected void onDiscard(@NotNull ServerShip ship, @Nullable AIBlockNetwork network) {
   }
}
