import { describe, expect, it } from 'vitest';
import type { GameDataset } from '../../types/gameData';
import { dataset } from '../../utils/testData';
import { chaptersFor } from './chapters';
import { plain, searchGuide } from './guideSearch';

const VERSIONS: GameDataset[] = [
  { ...dataset, gameVersion: '2.1.28', variant: 'SPACE_AGE' },
  { ...dataset, gameVersion: '2.1.28', variant: 'VANILLA' },
  { ...dataset, gameVersion: '1.1.110', variant: 'VANILLA' },
];
const all = (version: GameDataset) => chaptersFor(version).flatMap(({ chapters }) => chapters);
const chaptersOf = (at: number) => all(VERSIONS[at] ?? dataset);

describe.each(VERSIONS)('guide for $variant $gameVersion', (version) => {
  const chapters = all(version);

  it('has different addresses and something to read everywhere', () => {
    expect(new Set(chapters.map(({ id }) => id)).size).toBe(chapters.length);
    for (const { parts } of chapters) {
      expect(parts.length).toBeGreaterThan(0);
      expect(new Set(parts.map(({ id }) => id)).size).toBe(parts.length);
      expect(new Set(parts.map(({ title }) => title)).size).toBe(parts.length);
      expect(parts.every(({ blocks }) => blocks.length > 0)).toBe(true);
    }
  });

  it('links to chapters that this version has', () => {
    const links = chapters.flatMap(({ parts }) => parts.flatMap(({ blocks }) => blocks.flatMap((block) => (block.kind === 'link' && block.route === 'guide' ? [block.id] : []))));
    expect(links.length).toBeGreaterThan(0);
    expect(links.filter((id) => !chapters.some((chapter) => chapter.id === id))).toEqual([]);
  });

  it('has tables with as many cells as titles', () => {
    for (const block of chapters.flatMap(({ parts }) => parts.flatMap(({ blocks }) => blocks))) {
      if (block.kind === 'table') expect(block.rows.every((row) => row.length === block.head.length)).toBe(true);
    }
  });
});

describe('search', () => {
  it('ignores Polish marks and the size of letters', () => {
    expect(plain('Żółta TAŚMA')).toBe('zolta tasma');
  });

  it('finds parts by their titles first', () => {
    const [first] = searchGuide(chaptersOf(0), 'kraking');
    expect(first?.part.id).toBe('kraking');
    expect(searchGuide(chaptersOf(0), 'balansery 4 na 4')[0]?.part.id).toBe('cztery');
  });

  it('shows the sentence that was found', () => {
    expect(searchGuide(chaptersOf(0), 'kovarex')[0]?.excerpt).toContain('Kovarex');
  });

  it('keeps to the chosen version of the game', () => {
    expect(searchGuide(chaptersOf(0), 'demolisher').length).toBeGreaterThan(0);
    expect(searchGuide(chaptersOf(1), 'demolisher')).toEqual([]);
  });

  it('finds nothing without words', () => {
    expect(searchGuide(chaptersOf(0), '  ')).toEqual([]);
  });
});
