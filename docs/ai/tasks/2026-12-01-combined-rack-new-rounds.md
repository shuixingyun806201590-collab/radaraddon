# 复合挂架新弹与统一离架过渡

- Owner / 构建负责人：本会话 Codex；工作树 D:/CodexBuilds/radar-import-1201；分支 feat/imported-r73-agm84-20261201；源码基线7298f8ac7。
- 用户授权：另外三种远程空空弹统一离架动画，新接入弹药可用双/三/四联复合挂架。
- 范围：AIM54/AIM260/R37M的复合架冷离架生命周期及客户端过渡；新增 light_ir_a/b/c、medium_radar_a、air_medium_antiship 的混装、外观、精确发射与掉落。原母/子架几何与贴图保留，游戏台架归HSE，不覆盖运行包。
- 新空空弹使用独立复合导轨身份80～83，行为映射到原13/16/20，避免相同制导家族换弹后旧请求发错弹。反舰弹使用独立身份84（原单架60不变），复合架工厂按RackRound精确取AIR_MEDIUM_ANTISHIP，不生成舰射HARPOON。
- 主协议380，包注册不变；新增枚举名只追加，旧NBT和rail状态保留。三种架均支持14种轨道状态（空+13弹），需要检查资源、联机逐轨身份和运行时内存/资源加载。
- 具名弹只在复合架出生时标记统一冷离架；原单架/舰射不改变。Fleet渲染使用同一RackReleaseVisualClient，Cruise处理加入带标记弹的冷离架抑制/点火，保留各自目标分类和飞行参数。
- 源码提交：eb710d765b1639286ef000e9bb714c003adb4dc3。完整 reobfJar + sealCores 通过；封存r/p/f齐全，无Work.class，build.properties/Manifest同源、dirty=false；主380，注册数量251不变。
- 候选：C:/Users/3k9s/.codex/build-cache/radar-import-1201/missiles-hmg-racks-eb710d765.jar；SHA256 52F6306BE29422D00CB6D5FCFDAB60928BB67C6BAB2914C4062C033B7F41A5C3。
- 验证通过：test_combined_racks资源165424组合，实际编译Java41356混装/过期请求精确拒绝/五种生产编解码（含新码80～84）；test_rack_launch_seat全部通过（含运动/离架姿态数值与变异反例）；test_aam_fire_gate、test_fleet_flight通过；test_fcr_weapon_split替身652项+接线95项通过。
- 测试返修：旧火控测试把SEA_SPARROW/新增空射反舰当作旧枚举，同时假定cells是包尾；按已存在的实际分类和追加rail字段修正，未删检验。追加导入资源检查时sam_models目录初次写错，修正路径后通过。
- 原序列保留：双联左→右，三联左→右→中，四联左上→右上→左下→右下；空轨跳过；指定轨精确发射；红石上升沿一次一发。
- 未部署；游戏台架HSE独占。客户端/专服同包实测、飞行姿态与贴图显示、14态枚举增加后的加载内存开销待验。复合架使用原有0.65挂载显示比例，未另做飞行模型大小/滚转角缩放过渡，沿用原空空弹离架标准。
- 构建日志：C:/Users/3k9s/.codex/build-cache/radar-import-1201/racks-expanded-final-build.log；真实编解码日志同目录racks-expanded-wire.log。

## 合入整合线（2026-12-01）
- 用户追加要求：完成后主动合线，不仅停留在功能分支。本轮目标为项目当前整合线origin/integrate-20261014；origin/main仍在10月旧版本，不擅自把两条线混同。
- 已fetch核对：整合线b9e701f43为本分支祖先（左/右0/159），无需解决源码冲突；本分支包含先前HSE整合基线及本用户的导弹、机枪、复合架修改。
- 采用普通fast-forward推送，禁止强推。代码与已验证的eb710d765一致，仅补测试及交付记录；不重复构建相同游戏源码。既有构建、封存与回归证据沿用上文。
- 仅更新GitHub整合线，不修改D:/5及HSE工作树，不替换正在运行的游戏包；实机待验项仍保留。
