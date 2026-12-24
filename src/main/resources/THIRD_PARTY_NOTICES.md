# Third-party notices

## Mekanism (MIT License)

The Mekanism-style construction block textures in
`styles/mekanism/textures/construction/` are derived from casing textures of Mekanism
(boiler_casing, induction_casing, dynamic_tank, steel_casing, boiler_valve_input),
https://github.com/mekanism/Mekanism (branch 1.21.x), with genset-specific icons added.
Generator script: `src/construction_mek.py`.

The connection port faces (fuel, energy, cold water, hot water) on the formed models, on the port construction blocks and in `styles/*/textures/ports/` are retouched Mekanism port textures (boiler_valve_input, boiler_valve_input_led, boiler_valve_output_steam, boiler_valve_output_steam_led, induction_port_output, induction_port_output_led): ring recoloured, casing re-tinted to the host surface. Generator scripts: `src/port_textures.py`, `src/ports.py`, `src/textures.py`.

The gas turbine (`src/turbine.py`) uses Mekanism and Mekanism Generators block textures as they are, tiled on its surfaces (turbine_casing, turbine_vent, steel_casing, boiler_casing, block_steel, saturating_condenser, dynamic_tank, induction_casing), plus boiler_valve_output_steam recoloured for the steam port. The process machines (`src/process.py`) and the heli genset use the same textures and superheating_element (ctm), thermal_evaporation_block, sps_casing, induction_port (energy inlet). Same MIT license and copyright as above.

MIT License

Copyright (c) 2017-2025 Aidan C. Brady

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Cooling tower controller (Mekanism, MIT)

`textures/block/cooling_tower/controller_front.png` and `controller_on_led.png` (+ `.mcmeta`) are the
Mekanism thermal evaporation controller textures (`thermal_evaporation_controller`,
`thermal_evaporation_controller_on_led`), copied unchanged. The controller models follow the layout of
Mekanism `block/machine` and `block/machine_front_led` (CyanideX). The cooling tower valve rings are
the retouched Mekanism port rings of `styles/realiste/textures/ports/`. Same MIT license as above.

## GUI textures (Mekanism, MIT)

`textures/gui/mek/` holds Mekanism GUI textures copied unchanged (base, inner_screen, button, gauge,
bar, energy/fluids/heat icons, redstone control icons). Same MIT license as above.

## Fuel production machines (Mekanism: More Machine, MIT)

`textures/block/mmm/` and `models/block/mmm/` (refinery, oil press, biodiesel reactor, engine oil blender) are made
from the large machine models and textures of Mekanism: More Machine by Lost Myself (MIT License,
https://www.curseforge.com/minecraft/mc-mods/mekanism-more-machine): Large Chemical Infuser, Large Electrolytic
Separator, Large Pigment Mixer and Large Rotary Condensentrator, recoloured and reworked
(`tools/gen_mmm_refinery.py`, `tools/gen_mmm_fuel_machines.py`). The MIT license text above applies, with
"Copyright (c) Lost Myself" for these files.

## Offshore platform structure blocks

No third-party assets are copied any more. The offshore platform and the refinery site templates use the real Create Deco
blocks (`createdeco:*`, a required dependency) and vanilla blocks; only `offshore_steel_block` is ours (own texture).
