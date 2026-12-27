import { CircleAlert, CircleCheck, Info, TriangleAlert } from 'lucide-react';
import type { ReactNode } from 'react';
import { Button } from '../../components/Button';
import { ItemIcon, RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { routeHref } from '../../hooks/useRoute';
import { useProjectStore } from '../../stores/projectStore';
import type { CalculationResult } from '../../types/calculation';
import { beltTiers } from '../../utils/belts';
import { cx } from '../../utils/classNames';
import { formatInteger, formatPercent, formatRate, plural } from '../../utils/format';
import styles from './dashboard.module.css';
import { linesLabel } from './FactoryFlow';
import { issuesOf, type Issue, type IssueKind } from './issues';
import { LinkRow, ShortList } from './LinkRow';

const ICONS = { CRITICAL: CircleAlert, WARNING: TriangleAlert, INFO: Info };

/** What is wrong and what to do about it, in plain words. */
const ADVICE: Record<IssueKind, { title: (count: number) => string; text: string }> = {
  INSERTERS: {
    title: (n) => `Podajniki nie zmieszczą się przy maszynach (${n} ${plural(n, 'etap', 'etapy', 'etapów')})`,
    text: 'Wokół maszyny jest za mało miejsca na tyle podajników, ile trzeba. Wybierz szybszy podajnik albo zbadaj wyższą pojemność.',
  },
  LOOP_BROKEN: {
    title: () => 'Pętla produkcji nie utrzyma się sama',
    text: 'Receptury zużywają w kółko więcej, niż oddają. Dowoź brakujący przedmiot albo wybierz dla niego inną recepturę.',
  },
  SURPLUS: {
    title: () => 'Zostaje produkt, którego nikt nie zużywa',
    text: 'Gdy zapełni wyjście maszyny, zatrzyma produkcję. Odbieraj go albo wykorzystaj w innej recepturze.',
  },
  BELTS: {
    title: (n) => `Jedna taśma nie wystarczy dla ${n} ${n === 1 ? 'przedmiotu' : 'przedmiotów'}`,
    text: 'Zbuduj obok siebie podaną liczbę taśm albo użyj szybszych.',
  },
  PIPES: {
    title: (n) => `Jeden rurociąg nie wystarczy dla ${n} cieczy`,
    text: 'Poprowadź podaną liczbę osobnych rurociągów.',
  },
  LOOP_START: {
    title: () => 'Produkcja potrzebuje zapasu na start',
    text: 'Te przedmioty powstają z siebie nawzajem. Pierwszą partię włóż do maszyn ręcznie, potem pętla działa sama.',
  },
  NO_RESERVE: {
    title: (n) => `${n} ${plural(n, 'etap pracuje', 'etapy pracują', 'etapów pracuje')} bez zapasu`,
    text: 'Wyliczone maszyny wystarczą, ale każdy przestój od razu zmniejszy produkcję. Dla zapasu dostaw po jednej maszynie.',
  },
};

/** Moves the whole plan to the next belt tier. The backend then counts the lines anew. */
function FasterBelt() {
  const { dataset } = useGameIndex();
  const logistics = useProjectStore((state) => state.plan.logistics);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const isDrawn = useProjectStore((state) => (state.layout?.nodes.length ?? 0) > 0);
  const belts = beltTiers(dataset.belts);
  const current = Math.max(0, belts.findIndex((belt) => belt.id === logistics.beltId));
  const faster = belts[current + 1];
  if (!faster) return null;
  return (
    <>
      <Button onClick={() => updatePlan({ logistics: { ...logistics, beltId: faster.id } })}>Użyj {faster.name}</Button>
      {isDrawn && <p>To zmienia obliczenia i nowe fabryki. Taśmy na gotowym schemacie zmienisz w podsumowaniu planera.</p>}
    </>
  );
}

function IssueItem({ issue, result }: { issue: Issue; result: CalculationResult }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const { kind, severity, elements } = issue;
  const { title, text } = ADVICE[kind];
  const Icon = ICONS[severity];
  const concernsSteps = kind === 'INSERTERS' || kind === 'NO_RESERVE';

  const valueOf = (id: string, load: number): ReactNode => {
    if (kind === 'NO_RESERVE') return formatPercent(load);
    if (kind === 'INSERTERS') {
      const inserters = result.steps.find((step) => step.recipeId === id)?.inserters;
      const count = inserters ? inserters.inputPerMachine + inserters.outputPerMachine : 0;
      return `${formatInteger(count)} na maszynę`;
    }
    const item = result.items.find((balance) => balance.itemId === id);
    if (!item) return null;
    if (kind === 'SURPLUS') return formatRate(item.surplus, unitOf(id));
    if (kind === 'LOOP_BROKEN') return formatRate(item.imported, unitOf(id));
    return kind === 'LOOP_START' ? null : linesLabel(item);
  };

  return (
    <li>
      <details className={cx(styles.issue, styles[severity.toLowerCase()])} open={severity === 'CRITICAL'}>
        <summary>
          <Icon size={18} aria-hidden />
          {title(elements.length)}
        </summary>
        <div className={styles.issueBody}>
          <p>{text}</p>
          {kind === 'BELTS' && <FasterBelt />}
          {kind === 'INSERTERS' && (
            <a className={styles.link} href={routeHref('settings')}>
              Zmień podajnik w Ustawieniach
            </a>
          )}
          <ShortList limit={5}>
            {elements.map(({ id, load }) => (
              <LinkRow
                key={id}
                href={concernsSteps ? routeHref('calculator', id) : routeHref('resources', id)}
                icon={concernsSteps ? <RecipeIcon id={id} /> : <ItemIcon id={id} />}
                name={concernsSteps ? index.recipeName(id) : index.itemName(id)}
                value={valueOf(id, load)}
              />
            ))}
          </ShortList>
        </div>
      </details>
    </li>
  );
}

export function IssueList({ result }: { result: CalculationResult }) {
  const issues = issuesOf(result);
  const isFine = issues.every((issue) => issue.severity === 'INFO');
  return (
    <ul className={styles.issues}>
      {isFine && (
        <li className={styles.fine}>
          <CircleCheck size={18} aria-hidden />
          Plan da się zbudować bez przeszkód.
        </li>
      )}
      {issues.map((issue) => (
        <IssueItem key={issue.kind} issue={issue} result={result} />
      ))}
    </ul>
  );
}
