# Posibilidades — candidato QA #155 (22/12/2026)

Base web verificada 1.2.8: e93f1a9f6429495a8bfdbdf90f75fb50038b109d. 
Esta página es autónoma y no sustituye el índice ni la navegación existente. No contiene endpoint ni credenciales y, sin configuración QA y sesión autorizada, bloquea el envío explícitamente. No hay integración productiva ni confirmación simulada.

## Adaptador QA

El anfitrión privado y autorizado debe inyectar `window.viaMobilityQA` en memoria, con `isAuthenticated()` que resuelva `true` solo para una sesión de cliente verificada y `request(path, options)` que devuelva un `Response` HTTP usando el transporte y la sesión existentes de ese entorno. El adaptador debe respetar `options.signal`, enviar la autenticación existente sin exponerla en URL, bundle ni storage adicional, y dirigir las peticiones exclusivamente al servicio QA autorizado. No incluir configuración privada en este repositorio. Sin adaptador, sesión o `crypto.randomUUID` en contexto seguro, no se envía. El código llama únicamente `POST /api/requests`; no usa el candidato histórico como servicio.

Se envían los campos sanitizados especificados en #159, incluido `requestId` UUID, sin destino ni datos de identidad. Se acepta `201` con estado `requested`, o `200` con `replayed: true`; ambos requieren `id` y `serviceType: hourly`. El UUID permanece en memoria mientras se reintenta el mismo formulario, incluso si vence el límite de antelación tras un envío incierto. Cambiar los datos inicia otro intento; recargar la página pierde el UUID, por lo que no debe recargarse durante un resultado incierto. El servidor debe aplicar idempotencia por cuenta y validar el contrato y el plazo; el cliente no garantiza el resultado tras un timeout ni verifica por sí solo la identidad del servicio.

La maqueta anterior ofrecía cinco valijas y recogida de tres caracteres; ahora admite hasta cuatro valijas y exige cuatro caracteres, según el normalizador previo. La modalidad es solo presentación: el contrato sanitizado transmite minutos, no una etiqueta adicional.

La revisión del candidato QA desplegado, su autenticación privada y el contrato definitivo siguen pendientes. El mismo transporte inyectable permite parametrizar futuras operaciones; no se han inventado ni conectado rutas, campos, presentación de cotizaciones o aceptación, ni se verifica agenda desde esta página. La asignación/confirmación y el control de solapamientos corresponden al servicio autorizado, no a este formulario.

Pruebas locales existentes: `pip install playwright==1.57.0`, `python -m playwright install chromium webkit` y, desde la raíz, `VIA_BROWSER_ENGINE=chromium python web/possibilities-qa/test.py` y `VIA_BROWSER_ENGINE=chromium python web/possibilities-qa/test_submission.py`; repetir con `webkit`. Los tests trabajan sin red externa, con respuestas sintéticas y un servidor HTTP local; no acreditan un servicio QA real ni producción. Las capturas locales se escriben en `/tmp`.

## Decisiones aprobadas por Marcelo
- Solapa Posibilidades: Aeropuerto, Eventos, Tu Envío, Movilidad personalizada. Los tres primeros muestran Próximamente.
- Solicitud formal por API y alerta en APK, no WhatsApp.
- Antelación mínima 24 h reales, hora local America/Montevideo.
- Por horas 2/4/8 h; media jornada 4 h o jornada 8 h; franja personalizada, incluso cambio de fecha (1–24 h en incrementos de 30 minutos).
- Inicialmente se aceptan todas las franjas válidas para revisión humana; no se garantiza disponibilidad. Posteriormente incorporar disponibilidad de agenda y filtrado sin convertir solicitudes en reservas confirmadas.
- Sin nuevos servicios de pago, créditos, dependencias de imágenes remotas ni CPU de renderizado en servidor. Atlas WebP incluido (~202 KB binario).

## Integración posterior obligatoria (no implementada todavía)
1. Verificar el contrato y el entorno QA privado antes de conectar. El backend horario histórico es evidencia, no un candidato conectado ni prueba del servicio actual. No aplicar la migración histórica destructiva 005 a producción.
2. Confirmar el contrato real separado del viaje punto a punto antes de conectar. Mantener autenticación existente, evitar destino ficticio y validar antelación, duración, límites, identidad y contenido en la API. Solicitud, cotización y aceptación no bloquean agenda; asignación/confirmación sí deben controlar solapamientos atómicamente. No trasladar la semántica de asignación al cotizar del candidato histórico.
3. Revisar la estructura D1 real de manera no destructiva y crear candidatos aditivos en D1 QA si necesita migración. Preservar recuperación de datos y versión anterior. No acceder a D1 productiva para escritura sin autorización.
4. Alertar a todo el equipo por canal existente de la APK, un único evento por requestId, con fecha/fin, duración y detalles; permitir abrir el registro, cotizar, asignar conductor y actualizar agenda. Verificar en QA con dos operadores, duplicados, conflictos mixtos y actual cliente APK. Si necesita cambios, preparar fuente APK separada y solicitar autorización antes de compilar/publicar. Mantener notificaciones y Gmail de reservas.
5. Integrar la nueva pantalla sólo con coordinación de la rama de navegación actual; conservar reservas, Mis reservas, perfil, idiomas, diseño y versión desplegada. Conectar únicamente tras verificar la API QA funcional y su sesión privada.
6. QA funcional E2E: solicitud web válida, API y D1 QA, alerta recibida en dispositivo QA, cotización, confirmación y agenda; antelación exacta, cambio de día, rechazo de datos no válidos, reenvío y carrera; regresión de traslado ordinario y Gmail sin envío comercial real. No reducir las pruebas ya aprobadas.
7. Publicación separada: autorización explícita, evidencia y enlace a versión de QA, snapshot verificable, rollback acordado por componente. No modificar OAuth Gmail ni WEB/API/D1/APK productivos por este PR. 

Issue #155 mantiene la trazabilidad. El criterio de éxito no es la simulación: es la solicitud real en APK y la agenda coherente en QA.
