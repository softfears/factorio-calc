export interface Source {
  name: string;
  url: string;
}

/** Knowledge gathered from the Factorio wiki, the developers' blog and players. Every part of the guide names its sources. */
export const SOURCES = {
  bus: { name: 'Wiki: Main bus', url: 'https://wiki.factorio.com/Tutorial:Main_bus' },
  lanes: { name: 'Forum: ile linii na main busie', url: 'https://forums.factorio.com/viewtopic.php?p=396238' },
  patterns: { name: 'Porównanie układów fabryk', url: 'https://factorio-wiki.pages.dev/en/guide/factory-design-patterns' },
  blocks: { name: 'City blocks: rozmiar i sygnały', url: 'https://factorio-wiki.pages.dev/en/logistics/city-block-layout' },
  grid: { name: 'Forum: rozmiar bloku', url: 'https://forums.factorio.com/viewtopic.php?p=581810' },
  compact: { name: 'Forum: zwarta fabryka 200 nauki na minutę', url: 'https://forums.factorio.com/viewtopic.php?p=467421' },
  small: { name: 'Forum: małe fabryki', url: 'https://forums.factorio.com/viewtopic.php?p=583458' },
  quickStart: { name: 'Wiki: Quick start guide', url: 'https://wiki.factorio.com/Tutorial:Quick_start_guide' },
  keys: { name: 'Wiki: Keyboard bindings', url: 'https://wiki.factorio.com/Keyboard_bindings' },
  belts: { name: 'Wiki: Belt transport system', url: 'https://wiki.factorio.com/Belt_transport_system' },
  balancers: { name: 'Wiki: Balancer mechanics', url: 'https://wiki.factorio.com/Balancer_mechanics' },
  oil: { name: 'Wiki: Oil processing', url: 'https://wiki.factorio.com/Oil_processing' },
  fluids: { name: 'Wiki: Fluid system', url: 'https://wiki.factorio.com/fluid_system' },
  pump: { name: 'Wiki: Pump', url: 'https://wiki.factorio.com/pump' },
  power: { name: 'Wiki: proporcje elektrowni', url: 'https://wiki.factorio.com/Power_production/Optimal_ratios' },
  nuclear: { name: 'Wiki: Nuclear power', url: 'https://wiki.factorio.com/Tutorial:Nuclear_power' },
  beacon: { name: 'Wiki: Beacon', url: 'https://wiki.factorio.com/index.php?title=Beacon' },
  quality: { name: 'Wiki: Quality', url: 'https://wiki.factorio.com/Quality' },
  ratios: { name: 'Zestawienie proporcji dla 2.0', url: 'https://factoriocalculator-blog.pages.dev/factorio-ratios/' },
  signals: { name: 'Wiki: Train signals', url: 'https://wiki.factorio.com/Tutorial:Train_signals' },
  enemies: { name: 'Wiki: Enemies', url: 'https://wiki.factorio.com/Enemies' },
  platform: { name: 'Wiki: Space platform', url: 'https://wiki.factorio.com/Space_platform' },
  fulgora: { name: 'Wiki: Fulgora', url: 'https://wiki.factorio.com/Fulgora' },
  scrap: { name: 'Wiki: recykling złomu', url: 'https://wiki.factorio.com/Tutorial:Scrap_recycling_strategies/de' },
  vulcanus: { name: 'Wiki: Vulcanus', url: 'https://wiki.factorio.com/index.php?title=Vulcanus' },
  gleba: { name: 'Wiki: Gleba', url: 'https://wiki.factorio.com/Gleba' },
  aquilo: { name: 'Blog Wube: Aquilo', url: 'https://factorio.com/blog/post/fff-432' },
  roboport: { name: 'Wiki: Roboport', url: 'https://wiki.factorio.com/Roboport' },
  logistics: { name: 'Wiki: Logistic network', url: 'https://wiki.factorio.com/Logistic_network' },
  construction: { name: 'Wiki: Construction robot', url: 'https://wiki.factorio.com/Construction_robot' },
} satisfies Record<string, Source>;

export type SourceId = keyof typeof SOURCES;
