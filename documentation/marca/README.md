# Identidad visual de Somos Cuidadores

`logo-original.png` es la imagen de la marca entregada por Somos Cuidadores. En la app el logotipo está
**redibujado** en SVG y texto (`admin-web/src/components/Brand.tsx`), así se ve nítido a cualquier tamaño y no
hay que descargar ninguna imagen:

- **Logo:** «S♥MOS / CUIDADORES», el trazo de latido y «Asistencia a Domicilio». Se usa en la pantalla de entrada,
  dentro del marco rojo del original.
- **LogoMark:** el corazón con «SOMOS CUIDADORES» en dos líneas. Se usa en la cabecera.

## Colores (`admin-web/src/index.css`)

| Token | Valor | Uso |
|---|---|---|
| `brand` | `#c62828` | Botones, enlaces, menú activo, foco. Contraste 5,6:1 sobre blanco (AA) |
| `brand-strong` | `#a51f1f` | Botones al pasar el ratón, trazo de latido |
| `brand-bright` | `#ef3b33` | El rojo del logotipo: corazón, marco, franja superior e icono de la app. **Solo decorativo**, nunca para texto |
| `brand-soft` | `#fdeceb` | Fondos suaves y avisos informativos |
| `ok` / `ok-soft` | `#1e6b45` / `#e2f1e8` | Estados correctos («Activo», «Libre», «Aprobada»), para no confundirlos con el rojo de la marca |
| `alert` / `alert-soft` | `#8f1d1d` / `#fbe3e1` | Errores. Siempre llevan icono de aviso, porque el rojo también es el color de la marca |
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
