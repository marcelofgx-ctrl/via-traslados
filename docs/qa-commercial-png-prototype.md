# QA: prototipo local de presentación comercial PNG

Base: `qa/gmail-functional-audit-20261221`, `a1716b1bb3577d6bc3ec9532f086a34421dbb68d`. **Prototipo local, no integrado ni publicable**. No se modificaron las rutas preview/draft/send, reservas, recursos originales, PDF, configuración ni infraestructura. No hubo envíos ni borradores reales.

## Alcance y bloqueos

- `tests/commercial-png-renderer.mjs` conserva la prueba anterior con Chromium local mediante DevTools por pipe. No representa el runtime Worker.
- `backend/commercial-png-presentation.js` es una composición **experimental no conectada a ninguna ruta**. Reutiliza `commercialCards` para verificar el PDF y `buildCommercialMime`: contiene un PNG inline que el llamador puede prerenderizar y reutilizar, el PDF original, texto HTML visible solo para destinatario/saludo y un enlace exacto de cotización. El alt describe honestamente la imagen; el cuerpo de texto conserva el fallback completo. El QR queda solo dentro del PNG; no se añade otro recurso ni se duplica la plantilla HTML, que permanece intacta para preview y recuperación. No invoca un renderer al componer cada mensaje ni reemplaza controles de autorización, consentimiento, preview o idempotencia. La correspondencia entre PNG, preview y artefacto estático todavía requiere aprobación y no está conectada.
- El enlace existente y visible para «Solicitar cotización» es `https://viatraslados.com`, no un enlace individual a una cotización. Se exige coincidencia exacta con ese enlace en HTML y texto; los tests no lo visitan.
- **Evaluación de `@cf-wasm/resvg/workerd` 0.5.1:** la metadata del paquete exporta explícitamente `./workerd`; su entrypoint importa un módulo WASM. El fixture reproducible `/tests/fixtures/commercial-png-resvg-worker.mjs` se compiló con Wrangler 4.176.2 y ejecutó localmente con workerd 1.20261217.1. Recibió `hotel` y `salutation` sintéticos, leyó las cuatro imágenes ya aprobadas de `commercial-template.js`, compuso capas SVG deterministas con texto variable y fuente embebida y produjo un PNG válido (680 × 928). No usa Chromium en el renderer, `fs`, `child_process` ni llamadas externas desde el handler. **Esto verifica el paquete en workerd local, no la integración de MIME/rutas ni el Worker exacto.** Wrangler intentó resolver `workers.cloudflare.com` para poblar `Request.cf`; la resolución falló (`ENOTFOUND`) y el servidor local continuó con un objeto placeholder.
- El PNG workerd se inspeccionó visualmente: cabecera, vehículos, texto, tildes, llamada a cotizar y QR legibles en la muestra. Conserva el QR original como recurso dentro de la capa SVG; no se hizo una decodificación independiente con lector. La fuente temporal fue DejaVu Sans con licencia Bitstream Vera, que permite redistribución incluyendo avisos; no se incorporó al repositorio. La prueba confirma tildes españolas, **no** cobertura Unicode general: al renderizar `漢字`, aparecen dos cuadros por glifos ausentes. Antes de distribuir una fuente debe añadirse su archivo y aviso de licencia y revisar su cobertura con datos sintéticos.
- **Presupuesto de CPU:** el fixture final tuvo primer render de ~466 ms; en 20 renders calientes, `X-Render-Ms` fue 205–221 ms (mediana 207 ms). CPU agregada de Wrangler/Node y los dos procesos workerd: 4.520 ms, aproximadamente 226 ms por render. `/proc` tiene granularidad de 10 ms por tick, incluye la emulación y no equivale a CPU facturable de Cloudflare. La emulación respondió PNG incluso con `cpu_ms=10` en su TOML; por tanto no reprodujo el límite de CPU Free. La documentación de Cloudflare publica 10 ms por solicitud Free y Paid 30 s por defecto, configurable hasta 5 min. **La muestra excede el presupuesto Free por más de un orden de magnitud**; no se puede concluir que sea aceptable en el plan actual ni sin coste incremental. No cambiar el plan o conectar la ruta sin conocer el plan autorizado y obtener un perfil de CPU en el Worker objetivo.
- **Tamaño y memoria:** con los cuatro recursos existentes y la fuente temporal de 759.720 bytes como variable local, Wrangler reportó para el fixture final `Total Upload: 2632.56 KiB / gzip: 1080.09 KiB`; módulo `resvg.wasm`: 2.478.606 bytes. La variable `.dev.vars` no cuenta en el bundle; si se embebe la fuente como módulo/bundle, una medición previa del fixture fue 3.615,89 KiB / 1.539,80 KiB gzip. No equivale al tamaño delta en Worker real, cuyo bundle total/cold start exacto no está disponible. Cloudflare documenta 64 MiB por Worker sin comprimir y 128 MB por isolate, WASM incluido. El RSS del proceso workerd que atendió el puerto pasó de 114.312 a 116.868 KiB durante 30 renders; el proceso workerd de inspector separado pasó de ~244 a ~282 MiB. **Son RSS de procesos, no memoria del isolate** y no demuestran cumplimiento de 128 MB. Falta una métrica de memoria por isolate en runtime objetivo.
- `@cf-wasm/resvg@0.5.1` y su dependencia `@resvg/resvg-wasm@2.6.2` declaran MPL-2.0; el font DejaVu usado solo en `/tmp` declara Bitstream Vera. La auditoría GH Advisory no reportó vulnerabilidades para esos paquetes ni para Wrangler 4.176.2/workerd 1.20261217.1. El tarball npm mide 2.267.147 bytes; paquete desempaquetado, 5.815.863 bytes. El paquete se midió e instaló únicamente en `/tmp`; **no se añadió dependencia, módulo Worker, fuente ni binding al proyecto**. La rasterización determinista sí es reproducible en workerd local, pero el tiempo CPU observado hace que el candidato no sea admisible para Free sin optimización sustancial; para Paid, costes y plan quedan sin verificar. No es una aprobación para integrar o desplegar.
- El harness de Worker exacto sigue pendiente de revisión independiente con Worker y esquema `booking_locations` autorizados. No se acredita que el backend histórico o esta composición reflejen el Worker activo. Los campos variables del contrato existente son hotel y saludo; no se agregó un campo nuevo de texto libre.
- **Handoff estático, sin integración simulada:** hoy no existe un PNG de presentación final autorizado en esta rama; `commercial-static-art.png` es una comparación visual sintética temporal y no se debe empaquetar, usar con clientes ni publicar. La función aislada recibe los bytes PNG aprobados como `Uint8Array`: tras la aprobación del arte, el responsable debe conectarlos desde el mecanismo de recursos estáticos que autorice (o desde un módulo de recurso versionado) y llamar `commercialPngPresentation(preview, approvedPngBytes, env)` antes de `buildCommercialMime`, usando `env` como la fuente ya existente para recuperar y verificar el PDF. La función no hace red ni renderiza la imagen. Antes de integrar: verificar hash/tamaño del PNG autorizado, HTML/text plain en el preview exacto, los dos MIME parts de recursos (un CID + un PDF), contrato de límites, autorización/consentimiento/draft/send y notificaciones; luego medir CPU de la ruta completa en el Worker exacto. El CTA disponible es el enlace institucional público `https://viatraslados.com`; no hay un identificador/ruta de cotización individual en la interfaz actual, por lo que no se afirma que el botón abra una cotización ya creada.

