"""Runs Factorio's own data stage (settings-free) and returns ``data.raw``.

The prototypes come from https://github.com/wube/factorio-data, the repository in which
Wube publishes the Lua definitions of every release. Executing them, instead of parsing
them, means that values computed by the game's Lua code (recycling recipes, generated
barrels, changes that Space Age makes to base recipes) are exactly the game's values.

The Lua runtime has no ``io``, ``os`` or Python access; files are read by this module only,
and only from the factorio-data checkout.
"""
from __future__ import annotations

import json
from pathlib import Path

from lupa import lua52

BOOTSTRAP = r"""
local host_read, direction_count = ...
io, os, python, dofile, loadfile = nil, nil, nil, nil, nil

-- `defines` holds engine enums. Only directions take part in arithmetic during the data stage.
function make_defines()
  local function auto(name)
    return setmetatable({}, {__index = function(t, k) local v = auto(name .. "." .. tostring(k)); rawset(t, k, v); return v end})
  end
  local d = auto("defines")
  local step = direction_count / 8
  local names = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"}
  local dir = {}
  for i, n in ipairs(names) do dir[n] = (i - 1) * step end
  if step == 2 then
    local half = {"northnortheast", "eastnortheast", "eastsoutheast", "southsoutheast",
                  "southsouthwest", "westsouthwest", "westnorthwest", "northnorthwest"}
    for i, n in ipairs(half) do dir[n] = (i - 1) * 2 + 1 end
  end
  rawset(d, "direction", dir)
  local function set(list) local r = {}; for _, n in ipairs(list) do r[n] = 0 end; return r end
  rawset(d, "constant", {default_icon_size = 64})
  rawset(d, "prototypes", {
    item = set{"item", "ammo", "armor", "blueprint", "blueprint-book", "capsule", "copy-paste-tool",
      "deconstruction-item", "gun", "item-with-entity-data", "module", "rail-planner", "repair-tool",
      "selection-tool", "space-platform-starter-pack", "spidertron-remote", "tool", "upgrade-item"},
    fluid = set{"fluid"},
    entity = {},
    equipment = {}
  })
  return d
end
defines = make_defines()

-- The game's `pairs` tolerates insertion while iterating and is deterministic; plain Lua is neither.
function pairs(t)
  local keys, i = {}, 0
  for k in next, t do keys[#keys + 1] = k end
  table.sort(keys, function(a, b)
    local x, y = type(a), type(b)
    if x ~= y then return x < y end
    if x == "number" or x == "string" then return a < b end
    return tostring(a) < tostring(b)
  end)
  return function()
    repeat i = i + 1 until keys[i] == nil or rawget(t, keys[i]) ~= nil
    if keys[i] ~= nil then return keys[i], t[keys[i]] end
  end
end

table_size = function(t) local n = 0; for _ in pairs(t) do n = n + 1 end; return n end
log = function() end
localised_print = function() end
serpent = {block = function() return "" end, line = function() return "" end, dump = function() return "" end}
settings = {startup = {}, global = {}, player = {}}
helpers = {
  compare_versions = function(a, b)
    local function parts(v) local r = {}; for n in v:gmatch("%d+") do r[#r + 1] = tonumber(n) end; return r end
    local x, y = parts(a), parts(b)
    for i = 1, 3 do
      if (x[i] or 0) < (y[i] or 0) then return -1 elseif (x[i] or 0) > (y[i] or 0) then return 1 end
    end
    return 0
  end
}

local loaded, stack = {}, {}

-- Graphics and sound metadata are not part of factorio-data. They never influence gameplay values.
local function media_stub(name)
  local stub = {type = "ambient-sound", name = name, width = 1, height = 1, line_length = 1, shift = {0, 0}, sprite_count = 1, frame_count = 1, scale = 1}
  return stub
end

function require(name)
  local mod, path = name:match("^__([^/]+)__[/.](.+)$")
  if not mod then mod, path = stack[#stack].mod, name end
  path = path:gsub("%.lua$", ""):gsub("%.", "/")
  local source, chunk, owner = host_read(mod, path, stack[#stack].dir)
  if not source then
    if name:find("graphics") or name:find("sound") or name:find("menu%-simulations") then
      return media_stub(name)
    end
    error("module not found: " .. name .. " (from " .. stack[#stack].mod .. ")")
  end
  if loaded[chunk] ~= nil then return loaded[chunk] end
  local fn, err = load(source, "@" .. chunk, "t")
  if not fn then error(err) end
  stack[#stack + 1] = {mod = owner, dir = chunk:match("^[^/]+/(.*)/[^/]*$") or ""}
  loaded[chunk] = true
  local result = fn(name)
  stack[#stack] = nil
  if result ~= nil then loaded[chunk] = result end
  return loaded[chunk]
end

function run_stage(mod, file)
  -- Every mod has its own module cache in the game; `data` is what they share.
  loaded = {}
  stack = {{mod = mod, dir = ""}}
  if host_read(mod, file, "") then require("__" .. mod .. "__/" .. file) end
end
"""


