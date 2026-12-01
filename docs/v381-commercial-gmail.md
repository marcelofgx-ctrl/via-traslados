# V38.1 - Gmail comercial: fase de integración aislada

Base exacta: V38.0, 57e86328e9e2b6b388da0aee61cba7c0bbd476d8. No cambios en OTP, Resend, reservas, credenciales de conductores ni distribución de producción.

## Estado
- El módulo permite consultar estado, iniciar OAuth solo como fundador y generar una vista previa de un destinatario. El retorno verifica la cuenta Gmail institucional y consume un estado de 10 minutos, ligado a la sesión y a PKCE. El refresh token queda cifrado mediante AES-GCM.
- Los endpoints de QA solo permiten vista previa y estado, no autorización real ni envío. La APK QA utiliza datos sintéticos y no reemplaza producción.
- La plantilla es preliminar. La referencia visual original fue recuperada, con encabezado Rambla y QR verificado. Faltan las fotos definitivas de vehículos con fondo limpio, imagen hotelera y dos tarjetas adjuntas. No se habilita una comparación de tarifas sin evidencia. El servidor rechaza TODO intento de envío incluso con flags; el transporte MIME/Gmail está aislado y probado solo con respuestas simuladas, sin conectarlo a la ruta de envío.
- La conexión OAuth real queda apagada por defecto. No se ha desplegado ni aplicado la migración a D1.

## Pasos antes de conexión real
1. Revisar los tests y la compilación QA. No publicar ni distribuir automáticamente.
2. Rotar el client secret que inicialmente estuvo guardado como texto. Conservar las cuatro variables GMAIL_CLIENT_ID, GMAIL_CLIENT_SECRET (Secret), GMAIL_REDIRECT_URI, GMAIL_SENDER_EMAIL, usando keep_vars en futuros despliegues.
3. Revisar Google Auth Platform: el modo Testing con gmail.send limita el refresh token a siete días. Resolver modo de publicación y requisitos de verificación aplicables. OAuth pide también openid/email para identificar la cuenta autorizada (no leer el buzón).
4. Crear GMAIL_TOKEN_KEY como Secret: 32 bytes aleatorios en hexadecimal (64 caracteres). Nunca guardar en GitHub ni mostrar en logs. Separar por entorno.
5. Aplicar exclusivamente la migración 012 en la D1 de destino aprobada, con rollback y backup. No copiar datos o tokens reales a QA.
6. Configurar la ruta exacta https://viatraslados.com/oauth/gmail/callback hacia el backend correcto, sin reenviar otras rutas de la web. Desactivar registros de parámetros OAuth sensibles. Verificar HTTPS, callback y estado antes de activar GMAIL_OAUTH_ENABLED=true.
7. Autorizar manualmente la cuenta institucional desde la APK. Confirmar estado sin enviar correos. La activación de OAuth no habilita el envío.
8. Incorporar y verificar recursos visuales y tarjetas. Conectar el transporte MIME multipart a la confirmación manual con auditoría sin contenido sensible, límites y prevención de duplicados. Solo entonces considerar habilitación de envío.