## Evaluación de la alternativa ligera: arte estático y datos en HTML

Se renderizó **una vez fuera del flujo de composición** una lámina PNG con el título fijo “Presentación comercial” y los recursos aprobados, pero sin destinatario ni saludo. Se reutilizó byte a byte con dos destinatarios sintéticos distintos; cada MIME muestra destinatario/saludo en HTML accesible, conserva el enlace real visible `https://viatraslados.com` y adjunta el PDF institucional original verificado por SHA-256. La prueba de visualización sustituyó el CID por un `data:` local solo para que Chromium inspeccionara el mensaje; el MIME real conserva un único CID.

La comparación visual sintética está en los PNG temporales producidos por la prueba: `commercial-normal.png` es la plantilla personalizada actual, `commercial-static-art.png` la lámina que se prerenderizaría una vez y `commercial-static-email.png` la vista del correo ligero. La lámina mantiene cabecera, vehículos, QR y CTA gráfico; el nombre y saludo personalizados pasan a texto bajo la imagen. **La estética cambia**: queda un título genérico en la lámina y los datos personalizados fuera de ella. El texto y el enlace siguen legibles sin depender del PNG. Esta diferencia requiere revisión/aprobación del propietario antes de integrarse; las imágenes no se incorporan al repositorio ni se consideran arte aprobado.

