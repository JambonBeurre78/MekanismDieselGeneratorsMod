---
navigation:
  parent: create/index.md
  title: Locomotive engine
  icon: mekanismdieselgenerators:train_engine
  position: 40
item_ids:
  - mekanismdieselgenerators:train_engine
  - mekanismdieselgenerators:train_exhaust
---

# Locomotive engine

Put a <ItemLink id="train_engine" /> in a Create train (or any contraption) and it sounds and smokes like a real
locomotive: it starts when the train is assembled, idles at a stop and when coasting, climbs the notches while
accelerating and settles on a cruising notch. Right-click it to choose the engine: V16, V12, V8, inline-6 or TDI.
It gives sound and smoke only, no power.

A <ItemLink id="train_exhaust" /> on the same carriage moves the smoke there. On a train, Create's own rolling and
steam sounds are muted (client option `muteTrainSounds`).

<Row>
  <RecipeFor id="train_engine" />
  <RecipeFor id="train_exhaust" />
</Row>
