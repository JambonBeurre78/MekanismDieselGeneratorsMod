---
navigation:
  title: Fuel
  icon: mekanismdieselgenerators:fuel_tank_block
  position: 40
---

# Fuel

Fuels are accepted **by common fluid tag**, so Modern Industrialization, PneumaticCraft and other mods' fluids work out
of the box. Mekanism chemicals (gases) go into the fuel port too.

**Create packs:** Create: Diesel Generators (diesel, biodiesel, gasoline, ethanol, crude oil) and Create: The Factory
Must Grow (diesel, gasoline, kerosene, LPG, naphtha, heavy oil, lubrication oil) work straight away; pump them in with
Create pipes. Without any fuel mod, the [digester](machines.md) makes methane for the turbines.

| Fuel | Fluid tag | Energy (FE/mB) |
|---|---|---|
| Diesel | `c:diesel` | 4 000 |
| Boosted diesel | `c:boosted_diesel` | 8 000 |
| Biodiesel | `c:biodiesel` | 3 000 |
| Kerosene | `c:kerosene` | 4 400 |
| Petrol (gasoline) | `c:gasoline` | 6 000 |
| LPG | `c:lpg` | 7 200 |
| Ethanol / bioethanol | `c:ethanol`, `c:bioethanol` | 1 600 |
| Light fuel | `c:light_fuel` | 1 600 |
| Heavy fuel | `c:heavy_fuel` | 2 400 |
| Creosote | `c:creosote` | 1 600 |
| Crude oil | `c:crude_oil` | 800 |
| Naphtha | `c:naphtha` | 800 |
| Methane | `c:methane` | 2 000 |
| Ethylene / ethene | `c:ethylene`, `c:ethene` | 3 600 |
| Hydrogen | `c:hydrogen` | 40 |
| Biofuel | `c:biofuel` | 1 600 |

**Fuel use = engine FE/t / (fuel energy x engine efficiency) x (0.15 + 0.85 x load).** The diesel gensets use fixed
rates instead (see each engine). At idle an engine burns 15 % of its full-load use. Every tank holds at least one
minute of full-load running.

Each engine has its own list of accepted fuels: the server config, or the fluid tag
`mekanismdieselgenerators:fuels/<machine>` for datapacks and KubeJS (see [automation](automation.md)).
