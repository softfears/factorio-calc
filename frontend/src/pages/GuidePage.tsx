import { ArrowLeft, ArrowRight } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { SearchField } from '../components/fields';
import { chaptersFor } from '../features/guide/chapters';
import { GuideBlock } from '../features/guide/GuideBlock';
import { searchGuide } from '../features/guide/guideSearch';
import type { Chapter, Part } from '../features/guide/guideTypes';
import { SOURCES, type SourceId } from '../features/guide/sources';
import styles from '../features/guide/guide.module.css';
import { useGameIndex } from '../hooks/useGameData';
import { routeHref, useSelection } from '../hooks/useRoute';
import { plural } from '../utils/format';

/** Address of a chapter or of one of its parts, e.g. `balansery.cztery`. */
const guideHref = (chapter: Chapter, part?: Part) => routeHref('guide', part ? `${chapter.id}.${part.id}` : chapter.id);

function Sources({ ids }: { ids: SourceId[] }) {
  return (
    <p className={styles.sources}>
      Źródła:{' '}
      {ids.map((id, at) => (
        <span key={id}>
          {at > 0 && ', '}
          <a href={SOURCES[id].url} target="_blank" rel="noreferrer">
            {SOURCES[id].name}
          </a>
        </span>
      ))}
    </p>
  );
}

function SearchResults({ chapters, query, onOpen }: { chapters: Chapter[]; query: string; onOpen: () => void }) {
  const found = searchGuide(chapters, query);
  if (found.length === 0) return <p className={styles.nothing}>Nic nie znaleziono. Spróbuj jednego słowa, na przykład „balanser” albo „ropa”.</p>;
  return (
    <>
      <p className={styles.nothing} role="status">
        {found.length} {plural(found.length, 'miejsce', 'miejsca', 'miejsc')}
      </p>
      <ul className={styles.found}>
        {found.map(({ chapter, part, excerpt }) => (
          <li key={`${chapter.id}.${part.id}`}>
            <a href={guideHref(chapter, part)} onClick={onOpen}>
              <b>{part.title}</b>
              <small>{chapter.title}</small>
              {excerpt && <span>{excerpt}</span>}
            </a>
          </li>
        ))}
      </ul>
    </>
  );
}

/** How to play and build, from the first hour to the last planets, with arrangements to copy into the game. */
export function GuidePage() {
  const { dataset } = useGameIndex();
  const [selected] = useSelection('guide');
  const [query, setQuery] = useState('');
  const main = useRef<HTMLElement>(null);

  const groups = chaptersFor(dataset);
  const chapters = groups.flatMap((group) => group.chapters);
  const [chapterId, partId] = (selected ?? '').split('.');
  const at = Math.max(0, chapters.findIndex(({ id }) => id === chapterId));
  const chapter = chapters[at];

  useEffect(() => {
    const target = partId ? document.getElementById(`part-${partId}`) : null;
    if (target) target.scrollIntoView();
    else main.current?.scrollTo(0, 0);
  }, [chapterId, partId]);

  if (!chapter) return null;
  const previous = chapters[at - 1];
  const next = chapters[at + 1];
  return (
    <div className={styles.book}>
      <aside className={styles.side}>
        <SearchField value={query} onChange={setQuery} placeholder="Szukaj w poradniku" />
        {query.trim() ? (
          <SearchResults chapters={chapters} query={query} onOpen={() => setQuery('')} />
        ) : (
          <nav className={styles.contents} aria-label="Rozdziały poradnika">
            {groups.map(({ title, chapters: inGroup }) => (
              <div key={title}>
                <h2>{title}</h2>
                {inGroup.map((entry) => {
                  const Icon = entry.icon;
                  return (
                    <a key={entry.id} href={guideHref(entry)} aria-current={entry === chapter ? 'page' : undefined}>
                      <Icon size={16} aria-hidden />
                      {entry.title}
                    </a>
                  );
                })}
              </div>
            ))}
          </nav>
        )}
      </aside>

      <article className={styles.chapter} ref={main}>
        <div className={styles.column}>
          <header className={styles.head}>
            <h1>{chapter.title}</h1>
            <p>{chapter.summary}</p>
            {chapter.parts.length > 1 && (
              <nav className={styles.inside} aria-label="W tym rozdziale">
                {chapter.parts.map((part) => (
                  <a key={part.id} href={guideHref(chapter, part)} onClick={() => document.getElementById(`part-${part.id}`)?.scrollIntoView()}>
                    {part.title}
                  </a>
                ))}
              </nav>
            )}
          </header>
          {chapter.parts.map((part) => (
            <section key={part.id} id={`part-${part.id}`} className={styles.part}>
              <h2>{part.title}</h2>
              {part.blocks.map((block, number) => (
                <GuideBlock key={number} block={block} />
              ))}
              {part.sources && <Sources ids={part.sources} />}
            </section>
          ))}
          <nav className={styles.turn} aria-label="Sąsiednie rozdziały">
            {previous && (
              <a href={guideHref(previous)}>
                <ArrowLeft size={16} aria-hidden />
                {previous.title}
              </a>
            )}
            {next && (
              <a href={guideHref(next)} className={styles.next}>
                {next.title}
                <ArrowRight size={16} aria-hidden />
              </a>
            )}
          </nav>
        </div>
      </article>
    </div>
  );
}
