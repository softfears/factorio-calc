import type { BlueprintBook } from '../../types/blueprint';
import { plural } from '../../utils/format';
import styles from './blueprints.module.css';

/** The parts as they lie next to each other on the map of the game. */
function PartMap({ parts }: { parts: BlueprintBook['parts'] }) {
  return (
    <figure className={styles.partMap}>
      <ol aria-label="Mapka części">
        {parts.map(({ column, row }, index) => (
          <li key={index} style={{ gridColumn: column + 1, gridRow: row + 1 }}>
            {index + 1}
          </li>
        ))}
      </ol>
      <figcaption>Tak części leżą obok siebie na mapie gry</figcaption>
    </figure>
  );
}

/** How to put a factory together from the parts in a blueprint book. */
export function BookGuide({ book: { parts, size }, what = 'fabryka', nested = false }: { book: BlueprintBook; nested?: boolean; what?: 'fabryka' | 'elektrownia' }) {
  return (
    <div className={styles.guide}>
      <PartMap parts={parts} />
      <div>
        <p>
          Factorio stawia budynki tylko na terenie, który widzisz, a ta {what} jest na to za duża. Dlatego jest pocięta jak
          puzzle na {parts.length} {plural(parts.length, 'kwadrat', 'kwadraty', 'kwadratów')} po {size} × {size} pól.
        </p>
        <ol>
          <li>Kliknij „{nested ? 'Kopiuj fabrykę i elektrownię' : 'Kopiuj książkę blueprintów'}”.</li>
          <li>
            W Factorio kliknij na pasku skrótów u dołu ekranu „Zaimportuj kod” (Import string), wklej i zatwierdź. Dostaniesz
            książkę schematów (Blueprint book). {nested ? 'Otwórz w niej pierwszą książkę z częściami fabryki i weź ją do ręki.' : 'Weź ją do ręki.'}
          </li>
          <li>
            Najedź na miejsce, gdzie ma stać lewa górna część, i kliknij. Wklei się <strong>część 1</strong>.
          </li>
          <li>
            Przytrzymaj <kbd>Shift</kbd> i przekręć kółko myszy, a w ręce pojawi się następna część. Kliknij obok poprzedniej, w
            miejscu z mapki. Nazwa każdej części mówi, gdzie ją wkleić, na przykład „2 z {parts.length}: wklej na prawo od części 1”.
          </li>
          <li>Powtarzaj do części {parts.length}. Taśmy, rury i słupy na stykach połączą się same.</li>
        </ol>
        <p>
          Nie musisz celować co do pola, bo części przeskakują o cały kwadrat i zawsze trafiają równo. Jeśli kawałek się nie wkleja, teren
          jest zasłonięty: podejdź bliżej albo postaw radar. Na drzewa i skały wklejaj z wciśniętym <kbd>Shift</kbd>.
        </p>
      </div>
    </div>
  );
}
