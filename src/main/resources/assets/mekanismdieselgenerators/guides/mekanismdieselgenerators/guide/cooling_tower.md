---
navigation:
  title: Cooling towers
  icon: mekanismdieselgenerators:cooling_tower_controller
  position: 75
item_ids:
  - mekanismdieselgenerators:cooling_tower_casing
  - mekanismdieselgenerators:cooling_tower_valve
  - mekanismdieselgenerators:cooling_tower_controller
  - mekanismdieselgenerators:cooling_tower_louver
  - mekanismdieselgenerators:cooling_tower_fill
---

# Cooling towers

## Small cooling tower

A 5 x 5 x 7 fan tower: hot water in, cold water out, up to 2 000 mB/t with its fan (200 FE/t into its energy port), a
quarter of that on natural draught without power. About 0.5 % of the water evaporates.

![Small cooling tower](images/small_cooling_tower.png)

<GameScene zoom="2.2" interactive={true}>
  <ImportStructure src="structures/cooltower.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

## Hyperboloid cooling tower

A real power-plant tower you build block by block, at **any size** (up to a 15-block radius and 64 blocks high).
The bigger the tower and the more fill, the more it cools.

![Cooling tower](images/cooling_tower.png)

1. Build closed rings of <ItemLink id="cooling_tower_casing" /> on a closed basin floor. Any shape works.
2. The top stays open: the steam leaves there.
3. The <ItemLink id="cooling_tower_controller" /> sits in the wall of the first level, screen outwards.
4. <ItemLink id="cooling_tower_valve" />s in the wall: red takes hot water (and make-up water for the evaporation),
   blue gives the cooled water. Use the wrench to switch a valve.
5. <ItemLink id="cooling_tower_louver" />s around the base give the full natural draught.
6. <ItemLink id="cooling_tower_fill" /> blocks inside add cooling flow.

In creative, `/mdg tower [baseRadius] [waistRadius] [levels]` builds one for you.

<GameScene zoom="1.3" interactive={true}>
  <ImportStructure src="structures/cooling_tower.nbt" />
  <IsometricCamera yaw="195" pitch="30" />
</GameScene>

<Row>
  <RecipeFor id="cooling_tower_casing" />
  <RecipeFor id="cooling_tower_controller" />
  <RecipeFor id="cooling_tower_valve" />
</Row>

<Row>
  <RecipeFor id="cooling_tower_louver" />
  <RecipeFor id="cooling_tower_fill" />
</Row>
