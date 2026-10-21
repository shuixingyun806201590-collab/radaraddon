# 塔吊 / 龙门吊美术资源

- 状态：GPT 首版美术完成，待用户外观反馈及 Claude 接入审查；未游戏验证。
- 构建负责人：本会话 GPT；源码基线 `art/cranes-20261021 @ 19c0c2316ec70c48cebde7bcae8926893206d6b6`，需求卡来源 `origin/integrate-20261014 @ 9cdff73c`。
- 来源：用户 10-21："开始做塔吊，美术资源给 GPT 做，还想做个龙门吊"
- 执行：GPT（美术）；只交美术，不改 `src/main`，不构建游戏包，不碰三包
- 审查：Claude Opus 5.5（接入时核对朝向、尺寸、贴图）
- 交付分支：`art/cranes-20261021`，目录 `art/cranes/`，参照 `art/vikhr` 的结构（README、构建脚本、预览图、校验 json）
- 玩法设计：[起重机任务卡](2026-10-21-cranes.md)。方块 ID 与方块状态已定，模型必须按下面的朝向约定出

## 1 风格

现代港口和工地起重机：黄色（RAL 1003/1007）配灰色结构、黑黄警示条、白色驾驶室。贴图是 Minecraft 风格的像素图，每格 16px，细节件可以用 32px，不透明，不要半透明。

## 2 功能方块（必须，Blockbench Java Block 模型 + 贴图）

每个方块单独一个 `.bbmodel`，导出 Java JSON 模型。元素坐标允许在 -16..32 之间。在 `mount_contract.json` 写清楚原点和挂接面。

| ID | 作用 | 朝向约定（按这个方向出原始模型） |
|---|---|---|
| `crane_trolley_drive` | 小车 / 大车驱动：一台带滑轮的电机，钢索从挂接面引出 | 原始模型：挂接面朝下（DOWN），行走方向朝北（N）。我们会用方块状态 x 旋转 0/180、y 旋转 0/90/180/270 得到 8 种。模型上有一个指示行走方向的箭头或滑轮朝向 |
| `crane_hoist` | 起升卷扬：钢丝卷筒加滑轮组，钢索从挂接面引出 | 原始模型：朝下（DOWN）。6 向只用 x/y 旋转 |
| `crane_hook` | 吊钩滑轮组：黄黑条纹，下方带钩子；第二期用来抓货 | 原始模型：钩子朝下，水平四向 |

另外交一张 `crane_cable` 贴图：16×16 可平铺的钢丝绳贴图，我们在代码里画成细条。

## 3 外观套件（建议，普通方块）

| ID 建议 | 说明 | 方块状态 |
|---|---|---|
| `crane_lattice` | 格构柱 / 臂节（塔身、吊臂通用），四角立柱加斜撑 | `axis` x/y/z（像原木） |
| `crane_lattice_tip` | 臂端 / 塔帽收尖段 | 水平四向 |
| `crane_counterweight` | 配重块（混凝土加警示条） | 无 |
| `crane_cab` | 驾驶室玻璃面板（白框蓝玻璃，不透明着色） | 水平四向 |
| `crane_girder` | 龙门吊箱形主梁段 | `axis` x/z |
| `crane_leg` | 龙门吊支腿段 | `axis` y |
| `crane_rail` | 起重机轨道（压在地上的钢轨，含枕木） | `axis` x/z，高度 2–4px |
| `cargo_container_*` | 集装箱面板（瓦楞侧板、门板、角件），可拼成 1×1×2 到 3×3×6 | 水平四向 |

## 4 交付清单

- 上面每个方块的 `.bbmodel`、Java JSON、PNG 贴图；`mount_contract.json`（原点、挂接面、行走方向）。
- 两张组合预览：
  - 塔吊：塔高约 20 格、臂长约 24 格、带驾驶室；
  - 龙门吊：跨度约 16 格、高约 12 格、在轨道上。
  只是用套件摆出来的效果图，不进游戏。
- 吊钩 / 卷扬 / 小车驱动的多角度预览。
- 校验：正体积、六面 UV、贴图不透明、元素坐标不越界。

## 5 接入方（Opus）

- 只替换 `assets/radaraddon/models/block/crane_*.json` 和 `textures/block/crane_*`，方块状态旋转由我们写。
- 外观套件需要新注册方块，由 Opus 注册（新 ID，不改旧 ID）。

## 6 GPT 交付记录

### 用户最新缩减要求（2026-10-21，优先于本卡原始整机范围）

- Owner：GPT；隔离目录 D:/5-tor-reference；分支 art/cranes-20261021；基线 302159df。
- 用户再次纠正：轨道为 1×1×1 两根工字钢配木梁；龙门吊走行轮组外观宽 1 / 长 3 / 高 2、上层碰撞箱宽 1 / 长 3 / 高 1，中心块在上层中间。独立电机保留。以 `art/cranes/modules/` 为准，不要求接入旧整机和其它装饰件。
- 后续配色修改：三个模块改为棕色外壳配灰色金属，标识条同步棕灰；原整机草稿配色保持原状。只更新贴图生成配色及预览，不改几何或挂接点。
- 新美术名 crane_track_1 / crane_bogie / crane_motor；之前的长轨和吊挂小车解释已撤回，旧文件从当前交付目录移除。只更新资产名，不擅自变更已有注册 ID。
- BBmodel / Java JSON / 16px PNG 与挂接约定均在新目录；只改 art/cranes 和本卡，不改游戏源码、不打包部署。
- 最新单件预览：http://127.0.0.1:8783/modules/preview/ 。安装方向展示不等于游戏放置功能已接入。

### 之前的完整套件草稿（保留记录，不作为本次接入清单）

- 目录 `art/cranes/`，15 份 Java Block BBmodel、15 份 JSON、全部 16px 不透明 PNG，钢索贴图 `crane_cable.png`。
- 3 个功能件、7 个吊机外观件、5 个集装箱面板全部完成；两种整机组合和功能件三视角 PNG 在 `preview/`。
- `mount_contract.json`：驱动 DOWN / NORTH，卷扬 DOWN，钩向下；各外观件原始方向及挂接点。源码钢索从中心起画，美术出口位于 DOWN 边界，仅作为渲染挂接约定，不改变位移语义。
- 自检证据：`validation.json`（176 正体积元素、六面 UV、16px 全不透明、范围与合法旋转）；`preview/blockbench-check.json`（实际导入并重导位置/UV 对照）；`preview/browser-check.json`（页面无错误）。不替代 Claude 独立审查。
- 交互预览 `http://127.0.0.1:8783/preview/`。没有修改 `src/main`，未编译 jar，未部署三包，未在游戏内验证。
- 用户同轮要求的纯托盘另在 `art/supply_pallet/models/empty_pallet/`，GLB 与 Free 格式 BBmodel，不混入本卡 Java 方块件。
