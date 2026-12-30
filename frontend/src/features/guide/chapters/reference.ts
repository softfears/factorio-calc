import { BookA, Scale3d, Wrench } from 'lucide-react';
import { isModern, isOld, type Chapter, type Part } from '../guideTypes';

const ratios = (id: string, isFor: Part['isFor'], steam: string): Part => ({
  id,
  title: 'Proporcje',
  isFor,
  blocks: [
    { kind: 'text', text: 'Dla maszyn tego samego poziomu, bez modułów. Przy modułach, beaconach i innych poziomach maszyn licz w kalkulatorze.' },
    {
      kind: 'pairs',
      pairs: [
        { name: 'Kabel miedziany : zielone układy', value: '3 : 2' },
        { name: 'Koła zębate : czerwona nauka', value: '1 : 10' },
        { name: 'Piece żelaza : piece stali', value: '1 : 1' },
        { name: 'Kamienne piece na pełną żółtą taśmę płyt', value: '48', note: 'Stalowych lub elektrycznych wystarczą 24.' },
        { name: 'Elektryczne wiertnice na pełną żółtą taśmę rudy', value: '30', note: 'Bez badań wydobycia i modułów.' },
        { name: 'Rafinerie : kraking ciężkiego : kraking lekkiego oleju', value: '20 : 5 : 17', note: 'Zaawansowana przeróbka, wszystko na gaz.' },
        {
          name: 'Nauka: czerwona, zielona, wojskowa, niebieska, fioletowa, żółta',
          value: '5 : 6 : 5 : 12 : 7 : 7',
          note: 'Tyle maszyn na równą liczbę każdego pakietu.',
        },
        { name: 'Pompa : kotły : silniki parowe', value: steam },
        { name: 'Panele słoneczne : akumulatory', value: '25 : 21', note: 'Na Nauvis.' },
        { name: 'Reaktory : wymienniki : turbiny', value: '4 : 48 : 83', note: 'Cztery reaktory w kwadracie.' },
      ],
    },
    { kind: 'link', route: 'calculator', text: 'Policz dokładnie w kalkulatorze' },
  ],
  sources: ['ratios', 'power', 'nuclear'],
});

export const numbers: Chapter = {
  id: 'proporcje',
  title: 'Sprawdzone proporcje',
  icon: Scale3d,
  summary: 'Ile maszyn jednego rodzaju obsłuży drugie, bez liczenia od nowa.',
  parts: [ratios('lista', isModern, '1 : 200 : 400'), ratios('lista-1', isOld, '1 : 20 : 40')],
};

