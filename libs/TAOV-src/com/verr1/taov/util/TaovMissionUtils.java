package com.verr1.taov.util;

import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovMissionStorage;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.json.RewardEntry;
import com.verr1.taov.foundation.data.mission.json.RewardEntryJsonReloadListener;
import com.verr1.taov.foundation.data.mission.json.TaskEntry;
import com.verr1.taov.foundation.data.mission.json.TaskEntryJsonReloadListener;
import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

public class TaovMissionUtils {
   public static void claimCompletion(int index, ServerLevel level, String key) {
      TaovMissionStorage missionStorage = TaovMissionStorage.get(level);
      TaovMissionUnit mission = missionStorage.get(key).missions.get(index);
      if (mission != null) {
         for (AbstractMissionTask task : mission.tasks) {
            if (!task.completed) {
               return;
            }
         }

         for (AbstractMissionReward reward : mission.rewards) {
            reward.handleReward(level, key);
         }

         missionStorage.get(key).missions.remove(index);
         missionStorage.m_77762_();
         TaovTeamVaultStorage.get(level).m_77762_();
      }
   }

   public static void trashMission(int index, ServerLevel level, String key) {
      TaovMissionStorage missionStorage = TaovMissionStorage.get(level);
      TaovMissionUnit mission = missionStorage.get(key).missions.get(index);
      if (mission != null) {
         if (mission.cancelable) {
            boolean allCompleted = true;

            for (AbstractMissionTask task : mission.tasks) {
               if (!task.completed) {
                  allCompleted = false;
                  break;
               }
            }

            if (!allCompleted) {
               missionStorage.get(key).missions.remove(index);
               missionStorage.m_77762_();
            }
         }
      }
   }

   public static List<TaskEntry> filterTaskByValue(List<TaskEntry> pool, int minVal, int maxVal) {
      List<TaskEntry> list = new ArrayList<>();
      pool.forEach(v -> {
         if (v.value() >= minVal && v.value() <= maxVal) {
            list.add(v);
         }
      });
      return list;
   }

   public static List<RewardEntry> filterRewardByValue(List<RewardEntry> pool, int minVal, int maxVal) {
      List<RewardEntry> list = new ArrayList<>();
      pool.forEach(v -> {
         if (v.value() >= minVal && v.value() <= maxVal) {
            list.add(v);
         }
      });
      return list;
   }

   public static List<TaskEntry> filterTaskByLevel(List<TaskEntry> pool, int minVal, int maxVal) {
      List<TaskEntry> list = new ArrayList<>();
      pool.forEach(v -> {
         if (v.requiredLevel() >= minVal && v.requiredLevel() <= maxVal) {
            list.add(v);
         }
      });
      return list;
   }

   public static List<RewardEntry> filterRewardByLevel(List<RewardEntry> pool, int minVal, int maxVal) {
      List<RewardEntry> list = new ArrayList<>();
      pool.forEach(v -> {
         if (v.requiredLevel() >= minVal && v.requiredLevel() <= maxVal) {
            list.add(v);
         }
      });
      return list;
   }

   public static List<TaskEntry> removeRaskByType(List<TaskEntry> src, String type) {
      src.removeIf(task -> task.typeId().equals(type));
      return src;
   }

   public static Optional<TaskEntry> selectTaskFromPool(List<TaskEntry> src) {
      if (src != null && !src.isEmpty()) {
         ArrayList<TaskEntry> pool = new ArrayList<>(src);
         ThreadLocalRandom rnd = ThreadLocalRandom.current();
         int total = 0;

         for (TaskEntry o : pool) {
            total += Math.max(1, o.weight());
         }

         int r = rnd.nextInt(total);
         int acc = 0;
         int idx = -1;

         for (int i = 0; i < pool.size(); i++) {
            acc += Math.max(1, pool.get(i).weight());
            if (r < acc) {
               idx = i;
               break;
            }
         }

         TaskEntry pick = pool.get(idx);
         return Optional.ofNullable(pick);
      } else {
         return Optional.empty();
      }
   }

   public static Optional<RewardEntry> selectRewardFromPool(List<RewardEntry> src) {
      if (src != null && !src.isEmpty()) {
         ArrayList<RewardEntry> pool = new ArrayList<>(src);
         ThreadLocalRandom rnd = ThreadLocalRandom.current();
         int total = 0;

         for (RewardEntry o : pool) {
            total += Math.max(1, o.weight());
         }

         int r = rnd.nextInt(total);
         int acc = 0;
         int idx = -1;

         for (int i = 0; i < pool.size(); i++) {
            acc += Math.max(1, pool.get(i).weight());
            if (r < acc) {
               idx = i;
               break;
            }
         }

         RewardEntry pick = pool.get(idx);
         return Optional.ofNullable(pick);
      } else {
         return Optional.empty();
      }
   }

