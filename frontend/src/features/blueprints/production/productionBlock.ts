import type { Ingredient } from '../../../types/gameData';
import type { Step } from '../../../types/calculation';
import type { GameIndex } from '../../../utils/gameIndex';
import type { MachineSetup } from '../../../types/plan';
import { encodeBlueprint } from '../../../utils/factoryBook';

type Work = Pick<Step, 'machineId' | 'recipeId' | 'setup' | 'qualityChance'>;
interface Entity {
  entity_number: number;
  name: string;
  position: { x: number; y: number };
  [field: string]: unknown;
}

function equipment(setup: MachineSetup, inventory: number) {
  let slot = 0;
  const items = setup.modules?.map(m => ({
    id: { name: m.moduleId, quality: m.qualityId ?? 'normal' },
    items: { in_inventory: Array.from({ length: m.count }, () => ({ inventory, stack: slot++ })) },
  }));
  return { quality: setup.qualityId ?? 'normal', items: items?.length ? items : undefined };
}

const EAST = 4;
const WEST = 12;
const NORTH = 0;
const COPPER = 5;

// A repeatable production cell has one west input and one north exit per sorted stack type.
export function productionBlock(index: GameIndex, step: Work) {
  const { dataset } = index;
  const recipe = index.recipes.get(step.recipeId);
  const machine = index.machines.get(step.machineId ?? '');
  if (!recipe || !machine || dataset.variant !== 'SPACE_AGE') return;
  const recycling = recipe.kind === 'RECYCLING' && machine.id === 'recycler';
  const silo = machine.id === 'rocket-silo' && recipe.id === 'rocket-part';
  const setup = step.setup ?? {};
  const beacons = (setup.beacons ?? []).flatMap(b => Array.from({ length: b.count }, () => b));
  const quality = step.qualityChance > 0;
  if (!recycling && !silo && !(machine.id.startsWith('assembling-machine-') && (quality || beacons.length))) return;
  if (recipe.ingredients.some(i => index.items.get(i.item)?.type !== 'ITEM')
    || recipe.products.some(o => index.items.get(o.item)?.type !== 'ITEM')) return;
  const entities: Entity[] = [];
  const wires: number[][] = [];
  function place(name: string, x: number, y: number, extra: Record<string, unknown> = {}) {
    return entities.push({ entity_number: entities.length + 1, name, position: { x, y }, ...extra });
  }
  function belt(x: number, y: number, direction = EAST) {
    place('express-transport-belt', x + 0.5, y + 0.5, { direction });
  }
  function requester(x: number, y: number, ingredients: Ingredient[]) {
    const filters = ingredients.map(({ item, amount }, i) => ({
      index: i + 1, name: item, quality: 'normal', comparator: '=', count: Math.ceil(amount * 5),
    }));
    place('requester-chest', x + 0.5, y + 0.5, { request_filters: { sections: [{ index: 1, filters }] } });
    place('bulk-inserter', x + 1.5, y + 0.5, { direction: WEST });
  }
  const outputs = [...new Set(recipe.products.map(p => p.item))].flatMap(name =>
    (quality ? [...dataset.qualities].sort((a,b) => a.level - b.level).map(q => q.id) : ['normal'])
      .map(tier => ({ name, quality: tier, comparator: '=' })));
  const poles: number[] = [];
  function pole(x: number, y: number) {
    const id = place('medium-electric-pole', x + 0.5, y + 0.5);
    const previous = poles.at(-1);
    if (previous) wires.push([previous, COPPER, id, COPPER]);
    poles.push(id);
  }

  const positions: [number, number][] = [];
  if (silo) {
    place(machine.id, 4.5, 4.5, { recipe: recipe.id, use_transitional_requests: true, ...equipment(setup, 4) });
    recipe.ingredients.forEach((ingredient, i) => requester(-2, 1 + 3 * i, [ingredient]));
    pole(-1, 0);
    pole(-1, 3);
    pole(-1, 8);
    pole(4, 9);
    pole(9, 8);
    pole(9, 0);
    pole(4, -1);
    for (const y of [-3, 11]) for (const x of [-2, 1, 4, 7, 10]) positions.push([x, y]);
    for (const y of [2, 5]) positions.push([11, y]);
  } else {
    if (recycling) {
      // The recycler ejects directly onto the belt in front of it.
      place(machine.id, 2, 1, { direction: EAST, ...equipment(setup, 4) });
      belt(-3, 0);
      belt(-2, 0);
      place('bulk-inserter', -0.5, 0.5, { direction: WEST });
    } else {
      place(machine.id, 1.5, 1.5, { recipe: recipe.id, ...equipment(setup, 4) });
      requester(-2, 1, recipe.ingredients);
      place('bulk-inserter', 3.5, 1.5, { direction: WEST });
    }
    const row = recycling ? 0 : 1;
    const bottom = recycling ? 2 : 3;
    pole(-1, -1);
    pole(-1, bottom);
    pole(3, bottom);
    pole(3, -1);
    for (const x of [0, 3, -3, 6]) positions.push([x, -3], [x, bottom + 2]);
    // Leave the return path clear of the last beacon.
    for (let x = 4; x < 8; x++) belt(x, row);
    // The upper lane branches north. The lower lane feeds the next filter.
    outputs.forEach((filter, i) => {
      const x = 8 + 2 * i;
      place('express-splitter', x + 0.5, row, { direction: EAST, output_priority: 'left', filter });
      for (let y = row - 1; y >= -5; y--) belt(x + 1, y, NORTH);
      belt(x + 1, row);
    });
  }
  const placed = Math.min(positions.length, beacons.length);
  positions.slice(0, placed).forEach(([x, y], i) => {
    const beacon = beacons[i];
    if (beacon) place(beacon.beaconId, x + 0.5, y + 0.5, equipment(beacon, 1));
  });
  const version = dataset.gameVersion.split('.').slice(0, 4);
  const number = [0, 1, 2, 3].reduce((v, i) => v * 65536 + Number(version[i] ?? 0), 0);
  const label = recipe.name;
  const description = silo
    ? 'Podłącz zasilanie i sieć logistyczną. Ładunek wybierają zamówienia platformy na orbicie.'
    : (recycling ? 'Wsad z lewej. ' : 'Zasilanie składników przez sieć logistyczną. ')
      + 'Wyjścia na północy od lewej. Odbieraj wszystkie frakcje. Ostatnia taśma na wschód odbiera resztę.';
  const blueprint = { item: 'blueprint', version: number, label, description, entities, wires };
  return { blueprint, outputs: silo ? [] : outputs, placed, wanted: beacons.length };
}

export function productionText(block: NonNullable<ReturnType<typeof productionBlock>>) {
  return encodeBlueprint(JSON.stringify({ blueprint: block.blueprint }));
}
