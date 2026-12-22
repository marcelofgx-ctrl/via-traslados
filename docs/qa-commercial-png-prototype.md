# QA: prototipo local de presentación comercial PNG

Base: `qa/gmail-functional-audit-20261221`, `a1716b1bb3577d6bc3ec9532f086a34421dbb68d`. **Prototipo local, no integrado ni publicable**. No se modificaron las rutas preview/draft/send, reservas, recursos originales, PDF, configuración ni infraestructura. No hubo envíos ni borradores reales.

## Alcance y bloqueos

- `tests/commercial-png-renderer.mjs` usa Chromium local mediante DevTools por pipe. Genera un PNG nuevo a partir del HTML de `commercialPreview`, con sus cuatro imágenes originales, saludo y destinatario sintético. No es una captura estática guardada. Añade solo al render una regla de ajuste para nombres sin espacios.
- `backend/commercial-png-presentation.js` es una composición **experimental no conectada a ninguna ruta**. Reutiliza `commercialMessage`, su validación del PDF y `buildCommercialMime`; inserta el PNG inline enlazado y deja visible el HTML original íntegro con QR y enlace. Por ello el contenido visual se duplica: es una alternativa transparente de prueba, no una propuesta final de experiencia. No contiene ni reemplaza los controles de autorización, consentimiento, preview o idempotencia. Tampoco garantiza que el PNG recibido corresponda al preview: debe resolverse y revisarse antes de cualquier integración.
- El enlace existente y visible para «Solicitar cotización» es `https://viatraslados.com`, no un enlace individual a una cotización. Se exige coincidencia exacta con ese enlace en HTML y texto; los tests no lo visitan.
- El runtime Worker de este checkout no dispone de Chromium ni del proceso Node usado por el prototipo. No se ha demostrado una implementación compatible sin servicio, binding o dependencia adicional. Tampoco se ha probado rendimiento de Worker ni decidido una biblioteca licenciada. No conectar este prototipo al envío.
- La imagen normal se revisó visualmente en local: cabecera, saludo, fotografías, botón, QR y pie aparecen. En el caso largo, el encabezado hace wrap sin corte horizontal, pero los caracteres chinos aparecen como cuadros: `fc-list :lang=zh` y `:lang=ja` devuelven cero fuentes. **Unicode general no está aprobado**. La prueba automática compara dimensiones y bytes, no legibilidad de glifos. El QR se ve, pero no se verificó su decodificación.
- El harness de Worker exacto sigue pendiente de revisión independiente con Worker y esquema `booking_locations` autorizados. No se acredita que el backend histórico o esta composición reflejen el Worker activo. Los campos variables del contrato existente son hotel y saludo; no se agregó un campo nuevo de texto libre.

## Mediciones locales

Una muestra, Linux x86_64, Node 24.22.1, Chromium 158.0.8127.0; direcciones de destinatario `.invalid`, conexiones IPv4/IPv6 bloqueadas mediante seccomp y todos los recursos cargados desde la plantilla. Frío incluye iniciar navegador y primer render; caliente reutiliza navegador:

| Medida | Resultado |
| --- | ---: |
| Frío / caliente | 578 / 131 ms |
| PNG normal / Unicode largo | 378.460 / 384.968 bytes |
| Tamaño normal / largo | 680 × 1226 / 680 × 1308 px |
| MIME decodificado / base64url | 5.802.597 / 7.736.796 bytes |
| RSS de Node al finalizar composición | 208.527.360 bytes |

El RSS es una lectura puntual del proceso Node, no incluye la memoria de Chromium ni es un pico total. Son cifras de una sola ejecución local, no límites ni estimaciones de coste de Cloudflare. El PDF original de 3.714.001 bytes fue comparado byte a byte; los proveedores Gmail se simularon.

## Reproducción sin red

Con Chromium, Python y `libseccomp.so.2` ya instalados, desde la raíz del checkout. El filtro bloquea creación de sockets IPv4/IPv6 en el proceso y sus hijos; permite sockets Unix que Chromium necesita localmente. Antes de ejecutar Node verifica que ambos fallan. Chromium también bloquea URL de red por DevTools.

```sh
env -i HOME=/tmp PATH="$PATH" TMPDIR=/tmp VIA_RENDER_QA=1 VIA_PNG_QA_DIR=/tmp python - <<'PY'
import ctypes, errno, os, socket
lib=ctypes.CDLL('libseccomp.so.2',use_errno=True)
class Cmp(ctypes.Structure):
 _fields_=[('arg',ctypes.c_uint),('op',ctypes.c_int),('datum_a',ctypes.c_uint64),('datum_b',ctypes.c_uint64)]
lib.seccomp_init.argtypes=[ctypes.c_uint32];lib.seccomp_init.restype=ctypes.c_void_p
lib.seccomp_rule_add_array.argtypes=[ctypes.c_void_p,ctypes.c_uint32,ctypes.c_int,ctypes.c_uint,ctypes.POINTER(Cmp)]
lib.seccomp_syscall_resolve_name.argtypes=[ctypes.c_char_p];lib.seccomp_syscall_resolve_name.restype=ctypes.c_int
lib.seccomp_load.argtypes=[ctypes.c_void_p]
ctx=lib.seccomp_init(0x7fff0000)
for family in (socket.AF_INET,socket.AF_INET6):
 rule=Cmp(0,4,int(family),0)
 assert lib.seccomp_rule_add_array(ctx,0x00050000|errno.EACCES,lib.seccomp_syscall_resolve_name(b'socket'),1,ctypes.byref(rule))==0
assert lib.seccomp_load(ctx)==0
for family in (socket.AF_INET,socket.AF_INET6):
 try: socket.socket(family)
 except PermissionError: pass
 else: raise SystemExit('Network isolation failed')
os.execvp('node',['node','--test','tests/commercial-png-renderer.test.mjs'])
PY
```

Los PNG sintéticos quedan en `/tmp/commercial-normal.png` y `/tmp/commercial-unicode.png`, fuera del repositorio. No abrir enlaces ni usar destinatarios reales. La prueba se omite en la suite normal salvo `VIA_RENDER_QA=1`.

## Pruebas y recuperación

- Renderer aislado: **1/1**, red IPv4/IPv6 bloqueada. Composición focalizada: **3/3**, sockets bloqueados, incluyendo PDF íntegro, cinco CID, enlaces, y draft/send simulados separados.
- Reserva y correo: **67 aprobadas, 0 fallos, 1 omitida** (renderer ejecutado por separado), sockets bloqueados. Se prueban fixtures y transportes simulados, no endpoints del Worker exacto.
- `npm test`: **210 aprobadas, 2 fallidas, 1 omitida**. Los dos archivos fallan al cargar porque el entorno carece de `acorn` y `esbuild`, que instala el workflow QA existente. `npm run check`: aprobado. No se modificaron workflows ni se descargaron dependencias.
- CodeQL: sin alertas tras corregir la comprobación de enlace. El escaneo de secretos no encontró hallazgos en archivos modificados.
- No existe preview web o prueba en Android/iOS de esta variante. Antes de cualquier integración: resolver renderer Worker y fuentes, coherencia preview/PNG, tamaño y memoria, revisar fidelidad y QR, ejecutar harness exacto aislado y pruebas de autorización y errores, y obtener aprobación independiente.
- Recuperación propuesta para este trabajo exclusivamente de código: revertir los commits del prototipo en esta rama QA. No se ha realizado rollback ni hubo cambios en producción, D1, APK, autenticación o datos de reservas.
