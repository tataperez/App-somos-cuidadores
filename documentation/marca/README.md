# Identidad visual de Somos Cuidadores

`logo-original.png` es la imagen de la marca entregada por Somos Cuidadores. En la app el logotipo está
**redibujado** en SVG y texto (`admin-web/src/components/Brand.tsx`, componente `LogoMark`): corazón + «SOMOS /
CUIDADORES». Así se ve nítido a cualquier tamaño y no hay que descargar ninguna imagen.

- `tone="brand"` (por defecto): sobre fondos claros (cabecera de la app y formulario de entrada en móvil).
- `tone="light"`: sobre la fotografía de la pantalla de entrada.

## Pantalla de entrada

- **Fotografía:** silueta de una pareja mayor bajo un tejado, sostenida por unas manos. Imagen aportada por Somos
  Cuidadores; confirmar su licencia de uso antes de producción.
- **Recortes optimizados** en `admin-web/src/assets/login/`, sin deformar la imagen:
  - vertical 3:4 para escritorio (WebP de 900 y 1500 px, JPEG de respaldo);
  - franja 16:9 para móvil y tablet (WebP de 800 y 1280 px, JPEG).
  - En total, menos de 200 KB; el navegador descarga solo uno.
- **Tratamiento:** velo cálido en degradado para que se lean el logotipo y la frase, sin tapar la imagen.
- **Frase institucional:** «Cuidamos de quienes más quieres, en su propio hogar.» y «Asistencia a domicilio con
  profesionales de confianza.»
- **Móvil y tablet:** la foto queda como franja limpia y el logotipo pasa encima del formulario, que se centra en
  el espacio restante.

## Colores (`admin-web/src/index.css`)

| Token | Valor | Uso |
|---|---|---|
| `brand` | `#c62828` | Botones, enlaces, menú activo, foco. Contraste 5,6:1 sobre blanco (AA) |
| `brand-strong` | `#a51f1f` | Botones al pasar el ratón, trazo de latido |
| `brand-bright` | `#ef3b33` | El rojo del logotipo: corazón, marco, franja superior e icono de la app. **Solo decorativo**, nunca para texto |
| `brand-soft` | `#fdeceb` | Fondos suaves y avisos informativos |
| `ok` / `ok-soft` | `#1e6b45` / `#e2f1e8` | Estados correctos («Activo», «Libre», «Aprobada»), para no confundirlos con el rojo de la marca |
| `alert` / `alert-soft` | `#8f1d1d` / `#fbe3e1` | Errores. Siempre llevan icono de aviso, porque el rojo también es el color de la marca |
| `cream` / `sand` | `#fbf7f2` / `#efe4d6` | Blanco cálido y beige (pantalla de entrada, separadores) |
| `ink` / `paper` | `#2b2527` / `#f8f6f5` | Texto y fondo |

Los colores de los gráficos (realizados, asignados y sin asignar) no cambian: son una paleta validada aparte
(`StackedBars.tsx`).

## Tipografía

- **Montserrat** (licencia OFL, incluida en la app con `@fontsource-variable/montserrat`; no se descarga de Google):
  el logotipo y los títulos.
- **Fuente del sistema:** el resto del texto, por legibilidad en el móvil.

## Iconos de la app instalada

Corazón blanco sobre el rojo del logotipo. Se generan con `node scripts/generate-icons.mjs` (en `admin-web/`).
El color de la barra del sistema (`theme_color`) es `#c62828`.
