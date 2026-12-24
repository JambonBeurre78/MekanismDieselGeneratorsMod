---
navigation:
  parent: create/index.md
  title: Small motors and generators
  icon: mekanismdieselgenerators:small_motor_1
  position: 30
item_ids:
  - mekanismdieselgenerators:small_motor_1
  - mekanismdieselgenerators:small_motor_2
  - mekanismdieselgenerators:small_motor_3
  - mekanismdieselgenerators:small_generator_1
  - mekanismdieselgenerators:small_generator_2
  - mekanismdieselgenerators:small_generator_3
---

# Small motors and generators

## Small motors

<ItemGrid>
  <ItemIcon id="small_motor_1" />
  <ItemIcon id="small_motor_2" />
  <ItemIcon id="small_motor_3" />
</ItemGrid>

Compact motors, 1, 2 or 3 blocks long (placed like a bed): a Create shaft end and the motor body behind it.
16 384, 32 768 or 65 536 SU at 256 rpm (the largest is one Create steam engine). FE in, same drive as the big motors:
inertia, winding temperature and thermal protection. Right-click shows the state (and resets a tripped protection);
sneak + right-click switches the protection on or off.

<Row>
  <RecipeFor id="small_motor_1" />
  <RecipeFor id="small_motor_2" />
  <RecipeFor id="small_motor_3" />
</Row>

## W22 generators

<ItemGrid>
  <ItemIcon id="small_generator_1" />
  <ItemIcon id="small_generator_2" />
  <ItemIcon id="small_generator_3" />
</ItemGrid>

The other way round: Create rotation in, FE out, pushed through every face except the shaft. Their torque is 64, 128
or 256 SU per rpm, but only while the energy they make is used (3 % when idle). FE = SU x efficiency / 80.

<Row>
  <RecipeFor id="small_generator_1" />
  <RecipeFor id="small_generator_2" />
  <RecipeFor id="small_generator_3" />
</Row>