class DataStage:
    """One execution of the data stage for an ordered list of mods."""

    STAGES = ("data", "data-updates", "data-final-fixes")

    def __init__(self, checkout: Path, mods: list[str], feature_flags: list[str]):
        self._root = checkout.resolve()
        self._mods = mods
        self._versions = {m: self._info(m)["version"] for m in mods}
        self._lua = lua52.LuaRuntime(
            unpack_returned_tuples=True, register_eval=False, register_builtins=False, encoding="utf-8"
        )
        major = int(self._versions["base"].split(".")[0])
        self._lua.execute(BOOTSTRAP, self._read, 8 if major < 2 else 16)
        g = self._lua.globals()
        g.mods = self._lua.table_from(self._versions)
        g.feature_flags = self._lua.table_from({f: True for f in feature_flags})

    @property
    def versions(self) -> dict[str, str]:
        return dict(self._versions)

    def _info(self, mod: str) -> dict:
        return json.loads((self._root / mod / "info.json").read_text("utf-8"))

    def names(self, section: str) -> dict[str, str]:
        """English texts of one section of the game's locale files."""
        names = {}
        for mod in ["core", *self._mods]:
            for file in sorted((self._root / mod / "locale" / "en").glob("*.cfg")):
                current = None
                for line in file.read_text("utf-8-sig").splitlines():
                    if line.startswith("["):
                        current = line.strip("[] ")
                    elif current == section and "=" in line:
                        key, text = line.split("=", 1)
                        names[key] = text
        return names

    def _read(self, mod, path, directory):
        candidates = [(mod, path), (mod, f"{directory}/{path}" if directory else path), ("core", f"lualib/{path}")]
        for owner, relative in candidates:
            file = (self._root / owner / f"{relative}.lua").resolve()
            if self._root in file.parents and file.is_file():
                return file.read_text("utf-8"), f"{owner}/{relative}", owner
        return None, None, None

    def run(self) -> dict:
        g = self._lua.globals()
        g.run_stage("core", "lualib/dataloader")
        g.run_stage("core", "data")
        for stage in self.STAGES:
            for mod in self._mods:
                g.run_stage(mod, stage)
        return to_python(g.data.raw)


def to_python(value, depth: int = 0):
    """Converts Lua tables to dicts, and to lists where the keys are 1..n."""
    if lua52.lua_type(value) != "table":
        return value if isinstance(value, (str, int, float, bool)) or value is None else None
    if depth > 14:
        return None
    items = list(value.items())
    if items and all(isinstance(k, int) for k, _ in items) and {k for k, _ in items} == set(range(1, len(items) + 1)):
        return [to_python(v, depth + 1) for _, v in sorted(items)]
    return {k: to_python(v, depth + 1) for k, v in items if isinstance(k, (str, int))}
