# 方块实体渲染器里出现大块黑色多边形：拿着旧的 VertexConsumer 继续写

- 状态：已修（容器录像复现；改后复跑录像 40 秒逐秒抽帧无黑块）；只在容器真游戏里出现过，未发布
- 适用：任何 BER 一次 `getBuffer` 后，中途又画了别的渲染类型（`renderSingleBlock`、别的 `getBuffer`）；2026-11-17；卡 ROT-2b
- 检索词：`黑色多边形` `黑三角` `巨大黑块` `手消失` `BufferSource` `RenderType.cutout()` `Sheets.cutoutBlockSheet` `renderSingleBlock`

## 事实与根因
1. BER 收到的 `MultiBufferSource` 是 `RenderBuffers.bufferSource()`。
   - 只有“固定缓冲”各有自己的构建器：`Sheets.solidBlockSheet / cutoutBlockSheet / translucentCullBlockSheet`、告示牌、箱子、附魔光效等。
   - `RenderType.cutout()` 这类区块层类型**不是**固定缓冲，和其它非固定类型共用一个构建器。
2. 共用构建器切换类型时会先结束上一批。
   - ROT-2b 的写法：先 `vc = buf.getBuffer(RenderType.cutout())`，中间用 `renderSingleBlock` 画 CBCMS 炮管（另一个类型），再用旧的 `vc` 画后面的零件。
   - 后面的顶点就写进了已经换了类型的构建器，按别的格式 / 着色器画出来：录像里镜头前一大片黑色多边形，手不见了。
3. 截图里看不到：`Screenshot.grab` 只取某一帧。要看录像，或连续多帧截图。

## 改法
- 每次画之前现取缓冲。
- 用固定缓冲 `Sheets.cutoutBlockSheet()`（光矛 `LanceModuleRenderer` 一直这么写）。
- `renderModel` 的渲染类型参数传 `null`。

## 无效试法（别再试）
- 怀疑是 x11grab / llvmpipe 录屏撕裂：黑块只在成型炮在画面里时出现，近景、拆散后都没有，和渲染器调用顺序对得上。

## 下次如何验证
`tools/ai/rotary/realgame/giantimpl/run.sh.txt` 加 `GIANT_VIDEO=1` 录像，抽帧看有没有黑块；单看截图不算数。
