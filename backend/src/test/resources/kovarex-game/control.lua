-- Controlled real-game regression: 40 catalysts in the first machine, 39 in the follower.
-- The first machine must draw U-238 from the seed bank. Only the follower gets direct supply.
local function fillBank(surface, origin)
  -- Rotate the four chest offsets together with the exported cell.
  for _,axis in ipairs({{1,0},{0,1},{-1,0},{0,-1}}) do
    local x,y=axis[1],axis[2]
    local bank={}
    for d=7,16,3 do
      local chest=surface.find_entity("steel-chest",{origin.x-d*x+3*y,origin.y-d*y-3*x})
      if not chest then break end
      bank[#bank+1]=chest.get_inventory(defines.inventory.chest)
    end
    if #bank==4 then
      local total=0
      for _,inv in ipairs(bank) do
        local count=#inv*prototypes.item["uranium-238"].stack_size
        assert(inv.insert{name="uranium-238",count=count}==count)
        total=total+count
      end
      return bank,total
    end
  end
  error("missing U-238 seed bank")
end
local BP = require("blueprint")
local function setup()
  -- A fresh save does not have Kovarex or fuel-cell crafting researched.
  for _, recipe in pairs(game.forces.player.recipes) do recipe.enabled = true end
  local s=game.create_surface("cascade-test",{width=512,height=512})
  s.always_day=true
  s.request_to_generate_chunks({0,0},8);s.force_generate_chunk_requests()
  for _,e in pairs(s.find_entities()) do e.destroy() end
  local tiles={}
  for x=-240,240 do for y=-240,240 do tiles[#tiles+1]={name="lab-dark-1",position={x,y}} end end
  s.set_tiles(tiles,true)
  local inv=game.create_inventory(1)
  inv[1].set_stack{name="blueprint"}
  assert(inv[1].import_stack(BP)==0,"import failed")
  local ghosts=inv[1].build_blueprint{surface=s,force=game.forces.player,position={0,0},force_build=true}
  local count=0
  for _,g in pairs(ghosts) do if g.valid and g.type=="entity-ghost" then local _,e=g.revive{raise_revive=true};if e and e.valid then count=count+1 end end end
  inv.destroy()
  assert(count == #ghosts, "not all blueprint entities were built")
  local ore,kov,assemblers={},{},{}
  for _,e in pairs(s.find_entities_filtered{name="centrifuge"}) do
    local r=e.get_recipe()
    if r and r.name=="uranium-processing" then ore[#ore+1]=e elseif r and r.name=="kovarex-enrichment-process" then kov[#kov+1]=e end
  end
  for _,e in pairs(s.find_entities_filtered{type="assembling-machine"}) do
    local r=e.get_recipe();if r and r.name=="uranium-fuel-cell" then assemblers[#assemblers+1]=e end
  end
  assert(#kov==2 and #ore==17 and #assemblers>0,"unexpected recipe counts")
  local function nearest(e)
    local d=1e9
    for _,o in pairs(ore) do d=math.min(d,math.abs(o.position.x-e.position.x)+math.abs(o.position.y-e.position.y)) end
    return d
  end
  table.sort(kov,function(a,b)return nearest(a)<nearest(b) end)
  assert(nearest(kov[1])<nearest(kov[2]),"cannot distinguish bank")
  local bank,total=fillBank(s,kov[1].position)
  for i,e in ipairs(kov) do
    local inv=e.get_inventory(defines.inventory.crafter_input)
    assert(inv.insert{name="uranium-235",count=41-i}==41-i)
    if i==2 then inv.insert{name="uranium-238",count=100} end
  end
  for _,e in pairs(assemblers) do
    local inv=e.get_inventory(defines.inventory.crafter_input)
    inv.insert{name="iron-plate",count=100};inv.insert{name="uranium-238",count=100}
  end
  local pole
  for _,e in pairs(s.find_entities_filtered{type="electric-pole"}) do
    if e.electric_network_id==kov[1].electric_network_id then pole=e;break end
  end
  assert(pole,"no pole found")
  local power
  for _,p in pairs(s.find_entities_filtered{type="electric-pole"}) do
    if p.electric_network_id==kov[1].electric_network_id then
      for _,q in pairs({{-2,0},{0,2},{0,-2},{-2,2},{-2,-2},{-3,0},{-3,3},{-3,-3},{2,0}}) do
        local pos={p.position.x+q[1],p.position.y+q[2]}
        if s.can_place_entity{name="electric-energy-interface",position=pos,force=game.forces.player} then
          power=s.create_entity{name="electric-energy-interface",position=pos,force=game.forces.player}
          if power and power.electric_network_id==kov[1].electric_network_id then break end
          if power then power.destroy();power=nil end
        end
      end
      if power then break end
    end
  end
  assert(power,"no interface")
  power.electric_buffer_size=1e9;power.power_production=1e9;power.power_usage=0;power.energy=1e9
  storage.cascade={bank=bank,total=total,kov=kov,assemblers=assemblers,power=power,surface=s}
  storage.cascade.start = game.tick
end
script.on_nth_tick(1, function()
  -- Build on the first simulated tick, not during save creation, when new
  -- electric networks may not yet be assigned.
  if not storage.cascade then setup() end
  local g = storage.cascade
  local dt = game.tick - g.start
  if dt % 60 == 0 then
    local inv = g.kov[2].get_inventory(defines.inventory.crafter_input)
    if inv.get_item_count("uranium-238") < 20 then inv.insert{name="uranium-238", count=40} end
  end
  -- The old U-238 return could jam after the seventh craft. Run for 15 minutes.
  if dt == 54000 then
    local remaining = 0
    for _, inv in ipairs(g.bank) do remaining = remaining + inv.get_item_count("uranium-238") end
    local fuel = 0
    for _, e in pairs(g.assemblers) do fuel = fuel + e.products_finished end
    helpers.write_file("kovarex.json", helpers.table_to_json{
      drawn = g.total - remaining,
      first = g.kov[1].products_finished,
      follower = g.kov[2].products_finished,
      fuel = fuel,
      firstEnergy = g.kov[1].energy,
      followerEnergy = g.kov[2].energy,
      firstStatus = g.kov[1].status,
      followerStatus = g.kov[2].status,
      firstRare = g.kov[1].get_inventory(defines.inventory.crafter_input).get_item_count("uranium-235"),
      followerRare = g.kov[2].get_inventory(defines.inventory.crafter_input).get_item_count("uranium-235")
    })
  end
end)
