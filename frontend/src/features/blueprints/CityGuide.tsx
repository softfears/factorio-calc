import styles from './blueprints.module.css';

/** What the player has to do before the trains of a city run by themselves. */
export function CityGuide() {
  return (
    <details className={styles.cityGuide} open>
      <summary>Jak uruchomić miasto z pociągami</summary>
      <ol>
        <li>Wklej całe miasto i poczekaj, aż stanie do końca, razem z torami i pociągami. Najszybciej zrobią to roboty budowlane.</li>
        <li>
          Doprowadź surowce i węgiel do bloków u góry i podłącz prąd do dużych słupów. Woda i ropa wchodzą rurami, w te same bloki.
        </li>
        <li>
          Włóż do każdej lokomotywy trochę węgla, jeśli nie zrobiły tego roboty. Później lokomotywy tankują same na stacji „Tankowanie”.
        </li>
        <li>Pociągi mają już ustawiony rozkład jazdy i ruszą same, gdy zbiorą pełny ładunek. Jeśli któryś stoi mimo pełnych wagonów, kliknij go i włącz tryb automatyczny.</li>
      </ol>
      <p>
        Brakuje czegoś? Skopiuj w grze cały blok razem z ulicami i wklej go obok, skrzyżowanie na skrzyżowanie. Stacje mają już takie same nazwy, więc pociągi zaczną tam jeździć bez zmian w rozkładach.
      </p>
    </details>
  );
}
