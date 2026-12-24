---
navigation:
  title: Making your own fuel
  icon: mekanismdieselgenerators:refinery
  position: 45
item_ids:
  - mekanismdieselgenerators:oil_pumpjack
  - mekanismdieselgenerators:refinery
  - mekanismdieselgenerators:oil_press
  - mekanismdieselgenerators:biodiesel_reactor
  - mekanismdieselgenerators:oil_blender
  - mekanismdieselgenerators:press_cake
---

# Making your own fuel

Five machines make every fuel the engines burn, without any other mod. Each one is a single block you place: it
unfolds into a 3 x 3 machine (it needs the room) and comes back whole when you break any part of it. They all run on
energy (FE), have a screen like Mekanism machines and show their recipe in EMI / JEI.

There are two routes: **oil** (crude from the ground, refined into diesel, gasoline, kerosene and heavy fuel oil) and
**bio** (seeds pressed into vegetable oil, turned into biodiesel). Engine oil for [maintenance](maintenance.md) is
blended from heavy fuel oil.

## Oil pumpjack

The <ItemLink id="oil_pumpjack" /> pumps **crude oil** out of the ground with energy alone (400 FE/t).

* **Oil lies where it does in the real world**, in sedimentary basins:
  * **deserts**: oil everywhere (think of the Middle East);
  * **badlands** (West Texas), **seas** and deep oceans (North Sea, Gulf of Mexico), **swamps** (Louisiana, Niger delta),
    **plains and savannas** (Oklahoma, the steppes), **tundra and taiga** (Siberia, Alaska): oil fields a few chunks wide,
    with dry land between them;
  * **forests, jungles, rivers**: a few small fields;
  * **mountains, windswept hills, mushroom fields**, the Nether and the End: none. Anywhere dry the screen says *No oil here*.
* A pumpjack in a cave reads the land above it. Every chunk holds its own deposit, from 15 to 100 % (richer at the heart
  of a field): the screen shows it. A batch is 150 mB of crude times the
  deposit, every second. The deposit never runs dry.
* A poor chunk? Move the pumpjack a few chunks away, or set up several of them.
* The crude leaves through the back ports. With PneumaticCraft installed it pumps PneumaticCraft's oil, which the
  refinery takes all the same.

## Refinery

The <ItemLink id="refinery" /> splits **250 mB of crude** every second into **diesel, gasoline, kerosene and heavy fuel
oil** (5 000 FE/t). Each product leaves through its own port: by default the back left, back right and the two sides,
never two side by side. Pipes laid next to each other join into one network that carries a single fluid, so keep each
product on its own pipe.

## Oil press, biodiesel reactor

* The <ItemLink id="oil_press" /> crushes **seeds** (any seeds) into **vegetable oil**, and drops the
  <ItemLink id="press_cake" />, which feeds the [anaerobic digester](machines.md) (it is compostable).
* The <ItemLink id="biodiesel_reactor" /> turns **vegetable oil and ethanol** into **biodiesel**, which the diesel engines
  burn. Ethanol comes from PneumaticCraft (or any mod with a `c:ethanol` fluid).

## Engine oil blender

The <ItemLink id="oil_blender" /> blends **heavy fuel oil** with an **additive** (sulfur, redstone or coal dust) into
**engine oil**, the lubricant the engines need ([oil and breakdowns](maintenance.md)).

## Ports: Mekanism-style configuration

Every port is a framed valve on the base of the machine. Open the machine and click the **configuration button** (top
right of its screen) to see the machine from above with all its ports:

* **red**: input. Fluids, items and energy go in there.
* **a colour**: one of the outputs (the same colour marks that output's gauge in the main screen).
* **grey**: off.

Left click a port for the next mode, right click for the previous one. Outputs are pushed by the machine into whatever
is connected (pipes, tanks, chests); inputs need a pipe or cable that pushes.

## Upgrades

Like Mekanism's machines, every fuel machine takes Mekanism's **speed** and **energy upgrades** (up to 8 of each), in the
**upgrades tab** (button next to the configuration one) or by shift-clicking them in:

* speed: a batch takes 10^(n/8) less time (10 x faster with 8), and costs more energy per tick;
* energy: 10^(n/8) less energy per tick, and a bigger energy buffer.

The machine's screen shows what they do. Energy upgrades are what make a self-powered chain pay: a refinery with 4
speed and 8 energy upgrades makes 3 times the fuel for a third of the energy per batch.

## A chain that powers itself

The fuel you make can run the machines that make it. Example: four pumpjacks (6 speed, 8 energy upgrades), two
refineries (4 speed, 8 energy) piped straight into a V16's fuel port. The chain draws about 15 000 FE/t, a quarter of the
V16's power: it burns about 8 mB/t of the 12.6 mB/t of diesel made, and gasoline, kerosene and heavy fuel oil pile up
in tanks. A big engine burns 15 % of its full-load fuel even idling, so a V16 needs at least two refineries; a single
refinery is better matched with a V8 or the inline-6.

## Item slots

The item input and output are normal slots: click, shift-click, hoppers and pipes all work.

## Recipes

<RecipeFor id="oil_pumpjack" />
<RecipeFor id="refinery" />
<RecipeFor id="oil_press" />
<RecipeFor id="biodiesel_reactor" />
<RecipeFor id="oil_blender" />
