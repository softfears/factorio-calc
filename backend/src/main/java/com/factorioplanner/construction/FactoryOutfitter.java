package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.BuiltDefence;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.RobotService;
import com.factorioplanner.construction.ConstructedFactory.RobotSupplies;
import com.factorioplanner.construction.ConstructedFactory.SparePart;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.DefenceSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.RobotNetwork;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Adds to a factory what is built around its machines: pumps, the workshop for robots, the defence, roboports and wires. */
final class FactoryOutfitter {

    private final GameDataset dataset;
    private final Pole pole;
    private final ProductionPlan plan;

    FactoryOutfitter(GameDataset dataset, Pole pole, ProductionPlan plan) {
        this.dataset = dataset;
        this.pole = pole;
        this.plan = plan;
    }

    /** Pipes of a main bus are laid from area to area, so a pump finds its place only when they are there. */
    void crackLast(CompactBuilder.Result factory, List<String> warnings) {
        if (!new CrackingLast(factory, pole, dataset.content().pipeline().undergroundDistance(), dataset.content().defaults().conversionRecipes()).build()) {
            warnings.add("Krakowanie ropy bierze olej z tej samej rury co inne maszyny, a na pompę nie ma tu miejsca. Gdy zabraknie smaru, "
                    + "wstaw pompę w rurę, która prowadzi tylko do jego zakładu.");
        }
    }

    /** Everything that is built around machines: the workshop for robots, the defence and roboports. */
    ConstructedFactory finish(CompactBuilder.Result result, List<Omission> omissions, List<String> warnings, int copies,
                              ConstructedFactory.LaboratoryBlock laboratories) {
        RobotSupplies supplies = null;
        if (plan.robots() == RobotNetwork.WORKSHOP) {
            // What has to be in stock depends on the defence and the roboports, so those are tried out first.
            List<SparePart> parts = surround(result.site().copy(), result, null, new ArrayList<>()).robots().spareParts();
            List<String> offers = new ItemOffers(dataset, result.site(), pole).build(result.ports());
            supplies = new Workshop(dataset, result.site(), pole, plan.planetId(), offers).build(parts, result.ports());
        }
        Surroundings around = surround(result.site(), result, supplies, warnings);
        List<ConstructedFactory.Wire> wires = result.site().nuclearPowerBoundary() == null
                ? new PowerGrid(result.site(), pole).wires()
                : new NuclearStartupGrid(result.site(), pole).build(around.ports(), warnings);
        return new ConstructedFactory(List.copyOf(result.site().entities()), wires, around.ports(),
                List.copyOf(omissions), List.copyOf(warnings), copies, laboratories, around.defence(), around.robots(), result.site().signalWires());
    }

    /** @param ports of the factory, from now on outside the defence */
    private record Surroundings(List<Port> ports, BuiltDefence defence, RobotService robots) {
    }

    private Surroundings surround(BuildingSite site, CompactBuilder.Result factory, RobotSupplies supplies, List<String> warnings) {
        DefenceSettings defence = plan.defence();
        DefenceRing.Result defended = defence == null || defence.buildingIds().isEmpty() ? new DefenceRing.Result(factory.ports(), null, List.of())
                : new DefenceRing(dataset, defence, site, pole, plan.robots().carriesItems()).build(factory.ports());
        warnings.addAll(defended.warnings());
        List<Port> ports = defended.ports().stream().sorted(Comparator.comparing(Port::isInput).reversed().thenComparingInt(Port::x)).toList();
        dividePipes(site, factory, ports, warnings);
        RobotService robots = plan.robots() == RobotNetwork.NONE ? null
                : new RobotStation(dataset, plan.robots(), site, pole).build(ports, defended.defence(), supplies, warnings);
        return new Surroundings(ports, defended.defence(), robots);
    }

    /** Before 2.0 a pipe only gets slower with its length. */
    private void dividePipes(BuildingSite site, CompactBuilder.Result factory, List<Port> ports, List<String> warnings) {
        if (dataset.content().gameVersion().startsWith("1.")) {
            return;
        }
        LongPipes pipes = new LongPipes(site, factory.stations(), ports, pole, dataset.content().pipeline().undergroundDistance());
        if (!pipes.build()) {
            warnings.add("Jedna z rur ma ponad " + LongPipes.LONGEST + " kratek bez pompy, a na pompę nie ma tu miejsca. W grze taka rura stoi. "
                    + "Wstaw w nią pompę albo wybierz inne ułożenie fabryki.");
        }
        if (pipes.isSlowed()) {
            warnings.add("Jedną z długich rur płynie więcej, niż przepuszcza jej pompa (1200/s). Doprowadź ten płyn także z drugiej strony fabryki "
                    + "albo podziel plan na dwie fabryki.");
        }
    }
}
