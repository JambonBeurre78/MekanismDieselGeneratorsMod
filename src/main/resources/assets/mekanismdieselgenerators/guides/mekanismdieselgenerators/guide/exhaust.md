---
navigation:
  title: Exhaust
  icon: mekanismdieselgenerators:exhaust_stack
  position: 80
item_ids:
  - mekanismdieselgenerators:exhaust_pipe
  - mekanismdieselgenerators:exhaust_pipe_insulated
  - mekanismdieselgenerators:exhaust_stack
  - mekanismdieselgenerators:exhaust_outlet
  - mekanismdieselgenerators:exhaust_bulkhead
  - mekanismdieselgenerators:exhaust_silencer
---

# Exhaust

Lead the outlet of an engine to the open air with <ItemLink id="exhaust_pipe" />s (plain or insulated) and an
<ItemLink id="exhaust_stack" />: a thin wisp at idle, then a wide plume with a dense black core as the load climbs,
black billows when the engine starts or picks up load. A cold engine smokes more (it runs clean from 70 °C). Turbines
only leave a light haze.

Leave the exhaust in a **closed room** and the room fills with smoke, and the fumes spread **nausea, weakness and
poison**, over a radius that grows with the load. The panel then says "fumes". Effects can be turned off in the server
config.

![Exhaust left in a closed room](images/feature_engine_room.png)

* <ItemLink id="exhaust_bulkhead" />: a full block that takes the place of a wall or roof block, so the room stays
  closed and the gas goes straight through along its axis.
* <ItemLink id="exhaust_outlet" />: the stack lying on its side, for a line that leaves through a wall. It points
  away from the face you click (out of the wall) and takes the pipe at its back; the smoke blows out sideways, then
  rises. It is in the open air when nothing stands above the block in front of it.
* <ItemLink id="exhaust_silencer" />: on the line, about 7 dB less at the stack (two silencers quieten more), for 1.5 %
  of back-pressure each.

The amount of smoke can be lowered in the client config (`smokeAmount`, `smokeDistance`).

<Row>
  <RecipeFor id="exhaust_pipe" />
  <RecipeFor id="exhaust_pipe_insulated" />
  <RecipeFor id="exhaust_stack" />
</Row>

<Row>
  <RecipeFor id="exhaust_outlet" />
  <RecipeFor id="exhaust_bulkhead" />
  <RecipeFor id="exhaust_silencer" />
</Row>
