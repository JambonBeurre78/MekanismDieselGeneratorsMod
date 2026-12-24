---
navigation:
  title: Oil refinery
  icon: mekanismdieselgenerators:port_fluid
  position: 47
---

# Oil refinery

Fifteen process units, each a multiblock built from construction blocks like the engines (see
[Building a machine](getting_started.md)), with the control panel as its controller. Units with a moving part (bowl,
fan, compressor, agitator) are turned by a **Create shaft** on their drive end; the others take **energy** in any of
their ports or in the control panel. Every unit has a recipe page in EMI / JEI (press R on a fluid).

`/mdg demo refinery_full` builds a whole refinery, piped and wired, powered by two V16 (needs Create and Mekanism).

## The chain

1. **Desalter** (separator, 3 x 3 x 3, shaft from below): crude oil in, desalted crude out, a little sludge.
2. **Furnace**: desalted crude and fuel gas in, hot crude out.
3. **Distillation column** (5 x 24 x 5, energy): gas, naphtha, kerosene, diesel, gas oil, heavy fuel and residue.
4. **Vacuum column** (energy): residue in; gas oil, vacuum gas oil, heavy fuel, vacuum residue. Its gas outlet must be
   drawn by the **vacuum pump**.
5. **Coker** (two shafts on top): residue and sludge in, gas oil and petroleum coke out.
6. **Hydrotreater** (energy): gas oil and compressed hydrogen in, clean diesel and sour gas out.
7. **Reformer** (energy): naphtha in, reformate and hydrogen out.
8. **Recycle compressor** (the 5 MW motor): hydrogen in, compressed hydrogen out.
9. **Claus unit**: sour gas in, sulphur and tail gas out.
10. **Blending** (small motor on top): reformate and naphtha stirred into gasoline.
11. **FCC** (air blower on a shaft): vacuum gas oil in, gasoline and gas out.
12. **Flare**: burns the gases you do not use. **Air cooler**: hot water to cold water.
13. **Storage tank** (7 x 5 x 7): 256 buckets of anything, in on one side, out on the other.

<GameScene zoom="1.4" interactive={true}>
  <ImportStructure src="structures/column.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

## PLC supervision

With the Minecraft Automation mod, a running PLC that watches a unit through a **network coupler** keeps it
*supervised*: it works **40 % faster** (engines burn their fuel 40 % better, up to 95 % efficiency). The bonus lapses a
few seconds after the PLC stops or faults.
