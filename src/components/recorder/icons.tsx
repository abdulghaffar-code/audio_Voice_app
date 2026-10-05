import Svg, { Path, Circle, Rect, Line, Polyline, G } from 'react-native-svg';
export type IconName = 'grid' | 'history' | 'settings' | 'folder' | 'cloud' | 'check' | 'arrow' | 'chevron' | 'refresh' | 'search' | 'more' | 'audio' | 'wifi' | 'shield' | 'clock' | 'close' | 'pause' | 'play' | 'help' | 'logout' | 'upload' | 'bell' | 'external' | 'alert' | 'sort' | 'menu';
const paths: Record<IconName, string> = {
  grid: 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
  history: 'M3 11a9 9 0 1 1 2.7 7 M3 4v7h7 M12 7v5l3 2',
  settings: 'M9 3h6l1 3 3 1 2 5-2 5-3 1-1 3H9l-1-3-3-1-2-5 2-5 3-1z M15 12a3 3 0 1 1-6 0 3 3 0 0 1 6 0',
  folder: 'M3 7V5a1 1 0 0 1 1-1h5l2 3h9a1 1 0 0 1 1 1v11a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z',
  cloud: 'M7 18H6a4 4 0 0 1-1-7.9 7 7 0 0 1 13-2A5 5 0 0 1 19 18h-2 M12 20V11m-3 3 3-3 3 3',
  check: 'm5 12 4 4L19 6', arrow: 'M4 12h16m-6-6 6 6-6 6', chevron: 'm9 5 7 7-7 7',
  refresh: 'M20 7a9 9 0 0 0-15-1L3 9m0-6v6h6 M4 17a9 9 0 0 0 15 1l2-3m0 6v-6h-6',
  search: 'M16 16l5 5 M18 10a8 8 0 1 1-16 0 8 8 0 0 1 16 0', more: '',
  audio: 'M5 10v4m4-8v12m4-15v18m4-14v10m4-7v4',
  wifi: 'M2 8a16 16 0 0 1 20 0 M5 12a11 11 0 0 1 14 0 M8.5 16a5 5 0 0 1 7 0 M12 20h.01',
  shield: 'm12 3 8 3v6c0 5-8 9-8 9s-8-4-8-9V6z m-4 9 3 3 5-6',
  clock: 'M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0 M12 7v5l3 2', close: 'm6 6 12 12M6 18 18 6',
  pause: 'M8 5v14M16 5v14', play: 'm7 4 14 8-14 8z', help: 'M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0 M9 9a3 3 0 1 1 5 2l-2 2v1 M12 17h.01',
  logout: 'M9 4H4v16h5 M10 12h11m-4-4 4 4-4 4', upload: 'M12 16V3m-5 5 5-5 5 5 M4 16v5h16v-5',
  bell: 'M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9 M9 21h6', external: 'M14 3h7v7m0-7L10 14 M10 3H3v18h18v-7',
  alert: 'm12 3 10 18H2z M12 9v5m0 3h.01', sort: 'M8 4v16m-4-4 4 4 4-4 M16 20V4m-4 4 4-4 4 4', menu: 'M3 6h18M3 12h18M3 18h18',
};
export function Icon({ name, size = 20, color = '#69717e', stroke = 1.7 }: { name: IconName; size?: number; color?: string; stroke?: number }) {
  return <Svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth={stroke} strokeLinecap="round" strokeLinejoin="round">{name === 'more' ? <G fill={color} stroke="none"><Circle cx="5" cy="12" r="1.6" /><Circle cx="12" cy="12" r="1.6" /><Circle cx="19" cy="12" r="1.6" /></G> : <Path d={paths[name]} />}</Svg>;
}
export function DriveIcon({ size = 25 }: { size?: number }) { return <Svg width={size} height={size} viewBox="0 0 36 28"><Path d="M11 1h10L6 27 1 18z" fill="#22a566"/><Path d="M11 1h10l15 26H26z" fill="#f7c343"/><Path d="M6 18h25l5 9H1z" fill="#4285f4"/></Svg>; }
export function BackupArt() {
  return <Svg width="100%" height="170" viewBox="0 0 340 180" fill="none">
    <Circle cx="185" cy="93" r="77" fill="#fff2e8"/><Circle cx="185" cy="93" r="61" stroke="#f4dfd0" strokeDasharray="3 6"/>
    <Path d="M65 110h35q14 0 14-14V72q0-13 13-13h16 M207 110h34q13 0 13 13v9h31" stroke="#e6b18e" strokeWidth="1.5" strokeDasharray="4 5"/>
    <G rotation="-9" origin="85,112"><Rect x="33" y="85" width="88" height="57" rx="10" fill="white" stroke="#eddfd5"/><Rect x="43" y="99" width="28" height="28" rx="7" fill="#fff0e6"/><Path d="M49 110v5m5-10v15m5-19v22m5-15v9" stroke="#e97e37" strokeWidth="2" strokeLinecap="round"/><Line x1="79" x2="108" y1="106" y2="106" stroke="#c8c5c2" strokeWidth="3" strokeLinecap="round"/><Line x1="79" x2="98" y1="116" y2="116" stroke="#e7e4e1" strokeWidth="3" strokeLinecap="round"/></G>
    <Path d="M147 59V47q0-7 7-7h29l10 12h31q8 0 8 8v62q0 9-9 9h-68q-8 0-8-8z" fill="#f6b276"/>
    <Path d="M139 70q0-8 8-8h82q8 0 8 8v56q0 9-9 9h-80q-9 0-9-9z" fill="#ffd0a6" stroke="#f2b886"/>
    <Path d="M176 110h-8a13 13 0 0 1-2-26 20 20 0 0 1 36 0 13 13 0 0 1 0 26h-8" fill="white"/><Path d="M185 120V96m-7 7 7-7 7 7" stroke="#db8e52" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round"/>
    <Circle cx="239" cy="62" r="15" fill="#fff" stroke="#edf0e9"/><Polyline points="232,62 237,67 246,57" stroke="#6f9771" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"/>
    <Rect x="264" y="112" width="37" height="37" rx="10" fill="#fff" stroke="#eddfd5"/><Path d="m278 122-8 15h6l8-15z" fill="#47a775"/><Path d="m278 122 9 15h7l-9-15z" fill="#efc44b"/><Path d="m274 132-4 5h24l-3-5z" fill="#568fe0"/>
    <Circle cx="107" cy="48" r="3" fill="#efcbaa"/><Circle cx="266" cy="90" r="2" fill="#e2bea0"/><Path d="M117 146v8m-4-4h8" stroke="#d7bfa8" strokeLinecap="round"/>
  </Svg>;
}
