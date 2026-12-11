# HUD 操作、吊舱与 PAC 爆炸排查（12-11 至 12-12）

执行：本会话 Codex；integrate-sead-dead-20261210，基线 2dcc8b9cf，保留 R1–R4。

## 用户要求与改动
- 12-12 追加 PAC 强制 CD：同节点 PAC-2/PAC-3 共用 80 tick，实际 confirmed 后起算，pending/取消不启动；pacNextLaunch 使用持久化战役时钟，旧档缺键默认 0，其他节点独立。原有制导在途/失锁约束保留。追加边界/NBT 检查；用户明确要求主动合入 integrate-20261014。
- 两种吊舱均异常：当前 VS 2.4.11 没有 setPositionVS，正式包相机是 m_90584_；旧回退只反射开发名并吞异常。复用 CameraPositions，定位失败明确退出。相机在 VS 更新本帧 renderTransform 后求解一次；STAB 使用本帧镜头位置。
- 干扰弹不是高速限定：HUD 清单能取弹数，但 LaserPodRackScan.fire → MunitionLoad.canFire → slotAt → beOf 跳过固定船坞 BE，classify 把弹数判零。仅为干扰弹补已有 BE 只读回退（同现有中型火箭巢），不改权限/库存/CD。先前提前扫描猜测已撤销。
- combined_rack_4 同型弹按种类/自定义呼号聚合，显示 ×数量，仍保存每枚的真实挂架地址与 rail；发射后保持同组并选择下一枚有弹的 rail。
- ARM 自动选择视场内最贴近预瞄光轴的辐射源，按角距离排序，不按距飞机远近；首次自动捕获，改锁间隔 10 tick（0.5 秒），无新源时保留原记忆规则。K 不再循环覆盖自动选择。
- HMS 只在 F 时按方框筛选，框内优先距离机体近的目标；保留自身子船/友军防护。重复扫描是幂等锁定，空框不清除已有锁。取消每帧遍历所有船只；移除普通中央十字，保留 EO/HMS 框。
- 主协议 385（HMS scan source=2），ext 16（ARM 自动选择语义）；客户端与服务端须同版。

## 实际证据
- 新样本 C:/Users/3k9s/Desktop/7hLAbQQVBJ.sparkprofile：仅 Render thread，98524ms 采样；HUD 9364ms，武器栏 6080ms，其中图标 4216ms。粒子渲染约 804ms、明确 explosionlarge tick 16ms。不能从全程比例推导爆炸瞬间根因或 FPS 已修复。
- 增加按需 combat_* 帧探针：服务端起爆调用耗时/PAC事件数、客户端特效包数/创建耗时、冲击波提交耗时、武器栏/图标耗时。与现有 GC、服务器 tick、场景分段、交换缓冲时间共同记录；无同步写盘/额外线程，默认关闭。服务端列仅本机整合服有效，不是 GPU 计时。
- 使用 /radar_farmesh trace start stacks，复现 PAC 爆炸后 /radar_farmesh trace stop；生成 farmesh-flight-*.txt 和 *-frames.csv。PAC 根因仍待带事件标记的实机记录，不允许写成已解决。
- 光电生产数学 2429 检查过；HUD 新生产方法 18/18，旧源码对照 8 项失败，覆盖有弹误判、合并及连续选管；HMS 13/13；ARM 旧源码边界检查更新为新需求后 40/40；R3 两种模式各 11805 通过。
- 完整 reobfJar/sealCores 已通过；PID10824随后退出，已安全替换并回读。实机视角/发射、HMS 画面与服务器姿态一致性、PAC 帧数、专服运行均待验。

## 未完成验收
PAC 卡顿必须得到事件与慢帧对应证据再修实际热点；当前探针不是性能修复。两型 BODY/STAB 高速转弯、干扰弹固定船/组装器、四联连续发射、ARM 自动换源、HMS 空框/同目标/近目标均需实机确认。

## 最终交付记录
- 源码72fc2faa87c38a8eca236c705bc40eea024dfbe1；integrate-20261014 从9c07e6e6454c快进至该提交，GitHub API非强推并回读一致，R1–R4基线祖先核验通过。
- PAC生产生命周期/NBT 77项通过。新增独立节点检查首次误用了前文故意保留pending的节点，清理测试夹具后通过；没有放宽生产条件。
- JAR c730b05d66396401c70e219c0f1f5221d42ed59bac3cf4ee569d75f1d761aa58，路径 D:\CodexBuilds\releases\hud-pac-20261212-003358\early-warning-0.1.7.0.jar；封存、内嵌commit及clean标志通过。候选包本地附样本7hLAbQQVBJ与摘要，未将原始样本新增上传GitHub。
- 00:35 检测游戏全部退出，备份旧27CE2B18并覆盖海猴为C730B05D，hash回读一致；备份在同发行目录 previous-early-warning-0.1.7.0.jar。无入库/蓝图变更，专服未同步。
- 探针默认关闭/停止清零、4000并发事件无丢失、计时与CSV宽度检查通过；PAC伤害爆炸与失锁自毁分别计数。
- workspace check 仍报告原有交接总预算及6篇既有经验超限；本次新增经验在限额内，不改写其他任务内容。
