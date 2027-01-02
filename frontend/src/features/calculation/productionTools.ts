import type { Bottleneck } from '../../types/calculation';
import type { Inserter, Quality, Recipe } from '../../types/gameData';
import type { ProductionPlan } from '../../types/plan';
import { beltTiers, planBeltId } from '../../utils/belts';
import { inserterTiers } from '../../utils/buildingParts';
import type { GameIndex } from '../../utils/gameIndex';

// Quality levels need not be consecutive. Each further promotion rolls once.
export function qualityRates(tiers: Quality[], base: string, chance: number, rate: number) {
  const ordered = [...tiers].sort((a, b) => a.level - b.level);
  const start = ordered.findIndex(q => q.id === base);
  if (start < 0) return [];
  let remaining = rate;
  return ordered.slice(start).map((quality, i, available) => {
    const next = i === available.length - 1 ? 0 : remaining * (i ? 0.1 : Math.max(0, Math.min(1, chance)));
    const amount = remaining - next;
    remaining = next;
    return { quality, amount };
  });
}

// Product.amount is already the expected yield, including the probability.
export function recycle(recipe: Recipe, perMinute: number, speed: number) {
  const [input] = recipe.ingredients;
  if (!input || input.amount <= 0 || recipe.ingredients.length !== 1 || speed <= 0) {
    throw new RangeError('Recykling wymaga jednego materiału i dodatniej szybkości.');
  }
  const crafts = perMinute / input.amount;
  return {
    machines: Math.ceil(crafts * recipe.seconds / (60 * speed)),
    outputs: recipe.products.map(p => ({ item: p.item, amount: crafts * p.amount })),
  };
}

export function rocketTargets(plan: ProductionPlan, rockets: number): ProductionPlan['targets'] {
  const target = { itemId: 'rocket-part', amount: rockets * 50, unit: 'PER_MINUTE' as const };
  return [...plan.targets.filter(t => t.itemId !== target.itemId), target];
}

export function upgrade(plan: ProductionPlan, index: GameIndex, issues: Bottleneck[]) {
  const change = { ...plan.logistics };
  const belt = index.belts.get(planBeltId(plan, index));
  const loads = issues.filter(b => b.type === 'BELT').map(b => b.load);
  if (belt && loads.length) {
    const tiers = beltTiers(index.dataset.belts);
    const needed = Math.max(...loads) * belt.itemsPerSecond;
    const faster = tiers.find(t => t.itemsPerSecond >= needed) ?? tiers.at(-1);
    if (faster && faster.itemsPerSecond > belt.itemsPerSecond) change.beltId = faster.id;
  }
  const level = index.dataset.inserterCapacityLevels.find(l => l.level === (change.inserterCapacityLevel ?? 0));
  const current = index.inserters.get(change.inserterId ?? 'inserter');
  if (level && current && issues.some(b => b.type === 'INSERTER')) {
    const tiers = inserterTiers(index);
    const limit = change.bestInserterId ? tiers.findIndex(t => t.id === change.bestInserterId) : tiers.length - 1;
    const capacity = (i: Inserter) => ((i.bulk ? level.bulkHand : level.hand) + (i.stackSizeBonus ?? 0)) / i.cycleTicks;
    const fastest = tiers.slice(0, limit + 1).reduce((a, b) => capacity(b) > capacity(a) ? b : a, current);
    if (fastest !== current) change.inserterId = fastest.id;
  }
  return change.beltId !== plan.logistics.beltId || change.inserterId !== plan.logistics.inserterId ? change : undefined;
}

export function limits(issues: Bottleneck[]) {
  return {
    arms: issues.filter(b => b.type === 'INSERTER').length,
    extra: issues.filter(b => b.type === 'BELT').reduce((n, b) => n + Math.ceil(b.load) - 1, 0),
  };
}

export function improved(before: Bottleneck[], after: Bottleneck[]) {
  const a = limits(before);
  const b = limits(after);
  return b.arms <= a.arms && b.extra <= a.extra && (b.arms < a.arms || b.extra < a.extra)
    && !after.some(b => b.severity === 'CRITICAL' && !before.some(old =>
      old.severity === 'CRITICAL' && old.type === b.type && old.elementId === b.elementId));
}
