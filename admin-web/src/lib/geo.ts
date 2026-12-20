/** Enlace para abrir la ruta en la app de Google Maps del móvil (sin clave, gratis). La app no usa la ubicación. */
export function directionsLink(destination: string): string {
  const params = new URLSearchParams({ api: '1', destination: `${destination}, España`, travelmode: 'driving' })
  return `https://www.google.com/maps/dir/?${params.toString()}`
}
