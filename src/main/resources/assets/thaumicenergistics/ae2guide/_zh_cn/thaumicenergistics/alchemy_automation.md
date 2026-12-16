---
navigation:
  title: 源质生产
  icon: thaumicenergistics:distillation_encoder
  position: 50
  parent: thaumicenergistics/index.md
item_ids:
  - thaumicenergistics:distillation_encoder
  - thaumicenergistics:golem_wifi_backpack
---

# 源质生产

## 蒸馏样板

<ItemLink id="thaumicenergistics:distillation_encoder" /> 写出"这个物品 → 它的源质"的处理样板。只能编码已经用
神秘学家的感测仪扫描过的物品，它自己不蒸馏任何东西。

1. 给要熔炼的物品编码样板。
2. 放进装有 <ItemLink id="thaumicenergistics:essentia_upgrade_card" /> 的样板供应器，供应器对着炼金炉。
3. 用装了源质卡的输入总线或存储总线，从蒸馏器或源质罐把源质收回网络。

这样网络就能按需合成源质，奥术配方、注魔等其他样板也能向它要源质。

## 保持库存

<ItemLink id="thaumicenergistics:essentia_level_emitter" /> 装上 AE2 合成卡后，看的是合成任务而不是库存：

- **合成时发信**：有合成任务需要这种要素时发出信号，接到产出这种要素的装置上（炉子的进料、源质罐阀门）。
- **通过红石合成**：这种要素算作可合成，任务需要它时发信器打开。

不装卡时，它和 AE2 的标准发信器一样比较库存和阈值。

## 傀儡

背着 <ItemLink id="thaumicenergistics:golem_wifi_backpack" /> 的傀儡不用附近的接口也能存取 ME 网络里的物品。
