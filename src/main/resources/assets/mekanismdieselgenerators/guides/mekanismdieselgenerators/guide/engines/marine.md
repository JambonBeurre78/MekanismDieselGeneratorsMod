---
navigation:
  parent: engines/index.md
  title: Marine two-stroke
  icon: mekanismdieselgenerators:port_cold
  position: 50
---

# Marine two-stroke: 262 144 FE/t

The giant: 8 x 12 x 20, 777 blocks, walkways and railings. Its blocks collide like the model: climb the ladder at the
front corner (walk into it) and walk along both walkways. It has **no radiator**: it needs a water loop on its cold /
hot water ports, even at idle, or it trips.

It starts on light fuel (diesel), then switches to **heavy fuel** (heavy fuel oil, crude oil, creosote) after a minute
of running, and flushes back to light fuel before stopping, like a real ship engine. 87 mB/t of diesel or 144 mB/t of
heavy fuel at full load. It cranks on **starting air** (compressed air into its air port, 2 000 mB per start, from the starting-air compressor) instead of a starter battery. Like the [W50](w50.md), its lube oil goes round an external loop: **oil out** gives used oil to the lube oil separator, a pump brings the clean oil back to the oil port.

![Marine two-stroke](../images/engine_marine.png)

<GameScene zoom="0.8" interactive={true}>
  <ImportStructure src="../structures/marine6.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>
