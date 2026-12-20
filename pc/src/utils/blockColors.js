/**
 * Lightweight block-name -> hex color mapper for the 33x33 2D canvas minimap.
 */

const EXACT_COLORS = {
  grass_block: '#4d8c40',
  podzol: '#6b5336',
  mycelium: '#6e626e',
  dirt: '#7c5838',
  coarse_dirt: '#735032',
  rooted_dirt: '#7a583d',
  dirt_path: '#9b834e',
  farmland: '#5e3f24',
  mud: '#3b373c',
  sand: '#d9cf9a',
  red_sand: '#bf6530',
  sandstone: '#d3c894',
  red_sandstone: '#b65c29',
  gravel: '#7d7a78',
  clay: '#989da6',
  stone: '#7b7d80',
  cobblestone: '#6b6d70',
  mossy_cobblestone: '#5d7255',
  deepslate: '#484a50',
  cobbled_deepslate: '#43454a',
  granite: '#9a6b58',
  diorite: '#c4c4c6',
  andesite: '#848688',
  tuff: '#686b63',
  calcite: '#d7d8d3',
  bedrock: '#2a2b2e',
  obsidian: '#1b1429',
  crying_obsidian: '#331c54',
  water: '#2563eb',
  lava: '#ea580c',
  ice: '#7dd3fc',
  packed_ice: '#60a5fa',
  blue_ice: '#3b82f6',
  snow: '#e2e8f0',
  snow_block: '#f1f5f9',
  powder_snow: '#e2e8f0',
  netherrack: '#703030',
  soul_sand: '#4e3c30',
  soul_soil: '#4a382d',
  basalt: '#46474d',
  blackstone: '#2d2830',
  crimson_nylium: '#83232c',
  warped_nylium: '#25766c',
  end_stone: '#d8d59b',
  chest: '#b47b34',
  trapped_chest: '#b47b34',
  ender_chest: '#244042',
  barrel: '#7d5a38',
  crafting_table: '#9a6e42',
  furnace: '#65676b',
  blast_furnace: '#595b60',
  smoker: '#5c554c',
  anvil: '#424448',
  enchanting_table: '#63263d',
  bookshelf: '#8a6540',
  torch: '#fbbf24',
  wall_torch: '#fbbf24',
  lantern: '#f59e0b',
  glowstone: '#eab308',
  sea_lantern: '#67e8f9',
  spawner: '#2e3f4e',
  farmland_moist: '#4b311a',
  wheat: '#ca9e32',
  carrots: '#52a33d',
  potatoes: '#4c9c38',
  beetroots: '#51923a',
  sugar_cane: '#7ec850',
  cactus: '#3b7a38',
  bamboo: '#619e34',
  moss_block: '#597a2d',
  moss_carpet: '#597a2d',
  azalea: '#5a7d31'
};

export function getBlockColor(name) {
  if (!name) return '#3f4450';
  const n = name.toLowerCase();
  if (EXACT_COLORS[n]) return EXACT_COLORS[n];

  if (n.includes('water') || n.includes('kelp') || n.includes('seagrass')) return '#2563eb';
  if (n.includes('lava') || n.includes('magma')) return '#ea580c';
  if (n.includes('leaves') || n.includes('vine') || n.includes('fern')) return '#2f6d2e';
  if (n.includes('grass') || n.includes('bush') || n.includes('sapling')) return '#4b863e';
  if (n.includes('log') || n.includes('wood') || n.includes('stem')) return '#6c4f31';
  if (n.includes('planks') || n.includes('fence') || n.includes('door') || n.includes('stairs') || n.includes('slab')) {
    if (n.includes('birch')) return '#c7b57b';
    if (n.includes('spruce') || n.includes('dark_oak')) return '#5a4027';
    if (n.includes('acacia')) return '#a85b33';
    if (n.includes('cherry')) return '#e2a3b3';
    if (n.includes('crimson')) return '#713248';
    if (n.includes('warped')) return '#2d7a72';
    if (n.includes('stone') || n.includes('brick') || n.includes('deepslate')) return '#6f7278';
    return '#9c7849';
  }
  if (n.includes('ore')) {
    if (n.includes('diamond')) return '#38bdf8';
    if (n.includes('emerald')) return '#10b981';
    if (n.includes('gold')) return '#eab308';
    if (n.includes('iron')) return '#cbd5e1';
    if (n.includes('redstone')) return '#ef4444';
    if (n.includes('lapis')) return '#3b82f6';
    if (n.includes('copper')) return '#d97757';
    return '#52565e';
  }
  if (n.includes('wool') || n.includes('concrete') || n.includes('terracotta') || n.includes('carpet') || n.includes('glass') || n.includes('bed')) {
    if (n.includes('red')) return '#dc2626';
    if (n.includes('blue') && !n.includes('light')) return '#2563eb';
    if (n.includes('light_blue')) return '#38bdf8';
    if (n.includes('cyan')) return '#0891b2';
    if (n.includes('green') && !n.includes('lime')) return '#15803d';
    if (n.includes('lime')) return '#84cc16';
    if (n.includes('yellow')) return '#eab308';
    if (n.includes('orange')) return '#ea580c';
    if (n.includes('purple')) return '#7e22ce';
    if (n.includes('magenta')) return '#c026d3';
    if (n.includes('pink')) return '#ec4899';
    if (n.includes('white')) return '#e4e4e7';
    if (n.includes('light_gray')) return '#9ca3af';
    if (n.includes('gray')) return '#52525b';
    if (n.includes('black')) return '#27272a';
    if (n.includes('brown')) return '#784829';
  }
  if (n.includes('brick') || n.includes('stone') || n.includes('slate') || n.includes('quartz')) return '#787b82';
  if (n.includes('flower') || n.includes('tulip') || n.includes('poppy') || n.includes('dandelion') || n.includes('rose')) return '#d97706';
  if (n.includes('rail') || n.includes('iron') || n.includes('hopper') || n.includes('piston')) return '#8c929c';

  return '#565c68';
}
