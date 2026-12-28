import { FACTORY_NOTES, START_TIPS, type FactoryType } from './startUp';
import styles from './planner.module.css';

/** What to expect of the chosen type of factory, above all how long it takes to reach its full rate. */
export function FactoryNotes({ type }: { type: FactoryType }) {
  const { name, when, drawback, start, reason } = FACTORY_NOTES[type];
  return (
    <section className={styles.factoryNotes} aria-label={`Co warto wiedzieć: ${name}`}>
      <h4>Co warto wiedzieć: {name}</h4>
      <dl>
        <div>
          <dt>Kiedy wybrać</dt>
          <dd>{when}</dd>
        </div>
        <div>
          <dt>Wada</dt>
          <dd>{drawback}</dd>
        </div>
        <div>
          <dt>Ile trwa rozruch</dt>
          <dd>
            {start} {reason}
          </dd>
        </div>
      </dl>
      <StartTips />
    </section>
  );
}

function StartTips() {
  return (
    <details>
      <summary>Co robić w czasie rozruchu</summary>
      <ul>
        {START_TIPS.map((tip) => (
          <li key={tip}>{tip}</li>
        ))}
      </ul>
    </details>
  );
}
