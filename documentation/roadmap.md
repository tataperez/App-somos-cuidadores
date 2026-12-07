# Plan de fases

> **Reemplaza** el plan anterior (Fases 1–8) por el plan maestro de 13 fases. Estado: **propuesto, pendiente de aprobación**.
> Detalle, criterios de aceptación, riesgos y decisiones: [`diagnostico-y-plan.md`](diagnostico-y-plan.md).

| Fase | Contenido | Estado |
|---|---|---|
| 1 | Auditoría del proyecto existente y arquitectura | Diagnóstico entregado. D1, D2, D3, D4 y D7 aplicadas con las opciones recomendadas. D5 aplicada (18:00, configurable). Pendientes: D8 (proveedor cloud y de correo), D9 (DPO) |
| 2 | Verificación del entorno y PostgreSQL (+ ajustes C1–C3, C6) | **Verificación ejecutada y en verde** ([resultados](phase2-verification.md)). **Completada y verificada.** C1 y C6 hechos (Spring Boot 4.1.2) |
| 3 | Autenticación y roles | **Completada y verificada** ([resultados](phase3-verification.md)). C2 (paquetes) y C3/D4 (roles en español) aplicados; D7 con la propuesta recomendada |
| 4 | Clientes y trabajadores | **Completada y verificada** ([resultados](phase4-verification.md)) |
| 5 | Servicios y asignaciones | **Completada y verificada** ([resultados](phase5-verification.md)) |
| 6 | Calendario y prevención de conflictos | **Completada y verificada** ([resultados](phase6-verification.md)) |
| 7 | Kilómetros, horas y mapas | **Completada y verificada** sin proveedor de mapas ([resultados](phase7-verification.md)). El adaptador de Google Routes u otro se conecta cuando haya clave |
| 8 | Tarifas y liquidaciones | **Completada y verificada** con las opciones recomendadas ([resultados](phase8-verification.md)) |
| 9 | Notificaciones | **Completada y verificada** ([resultados](phase9-verification.md)): en la app, correo (SMTP; proveedor real D8 al desplegar) y push (Web Push), reintentos, sin duplicados, recordatorio del día anterior (D5: 18:00). WhatsApp opcional: no incluido |
| 10 | Dashboard e informes | **Completada y verificada** ([resultados](phase10-verification.md)): panel con datos del servidor, informe de actividad y económico con CSV; cifras comprobadas contra consultas SQL independientes |
| 11 | PWA y experiencia móvil | **Completada y verificada** ([resultados](phase11-verification.md)): instalable en Android, iPhone y escritorio, avisos push con la app cerrada, sin datos en caché. Falta probarla en un móvil real con HTTPS |
| 12 | Pruebas integrales | **Completada y verificada** ([resultados](phase12-verification.md)): 24 casos en verde; recorrido integral de una semana, barrido de seguridad de toda la API (264 comprobaciones) y cambios de hora de punta a punta |
| 13 | Despliegue en producción | — |