Medición reproducible en Linux x86_64, Node 24.22.1 y Chromium 158.0.8127.0, con seccomp bloqueando sockets IPv4/IPv6. El arte estático, la lectura/hash/base64 del PDF real y la composición MIME fueron medidos localmente; no hubo red ni envío:

| Medida del flujo estático | Resultado |
| --- | ---: |
| Render de arte estático (una sola vez, Chromium local) | 115 ms; PNG 374.329 bytes, 680 × 1191 px |
| Vista completa del correo sintético | PNG 416.479 bytes, 680 × 1267 px |
| HTML personalizado | 901 bytes |
| PDF institucional real / base64 de adjunto | 3.714.001 / 4.952.004 bytes |
| PNG / base64 inline | 374.329 / 499.108 bytes |
| Recursos base64 del MIME | 5.451.112 bytes |
| Entidad MIME / raw base64url para Gmail | 5.598.120 / 7.464.160 bytes |
| Composición completa (PDF fetch simulado + SHA-256 + base64 + MIME), tiempo transcurrido por invocación | 466,77–498,71 ms; mediana 487,54 ms |
| CPU Node acumulada, 5 composiciones | 2.460,84 ms, ~492 ms por composición |
| RSS Node antes/después de 5 composiciones | +243.699.712 bytes; final 402.329.600 bytes |
| Heap Node antes/después de 5 composiciones | +77.151.992 bytes; máximo RSS reportado 458.824 KiB |

El RSS/heap corresponden al proceso Node padre; Chromium es un proceso separado. No son consumo de isolate y no incluyen la medición de CPU facturable Cloudflare. La cifra de CPU local **no se puede convertir** a CPU Workers, pero demuestra que quitar el renderer no basta para afirmar cumplimiento del límite estricto Free de **10 ms por invocación completa**: el PDF de 3,7 MB todavía se valida, codifica y vuelve a serializar en MIME/base64. El benchmark no instrumenta el Worker exacto, la ruta autenticada, el transporte Gmail ni la memoria por isolate. Por tanto, la opción estática evita rasterización por envío y es técnicamente evaluable, pero **no se aprueba para producción/Free** ni se integra hasta medir margen suficiente dentro del Worker autorizado con su presupuesto real. No se usaron plan de pago, créditos, infraestructura nueva o servicios adicionales.

## Experimento QA: MIME preprocesado y subida media

