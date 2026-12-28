"""Maps ``data.raw`` to the application's dataset schema (see docs/dane-gry.md)."""
from __future__ import annotations

import re

from power import ENERGY_ITEMS, PowerExtractor
from research import ResearchExtractor

ITEM_TYPES = (
    "item ammo armor capsule gun item-with-entity-data module rail-planner repair-tool "
    "space-platform-starter-pack tool mining-tool spidertron-remote"
).split()
CRAFTING_TYPES = ("assembling-machine", "furnace", "rocket-silo")
TICKS = 60
UNITS = {"": 1, "k": 1e3, "K": 1e3, "M": 1e6, "G": 1e9, "T": 1e12}
EFFECTS = ("speed", "productivity", "consumption", "quality")

# Full turn in ticks at normal quality, measured in game (https://wiki.factorio.com/Inserters).
INSERTER_CYCLE_TICKS = {
    "burner-inserter": 76, "inserter": 70, "long-handed-inserter": 48, "fast-inserter": 24,
    "filter-inserter": 24, "stack-inserter": 24, "stack-filter-inserter": 24, "bulk-inserter": 24,
}
# Launch animation of the silo in seconds (value used by FactorioLab and the community wiki).
ROCKET_LAUNCH_SECONDS = 40.6


def quantity(text) -> float:
    """'150kW' -> 150000.0 (W or J)."""
    if text is None:
        return 0.0
    number, prefix = re.fullmatch(r"([\d.]+)\s*([kKMGT]?)[WJ]", text).groups()
    return clean(float(number) * UNITS[prefix])


def clean(value: float) -> float | int:
    rounded = round(value, 10)
    return int(rounded) if rounded == int(rounded) else rounded


def title(identifier: str) -> str:
    return identifier.replace("-", " ").capitalize()


def compact(record: dict) -> dict:
    return {k: v for k, v in record.items() if v is not None and v != [] and v is not False}


