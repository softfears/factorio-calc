import { Rocket } from 'lucide-react';
import { isSpaceAge, type Chapter } from '../guideTypes';

export const planets: Chapter = {
  id: 'planety',
  title: 'Kosmos i planety',
  icon: Rocket,
  isFor: isSpaceAge,
  summary: 'Każda planeta działa na innych zasadach. Zanim polecisz, sprawdź, co zabrać i na co uważać.',
  parts: [
    {
      id: 'platforma',
      title: 'Pierwsza platforma',
      blocks: [
        {
          kind: 'steps',
          steps: [
            { term: 'Wyślij zestaw startowy', text: 'Space platform starter pack w rakiecie tworzy platformę 10×10 nad planetą. Resztę części dowożą kolejne rakiety.' },
            { term: 'Zacznij od nauki', text: 'Nad Nauvis latają tylko małe odłamki, więc jest bezpiecznie. Kolektor je łapie, kruszarka zamienia je w rudę żelaza, węgiel pierwiastkowy (Carbon) i lód, a maszyna składa z tego kosmiczny pakiet.' },
            { term: 'Buduj z daleka', text: 'Stawiasz duchy budynków, a platforma składa je sama z tego, co ma w środku. Roboty ani skrzynie tu nie działają. Więcej miejsca dają ładownie (Cargo bay).' },
            { term: 'Dodaj napęd', text: 'Silniki stoją na dolnej krawędzi. Paliwo i utleniacz robisz na miejscu z odłamków i wody z lodu.' },
            { term: 'Uzbrój ją przed pierwszym lotem', text: 'W drodze lecą na nią duże asteroidy. Postaw wieżyczki od przodu, czyli na górze, i rób do nich amunicję na pokładzie.' },
          ],
        },
        { kind: 'recipes', ids: ['space-science-pack', 'thruster-fuel', 'thruster-oxidizer'] },
      ],
      sources: ['platform'],
    },
    {
      id: 'co-zabrac',
      title: 'Zanim polecisz na planetę',
      blocks: [
        {
          kind: 'list',
          items: [
            'Zabierz części na pierwszą fabrykę: maszyny, podajniki, taśmy, słupy, panele, roboport z robotami i zapas układów.',
            'Zabierz też części na silos albo wyślij je zaraz potem. Bez rakiety nie wrócisz z planety.',
            'Zostaw Nauvis w stanie, w którym obroni się sama. Z daleka możesz budować, ale nie walczyć.',
            'Pierwsze trzy planety możesz odwiedzić w dowolnej kolejności. Vulcanus daje najtańsze płyty, Fulgora szybszą produkcję układów, a Gleba podajniki, które układają rzeczy na taśmie w stosy.',
          ],
        },
      ],
    },
    {
      id: 'vulcanus',
      title: 'Vulcanus',
      blocks: [
        {
          kind: 'list',
          items: [
            'Zamiast rudy masz lawę. Stopiony metal prowadź rurami, a płyty odlewaj w odlewniach (Foundry) przy odbiorcach.',
            'Nie buduj na terytorium demolishera, dopóki go nie pokonasz. Obszar startu jest wolny. Zabity demolisher już nie wraca.',
            'Ropy nie ma. Olej zrobisz z węgla, kalcytu i kwasu.',
            'Kamień z lawy powstaje bez przerwy. Nadmiar wrzucaj podajnikiem z powrotem do lawy, bo inaczej odlewnie staną.',
          ],
        },
      ],
      sources: ['vulcanus'],
    },
    {
      id: 'fulgora',
      title: 'Fulgora',
      blocks: [
        {
          kind: 'list',
          items: [
            'Fabryka działa na odwrót: ze złomu wychodzi 12 rodzajów rzeczy naraz. Jeden zapchany przedmiot zatrzymuje całość, więc każdą nadwyżkę zużyj albo zniszcz w recyklerze.',
            'Najwięcej wychodzi kół zębatych. Rozłóż je w recyklerze na żelazne płyty.',
            'W nocy biją pioruny. Zanim cokolwiek zbudujesz, przykryj teren piorunochronami (Lightning rod).',
            'Wyspy łącz pociągami na podporach i nie licz na jedną wielką bazę.',
          ],
        },
      ],
      sources: ['fulgora', 'scrap'],
    },
    {
      id: 'gleba',
      title: 'Gleba',
      blocks: [
        {
          kind: 'list',
          items: [
            'Prawie wszystko się psuje, więc liczy się przepływ, a nie zapas. Nie zostawiaj żywych produktów na main busie ani w skrzyniach.',
            'Na końcu każdej taśmy postaw podajnik z filtrem na zgniliznę (Spoilage) i wieżę grzewczą, która ją spali. Jeden zgniły kawałek potrafi zatrzymać całą linię.',
            'Nasiona z przerobionych owoców zawsze odsyłaj do wież rolniczych. Bez nich skończą się plony.',
            'Biokomory (Biochamber) jedzą składniki odżywcze, które psują się po 5 minutach. Rób je blisko i na bieżąco.',
            'Zbiory uwalniają zarodniki, a te ściągają pięcionogi. Obroń przede wszystkim pola.',
          ],
        },
      ],
      sources: ['gleba'],
    },
    {
      id: 'aquilo',
      title: 'Aquilo',
      blocks: [
        {
          kind: 'list',
          items: [
            'Budynki zamarzają, jeśli nie dotykają rozgrzanej rury cieplnej. Zaplanuj rury cieplne najpierw, bo nie da się ich poprowadzić pod ziemią, a taśmy ułóż wokół nich.',
            'Pod budynki, które grzeją, daj beton, bo inaczej lód się stopi.',
            'Prawie wszystko trzeba przywieźć. Najpierw zbuduj platformę, która sama wozi dostawy.',
            'Na miejscu masz amoniak, ropę, lit i fluor. Z amoniaku i ropy zrobisz paliwo do ogrzewania.',
          ],
        },
        { kind: 'link', route: 'planner', text: 'Wybierz planetę i ułóż na niej fabrykę' },
      ],
      sources: ['aquilo'],
    },
  ],
};