El propietario proporcionó el [Discovery oficial Gmail](https://gmail.googleapis.com/$discovery/rest?version=v1): `users.messages.send` y `users.drafts.create` declaran `mediaUpload.accept: message/*`, `maxSize: 36700160` bytes y rutas simples `/upload/gmail/v1/users/{userId}/messages/send` y `/upload/gmail/v1/users/{userId}/drafts`. En este entorno el acceso directo al Discovery falló; se consigna como **evidencia aportada por el propietario**, no como verificación independiente ni aceptación real del proveedor. El MIME experimental de 5.596.729 bytes cabe aritméticamente bajo ese máximo. La sección de perfil siguiente conserva la investigación anterior, anterior a esta información.

`tests/fixtures/commercial-media-upload.mjs` es un módulo **aislado de QA**, no conectado a preview, draft o send. Crea un `Blob` `message/rfc822` a partir de cabeceras/textos pequeños y cuerpos PNG/PDF previamente codificados base64 y plegados con CRLF cada 76 columnas; no recodifica ni repliega los recursos ni aplica base64url/JSON a todo el MIME. Al consumirlos, copia y verifica tamaño y SHA-256 de los bytes preprocesados contra un manifiesto de confianza. Mantiene un CID, PDF, texto plano, destinatario validado, saludo HTML escapado y CTA institucional. Su transporte de prueba recibe un `fetcher` explícito; reproduce las comprobaciones existentes de token/identidad/scope, ID no vacío, redirect manual y ausencia de reintento automático para send/draft. **No implementa ni reemplaza** sesión, consentimiento, preview confirmado, idempotencia/outbox, autorización de la ruta ni recuperación de errores de integración.

La preparación en la prueba comprueba primero tamaño/SHA-256 de los originales y luego, al decodificar el base64 plegado, igualdad byte a byte; solo entonces fija tamaño y SHA-256 del resultado. El manifiesto debe provenir de una fuente de confianza independiente, inmutable y aprobada: aceptar hashes de la misma entrada no confiable permitiría sustituir ambos. El PNG usado es un fixture sintético con cabecera PNG, no una imagen decodificable ni arte autorizado; la integridad del PDF de 3.714.001 bytes se verifica contra `CARD_SHA256` y su contenido reconstruido se compara byte a byte. El almacén existente contiene partes base64 sin plegar: **no se ha demostrado** que pueda servir los bytes plegados sin cambios de D1/bindings/almacenamiento ni con un coste aceptable; esa decisión requiere revisión independiente y no autoriza recursos adicionales.

Emulación local `workerd 1.20261217.1`, fecha `2026-11-04` del generador de la rama (fecha del Worker exacto no verificada), red IPv4/IPv6 bloqueada. Cinco iteraciones de verificación de ambos recursos + composición `Blob` + autenticación/identidad y envío/borrador simulados:

| Medida | Resultado |
| --- | ---: |
| PDF / PNG plegados | 5.082.318 / 512.242 bytes |
| MIME `message/rfc822` | 5.596.729 bytes |
| Duración de las cinco iteraciones informada por `workerd test` | 53,27 ms |
| CPU user + system de todo el proceso, incluido arranque | 0,11 s |
| Tiempo de pared de todo el proceso | 0,12 s |
| RSS máximo del proceso | 141.728 KiB |

Estos resultados usan bindings locales temporales solo para fixtures, no modifican configuración ni recursos productivos. El transporte y respuestas son mocks, no Gmail. El ensayo **no mide la ruta completa real**, consulta/lectura del almacén existente, sesión, consentimiento, preview, D1/outbox ni red real; RSS del proceso no es memoria por isolate. Tampoco se sabe si workerd local aplica los 10 ms de CPU facturable Free. **No hay margen defendible demostrado** para la invocación completa ni aprobación para producción; no continuar con más microoptimizaciones antes de medir la fuente exacta y resolver acceso al recurso autorizado.

Para reproducir, con `workerd 1.20261217.1`, preparar en `/tmp` el PDF del fixture y un PNG sintético como en el perfil siguiente; verificar tamaño/hash de original y conversión reversible antes de guardar sus cuerpos base64 plegados en `pdf.bin` y `png.bin`. Crear un manifiesto JSON con sus tamaños y SHA-256. El test `tests/commercial-media-upload.test.mjs` contiene la preparación comprobada; `tests/fixtures/commercial-media-workerd-profile.mjs` define las cinco iteraciones y mocks. Usar la configuración Cap'n Proto del perfil siguiente, cambiando el módulo principal por `tests/fixtures/commercial-media-workerd-profile.mjs`, agregando `tests/fixtures/commercial-media-upload.mjs` y `backend/commercial-transport.js`, y bindings temporales `PDF`, `PNG` y `MANIFEST` (este último como texto JSON). Ejecutar `workerd test` bajo el filtro seccomp indicado, con `/usr/bin/time`; no usar credenciales ni red.

## Perfil de serialización y evaluación de media upload

Medición adicional **sin render y sin Gmail** en `workerd 1.20261217.1`, V8 16.0.141.12, con `compatibilityDate = "2026-11-04"`: fecha que figura en `scripts/create-wrangler.mjs`, no una verificación del Worker exacto. Se usó el PDF institucional de 3.714.001 bytes del checkout y un **fixture sintético de 374.329 bytes que solo imita la cabecera PNG**; no es una imagen decodificable ni arte autorizado. `workerd test` se ejecutó en procesos separados con sockets IPv4/IPv6 bloqueados; no hay servicio de salida, credenciales ni envíos. El test completo usa `commercialCards`, `commercialPngPresentation` y `buildCommercialMime` reales, verifica SHA-256, base64 del PDF, un CID y un PDF en MIME; el archivo `tests/fixtures/commercial-mime-workerd-profile.mjs` replica las operaciones de cada etapa para aislarlas.

Cada etapa hace cinco iteraciones y el proceso incluye arranque, bindings, preparación y comprobaciones; **no** son tiempos individuales facturables, ni se puede sumar/restar exactamente entre filas. La CPU es la suma user+system de `/usr/bin/time`, y el RSS máximo es del proceso completo, no del isolate. Un solo ensayo, sin intervalo estadístico ni garantía de margen:

| Etapa | CPU proceso (s) | Pared (s) | RSS máximo (KiB) |
| --- | ---: | ---: | ---: |
| Base sin trabajo | 0,05 | 0,05 | 82.460 |
| Lectura PDF desde `Response` local | 0,09 | 0,10 | 110.624 |
| SHA-256 PDF | 0,06 | 0,07 | 83.540 |
| Base64 PDF con encoder actual | 0,42 | 0,43 | 180.964 |
| Base64 PNG fixture | 0,09 | 0,10 | 92.660 |
| Plegado MIME (incluye preparación base64 PDF una vez) | 0,20 | 0,20 | 129.640 |
| Base64url exterior (incluye preparación MIME simplificada) | 0,71 | 0,72 | 244.400 |
| JSON (incluye preparación MIME y base64url una vez) | 0,34 | 0,35 | 204.580 |
| Base64 nativo PDF (incluye referencia actual una vez) | 0,14 | 0,15 | 127.684 |
| Base64url nativo (incluye preparación y referencia actual una vez) | 0,30 | 0,31 | 197.428 |
| Composición real completa: verificación previa + cinco composiciones | 1,76 | 1,76 | 536.092 |

La entidad MIME real del fixture midió **5.597.267 bytes**, el raw base64url **7.463.023** y el JSON **7.463.033**. Las diferencias respecto de la muestra visual anterior obedecen al preview y PNG sintéticos distintos. `Uint8Array.prototype.toBase64()` y `toBase64({alphabet:'base64url',omitPadding:true})` estuvieron disponibles y coincidieron byte a byte con el encoder actual en esta emulación; **no se cambió** el transporte ni se presume disponibilidad en la versión/fecha real. No se midió una implementación completa optimizada: el plegado, las validaciones, el hash, la autenticación, D1, confirmación y envío siguen siendo costes adicionales. Ni el RSS ni la CPU de proceso demuestran CPU o memoria por isolate. No hay evidencia defendible de margen bajo 10 ms de CPU para la ruta completa; no integrar ni publicar.

La [guía oficial de subida](https://developers.google.com/workspace/gmail/api/guides/uploads) documenta `POST /upload/gmail/v1/users/me/messages/send?uploadType=media` con `Content-Type: message/rfc822`, evitando el `raw` base64url exterior y JSON; la cifra de 5 MB es un **ejemplo** de uso simple, no un límite demostrado. En esta investigación anterior no fue posible abrir las referencias de `messages.send` y `drafts.create` directamente; la evidencia posterior aportada por el propietario está detallada en «Experimento QA». No se verificaron respuestas Gmail reales ni la integración con el Worker exacto. La implementación actual es únicamente un módulo de prueba con mocks, sin modificar transportes ni rutas existentes.

### Reproducción del perfil workerd

Con `workerd 1.20261217.1` ya disponible y desde la raíz del checkout, preparar solo archivos temporales. El siguiente comando no hace conexiones de red ni modifica el repositorio; para imponer bloqueo IPv4/IPv6, ejecutar el `workerd test` bajo el filtro seccomp de la sección «Reproducción sin red» (sustituyendo el `os.execvp` por el comando elegido).

```sh
mkdir -p /tmp/via-mail-profile/run
cat assets/commercial/card-parts/*.b64 | base64 -d > /tmp/via-mail-profile/run/pdf.bin
node --input-type=module -e "import{writeFileSync}from'node:fs';const p=Buffer.alloc(374329);Buffer.from('89504e470d0a1a0a0000000d49484452','hex').copy(p);writeFileSync('/tmp/via-mail-profile/run/png.bin',p)"
cp tests/fixtures/commercial-mime-workerd-profile.mjs backend/commercial-cards.js backend/commercial-png-presentation.js backend/commercial-transport.js /tmp/via-mail-profile/run/
cat > /tmp/via-mail-profile/run/profile.capnp <<'EOF'
using Workerd = import "/workerd/workerd.capnp";
const config :Workerd.Config = (
 services = [(name = "profile", worker = (
  compatibilityDate = "2026-11-04",
  modules = [
   (name = "tests/fixtures/commercial-mime-workerd-profile.mjs", esModule = embed "commercial-mime-workerd-profile.mjs"),
   (name = "backend/commercial-cards.js", esModule = embed "commercial-cards.js"),
   (name = "backend/commercial-png-presentation.js", esModule = embed "commercial-png-presentation.js"),
   (name = "backend/commercial-transport.js", esModule = embed "commercial-transport.js")
  ],
  bindings = [(name = "PDF", data = embed "pdf.bin"), (name = "PNG", data = embed "png.bin")]
 ))]
);
EOF
for stage in baseline read digest pdfBase64 pngBase64 folding outer json native nativeOuter complete; do
  echo "STAGE=$stage"
  /usr/bin/time -f 'user=%U system=%S elapsed=%e maxrss_kib=%M' workerd test /tmp/via-mail-profile/run/profile.capnp "profile:$stage"
done
```

El filtro de la sección siguiente bloquea sockets en el proceso y sus hijos; no mide CPU facturable ni emula las garantías de Cloudflare. La fuente exacta y sus bindings autorizados siguen pendientes de validación independiente.

## Mediciones locales

La medición histórica de Chromium corresponde a Linux x86_64, Node 24.22.1, Chromium 158.0.8127.0; destinatario `.invalid`, conexiones IPv4/IPv6 bloqueadas mediante seccomp y recursos embebidos. No representa workerd. La muestra workerd anterior es independiente, con su propia emulación local:

| Medida | Resultado |
| --- | ---: |
| Chromium actual personalizado frío / caliente | 544 / 112 ms |
| Chromium PNG normal / Unicode largo | 378.460 / 384.968 bytes |
| Chromium tamaño normal / largo | 680 × 1226 / 680 × 1308 px |
| MIME estático PNG+PDF entity / base64url | 5.598.120 / 7.464.160 bytes |
| RSS Node local tras cinco composiciones estáticas | 402.329.600 bytes |
| resvg workerd primer / caliente (un render) | ~466 / 205–221 ms |
| resvg workerd lote caliente | 4.520 ms CPU agregado / 20 renders |
| resvg workerd PNG (hotel sintético) | 368.903 bytes, 680 × 928 |
| resvg fixture upload/gzip, font local `.dev.vars` | 2.632,56 / 1.080,09 KiB |

El RSS Node no incluye memoria de Chromium. RSS de workerd es memoria de proceso, no isolate. Son cifras de una prueba sintética, no coste de Cloudflare. El PDF original de 3.714.001 bytes fue comparado byte a byte antes y después de serializar MIME; Gmail simulado. El límite de PNG es 2.250.000 bytes (3.000.000 base64): con el PDF original su suma de recursos es 7.952.004 caracteres base64, dentro del límite MIME de 8.000.000. La prueba del límite usa bytes sintéticos con cabecera PNG, no una imagen decodificable; no acredita fidelidad o rendimiento en el límite.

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

Los PNG sintéticos de Chromium quedan en `/tmp/commercial-normal.png`, `/tmp/commercial-unicode.png`, `/tmp/commercial-static-art.png` y `/tmp/commercial-static-email.png`, fuera del repositorio. No abrir enlaces ni usar destinatarios reales. La prueba Chromium se omite en la suite normal salvo `VIA_RENDER_QA=1`.

Para reproducir la prueba de `resvg` en Linux con DejaVu Sans instalado, desde la raíz del checkout. Las herramientas/dependencias se instalan solo en `/tmp`; el comando no escribe package.json/lockfile ni añade bindings al proyecto:

```sh
npm install --prefix /tmp/via-resvg-eval --no-save --no-audit --no-fund --ignore-scripts wrangler@4.176.2 @cf-wasm/resvg@0.5.1
mkdir -p /tmp/via-resvg-eval/repro
ROOT="$PWD"
cat > /tmp/via-resvg-eval/repro/wrangler.toml <<EOF
name = "via-resvg-evaluation"
main = "$ROOT/tests/fixtures/commercial-png-resvg-worker.mjs"
compatibility_date = "2026-12-22"
workers_dev = false
[limits]
cpu_ms = 10000
[alias]
"@cf-wasm/resvg/workerd" = "/tmp/via-resvg-eval/node_modules/@cf-wasm/resvg/dist/workerd.js"
"@resvg/resvg-wasm" = "/tmp/via-resvg-eval/node_modules/@resvg/resvg-wasm/index.mjs"
EOF
python3 - <<'PY'
from pathlib import Path
import base64
font=Path('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf').read_bytes()
Path('/tmp/via-resvg-eval/repro/.dev.vars').write_text('FONT_B64='+base64.b64encode(font).decode()+'\n')
PY
env -i HOME=/tmp PATH="$PATH:/tmp/via-resvg-eval/node_modules/.bin" WRANGLER_SEND_METRICS=false NO_UPDATE_NOTIFIER=1 wrangler deploy --dry-run --outdir /tmp/via-resvg-eval/repro-bundle --config /tmp/via-resvg-eval/repro/wrangler.toml
```

Para ejecutar en emulador, en otra terminal reemplazar `deploy --dry-run ...` por `dev --local --ip 127.0.0.1 --port 8801 --config /tmp/via-resvg-eval/repro/wrangler.toml`, y probar con `curl --noproxy '*' -H 'Content-Type: application/json' --data '{"hotel":"Hotel Sintético Ñandú","salutation":"Buenas tardes"}' http://127.0.0.1:8801/ -o /tmp/via-resvg-eval/presentation.png`. El tarball/npm y la fuente deben respetar sus licencias; el `.dev.vars` y el PNG son solo locales. Wrangler puede emitir `ENOTFOUND workers.cloudflare.com` al intentar poblar `Request.cf`; el fixture no requiere ese dato.

## Pruebas y recuperación

- Renderer Chromium aislado/comparación estática: **1/1**, red IPv4/IPv6 bloqueada; se producen PNG sintéticos bajo `/tmp` cuando se define `VIA_PNG_QA_DIR`. Renderer `resvg` candidato: bundle Wrangler más ejecución workerd local y examen visual sintético desde el fixture versionado; prueba manual emulada, no ejecutada en suite CI.
- Perfil workerd sin red: **11/11 etapas**, incluida la composición real aislada; **49/49** regresiones focalizadas de composición, transporte comercial, borradores y notificaciones de reservas pasaron con sockets IPv4/IPv6 bloqueados. Son fixtures y transporte simulado, no una prueba de Gmail ni del Worker exacto.
- En esta revisión: **41/41** pruebas combinadas pasaron (`commercial-png-presentation`, `booking-mail-bridge`, `trip-notices`); `npm run check` aprobado. El PDF y el transporte Gmail son simulados desde fixtures, nunca se contactó a Gmail.
- En revisión anterior: suite de regresión mayor, **69 aprobadas, 0 fallos, 1 omitida**. `npm test` completo reportó **212 aprobadas, 2 fallidas, 1 omitida**; dos archivos fallaron al cargar por ausencia local de `acorn` y `esbuild`, provistas por el workflow QA existente. No se modificaron workflows ni dependencias.
- Los checks actuales de GitHub están en `action_required`, con cero jobs; no hay ejecución/resultado CI verde o fallido que atribuir a este commit.
- CodeQL: sin alertas tras corregir la comprobación de enlace. El escaneo de secretos no encontró hallazgos en archivos modificados.
- No existe preview web o prueba en Android/iOS de esta variante. Antes de cualquier integración: tomar decisión explícita sobre presupuesto CPU/plan, licencia e inclusión de fuente, reducir y medir tiempo de render, obtener métrica de memoria por isolate, vincular la imagen exactamente al preview, comparar fidelidad y decodificar QR, ejecutar harness exacto aislado y pruebas de autorización y errores, y obtener aprobación independiente.
- Recuperación propuesta para este trabajo exclusivamente de código: revertir los commits del prototipo en esta rama QA. No se ha realizado rollback ni hubo cambios en producción, D1, APK, autenticación o datos de reservas.

## Referencias de la evaluación

- [Paquete `@cf-wasm/resvg@0.5.1` (registro y tarball)](https://registry.npmjs.org/@cf-wasm/resvg/-/resvg-0.5.1.tgz) · [README: entrypoint workerd y manejo de memoria](https://github.com/cf-wasm/cf-wasm/tree/main/packages/resvg).
- [Cloudflare: WebAssembly en Workers](https://developers.cloudflare.com/workers/runtime-apis/webassembly/) · [Cloudflare: límites de Workers](https://developers.cloudflare.com/workers/platform/limits/).
- [Licencia MPL-2.0 del paquete](https://github.com/cf-wasm/cf-wasm/blob/main/packages/resvg/LICENSE.md). DejaVu Sans no se distribuye en este PR; la fuente local indica Bitstream Vera en `/usr/share/doc/fonts-dejavu-core/copyright`.
