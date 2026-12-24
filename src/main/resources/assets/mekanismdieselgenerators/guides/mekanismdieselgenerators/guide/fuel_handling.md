---
navigation:
  title: Jerrycan and fuel dispenser
  icon: mekanismdieselgenerators:jerrycan
  position: 41
item_ids:
  - mekanismdieselgenerators:jerrycan
  - mekanismdieselgenerators:fuel_dispenser
---

# Jerrycan and fuel dispenser

The <ItemLink id="jerrycan" /> carries 20 000 mB of fuel. Use it like a bucket: right click a tank or an engine fuel port to pour (or to fill the can when it is empty); sneak + right click always fills the can from the block. Right click a fuel source block in the world to scoop 1000 mB of it.

The <ItemLink id="fuel_dispenser" /> is two blocks tall and holds 32 000 mB. Fuel comes in from any pipe; right click it
with a bucket or a jerrycan to fill that from the tank. It can be read by a PLC and ComputerCraft (fuel amount and level).

<GameScene zoom="3" interactive={true}>
  <ImportStructure src="../structures/fuel_dispenser.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>
