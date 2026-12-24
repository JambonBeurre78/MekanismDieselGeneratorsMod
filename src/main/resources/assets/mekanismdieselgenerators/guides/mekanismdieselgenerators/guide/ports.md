---
navigation:
  title: Ports
  icon: mekanismdieselgenerators:port_fuel
  position: 20
item_ids:
  - mekanismdieselgenerators:port_fuel
  - mekanismdieselgenerators:port_oil
  - mekanismdieselgenerators:port_fe
  - mekanismdieselgenerators:port_fein
  - mekanismdieselgenerators:port_cold
  - mekanismdieselgenerators:port_hot
  - mekanismdieselgenerators:port_steam
  - mekanismdieselgenerators:port_item
  - mekanismdieselgenerators:port_fluid
  - mekanismdieselgenerators:port_gasout
---

# Ports

Ports are construction blocks too: they sit where the pattern asks for them, and stay visible on the formed machine
as a valve with a coloured ring. They **only connect on their outer face**, so pipes and cables plug exactly where
you expect: Mekanism pipes and cables, Flux Networks, Pipez, Modern Industrialization cables (in EU) and any mod using
the standard energy / fluid / item capabilities. Step by step, with pictures: [plugging an engine in](plumbing.md).

![Fuel (amber) and lubrication (olive) ports, cold and hot water](images/feature_ports.png)

| Port | What it does |
|---|---|
| <ItemLink id="port_fuel" /> | Fuel in: liquid fuels, gases and Mekanism chemicals. A lubricant here tops up the oil. |
| <ItemLink id="port_oil" /> | Lubricant straight into the sump. |
| <ItemLink id="port_fe" /> | Energy out: the engine pushes FE into the cable. FE sent *into* it charges the starter battery. |
| <ItemLink id="port_cold" /> | Cold water in (the cooling loop). |
| <ItemLink id="port_hot" /> | Hot water out. |
| <ItemLink id="port_steam" /> | Steam out (gas turbine boiler): a fluid, and Mekanism steam for pressurized tubes. |
| <ItemLink id="port_item" /> | Items in (digester). |
| <ItemLink id="port_fluid" /> | Water in (digester). |
| <ItemLink id="port_gasout" /> | Methane out (digester). |
| <ItemLink id="port_fein" /> | Energy in (digester, small cooling tower, three-phase motors). |

<Row>
  <RecipeFor id="port_fuel" />
  <RecipeFor id="port_oil" />
  <RecipeFor id="port_fe" />
</Row>

<Row>
  <RecipeFor id="port_cold" />
  <RecipeFor id="port_hot" />
  <RecipeFor id="port_steam" />
</Row>

<Row>
  <RecipeFor id="port_item" />
  <RecipeFor id="port_fluid" />
  <RecipeFor id="port_gasout" />
</Row>

<Row>
  <RecipeFor id="port_fein" />
</Row>
