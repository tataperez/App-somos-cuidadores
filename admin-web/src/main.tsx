import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import App from './App'
import './index.css'
import { listenForInstallPrompt, registerServiceWorker } from './lib/pwa'

// PWA: el navegador ofrece la instalación muy pronto; el service worker gestiona los avisos push y la caché
listenForInstallPrompt()
registerServiceWorker()

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
