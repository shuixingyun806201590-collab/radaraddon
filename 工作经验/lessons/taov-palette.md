# TAOV 转换后方块错位
症状：八轮模板生成成功、有质量和队标，但轮胎丢失、方块重复。旧 ifv8 的转换把东西朝向统一后，67 项中两组轮胎状态相同。TAOV 0.7.21 SchematicSerializeUtil.deserializePalette 顺序调用 VMod 1.3.0 内置 ship-schematics 1.2 的 BlockPaletteHashMapV1.toId，已有状态复用编号，后面的编号会前移。旧索引回放只有三轮。
修复：在所有方向调整后压缩状态表，重映射所有方块索引，保留每个位置独立的方块实体数据。原文直接按编号往返和生成完成日志都不足以证明读入正确。python tools/ai/test_truck_blueprint.py 现检查去重后每格。实际游戏画面需重生复测。
