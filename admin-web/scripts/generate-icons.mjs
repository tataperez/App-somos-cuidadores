// Genera los iconos de la PWA en public/icons/ (sin dependencias: PNG escrito a mano con zlib).
// Uso (desde admin-web/):  node scripts/generate-icons.mjs
// Diseño: corazón blanco sobre el rojo del logotipo de Somos Cuidadores (#ef3b33).
import { mkdirSync, writeFileSync } from 'node:fs'
import { deflateSync } from 'node:zlib'

const BRAND = [0xef, 0x3b, 0x33]
const WHITE = [0xff, 0xff, 0xff]
const OUT = new URL('../public/icons/', import.meta.url)
mkdirSync(OUT, { recursive: true })

/** Dentro del corazón: (x² + y² − 1)³ − x²·y³ ≤ 0, con y hacia arriba. */
function inHeart(x, y) {
  const a = x * x + y * y - 1
  return a * a * a - x * x * y * y * y <= 0
}

/**
 * @param size    lado en píxeles
 * @param heart   tamaño del corazón respecto al lado (0..1)
 * @param shape   'square' (opaco, a sangre), 'rounded' (esquinas transparentes) o 'none' (solo el corazón)
 * @param fg, bg  colores
 */
function draw(size, { heart, shape, fg = WHITE, bg = BRAND }) {
  const SS = 4 // supermuestreo para suavizar bordes
  const rgba = Buffer.alloc(size * size * 4)
  const radius = size * 0.22
  for (let py = 0; py < size; py++) {
    for (let px = 0; px < size; px++) {
      let cover = 0
      let bgCover = 0
      for (let sy = 0; sy < SS; sy++) {
        for (let sx = 0; sx < SS; sx++) {
          const x = px + (sx + 0.5) / SS
          const y = py + (sy + 0.5) / SS
          // Fondo
          let inside = shape === 'square'
          if (shape === 'rounded') {
            const cx = Math.min(Math.max(x, radius), size - radius)
            const cy = Math.min(Math.max(y, radius), size - radius)
            inside = (x - cx) ** 2 + (y - cy) ** 2 <= radius ** 2
          }
          if (inside) bgCover++
          // Corazón centrado (un poco bajado: la forma es más ancha arriba)
          const scale = (size * heart) / 2.6
          const hx = (x - size / 2) / scale
          const hy = -((y - size * 0.53) / scale)
          if (inHeart(hx, hy)) cover++
        }
      }
      const n = SS * SS
      const f = cover / n
      const b = shape === 'none' ? 0 : bgCover / n
      const alpha = Math.max(f, b)
      const i = (py * size + px) * 4
      for (let c = 0; c < 3; c++) {
        // Mezcla del corazón sobre el fondo
        const base = shape === 'none' ? fg[c] : bg[c]
        rgba[i + c] = alpha === 0 ? 0 : Math.round((fg[c] * f + base * (alpha - f)) / alpha)
      }
      rgba[i + 3] = Math.round(alpha * 255)
    }
  }
  return png(size, size, rgba)
}

// ------------------------------------------------------------------ PNG mínimo (RGBA 8 bits)
const CRC = new Int32Array(256).map((_, n) => {
  let c = n
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
  return c
})
function crc32(buf) {
  let c = -1
  for (const b of buf) c = CRC[(c ^ b) & 0xff] ^ (c >>> 8)
  return (c ^ -1) >>> 0
}
function chunk(type, data) {
  const len = Buffer.alloc(4)
  len.writeUInt32BE(data.length)
  const td = Buffer.concat([Buffer.from(type, 'ascii'), data])
  const crc = Buffer.alloc(4)
  crc.writeUInt32BE(crc32(td))
  return Buffer.concat([len, td, crc])
}
function png(w, h, rgba) {
  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(w, 0)
  ihdr.writeUInt32BE(h, 4)
  ihdr[8] = 8 // bits
  ihdr[9] = 6 // RGBA
  const raw = Buffer.alloc((w * 4 + 1) * h)
  for (let y = 0; y < h; y++) rgba.copy(raw, y * (w * 4 + 1) + 1, y * w * 4, (y + 1) * w * 4)
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ])
}

const icons = {
  'icon-192.png': draw(192, { heart: 0.62, shape: 'rounded' }),
  'icon-512.png': draw(512, { heart: 0.62, shape: 'rounded' }),
  // «maskable»: a sangre y con el corazón dentro de la zona segura (círculo del 80 %)
  'maskable-512.png': draw(512, { heart: 0.46, shape: 'square' }),
  // iPhone/iPad: opaco y a sangre (iOS redondea las esquinas)
  'apple-touch-icon.png': draw(180, { heart: 0.56, shape: 'square' }),
  // Icono pequeño de la notificación en Android: blanco sobre transparente
  'badge-96.png': draw(96, { heart: 0.8, shape: 'none' }),
  'favicon-32.png': draw(32, { heart: 0.7, shape: 'rounded' }),
}
for (const [name, data] of Object.entries(icons)) {
  writeFileSync(new URL(name, OUT), data)
  console.log(`public/icons/${name}`)
}
