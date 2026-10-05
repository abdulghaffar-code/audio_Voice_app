import { Slot } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { RecorderProvider } from '@/components/recorder/store';
import { Shell } from '@/components/recorder/shell';
import '../global.css';
export default function RootLayout() {
  return <SafeAreaProvider><RecorderProvider><StatusBar style="dark" /><Shell><Slot /></Shell></RecorderProvider></SafeAreaProvider>;
}
