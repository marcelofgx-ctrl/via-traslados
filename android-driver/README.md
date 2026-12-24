# Vía Traslados – APK conductor QA

Aplicación Android Java **independiente** del proyecto Quick Trip, conectada exclusivamente con `via-traslados-api`. Se crea en la rama `android-conductor-qa` y **no** modifica el backend ni la web pública.

**Características:** clave privada ingresada manualmente (no se almacena), solicitudes nuevas, cotizaciones en pesos uruguayos, ofertas enviadas, reservas aceptadas, gestión de estados del viaje, mapa/ruta mediante Google Maps, llamada al teléfono del pasajero, historial y actualización cada 20 segundos mientras la app está visible.

**Nuevo en QA v0.2.0:** al detectar un presupuesto aceptado por el pasajero, aparece una tarjeta blanca desde abajo con recorrido e importe, y accesos a «Ver reserva» e «Ir a confirmar». El conductor debe confirmar expresamente: el aviso nunca confirma el viaje por sí solo. Un indicador en la barra superior muestra el número de propuestas aceptadas todavía pendientes; el aviso se muestra una sola vez por reserva en ese dispositivo.

**Limitaciones QA:** los mensajes y notificaciones push remotas con la APK cerrada no están implementados. El aviso local funciona solo cuando la aplicación está abierta y puede consultar las reservas. No hay pagos, asignación automática de conductores, comisiones ni cálculo automático de precios. La ruta abre la app Google Maps para mostrar indicaciones. El panel depende del API y su secreto `OPERATOR_KEY_HASH`, no incluido en el código ni en la APK. El pasajero acepta una oferta desde la web.

**Compilación:** GitHub Actions compila `android-driver/app/build/outputs/apk/debug/app-debug.apk`. Para instalar habilitá «Instalar apps desconocidas» únicamente para el origen que uses. La APK de depuración es para pruebas internas, no para Play Store ni distribución pública.

**Seguridad:** HTTPS obligatorio, login en memoria, no copias de clave a disco, `allowBackup=false`, sin acceso a contactos ni ubicación ni cámara, sin permisos de llamadas directas. Usa `ACTION_DIAL` para mostrar el número y deja la llamada en manos de la persona.

## Movilidad personalizada: candidato desconectado

`MobilityRepositoryQa` y `MobilityJsonQa` implementan el contrato de listado,
detalle administrativo y acciones comunicado para QA, mediante transporte y
candidatos de conductor inyectables. La interfaz Android y el adaptador de
notificaciones siguen desactivados por defecto: no hay proveedor, URL,
credencial ni conexión configurada. El conductor solo recibe filas asignadas y
no consulta el detalle administrativo; las acciones exigen administración y
capacidades del listado, además de autorización en servidor. Las respuestas
parciales se validan y requieren una nueva lectura de detalle. Tras 409,
timeout o error del servidor también se intenta leer el detalle y, si falla,
se bloquean reintentos hasta refrescarlo. Cotizar y aceptar no asignan conductor.

El contrato de eventos y ACK de PR #165 es **propuesto y no está desplegado**.
El consumidor usa un transporte inyectable sin configuración de red por defecto
y solo se ha probado con respuestas sintéticas. `MobilityEventStoreQa` conserva
deduplicación por entorno, destinatario e identificador de evento, no el cursor.
Cada exploración empieza desde la raíz y avanza incluso tras un ACK o una página
vacía; el trabajo está limitado a cuatro páginas por ciclo. Una exploración
incompleta conserva el cursor opaco solo en memoria de la instancia, ligado a
entorno, identidad, rol y generación de sesión. Se borra al completar, ante
`invalid_cursor`, cambio o revocación de sesión, o al llamar `disable()` al
desactivar QA; el integrador debe descartar la instancia al desactivar QA.
Tras completar se vuelve a la raíz en el siguiente ciclo, para detectar eventos
tardíos anteriores al cursor. Si falla el ACK se vuelve a leer la misma página.
La publicación y el registro
local preceden al ACK; si falla el ACK se reintenta sin volver a notificar.
El aviso genérico se basa en el feed autorizado ligado a la sesión, sin consultar
el listado limitado ni incluir datos personales. Un ACK 404 omite ese evento
durante el ciclo y permite avanzar; 401/403 detienen el consumo y no se
interpretan como confirmación. Los eventos obsoletos podrían volver en otro ciclo.
El formato y la continuación corresponden a la propuesta #165, no desplegada;
un `invalid_cursor` reinicia desde la raíz en el ciclo siguiente. La coordinación
y las pruebas conectadas de esta semántica siguen pendientes; un servidor que
no permita completar una exploración puede impedir recuperar eventos tardíos.
Un bloqueo compartido serializa los consumidores dentro del proceso de la app;
el tag estable por entorno, destinatario y evento y
`onlyAlertOnce` reemplazan una notificación todavía visible al reintentar. Si
falla el registro tras publicar, el reintento puede volver a alertar después de
que el usuario haya descartado la notificación. No se afirma entrega exactamente
una vez ni confirmación al servidor. El adaptador Android aún no está conectado
al servicio ni probado en dispositivo.

Pendiente antes de cualquier QA conectada: validar el contrato privado y
autorización en servidor, definir identidad y sesión QA aisladas, integrar un
proveedor autorizado y validar el codec en Android, e instrumentar almacenamiento,
reinicio, estética y navegación. Las operaciones de la interfaz son
exclusivamente simuladas y no deben usarse con transporte de red en el hilo
principal. La entrega de eventos queda bloqueada hasta un nuevo contrato;
no se utiliza Gmail ni un canal de notificaciones productivo. Al abrir,
administración requiere detalle autorizado y solo recibe acciones si la fila
está en el listado; conductores necesitan una fila asignada del listado y nunca
consultan el detalle administrativo. Un conductor no puede abrir una reserva
fuera de esa ventana limitada. No se envía la identidad del destinatario en el protocolo de eventos.
No se deben utilizar datos reales ni el endpoint productivo para estas pruebas.

Las pruebas Java sintéticas existentes para este candidato se pueden ejecutar sin
generar APK con `javac`, compilando `MobilityQa.java`, `MobilityEventsQa.java`,
`MobilityRepositoryQa.java`, `MobilityOpenQa.java` y las clases
`tests/Mobility*QaTest.java` a un
directorio temporal. No prueban el codec JSON de Android, el almacenamiento
Android, el servicio de notificaciones ni la API.

**Descarga QA v0.2.0:** https://github.com/marcelofgx-ctrl/via-traslados/releases/tag/via-conductor-qa-v0.2.0
