---
navigation:
  parent: create/index.md
  title: Three-phase motors
  icon: mekanismdieselgenerators:generator_winding
  position: 20
---

# Three-phase motors

Induction motors modelled on real WEG W22 motors: FE into the terminal box (energy-in port), a native Create shaft out
of the drive end. They take only what the shaft network needs.

* **Speed**: scroll on the drive end, -256 to 256 rpm (default 256, Create's maximum), like a variable frequency drive.
* **Inertia**: the motor measures the load, then ramps up in 8 to 20 s depending on it, and coasts down when stopped.
* **Torque**: the capacity is constant in SU per rpm. A load too heavy for the motor blocks the rotor at start.
* **Overload**: above 1.15 x the rated torque the motor draws the locked-rotor current and the winding heats up. The
  thermal protection trips at 155 °C (reset below 100 °C); with the protection switched off, the winding burns at
  200 °C and the motor falls apart, losing its winding blocks.
* **Sound**: an A / B slider on each motor's panel blends the drive's carrier whistle and the whine of a big motor.

## Large motor: 370 kW

WEG W22 355A/B, 4 poles, 5 x 7 x 10. 17 320 FE/t in, about 1.3 M SU out: more than a full Create boiler.

<GameScene zoom="1.5" interactive={true}>
  <ImportStructure src="../structures/motor.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

## Medium motor: 75 kW

WEG W22 250S/M, 3 x 4 x 6, terminal box on top. 3 511 FE/t in, about 268 k SU out.

<GameScene zoom="2.5" interactive={true}>
  <ImportStructure src="../structures/motor_m.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

## Synchronous motor: 5 MW

7 x 8 x 10, oxide red, for the big compressors of the refinery. It needs **cooling water**: cold water in, hot water
out, or its winding heats five times slower to cool. Same drive end and speed setting as the W22 motors.

## Drive end

The block that carries the Create shaft and the speed setting (scroll it). A PLC motor terminal can set the speed by
touching **any** block of the motor.

<RecipeFor id="drive_end" />
