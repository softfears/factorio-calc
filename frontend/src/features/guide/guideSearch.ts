import type { Block, Chapter, Part } from './guideTypes';

export interface Found {
  chapter: Chapter;
  part: Part;
  /** The first sentence with the searched words; missing when only the title has them. */
  excerpt?: string;
}

/** Polish letters may be typed without their marks. */
export const plain = (text: string) =>
  text
    .toLowerCase()
    .replace(/ł/g, 'l')
    .normalize('NFD')
    .replace(/\p{M}/gu, '');

function textsOf(block: Block): string[] {
  switch (block.kind) {
    case 'text':
    case 'picture':
    case 'link':
      return [block.text];
    case 'steps':
      return block.steps.map(({ term, text }) => `${term}. ${text}`);
    case 'terms':
      return block.terms.map(({ term, text }) => `${term}: ${text}`);
    case 'list':
      return block.items;
    case 'table':
      return block.rows.map((row) => row.join(' · '));
    case 'pairs':
      return block.pairs.map(({ name, value, note }) => [name, value, note].filter(Boolean).join(' '));
    case 'layout':
      return [block.layout.name, block.text, ...(block.notes ?? [])];
    case 'recipes':
      return block.ids.map((id) => id.replaceAll('-', ' '));
    case 'game':
      return [];
  }
}

/** Parts that contain every word, those with all of them in the title first. */
export function searchGuide(chapters: Chapter[], query: string): Found[] {
  const words = plain(query).split(/\s+/).filter(Boolean);
  if (words.length === 0) return [];
  const hasAll = (text: string) => words.every((word) => plain(text).includes(word));
  const inTitle: Found[] = [];
  const inText: Found[] = [];
  for (const chapter of chapters) {
    for (const part of chapter.parts) {
      const title = `${chapter.title} ${part.title}`;
      const texts = part.blocks.flatMap(textsOf);
      const excerpt = texts.find(hasAll) ?? texts.find((text) => words.some((word) => plain(text).includes(word)));
      if (hasAll(title)) inTitle.push({ chapter, part, excerpt });
      else if (hasAll([title, ...texts].join(' '))) inText.push({ chapter, part, excerpt });
    }
  }
  return [...inTitle, ...inText];
}
