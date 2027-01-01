-- A pure consumer, placed on the main-side pole without taking up a tile.
local load = table.deepcopy(data.raw["electric-energy-interface"]["electric-energy-interface"])
load.name = "nuclear-test-load"
load.collision_mask = {layers = {}}
load.minable = nil
load.next_upgrade = nil
load.fast_replaceable_group = nil
load.energy_source = {
  type = "electric", usage_priority = "secondary-input",
  buffer_capacity = "1GJ", input_flow_limit = "10GW", output_flow_limit = "0W"
}
load.energy_production = "0W"
load.energy_usage = "0W"
data:extend{load}
