import type { GameDataset } from '../types/gameData';
import { GameIndex } from './gameIndex';

const recipeBase = { kind: 'CRAFTING' as const, allowedEffects: ['speed' as const, 'consumption' as const] };

/** A few real entries of the vanilla dataset, enough to test the client's helpers. */
export const dataset: GameDataset = {
  id: 'test',
  name: 'Test',
  gameVersion: '2.1.28',
  variant: 'VANILLA',
  source: { name: '', url: '', mods: {} },
  items: [
    { id: 'iron-ore', name: 'Iron ore', type: 'ITEM', group: 'intermediate-products' },
    { id: 'iron-plate', name: 'Iron plate', type: 'ITEM', group: 'intermediate-products' },
    { id: 'coal', name: 'Coal', type: 'ITEM', group: 'intermediate-products' },
    { id: 'uranium-235', name: 'Uranium-235', type: 'ITEM', group: 'intermediate-products' },
    { id: 'uranium-238', name: 'Uranium-238', type: 'ITEM', group: 'intermediate-products' },
    { id: 'electricity', name: 'Prąd', type: 'ENERGY', group: 'production' },
  ],
  recipes: [
    {
      ...recipeBase,
      id: 'iron-plate',
      name: 'Iron plate',
      categories: ['smelting'],
      seconds: 3.2,
      ingredients: [{ item: 'iron-ore', amount: 1 }],
      products: [{ item: 'iron-plate', amount: 1 }],
    },
    {
      ...recipeBase,
      id: 'casting-iron',
      name: 'Casting iron',
      categories: ['smelting'],
      seconds: 3.2,
      ingredients: [],
      products: [{ item: 'iron-plate', amount: 2 }],
      surfaces: ['vulcanus'],
    },
    {
      ...recipeBase,
      id: 'kovarex-enrichment-process',
      name: 'Kovarex enrichment process',
      categories: ['centrifuging'],
      seconds: 60,
      ingredients: [
        { item: 'uranium-235', amount: 40 },
        { item: 'uranium-238', amount: 5 },
      ],
      products: [
        { item: 'uranium-235', amount: 41 },
        { item: 'uranium-238', amount: 2 },
      ],
    },
  ],
  machines: [
    {
      id: 'stone-furnace',
      name: 'Stone furnace',
      kind: 'CRAFTING',
      speed: 1,
      categories: ['smelting'],
      energy: { type: 'BURNER', activeWatts: 90000, fuelCategories: ['chemical'] },
      size: [2, 2],
    },
    {
      id: 'electric-furnace',
      name: 'Electric furnace',
      kind: 'CRAFTING',
      speed: 2,
      categories: ['smelting'],
      energy: { type: 'ELECTRIC', activeWatts: 180000 },
      moduleSlots: 2,
      allowedEffects: ['speed', 'productivity', 'consumption'],
      size: [3, 3],
    },
  ],
  modules: [
    { id: 'speed-module', name: 'Speed module', category: 'speed', tier: 1, effects: { speed: 0.2, consumption: 0.5 } },
    {
      id: 'productivity-module',
      name: 'Productivity module',
      category: 'productivity',
      tier: 1,
      effects: { productivity: 0.04, speed: -0.05, consumption: 0.4 },
    },
  ],
  beacons: [],
  belts: [
    { id: 'transport-belt', name: 'Transport belt', itemsPerSecond: 15 },
    { id: 'fast-transport-belt', name: 'Fast transport belt', itemsPerSecond: 30 },
  ],
  inserters: [],
  inserterCapacityLevels: [],
  maximumBeltStackSize: 1,
  pipeline: { perSecond: 1200, description: '', source: '' },
  electricPoles: [],
  floorings: [],
  defences: [],
  qualities: [{ id: 'normal', name: 'Normal', level: 0, multiplier: 1, color: '#fff' }],
  productivityResearch: [],
  powerSources: [
    { id: 'steam', name: 'Para', description: '', recipes: { electricity: 'generate:steam-engine' }, fuelCategory: 'chemical' },
  ],
  planets: [
    {
      id: 'nauvis',
      name: 'Nauvis',
      description: '',
      surface: 'nauvis',
      solarPercent: 100,
      daySeconds: 420,
      resources: [],
      recipes: {},
      imports: [],
      fuels: {},
      powerSources: ['steam'],
    },
    {
      id: 'vulcanus',
      name: 'Vulcanus',
      description: '',
      surface: 'vulcanus',
      solarPercent: 400,
      daySeconds: 90,
      resources: [],
      recipes: { 'iron-plate': 'casting-iron' },
      imports: ['uranium-235'],
      fuels: { chemical: 'uranium-238' },
      powerSources: [],
    },
  ],
  defaults: {
    recipes: { 'iron-plate': 'iron-plate' },
    conversionRecipes: [],
    machines: { smelting: 'stone-furnace' },
    fuels: { chemical: 'coal' },
  },
};

export const index = new GameIndex(dataset);
