# Candidato local: entrega y reconciliación de Movilidad

Este directorio es una propuesta portátil, aislada y desactivada salvo activación explícita del llamador. No forma parte del Worker, no conecta D1, no altera el alta existente, no envía correo/push ni llama servicios externos. Los datos de las pruebas son sintéticos. La API descrita aquí todavía no existe en producción o QA desplegada.

## Interfaz de código

`contract.js` exporta `createMobilityDeliveryHandler({ environment, sessions, repository, now })`. El llamador debe proporcionar todos los límites de confianza:

- `environment.mobilityDeliveryEnabled` debe ser exactamente `true` y `environment.opaqueIdKey` debe ser una clave aleatoria de servidor de al menos 32 bytes. Ausente o cualquier otro valor deja las rutas ocultas con 404. La clave HMAC se mantiene estable entre instancias/despliegues; rotarla requiere una migración coordinada de cursores y ACKs, no incluida aquí.
- `sessions.getAuthorizedStaffSession(request)` y `sessions.getAuthorizedCustomerSession(request)` deben validar sesiones vigentes en servidor, incluida revocación, y devolver `sessionId` interno y `expiresAt` en segundos epoch; una sesión inválida debe producir `null`. El handler vuelve a comprobar la expiración con `now()` en segundos epoch. Nunca acepta identidad o destinatario desde el cuerpo/query.
- `repository.listPending({recipientKey, actor, after, limit, maxWork})` solo devuelve pendientes visibles en orden binario ascendente `(booking_id, kind, created_at)`, estrictamente posteriores a `after`, y como máximo `limit` filas. Debe aplicar el anti-join ACK y visibilidad **antes** del límite. El adaptador debe imponer un presupuesto real de trabajo de `maxWork` (256) con índices/estructura de pendientes apropiados y fallar cerradamente si no puede cumplirlo; no debe recorrer el historial completo ni filtrar ACKs en el handler. Es un requisito para la futura integración, no una garantía demostrada por el repositorio sintético en memoria.
- `repository.findVisibleEvent({bookingId, kind, actor})` hace una búsqueda indexada por la clave única del outbox y vuelve a comprobar la visibilidad. El cursor incluye esos campos y un ID firmado por destinatario; no requiere resolver hashes recorriendo eventos. `actor` procede exclusivamente de la sesión, pero el repositorio debe revalidar sesión, rol, aprobación, verificación y asignación actuales.
- `repository.acknowledgeVisible({recipientKey, bookingId, kind, actor, acknowledgedAt})` debe devolver `true` para el primer ACK y duplicados autorizados, `false` si falta o dejó de ser visible. En una **misma transacción/operación atómica**, consulta por clave indexada, comprueba sesión vigente y no revocada, rol/aprobación/verificación actuales, asignación actual para conductor, y escribe mediante la clave única de ACK. No basta una comprobación anterior a la transacción; las instancias deben compartir la misma fuente autoritativa. `acknowledgedAt` es epoch en segundos.

## Contrato propuesto

- `GET /api/operator/mobility-events?limit=25&cursor=…`: sesión de admin o conductor aprobado **y** verificado. No hay rol maestro. El máximo de página es 50. Admin puede ver los seis tipos del outbox; conductor solo `assigned`, `confirmed` y `cancelled`, para reservas que aún están asignadas a ese conductor. Devuelve `{ id, bookingId, kind, createdAt }`: `bookingId` es el ID canónico para abrir el detalle por su canal autorizado y `createdAt` son segundos epoch. No se devuelve PII ni datos de otras solicitudes.
- `POST /api/operator/mobility-events/ack` con `{"eventId":"mob1_…","bookingId":"VIA-SYNTHETIC-001","kind":"assigned"}`: el handler verifica el HMAC del destinatario autenticado y el repositorio revalida atómicamente el acceso y registra el ACK por clave indexada. IDs estables son HMAC-SHA-256 versionados de la clave del destinatario, reserva y tipo. El ACK vive separado y jamás actualiza el outbox. Un evento inexistente, foráneo o que dejó de ser visible produce el mismo 404.
- `GET /api/customer/mobility-intents/{requestId}`: `requestId` debe ser UUID v4. La consulta del repositorio se limita al titular de la sesión. La respuesta mínima es `{ id, status, serviceType }`, donde `id` es el ID canónico de reserva, `serviceType` es `hourly`, y `status` es `requested`, `quoted`, `accepted`, `confirmed` o `cancelled` (no `assigned`). El UUID de intención no se expone. Una intención ajena o ausente produce el mismo 404. No se devuelven email ni hash.

