---
navigation:
  title: Essentia Production
  icon: thaumicenergistics:distillation_encoder
  position: 50
  parent: thaumicenergistics/index.md
item_ids:
  - thaumicenergistics:distillation_encoder
  - thaumicenergistics:golem_wifi_backpack
---

# Essentia Production

## Distillation patterns

The <ItemLink id="thaumicenergistics:distillation_encoder" /> writes a processing pattern "this item → its
essentia". It only encodes items you have scanned with a thaumometer, and it does not distil anything itself.

1. Encode a pattern for the item you want to melt down.
2. Put it in a pattern provider that carries an <ItemLink id="thaumicenergistics:essentia_upgrade_card" /> and faces
   an alchemical furnace.
3. Collect the essentia from the alembics or jars with an import bus or storage bus carrying an essentia access card.

The network can then craft essentia on demand, and other patterns (arcane recipes, infusion) can ask for it.

## Keeping a stock

An <ItemLink id="thaumicenergistics:essentia_level_emitter" /> with an AE2 crafting card follows crafting instead of
the stored amount:

- **Emit while crafting**: the emitter is on while a crafting job needs its aspect. Wire it to whatever makes that
  aspect (a furnace feed, a jar valve).
- **Craft via redstone**: the aspect counts as craftable, and a job that needs it switches the emitter on.

Without a card it compares the stored amount with its threshold, like AE2's level emitter.

## Golems

A golem wearing the <ItemLink id="thaumicenergistics:golem_wifi_backpack" /> reaches the ME network's items without
an interface nearby.
