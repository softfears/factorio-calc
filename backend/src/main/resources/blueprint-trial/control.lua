-- Builds a blueprint in an empty world, brings the ingredients to its inputs, takes what comes out and writes down how
-- much it was. When the factory stays below its plan, the export mod then watches every machine to find the reason.
local case = require("case")
local v2 = script.active_mods["base"]:sub(1, 2) ~= "1."

local WINDOW = 5 * 60 * 60
-- Products are taken a little faster than planned: without any limit the quick ones would starve the slow ones.
local TAKEN = 1.02
local ENOUGH = 0.95
-- What lies on the belts at the start lasts for so long. With less, large factories lose their balance; with more, machines
-- wait until it is gone.
local STOCK_SECONDS = 400
-- Belts are at least this full. The end of a long branch gets nothing until the branch fills, because a splitter sends half of
-- everything to each side.
local LEAST_STOCK = 0.5
-- How often machines are looked at, in ticks.
local LOOK_EVERY = 300
-- Of the time that machines wait for room for their products. Above it, they could make more than they do.
local BLOCKED = 0.02
-- Ends of belts and pipes are not served in every tick, which would take a quarter of the time of a large factory.
local ITEM_LENGTH = 0.25
local BELT_REST = 4
local FLUID_REST = 10
-- A factory that has not changed by more than this for so long has settled, and will not get faster.
local SETTLED = 0.02
local SETTLED_WINDOWS = 6
local STEADY_WINDOWS = 3
-- Trains leave only with a full load, so a city makes its first products after more than an hour.
local SETTLED_WINDOWS_WITH_TRAINS = 24
-- An item made by so much more than it is used gathers on belts.
local FILLING = 0.05
-- Full belts of ore hide for a while that too little of it comes.
local EARLIEST = 2 * WINDOW
-- After so long nothing that comes along a belt is waited for any more in a game that starts with items on the belts.
local PATIENCE = 12 * WINDOW
local BELTS = {"transport-belt", "underground-belt", "splitter"}
local PIPES = {"pipe", "pipe-to-ground"}
local ENDS = {"transport-belt", "underground-belt", "splitter", "pipe", "pipe-to-ground"}
local TECHNOLOGY = "factory-planner-trial"

local function state() if v2 then return storage end return global end
-- Names of fields differ between versions of the game.
local function try(call, ...)
  local ok, value = pcall(call, ...)
  if ok then return value end
end
local function add(counts, key, amount) counts[key] = (counts[key] or 0) + (amount or 1) end
local function write(file, content)
  if v2 then helpers.write_file("trial/" .. file, helpers.table_to_json(content)) else game.write_file("trial/" .. file, game.table_to_json(content)) end
end

local function put_item_at(line, position, name)
  if case.beltStack == 1 then return line.insert_at(position, {name = name, count = 1}) end
  return line.insert_at(position, {name = name, count = case.beltStack}, case.beltStack)
end

local function size_of(entity)
  local width, height = entity.prototype.tile_width, entity.prototype.tile_height
  if entity.direction % (v2 and 8 or 4) ~= 0 then width, height = height, width end
  return width, height
end

-- Some recipes and buildings work only on certain planets.
local function add_conditions(prototype, properties)
  for _, c in pairs(try(function() return prototype.surface_conditions end) or {}) do
    properties[c.property] = math.max(c.min, properties[c.property] or c.min)
  end
end

