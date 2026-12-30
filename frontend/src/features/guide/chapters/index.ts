import type { GameDataset } from '../../../types/gameData';
import type { Chapter } from '../guideTypes';
import { balancers, belts, splitters } from './belts';
import { fluids } from './fluids';
import { defence, modules, robots, science } from './growth';
import { compact, mainBus, styles, trains } from './layouts';
import { power } from './power';
import { glossary, numbers, trouble } from './reference';
import { planets } from './space';
import { start } from './start';

export interface ChapterGroup {
  title: string;
  chapters: Chapter[];
}

const GROUPS: ChapterGroup[] = [
  { title: 'Podstawy', chapters: [start, trouble] },
  { title: 'Budowa fabryki', chapters: [styles, mainBus, compact, trains] },
  { title: 'Taśmy', chapters: [belts, splitters, balancers] },
  { title: 'Produkcja', chapters: [fluids, power, science, modules] },
  { title: 'Rozwój', chapters: [robots, defence, planets] },
  { title: 'Pod ręką', chapters: [numbers, glossary] },
];

/** What applies to the chosen version of the game. */
export function chaptersFor(dataset: GameDataset): ChapterGroup[] {
  const applies = ({ isFor }: { isFor?: (dataset: GameDataset) => boolean }) => isFor?.(dataset) ?? true;
  return GROUPS.map(({ title, chapters }) => ({
    title,
    chapters: chapters.filter(applies).map((chapter) => ({ ...chapter, parts: chapter.parts.filter(applies) })),
  }));
}
