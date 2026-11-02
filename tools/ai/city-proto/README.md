# 城镇笔刷原型（仅预览，不是模组代码）

用户 10-31 要的"鹿特丹式"城镇。Python 原型，只出预览页，游戏里还没有。移植成 Java 要另开任务卡（计划 11-02 起）。

- `city_proto4.py`：第 4 版。贴地形的山城和海崖城、不规则街道、楼梯巷、小广场；商港；海军基地。用 `city_buildings4.py` 的房型、`city_terrain.py` 的地形和街道、`city_mods.py` 的 Create 0.5.1 / CBC 5.8 方块（炮台、弹药架、传动轴、锅炉、风车、龙门吊）。
- `city_proto2.py` / `city_proto3.py`：前两版，第 4 版仍复用其中的 `World`、`Local` 和方向常量。`city_proto.py` 是第 1 版。
- `build_page.py` + `template.html`：把视图 JSON 和材质图集打成预览页。

用法：

```
python city_proto4.py data4.json
python build_page.py <客户端 jar 解出的 assets/minecraft/textures/block> data4.json template.html out.html
```

`build_page.py` 需要 Pillow 和一份本地的 1.20.1 客户端材质（不入库）。Create/CBC 方块的材质需另外从两个模组的 jar 中取。
