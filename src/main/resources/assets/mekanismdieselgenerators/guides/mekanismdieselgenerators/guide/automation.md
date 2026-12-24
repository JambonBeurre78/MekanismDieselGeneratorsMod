---
navigation:
  title: Automation
  icon: mekanismdieselgenerators:control_panel
  position: 110
---

# Automation

## Redstone

Each engine panel has a redstone mode: ignored, run on a signal, or run without a signal. A comparator on the control
panel block reads the fuel level.

## ComputerCraft

With CC: Tweaked, every engine is an `mdg_engine` peripheral (state, rpm, power, fuel, water, temperature, oil, broken
part; start / stop and hand throttle), process machines are `mdg_process` and the big tower is `mdg_cooling_tower`. Every function and two examples:
[ComputerCraft](computercraft.md).

## KubeJS and datapacks

* Fuel fluid tags per machine: `mekanismdieselgenerators:fuels/<machine>`.
* Lubricants: the `mekanismdieselgenerators:lubricants` fluid tag.
* Fuel energy: the `fuel_energy` data map gives the FE per mB of any fluid.
* Every recipe is a plain JSON recipe.
* `ExhaustEmissionEvent`, once a second per running engine, for pollution mods.

## Commands (operators)

| Command | What it does |
|---|---|
| `/mdg spawn <machine> [formed]` | Places the pattern of a machine in front of you (formed, with its exhaust, if `true`). |
| `/mdg showcase` | Every engine and process machine in a row, every block and a cooling tower. |
| `/mdg tower [baseRadius] [waistRadius] [levels]` | Builds a hyperboloid cooling tower. |
| `/mdg fuel` | Fills the machines within 48 blocks with a fuel they accept and what they need. |
| `/mdg start [radius]`, `/mdg stop [radius]` | Starts / stops the engines around you. |

## PLC supervision (Minecraft Automation)

A running PLC watching a machine through a **network coupler** (clipped on an ME cable against any block of the
machine) keeps it supervised: process units work 40 % faster, engines burn their fuel 40 % better (up to 95 %). A PLC
motor terminal against any block of an electric motor sets its speed.
