# 柳叶刀像素美术与发射架

- Owner / 构建负责人：本会话 GPT；仅美术，不构建游戏包。
- 源码提交：art/lancet-20261024，基线 art/cranes-20261021@4e208d2c；美术提交以本卡所在 Git 版本为准。
- 范围：art/lancet/ 与美术目录白名单；不修改 Java、配置、运行包。
- 原创几何，公开双 X 翼柳叶刀展示外观作为参考，不导入第三方网格。
- 产物：整套、独立弹体、空发射架，各含 GLB / glTF / Blockbench / 像素贴图。动画仅为游戏美术演示。
- 用户返修：从整套模型、生成器和预览选项移除控制箱。原 field_controller 历史导出文件留在本地，由目录忽略规则排除，不上传。
- 支架连接点统一由导轨倾斜变换计算；前后横梁、支腿、斜撑、底部纵梁相接，补连接块。
- 验证：三套模型导出 finite=true；Edge 预览加载和切换成功，无页面脚本错误；已检查整体和空架侧视截图。游戏 NOT_RUN，未接入、未打包、未部署。
- 预览：http://127.0.0.1:8784/preview/?rev=connected-2
- 用户授权上传 GitHub；仅上传独立美术分支，不合并整合线、不部署运行包。
- 参考：https://isis-online.org/uploads/isis-reports/documents/Russian_Lancet-3_Kamikaze_Drone_Depends_on_Western_Parts_December_18_2023_FINAL.pdf （仅展示外形与外观照片）。
