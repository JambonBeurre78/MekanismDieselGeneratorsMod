---
navigation:
  title: Process machines
  icon: mekanismdieselgenerators:load_bank
  position: 90
item_ids:
  - mekanismdieselgenerators:load_bank
  - mekanismdieselgenerators:distribution_cabinet
  - mekanismdieselgenerators:switchboard_incomer
  - mekanismdieselgenerators:switchboard_tie
  - mekanismdieselgenerators:distribution_gateway
---

# Process machines

## Anaerobic digester

A 5 x 5 x 6 tank: put any **compostable item** in through the item port (its composting chance counts), add water and
40 FE/t, and after a slow digestion it gives **methane** through its gas port. It makes Modern Industrialization's
methane when MI is installed, otherwise its own. Feed the methane to the [gas turbine](engines/gas_turbine.md) or the
[turboshaft](engines/turboshaft.md). Shift-click items from your inventory in its panel.

![Anaerobic digester](images/digester.png)

<GameScene zoom="2.2" interactive={true}>
  <ImportStructure src="structures/digester.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

## Portable petrol genset (legacy)

The one-block portable genset is no longer crafted since 1.5.1: the [compact twin-turbo genset](engines/petrol_small.md)
(2 x 2 x 3, 60 kW) replaces it. One already placed keeps working: fuel in on one side, energy out on the other, sneak +
right-click starts and stops it, and picked up it keeps its fuel.

## Load bank

Put the <ItemLink id="load_bank" /> against an energy port to test an engine under load. Right-click to change the
load step; the energy turns into heat.

<GameScene zoom="4" interactive={true}>
  <ImportStructure src="structures/load_bank.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

<Row>
  <RecipeFor id="load_bank" />
</Row>

## Switchgear

Light grey sheet steel cabinets, 1 x 2 x 1 blocks, front towards you. They pass FE on at once (no buffer): feed them from
a cable or an energy port, take the FE out with cables.

* <ItemLink id="distribution_cabinet" /> (MCC): FE in at the back, 4 feeders out, each with its own breaker drawer:
  feeder 1 on the left, 2 on the right (seen from the front), 3 on top, 4 under it. Right-click a drawer to open or
  close its breaker (or to reset it after a trip); shift right-click shows the four states and flows. A feeder that
  carries more than its rating (65 536 FE/t, `feederRatedFe` in the config) for 3 seconds trips: the lamp turns orange
  while it is overloaded, then red with the handle across. Lamps: green = closed and fed, dark = closed without input
  or open, orange = overload, red = tripped.
* <ItemLink id="switchboard_incomer" />: FE in at the back, out on both sides while its main switch is closed
  (right-click), to feed the busbar of the next sections.
* <ItemLink id="switchboard_tie" />: couples its two sides, only while it is closed (right-click).
* <ItemLink id="distribution_gateway" />: the Nordlogix gateway cabinet, decoration.

A PLC, a Nordlogix adapter or a ComputerCraft computer reads a feeder cabinet as `F1_CLOSED`, `F1_TRIPPED`,
`F1_OVERLOAD`, `F1_FE_T` (1 s average) and `F1_RATED` (same for F2 to F4) and sends `OPEN`, `CLOSE` or `RESET` with the
feeder number (0 = all four) and `RATED1` to `RATED4` (FE/t). Incomer and tie: `CLOSED`, `FE_T`, `OPEN`, `CLOSE`.

<Row>
  <RecipeFor id="distribution_cabinet" />
  <RecipeFor id="switchboard_incomer" />
  <RecipeFor id="switchboard_tie" />
  <RecipeFor id="distribution_gateway" />
</Row>