local function make_surface(entities)
  local reach, properties = 0, {}
  for _, e in pairs(entities) do
    reach = math.max(reach, math.abs(e.position.x), math.abs(e.position.y))
    if v2 then
      add_conditions(prototypes.entity[e.name], properties)
      if e.recipe then add_conditions(prototypes.recipe[e.recipe], properties) end
    end
  end
  local chunks = math.ceil(2 * reach / 32) + 2
  local surface = game.create_surface("factory", {default_enable_all_autoplace_controls = false})
  surface.always_day = true
  for property, value in pairs(properties) do surface.set_property(property, value) end
  if v2 then
    surface.generate_with_lab_tiles = true
    surface.request_to_generate_chunks({0, 0}, chunks)
    surface.force_generate_chunk_requests()
  else
    for x = -chunks, chunks do for y = -chunks, chunks do
      surface.set_chunk_generated_status({x, y}, defines.chunk_generated_status.entities)
      local tiles = {}
      for a = 0, 31 do for b = 0, 31 do tiles[#tiles + 1] = {name = "lab-dark-1", position = {x * 32 + a, y * 32 + b}} end end
      surface.set_tiles(tiles, false)
    end end
  end
  return surface
end

local function prepare_force(force)
  for _, recipe in pairs(force.recipes) do recipe.enabled = true end
  try(function() force.inserter_stack_size_bonus = case.hand - 1 end)
  if v2 then force.bulk_inserter_capacity_bonus = case.bulkHand - 1 else force.stack_inserter_capacity_bonus = case.bulkHand - 1 end
  if case.beltStack > 1 then try(function() force.belt_stack_size_bonus = case.beltStack - 1 end) end
  force.laboratory_speed_modifier = case.labSpeed
  force.laboratory_productivity_bonus = case.labProductivity
  for name, bonus in pairs(case.recipeProductivity) do try(function() force.recipes[name].productivity_bonus = bonus end) end
  if force.technologies[TECHNOLOGY] then
    force.add_research(TECHNOLOGY)
  end
end

-- Modules, and the first fuel of locomotives.
local function insert_requested(surface)
  for _, proxy in pairs(surface.find_entities_filtered{type = "item-request-proxy"}) do
    local target = proxy.proxy_target
    local inventory = target.type == "locomotive" and target.get_fuel_inventory() or target.get_module_inventory()
    if inventory then
      if v2 then
        for _, plan in pairs(proxy.insert_plan) do
          for _, place in pairs(plan.items.in_inventory or {}) do
            local name, quality = plan.id.name, plan.id.quality
            inventory.insert{name = type(name) == "string" and name or name.name, quality = quality and (type(quality) == "string" and quality or quality.name) or nil, count = place.count or 1}
          end
        end
      else
        for name, count in pairs(proxy.item_requests) do inventory.insert{name = name, count = count} end
      end
    end
    proxy.destroy()
  end
end

local function give(machine, ingredient, crafts)
  if ingredient.type == "fluid" then try(function() machine.insert_fluid{name = ingredient.name, amount = crafts * ingredient.amount} end)
  else machine.insert{name = ingredient.name, count = crafts * ingredient.amount} end
end

-- What a player does by hand once: the first batch for recipes that use their own product, and robots.
local function start_up(surface)
  for _, machine in pairs(surface.find_entities_filtered{type = {"assembling-machine", "furnace"}}) do
    local recipe = machine.get_recipe()
    local made = {}
    if recipe then for _, p in pairs(recipe.products) do made[p.name or ""] = true end end
    for _, i in pairs(recipe and recipe.ingredients or {}) do if made[i.name] then give(machine, i, 2) end end
    -- Machines that burn nutrients usually make them too.
    try(function() if machine.burner and machine.burner.fuel_categories["nutrients"] then machine.burner.inventory.insert{name = "nutrients", count = 20} end end)
  end
  local wants_items = false
  for _, chest in pairs(surface.find_entities_filtered{type = "logistic-container"}) do
    local mode = chest.prototype.logistic_mode
    wants_items = wants_items or mode == "requester" or mode == "buffer"
  end
  if wants_items then
    for _, port in pairs(surface.find_entities_filtered{type = "roboport"}) do port.get_inventory(defines.inventory.roboport_robot).insert{name = "logistic-robot", count = 25} end
  end
end

local function length_of(belt, line, number)
  if v2 then return line.line_length end
  if number <= 2 then return 1 end
  local other = belt.neighbours
  return other and math.abs(other.position.x - belt.position.x) + math.abs(other.position.y - belt.position.y) or 0
end

-- A new factory spends most of its time on filling its belts and machines, so it starts with something in them. Belts of
-- what comes from outside are full. The rest gets what is used in a few minutes: as long as more lies there, machines have
-- to wait, and the factory lives on it.
local function stock_up(surface, belt_at)
  local supplied = {}
  for _, port in pairs(case.ports) do if port.input then supplied[port.item] = true end end
  for item, places in pairs(case.belts) do
    -- Items on every quarter of a tile.
    local share = supplied[item] and 1 or math.min(1, math.max(LEAST_STOCK, STOCK_SECONDS * (case.needs[item] or 0) / (#places / 3) * ITEM_LENGTH))
    local credit = 0.5
    for i = 1, #places, 3 do
      local belt, side = belt_at(places[i], places[i + 1]), places[i + 2]
      if belt then
        -- The part of an underground belt below the ground has its own two sides.
        for number = side, belt.type == "underground-belt" and 4 or 2, 2 do
          local line = belt.get_transport_line(number)
          for position = 0, length_of(belt, line, number), ITEM_LENGTH do
            credit = credit + share
            if credit >= 1 then
              credit = credit - 1
              put_item_at(line, position, item)
            end
          end
        end
      end
    end
  end
  for _, machine in pairs(surface.find_entities_filtered{type = {"assembling-machine", "furnace"}}) do
    local recipe = machine.get_recipe()
    for _, i in pairs(recipe and recipe.ingredients or {}) do give(machine, i, 2) end
  end
  for _, lab in pairs(surface.find_entities_filtered{type = "lab"}) do
    for _, pack in pairs(case.packs) do lab.insert{name = pack, count = 2} end
  end
end

-- The most of every item that one craft takes or gives.
local function batches_of(surface)
  local result = {}
  for _, machine in pairs(surface.find_entities_filtered{type = {"assembling-machine", "furnace"}}) do
    local recipe = machine.get_recipe()
    for _, list in pairs(recipe and {recipe.ingredients, recipe.products} or {}) do
      for _, part in pairs(list) do if part.name then result[part.name] = math.max(result[part.name] or 1, part.amount or part.amount_max or 1) end end
    end
  end
  return result
end

-- How machines spend their time is counted by what they make.
local function machines_of(surface)
  local result = {}
  for _, entity in pairs(surface.find_entities_filtered{type = {"assembling-machine", "furnace"}}) do
    result[#result + 1] = {entity = entity}
  end
  return result
end

-- One source of electricity for every network of poles.
local function add_power(surface, force)
  local networks, count = {}, 0
  for _, pole in pairs(surface.find_entities_filtered{type = "electric-pole"}) do
    if not networks[pole.electric_network_id] then
      surface.create_entity{name = "factory-planner-trial-power", position = pole.position, force = force}
      networks[pole.electric_network_id] = true
      count = count + 1
    end
  end
  return count
end

local TRAINS = {["locomotive"] = true, ["cargo-wagon"] = true, ["fluid-wagon"] = true, ["artillery-wagon"] = true}
local TRACKS = {["straight-rail"] = true, ["half-diagonal-rail"] = true, ["curved-rail-a"] = true, ["curved-rail-b"] = true, ["curved-rail"] = true}
local function build_step(kind) return TRACKS[kind] and 1 or TRAINS[kind] and 3 or 2 end

-- A native loader provides the exact belt speed without discrete Lua insertion.
-- Only unrestricted sources on the external edge qualify; limited or single-lane
-- supplies keep the metered Lua fixture. Display panels are decorative and can
-- occupy the second tile of an external port, where the chest needs to stand.
local function native_input(surface, force, entity, p)
  if not v2 or not p.input or p.fluid or p.limited or p.oneSide or case.beltStack ~= 1
      or entity.type ~= "transport-belt" then return false end
  local gap = ITEM_LENGTH / entity.prototype.belt_speed
  if gap == math.floor(gap) then return false end -- integer cadence is exact in Lua
  local direction = ({NORTH={0,-1,defines.direction.north}, EAST={1,0,defines.direction.east},
    SOUTH={0,1,defines.direction.south}, WEST={-1,0,defines.direction.west}})[p.edge]
  if not direction then return false end
  local inward = (direction[3]+8)%16
  if entity.direction ~= inward then return false end
  local name = "factory-planner-trial-loader-" .. entity.name
  if not prototypes.entity[name] then return false end
  local x, y = entity.position.x, entity.position.y
  local first = {x=x+direction[1], y=y+direction[2]}
  local second = {x=x+2*direction[1], y=y+2*direction[2]}
  if not surface.can_place_entity{name=name, position=first, direction=inward, force=force} then return false end
  if not surface.can_place_entity{name="infinity-chest", position=second, force=force} then
    local panels = surface.find_entities_filtered{area={{second.x-0.4,second.y-0.4},{second.x+0.4,second.y+0.4}}}
    if #panels ~= 1 or panels[1].type ~= "display-panel" then return false end
    panels[1].destroy()
  end
  if not surface.can_place_entity{name="infinity-chest", position=second, force=force} then return false end
  local chest = surface.create_entity{name="infinity-chest", position=second, force=force}
  local loader = surface.create_entity{name=name, position=first, force=force, direction=inward, type="output"}
  if not chest or not loader then
    if chest then chest.destroy() end
    if loader then loader.destroy() end
    return false
  end
  chest.remove_unfiltered_items = true
  chest.set_infinity_container_filter(1,{name=p.item,count=100,mode="at-least"})
  return true
end

local function build()
  local inventory = game.create_inventory(1)
  local stack = inventory[1]
  stack.set_stack("blueprint")
  if stack.import_stack(case.text) ~= 0 then return {problem = "import"} end
  local entities = stack.get_blueprint_entities() or {}
  local surface, force = make_surface(entities), game.forces["player"]
  prepare_force(force)
  local arguments = {surface = surface, force = force, position = {0, 0}}
  if v2 then arguments.build_mode = defines.build_mode.forced else arguments.force_build = true end
  local wanted, built, failed = {}, {}, {}
  for _, e in pairs(entities) do add(wanted, e.name) end
  local ghosts = stack.build_blueprint(arguments)
  -- Stations and signals need tracks beside them, and trains need all of their track.
  for step = 1, 3 do
    for _, ghost in pairs(ghosts) do
      if ghost.valid and ghost.type == "entity-ghost" and build_step(ghost.ghost_type) == step then
        local _, entity = ghost.revive()
        if entity then built[#built + 1] = entity; add(wanted, entity.name, -1) end
      end
    end
  end
  for name, count in pairs(wanted) do if count > 0 then failed[name] = count end end
  inventory.destroy()
  insert_requested(surface)

  local left, top = math.huge, math.huge
  for _, entity in pairs(built) do
    if entity.valid then
      local width, height = size_of(entity)
      left = math.min(left, math.floor(entity.position.x - width / 2 + 0.01))
      top = math.min(top, math.floor(entity.position.y - height / 2 + 0.01))
    end
  end
  local networks = add_power(surface, force)
  local locomotives = surface.find_entities_filtered{type = "locomotive"}
  for _, locomotive in pairs(locomotives) do locomotive.train.manual_mode = false end
  start_up(surface)
  local is_stocked = next(case.belts) ~= nil

  local function at(x, y, kinds)
    return surface.find_entities_filtered{area = {{left + x + 0.1, top + y + 0.1}, {left + x + 0.9, top + y + 0.9}}, type = kinds}[1]
  end
  if is_stocked then stock_up(surface, function(x, y) return at(x, y, {"transport-belt", "underground-belt"}) end) end
  local ports, lost = {}, 0
  for _, p in pairs(case.ports) do
    local entity = at(p.x, p.y, p.fluid and PIPES or BELTS)
    if entity then ports[#ports + 1] = {entity = entity, item = p.item, input = p.input, fluid = p.fluid, rate = p.rate / 60, limited = p.limited, one_side = p.oneSide, credit = {0, 0},
      native = native_input(surface, force, entity, p), last = game.tick - 1, next = game.tick}
    else lost = lost + 1 end
  end
  local chests = {}
  for _, c in pairs(case.chests) do
    local entity = at(c.x, c.y, {"container", "logistic-container"})
    if entity then chests[#chests + 1] = {entity = entity, item = c.item, rate = c.rate / 60, credit = 0} else lost = lost + 1 end
  end
  return {surface = surface, force = force, ports = ports, chests = chests, left = left, top = top, moved = {}, used = {}, came = {}, went = {}, batches = batches_of(surface), machines = machines_of(surface), is_stocked = is_stocked, has_trains = #locomotives > 0, short = {}, looks = {}, parts = {}, totals = {}, flows = {}, history = {}, start = game.tick, finish = game.tick + case.totalTicks,
    facts = {wanted = #entities, built = #built, failed = failed, networks = networks, lostPorts = lost, left = left, top = top}}
end

local function statistics_of(factory)
  return v2 and factory.force.get_item_production_statistics(factory.surface) or factory.force.item_production_statistics
end

local function fluid_statistics_of(factory)
  return v2 and factory.force.get_fluid_production_statistics(factory.surface) or factory.force.fluid_production_statistics
end

local function used_packs(factory)
  local result = {}
  local statistics = statistics_of(factory)
  for _, pack in pairs(case.packs) do result[pack] = statistics.get_output_count(pack) end
  return result
end

local function put_fluid(entity, name, amount) return entity.insert_fluid{name = name, amount = amount} end
local function take_fluid(entity, name, amount)
  return try(function() return entity.extract_fluid{name = name, amount = amount} end) or try(function() return entity.remove_fluid{name = name, amount = amount} end) or 0
end

local function put_item(line, name)
  if case.beltStack == 1 then return line.insert_at_back({name = name, count = 1}) end
  return line.insert_at_back({name = name, count = case.beltStack}, case.beltStack)
end

-- Ticks until another item fits on a belt that moves.
local function gap_of(belt)
  return math.max(1, math.floor(ITEM_LENGTH / belt.prototype.belt_speed))
end

-- ticks: how many have passed since the last time. Returns after how many to come back.
local function serve_input(factory, port, ticks)
  local entity, moved = port.entity, 0
  if port.fluid then
    moved = put_fluid(entity, port.item, port.limited and port.rate * ticks or 1000)
  else
    local sides = port.one_side and 1 or 2
    for side = 1, sides do
      if port.limited then port.credit[side] = math.min(port.credit[side] + ticks * port.rate / sides, 4 * case.beltStack) end
      if (not port.limited or port.credit[side] >= case.beltStack) and put_item(entity.get_transport_line(side), port.item) then
        if port.limited then port.credit[side] = port.credit[side] - case.beltStack end
        moved = moved + case.beltStack
      end
    end
  end
  if moved > 0 then add(factory.moved, "in:" .. port.item, moved) end
  if port.fluid then return FLUID_REST end
  if moved > 0 then
    port.gap = port.gap or gap_of(entity)
    return port.gap
  end
  -- Express belts take a fractional number of ticks per item. After the floor of
  -- that interval the next position may still be occupied for one tick.
  -- Retrying four ticks later silently throttles even an unlimited source.
  return 1
end

local function serve_output(factory, port, ticks)
  if port.fluid then
    port.credit[1] = port.limited and math.min(port.credit[1] + ticks * port.rate * TAKEN, math.max(100, 60 * port.rate)) or 1000
    local moved = take_fluid(port.entity, port.item, port.credit[1])
    port.credit[1] = port.credit[1] - moved
    if moved > 0 then add(factory.moved, "out:" .. port.item, moved) end
    return
  end
  if port.limited then port.credit[1] = math.min(port.credit[1] + ticks * port.rate * TAKEN, 8) else port.credit[1] = 8 end
  for side = 1, 2 do
    local line = port.entity.get_transport_line(side)
    local count = math.min(line.get_item_count(port.item), math.floor(port.credit[1]))
    if count > 0 then
      local moved = line.remove_item{name = port.item, count = count}
      port.credit[1] = port.credit[1] - moved
      add(factory.moved, "out:" .. port.item, moved)
    end
  end
end

local function serve_chest(factory, chest)
  chest.credit = math.min(chest.credit + chest.rate * TAKEN * 60, math.max(8, 120 * chest.rate))
  local count = math.floor(chest.credit)
  if count > 0 then
    local moved = chest.entity.remove_item{name = chest.item, count = count}
    chest.credit = chest.credit - moved
    if moved > 0 then add(factory.moved, "out:" .. chest.item, moved) end
  end
end

local STARVED = {}
for _, status in pairs({"item_ingredient_shortage", "fluid_ingredient_shortage", "no_ingredients"}) do
  if defines.entity_status[status] then STARVED[defines.entity_status[status]] = true end
end

local function look_at_machines(factory)
  for _, machine in pairs(factory.machines) do
    local entity = machine.entity
    if entity.valid then
      -- A furnace has no recipe while it is empty.
      local recipe = entity.get_recipe()
      if recipe and recipe.name ~= machine.recipe then
        machine.recipe, machine.items = recipe.name, {}
        for _, product in pairs(recipe.products) do
          if product.name then
            table.insert(machine.items, product.name)
            factory.parts[product.name] = factory.parts[product.name] or {}
            for _, part in pairs(recipe.ingredients) do factory.parts[product.name][part.name] = true end
          end
        end
      end
      for _, item in pairs(machine.items or {}) do
        local looks = factory.looks[item] or {all = 0, blocked = 0, starved = 0}
        factory.looks[item] = looks
        looks.all = looks.all + 1
        if entity.status == defines.entity_status.full_output then looks.blocked = looks.blocked + 1 end
        if STARVED[entity.status] then looks.starved = looks.starved + 1 end
      end
    end
  end
end

-- Everything that machines made since the last window. While belts fill, it changes even if nothing comes out yet.
local function activity(factory)
  local total = 0
  for _, count in pairs(statistics_of(factory).input_counts) do total = total + count end
  local fresh = total - (factory.total or 0)
  factory.total = total
  return fresh
end

local function waiting_share(factory, item)
  local looks = factory.looks[item]
  return looks and looks.blocked / looks.all or 0
end

-- How much of everything was made and used since the last window.
local function count_flows(factory)
  local totals = {}
  for _, statistics in pairs({statistics_of(factory), fluid_statistics_of(factory)}) do
    for item, count in pairs(statistics.input_counts) do totals[item] = {made = count, used = statistics.output_counts[item] or 0} end
  end
  factory.flows = {}
  for item, total in pairs(totals) do
    local before = factory.totals[item] or {made = 0, used = 0}
    factory.flows[item] = {made = total.made - before.made, used = total.used - before.used}
  end
  factory.totals = totals
end

-- Whether machines wait for something that is made faster than it is used. It is then still filling the belts on its way to
-- them, and they will get it.
local function is_coming(factory, item, seen)
  seen = seen or {}
  local looks = factory.looks[item]
  if seen[item] or not looks or looks.starved / looks.all <= BLOCKED then return false end
  seen[item] = true
  for part in pairs(factory.parts[item] or {}) do
    local flow = factory.flows[part]
    if flow and flow.made > math.max(flow.used * (1 + FILLING), flow.used + 2 * (factory.batches[part] or 1)) or is_coming(factory, part, seen) then return true end
  end
  return false
end

-- Items that the factory cannot make as fast as planned, with how much it made. Machines that waited for room could have made
-- more. Without this check a factory that lives on what lay on its belts at the start would seem to work.
local function find_short(factory)
  local statistics = statistics_of(factory)
  local came, went, used, short = {}, {}, {}, {}
  for item, count in pairs(statistics.input_counts) do came[item] = count end
  for item, count in pairs(statistics.output_counts) do
    went[item] = count
    used[item] = count - (factory.went[item] or 0)
  end
  for key in pairs(case.goals) do
    local item = key:match(":(.+)")
    if came[item] then used[item] = math.max(used[item] or 0, factory.moved["out:" .. item] or 0) end
  end
  -- What comes from outside shows in what is made of it.
  for _, port in pairs(factory.ports) do if port.input then used[port.item] = nil end end
  factory.is_draining = false
  for item, count in pairs(used) do
    local planned = (case.needs[item] or 0) * WINDOW / 60
    local made = (came[item] or 0) - (factory.came[item] or 0)
    local possible = made / math.max(1 - waiting_share(factory, item), 0.01)
    -- A batch may miss the end of a measurement.
    local batch = 2 * (factory.batches[item] or 1)
    if possible < math.min(ENOUGH * planned, planned - batch) then short[item] = made end
    if made < math.min(ENOUGH * count, count - batch) then factory.is_draining = true end
  end
  factory.came, factory.went = came, went
  return short
end

-- An item stays short when all its machines do what they can, and that is not getting any better. Returns the scarcest one.
local function find_proof(factory, short, passed)
  local proof, least = nil, math.huge
  for item, made in pairs(short) do
    local before = factory.short[item]
    if before and made <= math.max(before * (1 + SETTLED), before + 2 * (factory.batches[item] or 1)) and waiting_share(factory, item) <= BLOCKED
      and (passed > PATIENCE or not is_coming(factory, item)) then
      local share = made / (case.needs[item] * WINDOW / 60)
      if share < least then proof, least = item, share end
    end
  end
  return proof
end

-- Whether the makers of a target wait for room, but it does not get to where it is needed.
local function is_stuck(factory)
  local before = factory.history[#factory.history]
  -- Laboratories use as much of every pack as they get of the scarcest one, so the makers of the others wait too.
  for _, pack in pairs(case.packs) do if waiting_share(factory, pack) <= 0.5 then return false end end
  for key, rate in pairs(case.goals) do
    local now = factory.moved[key] or 0
    if before and now < ENOUGH * rate * WINDOW / 60 - 1 and now <= math.max(before[key] * (1 + SETTLED), before[key] + 3)
      and waiting_share(factory, key:match(":(.+)")) > 0.5 then return true end
  end
  return false
end

local function is_steady(history, key)
  local latest = history[#history][key]
  for i = #history - SETTLED_WINDOWS + 1, #history - 1 do
    -- Whole items come and go at the ends of a window.
    if math.abs(history[i][key] - latest) > math.max(SETTLED * latest, 3) then return false end
  end
  return true
end

local function has_settled(factory)
  local history = factory.history
  if #history < (factory.has_trains and SETTLED_WINDOWS_WITH_TRAINS or SETTLED_WINDOWS) or next(factory.short) or factory.is_starting then return false end
  for key in pairs(case.goals) do
    if not is_steady(history, key) then return false end
    -- As long as a product has not come out, it may still be on its way.
    if history[#history][key] == 0 and not is_steady(history, "activity") then return false end
  end
  return true
end

-- Whether every product reached its plan in the last window.
local function close_window(factory, passed)
  local packs = used_packs(factory)
  for pack, count in pairs(packs) do factory.moved["used:" .. pack] = count - (factory.used[pack] or 0) end
  factory.used = packs
  local is_good = next(case.goals) ~= nil
  for key, rate in pairs(case.goals) do
    local planned = rate * WINDOW / 60
    -- A slow product comes in whole items, so one of them may miss the end of the window.
    if (factory.moved[key] or 0) < math.min(ENOUGH * planned, planned - 1) then is_good = false end
  end
  count_flows(factory)
  factory.is_starting = false
  for key, rate in pairs(case.goals) do
    if (factory.moved[key] or 0) < ENOUGH * rate * WINDOW / 60 - 1 and is_coming(factory, key:match(":(.+)")) then factory.is_starting = true end
  end
  local short = factory.is_stocked and find_short(factory) or {}
  -- The plan may ask for more of an item than is used in the end. What holds for long enough does not come from the belts.
  factory.steady = is_good and not factory.is_draining and (factory.steady or 0) + 1 or 0
  factory.works = is_good and (not factory.is_stocked or passed >= EARLIEST) and (not next(short) or factory.steady >= STEADY_WINDOWS)
  -- Regression trials must sustain throughput, not merely empty a backlog in one good window.
  factory.good_windows = factory.works and (factory.good_windows or 0) + 1 or 0
  factory.works = factory.works and factory.good_windows >= (case.requiredWindows or 1)
  factory.proof = find_proof(factory, short, passed)
  factory.is_hopeless = factory.is_stocked and not factory.works and (factory.proof ~= nil or is_stuck(factory))
  factory.short, factory.looks = short, {}
  -- What comes from the stock does not count.
  for key in pairs(case.goals) do
    local made = short[key:match(":(.+)")]
    if made then factory.moved[key] = math.min(made, factory.moved[key] or 0) end
  end
  local seen = {activity = activity(factory)}
  for key in pairs(case.goals) do seen[key] = factory.moved[key] or 0 end
  factory.history[#factory.history + 1] = seen
  local minutes = math.floor(passed / 3600 + 0.5)
  local moved = {}
  for key, count in pairs(factory.moved) do moved[key] = count / (WINDOW / 60) end
  write("window-" .. minutes .. ".json", {minutes = minutes, moved = moved, short = short, facts = factory.facts})
  factory.moved = {}
end

local function watch(factory)
  factory.is_watched = true
  -- An earlier look at a factory that got better must not be taken for the last one.
  if v2 then helpers.remove_path("factory-planner/world.json") else game.remove_path("factory-planner/world.json") end
  remote.call("factory-planner-export", "start")
end

script.on_init(function()
  local factory = build()
  if factory.problem then write("done.json", factory) else state().factory = factory; write("built.json", factory.facts) end
end)

script.on_event(defines.events.on_tick, function()
  local factory = state().factory
  if not factory then return end
  local passed = game.tick - factory.start
  local tick = game.tick
  for _, port in ipairs(factory.ports) do
    if not port.native and tick >= port.next then
      local ticks = tick - port.last
      port.last = tick
      if port.input then port.next = tick + serve_input(factory, port, ticks)
      else
        serve_output(factory, port, ticks)
        port.next = tick + BELT_REST
      end
    end
  end
  if passed % 60 == 0 then for _, chest in pairs(factory.chests) do serve_chest(factory, chest) end end
  if passed % LOOK_EVERY == 0 then look_at_machines(factory) end
  if passed == 0 or passed % WINDOW ~= 0 then return end
  close_window(factory, passed)
  -- The factory is watched while the proof is still being confirmed, so that nobody waits for the reasons.
  if factory.works or game.tick >= factory.finish or factory.is_watched and factory.is_hopeless then
    write("done.json", {works = factory.works, lacking = not factory.works and factory.proof or nil})
    state().factory = nil
  elseif game.tick == factory.finish - WINDOW or (case.requiredWindows or 1) == 1 and has_settled(factory) then
    factory.finish = game.tick + WINDOW
    watch(factory)
  elseif factory.is_stocked then watch(factory)
  else factory.is_watched = false end
end)
