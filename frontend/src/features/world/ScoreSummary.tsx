import { Meter } from '../../components/Meter';
import type { Mark, Subject } from '../../types/world';
import styles from './world.module.css';

const SUBJECTS: Record<Subject, { name: string; hint: string }> = {
  SUPPLY: { name: 'Dostawy', hint: 'ile czasu maszyny nie czekały na składniki' },
  POWER: { name: 'Energia', hint: 'ile czasu nie brakowało im prądu' },
  SCIENCE: { name: 'Nauka', hint: 'ile czasu pracowały laboratoria' },
  ORE: { name: 'Złoża', hint: 'na jak długo starczy rudy; 100 to 10 godzin lub więcej' },
  ORDER: { name: 'Porządek', hint: 'ile maszyn ma recepturę, paliwo i rudę pod sobą' },
};

function verdict(score: number): string {
  if (score >= 85) return 'Fabryka działa bardzo dobrze';
  if (score >= 65) return 'Fabryka działa dobrze, ale coś ją hamuje';
  if (score >= 40) return 'Fabryka działa na pół gwizdka';
  return 'Większość fabryki stoi';
}

/** The score with the marks it is made of. */
export function ScoreSummary({ score, marks }: { score?: number; marks: Mark[] }) {
  if (score === undefined) return <p className={styles.muted}>Nie ma tu maszyn, które można ocenić.</p>;
  return (
    <div className={styles.score}>
      <div>
        <div className={styles.total}>
          {score}
          <span>/100</span>
        </div>
        <p>{verdict(score)}</p>
      </div>
      <div>
        <ul className={styles.marks}>
          {marks.map(({ subject, value }) => (
            <li key={subject}>
              <span>{SUBJECTS[subject].name}</span>
              <Meter share={value / 100} label={SUBJECTS[subject].name} />
              <strong>{value}</strong>
              <span className={styles.muted}>{SUBJECTS[subject].hint}</span>
            </li>
          ))}
        </ul>
        <details className={styles.explanation}>
          <summary>Jak liczona jest ocena</summary>
          <p>
            Ocena to średnia geometryczna tych liczb z wagami:{' '}
            {marks.map(({ subject, weight }) => `${SUBJECTS[subject].name.toLowerCase()} ${weight}`).join(', ')}. Przy takiej średniej jedna bardzo słaba
            liczba mocno obniża całość, a ocena nigdy nie przekracza dwukrotności energii, bo bez prądu nie działa nic. Maszyny z pełnym wyjściem nie obniżają oceny: czekają, aż
            ktoś zużyje ich produkt.
          </p>
        </details>
      </div>
    </div>
  );
}
