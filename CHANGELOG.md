# Changelog

## 1.5.1: twin-turbo petrol engines

### World generation
- **Chavalon (hillside power station)** is back: units are placed on the natural slope, the ground and the routes follow the terrain, the boiler flue
  gas goes up the chimney, the plant is self-sufficient and an HV line runs round the site (up to 4 substations tried, backward grid rows, a softer cliff
  rule near a station's start). Worldgen and `/mdg spawn hill_plant`.
- **Fixed: `/locate` on a refinery site, offshore platform or power station could freeze the server** until the watchdog killed it (terrain mods
  make each candidate expensive). The search now stops after `worldgen.locateSeconds` (10 s by default; run it again to search farther),
  the refinery site samples its terrain side by side (about 1.7 x faster) and the offshore platform checks biome and oil before the terrain
  (about 6 x faster). Same sites as before.

### Recipe viewers
- **Fixed: JEI and REI showed no recipe page for the refinery units listed after the delayed coker** (hydrotreater, reformer, FCC, blending, offshore
  units...): the coker's two recipes registered its category twice.

### Machines
- **Every petrol engine is now a twin-turbo multiblock** built from construction blocks and formed with the wrench (two turbo casings in each pattern,
  two turbochargers and an intercooler on the models): **compact I3 genset (2 x 2 x 3, 60 kW)**, **I4 (2 x 2 x 5, 150 kW)**, **V6 (3 x 3 x 6, 200 kW)**,
  the **petrol V8 now twin-turbo at 300 kW** (same footprint, two turbo casings in the front of its top layer) and the **Create petrol power unit at
  120 kW** (twin-turbo flat-four). Fuel use from the energy model, Jade / MachineInfo / ComputerCraft, EMI / JEI pages, Ponder and GuideME updated.
- The one-block portable genset and the one-block I4, I4 Turbo and V6 of 1.5.0 can no longer be crafted and left the creative tab; those already placed
  keep working (legacy). An existing config still holding the old V8 / power unit defaults is moved to the new ratings (values you changed are kept).

### Petrol sounds
- **Petrol engine sounds v3**, resynthesized from measurements of real petrol engine recordings (no audio reused): one set per engine.

### Blueprint and jerrycan
- **Blueprint selection screen**: pick the machine in a GUI instead of cycling in the air.
- **The jerrycan works like a bucket**: right click a tank or a fluid source to fill or empty it.

### Performance and saves
- **Pipes, cables and the item tube keep their connections in the block entity**: 114 block states instead of 386 296 (less memory, faster load).
  Placed pipes and cables are converted when their chunk loads.
- **Compact neighbour lookup for the mod's block states (mixin)**: about 3.5 GB less heap on a server with the mod's blocks loaded.

### Textures
- **Port and controller faces unified (option C)**: centred fittings, item hatches, drive ends and controller screens, graphics on the outward face only.
- **Legacy gensets, helicopter engine, turbines and marine engine** regenerated with the new ports and screens (no graphic leaks).

### API
- `ItemTubeBlock.shaped(BlockGetter, BlockPos, BlockState)` is gone: use `ItemTubeBlock.reshapeAt(LevelAccessor, BlockPos)` (the sides now live in the block entity).
