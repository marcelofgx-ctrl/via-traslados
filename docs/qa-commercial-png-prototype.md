# QA: prototipo local de presentación comercial PNG

Base: `qa/gmail-functional-audit-20261221`, `a1716b1bb3577d6bc3ec9532f086a34421dbb68d`. **Prototipo local, no integrado ni publicable**. No se modificaron las rutas preview/draft/send, reservas, recursos originales, PDF, configuración ni infraestructura. No hubo envíos ni borradores reales.

## Alcance y bloqueos

- `tests/commercial-png-renderer.mjs` conserva la prueba anterior con Chromium local mediante DevTools por pipe. No representa el runtime Worker.
- `backend/commercial-png-presentation.js` es una composición **experimental no conectada a ninguna ruta**. Reutiliza `commercialCards` para verificar el PDF y `buildCommercialMime`: contiene un único PNG inline, el PDF original y el texto alternativo de la vista previa, con enlace visible de cotización. El QR queda solo dentro del PNG; no se añade como otro recurso ni se duplica la plantilla HTML, que permanece intacta para preview y recuperación. No contiene ni reemplaza los controles de autorización, consentimiento, preview o idempotencia. Tampoco garantiza que el PNG recibido corresponda al preview: debe resolverse y revisarse antes de cualquier integración.
- El enlace existente y visible para «Solicitar cotización» es `https://viatraslados.com`, no un enlace individual a una cotización. Se exige coincidencia exacta con ese enlace en HTML y texto; los tests no lo visitan.
- **Evaluación de `@cf-wasm/resvg/workerd` 0.5.1:** la metadata del paquete exporta explícitamente `./workerd`; su entrypoint importa un módulo WASM. El fixture reproducible `/tests/fixtures/commercial-png-resvg-worker.mjs` se compiló con Wrangler 4.176.2 y ejecutó localmente con workerd 1.20261217.1. Recibió `hotel` y `salutation` sintéticos, leyó las cuatro imágenes ya aprobadas de `commercial-template.js`, compuso capas SVG deterministas con texto variable y fuente embebida y produjo un PNG válido (680 × 928). No usa Chromium en el renderer, `fs`, `child_process` ni llamadas externas desde el handler. **Esto verifica el paquete en workerd local, no la integración de MIME/rutas ni el Worker exacto.** Wrangler intentó resolver `workers.cloudflare.com` para poblar `Request.cf`; la resolución falló (`ENOTFOUND`) y el servidor local continuó con un objeto placeholder.
- El PNG workerd se inspeccionó visualmente: cabecera, vehículos, texto, tildes, llamada a cotizar y QR legibles en la muestra. Conserva el QR original como recurso dentro de la capa SVG; no se hizo una decodificación independiente con lector. La fuente temporal fue DejaVu Sans con licencia Bitstream Vera, que permite redistribución incluyendo avisos; no se incorporó al repositorio. La prueba confirma tildes españolas, **no** cobertura Unicode general: al renderizar `漢字`, aparecen dos cuadros por glifos ausentes. Antes de distribuir una fuente debe añadirse su archivo y aviso de licencia y revisar su cobertura con datos sintéticos.
- **Presupuesto de CPU:** el fixture final tuvo primer render de ~466 ms; en 20 renders calientes, `X-Render-Ms` fue 205–221 ms (mediana 207 ms). CPU agregada de Wrangler/Node y los dos procesos workerd: 4.520 ms, aproximadamente 226 ms por render. `/proc` tiene granularidad de 10 ms por tick, incluye la emulación y no equivale a CPU facturable de Cloudflare. La emulación respondió PNG incluso con `cpu_ms=10` en su TOML; por tanto no reprodujo el límite de CPU Free. La documentación de Cloudflare publica 10 ms por solicitud Free y Paid 30 s por defecto, configurable hasta 5 min. **La muestra excede el presupuesto Free por más de un orden de magnitud**; no se puede concluir que sea aceptable en el plan actual ni sin coste incremental. No cambiar el plan o conectar la ruta sin conocer el plan autorizado y obtener un perfil de CPU en el Worker objetivo.
- **Tamaño y memoria:** con los cuatro recursos existentes y la fuente temporal de 759.720 bytes como variable local, Wrangler reportó para el fixture final `Total Upload: 2632.56 KiB / gzip: 1080.09 KiB`; módulo `resvg.wasm`: 2.478.606 bytes. La variable `.dev.vars` no cuenta en el bundle; si se embebe la fuente como módulo/bundle, una medición previa del fixture fue 3.615,89 KiB / 1.539,80 KiB gzip. No equivale al tamaño delta en Worker real, cuyo bundle total/cold start exacto no está disponible. Cloudflare documenta 64 MiB por Worker sin comprimir y 128 MB por isolate, WASM incluido. El RSS del proceso workerd que atendió el puerto pasó de 114.312 a 116.868 KiB durante 30 renders; el proceso workerd de inspector separado pasó de ~244 a ~282 MiB. **Son RSS de procesos, no memoria del isolate** y no demuestran cumplimiento de 128 MB. Falta una métrica de memoria por isolate en runtime objetivo.
- `@cf-wasm/resvg@0.5.1` y su dependencia `@resvg/resvg-wasm@2.6.2` declaran MPL-2.0; el font DejaVu usado solo en `/tmp` declara Bitstream Vera. La auditoría GH Advisory no reportó vulnerabilidades para esos paquetes ni para Wrangler 4.176.2/workerd 1.20261217.1. El tarball npm mide 2.267.147 bytes; paquete desempaquetado, 5.815.863 bytes. El paquete se midió e instaló únicamente en `/tmp`; **no se añadió dependencia, módulo Worker, fuente ni binding al proyecto**. La rasterización determinista sí es reproducible en workerd local, pero el tiempo CPU observado hace que el candidato no sea admisible para Free sin optimización sustancial; para Paid, costes y plan quedan sin verificar. No es una aprobación para integrar o desplegar.
- El harness de Worker exacto sigue pendiente de revisión independiente con Worker y esquema `booking_locations` autorizados. No se acredita que el backend histórico o esta composición reflejen el Worker activo. Los campos variables del contrato existente son hotel y saludo; no se agregó un campo nuevo de texto libre.

