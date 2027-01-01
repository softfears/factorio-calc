-- Test the actual generated belt and splitter geometry, with no simulation shortcuts.
local cases = helpers.json_to_table(require("cases"))
local function setup()
  local s = game.create_surface("balancers", {width=1024, height=512})
  s.request_to_generate_chunks({0,0}, 16)
  s.force_generate_chunk_requests()
  for _, e in pairs(s.find_entities()) do e.destroy() end
  local built = {}
  local offset = -400
  for _, case in ipairs(cases) do
    local tiles = {}
    local last = case.columns[#case.columns]
    for x=offset-1,offset+last+1 do
      for y= -1,case.bottom+1 do
        tiles[#tiles+1] = {name="lab-dark-1", position={x,y}}
      end
    end
    s.set_tiles(tiles,true)
    for _, entity in ipairs(case.blueprint.entities) do
      local e = s.create_entity{name=entity.name, position={entity.position.x+offset,entity.position.y},
        direction=entity.direction,type=entity.type,force=game.forces.player}
      assert(e, "could not build " .. entity.name)
      if entity.type then assert(e.belt_to_ground_type == entity.type,"wrong underground end") end
    end
    local g = {inputs={}, outputs={}, counts={}}
    for i, x in ipairs(case.columns) do
      local function lines(y)
        local e = s.find_entity("transport-belt",{x+offset+0.5,y+0.5})
        assert(e,"missing port")
        return {e.get_transport_line(1),e.get_transport_line(2)}
      end
      if bit32.band(case.inputMask,bit32.lshift(1,i-1)) ~= 0 then g.inputs[#g.inputs+1] = lines(0) end
      if bit32.band(case.outputMask,bit32.lshift(1,i-1)) ~= 0 then g.outputs[#g.outputs+1] = lines(case.bottom) end
    end
    for i=1,#g.outputs do g.counts[i]=0 end
    built[#built+1] = g
    offset = offset + last + 5
  end
  storage.balancers = {built=built,start=game.tick}
end

script.on_nth_tick(1,function()
  if not storage.balancers then setup() end
  local data = storage.balancers
  local tick = game.tick-data.start
  for _, g in ipairs(data.built) do
    for _, pair in ipairs(g.inputs) do
      for _, line in ipairs(pair) do line.insert_at_back{name="iron-plate",count=1} end
    end
    for i, pair in ipairs(g.outputs) do
      for _, line in ipairs(pair) do
        local count = line.remove_item{name="iron-plate",count=100}
        if tick>10800 then g.counts[i]=g.counts[i]+count end
      end
    end
  end
  if tick==18000 then
    local result={}
    for i,g in ipairs(data.built) do result[i]=g.counts end
    helpers.write_file("balancers.json",helpers.table_to_json{counts=result})
  end
end)
