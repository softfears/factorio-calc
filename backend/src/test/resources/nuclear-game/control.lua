-- End-to-end test: the only supplies are the exported external ports.
-- No free electricity, filled accumulators or fuel cells. Only the expressly requested
-- short maximum-load diagnostic inserts catalyst; the natural endurance runs never do.
local encoded = require("scenario")
local function setup()
  local case = helpers.json_to_table(encoded)
  local force = game.forces.player
  for _, r in pairs(force.recipes) do r.enabled = true end
  game.map_settings.pollution.enabled = false
  local surface = game.create_surface("nuclear-test", {default_enable_all_autoplace_controls = false})
  surface.generate_with_lab_tiles = true
  local inv = game.create_inventory(1)
  inv[1].set_stack("blueprint")
  assert(inv[1].import_stack(case.text) == 0, "blueprint import failed")
  local entities = inv[1].get_blueprint_entities()
  local reach = 0
  for _, e in pairs(entities) do reach = math.max(reach, math.abs(e.position.x), math.abs(e.position.y)) end
  surface.request_to_generate_chunks({0, 0}, math.ceil(reach / 32) + 4)
  surface.force_generate_chunk_requests()
  local ghosts = inv[1].build_blueprint{surface = surface, force = force, position = {0, 0}, build_mode = defines.build_mode.forced}
  local left, top, count = math.huge, math.huge, 0
  for _, ghost in pairs(ghosts) do
    if ghost.valid and ghost.type == "entity-ghost" then
      local _, e = ghost.revive()
      if e and e.valid then
        local w, h = e.prototype.tile_width, e.prototype.tile_height
        if e.direction % 8 ~= 0 then w, h = h, w end
        left = math.min(left, math.floor(e.position.x - w / 2 + 0.01))
        top = math.min(top, math.floor(e.position.y - h / 2 + 0.01))
        count = count + 1
      end
    end
  end
  inv.destroy()
  assert(count == #entities, "not all entities built: " .. count .. "/" .. #entities)
  local ports = {}
  for _, p in ipairs(case.ports) do
    local fluid = prototypes.fluid[p.itemId] ~= nil
    local kinds = fluid and {"pipe", "pipe-to-ground"} or {"transport-belt", "underground-belt", "splitter"}
    local e = surface.find_entities_filtered{area = {{left + p.x + 0.1, top + p.y + 0.1},
      {left + p.x + 0.9, top + p.y + 0.9}}, type = kinds}[1]
    assert(e, "missing port " .. p.itemId .. " " .. p.x .. "," .. p.y)
    assert(not p.isInput or p.itemId ~= "uranium-235" and p.itemId ~= "uranium-238" and p.itemId ~= "uranium-fuel-cell", "isotope/fuel supplied externally")
    local dir = ({NORTH={0,-1,defines.direction.north}, EAST={1,0,defines.direction.east},
      SOUTH={0,1,defines.direction.south}, WEST={-1,0,defines.direction.west}})[p.edge]
    local first = {x=left+p.x+0.5+dir[1], y=top+p.y+0.5+dir[2]}
    local second = {x=first.x+dir[1], y=first.y+dir[2]}
    local native = false
    -- Native editor sources/sinks on the EXTERNAL ports avoid Lua work on every tick.
    -- If a port is too close to another entity, keep the old direct-port fixture.
    if fluid and surface.can_place_entity{name="infinity-pipe", position=first, force=force} then
      local pipe = surface.create_entity{name="infinity-pipe", position=first, force=force}
      if pipe then
        pipe.set_infinity_pipe_filter{name=p.itemId, percentage=p.isInput and 1 or 0, mode="exactly"}
        native = true
      end
    elseif not fluid and surface.can_place_entity{name="loader-1x1", position=first, force=force}
        and surface.can_place_entity{name="infinity-chest", position=second, force=force} then
      local chest = surface.create_entity{name="infinity-chest", position=second, force=force}
      local loader = surface.create_entity{name="loader-1x1", position=first, force=force,
        direction=p.isInput and (dir[3]+8)%16 or dir[3], type=p.isInput and "output" or "input"}
      if chest and loader then
        chest.remove_unfiltered_items = true
        if p.isInput then chest.set_infinity_container_filter(1,{name=p.itemId,count=100,mode="at-least"}) end
        native = true
      else
        if chest then chest.destroy() end
        if loader then loader.destroy() end
      end
    end
    if not native then
      ports[#ports+1] = {entity=e,name=p.itemId,input=p.isInput,fluid=fluid,
        lines=not fluid and {e.get_transport_line(1),e.get_transport_line(2)} or nil}
    end
  end
  local reactors = surface.find_entities_filtered{name = "nuclear-reactor"}
  local turbines = surface.find_entities_filtered{name = "steam-turbine"}
  local kovarex, uranium, recycling, fuel = {}, {}, {}, {}
  for _, e in pairs(surface.find_entities_filtered{type = "assembling-machine"}) do
    local recipe = e.get_recipe()
    if recipe then
      local list = ({["kovarex-enrichment-process"] = kovarex, ["uranium-processing"] = uranium,
        ["nuclear-fuel-reprocessing"] = recycling, ["uranium-fuel-cell"] = fuel})[recipe.name]
      if list then list[#list+1] = e end
    end
  end
  assert(#reactors == case.reactors and #kovarex > 0 and #uranium > 0 and #recycling > 0 and #fuel > 0, "incomplete nuclear district: " .. #reactors .. " reactors, " .. #kovarex .. " Kovarex, " .. #uranium .. " uranium, " .. #recycling .. " recycle, " .. #fuel .. " fuel")
  if case.seeded then
    for _, e in ipairs(kovarex) do
      assert(e.get_inventory(defines.inventory.crafter_input).insert{name="uranium-235",count=40}==40)
    end
  end
  local switch = surface.find_entities_filtered{name = "power-switch"}[1]
  assert(switch, "no startup power switch")
  local main = switch.get_wire_connector(defines.wire_connector_id.power_switch_left_copper).connections[1].target.owner
  local load = surface.create_entity{name = "nuclear-test-load", position = main.position, force = force}
  assert(load, "cannot place load")
  local perTick = case.megawatts * 1000000 / 60
  load.electric_buffer_size = perTick * 2
  storage.test = {burn = {}, refuels = {}, ports = ports, reactors = reactors, turbines = turbines, kovarex = kovarex,
    uranium = uranium, recycling = recycling, fuel = fuel, load = load, case = case, perTick = perTick,
    start = game.tick, goodSamples = 0, totalSamples = 0, sustained = 0}
end
local function crafts(entities)
  local n = 0
  for _, e in pairs(entities) do n = n + e.products_finished end
  return n
end
local function serve(g)
  for _, p in pairs(g.ports) do
    if p.fluid then
      if p.input then p.entity.insert_fluid{name = p.name, amount = 1000}
      else p.entity.extract_fluid{name = p.name, amount = 1000} end
    else
      for _, line in ipairs(p.lines) do
        if p.input then line.insert_at_back{name = p.name, count = 1}
        else line.remove_item{name = p.name, count = 8} end
      end
    end
  end
end
-- Heat can come from neighbours. Check fresh fuel independently in each burner.
local function sampleBurners(g)
  for i, reactor in ipairs(g.reactors) do
    local energy = reactor.burner.remaining_burning_fuel
    if g.burn[i] and energy > g.burn[i] then
      g.refuels[i] = (g.refuels[i] or 0) + 1
    end
    g.burn[i] = energy
  end
end

local function read(g)
  local minTemp = math.huge
  local minRefuels = math.huge
  for i, r in ipairs(g.reactors) do
    minTemp = math.min(minTemp, r.temperature)
    minRefuels = math.min(minRefuels, g.refuels[i] or 0)
  end
  local steam = 0
  for _, t in pairs(g.turbines) do
    local f = t.get_fluid_count("steam")
    if f > 0 then steam = steam + 1 end
  end
  return {minRefuels = minRefuels, ticks = game.tick - g.start, reactors = #g.reactors, minTemperature = minTemp,
    steamTurbines = steam, turbines = #g.turbines, uranium = crafts(g.uranium),
    enrichment = crafts(g.kovarex), fuel = crafts(g.fuel), recycling = crafts(g.recycling),
    firstSteamSeconds = g.firstSteamSeconds, firstLoadSeconds = g.firstLoadSeconds, peakSeconds = g.peakSeconds,
    firstFailure = g.firstFailure, loadEnergy = g.load.energy, samples = g.totalSamples, goodSamples = g.goodSamples,
    sustained = g.sustained, loading = g.loadedAt ~= nil, peak = g.peak == true,
    peakMegawatts = g.case.peakMegawatts, seeded = g.case.seeded == true,
    windowFuel = crafts(g.fuel) - (g.windowFuel or crafts(g.fuel)),
    windowRecycling = crafts(g.recycling) - (g.windowRecycling or crafts(g.recycling))}
end
script.on_nth_tick(1, function()
  if not storage.test then setup() end
  local g = storage.test
  if g.done then return end
  local dt = game.tick - g.start
  if dt % 4 == 0 then serve(g) end
  if dt % 60 ~= 0 then return end
  sampleBurners(g)
  local r = read(g)
  -- The factory already draws its own power. First steam in one row does not
  -- mean the remote exchangers in the remaining modules have warmed up.
  if not g.firstSteamSeconds and r.steamTurbines > 0 then g.firstSteamSeconds = dt / 60 end
  if not g.loadedAt and r.minTemperature >= 500 and r.turbines > 0
      and r.steamTurbines == r.turbines and r.fuel > 0 then
    g.firstLoadSeconds = dt / 60
    g.loadedAt = dt
    g.load.power_usage = g.perTick
  elseif g.loadedAt then
    if dt - g.loadedAt >= 3600 then
      g.totalSamples = g.totalSamples + 1
      local ok = g.load.energy >= g.perTick * 0.95 and r.minTemperature >= 500
      if ok then
        g.goodSamples = g.goodSamples + 1
        g.sustained = g.sustained + 60
      else
        if not g.firstFailure then
          g.firstFailure = {seconds = dt / 60, demandMW = g.perTick * 60 / 1e6,
            minTemperature = r.minTemperature, steamTurbines = r.steamTurbines,
            fuel = r.fuel, enrichment = r.enrichment, recycling = r.recycling}
          log("First nuclear load failure " .. helpers.table_to_json(g.firstFailure))
        end
        g.sustained = 0
        g.refuels = {}
        g.windowFuel, g.windowRecycling = nil, nil
      end
      if not g.peak and g.sustained >= 18000 then
        -- Ramp only after five good minutes at requested demand, then verify the
        -- measured installed maximum (minus actual conservative internal draw).
        g.peakSeconds = dt / 60
        g.peak = true
        g.perTick = g.case.peakMegawatts * 1000000 / 60
        g.load.electric_buffer_size = g.perTick * 2
        g.load.power_usage = g.perTick
        g.loadedAt = dt
        g.sustained = 0
        g.refuels = {}
        g.windowFuel, g.windowRecycling = nil, nil
      elseif g.peak and g.sustained == 60 then
        g.refuels = {}
        g.windowFuel, g.windowRecycling = r.fuel, r.recycling
      end
    end
  end
  if dt % 36000 == 0 then log("NUCLEAR " .. helpers.table_to_json(read(g))) end
  if (g.peak and g.sustained >= g.case.sustainedTicks and r.recycling > 0 and r.enrichment > 0
      and r.windowFuel > 0 and r.windowRecycling > 0) or dt >= g.case.maxTicks then
    helpers.write_file("nuclear.json", helpers.table_to_json(read(g)))
    g.done = true
  end
end)
