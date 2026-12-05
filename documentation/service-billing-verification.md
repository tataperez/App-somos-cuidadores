# Facturación de servicios por tiempo trabajado y km — resultados reales

Fecha: 5-dic-2026. Rama `facturacion-servicios`. Decisiones: **opciones recomendadas** (revisables).

Se ha ampliado el módulo de facturación de la Fase 8 (tarifas, liquidaciones de trabajadores y cobros a clientes);
no se ha duplicado nada ni se ha tocado la asignación de servicios.

## Reglas aplicadas

| Tema | Regla |
|---|---|
| Fórmula | `TOTAL = HORAS TRABAJADAS × PRECIO HORA DEL DÍA + KM RECORRIDOS × PRECIO KM`, para el cliente y, por separado y con su propia tarifa, para el trabajador |
| Tarifa de cobro al cliente | **24,20 €/h** de lunes a viernes, **31,19 €/h** sábados y domingos, **0,50 €/km**. Precargada como tarifa general de cliente desde el 1-ene-2026 (se cambia en «Tarifas»; puede haber tarifas por cliente o por tipo de servicio) |
| Festivos entre semana | **Precio de fin de semana** (los festivos se dan de alta en «Tarifas → Festivos») |
| Horas | Las **reales** (entrada y salida fichadas o registradas por la oficina), redondeadas al cuarto de hora más próximo. Cambia la regla de la Fase 8, que cobraba al cliente las programadas |
| Servicio que cruza la medianoche | Cada tramo a su precio (viernes 23:00 → sábado 01:00 = 1 h × 24,20 + 1 h × 31,19). El redondeo se reparte en proporción a lo trabajado en cada tramo |
| Km | Los km reales que cuentan (Fase 7): los recorridos durante el servicio se cobran al cliente y se pagan al trabajador una vez revisados; el desplazamiento entre servicios se paga al trabajador y no se cobra al cliente |
| Histórico | Al aprobar, cada línea guarda horas, horas de fin de semana, km, tarifa y precios aplicados e importes; cambiar una tarifa después no altera lo aprobado |
| Sin cobros duplicados | Un servicio solo puede estar en un cobro activo y en una liquidación activa (índice único); los pagos no se pueden modificar ni borrar (trigger) |
| Pagos | Pagos parciales o totales con fecha, forma de pago y referencia; no pueden superar lo pendiente ni ser futuros; al cubrir el total la liquidación pasa a **PAGADA**. Con pagos ya no se puede anular |
| Rentabilidad | Lo cobrado al cliente − lo pagado al trabajador, por servicio, trabajador y mes. Cuenta lo liquidado y, si aún no lo está, el cálculo provisional. Los ajustes manuales no se reparten por servicio |

## Dónde se ve

- **Ficha del servicio realizado → Facturación** (solo administración): cobro al cliente y pago al trabajador por
  separado (duración, tarifa aplicada por tramo, coste del tiempo, km × precio, coste del desplazamiento, total),
  si es provisional o está en una liquidación, y la rentabilidad.
- **Liquidaciones**: cada línea con horas, tarifa aplicada, coste del tiempo, desplazamiento y total; registro de
  cobros/pagos parciales; Excel (CSV) con esas columnas y los pagos.
- **Cobros pendientes**: cuentas por cobrar (y pagos pendientes a trabajadores) con total pendiente.
- **Informes**: ingresos (tiempo y km), coste, rentabilidad, km cobrados y pagados, cobrado en el periodo y
  pendiente de cobro; por mes, por trabajador y por servicio.

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Backend unitarias | `PricingTest` (16): **ejemplo de la especificación (martes, 2 h, 10 km = 48,40 + 5,00 = 53,40 €)**, los cinco días laborables, sábado (62,38 + 5,00) y domingo (3,5 h = 109,17), festivo entre semana, cruce de medianoche viernes→sábado y domingo→lunes (55,39), duración real redondeada (1 h 52 → 1 h 45; 1 h 53 → 2 h; también en fin de semana), km con decimales (12,35 km → 6,18 €), cliente y trabajador por separado, pagos parciales y estados + todas las anteriores (ArchUnit incluido) | **126/126 PASS** |
| Backend integración (PostgreSQL real) | `FinanceIT` (4): tarifa general de la migración; martes 53,40 € y sábado 67,38 € con detalle del cálculo; trabajador por separado (26,50 y 30,50) y rentabilidad; servicio sin realizar sin cálculo; cobro aprobado con la instantánea; **segundo cobro de los mismos servicios rechazado**; cuentas por cobrar; pago parcial, exceso y fecha futura rechazados, pago del resto → PAGADA; trigger de pagos inmutables; informe del periodo (ingresos, coste, km, cobrado, por trabajador y por servicio); festivo al precio de fin de semana; la coordinación no ve importes. `BillingIT` actualizado a las horas reales y la tarifa general + todas las anteriores | **57/57 PASS** |
| Frontend (Vitest) | `billing.test.tsx` (5): sección Facturación de la ficha, línea con tramo de fin de semana y cobro parcial validado, cuentas por cobrar, informe, precio de fin de semana en la tarifa + todas las anteriores | **65/65 PASS** |
| E2E (Playwright + Edge, Docker con V11) | Regresión de liquidaciones de la Fase 8 (ahora con «Registrar pago») | **2/2 PASS** |
| E2E | `finance.spec.ts`, escritorio y móvil: servicio de 2 h reales con 10 km → ficha con el detalle del cálculo (se ejecutó en **sábado**: 2 h × 31,19 € + 10 km × 0,50 € = **67,38 €**); cobro al cliente → aprobar → cobro parcial de 20 € por Bizum → aparece en «Cobros pendientes» con 47,38 € → cobro del resto → PAGADA con 2 cobros → aparece en «Informes» | **2/2 PASS** (capturas revisadas) |

Incidencia durante la verificación: al ampliar el CSV quedaron dos saltos de línea mal escritos en el código; la
compilación incremental no lo detectó y `BillingIT` falló al descargar el CSV. Corregido y verificado (57/57).

Mejora tras revisar las capturas: en «Informes», las columnas de texto se alineaban a la derecha como las cifras;
corregido.

## Pendiente o a decidir

- **Tarifas de los trabajadores**: la especificación solo da las del cliente. Hasta que se creen en «Tarifas», el
  pago al trabajador sale «Sin tarifa» (0 €) y la rentabilidad aparece al 100 %.
- **Festivos entre semana** al precio de fin de semana y **redondeo al cuarto de hora**: opciones recomendadas;
  se pueden cambiar.
- No es una factura legal (IVA, numeración, VeriFactu): calcula importes para su revisión.
