# Candidato local: entrega y reconciliación de Movilidad

Este directorio es una propuesta portátil, aislada y desactivada salvo activación explícita del llamador. No forma parte del Worker, no conecta D1, no altera el alta existente, no envía correo/push ni llama servicios externos. Los datos de las pruebas son sintéticos. La API descrita aquí todavía no existe en producción o QA desplegada.

## Interfaz de código

`contract.js` exporta `createMobilityDeliveryHandler({ environment, sessions, repository, now })`. El llamador debe proporcionar todos los límites de confianza:

- `environment.mobilityDeliveryEnabled` debe ser exactamente `true` y `environment.opaqueIdKey` debe ser una clave aleatoria de servidor de al menos 32 bytes. Ausente o cualquier otro valor deja las rutas ocultas con 404. La clave HMAC se mantiene estable entre instancias/despliegues; rotarla requiere una migración coordinada de cursores y ACKs, no incluida aquí.
- `sessions.getAuthorizedStaffSession(request)` y `sessions.getAuthorizedCustomerSession(request)` deben validar sesiones vigentes en servidor, incluida revocación, y devolver `sessionId` interno y `expiresAt` en segundos epoch; una sesión inválida debe producir `null`. El adaptador de staff nunca debe emitir identidades maestras y debe declarar `isMaster: false` explícitamente; el handler rechaza cualquier otro valor. El handler vuelve a comprobar la expiración con `now()` en segundos epoch. Nunca acepta identidad o destinatario desde el cuerpo/query.
- `repository.listPending({recipientKey, actor, after, limit, maxWork})` devuelve pendientes visibles en orden binario ascendente `(booking_id, kind, created_at)`, estrictamente posteriores a `after`, y como máximo `limit` filas. El fixture D1 usa un seek de clave primaria y consulta como máximo `maxWork + 1` candidatos, con autorización y `NOT EXISTS` de ACK calculados en SQL; el último candidato detecta agotamiento. Si se agota el presupuesto y quedan candidatos, devuelve una continuación interna por la última posición examinada, incluso si la página visible está vacía. El handler la cifra para no revelar reservas ajenas. El presupuesto mide **candidatos**, no instrucciones SQLite, tiempo, lecturas físicas ni facturación D1: `LIMIT` y `EXPLAIN QUERY PLAN` no prueban una cota de CPU. Un adaptador real necesita su propio mecanismo de presupuesto y validación de índices/planes bajo carga antes de integrarse.
- `createFixtureD1Repository(db)` en `d1-repository.js` acepta una interfaz inyectada `prepare().bind().all()` y consulta exclusivamente las tablas ficticias de `d1-fixture.sql`. No conecta ni configura D1. No es un adaptador listo para el esquema privado: identidad, sesiones, índices, sincronización entre instancias y comportamiento de D1 deben revisarse en una integración separada.
- `repository.acknowledgeVisible({recipientKey, bookingId, kind, actor, acknowledgedAt})` debe devolver `true` para el primer ACK y duplicados autorizados, `false` si falta o dejó de ser visible. En una **misma transacción/operación atómica**, consulta por clave indexada, comprueba sesión vigente y no revocada, rol/aprobación/verificación actuales, asignación actual para conductor, y escribe mediante la clave única de ACK. No basta una comprobación anterior a la transacción; las instancias deben compartir la misma fuente autoritativa. `acknowledgedAt` es epoch en segundos; el adaptador SQL usa `unixepoch()` en la sentencia para validar la sesión y fechar el ACK en la misma operación, independientemente del reloj inyectado al handler.

## Contrato propuesto

- `GET /api/operator/mobility-events?limit=25&cursor=…`: sesión de admin o conductor aprobado **y** verificado. No hay rol maestro. El máximo de página es 50. Admin puede ver los seis tipos del outbox; conductor solo `assigned`, `confirmed` y `cancelled`, para reservas que aún están asignadas a ese conductor. Devuelve `{ id, bookingId, kind, createdAt }`: `bookingId` es el ID canónico para abrir el detalle por su canal autorizado y `createdAt` son segundos epoch. No se devuelve PII ni datos de otras solicitudes.
- `POST /api/operator/mobility-events/ack` con `{"eventId":"mob1_…","bookingId":"VIA-SYNTHETIC-001","kind":"assigned"}`: el handler verifica el HMAC del destinatario autenticado y el repositorio revalida atómicamente el acceso y registra el ACK por clave indexada. IDs estables son HMAC-SHA-256 versionados de la clave del destinatario, reserva y tipo. El ACK vive separado y jamás actualiza el outbox. Un evento inexistente, foráneo o que dejó de ser visible produce el mismo 404.
- `GET /api/customer/mobility-intents/{requestId}`: `requestId` debe ser UUID v4. La consulta del repositorio se limita al titular de la sesión. La respuesta mínima es `{ id, status, serviceType }`, donde `id` es el ID canónico de reserva, `serviceType` es `hourly`, y `status` es `requested`, `quoted`, `accepted`, `confirmed` o `cancelled` (no `assigned`). El UUID de intención no se expone. Una intención ajena o ausente produce el mismo 404. No se devuelven email ni hash.

La paginación usa un cursor efímero de posición `(bookingId, kind, createdAt)`, cifrado y autenticado con AES-GCM y ligado al destinatario, rol y sesión. Es distinto del ID del evento, no concede autorización y no consulta ni exige que exista o siga visible su fila de anclaje. Cada página vuelve a validar sesión, rol y visibilidad actuales. Una página puede estar vacía y tener `nextCursor` cuando quedan candidatos: continuar hasta que sea `null`, no detenerse solo por una lista vacía. Un cursor manipulado, ajeno o de otra sesión/rol produce `400 invalid_cursor`: descartar el cursor y reiniciar desde raíz, deduplicando por `id`; no repetir el cursor inválido en bucle. Las inserciones que queden antes de un cursor ya emitido se encuentran al iniciar una nueva lectura desde el principio. Tras cada ACK el cliente descarta el cursor y vuelve a leer desde el principio; tras agotar páginas también debe reiniciar en la siguiente consulta. La fuente conserva su clave booking+kind, de modo que eventos posteriores del mismo par no son distinguibles por el contrato actual.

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
node --test qa/mobility-delivery/contract.test.mjs qa/mobility-delivery/d1-repository.test.mjs
```

Las pruebas usan Node 24, `node:sqlite` y una imitación local de la interfaz D1. Comprueban autorización, aislamiento, revocación antes de la sentencia, cursores, UUID v4, planes SQLite e invariantes del transporte simulado. Una prueba hace competir dos conexiones SQLite locales sobre un archivo temporal y comprueba la idempotencia de la sentencia ACK; las pruebas restantes usan memoria. No demuestra concurrencia ni semántica entre nodos D1, ni valida integración privada, D1 remoto, Worker, APK/WEB, barrera real, comportamiento del alta existente o publicación. No hay despliegue ni preview para abrir.
