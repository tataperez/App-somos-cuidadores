import type { ConfigContext, ExpoConfig } from 'expo/config'

// Los identificadores de paquete son provisionales: confirmar antes de publicar en tiendas.
export default ({ config }: ConfigContext): ExpoConfig => ({
  ...config,
  name: 'Somos Cuidadores PV',
  slug: 'somos-cuidadores-pv',
  scheme: 'somoscuidadorespv',
  version: '0.1.0',
  orientation: 'portrait',
  userInterfaceStyle: 'automatic',
  newArchEnabled: true,
  ios: { bundleIdentifier: 'es.somoscuidadores.pv', supportsTablet: false },
  android: { package: 'es.somoscuidadores.pv' },
  plugins: ['expo-router'],
  experiments: { typedRoutes: true },
})
