---
navigation:
  parent: engines/index.md
  title: Diesel gensets
  icon: mekanismdieselgenerators:cylinder_block
  position: 10
---

# Diesel gensets

The workhorses: inline-6, V8, V12 and V16. The two-strokes (V12, V16) climb through six throttle notches like an EMD
locomotive; the four-strokes go from idle to no load, half load and full load. Their radiator fan keeps them cool on
their own (88-92 °C); a water loop on the cold / hot ports holds them at 72-75 °C and gives hot water.

Fuels: diesel, biodiesel and boosted diesel, from any mod (see [fuel](../fuel.md)).

## Inline-6: 8 192 FE/t

John Deere 8.1 L style, 3 x 3 x 8. 4.0 mB/t of diesel at full load.

![Inline-6 diesel](../images/engine_inline6.png)

<GameScene zoom="2" interactive={true}>
  <ImportStructure src="../structures/genset6.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

## V8: 16 384 FE/t

CAT 3408 style, 3 x 3 x 7. 7.2 mB/t of diesel at full load.

![V8 diesel](../images/engine_v8_diesel.png)

<GameScene zoom="2" interactive={true}>
  <ImportStructure src="../structures/genset8.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

## V12 two-stroke: 32 768 FE/t

EMD 12-567 style, 4 x 3 x 9. 12.8 mB/t of diesel at full load.

![V12 two-stroke](../images/engine_v12.png)

<GameScene zoom="1.8" interactive={true}>
  <ImportStructure src="../structures/genset12.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

## V16 two-stroke: 65 536 FE/t

The EMD 567 of a Nohab locomotive, 7 x 7 x 15, with a turbocharger, a generator blower and a control cabinet.
24 mB/t of diesel at full load.

![V16 two-stroke](../images/engine_v16.png)

<GameScene zoom="1.1" interactive={true}>
  <ImportStructure src="../structures/genset.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

The radiator fans turn while the engine runs and speed up when it gets hot.

![Turning radiator fans](../images/feature_fans.png)
