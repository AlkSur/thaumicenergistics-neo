---
navigation:
  title: 神秘水晶
  icon: thaumicenergistics:mystic_crystal
  position: 40
  parent: thaumicenergistics/index.md
item_ids:
  - thaumicenergistics:mystic_crystal
  - thaumicenergistics:mystic_crystal_dust
  - thaumicenergistics:mystic_crystal_block
  - thaumicenergistics:mystic_circuit_board
  - thaumicenergistics:mystic_processor
  - thaumicenergistics:thaumic_processor_press
  - thaumicenergistics:flawless_budding_thaumic_crystal
  - thaumicenergistics:flawed_budding_thaumic_crystal
  - thaumicenergistics:chipped_budding_thaumic_crystal
  - thaumicenergistics:damaged_budding_thaumic_crystal
---

# 神秘水晶

神秘水晶的生长方式和 AE2 赛特斯石英一样。把赛特斯母岩注魔成
<ItemLink id="thaumicenergistics:flawless_budding_thaumic_crystal" />（或更低品质），六个面都会长出水晶：小、中、大晶芽，
最后长成 <ItemLink id="thaumicenergistics:mystic_crystal_cluster" />。AE2 的晶体催生器可以加速。

## 收获

- 成熟的晶簇掉落 4 个 <ItemLink id="thaumicenergistics:mystic_crystal" />（时运可增加）。
- 提前敲掉的晶芽掉落 1 个 <ItemLink id="thaumicenergistics:mystic_crystal_dust" />，和 AE2 石英芽掉赛特斯粉一样。

自动化照 AE2 的做法：在母岩四周放破坏面板，接一个只能存水晶的小网络（分区成只存水晶的元件，或带水晶过滤的存储总线）。
面板只在掉落物全部存得下时才破坏方块，所以会放过晶芽，只收成熟晶簇。

## 粉

<ItemLink id="thaumicenergistics:mystic_crystal_dust" /> 的研磨方式和赛特斯粉相同：压印器中间只放一个水晶、
机械动力的石磨或粉碎轮、其他模组的粉碎机，1 个水晶出 1 份粉。

## 电路板与处理器

1. 在坩埚里把一块 AE2 压印模板转化（8 秩序、8 认知、8 魔力）成 <ItemLink id="thaumicenergistics:thaumic_processor_press" />。
2. 压印器：模板放上方、水晶放中间，得到 <ItemLink id="thaumicenergistics:mystic_circuit_board" />。
3. 电路板放上方、红石放中间、硅板放下方，得到 <ItemLink id="thaumicenergistics:mystic_processor" />。

两步都在 AE2 压印器里完成，用普通样板就能自动化。
