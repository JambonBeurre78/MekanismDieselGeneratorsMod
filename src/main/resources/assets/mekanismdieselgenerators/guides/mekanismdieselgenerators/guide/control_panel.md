---
navigation:
  title: Running an engine
  icon: mekanismdieselgenerators:control_panel
  position: 30
---

# Running an engine

Right-click any piece of a formed engine to open its control panel.

![Engine control panel](images/ui_genset.png)

* **Dials**: tachometer, power in kW and temperature (cooling water, or exhaust gas for the turbines).
* **Live readings**: state and notch, rpm, kW, FE/t, fuel use in mB/t and litres per hour, temperature, exhaust state.
* **Tanks**: fuel, cold water, hot water (and heavy fuel for the marine engine), plus an energy bar.
* **Oil level and service slot**: the part to replace when something breaks (see [maintenance](maintenance.md)).
* **Start / Stop** and **redstone control**: ignored, run on a signal, or run without a signal.
* **Hand throttle**: *AUTO* follows the electrical load; *HAND* forces the engine setting (0-100 %).
* A **comparator** on the control panel block reads the fuel level.
* Sneak + right-click prints the status in chat.

## Starting

An engine goes through **cranking**, **starting** and **idle** before it takes any load. Once it idles it follows the
demand of the cable, notch by notch (the two-strokes climb through six notches like a locomotive), and ramps back
down when the load drops.

## Starter battery

Cranking takes energy from the **starter battery** (starting air on the marine engine): about 2 % of the engine's
power while it cranks, enough for three starts. It is full when the engine is formed, refills while the engine runs,
and can be charged by sending FE **into** the energy port. With a flat battery the engine won't crank: the panel
shows the charge while the engine is stopped. The 1.9 TDI has no energy port and no starter battery. Server config:
`[gensets] starterEnergy`.

## Temperature

The engine is not cooled until it reaches its working temperature, like a real thermostat. **75-90 °C gives +3 %
power**; above 100 °C power drops and parts wear out; at **110 °C the engine trips** and won't restart until it is back
under 90 °C. See [cooling](cooling.md).
