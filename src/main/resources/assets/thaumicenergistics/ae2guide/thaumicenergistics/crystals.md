---
navigation:
  title: Thaumic Crystals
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

# Thaumic Crystals

Thaumic crystals grow like AE2 certus quartz. Infuse a certus budding block into a
<ItemLink id="thaumicenergistics:flawless_budding_thaumic_crystal" /> (or a lower quality) and crystals grow on all
six faces: small, medium and large buds, then a <ItemLink id="thaumicenergistics:mystic_crystal_cluster" />.
AE2 Crystal Growth Accelerators speed this up.

## Harvesting

- A mature cluster drops 4 <ItemLink id="thaumicenergistics:mystic_crystal" /> (more with Fortune).
- A bud broken early drops 1 <ItemLink id="thaumicenergistics:mystic_crystal_dust" />, as AE2's quartz buds drop
  certus dust.

To farm automatically, build it the AE2 way: put annihilation planes around the budding block on a small network
whose storage only takes crystals (a cell partitioned to crystals, or a storage bus with a crystal filter). A plane
only breaks a block when it can store everything it drops, so it leaves the buds alone and takes only the clusters.

## Dust

<ItemLink id="thaumicenergistics:mystic_crystal_dust" /> is ground like certus dust: an inscriber with only a crystal
in the middle, a Create millstone or crushing wheels, or another mod's pulverizer, 1 crystal to 1 dust.

## Circuits and processors

1. Transmute an AE2 press in a crucible (8 ordo, 8 cognitio, 8 praecantatio) into the
   <ItemLink id="thaumicenergistics:thaumic_processor_press" />.
2. In an inscriber: the press on top, a crystal in the middle makes a
   <ItemLink id="thaumicenergistics:mystic_circuit_board" />.
3. Circuit board on top, redstone in the middle, printed silicon below makes a
   <ItemLink id="thaumicenergistics:mystic_processor" />.

Both steps run in AE2 inscribers, so they automate with ordinary patterns.
