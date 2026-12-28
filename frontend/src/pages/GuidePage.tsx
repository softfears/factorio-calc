import { Section } from '../components/Section';
import table from '../components/table.module.css';
import { BUS_STEPS, LAYOUTS, PLANETS, PRACTICES, ratiosFor, ROBOTS, SOURCES, type SourceId } from '../features/guide/guideContent';
import { FACTORY_NOTES, START_TIPS } from '../features/planner/startUp';
import styles from '../features/guide/guide.module.css';
import { useGameIndex } from '../hooks/useGameData';
import { routeHref } from '../hooks/useRoute';
import page from './page.module.css';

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

/** How factories are usually built, with a way to try it in the planner. */
export function GuidePage() {
  const { dataset } = useGameIndex();
  return (
    <div className={page.page}>
      <div className={styles.guide}>
        <Section title="Który układ wybrać">
          <p className={page.lead}>
            Nie ma jednego najlepszego układu. Dla większości graczy najlepiej działa main bus aż do rakiety, a potem bloki połączone
            pociągami.
          </p>
          <div className={styles.scroll}>
            <table className={table.table}>
              <thead>
                <tr>
                  <th>Układ</th>
                  <th>Kiedy</th>
                  <th>Zalety</th>
                  <th>Wady</th>
                </tr>
              </thead>
              <tbody>
                {LAYOUTS.map(({ name, when, gain, cost }) => (
                  <tr key={name}>
                    <th scope="row">{name}</th>
                    <td>{when}</td>
                    <td>{gain}</td>
                    <td>{cost}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Sources ids={['patterns', 'blocks', 'bus']} />
        </Section>

        <Section title="Main bus krok po kroku">
          <ol className={styles.steps}>
            {BUS_STEPS.map(({ title, text }) => (
              <li key={title}>
                <b>{title}</b>
                <p>{text}</p>
              </li>
            ))}
          </ol>
          <a className={styles.action} href={routeHref('planner', 'schemat')}>
            Narysuj main bus dla swojej fabryki
          </a>
          <Sources ids={['bus', 'lanes']} />
        </Section>

        <Section title="Ile trwa rozruch fabryki">
          <p className={page.lead}>
            Świeżo wklejona fabryka nie pracuje od razu na 100%. Najpierw muszą się zapełnić taśmy i zapasy w maszynach. Czasy pochodzą z prób
            w Factorio 2.1.28, w których wszystkie wejścia od początku dostawały pełną ilość surowców. Fabryki z dwoma pakietami rozpędzały się w około 40 minut.
          </p>
          <dl className={styles.planets}>
            {Object.values(FACTORY_NOTES).map(({ name, start, reason }) => (
              <div key={name}>
                <dt>{name}</dt>
                <dd>
                  {start} {reason}
                </dd>
              </div>
            ))}
          </dl>
          <ul className={styles.practices}>
            {START_TIPS.map((tip) => (
              <li key={tip}>{tip}</li>
            ))}
          </ul>
        </Section>

        <Section title="Sieć logistyczna i roboty">
          <ol className={styles.steps}>
            {ROBOTS.map(({ title, text }) => (
              <li key={title}>
                <b>{title}</b>
                <p>{text}</p>
              </li>
            ))}
          </ol>
          <Sources ids={['roboport', 'logistics', 'construction']} />
        </Section>

        <Section title="Zasady na każdą fabrykę">
          <ul className={styles.practices}>
            {PRACTICES.map((practice) => (
              <li key={practice}>{practice}</li>
            ))}
          </ul>
          <Sources ids={['patterns', 'blocks', 'grid', 'beacon', 'quickStart']} />
        </Section>

        <Section title="Sprawdzone proporcje">
          <p className={page.lead}>
            Dla maszyn tego samego poziomu, bez modułów. Przy modułach, beaconach i innych poziomach maszyn licz w kalkulatorze.
          </p>
          <dl className={styles.ratios}>
            {ratiosFor(dataset.gameVersion).map(({ name, value, note }) => (
              <div key={name}>
                <dt>
                  {name}
                  {note && <small>{note}</small>}
                </dt>
                <dd>{value}</dd>
              </div>
            ))}
          </dl>
          <Sources ids={['ratios', 'power']} />
        </Section>

        {dataset.variant === 'SPACE_AGE' && (
          <Section title="Inne planety">
            <dl className={styles.planets}>
              {PLANETS.map(({ name, text, sources }) => (
                <div key={name}>
                  <dt>{name}</dt>
                  <dd>
                    {text}
                    <Sources ids={sources} />
                  </dd>
                </div>
              ))}
            </dl>
          </Section>
        )}
      </div>
    </div>
  );
}
