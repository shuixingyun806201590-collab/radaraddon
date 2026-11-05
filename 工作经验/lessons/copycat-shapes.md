# 程序生成蓝图里用 Copycats+ 伪装方块（GV-15 轮式步战车）

- 状态：离线几何已对照源码；11-03 实机：不写 Item 全车是空 X 框（已改，带 Item 版运行待验）
- 适用范围：`tools/ai/copycat_shapes.py`、`ifv_blueprint.py`（`ifv_wheeled.nbt`）；2026-11-03
- 检索词：copycat copycats Copycats+ 伪装方块 斜坡 slope slope_layer layer slice beam trapdoor Material Item EnableCT 空框 X 框 蓝图 预览 ACV
- 来源：[GV-15 卡](../../docs/ai/tasks/2026-11-03-gv15-ifv-rcws.md)

## 事实
- 整合包里有 Copycats+（mod id `copycats`）和 Steam 'n' Rails 机车钢：`ai_schematics/default-FV-80.nbt` 等玩家蓝图大量用 `copycats:copycat_layer/slope_layer/slab/byte/slice/...`，材质多为 `railways:*_flat_riveted_locometal`。先从这些蓝图抽调色板和方块实体，别猜 ID。
- 方块实体两种：单材质（slope、slope_layer、layer、slice、vertical_slice、stairs、trapdoor、beam…）= `{"Item": {"id": 材质, "Count": 1b}, "Material": {"Name": 材质}, "EnableCT": 1b, "id": "copycats:copycat"}`；多材质（slab、byte、board、half_layer…）= `material_data` 按部位存。
- **必须写同材质 `Item`**：Create `CopycatBlockEntity.read` 在服务端按消耗的物品校验材质，对不上就重置成底座——GV-15 第一版不写，实机整车空 X 框（用户 11-03 截图）。`ifv_blueprint.py check` 的 `ifvw:copycat-nbt`、`taov:*:copycat-item` 行守着。
- 形状以 `CCShapes`（GitHub copycats-plus/copycats，multiloader 分支）为准：先定义朝南，再 `rotateY(toYRot)`（南 0 / 西 90 / 北 180 / 东 270；90° 映射 (1−z, y, x)），UP = rotateX(90)、DOWN = rotateX(270)，half=top = 上下翻。
  - slope：朝 facing 升高的 45° 楔；half=top 是倒挂楔（facing 一侧满高）。
  - slope_layer：layers ≤ 4 从 0 升到 layers/4 格，> 4 从 (layers−4)/4 升到 1；两格 2 + 6 拼成连续 26.6° 坡。
  - layer：厚 layers×2 px，贴 facing 反面、朝 facing 长（facing=down 是顶板）。
- 车头朝南时：右（+r）= 西，左 = 东，车尾 = 北。
- 中号轮胎前轮满舵胎角扫到离轮胎方块外侧面 4.1 px：前后格的轮拱凹槽要留 ≥ 5 px（layer 5），layer 6 会碰。

## 下次如何验证
`python tools/ai/ifv_blueprint.py render`（检查 + 出图到 `art/ground/ifv_wheeled_*.png`）；`test_ground_blueprint.py` 的 `ifvw:*` / `taov:*` 行；实机刷 `/radar_gv3 spawn ifv wheeled` 看外观。
