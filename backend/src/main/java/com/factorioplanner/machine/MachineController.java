package com.factorioplanner.machine;

import com.factorioplanner.gamedata.DatasetRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/datasets/{datasetId}/machines")
@Tag(name = "Maszyny")
class MachineController {

    private final DatasetRegistry registry;

    MachineController(DatasetRegistry registry) {
        this.registry = registry;
    }

    @GetMapping
    @Operation(summary = "Maszyny, opcjonalnie tylko dla jednej kategorii receptur")
    List<Machine> list(@PathVariable String datasetId, @RequestParam(required = false) String category) {
        return registry.get(datasetId).machines().stream()
                .filter(m -> category == null || m.categories().contains(category)).toList();
    }

    @GetMapping("/{machineId}")
    @Operation(summary = "Jedna maszyna")
    Machine get(@PathVariable String datasetId, @PathVariable String machineId) {
        return registry.get(datasetId).machine(machineId);
    }
}
