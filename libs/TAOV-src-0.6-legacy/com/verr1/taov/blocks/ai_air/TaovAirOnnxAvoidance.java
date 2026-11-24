package com.verr1.taov.blocks.ai_air;

import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;
import ai.onnxruntime.OrtSession.Result;
import ai.onnxruntime.OrtSession.SessionOptions;
import ai.onnxruntime.OrtSession.SessionOptions.OptLevel;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.ai.air.pivots.CollideContext3d;
import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class TaovAirOnnxAvoidance {
   private static final int NUM_RAYS = 16;
   private static final int OBS_DIM = 27;
   private static final double MAX_RANGE = 120.0;
   private static final double DANGER_DISTANCE = 18.0;
   private static final double GROUND_DANGER_CLEARANCE = 5.0;
   private static final double NOMINAL_GROUND_CLEARANCE = 14.0;
   private static final double MAX_YAW_OFFSET = Math.toRadians(55.0);
   private static final double MAX_PITCH_OFFSET = Math.toRadians(35.0);
   private static final double SQRT_2 = Math.sqrt(2.0);
   private static final float[][] RAY_ANGLES = buildRayAngles(16);
   private static final TaovAirOnnxAvoidance.OnnxSessionHolder SESSION = new TaovAirOnnxAvoidance.OnnxSessionHolder();

   private TaovAirOnnxAvoidance() {
   }

   public static Optional<Vector3d> computeAvoidance(TaovAirAwareness awareness, Vector3dc vIntended) {
      TaovAirOnnxAvoidance.FeatureContext context = buildFeatureContext(awareness, vIntended);
      Optional<float[]> actionOpt = SESSION.infer(context.observation(), awareness);
      if (actionOpt.isEmpty()) {
         return Optional.empty();
      } else {
         float[] action = actionOpt.get();
         Vector3d safeDir = actionToSafeDir(action, context.intendedDir(), context.hazardLevel());
         double actionStrength = clamp(Math.hypot((double)actionAt(action, 0), (double)actionAt(action, 1)) / SQRT_2, 0.0, 1.0);
         Vector3d weightedDirection = safeDir.mul(actionStrength, new Vector3d());
         return Optional.of(weightedDirection);
      }
   }

   private static TaovAirOnnxAvoidance.FeatureContext buildFeatureContext(TaovAirAwareness awareness, Vector3dc vIntended) {
      Vector3d position = new Vector3d(awareness.currentPosition());
      Vector3d currentForward = MathUtils.safeNormalize(new Vector3d(awareness.currentFront()), new Vector3d(1.0, 0.0, 0.0));
      Vector3d currentVelocity = new Vector3d(awareness.currentVelocity());
      double speed = currentVelocity.length();
      Vector3d velocityNorm = speed < 1.0E-6 ? new Vector3d() : currentVelocity.div(speed, new Vector3d());
      Vector3d intendedDir = MathUtils.safeNormalize(new Vector3d(vIntended), currentForward);
      double[] rayNormDists = castRays(awareness, position, currentForward);
      double minRayDist = Arrays.stream(rayNormDists).min().orElse(1.0) * 120.0;
      double rayHazard = clamp((18.0 - minRayDist) / 18.0, 0.0, 1.0);
      double groundClearance = position.y() - awareness.currentHeight();
      double groundHazard = clamp((5.0 - groundClearance) / 5.0, 0.0, 1.0);
      double hazard = Math.max(rayHazard, 0.85 * groundHazard);
      float groundClearanceNorm = (float)clamp((groundClearance - 14.0) / 14.0, -1.0, 1.0);
      float[] obs = new float[27];
      int idx = 0;
      idx = appendVec(obs, idx, currentForward);
      idx = appendVec(obs, idx, velocityNorm);
      idx = appendVec(obs, idx, intendedDir);

      for (double rayNormDist : rayNormDists) {
         obs[idx++] = (float)clamp(rayNormDist, 0.0, 1.0);
      }

      obs[idx++] = 0.5F;
      obs[idx] = groundClearanceNorm;

      for (int i = 0; i < obs.length; i++) {
         obs[i] = (float)clamp((double)obs[i], -1.0, 1.0);
      }

      return new TaovAirOnnxAvoidance.FeatureContext(obs, intendedDir, hazard);
   }

   private static int appendVec(float[] obs, int idx, Vector3dc v) {
      obs[idx++] = (float)v.x();
      obs[idx++] = (float)v.y();
      obs[idx++] = (float)v.z();
      return idx;
   }

   private static double[] castRays(TaovAirAwareness awareness, Vector3dc origin, Vector3dc forward) {
      TaovAirOnnxAvoidance.Basis basis = bodyBasis(forward);
      double[] dists = new double[16];

      for (int i = 0; i < 16; i++) {
         float yaw = RAY_ANGLES[i][0];
         float pitch = RAY_ANGLES[i][1];
         Vector3d rayDir = rayDirection(basis, (double)yaw, (double)pitch);
         Vector3d end = new Vector3d(origin).fma(120.0, rayDir);
         double hitDist = CollideContext3d.collideDistance(awareness.cachedWorld(), origin, end, 3);
         dists[i] = clamp(hitDist / 120.0, 0.0, 1.0);
      }

      return dists;
   }

   private static Vector3d rayDirection(TaovAirOnnxAvoidance.Basis basis, double yaw, double pitch) {
      double cosPitch = Math.cos(pitch);
      Vector3d d = new Vector3d(basis.forward())
         .mul(cosPitch * Math.cos(yaw))
         .add(new Vector3d(basis.right()).mul(Math.sin(yaw)))
         .add(new Vector3d(basis.up()).mul(Math.sin(pitch)));
      return MathUtils.safeNormalize(d, basis.forward());
   }

   private static Vector3d actionToSafeDir(float[] action, Vector3dc intendedDir, double hazardLevel) {
      double yawAction = clamp((double)actionAt(action, 0), -1.0, 1.0);
      double pitchAction = clamp((double)actionAt(action, 1), -1.0, 1.0);
      double steerBoost = 1.0 + 1.35 * clamp(hazardLevel, 0.0, 1.0);
      double yawOffset = yawAction * MAX_YAW_OFFSET * steerBoost;
      double pitchOffset = pitchAction * MAX_PITCH_OFFSET * steerBoost;
      Vector3d forward = MathUtils.safeNormalize(new Vector3d(intendedDir), new Vector3d(1.0, 0.0, 0.0));
      TaovAirOnnxAvoidance.Basis basis = bodyBasis(forward);
      Vector3d yawed = rotateAxis(forward, basis.up(), yawOffset);
      Vector3d rightAfter = MathUtils.safeNormalize(new Vector3d(basis.up()).cross(yawed), basis.right());
      Vector3d pitched = rotateAxis(yawed, rightAfter, pitchOffset);
      return MathUtils.safeNormalize(pitched, forward);
   }

   private static float actionAt(float[] action, int idx) {
      return action.length > idx ? action[idx] : 0.0F;
   }

   private static TaovAirOnnxAvoidance.Basis bodyBasis(Vector3dc forward) {
      Vector3d f = MathUtils.safeNormalize(new Vector3d(forward), new Vector3d(1.0, 0.0, 0.0));
      Vector3d worldUp = new Vector3d(0.0, 1.0, 0.0);
      Vector3d ref = Math.abs(f.dot(worldUp)) < 0.98 ? worldUp : new Vector3d(0.0, 0.0, 1.0);
      Vector3d right = MathUtils.safeNormalize(new Vector3d(ref).cross(f), new Vector3d(0.0, 0.0, 1.0));
      Vector3d up = MathUtils.safeNormalize(new Vector3d(f).cross(right), worldUp);
      return new TaovAirOnnxAvoidance.Basis(f, right, up);
   }

   private static Vector3d rotateAxis(Vector3dc vec, Vector3dc axis, double angle) {
      Vector3d axisNorm = MathUtils.safeNormalize(new Vector3d(axis), new Vector3d(0.0, 1.0, 0.0));
      double cosA = Math.cos(angle);
      double sinA = Math.sin(angle);
      Vector3d term1 = new Vector3d(vec).mul(cosA);
      Vector3d term2 = new Vector3d(axisNorm).cross(vec).mul(sinA);
      Vector3d term3 = new Vector3d(axisNorm).mul(axisNorm.dot(vec) * (1.0 - cosA));
      return term1.add(term2).add(term3);
   }

   private static double clamp(double value, double min, double max) {
      return Math.max(min, Math.min(max, value));
   }

   private static float[][] buildRayAngles(int numRays) {
      int n = (int)Math.ceil(Math.sqrt((double)numRays));
      float lim = 0.65F;
      float[][] out = new float[numRays][2];
      int idx = 0;

      for (int i = 0; i < n && idx < numRays; i++) {
         float yaw = ((float)i / (float)Math.max(n - 1, 1) - 0.5F) * 2.0F * lim;

         for (int j = 0; j < n && idx < numRays; j++) {
            float pitch = ((float)j / (float)Math.max(n - 1, 1) - 0.5F) * 2.0F * lim;
            out[idx][0] = yaw;
            out[idx][1] = pitch;
            idx++;
         }
      }

      return out;
   }

   private static record Basis(Vector3d forward, Vector3d right, Vector3d up) {
   }

   private static record FeatureContext(float[] observation, Vector3d intendedDir, double hazardLevel) {
   }

   private static record ModelSource(byte[] bytes, String description) {
      static TaovAirOnnxAvoidance.ModelSource fromBytes(byte[] bytes, String description) {
         return new TaovAirOnnxAvoidance.ModelSource(bytes, description);
      }
   }

   private static final class OnnxSessionHolder {
      private static final ResourceLocation MODEL_RESOURCE = new ResourceLocation("taov_core", "ml/best_model.onnx");
      private final Object lock = new Object();
      private volatile boolean initAttempted = false;
      private volatile boolean shutdownHookRegistered = false;
      private OrtEnvironment environment;
      private OrtSession session;
      private String inputName = "obs";
      private String outputName = "action";
      private int expectedObsDim = 27;

      Optional<float[]> infer(float[] observation, TaovAirAwareness awareness) {
         if (!this.ensureInitialized(awareness)) {
            return Optional.empty();
         } else if (observation.length != this.expectedObsDim) {
            TaovMod.LOGGER.warn("Air ONNX obs dim mismatch, expected {}, got {}", this.expectedObsDim, observation.length);
            return Optional.empty();
         } else {
            try {
               OnnxTensor input = OnnxTensor.createTensor(this.environment, FloatBuffer.wrap(observation), new long[]{1L, (long)observation.length});

               Optional var13;
               label111: {
                  Optional var7;
                  label112: {
                     try {
                        Result result;
                        label114: {
                           label115: {
                              result = this.session.run(Map.of(this.inputName, input));

                              try {
                                 OnnxValue output = (OnnxValue)result.get(this.outputName).orElse(null);
                                 if (output == null && result.size() > 0) {
                                    output = result.get(0);
                                 }

                                 if (output == null) {
                                    var13 = Optional.empty();
                                    break label115;
                                 }

                                 float[] action = decodeAction(output.getValue());
                                 if (action.length >= 2) {
                                    var7 = Optional.of(action);
                                    break label114;
                                 }

                                 var7 = Optional.empty();
                              } catch (Throwable var10) {
                                 if (result != null) {
                                    try {
                                       result.close();
                                    } catch (Throwable var9) {
                                       var10.addSuppressed(var9);
                                    }
                                 }

                                 throw var10;
                              }

                              if (result != null) {
                                 result.close();
                              }
                              break label112;
                           }

                           if (result != null) {
                              result.close();
                           }
                           break label111;
                        }

                        if (result != null) {
                           result.close();
                        }
                     } catch (Throwable var11) {
                        if (input != null) {
                           try {
                              input.close();
                           } catch (Throwable var8) {
                              var11.addSuppressed(var8);
                           }
                        }

                        throw var11;
                     }

                     if (input != null) {
                        input.close();
                     }

                     return var7;
                  }

                  if (input != null) {
                     input.close();
                  }

                  return var7;
               }

               if (input != null) {
                  input.close();
               }

               return var13;
            } catch (Exception var12) {
               TaovMod.LOGGER.warn("Air ONNX inference failed, fallback to V0", var12);
               return Optional.empty();
            }
         }
      }

      private boolean ensureInitialized(TaovAirAwareness awareness) {
         if (this.session != null) {
            return true;
         } else if (this.initAttempted) {
            return false;
         } else {
            synchronized (this.lock) {
               if (this.session != null) {
                  return true;
               } else if (this.initAttempted) {
                  return false;
               } else {
                  this.initAttempted = true;

                  boolean var10000;
                  try {
                     this.environment = OrtEnvironment.getEnvironment("taov-air-avoidance");
                     TaovAirOnnxAvoidance.ModelSource source = locateModel(awareness);
                     String sourceDescription = source.description();
                     SessionOptions options = new SessionOptions();

                     try {
                        options.setOptimizationLevel(OptLevel.ALL_OPT);
                        options.setInterOpNumThreads(1);
                        options.setIntraOpNumThreads(1);
                        this.session = this.environment.createSession(source.bytes(), options);
                     } catch (Throwable var10) {
                        try {
                           options.close();
                        } catch (Throwable var9) {
                           var10.addSuppressed(var9);
                        }

                        throw var10;
                     }

                     options.close();
                     this.inputName = this.session.getInputNames().stream().findFirst().orElse("obs");
                     this.outputName = this.session.getOutputNames().stream().findFirst().orElse("action");
                     NodeInfo nodeInfo = (NodeInfo)this.session.getInputInfo().get(this.inputName);
                     if (nodeInfo != null && nodeInfo.getInfo() instanceof TensorInfo tensorInfo) {
                        long[] shape = tensorInfo.getShape();
                        if (shape.length >= 2 && shape[1] > 0L) {
                           this.expectedObsDim = (int)shape[1];
                        }
                     }

                     TaovMod.LOGGER.info("Loaded air ONNX avoidance model from {}", sourceDescription);
                     this.registerShutdownHookIfNeeded();
                     var10000 = true;
                  } catch (Throwable var11) {
                     this.session = null;
                     TaovMod.LOGGER.warn("Failed to init air ONNX model, fallback to V0", var11);
                     return false;
                  }

                  return var10000;
               }
            }
         }
      }

      private void registerShutdownHookIfNeeded() {
         if (!this.shutdownHookRegistered) {
            synchronized (this.lock) {
               if (!this.shutdownHookRegistered) {
                  try {
                     Runtime.getRuntime().addShutdownHook(new Thread(this::closeQuietly, "taov-air-onnx-close"));
                     this.shutdownHookRegistered = true;
                  } catch (IllegalStateException var4) {
                  }
               }
            }
         }
      }

      private void closeQuietly() {
         synchronized (this.lock) {
            if (this.session != null) {
               try {
                  this.session.close();
               } catch (Exception var18) {
                  TaovMod.LOGGER.debug("Failed to close ONNX session cleanly", var18);
               } finally {
                  this.session = null;
               }
            }

            if (this.environment != null) {
               try {
                  this.environment.close();
               } catch (Exception var16) {
                  TaovMod.LOGGER.debug("Failed to close ONNX environment cleanly", var16);
               } finally {
                  this.environment = null;
               }
            }
         }
      }

      private static float[] decodeAction(Object value) {
         if (value instanceof float[]) {
            return (float[])value;
         } else {
            if (value instanceof float[][] action2d && action2d.length > 0) {
               return action2d[0];
            }

            if (value instanceof double[] actionDouble) {
               float[] out = new float[actionDouble.length];

               for (int i = 0; i < actionDouble.length; i++) {
                  out[i] = (float)actionDouble[i];
               }

               return out;
            } else {
               if (value instanceof double[][] action2dDouble && action2dDouble.length > 0) {
                  double[] row = action2dDouble[0];
                  float[] out = new float[row.length];

                  for (int i = 0; i < row.length; i++) {
                     out[i] = (float)row[i];
                  }

                  return out;
               }

               return new float[0];
            }
         }
      }

      private static TaovAirOnnxAvoidance.ModelSource locateModel(TaovAirAwareness awareness) throws IOException {
         MinecraftServer server = awareness.world().m_7654_();
         if (server == null) {
            throw new IOException("Cannot load ONNX model: server is null.");
         } else {
            ResourceManager resourceManager = server.m_177941_();
            Optional<Resource> modelResource = resourceManager.m_213713_(MODEL_RESOURCE);
            if (modelResource.isEmpty()) {
               throw new IOException("ONNX resource not found: " + MODEL_RESOURCE);
            } else {
               TaovAirOnnxAvoidance.ModelSource var5;
               try (InputStream stream = modelResource.get().m_215507_()) {
                  var5 = TaovAirOnnxAvoidance.ModelSource.fromBytes(stream.readAllBytes(), "resource:" + MODEL_RESOURCE);
               }

               return var5;
            }
         }
      }
   }
}
