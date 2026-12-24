---
navigation:
  title: Refinery sites and platforms
  icon: mekanismdieselgenerators:controller_process
  position: 48
item_ids:
  - mekanismdieselgenerators:controller_process
  - mekanismdieselgenerators:tank_controller
---

# Generated refinery sites and offshore platforms

Refinery sites on land and oil platforms over deep-ocean oil fields are found **pre-filled**: engines with fuel, process
machines with their input fluid, storage tanks with crude oil and products. Nothing starts by itself: switch the engines on
with `/mdg start` or their controllers and the site runs on its own fuel, coolant and crude.

* **Dump excess by default:** every output of a site is set to *Dump excess*, so a full tank never locks a unit up.
* **Site power supervisor:** base engines carry the load, a standby engine (a Wartsila on a refinery, the V16 on a
  platform) takes over when they cannot, and gas turbines or heli turbines come in for peaks.
* **Crude oil** enters a refinery at the pig launcher inlet. Products leave by pipes, or by train from the loading docks (fill
  trains with a Portable Fluid Interface).
* `/mdg spawn offshore_platform [grey|red]` and `/mdg demo refinery_full` build one in front of you.

## Dump modes

Each unit output and storage tank has a button under its gauge:

* **Idle**: the unit stops when the tank is full.
* **Dump excess**: above 90 % of the tank the surplus is destroyed and the unit keeps running.
* **Dump**: the tank drains slowly through a small valve (a full tank in about 10 minutes).

The mode shows in Jade and can be read and set by a PLC or ComputerCraft.

## Memory

Give Minecraft at least **10 GB** in a large modpack: the generated refinery and the pipe and cable models are heavy.
