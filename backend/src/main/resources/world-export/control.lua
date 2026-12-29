-- Reads the factory out of a loaded save, watches it work for a while and writes what it saw to
-- script-output/factory-planner/. It only reads: nothing in the world is built, changed or removed.
-- Runs in Factorio 1.1 and 2.x, on a headless server or in the player's own game.
local options = require("options")
local v2 = script.active_mods["base"]:sub(1, 2) ~= "1."

local MACHINES = {"assembling-machine", "furnace", "rocket-silo", "mining-drill", "lab"}
if v2 then MACHINES[#MACHINES + 1] = "agricultural-tower" end
-- What moves or is not a building.
local NOT_DRAWN = {["character"] = true, ["construction-robot"] = true, ["logistic-robot"] = true, ["combat-robot"] = true,
  ["car"] = true, ["spider-vehicle"] = true, ["spider-leg"] = true, ["locomotive"] = true, ["cargo-wagon"] = true,
  ["fluid-wagon"] = true, ["artillery-wagon"] = true, ["entity-ghost"] = true, ["tile-ghost"] = true,
  ["item-request-proxy"] = true, ["character-corpse"] = true, ["cargo-pod"] = true, ["highlight-box"] = true,
  ["rocket-silo-rocket"] = true, ["rocket-silo-rocket-shadow"] = true, ["infinity-cargo-wagon"] = true}
-- Entities outside the machines whose state tells about a fault.
local WATCHED = {"inserter", "ammo-turret", "boiler", "generator", "reactor", "pump", "offshore-pump", "beacon", "roboport"}
local FAULTS = {no_power = true, not_plugged_in_electric_network = true, no_fuel = true, no_ammo = true, frozen = true, low_power = true, no_modules = true}
local EXAMPLES = 5
-- Enemies may destroy the pole from which the statistics are read.
local OTHER_POLES = 20
local MAXIMUM_DRAWN = 300000

local STATUS = {}
for name, value in pairs(defines.entity_status) do STATUS[value] = name end

-- Fields differ between game versions and between entities, so a missing one is no reason to stop.
local function try(read, ...)
  local ok, value = pcall(read, ...)
  if ok then return value end
end
local function round(value) return math.floor(value * 100 + 0.5) / 100 end
local function state() if v2 then return storage end return global end
local function name_of(value) if type(value) == "string" or value == nil then return value end return value.name end
local function quality_of(value) if not v2 or value == nil then return nil end local name = name_of(value); if name ~= "normal" then return name end end
local function add(counts, key, amount) counts[key] = (counts[key] or 0) + (amount or 1) end

local function write(file, content)
  if v2 then helpers.write_file("factory-planner/" .. file, helpers.table_to_json(content))
  else game.write_file("factory-planner/" .. file, game.table_to_json(content)) end
end

-- Forces with players; a save made in the map editor may have none.
local function player_forces()
  local forces = {}
  for _, player in pairs(game.players) do forces[player.force.name] = player.force end
  if next(forces) == nil then forces["player"] = game.forces["player"] end
  return forces
end

local function modules_in(inventory)
  local result = {}
  if not inventory or not inventory.valid then return result, 0 end
  local counts = {}
  for slot = 1, #inventory do
    local stack = inventory[slot]
    if stack.valid_for_read then
      local quality = v2 and quality_of(stack.quality) or nil
      local key = stack.name .. "/" .. (quality or "")
      if counts[key] then counts[key].count = counts[key].count + 1
      else counts[key] = {name = stack.name, quality = quality, count = 1}; result[#result + 1] = counts[key] end
    end
  end
  return result, #inventory
end

local function beacons_of(entity)
  local result, known = {}, {}
  for _, beacon in pairs(try(function() return entity.get_beacons() end) or {}) do
    local quality = v2 and quality_of(beacon.quality) or nil
    local modules = modules_in(beacon.get_module_inventory())
    local key = beacon.name .. "/" .. (quality or "")
    for _, m in pairs(modules) do key = key .. "/" .. m.name .. "/" .. (m.quality or "") .. "/" .. m.count end
    if known[key] then known[key].count = known[key].count + 1
    else known[key] = {name = beacon.name, quality = quality, count = 1, modules = modules}; result[#result + 1] = known[key] end
  end
  return result
end

local function amount_of(product)
  local amount = product.amount or ((product.amount_min or 0) + (product.amount_max or 0)) / 2
  return (amount + (product.extra_count_fraction or 0)) * (product.probability or product.independent_probability or 1)
end

local function describe_recipe(recipe)
  local ingredients, products = {}, {}
  for _, i in pairs(recipe.ingredients) do ingredients[#ingredients + 1] = {name = i.name, amount = i.amount} end
  for _, p in pairs(recipe.products) do if p.name then products[#products + 1] = {name = p.name, amount = amount_of(p)} end end
  return {seconds = recipe.energy, ingredients = ingredients, products = products}
end

-- Mining and research are described like recipes, so that all machines can be judged the same way.
local function mining_as_recipe(ore)
  local mining, products = ore.prototype.mineable_properties, {}
  for _, p in pairs(mining.products or {}) do products[#products + 1] = {name = p.name, amount = amount_of(p)} end
  local ingredients = {}
  if mining.required_fluid then ingredients[1] = {name = mining.required_fluid, amount = (mining.fluid_amount or 0) / 10} end
  return {seconds = mining.mining_time, ingredients = ingredients, products = products, productivity = 0}
end

local function research_as_recipe(technology)
  local ingredients = {}
  for _, i in pairs(technology.research_unit_ingredients) do ingredients[#ingredients + 1] = {name = i.name, amount = i.amount} end
  return {seconds = technology.research_unit_energy / 60, ingredients = ingredients, products = {}, productivity = 0}
end

local function recipe_of(entity)
  local recipe = try(function() return entity.get_recipe() end)
  if recipe then return recipe end
  if entity.type == "furnace" then
    local previous = try(function() return entity.previous_recipe end)
    if previous then
      local name = name_of(previous); name = name_of(name)
      return name and entity.force.recipes[name]
    end
  end
end

local function size_of(entity)
  local prototype = entity.prototype
  local width, height = prototype.tile_width, prototype.tile_height
  local direction = try(function() return entity.direction end) or 0
  local turns = math.floor(direction / (v2 and 4 or 2)) % 4
  if turns % 2 == 1 then width, height = height, width end
  return width, height, turns
end

-- Ore below a drill. A tile reached by two drills counts for the first one.
local function claim_ore(entity, claimed)
  local radius = try(function() return entity.mining_drill_radius end) or try(function() return entity.prototype.get_mining_drill_radius() end)
    or entity.prototype.mining_drill_radius
  local categories = entity.prototype.resource_categories
  if not radius or not categories then return {} end
  local p, own = entity.position, {}
  local found = entity.surface.find_entities_filtered{type = "resource", area = {{p.x - radius, p.y - radius}, {p.x + radius, p.y + radius}}}
  for _, ore in pairs(found) do
    local at = ore.position
    -- The search takes whatever touches the area, the drill only what has its centre inside.
    if categories[ore.prototype.resource_category] and math.abs(at.x - p.x) < radius and math.abs(at.y - p.y) < radius then
      local key = entity.surface.index .. "/" .. at.x .. "/" .. at.y
      if not claimed[key] then claimed[key] = true; own[#own + 1] = ore end
    end
  end
  return own
end

local function ore_left(ores)
  local left, infinite, percent = 0, false, 0
  for _, ore in pairs(ores) do
    if ore.valid then
      left = left + ore.amount
      if ore.prototype.infinite_resource then infinite = true; percent = percent + 100 * ore.amount / ore.prototype.normal_resource_amount end
    end
  end
  return left, infinite, percent
end

local function statistics(force, surface)
  local result = {}
  if v2 then
    result[1] = try(function() return force.get_item_production_statistics(surface) end)
    result[2] = try(function() return force.get_fluid_production_statistics(surface) end)
  elseif surface.index == 1 then
    result = {force.item_production_statistics, force.fluid_production_statistics}
  end
  return result
end

local function totals(forces, surface)
  local made, used = {}, {}
  for _, force in pairs(forces) do
    for _, s in pairs(statistics(force, surface)) do
      for name, count in pairs(s.input_counts) do add(made, name, count) end
      for name, count in pairs(s.output_counts) do add(used, name, count) end
    end
  end
  return made, used
end

-- Per minute over the last hour before the save, as in the production window of the game.
local function last_hour(forces, surface)
  local made, used = {}, {}
  for _, force in pairs(forces) do
    for _, s in pairs(statistics(force, surface)) do
      for category, target in pairs{input = made, output = used} do
        for name in pairs(s[category .. "_counts"]) do
          local rate = try(function()
            if v2 then return s.get_flow_count{name = name, category = category, precision_index = defines.flow_precision_index.one_hour, count = false} end
            return s.get_flow_count{name = name, input = category == "input", precision_index = defines.flow_precision_index.one_hour, count = false}
          end)
          if rate and rate > 0 then add(target, name, rate) end
        end
      end
    end
  end
  return made, used
end

local function network_totals(pole)
  local s = pole.valid and try(function() return pole.electric_network_statistics end)
  if not s then return {}, {} end
  local used, made = {}, {}
  for name, joules in pairs(s.input_counts) do used[name] = joules end
  for name, joules in pairs(s.output_counts) do made[name] = joules end
  return used, made
end

local function most_power(entity)
  local quality = v2 and entity.quality or nil
  local per_tick = try(function() return entity.prototype.get_max_power_output(quality) end) or try(function() return entity.prototype.max_power_output end)
    or try(function() return entity.prototype.get_max_energy_production(quality) end) or try(function() return entity.prototype.max_energy_production end)
  return (per_tick or 0) * 60
end

-- These draw power in bursts, so how much they need together shows only in the statistics.
local IRREGULAR = {["electric-turret"] = true, ["roboport"] = true, ["inserter"] = true}
local NOT_CONSUMERS = {["accumulator"] = true, ["electric-energy-interface"] = true, ["electric-pole"] = true}

-- Electricity of one building that works without a break, with its modules and beacons; nil when it uses none.
local function most_used(entity, known)
  local quality = v2 and entity.quality.name or ""
  local key = entity.name .. "/" .. quality
  local kind = known[key]
  if kind == nil then
    kind = false
    local prototype = entity.prototype
    local source = not NOT_CONSUMERS[entity.type] and try(function() return prototype.electric_energy_source_prototype end)
    if source then
      local most = try(function() return prototype.get_max_energy_usage(quality) end) or try(function() return prototype.max_energy_usage end) or 0
      -- The game counts the whole use of a beacon as its drain as well.
      local drain = entity.type == "beacon" and 0 or try(function() return source.drain end) or 0
      if most + drain > 0 and most < math.huge then kind = {most = most * 60, drain = drain * 60} end
    end
    known[key] = kind
  end
  if not kind then return nil end
  return kind.most * (1 + (try(function() return entity.consumption_bonus end) or 0)) + kind.drain
end

-- The highest use in the last hour before the save, in watts: of everything together and of each irregular consumer.
local function busiest(pole, irregular)
  local s = pole.valid and try(function() return pole.electric_network_statistics end)
  local together, alone = {}, {}
  if not s then return 0, alone end
  -- Those that have never worked are missing from the statistics.
  for name in pairs(irregular) do alone[name] = 0 end
  for name in pairs(s.input_counts) do
    for i = 1, 300 do
      local flow = try(function()
        if v2 then return s.get_flow_count{name = name, category = "input", precision_index = defines.flow_precision_index.one_hour, sample_index = i, count = false} end
        return s.get_flow_count{name = name, input = true, precision_index = defines.flow_precision_index.one_hour, sample_index = i, count = false}
      end) or 0
      together[i] = (together[i] or 0) + flow * 60
      if irregular[name] then alone[name] = math.max(alone[name] or 0, flow * 60) end
    end
  end
  local most = 0
  for _, watts in pairs(together) do most = math.max(most, watts) end
  return most, alone
end

local GENERATORS = {["generator"] = true, ["burner-generator"] = true, ["solar-panel"] = true, ["fusion-generator"] = true, ["accumulator"] = true,
  ["electric-energy-interface"] = true, ["lightning-attractor"] = true}

local function read_surface(world, surface, index, forces, claimed)
  local names, name_index, drawing = world.names, world.name_index, world.drawing
  local networks, network_index = world.networks, world.network_index
  local usage = world.usage
  for _, force in pairs(forces) do
    for _, entity in pairs(surface.find_entities_filtered{force = force}) do
      local kind = entity.type
      if kind == "entity-ghost" then add(world.ghosts, index)
      elseif not NOT_DRAWN[kind] and #drawing < MAXIMUM_DRAWN then
        local number = name_index[entity.name]
        if not number then number = #names; name_index[entity.name] = number; names[number + 1] = {name = entity.name, type = kind} end
        local width, height, turns = size_of(entity)
        drawing[#drawing + 1] = {index - 1, number, round(entity.position.x - width / 2), round(entity.position.y - height / 2), width, height, turns}
      end
      local watts = not NOT_DRAWN[kind] and most_used(entity, usage)
      if kind == "electric-pole" or GENERATORS[kind] or watts then
        local id = try(function() return entity.electric_network_id end)
        if id then
          local network = network_index[index .. "/" .. id]
          if not network then
            network = {surface = index - 1, id = id, capacity = {}, consumers = {}, others = {}, charge = 0, poles = 0, x = entity.position.x, y = entity.position.y}
            network_index[index .. "/" .. id] = network; networks[#networks + 1] = network
          end
          if kind == "electric-pole" then
            network.poles = network.poles + 1
            if not network.pole then network.pole = entity; network.used, network.made = network_totals(entity)
            elseif #network.others < OTHER_POLES then network.others[#network.others + 1] = entity end
          elseif watts then
            local own = network.consumers[entity.name] or {type = kind, count = 0, watts = 0}
            own.count = own.count + 1
            own.watts = own.watts + watts
            network.consumers[entity.name] = own
          end
          if GENERATORS[kind] then
            local own = network.capacity[entity.name] or {type = kind, count = 0, watts = 0}
            own.count = own.count + 1
            if kind == "accumulator" then
              own.joules = (own.joules or 0) + entity.electric_buffer_size
              world.accumulators[#world.accumulators + 1] = {entity = entity, network = network}
            else own.watts = own.watts + most_power(entity) end
            network.capacity[entity.name] = own
          end
        end
      end
    end
    for _, entity in pairs(surface.find_entities_filtered{force = force, type = MACHINES}) do
      local width, height, turns = size_of(entity)
      local modules, slots = modules_in(try(function() return entity.get_module_inventory() end))
      local machine = {surface = index - 1, name = entity.name, type = entity.type, quality = v2 and quality_of(entity.quality) or nil,
        x = round(entity.position.x - width / 2), y = round(entity.position.y - height / 2), width = width, height = height, turns = turns,
        speed = try(function() return entity.crafting_speed end), productivity = try(function() return entity.productivity_bonus end),
        modules = modules, slots = slots, network = try(function() return entity.electric_network_id end), beacons = beacons_of(entity), status = {}, missing = {}}
      local watch = {entity = entity, data = machine, recipes = {}, finished = try(function() return entity.products_finished end) or 0}
      if entity.type == "mining-drill" then
        watch.ores = claim_ore(entity, claimed)
        machine.oreLeft, machine.infinite, machine.yield = ore_left(watch.ores)
        local first = watch.ores[1] or try(function() return entity.mining_target end)
        if first and first.valid then
          machine.recipe = "mine:" .. first.name
          world.recipes[machine.recipe] = world.recipes[machine.recipe] or mining_as_recipe(first)
        end
        machine.speed = (entity.prototype.mining_speed or 0) * (1 + (try(function() return entity.speed_bonus end) or 0))
        watch.previous = machine.oreLeft
      elseif entity.type == "lab" then
        local speed = try(function() return entity.prototype.get_researching_speed(entity.quality) end) or try(function() return entity.prototype.researching_speed end) or 1
        machine.speed = speed * (1 + (try(function() return entity.speed_bonus end) or 0))
        local research = force.current_research
        if research then
          machine.recipe = "research:" .. research.name
          world.recipes[machine.recipe] = world.recipes[machine.recipe] or research_as_recipe(research)
        end
      end
      world.machines[#world.machines + 1] = watch
    end
  end
end

-- The whole factory as the player would copy it, with the place it was taken from: the position of an entity in the
-- text plus x and y is its position on the map.
local function blueprint_of(surface, index, forces, platform)
  local force, most, box = nil, 0, nil
  for _, candidate in pairs(forces) do
    local count = surface.count_entities_filtered{force = candidate}
    if count > most then force, most = candidate, count end
  end
  if not force then return end
  for _, entity in pairs(surface.find_entities_filtered{force = force}) do
    if not NOT_DRAWN[entity.type] then
      local b = entity.bounding_box
      if not box then box = {b.left_top.x, b.left_top.y, b.right_bottom.x, b.right_bottom.y} end
      box = {math.min(box[1], b.left_top.x), math.min(box[2], b.left_top.y), math.max(box[3], b.right_bottom.x), math.max(box[4], b.right_bottom.y)}
    end
  end
  if not box then return end
  local inventory = game.create_inventory(1)
  local stack = inventory[1]
  stack.set_stack("blueprint")
  local taken = try(function()
    return stack.create_blueprint{surface = surface, force = force, area = {{box[1] - 1, box[2] - 1}, {box[3] + 1, box[4] + 1}},
      always_include_tiles = platform, include_entities = true, include_modules = true, include_station_names = true, include_trains = false, include_fuel = false}
  end)
  local result
  if taken then
    -- Parked cars are in the text too, but they are not a part of the factory.
    local vehicles, known = {}, {}
    for _, written in pairs(stack.get_blueprint_entities() or {}) do
      local entity = taken[written.entity_number]
      if entity and entity.valid then
        if not result then
          result = {surface = index - 1, x = round(entity.position.x - written.position.x), y = round(entity.position.y - written.position.y), text = stack.export_stack()}
        end
        if (entity.type == "car" or entity.type == "spider-vehicle") and not known[entity.name] then
          known[entity.name] = true
          vehicles[#vehicles + 1] = entity.name
        end
      end
    end
    if result then result.vehicles = vehicles end
  end
  inventory.destroy()
  return result, {left = box[1], top = box[2], right = box[3], bottom = box[4]}, force
end

local CELL = 8
local MOST_CELLS = 512
local SURROUNDINGS = 640

-- Tiles on which an ordinary machine cannot stand: water, lava and the like.
local function closed_tiles()
  local entities = v2 and prototypes.entity or game.entity_prototypes
  local tiles = v2 and prototypes.tile or game.tile_prototypes
  local own = entities["assembling-machine-1"].collision_mask
  own = own.layers or own
  local names = {}
  for name, tile in pairs(tiles) do
    local mask = tile.collision_mask.layers or tile.collision_mask
    for layer in pairs(own) do if mask[layer] then names[#names + 1] = name; break end end
  end
  return names
end

-- What stands in the way of new buildings around the factory, one letter for every square of CELL tiles.
local function terrain_of(surface, index, box, force, closed)
  local function side(from, to)
    local first, last = math.floor((from - SURROUNDINGS) / 32) * 32, math.ceil((to + SURROUNDINGS) / 32) * 32
    local spare = (last - first) / CELL - MOST_CELLS
    -- An enormous factory is seen only around its middle.
    if spare > 0 then first = first + math.floor(spare * CELL / 64) * 32; last = first + MOST_CELLS * CELL end
    return first, last
  end
  local left, right = side(box.left, box.right)
  local top, bottom = side(box.top, box.bottom)
  local checks = {
    {"b", function(area) return surface.count_entities_filtered{area = area, force = force, limit = 1} > 0 end},
    {"w", function(area) return #closed > 0 and surface.count_tiles_filtered{area = area, name = closed, limit = 1} > 0 end},
    {"e", function(area) return surface.count_entities_filtered{area = area, type = {"unit-spawner", "turret"}, limit = 1} > 0 end},
    {"o", function(area) return surface.count_entities_filtered{area = area, type = "resource", limit = 1} > 0 end},
    {"c", function(area) return surface.count_entities_filtered{area = area, type = "cliff", limit = 1} > 0 end}}
  local rows = {}
  for y = 1, (bottom - top) / CELL do rows[y] = {} end
  for chunk_y = top / 32, bottom / 32 - 1 do
    for chunk_x = left / 32, right / 32 - 1 do
      local exists = surface.is_chunk_generated({chunk_x, chunk_y})
      local ground = not exists and "n" or force.is_chunk_charted(surface, {chunk_x, chunk_y}) and "." or "u"
      local found = {}
      if exists then
        local whole = {{chunk_x * 32, chunk_y * 32}, {chunk_x * 32 + 32, chunk_y * 32 + 32}}
        for _, check in ipairs(checks) do if check[2](whole) then found[#found + 1] = check end end
      end
      for y = 0, 32 / CELL - 1 do
        for x = 0, 32 / CELL - 1 do
          local at_x, at_y = chunk_x * 32 + x * CELL, chunk_y * 32 + y * CELL
          local letter = ground
          for _, check in ipairs(found) do
            if check[2]({{at_x, at_y}, {at_x + CELL, at_y + CELL}}) then letter = check[1]; break end
          end
          rows[(at_y - top) / CELL + 1][(at_x - left) / CELL + 1] = letter
        end
      end
    end
  end
  for y, row in pairs(rows) do rows[y] = table.concat(row) end
  return {surface = index - 1, x = left, y = top, cell = CELL, rows = rows}
end

local function start()
  local forces = player_forces()
  local world = {names = {}, name_index = {}, drawing = {}, networks = {}, network_index = {}, accumulators = {}, machines = {}, recipes = {}, usage = {},
    ghosts = {}, surfaces = {}, blueprints = {}, terrains = {}, start = game.tick, samples = 0, forces = {}}
  for name in pairs(forces) do world.forces[#world.forces + 1] = name end
  local claimed, index = {}, 0
  local closed = try(closed_tiles) or {}
  for _, surface in pairs(game.surfaces) do
    local buildings = 0
    for _, force in pairs(forces) do buildings = buildings + surface.count_entities_filtered{force = force} - surface.count_entities_filtered{force = force, type = "character"} end
    if buildings > 0 then
      index = index + 1
      local made, used = totals(forces, surface)
      local hour_made, hour_used = last_hour(forces, surface)
      local platform = v2 and try(function() return surface.platform end) or nil
      local planet = v2 and try(function() return surface.planet end) or nil
      world.surfaces[index] = {surface = surface, made = made, used = used, data = {name = platform and platform.name or surface.name, platform = platform ~= nil,
        planet = planet and planet.name or nil, hourMade = hour_made, hourUsed = hour_used}}
      read_surface(world, surface, index, forces, claimed)
      local blueprint, box, force = blueprint_of(surface, index, forces, platform ~= nil)
      world.blueprints[#world.blueprints + 1] = blueprint
      if box and not platform then world.terrains[#world.terrains + 1] = try(terrain_of, surface, index, box, force, closed) end
    end
  end
  for _, network in pairs(world.networks) do
    local irregular = {}
    for name, own in pairs(network.consumers) do if IRREGULAR[own.type] then irregular[name] = true end end
    if network.pole then
      local most, alone = busiest(network.pole, irregular)
      network.busiest = most
      for name, watts in pairs(alone) do network.consumers[name].hour = watts end
    end
  end
  state().world = world
end

local function note_missing(watch, status)
  local entity, missing = watch.entity, watch.data.missing
  if entity.type == "lab" then
    local research = entity.force.current_research
    if research and status == "missing_science_packs" then
      for _, pack in pairs(research.research_unit_ingredients) do
        if entity.get_item_count(pack.name) == 0 then add(missing, pack.name) end
      end
    end
    return
  end
  local recipe = recipe_of(entity)
  if not recipe then return end
  for _, i in pairs(recipe.ingredients) do
    local held = i.type == "fluid" and entity.get_fluid_count(i.name) or entity.get_item_count(i.name)
    if held < i.amount then add(missing, i.name) end
  end
end

local SHORTAGE = {item_ingredient_shortage = true, fluid_ingredient_shortage = true, no_ingredients = true, missing_science_packs = true}

local function sample(world)
  world.samples = world.samples + 1
  for _, watch in pairs(world.machines) do
    local entity = watch.entity
    if entity.valid then
      local status = STATUS[entity.status] or "unknown"
      add(watch.data.status, status)
      if status == "low_power" then
        local buffer = entity.electric_buffer_size
        if buffer and buffer > 0 then add(watch, "satisfaction", entity.energy / buffer) end
      end
      if SHORTAGE[status] then note_missing(watch, status) end
      if entity.type ~= "mining-drill" and entity.type ~= "lab" then
        local recipe = recipe_of(entity)
        if recipe then
          add(watch.recipes, recipe.name)
          if not world.recipes[recipe.name] then
            world.recipes[recipe.name] = describe_recipe(recipe)
            world.recipes[recipe.name].productivity = v2 and try(function() return recipe.productivity_bonus end) or 0
          end
        end
      end
    end
  end
  for _, a in pairs(world.accumulators) do
    if a.entity.valid then
      a.network.charge = a.network.charge + a.entity.energy
    end
  end
end

local function most_seen(counts)
  local best, most
  for name, count in pairs(counts) do if not most or count > most then best, most = name, count end end
  return best
end

local function growth(before, after)
  local result = {}
  for name, count in pairs(after) do local more = count - (before[name] or 0); if more > 0 then result[name] = more end end
  return result
end

local function faults(world)
  local result = {}
  for index, s in pairs(world.surfaces) do
    local known = {}
    for _, force_name in pairs(world.forces) do
      for _, entity in pairs(s.surface.find_entities_filtered{force = force_name, type = WATCHED}) do
        local status = STATUS[entity.status]
        -- Such a beacon takes electricity for nothing. The game sees no fault in it.
        if entity.type == "beacon" and not FAULTS[status] and try(function() return entity.get_module_inventory().is_empty() end) then status = "no_modules" end
        if FAULTS[status] then
          local key = entity.name .. "/" .. status
          local fault = known[key]
          if not fault then fault = {surface = index - 1, name = entity.name, type = entity.type, status = status, count = 0, places = {}}; known[key] = fault; result[#result + 1] = fault end
          fault.count = fault.count + 1
          if #fault.places < EXAMPLES then fault.places[#fault.places + 1] = {x = entity.position.x, y = entity.position.y} end
        end
      end
    end
  end
  return result
end

local function trains(world)
  local result = {count = 0, noPath = {}}
  local list = {}
  for _, name in pairs(world.forces) do
    local found = v2 and try(function() return game.train_manager.get_trains{force = name} end) or try(function() return game.forces[name].get_trains() end)
    for _, train in pairs(found or {}) do list[#list + 1] = train end
  end
  for _, train in pairs(list) do
    result.count = result.count + 1
    if train.state == defines.train_state.no_path then
      local front = train.front_stock
      result.noPath[#result.noPath + 1] = front and {x = front.position.x, y = front.position.y} or nil
    end
  end
  return result
end

local function research(world)
  local result = {levels = {}, recipes = {}}
  local force = game.forces[world.forces[1]]
  if force.current_research then result.current = force.current_research.name; result.progress = force.research_progress end
  for name, technology in pairs(force.technologies) do
    if technology.researched then result.levels[name] = technology.level
    elseif technology.level > technology.prototype.level then result.levels[name] = technology.level - 1 end
  end
  for name, recipe in pairs(force.recipes) do if recipe.enabled and not recipe.hidden then result.recipes[#result.recipes + 1] = name end end
  return result
end

local function report(world)
  local seconds = (game.tick - world.start) / 60
  local machines, surfaces, networks = {}, {}, {}
  for i, watch in pairs(world.machines) do
    local data, entity = watch.data, watch.entity
    data.recipe = data.recipe or most_seen(watch.recipes)
    if watch.satisfaction then data.satisfaction = round(watch.satisfaction / data.status.low_power) end
    if entity.valid then
      data.finished = (try(function() return entity.products_finished end) or 0) - watch.finished
      if watch.ores then local left, _, yield = ore_left(watch.ores); data.oreMined = watch.previous - left; data.oreLeft = left; data.yield = yield end
    end
    machines[i] = data
  end
  for i, s in pairs(world.surfaces) do
    local made, used = totals(player_forces(), s.surface)
    s.data.made, s.data.used = growth(s.made, made), growth(s.used, used)
    s.data.ghosts = world.ghosts[i] or 0
    surfaces[i] = s.data
  end
  for _, network in pairs(world.networks) do
    local used, made = {}, {}
    local pole = network.pole
    for _, other in pairs(network.others) do if not pole.valid then pole = other end end
    if pole then
      used, made = network_totals(pole)
      used, made = growth(network.used, used), growth(network.made, made)
    end
    if next(used) or next(made) or next(network.capacity) or next(network.consumers) then
      networks[#networks + 1] = {surface = network.surface, id = network.id, x = network.x, y = network.y, poles = network.poles, used = used, made = made,
        capacity = network.capacity, consumers = network.consumers, busiest = network.busiest, charge = network.charge / math.max(1, world.samples)}
    end
  end
  return {format = 1, gameVersion = script.active_mods["base"], mods = script.active_mods, seconds = seconds, playedSeconds = world.start / 60, samples = world.samples,
    surfaces = surfaces, machines = machines, recipes = world.recipes, networks = networks, faults = faults(world), trains = trains(world),
    research = research(world), names = world.names, drawing = world.drawing,
    blueprints = world.blueprints, terrains = world.terrains}
end

-- In a trial of a blueprint the watching begins when the factory has had time to fill its belts.
if options.waits then remote.add_interface("factory-planner-export", {start = start})
else script.on_init(start) end

script.on_event(defines.events.on_tick, function()
  local world = state().world
  if not world then return end
  local passed = game.tick - world.start
  -- Messages sent before the first tick would be lost.
  if passed == 60 and options.announce then game.print({"factory-planner.started", options.total_ticks / 3600}) end
  if passed % options.sample_ticks == 0 and passed > 0 then sample(world) end
  if passed > 0 and passed % options.report_ticks == 0 then
    local last = passed >= options.total_ticks
    write(last and "world.json" or "partial-" .. passed .. ".json", report(world))
    if last then
      state().world = nil
      log("factory-planner: done")
      if options.announce then game.print({"factory-planner.done"}) end
    end
  end
end)
