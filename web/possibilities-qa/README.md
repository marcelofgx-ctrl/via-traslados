# Posibilidades — candidato QA #155 (22/12/2026)

Base web verificada 1.2.8: e93f1a9f6429495a8bfdbdf90f75fb50038b109d. 
Esta página es autónoma, no sustituye el índice ni la navegación existente. No tiene conexiones a producción, persistencia ni envíos. La confirmación es expresamente simulada. Abrir index.html localmente. Pruebas: pip install playwright==1.57.0; python -m playwright install chromium webkit; VIA_BROWSER_ENGINE=chromium python web/possibilities-qa/test.py (repetir con webkit).

## Decisiones aprobadas por Marcelo
- Solapa Posibilidades: Aeropuerto, Eventos, Tu Envío, Movilidad personalizada. Los tres primeros muestran Próximamente.
- Solicitud formal por API y alerta en APK, no WhatsApp.
- Antelación mínima 24 h reales, hora local America/Montevideo.
- Por horas 2/4/8 h; media jornada 4 h o jornada 8 h; franja personalizada, incluso cambio de fecha (1–24 h en incrementos de 30 minutos).
- Inicialmente se aceptan todas las franjas válidas para revisión humana; no se garantiza disponibilidad. Posteriormente incorporar disponibilidad de agenda y filtrado sin convertir solicitudes en reservas confirmadas.
- Sin nuevos servicios de pago, créditos, dependencias de imágenes remotas ni CPU de renderizado en servidor. Atlas WebP incluido (~202 KB binario).

## Integración posterior obligatoria (no implementada todavía)
1. Recuperar exactamente el origen de API productiva tras la reparación Gmail; no reemplazarlo con un candidato histórico. Reutilizar el contrato horario del QA via-hourly-service-v31-qa-20261125 y sus 120 pruebas (incluye idempotencia y solapamientos), adaptando sólo las diferencias a la fuente recuperada. No aplicar la migración histórica destructiva 005 a producción.
2. Contrato request separado de viaje punto a punto: serviceType=hourly, requestId UUID idempotente, origen real, date/time local y zona, requestedDurationMinutes, modalidad, pasajeros/equipaje e itinerario opcional. Mantener autenticación existente, evitar destino ficticio. API valida antelación, duración, límites, identidad y contenido antes de escribir. Mantener estados pendiente/cotizada/confirmada/cancelada y las transiciones existentes; no asignar ni reservar conductor en pendiente. En cotización/asignación/confirmación verificar conflicto de agenda de forma atómica con traslados ordinarios; confirmar una sola vez; preservar comisiones y permisos.
3. Revisar la estructura D1 real de manera no destructiva y crear candidatos aditivos en D1 QA si necesita migración. Preservar recuperación de datos y versión anterior. No acceder a D1 productiva para escritura sin autorización.
4. Alertar a todo el equipo por canal existente de la APK, un único evento por requestId, con fecha/fin, duración y detalles; permitir abrir el registro, cotizar, asignar conductor y actualizar agenda. Verificar en QA con dos operadores, duplicados, conflictos mixtos y actual cliente APK. Si necesita cambios, preparar fuente APK separada y solicitar autorización antes de compilar/publicar. Mantener notificaciones y Gmail de reservas.
5. Integrar la nueva pantalla sólo con coordinación de la rama de navegación actual; conservar reservas, Mis reservas, perfil, idiomas, diseño y versión desplegada. No hacer cambios superpuestos con el PR de Copilot. El envío simulado debe sustituirse por el flujo real únicamente al tener API QA funcional.
6. QA funcional E2E: solicitud web válida, API y D1 QA, alerta recibida en dispositivo QA, cotización, confirmación y agenda; antelación exacta, cambio de día, rechazo de datos no válidos, reenvío y carrera; regresión de traslado ordinario y Gmail sin envío comercial real. No reducir las pruebas ya aprobadas.
7. Publicación separada: autorización explícita, evidencia y enlace a versión de QA, snapshot verificable, rollback acordado por componente. No modificar OAuth Gmail ni WEB/API/D1/APK productivos por este PR. 

Issue #155 mantiene la trazabilidad. El criterio de éxito no es la simulación: es la solicitud real en APK y la agenda coherente en QA.
