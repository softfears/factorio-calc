import type { LucideIcon } from 'lucide-react';
import type { Route } from '../../hooks/useRoute';
import type { GameDataset } from '../../types/gameData';
import type { GuideLayout } from './layouts/guideLayout';
import type { SourceId } from './sources';

/** Tables filled from the data of the chosen game version, so that they never disagree with the calculator. */
export type GameTable = 'belts' | 'inserters' | 'packs' | 'poles' | 'modules' | 'turrets' | 'power';
export type Picture = 'crossing' | 'roboport';

export interface Term {
  term: string;
  text: string;
}

export type Block =
  | { kind: 'text'; text: string }
  | { kind: 'steps'; steps: Term[] }
  | { kind: 'list'; items: string[] }
  | { kind: 'terms'; terms: Term[] }
  | { kind: 'table'; head: string[]; rows: string[][] }
  | { kind: 'pairs'; pairs: { name: string; value: string; note?: string }[] }
  | { kind: 'layout'; layout: GuideLayout; text: string; notes?: string[] }
  | { kind: 'recipes'; ids: string[] }
  | { kind: 'game'; table: GameTable }
  | { kind: 'picture'; picture: Picture; text: string }
  | { kind: 'link'; route: Route; id?: string; text: string };

export interface Part {
  id: string;
  title: string;
  blocks: Block[];
  sources?: SourceId[];
  /** Everywhere when missing. */
  isFor?: (dataset: GameDataset) => boolean;
}

export interface Chapter {
  id: string;
  title: string;
  icon: LucideIcon;
  /** One or two sentences under the title. */
  summary: string;
  parts: Part[];
  isFor?: (dataset: GameDataset) => boolean;
}

export const isSpaceAge = ({ variant }: GameDataset) => variant === 'SPACE_AGE';
export const isModern = ({ gameVersion }: GameDataset) => !gameVersion.startsWith('1.');
export const isOld = (dataset: GameDataset) => !isModern(dataset);
export const isVanilla = (dataset: GameDataset) => !isSpaceAge(dataset);
