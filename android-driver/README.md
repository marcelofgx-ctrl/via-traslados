# Vía Traslados – APK conductor QA

Aplicación Android Java **independiente** del proyecto Quick Trip, conectada exclusivamente con `via-traslados-api`. Se crea en la rama `android-conductor-qa` y **no** modifica el backend ni la web pública.

**Características:** clave privada ingresada manualmente (no se almacena), solicitudes nuevas, cotizaciones en pesos uruguayos, ofertas enviadas, reservas aceptadas, gestión de estados del viaje, mapa/ruta mediante Google Maps, llamada al teléfono del pasajero, historial y actualización cada 20 segundos mientras la app está visible.

**Nuevo en QA v0.2.0:** al detectar un presupuesto aceptado por el pasajero, aparece una tarjeta blanca desde abajo con recorrido e importe, y accesos a «Ver reserva» e «Ir a confirmar». El conductor debe confirmar expresamente: el aviso nunca confirma el viaje por sí solo. Un indicador en la barra superior muestra el número de propuestas aceptadas todavía pendientes; el aviso se muestra una sola vez por reserva en ese dispositivo.

**Limitaciones QA:** los mensajes y notificaciones push remotas con la APK cerrada no están implementados. El aviso local funciona solo cuando la aplicación está abierta y puede consultar las reservas. No hay pagos, asignación automática de conductores, comisiones ni cálculo automático de precios. La ruta abre la app Google Maps para mostrar indicaciones. El panel depende del API y su secreto `OPERATOR_KEY_HASH`, no incluido en el código ni en la APK. El pasajero acepta una oferta desde la web.

**Compilación:** GitHub Actions compila `android-driver/app/build/outputs/apk/debug/app-debug.apk`. Para instalar habilitá «Instalar apps desconocidas» únicamente para el origen que uses. La APK de depuración es para pruebas internas, no para Play Store ni distribución pública.

**Seguridad:** HTTPS obligatorio, login en memoria, no copias de clave a disco, `allowBackup=false`, sin acceso a contactos ni ubicación ni cámara, sin permisos de llamadas directas. Usa `ACTION_DIAL` para mostrar el número y deja la llamada en manos de la persona.

## Movilidad personalizada: candidato desconectado

El núcleo `MobilityQa` y el procesador `MobilityEventsQa` solo admiten fuentes,
sesión, transporte y notificaciones inyectados. La interfaz Android y el adaptador
de notificaciones están preparados, pero la guardia QA está desactivada y no
hay proveedor configurado, URL, credencial, ruta HTTP ni evento remoto para esta
función. El modelo y sus datos de prueba son provisionales y no constituyen el
contrato de la API. Cotizar no asigna conductor; el modelo recibe la aceptación
como estado externo y reserva asignación y confirmación para administración
verificada. La comprobación de rol local no reemplaza la autorización del servidor.

La cola conserva evento y cursor por entorno y destinatario mediante
`MobilityEventStoreQa`. Un bloqueo compartido serializa los consumidores dentro
del proceso de la app; el tag estable de entorno, destinatario y evento y
`onlyAlertOnce` reemplazan una notificación todavía visible al reintentar. Si
falla el registro tras publicar, el reintento puede volver a alertar después de
que el usuario haya descartado la notificación. No se afirma entrega exactamente
una vez ni confirmación al servidor. El adaptador Android aún no está conectado
al servicio ni probado en dispositivo.

Pendiente antes de cualquier QA conectada: validar el contrato privado y
autorización en servidor, definir identidad y sesión QA aisladas, conectar un
proveedor autorizado y el servicio de notificaciones existente con control de
permisos y destino seguro, e instrumentar almacenamiento, reinicio, estética y
navegación. Las operaciones de la interfaz son exclusivamente simuladas y no
deben usarse con transporte de red en el hilo principal.
No se deben utilizar datos reales ni el endpoint productivo para estas pruebas.

Las pruebas Java sintéticas existentes para este candidato se pueden ejecutar sin
generar APK con `javac`, compilando `MobilityQa.java`, `MobilityEventsQa.java`,
`tests/MobilityQaTest.java` y `tests/MobilityEventsQaTest.java` a un directorio
temporal y ejecutando ambas clases de prueba. No prueban el almacenamiento
Android, el servicio de notificaciones ni la API.

**Descarga QA v0.2.0:** https://github.com/marcelofgx-ctrl/via-traslados/releases/tag/via-conductor-qa-v0.2.0
