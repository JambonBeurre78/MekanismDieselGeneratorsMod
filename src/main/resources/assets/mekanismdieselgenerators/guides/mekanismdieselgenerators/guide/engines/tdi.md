---
navigation:
  parent: engines/index.md
  title: 1.9 TDI PD 130
  icon: mekanismdieselgenerators:drive_end
  position: 60
item_ids:
  - mekanismdieselgenerators:drive_end
---

# 1.9 TDI PD 130

An industrial power unit around a VW ASZ engine (96 kW): chassis, radiator and fan on the timing side, clutch housing.
It has **no energy port**: its output is a **Create shaft** (the drive end, `K` in the pattern). Requires Create.

* It starts, idles and burns diesel like the other engines (2.0 mB/t at full load), with its own sound taken from a
  real ASZ engine and the whistle of its VNT turbo.
* The **clutch** engages about 3 s after it reaches idle.
* **Scroll** on the drive end to set the shaft speed. The throttle follows the stress of the Create network.
* Its torque is constant: the capacity is 1.1 x its power at 256 rpm. Ask for more for 2 s and it **stalls**: lighten
  the load and start it again.
* It freewheels for about 4 s after a stop.

<GameScene zoom="2.5" interactive={true}>
  <ImportStructure src="../structures/tdi.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>
