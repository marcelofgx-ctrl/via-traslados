# Posibilidades — candidato QA #155 (22/12/2026)

Base web verificada 1.2.8: e93f1a9f6429495a8bfdbdf90f75fb50038b109d. 
Esta página es autónoma y no sustituye el índice ni la navegación existente. No contiene endpoint ni credenciales y, sin configuración QA y sesión autorizada, bloquea el envío explícitamente. No hay integración productiva ni confirmación simulada.

## Adaptador QA

El anfitrión privado y autorizado debe inyectar `window.viaMobilityQA` en memoria. Contrato obligatorio del adaptador, aún no implementado para un servicio real:

- `getSessionKey()` devuelve un UUID v4 aleatorio, no secreto y no derivado de datos personales, estable durante una misma generación de sesión incluso tras recargar; debe cambiar al cambiar cuenta o generación. `subscribeSessionChanges(callback)` debe notificar **sincrónicamente** antes de exponer otra sesión, también si se cierra o vence. No usar identificadores de cuenta, tokens ni cookies como clave.
- `withAttemptLock(callback)` debe ejecutar el callback bajo exclusión mutua para este origen entre pestañas y ventanas durante el envío; debe liberar el bloqueo ante error. El adaptador y el servicio son responsables de asegurar que `isAuthenticated(expectedSession)` y `request(path, options, expectedSession)` usen exclusivamente la generación esperada y nunca envíen bajo otra sesión. `request` devuelve un `Response`, respeta `options.signal` y usa solo la sesión y el servicio QA autorizados, sin exponer credenciales en URL, bundle ni storage adicional.

Sin estos métodos obligatorios, sesión válida, `localStorage` utilizable o `crypto.randomUUID` en contexto seguro, no se envía. El candidato privado no es accesible directamente desde el navegador por CORS y una barrera independiente; no hay URL ni credenciales configuradas. No usa el backend histórico como servicio. Guardar o borrar manualmente los datos de navegación destruye esta protección local; su eliminación, otro dispositivo u otro navegador no permiten detectar intentos previos. La comprobación de unicidad del servidor sigue siendo indispensable.

El alta envía `mobilityMode` (`hours`, `day`, `custom`), `requestId` UUID v4, origen recortado de 4–200 caracteres, fecha, hora, pasajeros, valijas, minutos e itinerario opcional, sin destino ni datos de identidad. `hours` admite 120/240/480 minutos, `day` 240/480 y `custom` 60–1440 en incrementos de 30. El fingerprint del servicio incluye modalidad. Se valida `201` con estado `requested`, o `200` con `replayed: true` y estado `requested`, `quoted`, `accepted`, `confirmed` o `cancelled`. Ambos requieren `id` y `serviceType: hourly`; el identificador se muestra como texto. El intervalo permitido es desde exactamente 24 horas hasta exactamente 366 días reales de antelación. Los reintentos ya enviados conservan su UUID y no se bloquean por vencer esos límites.

Antes de enviar se guarda en `localStorage` un marcador con **solo** el UUID del intento y el UUID opaco de sesión, sin trayecto, nombre, notas ni credenciales. Mientras el resultado sea incierto, únicamente se permite reintentar el formulario idéntico en memoria y la misma generación de sesión. Editar o recargar bloquea todo nuevo envío: el servicio no dispone de consulta por UUID ni lo devuelve en el listado, y no puede inferirse ausencia desde una lista limitada. Una respuesta válida al replay idéntico elimina el marcador. Un error 400/401/403/409 tampoco lo elimina automáticamente, ya que un envío anterior podría haber tenido resultado incierto. Cambiar de sesión oculta el formulario anterior y nunca entrega el intento a la cuenta nueva.

Si la generación original vence o no puede recuperarse, esta página no permite que otra generación lea o libere el intento. La recuperación entre sesiones requiere un procedimiento privado autorizado, todavía no especificado, que compruebe el resultado con el titular antes de retirar la protección local. No borrar datos del navegador ni iniciar una solicitud equivalente mientras siga incierto.

La maqueta anterior ofrecía cinco valijas y recogida de tres caracteres; ahora admite hasta cuatro valijas y exige recogida de 4–200 caracteres.

Tras una respuesta válida, «Ver solicitud QA» abre el componente de titular usando el mismo adaptador de sesión. Consulta `GET /api/requests/{id}`, presenta estado y cotización, permite aceptar solo `quoted` y cancelar solo `requested`/`quoted`/`accepted`, y ofrece un listado filtrado de `GET /api/customer/bookings` sin modificar traslados ordinarios. Tras cada acción, incluso conflicto o timeout, relee el detalle antes de permitir otra. No hay acceso ni conciliación por UUID en el listado. El componente borra contenido al cambiar sesión; el adaptador debe garantizar titularidad y generación esperada en cada petición. La asignación/confirmación y el control de solapamientos corresponden al servicio autorizado, no a este formulario.

Pruebas locales existentes: `pip install playwright==1.57.0`, `python -m playwright install chromium webkit` y, desde la raíz, `VIA_BROWSER_ENGINE=chromium python web/possibilities-qa/test.py`, `VIA_BROWSER_ENGINE=chromium python web/possibilities-qa/test_submission.py` y `VIA_BROWSER_ENGINE=chromium python web/possibilities-qa/test_owner.py`; repetir con `webkit`. Los tests trabajan sin red externa, con respuestas sintéticas y un servidor HTTP local; no acreditan un servicio QA real ni producción. Las capturas locales se escriben en `/tmp`.

Revisión de `e14911b` (23/12/2026): Chromium local aprobó 258 comprobaciones visuales y 158 funcionales, con red externa bloqueada. WebKit no pudo iniciarse por bibliotecas del sistema ausentes; queda pendiente repetir ambas pruebas en ese motor para este candidato. No se ha comprobado el adaptador privado ni un servicio conectado.

Revisión posterior del contrato HTTP (23/12/2026): Chromium local aprobó 258 comprobaciones visuales, 191 de solicitud y 72 del titular, con transporte sintético y red externa bloqueada. WebKit no pudo iniciarse porque su ejecutable no está instalado en este entorno. No se ha probado el candidato remoto, su barrera ni su sesión privada.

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
