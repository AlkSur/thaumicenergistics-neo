---
navigation:
  title: Infusion Automation
  icon: thaumicenergistics:infusion_driver
  position: 60
  parent: thaumicenergistics/index.md
item_ids:
  - thaumicenergistics:infusion_driver
---

# Infusion Automation

Two blocks let the ME network run an infusion altar:

- The <ItemLink id="thaumicenergistics:infusion_provider" /> feeds the altar essentia from the network.
- The <ItemLink id="thaumicenergistics:infusion_driver" /> lays out the items and starts the infusion. It is an
  infusion provider too, so one driver is enough.

## Setting up

1. Build the altar as usual and activate the matrix with a wand.
2. Place the <ItemLink id="thaumicenergistics:infusion_driver" /> within 12 blocks of the matrix and connect it to
   the network.
3. Put an AE2 pattern provider against the driver.
4. Encode the infusion recipe from JEI into a processing pattern (the center item comes first, then the components,
   then the essentia) and put the pattern in the provider.

You need as many free pedestals as the recipe has components; the center pedestal under the matrix must be empty.

## What happens

When a job asks for the result, the provider pushes the pattern into the driver:

- the center item goes on the center pedestal, the components on the nearest empty pedestals;
- the essentia goes back to the network, and the matrix draws it from there through the driver;
- on the next tick the driver starts the infusion with your research (checked while you are online, remembered
  while you are away);
- when the infusion ends, the result goes into the network and the job picks it up.

Items an unstable infusion throws off the pedestals are put back on empty pedestals. Stabilizers still matter.

The driver waits while the matrix is busy or not activated, the center pedestal holds something or there are too few
free pedestals for the whole pattern; the provider keeps the pattern until then, nothing is laid out half. If the
items match no recipe you know, they go back to the network and the crafting job is canceled. Recipes that cost
experience still need a player nearby.

A job for an infusion you have not researched is refused when you submit it, as with arcane patterns.

Right-click the driver or look at it with Jade to see what it is doing, including what a running infusion waits for
(essentia, experience or a missing component).
