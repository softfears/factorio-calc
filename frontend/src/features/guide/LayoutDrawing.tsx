import { ItemIcon, MachineIcon, RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { beltColor } from '../../utils/blueprintView';
import styles from './guide.module.css';
import { buildingsOf, sizeOf, STEPS, type Building, type CarriedItem, type GuideLayout, type Heading } from './layouts/guideLayout';

const ANGLES: Record<Heading, number> = { n: 0, e: 90, s: 180, w: 270 };
/** The colours that inserters have in the game. */
const INSERTERS: Record<string, string> = { inserter: '#dba63a', 'fast-inserter': '#5b9fd0', 'long-handed-inserter': '#d8604c' };
const SPLITTER = '#e3dccb';
const DARK = 'rgb(10 11 12 / 55%)';
const CHEVRON = 'M-.22 .13 0 -.1 .22 .13';

/** Pixels per tile: small layouts are easy to read, and long ones still fit on the page. */
const tileOf = (width: number) => (width > 30 ? 18 : width > 12 ? 26 : 34);

/** Places its content in the middle of a building, turned so that it runs upwards. */
function Turned({ building: { x, y, width, height, heading }, children }: { building: Building; children: React.ReactNode }) {
  return <g transform={`translate(${x + width / 2} ${y + height / 2}) rotate(${ANGLES[heading]})`}>{children}</g>;
}

function Belt({ building }: { building: Building }) {
  const { kind, name } = building;
  return (
    <Turned building={building}>
      <rect x={-0.45} y={-0.5} width={0.9} height={1} fill={beltColor(name)} />
      <path d="M0-.5V.5" stroke={DARK} strokeWidth={0.03} />
      {kind === 'belt' ? (
        <path d={CHEVRON} fill="none" stroke={DARK} strokeWidth={0.12} />
      ) : (
        <>
          <rect x={-0.45} y={kind === 'underground-in' ? -0.5 : 0} width={0.9} height={0.5} fill="#17181a" />
          <path d="M-.2 .1 0 -.12 .2 .1" fill="none" stroke={SPLITTER} strokeWidth={0.1} />
        </>
      )}
    </Turned>
  );
}

function Splitter({ building }: { building: Building }) {
  const { splitter, name } = building;
  const beside = (side: 'left' | 'right') => (side === 'left' ? -0.5 : 0.5);
  return (
    <Turned building={building}>
      <rect x={-0.95} y={-0.5} width={1.9} height={1} fill={beltColor(name)} />
      <rect x={-0.97} y={-0.26} width={1.94} height={0.52} rx={0.08} fill={SPLITTER} />
      {[-0.5, 0.5].map((x) => (
        <path key={x} d={CHEVRON} transform={`translate(${x} 0)`} fill="none" stroke={DARK} strokeWidth={0.1} />
      ))}
      {splitter?.outputPriority && <path d="M-.28 0H.28L0-.34Z" transform={`translate(${beside(splitter.outputPriority)} -.2)`} className={styles.priority} />}
      {splitter?.inputPriority && <path d="M-.28 0H.28L0-.34Z" transform={`translate(${beside(splitter.inputPriority)} .54)`} className={styles.priority} />}
    </Turned>
  );
}

function Inserter({ building }: { building: Building }) {
  const color = INSERTERS[building.name] ?? SPLITTER;
  return (
    <Turned building={building}>
      <circle r={0.2} cy={0.12} fill={color} />
      <path d="M0 .12V-.38M-.2-.18 0-.42 .2-.18" fill="none" stroke={color} strokeWidth={0.13} />
    </Turned>
  );
}

/** Joins the ends of every underground belt. */
function tunnels(buildings: Building[]): { from: Building; to: Building }[] {
  return buildings
    .filter(({ kind }) => kind === 'underground-in')
    .flatMap((from) => {
      const [dx, dy] = STEPS[from.heading];
      for (let step = 1; step <= 5; step++) {
        const to = buildings.find(
          ({ kind, heading, x, y }) => kind === 'underground-out' && heading === from.heading && x === from.x + dx * step && y === from.y + dy * step,
        );
        if (to) return [{ from, to }];
      }
      return [];
    });
}

function Shape({ building }: { building: Building }) {
  const { kind, x, y, width, height } = building;
  switch (kind) {
    case 'belt':
    case 'underground-in':
    case 'underground-out':
      return <Belt building={building} />;
    case 'splitter':
      return <Splitter building={building} />;
    case 'inserter':
      return <Inserter building={building} />;
    case 'pole':
      return (
        <g transform={`translate(${x + 0.5} ${y + 0.5})`}>
          <circle r={0.24} className={styles.pole} />
          <circle r={0.09} fill={SPLITTER} />
        </g>
      );
    case 'machine':
      return <rect x={x + 0.06} y={y + 0.06} width={width - 0.12} height={height - 0.12} rx={0.12} className={styles.machine} />;
  }
}

/** Middle of an item: the middle of the belt, or of one of its sides. */
function placeOf({ at: [x, y], lane }: CarriedItem, buildings: Building[]): [number, number] {
  const heading = buildings.find((building) => building.x === x && building.y === y)?.heading ?? 'n';
  const [dx, dy] = STEPS[heading];
  const aside = lane === undefined ? 0 : lane === 'left' ? -0.24 : 0.24;
  return [x + 0.5 - dy * aside, y + 0.5 + dx * aside];
}

/** The arrangement seen from above, tile by tile. */
export function LayoutDrawing({ layout }: { layout: GuideLayout }) {
  const index = useGameIndex();
  const buildings = buildingsOf(layout);
  const { width, height } = sizeOf(buildings);
  const tile = tileOf(width);
  const icon = (key: string, x: number, y: number, size: number, content: React.ReactNode) => (
    <span key={key} className={styles.onTile} style={{ left: x * tile, top: y * tile, width: size, height: size }}>
      {content}
    </span>
  );
  return (
    <div className={styles.drawing}>
      <div className={styles.tiles} style={{ width: width * tile, height: height * tile, backgroundSize: `${tile}px ${tile}px` }}>
        <svg viewBox={`0 0 ${width} ${height}`} width={width * tile} height={height * tile} role="img" aria-label={`Rysunek układu: ${layout.name}`}>
          {buildings.map((building) => (
            <Shape key={`${building.kind}-${building.x}-${building.y}`} building={building} />
          ))}
          {tunnels(buildings).map(({ from, to }) => (
            <path key={`${from.x}-${from.y}`} d={`M${from.x + 0.5} ${from.y + 0.5}L${to.x + 0.5} ${to.y + 0.5}`} className={styles.tunnel} />
          ))}
        </svg>
        {buildings.map(({ kind, name, x, y, width: side, recipeId }) => {
          if (kind !== 'machine') return null;
          const size = Math.min(34, side * tile * 0.7);
          const picture = recipeId && index.recipes.has(recipeId) ? <RecipeIcon id={recipeId} size={size} /> : <MachineIcon id={name} size={size} />;
          return icon(`${x}-${y}`, x + side / 2, y + side / 2, size, picture);
        })}
        {layout.splitters?.map(({ at: [x, y], filter, outputPriority }) => {
          // Filters are used on splitters that face east.
          return filter && icon(`filter-${x}-${y}`, x + 0.5, y + (outputPriority === 'left' ? 0.5 : 1.5), 20, <ItemIcon id={filter} size={20} />);
        })}
        {layout.items?.map((item) => {
          const [x, y] = placeOf(item, buildings);
          const size = Math.round(tile * (item.lane ? 0.52 : 0.78));
          return icon(`${item.at.join('-')}-${item.itemId}`, x, y, size, <ItemIcon id={item.itemId} size={size} />);
        })}
      </div>
    </div>
  );
}
