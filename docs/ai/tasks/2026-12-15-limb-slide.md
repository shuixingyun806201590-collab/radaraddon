# 机械肢侧坡与自动伸缩
3af7864af0ec9a1578199d144f712f7e6c14e711 含 fb5ee240d，limb_drive 10、craft_input 4，两端同步。海猴运行中未覆盖，实机待验。
包 D:\CodexBuilds\releases\limbslide-20261215-021638\early-warning-0.1.7.0.jar SHA256 34771c8f66d01d9e9abbbfb981ccc3159835e6b6a19da872c71b5911c32f782d

- CoreSim 同一 four bank speed=5 secs=15 最大偏航 82.28° → 2.27°，前进 33.19 → 63.66。check_banks.py 9/9，check_slopes.py 10/10，SlideTest 32/32。仿真不包含真实 VS 负载。
- 实测需在两关节之间沿基座朝向贴紧下一关节中心线放伸缩臂，每肢首组最多16节。检查上下坡、横坡换向、触手远近目标切换、套筒避障和旁观者同步。