export const trouble: Chapter = {
  id: 'co-nie-dziala',
  title: 'Fabryka stoi, co robić',
  icon: Wrench,
  summary: 'Najczęstsze przyczyny i jak je rozpoznać. Szukaj zawsze od końca: od maszyny, która czeka, do miejsca, w którym materiał się kończy.',
  parts: [
    {
      id: 'kolejnosc',
      title: 'Od czego zacząć',
      blocks: [
        {
          kind: 'steps',
          steps: [
            { term: 'Sprawdź prąd', text: 'Kliknij dowolny słup. Jeśli brakuje prądu, reszta diagnozy nie ma sensu.' },
            { term: 'Najedź na maszynę, która stoi', text: 'Napis po prawej mówi, czego brakuje albo że wyjście jest pełne.' },
            { term: 'Idź za brakującym składnikiem', text: 'Po taśmie w górę, aż do pierwszej maszyny, która pracuje bez przerwy. To ona jest wąskim gardłem.' },
            { term: 'Zajrzyj w statystyki (P)', text: 'Jeśli zużycie płyt równa się produkcji, brakuje płyt, a nie maszyn na końcu.' },
          ],
        },
        { kind: 'link', route: 'world', text: 'Wgraj zapis gry, a program znajdzie przyczyny' },
      ],
    },
    {
      id: 'objawy',
      title: 'Objaw, przyczyna, lekarstwo',
      blocks: [
        {
          kind: 'table',
          head: ['Co widzisz', 'Najczęstsza przyczyna', 'Co zrobić'],
          rows: [
            ['Ostatnie piece w linii stoją bez rudy', 'Ruda leży tylko na jednym pasie taśmy', 'Postaw wiertnice po obu stronach taśmy albo doprowadź drugą taśmę'],
            ['Wszystko pracuje, ale wolno', 'Za mało prądu', 'Dołóż silniki i sprawdź węgiel w kotłach'],
            ['Rafineria stoi, choć ropa jest', 'Jeden z olejów nie ma gdzie płynąć', 'Dodaj kraking albo odbiorcę tego oleju'],
            ['Maszyna ma składniki, ale stoi', 'Pełne wyjście', 'Sprawdź podajnik i taśmę za maszyną'],
            ['Na taśmie leży coś, czego nikt nie bierze', 'Przypadkowo wrzucony przedmiot', 'Zbierz go klawiszem F, a w tym miejscu postaw filtr'],
            ['Laboratoria stoją, choć pakiety są', 'Brakuje jednego rodzaju', 'Najedź na laboratorium i sprawdź, którego nie ma'],
            ['Koniec main busa jest pusty', 'Płyt jest za mało na wejściu', 'Dołóż linię pieców albo dosyp materiał w połowie'],
            ['Świeża fabryka stoi w połowie', 'Taśmy i zapasy dopiero się zapełniają', 'Poczekaj. Pełne tempo przychodzi po godzinie lub dwóch'],
            ['Pociągi stoją i na siebie czekają', 'Zwykły sygnał przed skrzyżowaniem', 'Wymień go na łańcuchowy i zostaw za skrzyżowaniem miejsce na cały pociąg'],
            ['Podajnik nie nadąża', 'Bierze z taśmy, a to wolniejsze', 'Daj szybszy podajnik albo drugi obok'],
          ],
        },
      ],
    },
    {
      id: 'nigdy-pelna',
      title: 'Dlaczego dobudowanie maszyn nie pomaga',
      blocks: [
        {
          kind: 'text',
          text: 'Maszyna zamienia to, co dostanie. Jeśli do dziesięciu maszyn dojeżdża materiał dla sześciu, to z dwudziestu dalej pracuje sześć. Zawsze najpierw powiększ to, czego brakuje na początku, a potem idź w stronę wyrobu.',
        },
      ],
    },
  ],
};

export const glossary: Chapter = {
  id: 'slowniczek',
  title: 'Słowniczek',
  icon: BookA,
  summary: 'Słowa, których używają gracze i ten program.',
  parts: [
    {
      id: 'slowa',
      title: 'Słowa',
      blocks: [
        {
          kind: 'terms',
          terms: [
            { term: 'Balanser', text: 'Układ rozdzielaczy, który wyrównuje kilka taśm.' },
            { term: 'Beacon', text: 'Budynek, który wysyła działanie modułów do maszyn dookoła.' },
            { term: 'Blueprint', text: 'Zapisany plan budynków. Można go wkleić w innym miejscu albo wysłać komuś jako tekst.' },
            { term: 'Chunk', text: 'Kwadrat mapy 32×32 pola.' },
            { term: 'Duch (ghost)', text: 'Przezroczysty budynek, który czeka, aż postawisz go Ty albo robot.' },
            { term: 'Kraking', text: 'Zamiana cięższego oleju w lżejszy, a lżejszego w gaz.' },
            { term: 'Main bus', text: 'Szeroki pas równoległych taśm, z których biorą wszystkie bloki.' },
            { term: 'Mall, sklepik', text: 'Zestaw maszyn, które robią do skrzyń części do budowania: taśmy, podajniki, słupy.' },
            { term: 'Pas (lane)', text: 'Połowa taśmy, lewa albo prawa.' },
            { term: 'Podajnik (inserter)', text: 'Ramię, które przekłada rzeczy między taśmą, skrzynią i maszyną.' },
            { term: 'Przepustowość', text: 'Ile sztuk przejdzie w ciągu sekundy. Pełna żółta taśma to 15.' },
            { term: 'Rozdzielacz (splitter)', text: 'Łączy i dzieli dwie taśmy.' },
            { term: 'SPM', text: 'Science per minute, czyli ile pakietów każdego rodzaju zużywasz na minutę.' },
            { term: 'Wąskie gardło', text: 'Najwolniejsze miejsce, od którego zależy cała reszta.' },
          ],
        },
      ],
    },
  ],
};
