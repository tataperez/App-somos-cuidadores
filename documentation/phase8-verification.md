# Fase 8 — Tarifas y liquidaciones (resultados reales)

Fecha: 29-nov-2026. Rama `fase-8-tarifas-liquidaciones`. Decisiones de negocio: **opciones recomendadas** (revisables).

## Reglas aplicadas (opciones recomendadas)

| Tema | Regla |
|---|---|
| Horas del cliente | Se cobran las **programadas** (lo contratado), solo de servicios REALIZADOS |
| Horas del trabajador | Se pagan las **reales**, redondeadas al **cuarto de hora más próximo** (7 min → 0; 8 min → 15) |
| Suplementos | % **nocturno** por los minutos entre 22:00 y 06:00 y % **domingo/festivo**; si coinciden, se suman. Por defecto 0 % |
| Festivos | Los domingos siempre; el resto los da de alta la administración (pestaña «Festivos») |
| Km | Cliente: km que cuentan marcados «se cobran»; trabajador: los marcados «se pagan» (Fase 7) |
| Tarifa aplicable | La vigente el día del servicio más específica: persona y tipo > persona > tipo > general |
| Redondeo | Cada importe a céntimos, mitad hacia arriba |
| Ciclo | BORRADOR (recalcular, ajustes) → APROBADA (cifras fijadas) → PAGADA; o ANULADA con motivo, que libera los servicios |
| Incidencias | Sin tarifa o con km por revisar: no se puede aprobar hasta resolverlas y recalcular |
| Exportación | CSV para Excel (`;`, coma decimal, UTF-8 con BOM; fórmulas neutralizadas) y vista imprimible / PDF del navegador |

Avisos en pantalla y en el CSV: es un **cálculo interno, no una nómina ni una factura legal** (IVA, VeriFactu y
nóminas quedan fuera del alcance).

## Garantías

- **Sin doble contabilización:** índice único parcial `(service_id, party) WHERE active` en las líneas; probado con
  3 creaciones simultáneas de la misma liquidación → solo una.
- **Instantánea:** cada línea guarda minutos, km, tarifa aplicada e importes; cambiar una tarifa después no altera lo
  aprobado. Un **trigger** impide modificar o borrar líneas fuera de BORRADOR.
- **Tarifas sin solapes** del mismo ámbito (restricción `EXCLUDE` con rangos de fechas).
- Todo cambio (tarifas, festivos, liquidaciones, ajustes, aprobación, pago, anulación) queda en la auditoría.
- Solo ADMINISTRADOR (`TARIFAS_GESTIONAR`, `LIQUIDACIONES_GESTIONAR`); la coordinación recibe 403.

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Backend unitarias | `PricingTest` (8): **ejemplo del plan 80 h × 12 € + 350 km × 0,25 € = 1.047,50 €**, redondeo al cuarto de hora, suplementos nocturno + domingo y festivo entre semana, suplemento limitado a los minutos pagados, noche del cambio de hora, tarifa más específica y vigencias, validaciones, ciclo de la liquidación + todas las anteriores | **108/108 PASS** |
| Backend integración | `BillingIT` (3, PostgreSQL real y reloj controlado): liquidación del trabajador con km por revisar (no se aprueba) → revisión de km → recalcular (24,00 + 30,75) → ajuste −4,75 → aprobar → pagar → CSV; cobro al cliente por separado (horas programadas, 40,00) y cliente sin tarifa (incidencia); anular libera los servicios; cambiar la tarifa no altera lo aprobado; trigger de líneas congeladas; **creación concurrente → una sola**; tarifas solapadas (409), festivos y permisos + todas las anteriores | **44/44 PASS** |
| Frontend (Vitest) | 4 nuevas: tarifa con validación y error de solape, liquidación con incidencias → recalcular → ajuste validado → aprobar, crear borrador sin servicios, la coordinación no ve tarifas ni liquidaciones + todas las anteriores | **51/51 PASS** |
| E2E (Playwright + Edge, Docker) | Escritorio y móvil: tarifas propias de trabajadora y cliente → nueva liquidación buscando a la trabajadora → borrador de 12,00 € (1 h real × 12 €/h) → ajuste +3,50 → aprobar → marcar pagada (15,50 €) → **descarga del CSV** con ajuste y total → el mismo servicio ya no entra en otra liquidación. Un primer intento falló por una recarga de Vite en Docker al añadir archivos (transitorio); repetido sin cambios: | **2/2 PASS** (capturas revisadas) |
| Migración en la BD de desarrollo | V8 aplicada al reconstruir solo el contenedor del backend | OK (8 migraciones) |

## Limitaciones y siguientes pasos

- Las reglas de horas, redondeo y suplementos son las recomendadas; si el convenio o los contratos dicen otra cosa,
  se cambian en `Pricing` (un único sitio, con pruebas).
- El selector de cliente/trabajador busca por nombre y muestra hasta 100 resultados.
- La aplicación web ya supera 500 kB: en la Fase 11 (PWA) conviene cargar las páginas por partes.
