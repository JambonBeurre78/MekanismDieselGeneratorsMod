---
navigation:
  parent: engines/index.md
  title: Gas turbine
  icon: mekanismdieselgenerators:port_steam
  position: 40
---

# Gas turbine + heat recovery boiler: 131 072 FE/t

An aeroderivative turbine (LM2500 type), 5 x 8 x 10. It burns kerosene, LPG, methane, ethylene, hydrogen, naphtha,
diesel or ethanol: 74 mB/t of kerosene or 160 mB/t of methane at full load.

Feed water into its cold port and the boiler gives **steam** back through the steam port (Modern Industrialization
steam, or any `c:steam` fluid). It burns the **methane of the [digester](../machines.md)** for a fully renewable plant.

![Gas turbine](../images/engine_gas_turbine.png)

<GameScene zoom="1.4" interactive={true}>
  <ImportStructure src="../structures/turbine.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>
