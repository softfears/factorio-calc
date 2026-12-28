package com.factorioplanner.gamedata;

import com.factorioplanner.planet.Planet;
import com.factorioplanner.recipe.Recipe;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Rejects incomplete recipes and dangling references before they can distort a calculation. */
final class DatasetIntegrityCheck {

    private final GameDataset dataset;
    private final List<String> problems = new ArrayList<>();

    DatasetIntegrityCheck(GameDataset dataset) {
        this.dataset = dataset;
    }

    void run() {
        dataset.recipes().forEach(this::checkRecipe);
        checkDefaults(dataset.content().defaults());
        dataset.content().powerSources().forEach(s -> checkRecipes("źródło energii " + s.id(), s.recipes()));
        dataset.content().planets().forEach(this::checkPlanet);
        dataset.content().floorings().stream().filter(f -> dataset.findItem(f.id()).isEmpty())
                .forEach(f -> problems.add("podłoże " + f.id() + " nie jest znanym przedmiotem"));
        dataset.content().defences().forEach(d -> Stream.of(d.id(), d.ammoId(), d.fluidId()).filter(id -> id != null && dataset.findItem(id).isEmpty())
                .forEach(id -> problems.add("obrona " + d.id() + " odwołuje się do nieznanego przedmiotu " + id)));
        if (dataset.content().qualities().isEmpty()) {
            problems.add("brak definicji jakości");
        }
        if (!problems.isEmpty()) {
            throw new InvalidDatasetException("Zestaw danych " + dataset.id() + " jest niepoprawny: "
                    + String.join("; ", problems.subList(0, Math.min(10, problems.size()))));
        }
    }

    private void checkRecipe(Recipe recipe) {
        if (recipe.products().isEmpty()) {
            problems.add("receptura " + recipe.id() + " nie ma produktów");
        }
        if ((recipe.kind() == RecipeKind.RESEARCH) != (recipe.research() != null)) {
            problems.add("receptura " + recipe.id() + " musi mieć opis technologii razem z rodzajem RESEARCH");
        }
        if (!(recipe.seconds() > 0)) {
            problems.add("receptura " + recipe.id() + " nie ma dodatniego czasu produkcji");
        }
        if (Stream.concat(recipe.ingredients().stream().map(i -> i.amount()), recipe.products().stream().map(p -> p.amount()))
                .anyMatch(amount -> !(amount > 0) || amount.isInfinite())) {
            problems.add("receptura " + recipe.id() + " ma niedodatnią ilość składnika lub produktu");
        }
        Stream.concat(recipe.ingredients().stream().map(i -> i.item()), recipe.products().stream().map(p -> p.item()))
                .filter(id -> dataset.findItem(id).isEmpty())
                .forEach(id -> problems.add("receptura " + recipe.id() + " odwołuje się do nieznanego przedmiotu " + id));
        if (!recipe.machineless() && dataset.machinesFor(recipe).isEmpty()) {
            problems.add("żadna maszyna nie obsługuje receptury " + recipe.id());
        }
    }

    private void checkPlanet(Planet planet) {
        checkRecipes("planeta " + planet.id(), planet.recipes());
        planet.powerSources().stream().filter(id -> dataset.findPowerSource(id).isEmpty())
                .forEach(id -> problems.add("planeta " + planet.id() + " podaje nieznane źródło energii " + id));
        Stream.of(planet.resources(), planet.imports(), planet.fuels().values()).flatMap(Collection::stream)
                .filter(id -> dataset.findItem(id).isEmpty())
                .forEach(id -> problems.add("planeta " + planet.id() + " odwołuje się do nieznanego przedmiotu " + id));
    }

    private void checkRecipes(String owner, Map<String, String> recipes) {
        recipes.forEach((item, recipe) -> {
            if (dataset.findRecipe(recipe).filter(r -> r.produces(item)).isEmpty()) {
                problems.add(owner + ": receptura " + recipe + " nie wytwarza " + item);
            }
        });
    }

    private void checkDefaults(DatasetDefaults defaults) {
        defaults.recipes().forEach((item, recipe) -> {
            if (dataset.findRecipe(recipe).filter(r -> r.produces(item)).isEmpty()) {
                problems.add("domyślna receptura " + recipe + " nie wytwarza " + item);
            }
        });
        defaults.conversionRecipes().stream().filter(id -> dataset.findRecipe(id).isEmpty())
                .forEach(id -> problems.add("nieznana receptura przetwarzania produktów ubocznych " + id));
        defaults.machines().values().stream().filter(id -> dataset.findMachine(id).isEmpty())
                .forEach(id -> problems.add("nieznana domyślna maszyna " + id));
        defaults.fuels().values().stream().filter(id -> dataset.findItem(id).filter(i -> i.fuel() != null).isEmpty())
                .forEach(id -> problems.add("domyślne paliwo " + id + " nie jest paliwem"));
    }
}
