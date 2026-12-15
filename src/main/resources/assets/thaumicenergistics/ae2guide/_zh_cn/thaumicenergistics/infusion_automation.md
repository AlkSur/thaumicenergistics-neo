---
navigation:
  title: 注魔自动化
  icon: thaumicenergistics:infusion_driver
  position: 60
  parent: thaumicenergistics/index.md
item_ids:
  - thaumicenergistics:infusion_driver
---

# 注魔自动化

两个方块让 ME 网络操作注魔祭坛：

- <ItemLink id="thaumicenergistics:infusion_provider" /> 从网络给祭坛供应源质。
- <ItemLink id="thaumicenergistics:infusion_driver" /> 摆放物品并启动注魔。它本身也是注魔供应器，有一个驱动器就够了。

## 搭建

1. 照常搭好注魔祭坛，用法杖激活注魔矩阵。
2. 把 <ItemLink id="thaumicenergistics:infusion_driver" /> 放在矩阵 12 格内，接入网络。
3. 在驱动器旁边放一个 AE2 样板供应器。
4. 用 JEI 把注魔配方编码成处理样板（先是中心物品，然后是外围材料，最后是源质），放进供应器。

空基座的数量要不少于配方的外围材料数，矩阵下方的中心基座必须是空的。

## 运作过程

有合成任务需要产物时，供应器把样板推进驱动器：

- 中心物品放到中心基座，外围材料放到最近的空基座；
- 源质回到网络，矩阵通过驱动器从网络抽取；
- 下一刻驱动器用你的研究启动注魔（你在线时检查，离线时沿用上次记下的研究）；
- 注魔结束后产物进入网络，由合成任务收走。

注魔不稳定时被弹出基座的材料，会被放回空基座。稳定器依然有用。

矩阵忙碌或未激活、中心基座上有东西、空基座放不下整张样板时，驱动器会等待，样板整张留在供应器里，不会只摆一半。物品不符合你已掌握的配方时会退回网络，合成任务随之取消。需要消耗经验的配方仍要有玩家在附近。

没研究过的注魔配方，下单时就会被拒绝，和奥术样板一样。

右键驱动器或用 Jade 看它，可以知道它在做什么，包括正在进行的注魔在等什么（源质、经验或缺少的材料）。
