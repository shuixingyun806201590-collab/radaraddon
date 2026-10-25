package com.verr1.taov.blocks.radar_antenna;

import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.content.contraptions.bearing.IBearingBlockEntity;
import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.simibubi.create.foundation.utility.animation.LerpedFloat.Chaser;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.WingContraption;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.radar.IAntenna;
import com.verr1.taov.blocks.radar.IAntennaViewProvider;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import java.awt.Color;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AntennaBlockEntity extends TaovBlockEntityBase implements IBearingBlockEntity, IAntenna {
   protected LerpedFloat clientAnimatedAngle = LerpedFloat.angular();
   protected ControlledContraptionEntity antennaContraption;
   protected float adjustSpeed;
   protected double visualAngle;
   protected boolean running;
   protected double rotationSpeed = 0.0;
   protected double angle = 0.0;
   protected double mainPedalWidth = Math.toRadians(120.0);
   protected double maxDist = 1200.0;
   protected String token = "";

   public AntennaBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.panel().registerUnit(SharedKeys.ASSEMBLE, this::assemble);
      this.panel().registerUnit(SharedKeys.DISASSEMBLE, this::disassemble);
      this.registerDouble(this::rotationSpeed, this::setRotationSpeed, TaovNetKeys.ROTATION_SPEED_A);
      this.registerDouble(this::mainPedalWidth, this::setMainPedalWidth, TaovNetKeys.PEDAL_WIDTH);
      this.registerDouble(this::maxDist, this::setMaxDist, TaovNetKeys.SCAN_MAX_DIST);
      this.registerSynchronizable(this::angle, this::setAngle, SerializeUtils.DOUBLE, TaovNetKeys.ANTENNA_ANGLE);
   }

   public void setMainPedalWidth(double mainPedalWidth) {
      this.mainPedalWidth = mainPedalWidth;
   }

   public double maxDist() {
      return this.maxDist;
   }

   public void setMaxDist(double maxDist) {
      this.maxDist = maxDist;
   }

   public double angle() {
      return this.angle;
   }

   public void destroy() {
      if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
         this.disassemble();
      }

      super.destroy();
   }

   public void remove() {
      if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
         this.disassemble();
      }

      super.remove();
   }

   public void setAngle(double angle) {
      this.angle = angle;
   }

   public boolean isAssembled() {
      return this.antennaContraption != null;
   }

   public void assemble() {
      if (!this.isAssembled()) {
         if (this.f_58857_ != null && this.f_58857_.m_8055_(this.f_58858_).m_60734_() instanceof BearingBlock) {
            Direction direction = (Direction)this.m_58900_().m_61143_(BearingBlock.FACING);
            WingContraption wingContraption = new WingContraption(direction);

            try {
               if (!wingContraption.assemble(this.f_58857_, this.f_58858_)) {
                  return;
               }
            } catch (AssemblyException var4) {
               ControlCraft.LOGGER.info(var4.toString());
               this.sendData();
               return;
            }

            this.running = true;
            wingContraption.removeBlocksFromWorld(this.f_58857_, BlockPos.f_121853_);
            this.antennaContraption = ControlledContraptionEntity.create(this.f_58857_, this, wingContraption);
            BlockPos anchor = this.f_58858_.m_121945_(direction);
            this.antennaContraption.m_6034_((double)anchor.m_123341_(), (double)anchor.m_123342_(), (double)anchor.m_123343_());
            this.antennaContraption.setRotationAxis(direction.m_122434_());
            this.f_58857_.m_7967_(this.antennaContraption);
            AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(this.f_58857_, this.f_58858_);
            this.visualAngle = 0.0;
            this.angle = 0.0;
            this.sendData();
         }
      }
   }

   public void disassemble() {
      if (this.isAssembled()) {
         this.angle = 0.0;
         this.visualAngle = 0.0;
         this.running = false;
         this.antennaContraption.disassemble();
         AllSoundEvents.CONTRAPTION_DISASSEMBLE.playOnServer(this.f_58857_, this.f_58858_);
         this.antennaContraption = null;
         this.sendData();
      }
   }

   public double rotationSpeed() {
      return this.rotationSpeed;
   }

   public void setRotationSpeed(double rotationSpeed) {
      this.rotationSpeed = rotationSpeed;
   }

   private static double angleFix(Direction direction, double realAngle) {
      return direction.m_122421_() == AxisDirection.POSITIVE ? realAngle : -realAngle;
   }

   protected void applyRotation() {
      if (this.f_58857_ != null) {
         float wingAngle = this.f_58857_.f_46443_ ? this.clientAnimatedAngle.getValue() : (float)Math.toDegrees(this.angle);
         if (this.antennaContraption != null) {
            this.antennaContraption.setAngle((float)angleFix(this.getDirection(), (double)wingAngle));
            BlockState blockState = this.m_58900_();
            if (blockState.m_61138_(BlockStateProperties.f_61372_)) {
               this.antennaContraption.setRotationAxis(((Direction)blockState.m_61143_(BlockStateProperties.f_61372_)).m_122434_());
            }
         }
      }
   }

   protected void tickAngle() {
      this.angle = MathUtils.radianReset(this.angle + this.rotationSpeed * 0.05);
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.ANTENNA_ANGLE});
   }

   public Vector3dc viewVector() {
      Vector3dc upv = this.frontLocal();
      Vector3dc left_v = this.leftLocal();
      return left_v.rotateAxis(this.angle, upv.x(), upv.y(), upv.z(), new Vector3d());
   }

   protected void tickDebugView() {
      Vector3dc v = this.viewVector();
      Vector3dc p = this.position();
      Vector3dc vw = this.readSelf().s2wTransform().transformDirection(v, new Vector3d());
      TaovDebugUtils.safeRenderLine(p, p.fma(5.0, vw, new Vector3d()), 1.0, this.hashCode(), Color.RED);
   }

   public LerpedFloat getClientAnimatedAngle() {
      return this.clientAnimatedAngle;
   }

   private void tickAnimationData() {
      this.clientAnimatedAngle.chase(Math.toDegrees(this.angle), 0.1, Chaser.EXP);
      this.clientAnimatedAngle.tickChaser();
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeJoinPlayer();
   }

   public void tickServer() {
      super.tickServer();
      this.tickAngle();
      this.tickDebugView();
   }

   public void tickCommon() {
      super.tickCommon();
      this.applyRotation();
   }

   public void tickClient() {
      super.tickClient();
      this.tickAnimationData();
   }

   public boolean isAttachedTo(AbstractContraptionEntity contraption) {
      return contraption == this.antennaContraption;
   }

   public void attach(ControlledContraptionEntity contraption) {
      BlockState blockState = this.m_58900_();
      if (contraption.getContraption() instanceof BearingContraption) {
         if (blockState.m_61138_(BearingBlock.FACING)) {
            this.antennaContraption = contraption;
            this.m_6596_();
            BlockPos anchor = this.f_58858_.m_121945_((Direction)blockState.m_61143_(BearingBlock.FACING));
            this.antennaContraption.m_6034_((double)anchor.m_123341_(), (double)anchor.m_123342_(), (double)anchor.m_123343_());
            if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
               this.sendData();
            }
         }
      }
   }

   public void onStall() {
      if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
         this.sendData();
      }
   }

   public boolean isValid() {
      return this.m_58901_();
   }

   public BlockPos getBlockPosition() {
      return this.m_58899_();
   }

   public float getInterpolatedAngle(float partialTicks) {
      return (float)Mth.m_14139_((double)partialTicks, this.visualAngle, this.visualAngle + (double)(this.adjustSpeed * 0.05F));
   }

   public boolean isWoodenTop() {
      return false;
   }

   public void setAngle(float v) {
      this.setVisualAngle((double)v);
   }

   public void setVisualAngle(double forcedAngle) {
      this.visualAngle = (double)MathUtils.angleReset((float)forcedAngle);
   }

   @Override
   public IAntennaViewProvider createViewProvider() {
      return new RotationViewAntenna();
   }

   @Override
   public String viewProviderType() {
      return "rotation";
   }

   @Override
   public double mainPedalWidth() {
      return this.mainPedalWidth;
   }

   @Override
   public double maxDistance() {
      return this.maxDist;
   }

   @Override
   public String token() {
      return this.token;
   }

   @Override
   public BlockPos antennaPosition() {
      return this.f_58858_;
   }

   @Override
   public String deviceName() {
      return this.token;
   }

   @Override
   public void setDeviceName(String name) {
      this.token = name;
   }
}
