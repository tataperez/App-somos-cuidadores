import { useEffect, useState } from 'react'
import { StyleSheet, Text, View } from 'react-native'
import { ApiError, getSystemInfo, type SystemInfo } from '../src/api/client'
import { API_BASE_URL } from '../src/config'

type State =
  | { kind: 'loading' }
  | { kind: 'ok'; info: SystemInfo }
  | { kind: 'error'; message: string }

export default function HomeScreen() {
  const [state, setState] = useState<State>({ kind: 'loading' })

  useEffect(() => {
    let cancelled = false
    getSystemInfo(API_BASE_URL)
      .then((info) => !cancelled && setState({ kind: 'ok', info }))
      .catch((e: unknown) => {
        if (cancelled) return
        setState({ kind: 'error', message: e instanceof ApiError ? e.message : 'Error inesperado' })
      })
    return () => {
      cancelled = true
    }
  }, [])

  return (
    <View style={styles.container}>
      <Text style={styles.title}>Conexión con el servidor</Text>
      {state.kind === 'loading' && <Text style={styles.body}>Comprobando conexión…</Text>}
      {state.kind === 'ok' && (
        <View>
          <Text style={styles.ok}>Conectado</Text>
          <Text style={styles.body}>Versión: {state.info.version}</Text>
          <Text style={styles.body}>Zona horaria: {state.info.timezone}</Text>
        </View>
      )}
      {state.kind === 'error' && (
        <Text accessibilityRole="alert" style={styles.error}>
          {state.message}. Comprueba la URL del servidor y que el backend esté en marcha.
        </Text>
      )}
      <Text style={styles.note}>
        Fase 1: estructura técnica. El inicio de sesión y los servicios llegan en las siguientes fases.
      </Text>
    </View>
  )
}

const styles = StyleSheet.create({
  container: { flex: 1, padding: 24, gap: 12, backgroundColor: '#f6f7f4' },
  title: { fontSize: 22, fontWeight: '600', color: '#1f2a37' },
  body: { fontSize: 18, color: '#1f2a37' },
  ok: { fontSize: 18, fontWeight: '600', color: '#1f5f56' },
  error: { fontSize: 18, color: '#9b2c2c', backgroundColor: '#f8e4e1', padding: 12, borderRadius: 6 },
  note: { fontSize: 15, color: '#4b5563', marginTop: 16 },
})
