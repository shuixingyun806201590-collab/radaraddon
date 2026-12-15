# 步行机与步态编辑
执行 Codex，审查待实机对照。sead-dead 工作树 4ac4f4cc1。范围 limb、client/Limb、tools/ai/limb。保留多个会话的合线结果。
[用户设计](https://chatgpt.com/space/page_7e13e208bdf08191bb503a7d69c565ff)
验收涉及连按与移动、铰链限位、坡面转向、缺腿与补步、多人权限及交接、步态编辑与模拟、预设与蓝图。
## 操作
在控制台选择步态 / 分工，或乘坐驾驶座及车长座按 G。滚轮缩放，拖背景旋转，点击关节后拖动，数字选择八个循环关键帧。调整后可暂停、半速、复位和拖时间轴。步态库在游戏目录 radar-gaits，另一客户端放入 .gait 后点下一份载入，复核草稿再应用。R 短按指定落脚点，长按和滚轮调脚。独立 limb_drive 协议 16。
## 检查
javac -encoding UTF-8 -d build/studio-test -sourcepath src/main/java tools/ai/limb/StudioTest.java
java -ea -cp build/studio-test StudioTest
四铰链，循环关键帧，异常数据，四转六，四脚同刻请求，平地、坡面、村庄、台阶、转向、起跳、失腿等八个 100 tick 场景。实机仍需复查控制权转交、触手交叉、真实制动距离、仰俯视角移动持续操作、存档与拷贝。独立场地仅近似机身惯量、底部接触，结果不代表 VS 性能。
