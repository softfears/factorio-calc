import { worldApi } from '../../services/api';
import styles from './world.module.css';

const SERIES = ['2.1', '2.0', '1.1'];

/** How to read a world with the player's own game, which has all its mods. */
export function ExportModHelp() {
  return (
    <ol className={styles.instructions}>
      <li>
        Pobierz mod dla swojej wersji gry:{' '}
        {SERIES.map((series, position) => (
          <span key={series}>
            {position > 0 && ', '}
            <a href={worldApi.exportModUrl(series)} download>
              {series}
            </a>
          </span>
        ))}
        . Nie rozpakowuj go.
      </li>
      <li>
        Włóż plik do folderu <code>mods</code> gry. Na Windowsie to <code>%APPDATA%\Factorio\mods</code>.
      </li>
      <li>Wczytaj swój świat i graj 10 minut. Gra napisze na czacie, że skończyła.</li>
      <li>
        Wgraj tutaj plik <code>world.json</code> z folderu <code>%APPDATA%\Factorio\script-output\factory-planner</code>.
      </li>
      <li>Usuń mod, jeśli nie chcesz wracać do oceny. Niczego nie zmienia w świecie.</li>
    </ol>
  );
}
