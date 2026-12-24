---
navigation:
  title: Plugging an engine in
  icon: mekanismdieselgenerators:port_cold
  position: 25
---

# Plugging an engine in

A worked example: an [Inline-6 diesel genset](engines/diesel.md) plugged in with **Create** pipes only (Mekanism pipes, Pipez or any
other mod work the same way). Every port is a valve with a **coloured ring**, and it only connects on **that face**:
put the end of the pipe or the cable right on the ring.

![The ports of the Inline-6, before any pipe](images/ports_bare.png)

## 1. Fuel: amber ring

A pipe from your diesel on the amber ring, with a Create **mechanical pump** pushing **towards the
engine** (its arrow). Create pipes carry nothing without a pump. The fuel tank of the engine fills, then the pump just
waits.

![Diesel pumped into the amber fuel port](images/ports_fuel.png)

## 2. Cooling water: blue ring in, red ring out

* **Blue ring (cold water in):** pump water into it.
* **Red ring (hot water out):** pump it **away**, into a tank, a [cooling tower](cooling_tower.md) or anything that
  uses the heat.

The water only goes through the engine while the hot water can leave: if nothing takes it, the hot side fills up and
the cooling stops. Below 72 °C nothing flows at all (the thermostat is closed), so a cold engine looks "unplugged"
until it warms up. The diesels still run without water (their radiator fan cools them, a bit hotter); the marine
engine has no radiator and needs both.

**Create pipes join every pipe next to them.** The cold and hot ports sit one above the other, so two pipes laid side
by side become one network and the cold water runs straight back out. Keep them apart: here the cold line ends in its
pump right against the blue ring (a pump only connects front and back), and the hot line climbs and leaves the other
way.

![Cold water in through the pump on the blue ring, hot water out of the red ring into a tank](images/ports_water.png)

## 3. Power: the FE port

Any FE cable on the energy port (Mekanism, Flux Networks, Pipez, Modern Industrialization cables in EU...), or a
<ItemLink id="load_bank" /> to test it. Without Mekanism, a [shaft coupling](create/coupling.md) turns the power into
Create rotation.

![The FE port feeding a load bank](images/ports_power.png)

## With Mekanism

Same rings, same faces. Mechanical pipes do not take anything out of a tank by themselves: on the pipe touching your
diesel or water tank, use a **Configurator** on that side until it reads **pull**. Mekanism pipes also join every
pipe next to them, so cut the link between the cold pipe and the hot pipe right above it (Configurator on that side:
**none**). The engine pushes its hot water into the pipe on the red ring by itself, and the FE port pushes into a
universal cable.

## 4. Start it

Open the panel (right click the engine) and press **Start**, or give it a redstone signal. Watch the gauges: fuel
going down, water at 72-75 °C, power out.

![The Inline-6 plugged in and running](images/ports_plumbed.png)

## 5. Cooling an engine: a closed loop

Rather than throwing the hot water away, send it through a [small cooling tower](cooling_tower.md) and bring the
cold water back: the same water goes round and round.

* **Red ring -> tower:** the hot water climbs one block, goes through a pump and comes down into the tower's hot
  water inlet.
* **Tower -> blue ring:** the cold water leaves the tower low, runs round and enters the engine through a pump right on
  the blue ring. The two lines never touch (Create pipes join any pipe next to them).
* **Make-up water:** the tower loses a little water as vapour (0.5 %); a water tank or pump on the cold line tops it
  up.
* **The fan:** without power the tower works on natural draught, a quarter of its flow (500 mB/t), plenty for an
  Inline-6 or a V8. For the big engines, feed its energy port (200 FE/t, it can come from the engine itself).

The engine then holds 72-75 °C at any load.

![The Inline-6 cooled by a small cooling tower](images/cool_loop.png)

![Hot water over the top, cold water back low, make-up tank on the cold line](images/cool_detail.png)