La paginación usa cursor efímero por evento visible y orden lexicográfico estable por la clave del outbox, nunca un watermark temporal. Las inserciones que queden antes de un cursor ya emitido se encuentran al iniciar una nueva lectura desde el principio. Tras cada ACK el cliente descarta el cursor y vuelve a leer desde el principio; tras agotar páginas también debe reiniciar en la siguiente consulta. La fuente conserva su clave booking+kind, de modo que eventos posteriores del mismo par no son distinguibles por el contrato actual. Clientes pueden deduplicar por `id`.

El APK futuro debe consumir `bookingId` al abrir el detalle autorizado y enviar `eventId`, `bookingId` y `kind` al confirmar. Esta propuesta no modifica ni prueba el APK; su adaptación y verificación corresponden a integración privada posterior.

El POST de alta y su idempotencia no cambian. Si la consulta de intención devuelve 404 mientras el POST original aún puede estar en vuelo, el cliente **no debe crear otro UUID ni volver a dar de alta**. Debe esperar y consultar el mismo UUID; si debe reintentar el alta, enviar exactamente el mismo `requestId` y el mismo contenido idempotente según el contrato de alta existente. La reconciliación debe mantener ese UUID y consultar al titular autenticado; un 404 por sí solo no prueba que la petición anterior no vaya a completarse.

## Propuesta de almacenamiento aditivo

`ack-fixture.sql` es DDL ilustrativo para una tabla de ACK y un outbox ficticio; no contiene esquema privado ni se ejecuta contra D1. La clave única implementa idempotencia por destinatario/reserva/tipo sin modificar ni borrar outbox. El repositorio debe almacenar `recipient_key` derivado en servidor, no una identidad recibida del cliente.

## Transporte privado a especificar en una integración posterior

No se implementa un proxy ni un endpoint de transporte en este candidato. Para una integración privada posterior, el contrato debe exigir:

1. Mismo origen o llamada servidor-a-servidor detrás de una barrera de acceso. La credencial de barrera se guarda y verifica solo en servidor, no en bundle WEB/APK, query strings o logs.
2. Allowlist cerrada de `GET` para feed/intención y `POST` solo para ACK, con rutas exactas, autenticación de sesión y mínimo privilegio. No se habilita CORS general ni se usa la barrera como bypass de CORS.
3. Límites de tamaño de cuerpo, consultas, páginas y frecuencia; errores genéricos sin filtrar existencia de datos ajenos. No registrar credenciales, tokens ni cuerpos sensibles.
4. Pruebas contra transportes falsos en memoria, sin fetch/red ni secretos reales. La batería aquí solo comprueba esa política como modelo local; no demuestra que un proxy exista o sea seguro.

## Validación local y límites

Ejecutar las pruebas sintéticas con:

```bash
node --test qa/mobility-delivery/contract.test.mjs
```

Las pruebas comprueban autorización, aislamiento, ACK repetidos/concurrentes, cursores, revocación, UUID v4 e invariantes del transporte simulado. El DDL se evaluó por separado en una base SQLite `:memory:` sintética. No validan integración privada, D1, Worker, APK/WEB, barrera real, comportamiento del alta existente ni publicación. No hay despliegue ni preview para abrir.
