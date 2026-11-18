# CREW-P3 炮手：容器真客户端测试台（TK-017）

卡：`docs/ai/tasks/2026-11-18-crew-p3-gunner.md`。

## 组成
- `build_p3.sh.txt`：用 P1/P2 的车组测试模组（`testmods/crew`），加本分支的真源码编成一个 jar。
  - 真源码：`crew`（不含 `crew/backend`；测试台没有 TAOV，炮用记录用后端）、`hullwalk`、`para`、`parachute`（经 PA-2 的 `pa2files.sh`，用 `PA2SRC=` 指到本分支）、`client/CameraPositions`、`client/vehcam/*`、`mixin/MixinPlayerCrewShift`。
  - 测试台替身：CAM-1 的 `camstub`（`TrackDriveFx`、`ObserverController`、车轮基类）和 `CamTestWheel`（让仿真车算地面车辆，CAM-1 跟车镜头才会工作）；`CameraOwnership-benchstub.java.txt`，保留 CAM-1 与 P3 两行真逻辑；`ParaP2Jump.java.txt`，整合线还没有 PA-2，探针钩子看到的是空壳。
  - 测试台的 mixin 配置加 `MixinPlayerCrewShift` 和 VS 镜头 mixin。
- 驱动（`-Dcrew.p3=gun`）：
  - `CrewP3Gun.java.txt`（服务端）：建 P1c 仿真坦克，内放箱子，装真实 CBC 物品——3 发穿甲、2 发高爆（1 发有引信、1 发没有：用户 11-18 Q8b 都算）、4 个满药筒（根标签 `Power=4`）；驾驶员、炮手乘员入座，玩家坐车长座。之后杀炮手、发 `/radar_crew leave`；最后一段是用户 11-18 Q9：记录用后端把 owner 设成 AI，玩家先坐车长座，再坐炮手座（接管），中途换成 TAOV 炮控器（不接管），最后离座（AI 收回）。逐项 `CHECK`，末行 `RESULT`。
  - `CrewP3GunClient.java.txt`（客户端）：按真键位。
    - 轻按 = 原版 Shift 加视角键按下 3 刻；按住 = 25 刻；
    - 转视线；左键 = 原版攻击键 click；R = 弹种键 click；
    - 截一张瞄准镜图；记录镜头与瞄准点、跟车镜头状态、状态包里的弹数。
  - `BenchGunBackend.java.txt`：记录用后端。瞄准 10 刻后算到位；开一发后 60 刻，经真实的 `CrewAmmoStore` 从箱子里取出一发弹和一个药筒（真扣）。
- 运行：`JVM_EXTRA="-Dcrew.p3=gun" bash run.sh testmods/p3.jar dl/cbc/createbigcannons-5.8.2-mc.1.20.1-forge.jar`。CBC 5.8.2 来自 Modrinth，自带 RPL。
- 日志节选：`p3excerpt.py.txt <latest.log> <out.txt>`，结果放在 `tools/ai/crew/logs/p3-gun*.txt`。
- `CrewVsTest` 在 `crew.p3` 下也不跑。它会另建船和座位，干扰本场景。
