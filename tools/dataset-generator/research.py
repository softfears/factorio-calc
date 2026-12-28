"""Laboratories and the technologies they research."""
from __future__ import annotations

import re

CATEGORY = "research"
LAB_SPEED = "lab-research-speed"
# What modules can change in a laboratory. Research has no quality.
EFFECTS = ["speed", "productivity", "consumption"]


class ResearchExtractor:
    """One unit of a technology is modelled as an item that laboratories make out of science packs."""

    def __init__(self, extractor, quantity, clean, names: dict[str, str]):
        self.x = extractor
        self.raw = extractor.raw
        self.quantity = quantity
        self.clean = clean
        self.names = names
        self.packs = {i for lab in self.raw["lab"].values() for i in lab["inputs"]}
        # Technologies without a unit are researched by doing something in the game.
        self.technologies = {n: t for n, t in sorted(self.raw["technology"].items())
                             if t.get("unit") and t.get("enabled") is not False and not t.get("hidden")}

    def items(self) -> list[dict]:
        return [{"id": f"research:{n}", "name": self._name(n), "type": "RESEARCH", "group": CATEGORY, "icon": self._icon(t)}
                for n, t in self.technologies.items()]

    def recipes(self):
        for name, t in self.technologies.items():
            unit = t["unit"]
            packs = [self.x._ingredient(i if isinstance(i, list) else {"name": i["name"], "amount": i["amount"]})
                     for i in unit["ingredients"]]
            research = {"units": self._units(name, unit), "endless": t.get("max_level") == "infinite" or None,
                        "unlocks": self._unlocked_packs(name, t) or None}
            yield {"id": f"research:{name}", "name": self._name(name), "kind": "RESEARCH", "categories": [CATEGORY],
                   "seconds": self.clean(unit["time"]), "ingredients": packs,
                   "products": [{"item": f"research:{name}", "amount": 1}], "icon": self._icon(t),
                   "allowedEffects": EFFECTS, "research": {k: v for k, v in research.items() if v is not None}}

    def machines(self):
        for p in self.raw["lab"].values():
            machine = self.x._machine(p, "LABORATORY", p["researching_speed"], [CATEGORY],
                                      self.x._energy(p, p["energy_usage"]), set(EFFECTS))
            share = p.get("science_pack_drain_rate_percent", 100) / 100
            yield p, {**machine, **({"ingredientShare": share} if share != 1 else {})}

    def speed(self) -> dict:
        """Bonuses add up level by level."""
        steps = sorted((self._level(n), e["modifier"]) for n, t in self.raw["technology"].items()
                       for e in t.get("effects") or [] if e["type"] == "laboratory-speed")
        total, levels = 0, []
        for _, modifier in steps:
            total = self.clean(total + modifier)
            levels.append(total)
        return {"id": LAB_SPEED, "name": "Lab research speed", "speedByLevel": levels}

    def productivity(self) -> list[dict]:
        return [{"id": n, "name": self._name(n), "researchPerLevel": e["modifier"]}
                for n, t in sorted(self.raw["technology"].items()) for e in t.get("effects") or []
                if e["type"] == "laboratory-productivity"]

    # --- details -----------------------------------------------------------------------------------

    @staticmethod
    def _level(name: str) -> int:
        suffix = re.search(r"-(\d+)$", name)
        return int(suffix[1]) if suffix else 1

    def _units(self, name: str, unit: dict) -> int:
        """Units of the first level that the entry stands for."""
        if unit.get("count"):
            return unit["count"]
        formula = unit["count_formula"]
        if not re.fullmatch(r"[\dLl+\-*/^(). ]+", formula):
            raise ValueError(f"{name}: cannot read {formula}")
        # A number right before a bracket or the level multiplies it.
        python = re.sub(r"(?<=[\d)])\s*(?=[(L])", "*", formula.upper()).replace("^", "**")
        return round(eval(python, {"__builtins__": {}}, {"L": self._level(name)}))

    def _unlocked_packs(self, name: str, technology: dict) -> list[str]:
        """The space pack of the base game comes from a rocket, so only the technology's own name tells about it."""
        made = {p["item"] for e in technology.get("effects") or [] if e["type"] == "unlock-recipe"
                for p in map(self.x._product, self.x._results(self._body(e["recipe"])))}
        return sorted((made | {name}) & self.packs)

    def _body(self, recipe: str) -> dict:
        p = self.raw["recipe"][recipe]
        return p["normal"] if isinstance(p.get("normal"), dict) else p

    def _name(self, name: str) -> str:
        """Levels of one technology share a name, and the game shows the number after it."""
        if name in self.names:
            return self.names[name]
        base = re.sub(r"-\d+$", "", name)
        text = self.names.get(base) or base.replace("-", " ").capitalize()
        return text if base == name else f"{text} {self._level(name)}"

    def _icon(self, technology: dict):
        """The sheet has no pictures of technologies, so they show what they unlock or improve."""
        icons = self.x.icons
        for effect in technology.get("effects") or []:
            for wanted in (effect.get("recipe"), effect.get("turret_id")):
                if wanted in icons:
                    return icons[wanted]
        return icons.get("lab")
