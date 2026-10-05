import React, { createContext, useContext, useEffect, useState, useSyncExternalStore } from 'react';
import { Platform } from 'react-native';
export type Recording = { id: string; name: string; course: string; size: string; duration: string; date: string; time: string; status: 'Uploaded' | 'Uploading' | 'Pending' | 'Failed'; progress?: number; error?: string };
const initial: Recording[] = [
  { id: '1', name: 'Introduction to Psychology', course: 'Lecture 12 · PSY 101', size: '42.8 MB', duration: '48:32', date: 'Today', time: '10:42 AM', status: 'Uploading', progress: 64 },
  { id: '2', name: 'Calculus II — Integration', course: 'Lecture 08 · MATH 201', size: '36.2 MB', duration: '52:16', date: 'Today', time: '09:15 AM', status: 'Pending' },
  { id: '3', name: 'Principles of Microeconomics', course: 'Lecture 06 · ECON 101', size: '28.5 MB', duration: '41:08', date: 'Today', time: '08:00 AM', status: 'Pending' },
  { id: '4', name: 'Introduction to Psychology', course: 'Lecture 11 · PSY 101', size: '38.4 MB', duration: '45:21', date: 'Yesterday', time: '02:30 PM', status: 'Uploaded' },
  { id: '5', name: 'Physics — Laws of Motion', course: 'Lecture 09 · PHY 101', size: '51.6 MB', duration: '58:04', date: 'Yesterday', time: '11:20 AM', status: 'Uploaded' },
  { id: '6', name: 'Calculus II — Applications', course: 'Lecture 07 · MATH 201', size: '33.7 MB', duration: '46:12', date: 'Yesterday', time: '09:15 AM', status: 'Failed', error: 'The connection was interrupted. Your recording is safe and ready to retry.' },
  { id: '7', name: 'Academic Writing Workshop', course: 'Lecture 04 · ENG 102', size: '24.1 MB', duration: '35:43', date: 'Sep 25, 2026', time: '01:00 PM', status: 'Uploaded' },
  { id: '8', name: 'Principles of Microeconomics', course: 'Lecture 05 · ECON 101', size: '31.2 MB', duration: '43:28', date: 'Sep 25, 2026', time: '08:00 AM', status: 'Uploaded' },
];
type Settings = { wifi: boolean; watcher: boolean; folder: string; destination: string; extensions: string[]; connected: boolean };
const defaults: Settings = { wifi: true, watcher: true, folder: 'Internal storage / Recordings', destination: 'Classes / Inbox', extensions: ['aac', 'm4a', 'mp3', 'wav'], connected: true };
type Persisted = { files: Recording[]; settings: Settings };
const serverSnapshot: Persisted = { files: initial, settings: defaults };
let snapshot: Persisted | undefined;
const listeners = new Set<() => void>();
function subscribe(listener: () => void) { listeners.add(listener); return () => { listeners.delete(listener); }; }
function getSnapshot(): Persisted {
  if (!snapshot) {
    snapshot = serverSnapshot;
    if (Platform.OS === 'web' && typeof window !== 'undefined') {
      try { const raw = localStorage.getItem('class-recorder-preview'); if (raw) { const saved = JSON.parse(raw); snapshot = { settings: { ...defaults, ...saved.settings }, files: Array.isArray(saved.files) ? saved.files : initial }; } } catch {}
    }
  }
  return snapshot;
}
function save(next: Persisted) {
  snapshot = next;
  if (Platform.OS === 'web') { try { localStorage.setItem('class-recorder-preview', JSON.stringify(next)); } catch {} }
  listeners.forEach(listener => listener());
}
type Store = { files: Recording[]; settings: Settings; update: (value: Partial<Settings>) => void; retry: (id?: string) => void; toast: string; notify: (message: string) => void; scan: () => void; scanning: boolean; lastScan: string };
const Context = createContext<Store>(null!);
export function RecorderProvider({ children }: { children: React.ReactNode }) {
  const { files, settings } = useSyncExternalStore(subscribe, getSnapshot, () => serverSnapshot);
  function setFiles(update: (files: Recording[]) => Recording[]) { const current = getSnapshot(); save({ ...current, files: update(current.files) }); }
  function setSettings(update: (settings: Settings) => Settings) { const current = getSnapshot(); save({ ...current, settings: update(current.settings) }); }
  const [toast, notify] = useState(''); const [scanning, setScanning] = useState(false); const [lastScan, setLastScan] = useState('Just now');
  useEffect(() => { if (toast) { const t = setTimeout(() => notify(''), 5500); return () => clearTimeout(t); } }, [toast]);
  function retry(id?: string) { setFiles(v => v.map(f => (id ? f.id === id : f.status === 'Failed') ? { ...f, status: 'Pending', error: undefined, progress: undefined } : f)); notify('Added to the preview queue. On Android, uploads resume when connected.'); }
  function scan() { if (scanning) return; setScanning(true); setTimeout(() => { setScanning(false); setLastScan(new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })); notify('Scan complete. All 8 demo recordings are already in your queue.'); }, 1100); }
  return <Context.Provider value={{ files, settings, update: v => setSettings(p => ({ ...p, ...v })), retry, toast, notify, scan, scanning, lastScan }}>{children}</Context.Provider>;
}
export const useRecorder = () => useContext(Context);
