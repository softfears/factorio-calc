package com.factorioplanner.blueprint;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ModuleSelection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Translates modules and qualities to ids of the dataset and remembers those it does not know. */
final class EquipmentReader {

    private final GameDataset dataset;
    private final Set<String> warnings = new LinkedHashSet<>();

    EquipmentReader(GameDataset dataset) {
        this.dataset = dataset;
    }

    List<ModuleSelection> modules(Blueprint.Entity entity) {
        List<ModuleSelection> modules = new ArrayList<>();
        for (ModuleSelection request : entity.requests()) {
            Optional<String> id = moduleId(request.moduleId());
            if (id.isPresent()) {
                modules.add(new ModuleSelection(id.get(), quality(request.qualityId()), request.count()));
            } else if (request.moduleId().contains("module")) {
                warnings.add("Pominięto moduł, którego nie ma w tej wersji gry: " + request.moduleId() + ".");
            }
        }
        modules.sort(Comparator.comparing(ModuleSelection::moduleId));
        return List.copyOf(modules);
    }

    /** Efficiency modules were called effectivity modules before 2.0. */
    private Optional<String> moduleId(String name) {
        return List.of(name, name.replace("effectivity", "efficiency"), name.replace("efficiency", "effectivity")).stream()
                .filter(id -> dataset.findModule(id).isPresent()).findFirst();
    }

    String quality(String id) {
        if (id == null || dataset.findQuality(id).isPresent()) {
            return id;
        }
        warnings.add("Pominięto jakość, której nie ma w tej wersji gry: " + id + ".");
        return null;
    }

    Set<String> warnings() {
        return warnings;
    }
}
