package com.factorioplanner.production;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.common.Violation;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.gamedata.ProductivityResearch;
import com.factorioplanner.machine.Beacon;
import com.factorioplanner.machine.Machine;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.power.PowerSource;
import com.factorioplanner.recipe.Recipe;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Checks a plan against the game's data and reports every problem at once. */
public final class PlanValidator {

    private final GameDataset dataset;
    private final ModuleRules rules;

    public PlanValidator(GameDataset dataset) {
        this.dataset = dataset;
        this.rules = new ModuleRules(dataset);
    }

    public void validate(ProductionPlan plan) {
        List<Violation> violations = new ArrayList<>();
        checkTargets(plan, violations);
        checkRecipes(plan, violations);
        checkPlace(plan, violations);
        checkMachines(plan, violations);
        checkFuels(plan, violations);
        checkResearch(plan, violations);
        checkLogistics(plan, violations);
        if (!violations.isEmpty()) {
            throw new InvalidRequestException("Plan produkcji zawiera błędy.", violations);
        }
    }

    private void checkTargets(ProductionPlan plan, List<Violation> violations) {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < plan.targets().size(); i++) {
            String item = plan.targets().get(i).itemId();
            String path = "targets[" + i + "].itemId";
            if (dataset.findItem(item).isEmpty()) {
                violations.add(new Violation(path, "Nieznany przedmiot: " + item));
            } else if (!seen.add(item)) {
                violations.add(new Violation(path, "Przedmiot występuje na liście celów więcej niż raz: " + item));
            }
        }
        plan.importedItems().stream().filter(id -> dataset.findItem(id).isEmpty())
                .forEach(id -> violations.add(new Violation("importedItems", "Nieznany przedmiot: " + id)));
    }

    private void checkRecipes(ProductionPlan plan, List<Violation> violations) {
        plan.recipeChoices().forEach((item, recipeId) -> {
            Optional<Recipe> recipe = dataset.findRecipe(recipeId);
            if (recipe.isEmpty()) {
                violations.add(new Violation("recipeChoices[" + item + "]", "Nieznana receptura: " + recipeId));
            } else if (!recipe.get().produces(item)) {
                violations.add(new Violation("recipeChoices[" + item + "]",
                        "Receptura " + recipeId + " nie wytwarza przedmiotu " + item));
            }
        });
        if (plan.conversionRecipes() != null) {
            plan.conversionRecipes().stream().filter(id -> dataset.findRecipe(id).isEmpty())
                    .forEach(id -> violations.add(new Violation("conversionRecipes", "Nieznana receptura: " + id)));
        }
    }

    private void checkPlace(ProductionPlan plan, List<Violation> violations) {
        Optional<Planet> planet = dataset.findPlanet(plan.planetId());
        if (plan.planetId() != null && planet.isEmpty()) {
            violations.add(new Violation("planetId", "Nieznana planeta: " + plan.planetId()));
        }
        if (plan.flooringId() != null && dataset.findFlooring(plan.flooringId()).isEmpty()) {
            violations.add(new Violation("flooringId", "Nieznane podłoże: " + plan.flooringId()));
        }
        if (plan.defence() != null) {
            plan.defence().buildingIds().stream().filter(id -> dataset.findDefence(id).isEmpty())
                    .forEach(id -> violations.add(new Violation("defence.buildingIds", "Nieznany rodzaj obrony: " + id)));
        }
        if (plan.robots() != RobotNetwork.NONE && dataset.content().roboport() == null) {
            violations.add(new Violation("robots", "Ten zestaw danych nie opisuje roboportów."));
        }
        PowerSettings power = plan.power();
        if (power == null) {
            return;
        }
        Optional<PowerSource> source = dataset.findPowerSource(power.sourceId());
        if (source.isEmpty()) {
            violations.add(new Violation("power.sourceId", "Nieznane źródło energii: " + power.sourceId()));
            return;
        }
        if (planet.isPresent() && !planet.get().powerSources().contains(power.sourceId())) {
            violations.add(new Violation("power.sourceId", source.get().name() + ": tego źródła nie da się użyć tutaj ("
                    + planet.get().name() + ")"));
        }
        if (Boolean.TRUE.equals(power.kovarexEnrichment())) {
            if (!power.sourceId().equals("nuclear") || dataset.content().gameVersion().startsWith("1.")
                    || dataset.findRecipe("kovarex-enrichment-process").filter(new RecipeSelector(dataset, plan)::worksHere).isEmpty()) {
                violations.add(new Violation("power.kovarexEnrichment", "Automatyczny Kovarex wymaga elektrowni atomowej oraz tej receptury w Factorio 2.x."));
            }
            if (plan.importedItems().contains("uranium-235") || plan.importedItems().contains("uranium-238")
                    || plan.importedItems().contains("uranium-fuel-cell")) {
                violations.add(new Violation("power.kovarexEnrichment", "Kovarex wymaga lokalnej produkcji izotopów uranu i ogniw paliwowych."));
            }
        }
        boolean burns = power.fuelItemId() == null || dataset.findItem(power.fuelItemId())
                .filter(i -> i.fuel() != null && i.fuel().categories().contains(source.get().fuelCategory())).isPresent();
        if (!burns) {
            violations.add(new Violation("power.fuelItemId",
                    "Przedmiot " + power.fuelItemId() + " nie jest paliwem dla: " + source.get().name()));
        }
    }

    private void checkMachines(ProductionPlan plan, List<Violation> violations) {
        plan.machineChoices().forEach((category, machineId) -> {
            Optional<Machine> machine = dataset.findMachine(machineId);
            if (machine.isEmpty() || !machine.get().categories().contains(category)) {
                violations.add(new Violation("machineChoices[" + category + "]",
                        "Maszyna " + machineId + " nie obsługuje kategorii " + category));
            }
        });
        plan.machineSetups().forEach((machineId, setup) -> {
            String path = "machineSetups[" + machineId + "]";
            dataset.findMachine(machineId).ifPresentOrElse(
                    machine -> checkSetup(path, setup, machine, null, violations),
                    () -> violations.add(new Violation(path, "Nieznana maszyna: " + machineId)));
        });
        plan.recipeSetups().forEach((recipeId, setup) -> {
            String path = "recipeSetups[" + recipeId + "]";
            Optional<Recipe> recipe = dataset.findRecipe(recipeId);
            if (recipe.isEmpty()) {
                violations.add(new Violation(path, "Nieznana receptura: " + recipeId));
                return;
            }
            validateSetup(path, recipe.get(), setup, plan, violations);
        });
    }

    /** Also used for the nodes of a factory layout. */
    public void validateSetup(
            String path, Recipe recipe, MachineSetup setup, ProductionPlan plan, List<Violation> violations) {
        if (recipe.machineless()) {
            return;
        }
        if (setup.machineId() != null && dataset.findMachine(setup.machineId()).filter(m -> m.canRun(recipe)).isEmpty()) {
            violations.add(new Violation(path + ".machineId",
                    "Maszyna " + setup.machineId() + " nie wykona receptury " + recipe.id()));
            return;
        }
        boolean broken = plan.machineChoices().values().stream().anyMatch(id -> dataset.findMachine(id).isEmpty());
        if (!broken) {
            Machine machine = dataset.machine(new SetupResolver(dataset, plan).resolve(recipe, setup).machineId());
            checkSetup(path, setup, machine, recipe, violations);
        }
    }

    private void checkSetup(
            String path, MachineSetup setup, Machine machine, Recipe recipe, List<Violation> violations) {
        checkQuality(path + ".qualityId", setup.qualityId(), violations);
        if (setup.modules() != null) {
            if (checkModules(path + ".modules", setup.modules(), machine.moduleSlots(), machine.name(), violations)) {
                setup.modules().stream().filter(m -> !rules.fitsMachine(m, machine, recipe))
                        .forEach(m -> violations.add(new Violation(path + ".modules", "Moduł " + m.moduleId()
                                + " nie może być użyty tutaj (" + (recipe == null ? machine.name() : recipe.name()) + ")")));
            }
        }
        if (setup.beacons() != null && !setup.beacons().isEmpty()) {
            if (!machine.acceptsBeacons()) {
                violations.add(new Violation(path + ".beacons", "Beacony nie działają na maszynę " + machine.name()));
            }
            setup.beacons().forEach(b -> checkBeacon(path + ".beacons", b, violations));
        }
    }

    private void checkBeacon(String path, BeaconSelection selection, List<Violation> violations) {
        Optional<Beacon> beacon = dataset.findBeacon(selection.beaconId());
        if (beacon.isEmpty()) {
            violations.add(new Violation(path, "Nieznany beacon: " + selection.beaconId()));
            return;
        }
        checkQuality(path + ".qualityId", selection.qualityId(), violations);
        if (checkModules(path, selection.modules(), beacon.get().moduleSlots(), beacon.get().name(), violations)) {
            selection.modules().stream().filter(m -> !rules.fitsBeacon(m, beacon.get()))
                    .forEach(m -> violations.add(new Violation(path, "Beacon nie przyjmuje modułu " + m.moduleId())));
        }
    }

    private boolean checkModules(
            String path, List<ModuleSelection> modules, int slots, String place, List<Violation> violations) {
        int before = violations.size();
        modules.stream().filter(m -> dataset.findModule(m.moduleId()).isEmpty())
                .forEach(m -> violations.add(new Violation(path, "Nieznany moduł: " + m.moduleId())));
        modules.forEach(m -> checkQuality(path + ".qualityId", m.qualityId(), violations));
        int count = modules.stream().mapToInt(ModuleSelection::count).sum();
        if (count > slots) {
            violations.add(new Violation(path, "Za dużo modułów: " + count + ", a " + place + " ma " + slots + " gniazd"));
        }
        return violations.size() == before;
    }

    private void checkQuality(String path, String qualityId, List<Violation> violations) {
        if (dataset.findQuality(qualityId).isEmpty()) {
            violations.add(new Violation(path, "Nieznana jakość: " + qualityId));
        }
    }

    private void checkFuels(ProductionPlan plan, List<Violation> violations) {
        plan.fuelChoices().forEach((category, itemId) -> {
            boolean fits = dataset.findItem(itemId)
                    .filter(i -> i.fuel() != null && i.fuel().categories().contains(category)).isPresent();
            if (!fits) {
                violations.add(new Violation("fuelChoices[" + category + "]",
                        "Przedmiot " + itemId + " nie jest paliwem kategorii " + category));
            }
        });
    }

    private void checkResearch(ProductionPlan plan, List<Violation> violations) {
        List<String> known = dataset.content().productivityResearch().stream().map(ProductivityResearch::id).toList();
        String labSpeed = dataset.content().labResearch().id();
        plan.researchLevels().keySet().stream().filter(id -> !known.contains(id) && !id.equals(labSpeed))
                .forEach(id -> violations.add(new Violation("researchLevels", "Nieznana technologia: " + id)));
    }

    private void checkLogistics(ProductionPlan plan, List<Violation> violations) {
        LogisticsSettings settings = plan.logistics();
        if (settings.beltId() != null && dataset.findBelt(settings.beltId()).isEmpty()) {
            violations.add(new Violation("logistics.beltId", "Nieznany taśmociąg: " + settings.beltId()));
        }
        if (settings.inserterId() != null && dataset.findInserter(settings.inserterId()).isEmpty()) {
            violations.add(new Violation("logistics.inserterId", "Nieznany podajnik: " + settings.inserterId()));
        }
        if (settings.bestInserterId() != null && dataset.findInserter(settings.bestInserterId()).isEmpty()) {
            violations.add(new Violation("logistics.bestInserterId", "Nieznany podajnik: " + settings.bestInserterId()));
        }
        int maximumStack = dataset.content().maximumBeltStackSize();
        if (settings.beltStackSize() > maximumStack) {
            violations.add(new Violation("logistics.beltStackSize",
                    "Największy stos na taśmie w tej wersji gry to " + maximumStack));
        }
        if (settings.inserterCapacityLevel() >= dataset.content().inserterCapacityLevels().size()) {
            violations.add(new Violation("logistics.inserterCapacityLevel", "Nie ma takiego poziomu technologii"));
        }
    }
}
