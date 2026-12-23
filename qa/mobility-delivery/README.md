# Candidato local: entrega y reconciliación de Movilidad

Este directorio es una propuesta portátil, aislada y desactivada salvo activación explícita del llamador. No forma parte del Worker, no conecta D1, no altera el alta existente, no envía correo/push ni llama servicios externos. Los datos de las pruebas son sintéticos. La API descrita aquí todavía no existe en producción o QA desplegada.

## Interfaz de código

`contract.js` exporta `createMobilityDeliveryHandler({ environment, sessions, repository, now })`. El llamador debe proporcionar todos los límites de confianza:

- `environment.mobilityDeliveryEnabled` debe ser exactamente `true` y `environment.opaqueIdKey` debe ser una clave aleatoria de servidor de al menos 32 bytes. Ausente o cualquier otro valor deja las rutas ocultas con 404. La clave HMAC se mantiene estable entre instancias/despliegues; rotarla requiere una migración coordinada de cursores y ACKs, no incluida aquí.
- `sessions.getAuthorizedStaffSession(request)` y `sessions.getAuthorizedCustomerSession(request)` deben validar sesiones vigentes mediante el mecanismo del entorno que integre esta propuesta; una sesión expirada debe producir `null`. El código nunca acepta identidad o destinatario desde el cuerpo/query.
- El repositorio es inyectado. Sus métodos están ejercitados con una implementación sintética en `contract.test.mjs`; la visibilidad de cada consulta debe derivarse de los parámetros construidos desde la sesión. Para feed, `listOutbox` debe devolver solo filas del ámbito de visibilidad del operador autenticado, ordenadas por `(booking_id, kind, created_at)` y estrictamente posteriores a `after`. `findOutboxByOpaqueId` debe aplicar el mismo ámbito. El handler vuelve a validar asignación de conductores al leer y al confirmar.
- `acknowledgeOnce` debe usar una escritura atómica con la clave única del DDL propuesto. Una restricción de unicidad (no un read-then-write) hace concurrentes los ACK idempotentes.

## Contrato propuesto

- `GET /api/operator/mobility-events?limit=25&cursor=…`: sesión de admin verificada, o conductor aprobado y verificado. No hay rol maestro. El máximo de página es 50. Admin puede ver los seis tipos del outbox; conductor solo `assigned`, `confirmed` y `cancelled`, para reservas que aún están asignadas a ese conductor. Devuelve únicamente `{ id, kind, createdAt }`; el detalle requiere el canal autorizado ya existente. No se devuelve `booking_id`, PII ni datos de otras solicitudes.
- `POST /api/operator/mobility-events/ack` con `{"eventId":"mob1_…"}`: vuelve a obtener identidad y visibilidad en servidor y responde igual para el primer ACK y sus reintentos. IDs estables son HMAC-SHA-256 versionados de la clave del destinatario autenticado, reserva y tipo; no codifican esos valores. El ACK vive en almacenamiento separado y jamás actualiza el outbox. Un evento inexistente, foráneo o que dejó de ser visible produce el mismo 404.
- `GET /api/customer/mobility-intents/{requestId}`: `requestId` debe ser UUID v4. La consulta del repositorio se limita al titular de la sesión. La respuesta mínima es `{ id, status, service }`; una intención ajena o ausente produce el mismo 404. No se devuelven email ni hash.

La paginación usa cursor por evento visible y orden lexicográfico estable por la clave del outbox, nunca un watermark temporal. Por ello no pierde eventos que comparten segundo ni depende de timestamps monotónicos; inserciones que queden antes de un cursor ya emitido se encuentran al iniciar una nueva lectura desde el principio. La fuente conserva su clave booking+kind, de modo que eventos posteriores del mismo par no son distinguibles por el contrato actual. Si una lectura incluye más elementos que el límite, el cursor apunta al último elemento devuelto; reintentar una página no modifica estado. Clientes pueden deduplicar por `id`.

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
