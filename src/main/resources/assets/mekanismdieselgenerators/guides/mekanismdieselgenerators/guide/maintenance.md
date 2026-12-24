---
navigation:
  title: Oil and breakdowns
  icon: mekanismdieselgenerators:engine_oil
  position: 50
item_ids:
  - mekanismdieselgenerators:engine_oil
  - mekanismdieselgenerators:engine_piston
  - mekanismdieselgenerators:connecting_rod
  - mekanismdieselgenerators:water_pump
  - mekanismdieselgenerators:fuel_pump
  - mekanismdieselgenerators:ear_defenders
---

# Oil and breakdowns

Engines **use oil** while they run, faster under load: a full sump lasts about two hours at full power, much longer
at idle. Top it up with <ItemLink id="engine_oil" /> cans (shift-click them in the panel, or right-click the engine
with one), or pipe a **lubricant** (PneumaticCraft, Modern Industrialization, any fluid in the
`mekanismdieselgenerators:lubricants` tag) into the [lubrication port](ports.md).

Run an engine **without oil** or let it sit **above 100 °C** and it wears out: after a while a part **breaks** with a
bang. A piston or a connecting rod without oil, the water pump when it overheats, the fuel pump on a turbine. The engine
stops and won't restart until you give it the **new part**: shift-click it in the panel, or right-click the engine with
it. Breakdowns can be turned off in the server config (`[maintenance]`).

<ItemGrid>
  <ItemIcon id="engine_oil" />
  <ItemIcon id="engine_piston" />
  <ItemIcon id="connecting_rod" />
  <ItemIcon id="water_pump" />
  <ItemIcon id="fuel_pump" />
</ItemGrid>

<Row>
  <RecipeFor id="engine_oil" />
  <RecipeFor id="engine_piston" />
  <RecipeFor id="connecting_rod" />
</Row>

<Row>
  <RecipeFor id="water_pump" />
  <RecipeFor id="fuel_pump" />
</Row>

## Ear defenders

Engine rooms are loud. Wear <ItemLink id="ear_defenders" />: every engine and machine of the mod is about 14 dB quieter
for you.

![Ear defenders](images/feature_ear_defenders.png)

<Row>
  <RecipeFor id="ear_defenders" />
</Row>
