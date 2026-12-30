import { Droplets } from 'lucide-react';
import { isModern, isOld, isSpaceAge, type Chapter } from '../guideTypes';

export const fluids: Chapter = {
  id: 'ropa-i-gazy',
  title: 'Ropa, gazy i rury',
  icon: Droplets,
  summary: 'Z ropy powstają trzy produkty naraz. Cała sztuka polega na tym, żeby żaden z nich nie zapchał rafinerii.',
  parts: [
    {
      id: 'start',
      title: 'Od złoża do plastiku',
      blocks: [
        {
          kind: 'steps',
          steps: [
            { term: 'Postaw pumpjacki na złożu', text: 'Procent przy złożu mówi, jak szybko płynie ropa. Z czasem spada, ale nigdy do zera.' },
            { term: 'Doprowadź ropę do rafinerii', text: 'Rurą, gdy jest blisko. Z daleka pociągiem z cysterną (Fluid wagon).' },
            { term: 'Zacznij od podstawowej przeróbki', text: 'Basic oil processing daje tylko gaz petrochemiczny, więc nic się nie zapcha. Wystarczy na plastik, siarkę i niebieską naukę.' },
            { term: 'Po niebieskiej nauce przejdź na zaawansowaną', text: 'Advanced oil processing daje z tej samej ropy więcej, ale trzy produkty i potrzebuje wody. Od razu postaw kraking.' },
          ],
        },
        { kind: 'recipes', ids: ['basic-oil-processing', 'advanced-oil-processing'] },
      ],
      sources: ['oil'],
    },
    {
      id: 'do-czego',
      title: 'Co z czego zrobić',
      blocks: [
        {
          kind: 'terms',
          terms: [
            { term: 'Olej ciężki (Heavy oil)', text: 'Smar do silników elektrycznych i szybkich taśm. Potrzeba go mało, więc resztę zamień na lekki.' },
            { term: 'Olej lekki (Light oil)', text: 'Najlepszy na paliwo stałe i rakietowe. Nadmiar zamień na gaz.' },
            { term: 'Gaz petrochemiczny (Petroleum gas)', text: 'Plastik i siarka, czyli układy zaawansowane, baterie, kwas i nauka. Zwykle brakuje właśnie jego.' },
          ],
        },
        { kind: 'recipes', ids: ['plastic-bar', 'sulfur', 'sulfuric-acid', 'lubricant', 'solid-fuel-from-light-oil'] },
      ],
      sources: ['oil'],
    },
    {
      id: 'kraking',
      title: 'Kraking, czyli jak nie zapchać rafinerii',
      blocks: [
        {
          kind: 'text',
          text: 'Rafineria staje, gdy choć jeden produkt nie ma gdzie płynąć. Pełny zbiornik oleju ciężkiego zatrzymuje więc także gaz. Kraking zamienia nadmiar na to, czego potrzebujesz.',
        },
        { kind: 'recipes', ids: ['heavy-oil-cracking', 'light-oil-cracking'] },
        {
          kind: 'list',
          items: [
            'Gdy wszystko idzie na gaz: na 20 rafinerii 5 zakładów krakingu ciężkiego i 17 lekkiego. Mniejsza wersja to 8 : 2 : 7.',
            'Smar bierz przed krakingiem. Postaw zbiornik na olej ciężki, a za nim pompę do krakingu. Połącz je przewodem i ustaw pompę tak, żeby pracowała, gdy oleju ciężkiego jest na przykład ponad 10 000. Kraking nie zabierze wtedy oleju przeznaczonego na smar.',
            'To samo zrób z olejem lekkim, jeśli robisz z niego paliwo rakietowe.',
            'Dodatkowy zbiornik nie rozwiązuje kłopotu, tylko go odsuwa. Kiedyś też się zapełni.',
          ],
        },
        { kind: 'link', route: 'calculator', text: 'Policz rafinerie dla swojego celu' },
      ],
      sources: ['oil', 'pump'],
    },
    {
      id: 'rury',
      title: 'Rury i pompy',
      isFor: isModern,
      blocks: [
        {
          kind: 'list',
          items: [
            'Połączone rury i zbiorniki działają jak jedno naczynie. Długość nie zwalnia przepływu.',
            'Jeden odcinek może mieć najwyżej 320 pól rozpiętości. Dłuższy przestaje płynąć i trzeba go przedzielić pompą.',
            'Pompa przepuszcza 1200 na sekundę. Gdy potrzebujesz więcej, postaw kilka obok siebie.',
            'Pompa działa też jak zawór. Bez prądu albo bez spełnionego warunku nie przepuści nic.',
          ],
        },
      ],
      sources: ['fluids', 'pump'],
    },
    {
      id: 'rury-1',
      title: 'Rury i pompy',
      isFor: isOld,
      blocks: [
        {
          kind: 'list',
          items: [
            'Im dłuższy rurociąg, tym mniej nim płynie. Bezpiecznie licz 1000 na sekundę i wstawiaj pompy na długich odcinkach.',
            'Podziemna rura liczy się jak dwa kawałki, niezależnie od długości. Dlatego długie odcinki prowadź pod ziemią.',
            'Pompa działa też jak zawór. Bez prądu albo bez spełnionego warunku nie przepuści nic.',
          ],
        },
      ],
      sources: ['fluids', 'pump'],
    },
    {
      id: 'praktyka',
      title: 'Praktyczne rady',
      blocks: [
        {
          kind: 'list',
          items: [
            'Rury obok siebie łączą się same. Różne ciecze rozdziel wolnym polem albo podziemnymi rurami.',
            'Gdy w rurze jest zła ciecz, kliknij rurę lub zbiornik i użyj przycisku z koszem, żeby ją opróżnić.',
            'Włącz tryb Alt. Ikony na rurach od razu pokażą, co gdzie płynie.',
            'Zakłady chemiczne i rafinerie można odbić klawiszami H i V, jeśli wejścia wypadają po złej stronie. W wersji 1.1 tylko obrócić.',
            'Wodę doprowadź osobną rurą. Potrzebują jej kraking, siarka, kwas i zaawansowana przeróbka.',
          ],
        },
      ],
      sources: ['fluids', 'keys'],
    },
    {
      id: 'wegiel',
      title: 'Olej z węgla',
      blocks: [
        {
          kind: 'text',
          text: 'Coal liquefaction przydaje się, gdy ropy jest mało, a węgla dużo. Trzeba jej podać trochę oleju ciężkiego na start, bo sama go zużywa. Potem część oleju wraca na wejście. Para może mieć dowolną temperaturę, więc wystarczy zwykły kocioł.',
        },
        { kind: 'recipes', ids: ['coal-liquefaction', 'simple-coal-liquefaction'] },
      ],
      sources: ['oil'],
    },
    {
      id: 'planety',
      title: 'Ciecze na innych planetach',
      isFor: isSpaceAge,
      blocks: [
        {
          kind: 'terms',
          terms: [
            { term: 'Vulcanus: lawa', text: 'Czerpiesz ją pompą i robisz z niej stopione żelazo i miedź. Ropy nie ma, olej powstaje z węgla.' },
            { term: 'Fulgora: olej ciężki', text: 'Całe morze, wystarczy pompa na brzegu. Wodę robi się z lodu ze złomu.' },
            { term: 'Aquilo: roztwór amoniaku', text: 'Pompowany z oceanu. Rozdziela się na lód i amoniak, z których powstają woda i paliwo.' },
          ],
        },
        { kind: 'link', route: 'guide', id: 'planety', text: 'Więcej o planetach' },
      ],
      sources: ['vulcanus', 'fulgora', 'aquilo'],
    },
  ],
};
