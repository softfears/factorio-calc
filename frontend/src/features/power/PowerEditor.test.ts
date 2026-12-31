import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { describe, expect, it, vi } from 'vitest';
import { GameIndex } from '../../utils/gameIndex';
import { emptyPlan } from '../../utils/plan';
import { dataset } from '../../utils/testData';
import { PowerEditor } from './PowerEditor';

const index = new GameIndex({
  ...dataset,
  powerSources: [...dataset.powerSources, {
    id: 'nuclear', name: 'Elektrownia atomowa', description: '', recipes: {}, reactor: 'nuclear-reactor',
  }],
});

vi.mock('../../hooks/useGameData', () => ({ useGameIndex: () => index }));
vi.mock('../../components/GameIcon', () => ({ MachineIcon: () => null, RecipeIcon: () => null }));

describe('automatic nuclear enrichment', () => {
  it('explains the standard Kovarex cycle without an extra checkbox', () => {
    const power = { sourceId: 'nuclear', coverFactory: true, extraMegawatts: 0, groupedReactors: true };
    const plan = { ...emptyPlan(dataset.id), power };
    const html = renderToStaticMarkup(createElement(PowerEditor, { plan, power, onChange: () => {} }));
    expect(html).toContain('Elektrownia automatycznie korzysta z procesu Kovarexa');
    expect(html.match(/type="checkbox"/g)).toHaveLength(2); // factory demand and reactor grouping
    expect(html).not.toContain('Wzbogacanie uranu (Kovarex)');
  });
});
