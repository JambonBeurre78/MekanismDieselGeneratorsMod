---
navigation:
  parent: create/index.md
  title: Shaft coupling
  icon: mekanismdieselgenerators:shaft_coupling
  position: 10
item_ids:
  - mekanismdieselgenerators:shaft_coupling
---

# Shaft coupling

Place the <ItemLink id="shaft_coupling" /> on an engine's energy port and the engine turns a Create shaft at 64 rpm,
giving 1 SU per FE/t the engine sends (both in `[createShaftCoupling]`). It only asks the engine for the stress your
machines use (+10 %), so the engine throttles up and down with them; past the engine's power, the network is
overstressed.

<Row>
  <RecipeFor id="shaft_coupling" />
</Row>
