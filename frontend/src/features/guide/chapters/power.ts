import { Zap } from 'lucide-react';
import { isModern, isOld, isSpaceAge, type Chapter } from '../guideTypes';

export const power: Chapter = {
  id: 'prad',
  title: 'Prąd i elektrownie',
  icon: Zap,
  summary: 'Brak prądu zwalnia wszystko naraz i trudno go zauważyć. Buduj elektrownię z zapasem i zawsze przed fabryką.',
  parts: [
    {
      id: 'ktora',
      title: 'Którą elektrownię wybrać',
      blocks: [{ kind: 'game', table: 'power' }, { kind: 'link', route: 'power', text: 'Zaprojektuj elektrownię i skopiuj ją do gry' }],
    },
    {
      id: 'para',
      title: 'Silniki parowe',
      isFor: isModern,
      blocks: [
        {
          kind: 'list',
          items: [
            'Jeden kocioł zasila 2 silniki, razem 1,8 MW.',
            'Jedna pompa (Offshore pump) wystarcza na 200 kotłów i 400 silników. Ogranicza Cię więc węgiel, a nie woda.',
            'Żółta taśma węgla, 15 na sekundę, utrzyma 33 kotły.',
            'Podajniki przy kotłach daj na paliwo (Burner inserter). Zwykłe staną, gdy prąd zaniknie, i elektrownia już nie ruszy.',
          ],
        },
      ],
      sources: ['power'],
    },
    {
      id: 'para-1',
      title: 'Silniki parowe',
      isFor: isOld,
      blocks: [
        {
          kind: 'list',
          items: [
            'Na jedną pompę (Offshore pump) przypada 20 kotłów i 40 silników. To 36 MW.',
            'Żółta taśma węgla, 15 na sekundę, utrzyma 33 kotły.',
            'Podajniki przy kotłach daj na paliwo (Burner inserter). Zwykłe staną, gdy prąd zaniknie, i elektrownia już nie ruszy.',
          ],
        },
      ],
      sources: ['power'],
    },
    {
      id: 'slonce',
      title: 'Panele słoneczne',
      blocks: [
        {
          kind: 'list',
          items: [
            'Panel na Nauvis daje średnio 42 kW, choć w dzień pokazuje 60 kW. Na 1 MW trzeba 24 paneli i 20 akumulatorów.',
            'Proporcja na Nauvis to 25 paneli na 21 akumulatorów.',
            'Nic nie zużywają i nie zanieczyszczają, więc gniazda się o nich nie dowiedzą. Zajmują za to bardzo dużo miejsca. Najlepiej stawiają je roboty.',
          ],
        },
      ],
      sources: ['power'],
    },
    {
      id: 'atom',
      title: 'Elektrownia jądrowa',
      blocks: [
        {
          kind: 'steps',
          steps: [
            { term: 'Kop uran', text: 'Wiertnica na uranie potrzebuje kwasu siarkowego, podłączonego rurą.' },
            { term: 'Przerób rudę w wirówkach', text: 'Tylko 7 na 1000 prób daje jasny uran 235. Reszta to uran 238. Ruszaj, gdy uzbierasz kilkadziesiąt sztuk, żeby starczyło na zapas ogniw.' },
            { term: 'Zrób ogniwa paliwowe', text: 'Jeden uran 235 to 10 ogniw. Jedno pali się w reaktorze 200 sekund.' },
            { term: 'Postaw reaktory blisko siebie', text: 'Każdy sąsiad stykający się całym bokiem dodaje 100% ciepła bez dodatkowego paliwa. Dlatego najlepiej stawiać je po dwa w rzędzie.' },
          ],
        },
        {
          kind: 'table',
          head: ['Reaktory', 'Wymienniki ciepła', 'Turbiny', 'Moc'],
          rows: [
            ['1', '4', '7', '40 MW'],
            ['2 obok siebie', '16', '28', '160 MW'],
            ['4 w kwadracie', '48', '83', '480 MW'],
            ['6 (2 × 3)', '80', '138', '800 MW'],
          ],
        },
        {
          kind: 'list',
          items: [
            'Reaktor pali ogniwo także wtedy, gdy prąd nie jest potrzebny. Zbiorniki na parę przechowają nadmiar.',
            'Rury cieplne trzymaj krótkie. Im dalej od reaktora, tym chłodniejsze, a wymiennik potrzebuje 500 stopni.',
            'Wzbogacanie Kovarex zamienia uran 238 w 235. Na start potrzebuje 40 sztuk uranu 235, które potem w całości wracają.',
          ],
        },
        { kind: 'recipes', ids: ['uranium-processing', 'uranium-fuel-cell', 'kovarex-enrichment-process'] },
      ],
      sources: ['nuclear'],
    },
    {
      id: 'inne-planety',
      title: 'Prąd na innych planetach',
      isFor: isSpaceAge,
      blocks: [
        {
          kind: 'terms',
          terms: [
            { term: 'Vulcanus', text: 'Słońce świeci cztery razy mocniej niż na Nauvis. Do tego para prosto z kwasu siarkowego i kalcytu. Bez zbadanych turbin podłącz ją do silników parowych.' },
            { term: 'Fulgora', text: 'W nocy biją pioruny. Łapią je piorunochrony i kolektory, a akumulatory przechowują prąd na dzień.' },
            { term: 'Gleba', text: 'Wieże grzewcze (Heating tower) spalają to, co i tak by zgniło.' },
            { term: 'Aquilo', text: 'Prawie nie ma słońca. Na start wieże grzewcze albo reaktor, potem fuzja.' },
            { term: 'Platforma', text: 'Panele, a im dalej od słońca, tym częściej reaktor. Słupów nie potrzeba, cała platforma jest pod prądem.' },
          ],
        },
      ],
      sources: ['vulcanus', 'fulgora', 'gleba', 'aquilo', 'platform'],
    },
    {
      id: 'slupy',
      title: 'Słupy',
      blocks: [
        { kind: 'game', table: 'poles' },
        { kind: 'text', text: 'Średnie słupy pasują do większości fabryk. Duże prowadzą tylko linie na odległość, a stacje sprawdzają się tam, gdzie nie ma miejsca na wiele małych.' },
      ],
    },
    {
      id: 'braki',
      title: 'Gdy brakuje prądu',
      blocks: [
        {
          kind: 'list',
          items: [
            'Kliknij słup. Jeśli pasek zadowolenia (Satisfaction) nie jest pełny, prądu jest za mało i wszystko zwalnia.',
            'Najczęstszy powód to pusty węgiel w kotłach, dopiero potem za mało silników.',
            'Gdy zanik prądu zatrzymał kopalnię węgla, wrzuć paliwo do kotłów ręcznie. Fabryka ruszy sama.',
            'Moduły prędkości mocno podnoszą pobór. Przed ich włożeniem dobuduj elektrownię.',
            'Wieżyczki laserowe biorą prąd zrywami. Akumulatory przetrzymają atak.',
          ],
        },
      ],
    },
  ],
};
