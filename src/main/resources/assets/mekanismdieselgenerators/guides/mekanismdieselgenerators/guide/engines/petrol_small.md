---
navigation:
  parent: engines/index.md
  title: Twin-turbo petrol I3, I4, V6, power unit
  icon: mekanismdieselgenerators:turbo_casing
  position: 21
---

# Twin-turbo petrol gensets

Every petrol engine is a multiblock built from construction blocks and formed with the
<ItemLink id="genset_wrench" />, like the diesel gensets, and every one is **twin-turbo**: the two
<ItemLink id="turbo_casing" />s of its pattern are its two turbochargers, with an intercooler on the model. They take petrol,
ethanol, LPG or naphtha in the fuel port, have cold and hot water ports for the water loop (or just their radiator fan), a
lubrication port and an energy port. Start one with a redstone signal or its controller.

| Engine | Inspired by | FE/t at full load | Petrol at full load | Size |
|---|---|---|---|---|
| Compact genset | 1.2 L twin-turbo inline-3 | 3 072 (60 kW) | 1.6 mB/t | 2 x 2 x 3 |
| Petrol I4 | 2.0 L twin-turbo inline-4 | 7 680 (150 kW) | 3.8 mB/t | 2 x 2 x 5 |
| Petrol V6 | 3.5 L twin-turbo V6 | 10 240 (200 kW) | 4.9 mB/t | 3 x 3 x 6 |
| [Petrol V8](petrol.md) | big-block twin-turbo V8 | 15 360 (300 kW) | 7.1 mB/t | 3 x 3 x 7 |
| Petrol power unit (Create) | twin-turbo flat-four | 120 kW as Create stress | 3.1 mB/t | 3 x 2 x 3 |

The **compact genset** replaces the one-block portable genset; the one-block I4, I4 Turbo and V6 of 1.5.0 are gone too.
Those already placed keep working, but they cannot be crafted any more. Fill the engines from a
[jerrycan](../fuel_handling.md) or a pipe.

<GameScene zoom="3" interactive={true}>
  <ImportStructure src="../structures/petrol3.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

<GameScene zoom="2" interactive={true}>
  <ImportStructure src="../structures/petrol4.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

<GameScene zoom="2" interactive={true}>
  <ImportStructure src="../structures/petrol6.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

## Petrol power unit

The **petrol power unit** is an air-cooled engine for Create: fuel in through its fuel port, a Create shaft out of its
bell housing instead of an energy port. It gives its torque at any shaft speed (120 kW at 256 rpm, times the motors'
SU per FE setting).

<GameScene zoom="2" interactive={true}>
  <ImportStructure src="../structures/petrolunit.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>
