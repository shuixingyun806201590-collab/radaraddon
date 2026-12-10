# 战区飞行 TPS / 帧率停顿

- 执行/构建：本会话 Codex；独立审查 review_pac；源码基线 integrate-sead-dead-20261210 @750307567，现装529ca4787d33 / C6405611。
- 用户要求：战区新/旧区域飞行均需流畅；暂无法补客户端 Spark。不能把局部优化或编译通过写成流畅已验收。
- 输入：用户 farmesh-flight-1796922751492.txt / frames.csv；Spark https://spark.lucko.me/HDNLNkAU7J，原始采样与调用树在 build/perf-20261211。latest.log 分组后读取同时间段。
- 81.8s/2547帧，均32.10ms、1%low6.4、max431.51ms，108次GC累计计数5839ms（不可直接等同全部停顿）。最长两帧Render CPU328/265ms；Spark仅Server thread，无客户端函数采样，客户端根因仍待定。
- 服务端107320ms采样：约12%在tickChunk的生物群系读取等块；4.5%乘员findSupportingBlock等块；4.5%其他Entity.baseTick等块；2.7%草蔓延等块。37.2%的park是服务器正常等待，不能一起归为阻塞。日志01:16:42报落后4967ms。
- 本阶段：限定天气getBiome调用的只读scope，保留VS坐标转换、BiomeManager和原版uncached回退；限定移动CreateSeat乘员的findSupportingBlock只查就绪世界列。不得放宽全局RiderNoWait的hasChunk守卫（历史CC空BE崩溃）。不改天气开关、地形/区块票、存档或雷达筛选。
- 验证：scope嵌套/异常/线程隔离、真实生产hook及loaded/missing/shipyard/非乘员边界、编译封存、独立审查；游戏在运行，完成候选后才请求安全退出。客户端额外阻塞与草蔓延保留待确认，不能宣称全部问题已解决。

## 用户补充与自主实机
- 用户明确追加目标：约100m/s，低于300m并转弯机动掉帧；PAC发射后TPS卡顿。无需再问问题，自行读日志、技术卡并运行测试。已读TK-017与现有Windows完整包台架；原进程已自行退出，不强杀或修改正式世界。
- 原世界`新的世界`，种子1035533366142517453，主世界战区；单PAC测试已启用，节点1=(8861,78,13295)。原玩家最后位置约(7859,95,13301)。日志有PAC2/PAC3_MSE/S400_9M96E2发射爆炸，城市/道路线程及约5000物理体素区块。
- 冻结独立世界副本和原日志/帧文件/529ca4787d33安装包于D:/CodexBuilds/flight-stalls-1211；1421MiB，世界不使用硬链接。每轮再完整复制，mod依赖只读复用。
- Spark VM参数证实Java21.0.7、G1/15GiB、32MiB region/50ms pause goal。既有台架原是ZGC，已改成此次实际G1参数；画质配置沿用13/6视距与VSync，窗口1600×900单独记录。
- 新探针真实VMod F15C AC0蓝图→真实坐席→CraftSessions100m/s，控制准星连续转向约700m半径、230m高度；低空与PAC两例。PAC例调用真实/campaign test pac流程，等待清理；统计实际导弹/飞行轨迹，JFR含Render/Server/物理与GC。测试探针在外部台架，待稳定后归档，不进发行jar。
- 窄修复：天气仅BIOMES,false，优先FULL并保留holder已完成BIOMES future（不挂票/不join）；支撑只在onGround且movement=null的移动CreateSeat玩家原findSupportingBlock内。正常地面/VS碰撞/下船/远列不变，未知支撑记录可暂空。独立49生产方法检查及750307567旧码反例通过；compileJava通过。Mixin正式命中及性能收益等待实机。

## 第二轮诊断 / 尚未验收
- 初始三轮探针错误使用level.players第一个元素，命中AiBoundFakePlayer；飞行和客户端视角未绑定真实HseBench。所有FPS/TPS成绩作废，不作为A/B验收。第三轮有S400发射，但也不是有效PAC对照。新探针按真实玩家类型和HseBench名字筛选，并记录客户端坐席/坐标；PAC改按实际位置维持节点700m圆周，避免TPS降低把按tick转向航线拉长。
- 初始JFR仅作热点线索：DH地形采样ThreadLocalMap.Entry估计多GB分配；道路worker持续getBaseColumn重建NoiseChunk；机载挂载模型占Render采样较多。不能把分配权重当精确实际分配或把线程采样当全部帧耗时。
- 扩大本会话范围：TerrainWorldSnapshot.close保留null槽、SamNode普通draw改SamMeshVertices完整顶点接口。快照真实生产类独立25项生命周期新旧均过；每次绑定64B→32B微测，不保留world/snapshot/scope。模型真实MC默认接口500项位置/法线/颜色/UV/light/overlay/顺序相同；独立审查实际Embeddium/Oculus完整接口仍触发endVertex扩展。尚无游戏收益结论。
- 显式Shadow别名m_8364_已按真实SRG字节码核对；此项目发行jar无refmap，不能依赖默认remap。构建与真实启动待验。

- 候选源码d6638c07dda7 / clean，reobfJar+sealCores通过，SHA256 0869c4306a5b095ee909fd27c812772ae00ed65209f016144c6415ece70a6955；仅外部隔离测试，未部署正式包。最终jar显式Shadow别名已核验；候选真游戏已加载世界并真实HseBench驾驶。
- 020806基线真实玩家起飞50tick被近距S400/TOR击毁，记录INCOMPLETE，不作为A/B。后续PAC改为3000m距离、飞行300tick后调用真实重置；需确认实际节点和PAC2/PAC3参与，不能只看全局导弹数。
- 021946候选低空位于大陆海岸，截图确认F15与真实相机；首圈出现减速。仍需同探针原包对照，以及大陆腹地/新区域和PAC发射场景，不能仅凭海岸环绕验收。
- workspace.py check存在历史交接/经验长度超限，未扩大任务去重写其他会话记录。

- 有效海岸A/B（同探针、真实HseBench、END2200、tick300起）：原包022514平均40.73FPS、1%low7.12、35帧>100ms、墙钟TPS18.75、最大tick事件3.75s；候选021946平均40.16、low5.08、89帧>100ms、TPS17.06、最大11.76s。仅一对且轨迹受卡顿影响，不支持候选整体收益；禁止以旧作废样本报提升。GC事件原111次/5.14s→候选89次/4.22s，仍未解决流畅性。
- 候选tick328按epoch/nano与JFR窗口对应18:22:52.617–18:23:04.377Z；Server阻塞栈Entity.handler$bej000$baseTick→Level.getBlockState→同步等块。debug.log混入列表+实际sliceanddice-forge-3.2.0.jar字节码定位WET_AIR灭火判断。新增owner范围compat/WetAirReadTransform、MixinEntityWetAirNoWait、plugin+json：指纹+MixinMerged来源限定单一调用，真实移动乘员缺失脚下世界列只延后湿空气判定，保留已加载/客户端/普通实体/船坞读取。
- 正则匹配merged handler方案经独立审查否决：Mixin0.8.5 MemberMatcher maxMatchCount为MAX，InjectionInfo跳过MixinMerged方法。改用已有Canary式postApply单调用桥接，不用require=0掩盖未命中。第二候选仍在验证构建，未部署。
