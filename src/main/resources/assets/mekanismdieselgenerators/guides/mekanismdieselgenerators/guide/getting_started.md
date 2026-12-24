---
navigation:
  title: Building a machine
  icon: mekanismdieselgenerators:genset_frame
  position: 10
item_ids:
  - mekanismdieselgenerators:genset_wrench
  - mekanismdieselgenerators:machine_blueprint
  - mekanismdieselgenerators:genset_frame
  - mekanismdieselgenerators:engine_casing
  - mekanismdieselgenerators:cylinder_block
  - mekanismdieselgenerators:petrol_cylinder_block
  - mekanismdieselgenerators:radiator_core
  - mekanismdieselgenerators:generator_winding
  - mekanismdieselgenerators:turbo_casing
  - mekanismdieselgenerators:air_intake
  - mekanismdieselgenerators:fuel_tank_block
  - mekanismdieselgenerators:control_panel
  - mekanismdieselgenerators:controller_power
---

# Building a machine

Every multiblock of the mod is built the same way:

1. Craft the **construction blocks** the machine needs.
2. Place them in the machine's **pattern**. Some cells must stay **empty**: they become walkways and gaps of the model.
3. Right-click any block of the pattern with the <ItemLink id="genset_wrench" /> (a Create wrench works too).

The blocks merge into the detailed model, in any of the four directions. Breaking any piece (or blowing it up) turns
the rest back into construction blocks: nothing is lost. Pistons can't push the pieces.

![Before the wrench](images/wrench_before.png)
![After the wrench](images/wrench_after.png)

Each engine page shows its pattern in 3D: drag to turn it, scroll to zoom. In creative, `/mdg spawn <machine>` places
the pattern in front of you, and the Ponder scenes (Create) build it layer by layer.

## Machine blueprint

The <ItemLink id="machine_blueprint" /> (paper and blue dye) does the hard part for you:

1. **Sneak + right-click in the air** to pick the machine.
2. **Right-click a block**: a hologram of the machine appears there, facing away from you. Translucent blocks show
   what is still missing, red frames show what is in the way. **Look at a ghost block** to see which block goes there
   ("Goes here: Cold Water Port").
3. **Press B** (or right-click again): the blueprint builds the machine block by block from your inventory (free in
   creative), tells you what is still missing, and forms it as soon as it is complete. You can also place the blocks
   into the hologram by hand. The key can be changed in Controls.
4. **Sneak + right-click a block** clears the hologram.

The tooltip lists every construction block the machine needs.

<RecipeFor id="machine_blueprint" />

## Construction blocks

<ItemGrid>
  <ItemIcon id="genset_frame" />
  <ItemIcon id="engine_casing" />
  <ItemIcon id="cylinder_block" />
  <ItemIcon id="petrol_cylinder_block" />
  <ItemIcon id="radiator_core" />
  <ItemIcon id="generator_winding" />
  <ItemIcon id="turbo_casing" />
  <ItemIcon id="air_intake" />
  <ItemIcon id="fuel_tank_block" />
  <ItemIcon id="control_panel" />
</ItemGrid>

The recipes take steel from any mod (Mekanism, Create: The Factory Must Grow, Modern Industrialization...) and
Mekanism circuits, or redstone, comparators and observers without Mekanism. **In a Create pack without a steel mod,
Create brass ingots stand in for steel** and a Create fluid tank for the steel block of the fuel tank.

<Row>
  <RecipeFor id="genset_wrench" />
  <RecipeFor id="genset_frame" />
  <RecipeFor id="engine_casing" />
</Row>

<Row>
  <RecipeFor id="cylinder_block" />
  <RecipeFor id="petrol_cylinder_block" />
  <RecipeFor id="radiator_core" />
</Row>

<Row>
  <RecipeFor id="generator_winding" />
  <RecipeFor id="turbo_casing" />
  <RecipeFor id="air_intake" />
</Row>

<Row>
  <RecipeFor id="fuel_tank_block" />
  <RecipeFor id="control_panel" />
</Row>

The controller cell of each machine takes the **controller of its category** (power, process, storage, utilities,
offshore, motor), made from a control panel and a dye: see [controllers](controllers.md).
