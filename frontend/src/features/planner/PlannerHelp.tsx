import styles from './planner.module.css';

const GESTURES = [
  ['Połącz', 'przeciągnij od złącza do złącza z tym samym przedmiotem'],
  ['Dodaj', 'przycisk Dodaj stawia kolejną fabrykę z wybranymi pakietami, dwuklik otwiera katalog'],
  ['Dołóż kolejny etap', 'upuść połączenie na pustym miejscu'],
  ['Zmień liczbę', 'kliknij ją na maszynach. Wpisana wartość zostaje zablokowana'],
  ['Dopasuj ilości', 'pojawia się, gdy po ręcznych zmianach albo wklejeniu czegoś brakuje. Nowa fabryka ma dobrane ilości od razu'],
  ['Uzupełnij składniki', 'klawisz A dobudowuje produkcję aż do surowców'],
  ['Kopiuj i wklej', 'Ctrl+C, Ctrl+X i Ctrl+V, także między projektami'],
  ['Dodaj blueprint', 'skopiuj go w Factorio (Eksportuj do tekstu) i wklej tu Ctrl+V albo upuść na schemat'],
  ['Przenieś do gry', 'pokazuje prawdziwy układ na siatce gry i daje blueprint z maszynami, taśmami, rurami i słupami'],
  ['Edytuj', 'kliknij maszyny lub linię przepływu, prawy przycisk otwiera menu'],
  ['Zaznacz kilka', 'Shift i przeciągnięcie albo Ctrl i kliknięcie'],
  ['Usuń', 'klawisz Delete'],
] as const;

/** How to work with the canvas. */
export function PlannerHelp() {
  return (
    <details className={styles.help} open>
      <summary>Obsługa schematu</summary>
      <dl>
        {GESTURES.map(([action, gesture]) => (
          <div key={action}>
            <dt>{action}</dt>
            <dd>{gesture}</dd>
          </div>
        ))}
      </dl>
    </details>
  );
}
