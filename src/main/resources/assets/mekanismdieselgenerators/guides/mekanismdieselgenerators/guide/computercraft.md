---
navigation:
  title: ComputerCraft
  icon: mekanismdieselgenerators:control_panel
  parent: automation.md
  position: 10
---

# ComputerCraft (CC: Tweaked)

With CC: Tweaked installed, the machines are peripherals. Put a computer (or a wired modem) against any block of a formed machine.

## `mdg_engine` (every engine)

| Function | Returns |
|---|---|
| `getMachine()` | machine id (`genset`, `genset12`, `genset8`, `genset6`, `petrol8`, `heli`, `turbine`, `marine6`) |
| `getState()` | `OFF`, `CRANKING`, `STARTING`, `IDLE`, `RUNNING`, `STOPPING` |
| `isRunning()` | true at idle or under load |
| `getRpm()` | engine speed |
| `getPower()` / `getMaxPower()` | FE/t produced now / rated FE/t |
| `getLoad()` | 0 to 1 |
| `getFuelRate()` | fuel use, mB/t |
| `getFuel()` | `{amount, capacity, fluid}` |
| `getCoolant()` | `{cold = {...}, hot = {...}}` |
| `getTemperature()` | water temperature in °C (exhaust gas temperature on turbines) |
| `isOverheated()` | true after a 110 °C trip, until it is back under 90 °C |
| `getOil()` | oil level, 0 to 1 |
| `getBrokenPart()` | `piston`, `rod`, `fuel_pump`, `water_pump` or nil |
| `getEnergy()` | `{stored, capacity}` |
| `start()` / `stop()` | like the panel's Start / Stop button (redstone control still applies) |
| `setThrottle(n)` / `getThrottle()` | hand throttle 0..100 %, or -1 for automatic |

## `mdg_process` (anaerobic digester, small cooling tower)

| Function | Returns |
|---|---|
| `getMachine()` | machine id (`digester`, `cooltower`...) |
| `isWorking()` | true while it processes |
| `isPowered()` | true when it has the energy it needs |
| `getRate()` | methane or water made, mB/t |
| `getEnergy()` | FE stored |
| `getTanks()` | digester: `water`, `methane` (tanks), `feed` (items), `matter` (pending); others: `hot`, `cold` |

## `mdg_cooling_tower` (hyperboloid tower controller)

| Function | Returns |
|---|---|
| `isFormed()` | true when the tower is built |
| `getMaxFlow()` | hot water it can cool, mB/t |
| `getLevels()` | number of levels |
| `getFills()` | number of fill blocks |
| `getStatus()` | list of the screen's lines |

## Example: basic engine monitor

```lua
local engine = peripheral.find("mdg_engine")
if engine then
  print("Machine: " .. engine.getMachine())
  print("State: " .. engine.getState() .. " | RPM: " .. engine.getRpm())
  print("Power: " .. engine.getPower() .. " FE/t")
else
  print("No engine peripheral found!")
end
```

## Example: keep the battery charged, warn on low oil

```lua
local engine = peripheral.find("mdg_engine")
local cell = peripheral.find("inductionPort")   -- Mekanism induction matrix
while true do
  local fill = cell.getEnergyFilledPercentage()
  if fill < 0.3 and not engine.isRunning() then engine.start() end
  if fill > 0.95 then engine.stop() end
  if engine.getOil() < 0.2 then print("Low oil: " .. math.floor(engine.getOil() * 100) .. " %") end
  local broken = engine.getBrokenPart()
  if broken then print("Broken part: " .. broken) end
  sleep(5)
end
```
