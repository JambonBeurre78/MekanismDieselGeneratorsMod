---
navigation:
  title: Pipes and pumps
  icon: mekanismdieselgenerators:normal_steel_fluid_pipe
  position: 27
item_ids:
  - mekanismdieselgenerators:shaft_pump
  - mekanismdieselgenerators:inline_pump
  - mekanismdieselgenerators:end_suction_pump
  - mekanismdieselgenerators:air_compressor
---

# Pipes and pumps

## Fluid pipes

Five sizes (tiny to huge) in iron, copper and steel; bigger and better metal moves more per tick. A pipe network
moves fluid at once, it stores none. Fluid only comes from what **pushes**: machine outlets and pump outlets. A wrench
on a side closes it or opens it again.

<RecipeFor id="normal_iron_fluid_pipe" />
<RecipeFor id="normal_copper_fluid_pipe" />
<RecipeFor id="normal_steel_fluid_pipe" />

## Shaft pump

3 x 3 x 2, placed at once, turned by a Create shaft: 4 000 mB/t at 256 rpm. Its inlet draws a water source, a tank or
the pipes on it; the outlet pushes into pipes or a tank.

<RecipeFor id="shaft_pump" />

## Inline pump

One block, double suction: in on the left seen from the front, out on the right, shaft at the back for a small W22
motor. 1 000 mB/t at 256 rpm.

<RecipeFor id="inline_pump" />

## End-suction pump

One block: in on the shaft axis at the front, out on the top, shaft at the back, so the motor behind it never has to
stand against a wall. 1 000 mB/t at 256 rpm.

<RecipeFor id="end_suction_pump" />

## Starting-air compressor

3 x 3 x 2 on a Create shaft: 400 mB/t of compressed air, to start the W50 and the marine two-stroke.

<RecipeFor id="air_compressor" />
