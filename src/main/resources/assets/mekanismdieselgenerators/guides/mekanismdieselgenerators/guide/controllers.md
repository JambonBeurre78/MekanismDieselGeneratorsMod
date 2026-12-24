---
navigation:
  title: Controllers
  icon: mekanismdieselgenerators:controller_power
  position: 15
item_ids:
  - mekanismdieselgenerators:controller_power
  - mekanismdieselgenerators:controller_process
  - mekanismdieselgenerators:controller_storage
  - mekanismdieselgenerators:controller_utilities
  - mekanismdieselgenerators:controller_offshore
  - mekanismdieselgenerators:controller_motor
  - mekanismdieselgenerators:control_panel
---

# Controllers

Every multiblock has one **controller** cell, the block you click to open the machine. It takes the controller of the
machine's **category**, each with its own screen colour (the screen is animated, like a Mekanism controller). The formed
machine shows the same screen on its model.

<ItemGrid>
  <ItemIcon id="controller_power" />
  <ItemIcon id="controller_process" />
  <ItemIcon id="controller_storage" />
  <ItemIcon id="controller_utilities" />
  <ItemIcon id="controller_offshore" />
  <ItemIcon id="controller_motor" />
</ItemGrid>

* <ItemLink id="controller_power" /> (green): the engines (diesel, petrol, marine), the turbines and the W50 plant.
* <ItemLink id="controller_process" /> (blue): the refinery units, the fuel purifier and booster, the blending unit.
* <ItemLink id="controller_storage" /> (orange): the storage tank.
* <ItemLink id="controller_utilities" /> (cyan): radiator, steam plant, water treatment, compressors, vacuum pump, flare, loading arm.
* <ItemLink id="controller_offshore" /> (yellow): the offshore platform machines.
* <ItemLink id="controller_motor" /> (purple): the three-phase motors and the TDI drive.

Craft one by combining a <ItemLink id="control_panel" /> with a dye of the category colour. The generic control panel
is the old controller: it still works in the controller cell of every machine, so existing builds keep forming.

<Row>
  <RecipeFor id="controller_power" />
  <RecipeFor id="controller_process" />
  <RecipeFor id="controller_storage" />
</Row>

<Row>
  <RecipeFor id="controller_utilities" />
  <RecipeFor id="controller_offshore" />
  <RecipeFor id="controller_motor" />
</Row>
