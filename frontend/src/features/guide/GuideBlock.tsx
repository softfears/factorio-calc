import table from '../../components/table.module.css';
import { ArrowRight } from 'lucide-react';
import { useGameIndex } from '../../hooks/useGameData';
import { routeHref } from '../../hooks/useRoute';
import { formatNumber } from '../../utils/format';
import { Amounts, GameDataTable } from './GameTables';
import type { Block } from './guideTypes';
import styles from './guide.module.css';
import { LayoutBlock } from './LayoutBlock';
import { PictureBlock } from './pictures';

/** Taken from the game's data. Recipes that the chosen version does not have are left out. */
function Recipes({ ids }: { ids: string[] }) {
  const index = useGameIndex();
  return (
    <ul className={styles.recipes}>
      {ids.flatMap((id) => {
        const recipe = index.recipes.get(id);
        if (!recipe) return [];
        return [
          <li key={id}>
            <b>
              {recipe.name} <small>{formatNumber(recipe.seconds)} s</small>
            </b>
            <div>
              <Amounts entries={recipe.ingredients} />
              <ArrowRight size={18} aria-label="daje" />
              <Amounts entries={recipe.products} />
            </div>
          </li>,
        ];
      })}
    </ul>
  );
}

export function GuideBlock({ block }: { block: Block }) {
  switch (block.kind) {
    case 'text':
      return <p className={styles.text}>{block.text}</p>;
    case 'steps':
      return (
        <ol className={styles.steps}>
          {block.steps.map(({ term, text }) => (
            <li key={term}>
              <b>{term}</b>
              <p>{text}</p>
            </li>
          ))}
        </ol>
      );
    case 'list':
      return (
        <ul className={styles.practices}>
          {block.items.map((item) => (
            <li key={item}>{item}</li>
          ))}
        </ul>
      );
    case 'terms':
      return (
        <dl className={styles.terms}>
          {block.terms.map(({ term, text }) => (
            <div key={term}>
              <dt>{term}</dt>
              <dd>{text}</dd>
            </div>
          ))}
        </dl>
      );
    case 'pairs':
      return (
        <dl className={styles.ratios}>
          {block.pairs.map(({ name, value, note }) => (
            <div key={name}>
              <dt>
                {name}
                {note && <small>{note}</small>}
              </dt>
              <dd>{value}</dd>
            </div>
          ))}
        </dl>
      );
    case 'table':
      return (
        <div className={styles.scroll}>
          <table className={table.table}>
            <thead>
              <tr>
                {block.head.map((title) => (
                  <th key={title}>{title}</th>
                ))}
              </tr>
            </thead>
            <tbody>
              {block.rows.map(([name, ...cells]) => (
                <tr key={name}>
                  <th scope="row">{name}</th>
                  {cells.map((cell, at) => (
                    <td key={block.head[at + 1]}>{cell}</td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      );
    case 'layout':
      return <LayoutBlock layout={block.layout} text={block.text} notes={block.notes} />;
    case 'recipes':
      return <Recipes ids={block.ids} />;
    case 'game':
      return <GameDataTable table={block.table} />;
    case 'picture':
      return <PictureBlock picture={block.picture} text={block.text} />;
    case 'link':
      return (
        <a className={styles.action} href={routeHref(block.route, block.id)}>
          {block.text}
        </a>
      );
  }
}
