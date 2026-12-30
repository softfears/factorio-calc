"""Power plants and planets: the part of the dataset that says where a factory stands and what drives it."""
from __future__ import annotations

TICKS = 60
MEGA = 1e6

# Energy travels through recipes like any other item; one unit is 1 MJ, so a rate per second reads as MW.
ENERGY_ITEMS = {
    "electricity": {"name": "Prąd", "icons": ["electric-energy-distribution-1", "small-electric-pole"]},
    "heat": {"name": "Ciepło", "icons": ["heat-pipe"]},
}

# Shape of a day: full light for half of it, linear dusk and dawn of 20 % each, 10 % of darkness.
# https://wiki.factorio.com/Power_production/Optimal_ratios
AVERAGE_DAYLIGHT = 0.7
# Part of a day's worth of peak power that has to come out of accumulators to keep the output level.
STORED_SHARE = 0.168
# Buffers of lightning attractors leak, so a normal collector keeps 30 % of a strike instead of its nominal 40 %.
# https://wiki.factorio.com/Lightning_collector
LIGHTNING_KEPT = 0.75
# Version 1.1 keeps its only planet outside of the prototypes: https://wiki.factorio.com/Time
LEGACY_NAUVIS = {"solar-power": 100, "day-night-cycle": 25000}


class PowerExtractor:
    def __init__(self, extractor, quantity, clean):
        self.x = extractor
        self.raw = extractor.raw
        self.quantity = quantity
        self.clean = clean

    # --- recipes -----------------------------------------------------------------------------------

    def recipes(self):
        x, clean = self.x, self.clean
        steam = self.raw["fluid"]["steam"]
        for name, p in sorted(self.raw["generator"].items()):
            if name not in x.item_prototypes:
                continue
            per_second = p["fluid_usage_per_tick"] * TICKS
            degrees = p["maximum_temperature"] - steam["default_temperature"]
            megajoules = per_second * degrees * self.quantity(steam["heat_capacity"]) * p.get("effectivity", 1) / MEGA
            yield self._generate(name, "GENERATING", clean(megajoules), [
                {"item": "steam", "amount": clean(per_second), "minimumTemperature": p["maximum_temperature"]}])
        panel = self.raw["solar-panel"]["solar-panel"]
        yield self._generate("solar-panel", "SOLAR", clean(self.quantity(panel["production"]) / MEGA))
        tower = self.raw["reactor"].get("heating-tower")
        if tower:
            yield x.recipe("heat:heating-tower", "HEATING", ["heating:heating-tower"], 1, [],
                           [{"item": "heat", "amount": clean(self.quantity(tower["consumption"]) / MEGA)}],
                           name=f"Ciepło ({x.item_names['heating-tower']})", main="heating-tower")
        yield from self._fusion()
        yield from self._lightning()

    def _generate(self, machine, kind, megajoules, ingredients=(), products=(), **extra):
        return self.x.recipe(
            f"generate:{machine}", kind, [f"generating:{machine}"], 1, list(ingredients),
            [{"item": "electricity", "amount": megajoules}, *products],
            name=f"Prąd ({self.x.item_names[machine]})", main=machine, **extra)

    def _fusion(self):
        clean = self.clean
        for name, p in self.raw.get("fusion-reactor", {}).items():
            per_second = p["max_fluid_usage"] * TICKS
            generator = self.raw["fusion-generator"]["fusion-generator"]
            burned = generator["max_fluid_usage"] * TICKS
            megawatts = self.quantity(generator["energy_source"]["output_flow_limit"]) / MEGA
            cell = self.x._fuel(self.x.item_prototypes["fusion-power-cell"])["energyJoules"]
            seconds = cell / (per_second / burned * megawatts * MEGA)
            yield self.x.recipe(
                "burn:fusion-power-cell", "BURNING", [f"burning:{name}"], seconds,
                [{"item": "fusion-power-cell", "amount": 1},
                 {"item": p["input_fluid_box"]["filter"], "amount": clean(per_second * seconds)}],
                [{"item": p["output_fluid_box"]["filter"], "amount": clean(per_second * seconds)}],
                name="Fusion plasma (spalanie w reaktorze)", main="fusion-power-cell")
            yield self._generate(
                "fusion-generator", "GENERATING", clean(megawatts),
                [{"item": generator["input_fluid_box"]["filter"], "amount": clean(burned)}],
                [{"item": generator["output_fluid_box"]["filter"], "amount": clean(burned)}],
                neighbourBonusFrom=name)

    def _lightning(self):
        for planet, p in sorted(self.raw.get("planet", {}).items()):
            storm = p.get("lightning_properties")
            if not storm:
                continue
            strike = self.quantity(self.raw["lightning"][storm["lightning_types"][0]]["energy"]) / MEGA
            # Storms are as strong as the night is dark.
            per_tile = storm["lightnings_per_chunk_per_tick"] * TICKS / 32 ** 2 * (1 - AVERAGE_DAYLIGHT)
            for name, attractor in sorted(self.raw["lightning-attractor"].items()):
                if name not in self.x.item_prototypes:
                    continue
                # The largest square grid in which circles of this reach leave no gap.
                tiles = 2 * (attractor["range_elongation"] + storm["search_radius"]) ** 2
                average = per_tile * tiles * strike * attractor["efficiency"] * LIGHTNING_KEPT
                yield self._generate(name, "LIGHTNING", self.clean(round(average, 2)), surfaces=[planet])

    # --- machines ----------------------------------------------------------------------------------

    def machines(self):
        idle = {"type": "NONE", "activeWatts": 0}
        for kind in ("generator", "solar-panel", "fusion-generator", "lightning-attractor"):
            for name, p in self.raw.get(kind, {}).items():
                if name in self.x.item_prototypes:
                    yield p, self.x._machine(p, "GENERATOR", 1, [f"generating:{name}"], idle, set())
        for name, p in self.raw.get("fusion-reactor", {}).items():
            energy = {"type": "ELECTRIC", "activeWatts": self.quantity(p["power_input"])}
            yield p, self.x._machine(p, "REACTOR", 1, [f"burning:{name}"], energy, set())

    def accumulator(self) -> dict:
        source = self.raw["accumulator"]["accumulator"]["energy_source"]
        return {"id": "accumulator", "capacityJoules": self.quantity(source["buffer_capacity"]),
                "maximumWatts": self.quantity(source["input_flow_limit"])}

    def items(self) -> list[dict]:
        icons = self.x.icons
        return [{"id": i, "name": d["name"], "type": "ENERGY", "group": "production",
                 "icon": next(icons[n] for n in d["icons"] if n in icons)} for i, d in ENERGY_ITEMS.items()]

    # --- planets -----------------------------------------------------------------------------------

    def planets(self, items: list[dict], recipes: list[dict], machines: list[dict], defaults: dict) -> list[dict]:
        return [self._planet(d, items, recipes, machines, defaults["recipes"]) for d in self.x.definition["planets"]]

    def _planet(self, d: dict, items, recipes, machines, defaults) -> dict:
        surface = d.get("surface", d["id"])
        properties = self._properties(surface)
        sunlight = d["solarPercent"] if "solarPercent" in d else properties["solar-power"]
        fits = lambda entry: not entry.get("surfaces") or surface in entry["surfaces"]
        working = {c for m in machines if fits(m) for c in m["categories"]}
        usable = {r["id"]: r for r in recipes if fits(r) and (r.get("machineless") or working & set(r["categories"]))}
        unknown = {k: v for k, v in d.get("recipes", {}).items()
                   if v not in usable or all(p["item"] != k for p in usable[v]["products"])}
        if unknown:
            raise ValueError(f"{d['id']}: recipes that cannot make the item there: {unknown}")

        chosen = {}
        for item in (i["id"] for i in items):
            recipe = d.get("recipes", {}).get(item) or defaults.get(item)
            if recipe and recipe not in usable:
                recipe = self.x._default_recipe(item, list(usable.values()))
            if recipe:
                chosen[item] = recipe
        local = self._local(chosen, usable, {*d.get("resources", []), *d.get("startedByHand", [])})
        # Things lying around are brought from outside, even if a farm could grow them.
        made = (local | set(d.get("worthMaking", []))) - set(d.get("resources", []))
        sources = d["powerSources"]
        for source in self.x.definition["powerSources"]:
            if source["id"] in sources and not set(source["recipes"].values()) <= usable.keys():
                raise ValueError(f"{source['id']} does not work on {d['id']}")
        planet = {
            "id": d["id"], "name": d["name"], "description": d["description"], "surface": surface,
            "icon": self.x.icons.get(d["id"]),
            "solarPercent": sunlight, "daySeconds": self.clean(properties["day-night-cycle"] / TICKS),
            "resources": d.get("resources", []),
            "recipes": {k: v for k, v in sorted(chosen.items()) if v != defaults.get(k)},
            "imports": sorted(k for k, r in chosen.items() if k not in made and usable[r]["kind"] != "RESEARCH"),
            "fuels": d.get("fuels", {}),
            "powerSources": sources,
        }
        enemies = self._enemies(surface)
        return {**planet, "enemies": enemies} if enemies else planet

    def _enemies(self, surface: str) -> str | None:
        """Whether the map generator places nests, or lands guarded by demolishers."""
        planet = self.raw.get("planet", {}).get(surface)
        if planet is None:
            return "NESTS" if self.x.legacy else None
        settings = planet["map_gen_settings"]
        if settings.get("territory_settings"):
            return "TERRITORIES"
        return "NESTS" if any(name.endswith(("enemy-base", "enemy_base")) for name in settings["autoplace_controls"]) else None

    def _properties(self, surface: str) -> dict:
        if "surface-property" not in self.raw or not self.raw["surface-property"]:
            return LEGACY_NAUVIS
        defaults = {k: v.get("default_value", 0) for k, v in self.raw["surface-property"].items()}
        place = self.raw["planet"].get(surface) or self.raw["surface"][surface]
        return {**defaults, **(place.get("surface_properties") or {})}

    @staticmethod
    def _local(chosen: dict, usable: dict, local: set) -> set:
        """Items that need nothing from other planets. What a recipe multiplies counts as at hand."""
        local = set(local)
        while True:
            added = set()
            for item, recipe in chosen.items():
                body = usable[recipe]
                made = {p["item"]: p["amount"] for p in body["products"]}
                if item not in local and all(
                        i["item"] in local or i["item"] == item and made[item] > i["amount"]
                        for i in body.get("ingredients", [])):
                    added.add(item)
            if not added:
                return local
            local |= added