class DatasetExtractor:
    def __init__(self, definition: dict, raw: dict, versions: dict, labels: dict,
                 technology_names: dict):
        self.definition = definition
        self.raw = raw
        self.versions = versions
        self.item_names = {i["id"]: i["name"] for i in labels["items"]}
        self.recipe_names = {r["id"]: r["name"] for r in labels["recipes"]}
        self.icons = {i["id"]: {"x": i["x"], "y": i["y"]} for i in labels["icons"]}
        self.legacy = int(versions["base"].split(".")[0]) < 2
        self.item_prototypes = {
            name: p for t in ITEM_TYPES for name, p in raw.get(t, {}).items()
            if name == "rocket-part"  # hidden in the game's lists, yet a real step of every launch
            or not (p.get("parameter") or p.get("hidden") or "hidden" in (p.get("flags") or []))
        }
        self.fluid_prototypes = {
            name: p for name, p in raw["fluid"].items() if not p.get("parameter") and not p.get("hidden")
        }
        self.power = PowerExtractor(self, quantity, clean)
        self.research = ResearchExtractor(self, quantity, clean, technology_names)

    def extract(self) -> dict:
        recipes = [
            *self.crafting_recipes(), *self.mining_recipes(), *self.pumping_recipes(), *self.boiler_recipes(),
            *self.reactor_recipes(), *self.launch_recipes(), *self.growing_recipes(), *self.spoiling_recipes(),
            *self.power.recipes(), *self.research.recipes(),
        ]
        machines = self.machines()
        categories = {c for m in machines for c in m["categories"]}
        recipes = [r for r in recipes if r.get("machineless") or categories & set(r["categories"])]
        items = [*self.items(recipes), *self.power.items(), *self.research.items()]
        defaults = self.defaults(items, recipes, machines)
        base = self.versions["base"]
        return {
            "id": self.definition["id"],
            "name": self.definition["name"],
            "gameVersion": self.definition["tag"],
            "variant": self.definition["variant"],
            "source": {
                "name": "Wube Software, factorio-data (prototypy Lua gry)",
                "url": f"https://github.com/wube/factorio-data/tree/{self.definition['tag']}",
                "mods": self.versions,
                "notes": f"Wartości wyliczone przez wykonanie etapu data gry w wersji {base}. "
                         "Nazwy angielskie i arkusz ikon: FactorioLab.",
            },
            "items": items,
            "recipes": recipes,
            "machines": machines,
            "modules": self.modules(),
            "beacons": self.beacons(),
            "belts": self.belts(),
            "inserters": self.inserters(),
            "inserterCapacityLevels": self.inserter_capacity_levels(),
            "maximumBeltStackSize": self.maximum_belt_stack(),
            "electricPoles": self.electric_poles(),
            "floorings": self.floorings(),
            "roboport": self.roboport(),
            "defences": self.defences(),
            "pipeline": {**self.definition["pipelineThroughput"], "undergroundDistance": self._underground_pipe_distance()},
            "qualities": self.qualities(),
            "productivityResearch": self.productivity_research(),
            "labResearch": self.research.speed(),
            "accumulator": self.power.accumulator(),
            "powerSources": self.definition["powerSources"],
            "planets": self.power.planets(items, recipes, machines, defaults),
            "defaults": defaults,
        }

    # --- items -----------------------------------------------------------------------------------

    def items(self, recipes: list[dict]) -> list[dict]:
        used = {e["item"] for r in recipes if r["kind"] != "RESEARCH" for e in (*r.get("ingredients", ()), *r["products"])}
        used |= {i["item"] for r in recipes if r["kind"] == "RESEARCH" for i in r["ingredients"]}
        used |= {n for t in (*CRAFTING_TYPES, "mining-drill", "beacon", "module", "transport-belt", "inserter")
                 for n in self.raw.get(t, {}) if n in self.item_prototypes}
        rows = []
        for item_id in used - ENERGY_ITEMS.keys():
            fluid = item_id in self.fluid_prototypes
            p = self.fluid_prototypes[item_id] if fluid else self.item_prototypes[item_id]
            group, key = self._sorting(p, fluid)
            rows.append((key, compact({
                "id": item_id,
                "name": self.item_names.get(item_id, title(item_id)),
                "type": "FLUID" if fluid else "ITEM",
                "group": group,
                "stackSize": None if fluid else p.get("stack_size"),
                "fuel": self._fuel(p),
                "spoilSeconds": clean(p["spoil_ticks"] / TICKS) if p.get("spoil_ticks") else None,
                "icon": self.icons.get(item_id),
            })))
        return [row for _, row in sorted(rows, key=lambda r: r[0])]

    def _sorting(self, prototype: dict, fluid: bool):
        subgroup = self.raw["item-subgroup"].get(prototype.get("subgroup") or ("fluid" if fluid else "other"), {})
        group = self.raw["item-group"].get(subgroup.get("group"), {})
        key = (group.get("order", "z"), subgroup.get("order", "z"), prototype.get("order") or "", prototype["name"])
        return group.get("name", "other"), key

    def _fuel(self, p: dict):
        if not p.get("fuel_value") or p.get("type") == "fluid":
            return None
        categories = p.get("fuel_categories") or [p.get("fuel_category") or "chemical"]
        return compact({"categories": categories, "energyJoules": quantity(p["fuel_value"]),
                        "burntResult": p.get("burnt_result")})

    # --- recipes ---------------------------------------------------------------------------------

    def recipe(self, recipe_id: str, kind: str, categories, seconds, ingredients, products, **extra) -> dict:
        main = extra.pop("main", None) or (recipe_id if recipe_id in self.icons else products[0]["item"])
        name = extra.pop("name", None) or self.recipe_names.get(recipe_id)
        if not name:
            name = self.item_names.get(recipe_id) or title(recipe_id.split(":")[-1])
        return compact({
            "id": recipe_id, "name": name, "kind": kind, "categories": categories, "seconds": clean(seconds),
            "ingredients": ingredients, "products": products,
            "icon": self.icons.get(recipe_id) or self.icons.get(main), **extra,
        })

    def crafting_recipes(self):
        for recipe_id, p in sorted(self.raw["recipe"].items()):
            if p.get("parameter"):
                continue
            body = p["normal"] if isinstance(p.get("normal"), dict) else p
            categories = p.get("categories") or [p.get("category") or "crafting"]
            recycling = "recycling" in categories
            if (body.get("hidden") or p.get("hidden")) and not recycling and recipe_id != "rocket-part":
                continue
            ingredients = self._merge([self._ingredient(i) for i in body.get("ingredients") or []])
            products = self._merge([self._product(r) for r in self._results(body)])
            known = self.item_prototypes.keys() | self.fluid_prototypes.keys()
            if not products or any(e["item"] not in known for e in (*ingredients, *products)):
                continue
            allowed = ["speed", "consumption"]
            if self._allows_productivity(recipe_id, p):
                allowed.append("productivity")
            if not self.legacy and p.get("allow_quality", True) and any(
                    x["item"] in self.item_prototypes for x in products):
                allowed.append("quality")
            yield self.recipe(
                recipe_id, "RECYCLING" if recycling else "CRAFTING", categories,
                body.get("energy_required") or 0.5, ingredients, products, main=p.get("main_product"),
                allowedEffects=allowed,
                maximumProductivity=p.get("maximum_productivity") or self.definition["maximumProductivity"],
                surfaces=self._surfaces(p),
            )

    def _allows_productivity(self, recipe_id: str, p: dict) -> bool:
        if self.legacy:
            return recipe_id in (self.raw["module"]["productivity-module"].get("limitation") or [])
        return bool(p.get("allow_productivity"))

    @staticmethod
    def _results(body: dict) -> list:
        if body.get("results"):
            return body["results"]
        return [{"name": body["result"], "amount": body.get("result_count") or 1}] if body.get("result") else []

    @staticmethod
    def _ingredient(entry) -> dict:
        if isinstance(entry, list):
            return {"item": entry[0], "amount": entry[1]}
        return compact({"item": entry["name"], "amount": entry["amount"], "fluidPort": entry.get("fluidbox_index")})

    @staticmethod
    def _product(entry) -> dict:
        """Expected amount per craft; `catalyst` is the part that productivity does not multiply."""
        if isinstance(entry, list):
            return {"item": entry[0], "amount": entry[1]}
        shared = entry.get("shared_probability")
        probability = entry.get("probability", entry.get("independent_probability", 1))
        if shared:
            probability *= shared["max"] - shared["min"]
        amount = entry.get("amount")
        if amount is None:
            amount = (entry["amount_min"] + entry["amount_max"]) / 2
        catalyst = entry.get("ignored_by_productivity", entry.get("ignored_by_stats", entry.get("catalyst_amount", 0)))
        return compact({
            "item": entry["name"],
            "amount": clean((amount + entry.get("extra_count_fraction", 0)) * probability),
            "probability": clean(probability) if probability != 1 else None,
            "catalyst": clean(min(catalyst, amount) * probability) or None,
            "temperature": entry.get("temperature"),
            "fluidPort": entry.get("fluidbox_index"),
        })

    @staticmethod
    def _merge(entries: list[dict]) -> list[dict]:
        merged: dict[str, dict] = {}
        for e in entries:
            if e["item"] in merged:
                merged[e["item"]]["amount"] = clean(merged[e["item"]]["amount"] + e["amount"])
            elif e["amount"] > 0:
                merged[e["item"]] = e
        return list(merged.values())

    def _surfaces(self, p: dict):
        conditions = p.get("surface_conditions")
        if not conditions:
            return None
        defaults = {k: v.get("default_value", 0) for k, v in self.raw["surface-property"].items()}
        surfaces = {**self.raw["planet"], **self.raw["surface"]}
        fits = []
        for name, surface in sorted(surfaces.items()):
            values = {**defaults, **(surface.get("surface_properties") or {})}
            if all(c.get("min", float("-inf")) <= values[c["property"]] <= c.get("max", float("inf"))
                   for c in conditions):
                fits.append(name)
        return fits

    def mining_recipes(self):
        for name, p in sorted(self.raw["resource"].items()):
            m = p["minable"]
            products = [self._product(r) for r in m.get("results") or [{"name": m["result"], "amount": m.get("count", 1)}]]
            ingredients = []
            if m.get("required_fluid"):
                # fluid_amount is the consumption for 10 mining operations.
                ingredients = [{"item": m["required_fluid"], "amount": clean(m["fluid_amount"] / 10)}]
            category = "mining:" + (p.get("category") or "basic-solid")
            product_name = self.item_names.get(products[0]["item"], title(products[0]["item"]))
            yield self.recipe(f"mine:{name}", "MINING", [category], m["mining_time"], ingredients, products,
                              name=f"{product_name} (wydobycie)", allowedEffects=self._all_effects(),
                              depletingYield=bool(p.get("infinite")), surfaces=self._found_on("resource", name))

    def _all_effects(self):
        return ["speed", "consumption", "productivity"] + ([] if self.legacy else ["quality"])

    def pumping_recipes(self):
        pump = self.raw["offshore-pump"]["offshore-pump"]
        fluids = {pump["fluid"]} if pump.get("fluid") else {
            t["fluid"] for t in self.raw["tile"].values() if t.get("fluid")}
        for fluid in sorted(fluids):
            yield self.recipe(f"pump:{fluid}", "PUMPING", ["pumping"], 1, [],
                              [{"item": fluid, "amount": clean(pump["pumping_speed"] * TICKS)}],
                              name=f"{self.item_names.get(fluid, title(fluid))} (pompa brzegowa)",
                              surfaces=self._found_on("tile", fluid))

    def _found_on(self, kind: str, name: str) -> list[str] | None:
        """Planets whose map generator places the resource, or a tile from which the fluid is pumped."""
        planets = []
        for planet, p in sorted(self.raw.get("planet", {}).items()):
            placed = p["map_gen_settings"]["autoplace_settings"]
            if kind == "resource":
                found = name in placed["entity"]["settings"]
            else:
                found = any(self.raw["tile"].get(t, {}).get("fluid") == name for t in placed["tile"]["settings"])
            if found:
                planets.append(planet)
        return planets

    def boiler_recipes(self):
        fluids = self.raw["fluid"]
        water, steam = fluids["water"], fluids["steam"]
        for name, b in sorted(self.raw["boiler"].items()):
            target = b["target_temperature"]
            joules = quantity(steam["heat_capacity"]) * (target - water["default_temperature"])
            per_second = quantity(b["energy_consumption"]) / joules
            ratio = quantity(steam["heat_capacity"]) / quantity(water["heat_capacity"])
            heated = b["energy_source"]["type"] == "heat"
            heat = [{"item": "heat", "amount": clean(quantity(b["energy_consumption"]) / 1e6)}] if heated else []
            yield self.recipe(f"boil:{name}", "BOILING", [f"boiling:{name}"], 1,
                              [{"item": "water", "amount": clean(per_second * ratio)}, *heat],
                              [{"item": "steam", "amount": clean(per_second), "temperature": target}],
                              name=f"Steam {target}°C ({self.item_names.get(name, title(name))})")

    def reactor_recipes(self):
        for name, reactor in sorted(self.raw["reactor"].items()):
            source = reactor["energy_source"]
            for item, p in sorted(self.item_prototypes.items()):
                fuel = self._fuel(p)
                if not fuel or not fuel.get("burntResult"):
                    continue
                if not set(fuel["categories"]) & set(source.get("fuel_categories") or [source.get("fuel_category", "chemical")]):
                    continue
                seconds = fuel["energyJoules"] * source.get("effectivity", 1) / quantity(reactor["consumption"])
                yield self.recipe(f"burn:{item}", "BURNING", [f"burning:{name}"], seconds, [{"item": item, "amount": 1}],
                                  [{"item": fuel["burntResult"], "amount": 1},
                                   {"item": "heat", "amount": clean(quantity(reactor["consumption"]) * seconds / 1e6)}],
                                  name=f"{self.item_names.get(fuel['burntResult'], title(fuel['burntResult']))} (spalanie w reaktorze)",
                                  neighbourBonusFrom=name if reactor.get("neighbour_bonus") else None)

    def launch_recipes(self):
        silo = self.raw["rocket-silo"]["rocket-silo"]
        parts = silo["rocket_parts_required"]
        for item, p in sorted(self.item_prototypes.items()):
            launched = p.get("rocket_launch_products") or ([p["rocket_launch_product"]] if p.get("rocket_launch_product") else [])
            if not launched or item == "space-science-pack":
                continue
            yield self.recipe(f"launch:{item}", "ROCKET_LAUNCH", ["rocket-launch"], ROCKET_LAUNCH_SECONDS,
                              [{"item": "rocket-part", "amount": parts}, {"item": item, "amount": 1}],
                              [self._product(r) for r in launched],
                              name=f"{self.item_names[item]} (start rakiety)", fixedDuration=True,
                              powerWatts=quantity(silo["energy_usage"]) + quantity(silo["active_energy_usage"]))

    def growing_recipes(self):
        for item, p in sorted(self.item_prototypes.items()):
            if not p.get("plant_result"):
                continue
            plant = self.raw["plant"][p["plant_result"]]
            products = [self._product(r) for r in plant["minable"]["results"]]
            yield self.recipe(f"grow:{plant['name']}", "GROWING", ["growing"], plant["growth_ticks"] / TICKS,
                              [{"item": item, "amount": 1}], products,
                              name=f"{self.item_names[products[0]['item']]} (uprawa)",
                              surfaces=self.definition.get("plantSurfaces", {}).get(plant["name"]) or self._surfaces(plant))

    def spoiling_recipes(self):
        for item, p in sorted(self.item_prototypes.items()):
            if p.get("spoil_ticks") and p.get("spoil_result"):
                yield self.recipe(f"spoil:{item}", "SPOILING", ["spoiling"], p["spoil_ticks"] / TICKS,
                                  [{"item": item, "amount": 1}], [{"item": p["spoil_result"], "amount": 1}],
                                  name=f"{self.item_names[item]} (psucie)", machineless=True)

    # --- machines --------------------------------------------------------------------------------

    def machines(self) -> list[dict]:
        rows = []
        for kind in CRAFTING_TYPES:
            for name, p in self.raw[kind].items():
                categories = list(p["crafting_categories"])
                if kind == "rocket-silo":
                    categories.append("rocket-launch")
                rows.append((p, self._machine(p, "CRAFTING", p["crafting_speed"], categories,
                                              self._energy(p, p["energy_usage"], default_drain=True),
                                              set(p.get("allowed_effects") or []))))
        for name, p in self.raw["mining-drill"].items():
            effects = p.get("allowed_effects")
            rows.append((p, self._machine(
                p, "MINING", p["mining_speed"], ["mining:" + c for c in p["resource_categories"]],
                self._energy(p, p["energy_usage"]), set(EFFECTS) if effects is None else set(effects))))
        pump = self.raw["offshore-pump"]["offshore-pump"]
        rows.append((pump, self._machine(pump, "PUMPING", 1, ["pumping"], {"type": "NONE", "activeWatts": 0}, set())))
        for name, p in self.raw["boiler"].items():
            rows.append((p, self._machine(p, "BOILING", 1, [f"boiling:{name}"],
                                          self._energy(p, p["energy_consumption"]), set())))
        for name, p in self.raw["reactor"].items():
            if name == "heating-tower":
                energy, category = self._energy(p, p["consumption"]), f"heating:{name}"
            else:
                # The fuel cell is the recipe's ingredient, so the reactor itself draws nothing.
                energy, category = {"type": "NONE", "activeWatts": 0}, f"burning:{name}"
            rows.append((p, self._machine(p, "REACTOR", 1, [category], energy, set())))
        rows.extend(self.power.machines())
        rows.extend(self.research.machines())
        for name, p in self.raw.get("agricultural-tower", {}).items():
            plots = (2 * p["radius"] + 1) ** 2 - 1
            rows.append((p, self._machine(p, "GROWING", plots, ["growing"], self._energy(p, p["energy_usage"]), set())))
        rows = [r for r in rows if r[0]["name"] in self.item_prototypes]
        return [m for _, m in sorted(rows, key=lambda r: self._sorting(self.item_prototypes[r[0]["name"]], False)[1])]

    def _machine(self, p, kind, speed, categories, energy, effects) -> dict:
        receiver = p.get("effect_receiver") or {}
        slots = p.get("module_slots") or (p.get("module_specification") or {}).get("module_slots") or 0
        base = (receiver.get("base_effect") or {}).get("productivity", 0)
        return compact({
            "id": p["name"], "name": self.item_names.get(p["name"], title(p["name"])), "kind": kind,
            "speed": clean(speed), "categories": sorted(categories), "energy": energy,
            "moduleSlots": slots or None,
            "allowedEffects": [e for e in EFFECTS if e in effects and not (self.legacy and e == "quality")],
            "acceptsBeacons": receiver.get("uses_beacon_effects", True) and "speed" in effects,
            "baseProductivity": base or None,
            "maximumIngredients": p.get("ingredient_count"),
            "size": self._size(p),
            "fluidInputs": self._fluid_ports(p, "input") if kind == "CRAFTING" else None,
            "fluidOutputs": self._fluid_ports(p, "output") if kind == "CRAFTING" else None,
            "surfaces": self._surfaces(p),
            "qualityAffectsSpeed": kind in ("CRAFTING", "PUMPING", "GENERATOR", "LABORATORY") and not self.legacy,
            "icon": self.icons.get(p["name"]),
        })

    @staticmethod
    def _size(p: dict) -> list[int]:
        (x1, y1), (x2, y2) = p.get("collision_box") or [[-1, -1], [1, 1]]
        return [round(x2 - x1 + 0.4), round(y2 - y1 + 0.4)]

    def _fluid_ports(self, p: dict, production_type: str) -> list[dict]:
        """Pipe connections of a machine facing north: the side and the tile along it, from the left or from the top."""
        boxes = p.get("fluid_boxes") or []
        boxes = boxes if isinstance(boxes, list) else [b for b in boxes.values() if isinstance(b, dict)]
        width, height = self._size(p)
        ports = []
        for box in boxes:
            if box["production_type"] != production_type:
                continue
            x, y = box["pipe_connections"][0]["position"]
            # Before 2.0 the position was the tile outside the machine, since then it is the tile inside.
            column, row = round(x + (width - 1) / 2), round(y + (height - 1) / 2)
            if not self.legacy:
                side = ("NORTH", "EAST", "SOUTH", "WEST")[box["pipe_connections"][0]["direction"] // 4]
            else:
                side = ("NORTH" if row < 0 else "SOUTH" if row >= height
                        else "WEST" if column < 0 else "EAST")
            ports.append({"side": side, "offset": column if side in ("NORTH", "SOUTH") else row})
        return ports

    def _energy(self, p: dict, usage: str, default_drain: bool = False) -> dict:
        source = p["energy_source"]
        watts = quantity(usage)
        kind = {"electric": "ELECTRIC", "burner": "BURNER", "heat": "HEAT", "void": "NONE", "fluid": "BURNER"}[source["type"]]
        drain = None
        if kind == "ELECTRIC":
            drain = quantity(source["drain"]) if source.get("drain") else (watts / 30 if default_drain else 0)
        return compact({
            "type": kind, "activeWatts": watts, "drainWatts": clean(drain) if drain else None,
            "fuelCategories": (source.get("fuel_categories") or [source.get("fuel_category") or "chemical"]) if kind == "BURNER" else None,
            "effectivity": source.get("effectivity") if source.get("effectivity") not in (None, 1) else None,
        })

    # --- modules, beacons, logistics, quality ------------------------------------------------------

    def modules(self) -> list[dict]:
        rows = []
        for name, p in self.raw["module"].items():
            if name not in self.item_prototypes:
                continue
            bonuses = {k: (v["bonus"] if isinstance(v, dict) else v) for k, v in p["effect"].items()}
            effect = {k: bonuses[k] for k in EFFECTS if k in bonuses}
            category = "efficiency" if p["category"] == "effectivity" else p["category"]
            rows.append({"id": name, "name": self.item_names[name], "category": category, "tier": p["tier"],
                         "effects": effect, "icon": self.icons.get(name)})
        order = ["speed", "productivity", "efficiency", "quality"]
        return sorted(rows, key=lambda m: (order.index(m["category"]), m["tier"]))

    def beacons(self) -> list[dict]:
        return [compact({
            "id": name, "name": self.item_names[name],
            "moduleSlots": p.get("module_slots") or p["module_specification"]["module_slots"],
            "size": self._size(p), "supplyDistance": p["supply_area_distance"],
            "effectivity": p["distribution_effectivity"],
            "effectivityPerQualityLevel": p.get("distribution_effectivity_bonus_per_quality_level"),
            "powerWatts": quantity(p["energy_usage"]),
            "allowedEffects": [e for e in EFFECTS if e in p["allowed_effects"]],
            "profile": p.get("profile"), "icon": self.icons.get(name),
        }) for name, p in self.raw["beacon"].items()]

    def belts(self) -> list[dict]:
        rows = []
        for name, p in self.raw["transport-belt"].items():
            underground = p.get("related_underground_belt") or name.replace("transport-belt", "underground-belt")
            rows.append({"id": name, "name": self.item_names[name], "itemsPerSecond": clean(p["speed"] * 480),
                         "undergroundId": underground,
                         "undergroundDistance": self.raw["underground-belt"][underground]["max_distance"],
                         "splitterId": next(n for n, s in self.raw["splitter"].items()
                                            if s["speed"] == p["speed"] and n in self.item_prototypes),
                         "icon": self.icons.get(name)})
        return sorted(rows, key=lambda b: b["itemsPerSecond"])

    def inserters(self) -> list[dict]:
        rows = []
        for name, p in self.raw["inserter"].items():
            if name not in self.item_prototypes:
                continue
            bulk = bool(p.get("bulk") or (p.get("stack") and self.legacy))
            electric = p["energy_source"]["type"] == "electric"
            # The arm turns and stretches at the same time, each tick at the full speed of both.
            tick = (p["extension_speed"] * quantity(p["energy_per_movement"])
                    + p["rotation_speed"] * quantity(p["energy_per_rotation"]))
            rows.append(compact({
                "id": name, "name": self.item_names[name], "cycleTicks": INSERTER_CYCLE_TICKS[name], "bulk": bulk,
                "reach": abs(round(p["pickup_position"][1])), "stackSizeBonus": p.get("stack_size_bonus"), "beltStacking": (p.get("max_belt_stack_size") or 1) > 1,
                "activeWatts": clean(tick * 60) if electric else None,
                "drainWatts": clean(quantity(p["energy_source"].get("drain", "0W"))) if electric else None,
                "icon": self.icons.get(name),
            }))
        return sorted(rows, key=lambda i: (-i["cycleTicks"], i.get("bulk", False), i.get("stackSizeBonus", 0), i["id"]))

    def electric_poles(self) -> list[dict]:
        rows = [{"id": n, "name": self.item_names[n], "size": self._size(p)[0],
                 "wireReach": clean(p["maximum_wire_distance"]), "supplyDistance": clean(p["supply_area_distance"]),
                 "icon": self.icons.get(n)}
                for n, p in self.raw["electric-pole"].items() if n in self.item_prototypes]
        return sorted(rows, key=lambda p: (p["size"], p["wireReach"]))

    def floorings(self) -> list[dict]:
        """Items laid on the ground on which the player walks faster than on plain ground."""
        rows = []
        for name, item in self.item_prototypes.items():
            tile = (item.get("place_as_tile") or {}).get("result")
            speed = self.raw["tile"][tile].get("walking_speed_modifier", 1) if tile else 1
            if speed > 1:
                rows.append({"id": name, "name": self.item_names[name], "tile": tile, "walkingSpeed": clean(speed),
                             "icon": self.icons.get(name)})
        return sorted(rows, key=lambda f: (f["walkingSpeed"], f["id"]))

    def roboport(self) -> dict:
        p = self.raw["roboport"]["roboport"]
        store = next(n for n, c in self.raw["logistic-container"].items() if c["logistic_mode"] == "storage")
        return {"id": p["name"], "size": self._size(p)[0], "logisticDistance": clean(p["logistics_radius"]),
                "constructionDistance": clean(p["construction_radius"]), "idleWatts": clean(quantity(p["energy_usage"])),
                "maximumWatts": clean(quantity(p["energy_source"]["input_flow_limit"])),
                "robotCapacity": p["robot_slots_count"] * self.item_prototypes["construction-robot"]["stack_size"],
                "storeId": store}
    def defences(self) -> list[dict]:
        """Turrets, mines and walls that the player can build, in the order of the game's lists."""
        rows = []
        for kind in ("ammo-turret", "electric-turret", "fluid-turret", "artillery-turret", "land-mine", "wall"):
            for name, p in self.raw.get(kind, {}).items():
                if name not in self.item_prototypes:
                    continue
                attack = p.get("attack_parameters") or {}
                if kind == "artillery-turret":
                    attack = self.raw["gun"][p["gun"]]["attack_parameters"]
                source = p.get("energy_source") or {}
                fluid = (attack.get("fluids") or [{}])[0].get("type")
                ammo = self._first_ammo(attack) if kind in ("ammo-turret", "artillery-turret") else None
                rows.append((self._sorting(self.item_prototypes[name], False)[1], compact({
                    "id": name, "name": self.item_names[name],
                    "kind": {"land-mine": "MINE", "wall": "WALL"}.get(kind, "TURRET"),
                    "size": self._selected_size(p),
                    "range": clean(attack.get("range") or p.get("trigger_radius") or 0) or None,
                    "minimumRange": attack.get("min_range"),
                    "ammoId": ammo,
                    "friendlyFire": self._pierces(ammo),
                    "fluidId": fluid,
                    # Consumption is given per shot.
                    "fluidPerSecond": clean(attack["fluid_consumption"] * TICKS / attack["cooldown"]) if fluid else None,
                    "electric": source.get("type") == "electric",
                    "drainWatts": quantity(source.get("drain")) or None,
                    "icon": self.icons.get(name),
                })))
        return [row for _, row in sorted(rows, key=lambda r: r[0])]

    @staticmethod
    def _selected_size(p: dict) -> list[int]:
        """Tiles that the building takes; collision boxes of turrets leave gaps of different widths."""
        (x1, y1), (x2, y2) = p["selection_box"]
        return [round(x2 - x1), round(y2 - y1)]

    def _pierces(self, ammo: str | None) -> bool:
        """Whether the shot hits everything in a line, the player's own buildings too."""
        effect = self.raw["ammo"][ammo]["ammo_type"] if ammo else None
        action = effect.get("action") if isinstance(effect, dict) else None
        return isinstance(action, dict) and action.get("type") == "line" and "force" not in action

    def _first_ammo(self, attack: dict) -> str:
        """The simplest ammunition that fits the weapon."""
        categories = attack.get("ammo_categories") or [attack["ammo_category"]]
        fitting = [n for n, p in self.raw["ammo"].items() if n in self.item_prototypes and self._ammo_category(p) in categories]
        return min(fitting, key=lambda n: self._sorting(self.item_prototypes[n], False)[1])

    @staticmethod
    def _ammo_category(p: dict) -> str:
        if p.get("ammo_category"):
            return p["ammo_category"]
        # Before 2.0 it is part of the effect, of which there are several when weapons use the ammunition differently.
        effects = p["ammo_type"]
        return (effects[0] if isinstance(effects, list) else effects)["category"]

    def inserter_capacity_levels(self) -> list[dict]:
        """Hand size after each 'inserter capacity bonus' technology."""
        hand, bulk = 1, 1
        technology = self.raw["technology"]
        opening = "stack-inserter" if self.legacy else "bulk-inserter"
        levels = []
        for level, name in enumerate([opening, *(f"inserter-capacity-bonus-{i}" for i in range(1, 8))]):
            for effect in technology[name]["effects"]:
                if effect["type"] == "inserter-stack-size-bonus":
                    hand += effect["modifier"]
                elif effect["type"] in ("bulk-inserter-capacity-bonus", "stack-inserter-capacity-bonus"):
                    bulk += effect["modifier"]
            levels.append({"level": level, "hand": hand, "bulkHand": bulk})
        return levels

    def maximum_belt_stack(self) -> int:
        return 1 + sum(e["modifier"] for t in self.raw["technology"].values() for e in t.get("effects") or []
                       if e["type"] == "belt-stack-size-bonus")

    def _underground_pipe_distance(self) -> int:
        connections = self.raw["pipe-to-ground"]["pipe-to-ground"]["fluid_box"]["pipe_connections"]
        return next(c["max_underground_distance"] for c in connections if c.get("max_underground_distance"))

    def qualities(self) -> list[dict]:
        rows = []
        for name, p in self.raw.get("quality", {}).items():
            if p.get("hidden") or name == "quality-unknown":
                continue
            rows.append({"id": name, "name": self.item_names.get(name, title(name)), "level": p["level"],
                         "multiplier": clean(1 + 0.3 * p["level"]),
                         "beaconPowerMultiplier": clean(p.get("beacon_power_usage_multiplier", 1)),
                         "color": self._color(p.get("color"))})
        rows = rows or [{"id": "normal", "name": "Normal", "level": 0, "multiplier": 1, "beaconPowerMultiplier": 1,
                         "color": "#ffffff"}]
        return sorted(rows, key=lambda q: q["level"])

    @staticmethod
    def _color(color) -> str:
        if not color:
            return "#ffffff"
        channels = list(color.values()) if isinstance(color, dict) else color
        scale = 1 if max(channels[:3]) > 1 else 255
        return "#" + "".join(f"{round(c * scale):02x}" for c in channels[:3])

    def productivity_research(self) -> list[dict]:
        rows = []
        for name, t in sorted(self.raw["technology"].items()):
            effects = [e for e in t.get("effects") or [] if e["type"] == "change-recipe-productivity"]
            if effects:
                rows.append({"id": name, "name": self.recipe_names.get(name, title(name)),
                             "recipes": {e["recipe"]: e["change"] for e in effects}})
        modifiers = [e["modifier"] for t in self.raw["technology"].values() for e in t.get("effects") or []
                     if e["type"] == "mining-drill-productivity-bonus"]
        rows.append({"id": "mining-productivity", "name": "Mining productivity", "miningPerLevel": max(modifiers)})
        return [*rows, *self.research.productivity()]

    # --- defaults --------------------------------------------------------------------------------

    def defaults(self, items: list[dict], recipes: list[dict], machines: list[dict]) -> dict:
        by_id = {r["id"]: r for r in recipes}
        curated = self.definition["crossRecipeDefaults"]
        missing = {k: v for k, v in curated.items()
                   if v and (v not in by_id or all(p["item"] != k for p in by_id[v]["products"]))}
        if missing:
            raise ValueError(f"defaults name recipes that do not make the item: {missing}")
        # A curated null means "treat as a raw resource", e.g. asteroid chunks caught by a platform.
        chosen = {i["id"]: curated[i["id"]] if i["id"] in curated else self._default_recipe(i["id"], recipes)
                  for i in items}
        preferred = self.definition["defaultMachines"]
        by_category = {}
        for category in sorted({c for r in recipes for c in r["categories"]}):
            fitting = [m["id"] for m in machines if category in m["categories"]]
            if fitting:
                by_category[category] = next((m for m in fitting if m in preferred), fitting[0])
        return {
            "recipes": {k: v for k, v in chosen.items() if v},
            "conversionRecipes": self.definition["conversionRecipes"],
            "machines": by_category,
            "fuels": self.definition["defaultFuels"],
        }

    @staticmethod
    def _default_recipe(item_id: str, recipes: list[dict]):
        """The recipe a player would use first; recycling, unbarrelling and spoiling are never a default."""
        makers = [r for r in recipes if any(p["item"] == item_id for p in r["products"])
                  and r["kind"] not in ("RECYCLING", "SPOILING")
                  and (r["id"] == item_id or not re.fullmatch(r"empty-.+-barrel", r["id"]))]
        rank = {"MINING": 0, "PUMPING": 0, "CRAFTING": 2, "GROWING": 2, "BOILING": 3, "ROCKET_LAUNCH": 3, "BURNING": 3,
                "GENERATING": 3, "SOLAR": 3, "LIGHTNING": 3, "HEATING": 4,
                "RESEARCH": 2}
        makers.sort(key=lambda r: (0 if r["id"] == item_id else 1, rank[r["kind"]], len(r["products"]), r["id"]))
        return makers[0]["id"] if makers else None