## Mediciones locales

La medición histórica de Chromium corresponde a Linux x86_64, Node 24.22.1, Chromium 158.0.8127.0; destinatario `.invalid`, conexiones IPv4/IPv6 bloqueadas mediante seccomp y recursos embebidos. No representa workerd. La muestra workerd anterior es independiente, con su propia emulación local:

| Medida | Resultado |
| --- | ---: |
| Chromium frío / caliente (render) | 22.133 / 188 ms |
| Chromium PNG normal / Unicode largo | 378.460 / 384.968 bytes |
| Chromium tamaño normal / largo | 680 × 1226 / 680 × 1308 px |
| MIME actual PNG+PDF decodificado / base64url | 5.603.920 / 7.471.894 bytes |
| RSS Node local tras composición MIME | 203.182.080 bytes |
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

Los PNG sintéticos de Chromium quedan en `/tmp/commercial-normal.png` y `/tmp/commercial-unicode.png`, fuera del repositorio. No abrir enlaces ni usar destinatarios reales. La prueba Chromium se omite en la suite normal salvo `VIA_RENDER_QA=1`.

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

- Renderer Chromium aislado: **1/1**, red IPv4/IPv6 bloqueada. Renderer `resvg` candidato: bundle Wrangler más ejecución workerd local y examen visual sintético desde el fixture versionado; prueba manual emulada, no ejecutada en suite CI. Composición MIME focalizada: **5/5**, sockets bloqueados, incluyendo PDF íntegro, un CID, enlace exacto, límites, HTML escapado y draft/send simulados separados.
- Reserva y correo: **69 aprobadas, 0 fallos, 1 omitida** (renderer ejecutado por separado), sockets bloqueados. Se prueban fixtures y transportes simulados, no endpoints del Worker exacto.
- `npm test`: **212 aprobadas, 2 fallidas, 1 omitida**. Los dos archivos fallan al cargar porque el entorno carece de `acorn` y `esbuild`, que instala el workflow QA existente. `npm run check`: aprobado. No se modificaron workflows ni se descargaron dependencias.
- CodeQL: sin alertas tras corregir la comprobación de enlace. El escaneo de secretos no encontró hallazgos en archivos modificados.
- No existe preview web o prueba en Android/iOS de esta variante. Antes de cualquier integración: tomar decisión explícita sobre presupuesto CPU/plan, licencia e inclusión de fuente, reducir y medir tiempo de render, obtener métrica de memoria por isolate, vincular la imagen exactamente al preview, comparar fidelidad y decodificar QR, ejecutar harness exacto aislado y pruebas de autorización y errores, y obtener aprobación independiente.
- Recuperación propuesta para este trabajo exclusivamente de código: revertir los commits del prototipo en esta rama QA. No se ha realizado rollback ni hubo cambios en producción, D1, APK, autenticación o datos de reservas.

## Referencias de la evaluación

- [Paquete `@cf-wasm/resvg@0.5.1` (registro y tarball)](https://registry.npmjs.org/@cf-wasm/resvg/-/resvg-0.5.1.tgz) · [README: entrypoint workerd y manejo de memoria](https://github.com/cf-wasm/cf-wasm/tree/main/packages/resvg).
- [Cloudflare: WebAssembly en Workers](https://developers.cloudflare.com/workers/runtime-apis/webassembly/) · [Cloudflare: límites de Workers](https://developers.cloudflare.com/workers/platform/limits/).
- [Licencia MPL-2.0 del paquete](https://github.com/cf-wasm/cf-wasm/blob/main/packages/resvg/LICENSE.md). DejaVu Sans no se distribuye en este PR; la fuente local indica Bitstream Vera en `/usr/share/doc/fonts-dejavu-core/copyright`.
