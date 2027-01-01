local case = require("case")

-- Stands on a pole and gives all the power that the factory wants.
local power = table.deepcopy(data.raw["electric-energy-interface"]["electric-energy-interface"])
power.name = "factory-planner-trial-power"
power.collision_mask = mods["base"]:sub(1, 2) == "1." and {} or {layers = {}}
power.minable = nil
power.next_upgrade = nil
power.fast_replaceable_group = nil
power.energy_source = {type = "electric", usage_priority = "primary-output", buffer_capacity = "10TJ", output_flow_limit = "100TW"}
power.energy_production = "100TW"
power.energy_usage = "0W"
data:extend{power}

-- Use genuine game transport for unrestricted, unstacked inputs. Lua's
-- insert_at_back rounds fractional belt spacing to ticks and cannot saturate
-- an express belt. These are test-only loaders, each matching its belt speed.
if mods["base"]:sub(1, 2) ~= "1." and data.raw["loader-1x1"] and data.raw["loader-1x1"]["loader-1x1"] then
  for name, belt in pairs(data.raw["transport-belt"]) do
    local loader = table.deepcopy(data.raw["loader-1x1"]["loader-1x1"])
    loader.name = "factory-planner-trial-loader-" .. name
    loader.speed = belt.speed
    loader.minable = nil
    loader.next_upgrade = nil
    loader.fast_replaceable_group = nil
    data:extend{loader}
  end
end

-- Research without an end, which takes the packs in the time that the player planned for.
if #case.packs > 0 then
  local ingredients = {}
  for _, pack in pairs(case.packs) do ingredients[#ingredients + 1] = {pack, 1} end
  local known = data.raw["technology"]["automation"]
  data:extend{{type = "technology", name = "factory-planner-trial", icon = known.icon, icon_size = known.icon_size, icons = known.icons,
    unit = {count = 1000000000, ingredients = ingredients, time = case.cycle}}}
end