   public static List<AbstractMissionTask> rollMissionTasks(String pool, int val, int level) {
      List<AbstractMissionTask> tasks = new ArrayList<>();
      List<TaskEntry> src = TaskEntryJsonReloadListener.INSTANCE.get(pool);
      List<TaskEntry> taskByLevel = filterTaskByLevel(src, Math.max(1, level - 2), level);
      int taskIter = 0;

      for (int taskRemain = val; taskIter < 3; taskIter++) {
         List<TaskEntry> taskByVal = filterTaskByValue(taskByLevel, (int)((double)val / (1.5 + (double)(2 * taskIter))), val / (1 + taskIter));
         Optional<TaskEntry> selectedTask = selectTaskFromPool(taskByVal);
         if (selectedTask.isPresent()) {
            tasks.add(selectedTask.get().template().copy());
            taskRemain -= selectedTask.get().value();
         }

         if ((double)taskRemain / (double)val < 0.2) {
            break;
         }
      }

      return tasks;
   }

   public static TaovMissionUnit generateMission(String pool, int val, int level) {
      TaovMissionUnit mission = TaovMissionUnit.getDefault();
      List<TaskEntry> selectedTasks = new ArrayList<>();
      List<RewardEntry> selectedRewards = new ArrayList<>();
      List<TaskEntry> allTasks = TaskEntryJsonReloadListener.INSTANCE.get(pool);
      List<RewardEntry> allRewards = RewardEntryJsonReloadListener.INSTANCE.get(pool);
      List<TaskEntry> taskByLevel = filterTaskByLevel(allTasks, Math.max(1, level - 3), level);
      List<RewardEntry> rewardByLevel = filterRewardByLevel(allRewards, 1, level);
      int taskIter = 0;

      for (int taskRemain = val; taskIter < 3; taskIter++) {
         List<TaskEntry> taskByVal = filterTaskByValue(taskByLevel, (int)((double)val / (1.5 + (double)(2 * taskIter))), val / (1 + taskIter));
         Optional<TaskEntry> selectedTask = selectTaskFromPool(taskByVal);
         if (selectedTask.isPresent()) {
            selectedTasks.add(selectedTask.get());
            taskRemain -= selectedTask.get().value();
         }

         if ((double)taskRemain / (double)val < 0.2) {
            break;
         }
      }

      int rewardIter = 0;

      for (int rewardRemain = val; rewardIter < 3; rewardIter++) {
         List<RewardEntry> rewardByVal = filterRewardByValue(rewardByLevel, (int)((double)val / (1.5 + (double)(2 * rewardIter))), val / (1 + rewardIter));
         Optional<RewardEntry> selectedReward = selectRewardFromPool(rewardByVal);
         if (selectedReward.isPresent()) {
            selectedRewards.add(selectedReward.get());
            rewardRemain -= selectedReward.get().value();
         }

         if ((double)rewardRemain / (double)val < 0.2) {
            break;
         }
      }

      for (TaskEntry task : selectedTasks) {
         mission.tasks.add(task.template().copy());
      }

      for (RewardEntry reward : selectedRewards) {
         mission.rewards.add(reward.template().copy());
      }

      return mission;
   }

   public static int rollMissionValue(int missionLevel) {
      int val = 1;
      double rnd = Math.random();
      if (rnd < 0.2) {
         val = (int)((Math.random() + 1.0) * (double)missionLevel * 50.0 + 15.0);
      } else if (rnd < 0.6) {
         val = (int)((Math.random() + 1.0) * Math.sqrt((double)missionLevel) * 70.0 + 25.0);
      } else {
         val = (int)((Math.random() + 1.0) * Math.sqrt((double)missionLevel) * 50.0 + 15.0);
      }

      return val;
   }

   public static void updateMissionTask(TaovMissionData missionData, AIVehicleBlackboard blackboard, AIDestroyType destroyType, BlockPos destructionPos) {
      for (TaovMissionUnit mission : missionData.missions) {
         boolean handled = false;
         Iterator var7 = mission.tasks.iterator();

         while (true) {
            if (var7.hasNext()) {
               AbstractMissionTask task = (AbstractMissionTask)var7.next();
               if (!task.addProgress(blackboard, destroyType, destructionPos)) {
                  continue;
               }

               handled = true;
            }

            if (handled) {
               return;
            }
            break;
         }
      }
   }

   public static void updateMissionTask(TaovMissionData missionData, TaovBattleData battle, double contribution, ServerLevel level) {
      for (TaovMissionUnit mission : missionData.missions) {
         boolean handled = false;
         Iterator var8 = mission.tasks.iterator();

         while (true) {
            if (var8.hasNext()) {
               AbstractMissionTask task = (AbstractMissionTask)var8.next();
               if (!task.addProgress(battle, contribution, level)) {
                  continue;
               }

               handled = true;
            }

            if (handled) {
               return;
            }
            break;
         }
      }
   }

   public static List<TaovMissionUnit> rollMissionsFromPool(String pool, int missionLevel, int maxMissions, ServerLevel level, BlockPos pos) {
      List<TaovMissionUnit> missions = new ArrayList<>();

      for (int i = 0; i < maxMissions; i++) {
         TaovMissionUnit mission = generateMission(pool, rollMissionValue(missionLevel), missionLevel);

         for (AbstractMissionTask task : mission.tasks) {
            task.initProcess(level, pos, missionLevel);
         }

         for (AbstractMissionReward reward : mission.rewards) {
            reward.initProcess(level, pos, missionLevel);
         }

         missions.add(mission);
      }

      return missions;
   }
}
