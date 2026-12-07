# Estado del proyecto · Vía Traslados

Actualizado el 7 de diciembre de 2026. Diagnóstico de 1.3.1 y preparación de Codex Cloud. Las evidencias de producción citadas proceden de ejecuciones históricas de CI.

## Revisiones de referencia

| Componente | Base y evidencia |
| --- | --- |
| Android y API 1.3.1 | `via-v131-consolidation-20261207` en `fb6ab7c57a044f9346e2059fcbdfe81013b17c7f`. Contiene `via-v130-admin-detail-20261206` y 33 commits posteriores. Las dos revisiones `06875fd` y `fb6ab7c` tienen el mismo árbol `android-driver/`. [Rama](https://github.com/marcelofgx-ctrl/via-traslados/tree/via-v131-consolidation-20261207) |
| APK de referencia | `c6a168e`, 4148, con recuperación 4149. Firma protegida y actualización desde 1.2.9 y hacia la recuperación verificadas en API Android 28, 32, 35 y 36. [Firma e instalación](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47737625404) |
| Web de referencia | `via-web-v31424-edit-label-20261204` (`9e6c6ff`) conserva el cambio de UI V31.4.24. `via-web-v110-production-candidate-20261204` (`cda9232`) es la línea posterior de despliegue web y telemetría. El candidato de finalización parte del paquete público capturado por CI el 7 de diciembre. [V31.4.24](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47312084489) · [v1.1.0](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47399001694) · [Captura pública](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47795689464) |
| Trabajo Cloud | `codex/v131-cloud-dev`, descendiente del candidato. Incluye herramientas, lockfile y documentación para retomar el trabajo. `main` (`c14eb0f`) sigue siendo el checkout del backend local original. |

Se inventariaron 231 ramas remotas, 42 tags, 41 releases de GitHub y 204 ejecuciones de Actions desde el 4 de diciembre. El índice de la sesión está en `/workspace/scratch/via-v131-audit`. Las ejecuciones de referencia de este documento permiten recuperar la evidencia sin repetir los inventarios.

## Qué está comprobado

- **Android 1.3.1.** Los siete trabajos de CI en `06875fd` aprobaron. El candidato 4150 se empaqueta como `0.1.3.1` y la recuperación 4151 como `0.1.3.0-rollback`. Ambos artefactos de ese run son **sin firma**. CI probó interfaz en emulador API 35, biometría, alertas y funciones de administración con escenarios sintéticos. El entorno local compiló 4150 sin firma y comprobó paquete `uy.viatraslados.conductor.production`, SDK mínimo 28, objetivo 35, ZIP íntegro y ausencia del permiso AndroidX en conflicto. SHA-256 local `7dd9867f3f814fbb2ca3ef04daaef3decd44a999e5129a7eac11c054db1e479d`. [QA y artefactos](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47796311751)
- **Cronología.** La rama separa el adelanto de preparación del límite de cierre en la recogida ordinaria. La excepción fundadora requiere confirmación específica y motivo. El pasajero conserva fecha y hora programadas y recibe `completedAt` UTC del último evento `completed` si el estado actual es finalizado. D1 conserva eventos, cambios de agenda, auditoría y liquidaciones como fuentes distintas. La prueba local con una reserva sintética comprobó fecha programada, fecha del evento y un 404 con token incorrecto. [Auditoría y regresiones](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47794366364) · [Preview web y API](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47796458279)
- **Activaciones anteriores.** Actions registró la promoción de la barrera de cierre `a9c59636…` y luego la proyección aditiva de API `1ebe32d6…`. El segundo flujo comprueba igualdad de recursos y preservación de web, cron y distribución, con reversión a la versión previa si falla. El parche web de historial quedó como artefacto de QA, con fecha registrada en Montevideo y caché nueva. [Barrera de cierre](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47795443469) · [Promoción de API](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47796832372)
- **Publicación anterior.** El flujo de publicación directa de 4148/4149 falló en el paso que ejecuta Wrangler para crear un Worker aislado. El flujo posterior verificó y activó el Worker de descargas existente, preservando las cuatro URL de 1.2.9/1.3.0 y sin cambiar el catálogo activo. El límite de 100 Workers consta en las comprobaciones del flujo de consolidación. El mensaje exacto del fallo anterior sigue pendiente de acceso al log. [Fallo original](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47737700975) · [Validación y descargas](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47795617975)

## Pendientes y bloqueos

1. **Las 15 reservas históricas.** La cifra procede del encargo. Actions confirma que la auditoría de solo lectura terminó y consultó los primeros/últimos eventos, las reprogramaciones, las acciones administrativas y el ledger. El proxy bloqueó la descarga del log. Falta confirmar el recuento y cruzar cada evento con el horario vigente en ese momento, en `America/Montevideo`. Clasificar cierre previo, reprogramación posterior, excepción documentada, evento ausente y discordancia contable antes de atribuir una causa. Mantener IDs y datos de viajeros fuera del registro compartido. [Auditoría](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47794366364)
2. **Fidelidad visual.** La rama ajusta iconos, tarjetas geográficas, chips, reglas y cronologías. CI comprobó hashes de los artes aprobados de autenticación y generó capturas sintéticas de geografía, panel, detalle y login. Quedan la descarga de capturas y el cotejo manual contra las referencias aprobadas, incluyendo orden, densidad, textos, estados vacío/bloqueado/desconocido, modo oscuro y tamaño móvil. Para web, usar el artefacto del paquete público y comprobar lista, detalle, fechas y caché en Android Chrome e iOS WebKit. La demo Pages local cubre navegación y configuración aislada. [Capturas de Android](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47796311751) · [Candidato web](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47796458279)
3. **Firma, actualización y rollback.** Reutilizar el job protegido de `via-production-release`, familia del certificado y linaje v3 para el mismo ID, con el candidato exacto, checksum y código monotónico. La recuperación restaura fuente 1.3.0 con código 4151, superior a 4150. Verificar disponibilidad de ambos códigos y compatibilidad 4148 → 4150 → 4151 con datos sintéticos y preservación de sesión. Mantener separados la firma, la distribución por URL inmutable y la activación del catálogo. Cloud carece de `/dev/kvm` y no cuenta con un dispositivo conectado. La fase local cubre compilación e inspección del APK. [Política APK](docs/APK_RELEASE_POLICY.md) · [Workflow protegido de referencia](https://github.com/marcelofgx-ctrl/via-traslados/blob/via-production-release/.github/workflows/via-production-release.yml)
4. **Evidencias de Actions.** El proxy permitió metadatos, jobs y anotaciones. Devolvió 403 para logs en `results-receiver.actions.githubusercontent.com` y para artefactos: `productionresultssa7.blob.core.windows.net` (web) y `productionresultssa14.blob.core.windows.net` (capturas Android). Pedir acceso a esos destinos para recuperar solo los resultados pendientes.

## Reanudar en Cloud

El backend original y su D1 siguen en `/workspace/via-traslados` y puerto 3000. El entorno candidato vive en un checkout separado. Sus archivos, SQLite local y caches se mantienen en `/workspace/scratch`. Si falta el checkout de trabajo en una sesión nueva, recupera la rama `codex/v131-cloud-dev` en un checkout separado del backend de main.

```bash
scripts/cloud/install-toolchain.sh
export PATH=/workspace/scratch/via-android-toolchain/node22/bin:$PATH
npm --cache /workspace/scratch/via-traslados-cloud/cache ci --ignore-scripts --no-audit --no-fund
scripts/cloud/local-v131.sh init
scripts/cloud/local-v131.sh start
```

Desde otra terminal se puede consultar la web QA, el Worker y D1 local.

```bash
curl -fsS http://127.0.0.1:3001/
curl -fsS http://127.0.0.1:3001/api/health
curl -fsS http://127.0.0.1:3001/api/public/status
```

Chromium con Playwright cargó la portada, el detalle y Mis reservas a 390 × 844, comprobó el modo demo y consultó la API local, bloqueando todo origen externo. El script sirve la demo de `pages-release@e70d71e` con configuración sintética y una política CSP de mismo origen. Wrangler enruta `/api/*` al Worker 1.3.1 y aplica el esquema y las migraciones a una D1 emulada exclusiva. El mapa, captcha, email y proveedores externos requieren un escenario específico y quedan fuera de la demo. `init` se ejecutó dos veces contra la misma D1. El script de instalación reutilizó los archivos verificados en dos ejecuciones consecutivas. Node 22.23.5 coincide con la línea de CI, JDK Temurin 17.0.21.1 y Gradle 8.9 coinciden con las líneas de Android, AGP es 8.7.3, SDK es API 35, Build Tools 34.0.0 y 35.0.0, ADB 37.0.3 y Wrangler 4.160.1. Se añadió `package-lock.json` porque esta rama no tenía lockfile. Gradle usa el caché compartido de la máquina y los pines existentes del proyecto.

Para reproducir 4150, `scripts/cloud/build-apk-v131.sh` recupera el árbol de `06875fd` y reaplica el ajuste de compilación del workflow en una copia externa. Se verificó que `--prepare-only` produce la misma configuración Gradle que el APK local compilado. El APK sin firma se inspecciona con `aapt` y se valida la integridad ZIP. Ejecuta el build cuando cambie el entorno o haga falta regenerar un artefacto.

## Orden de implementación

1. Recuperar los resultados CI pendientes y conciliar historia, agenda y ledger en un informe anonimizado. Reproducir solo las combinaciones sin evidencia suficiente.
2. Cerrar el contraste visual Android y pasar el paquete web de finalización por la matriz móvil con API y datos sintéticos. Verificar que el campo y el fallback de historial coincidan entre web, APK/API y eventos D1.
3. Preparar el control de firma/actualización y recuperación desde el candidato y el baseline verificados. Mantener la promoción de web, la distribución APK y cualquier decisión sobre corrección de registros como operaciones separadas.

## Implementación visual de 1.3.1

La revisión independiente comunicada por la sesión principal confirmó 15 finalizaciones anteriores al horario vigente, historial operativo completo, 15 registros económicos coherentes y un caso con cuatro reprogramaciones previas. También confirmó las 144 pruebas JavaScript y la regresión SQL, el backend correctivo y la distribución centralizada. Se toma esa evidencia como punto de partida.

- Android conserva la navegación y las acciones existentes. El acceso geográfico y el detalle administrativo mantienen las acciones a mano y permiten desplazamiento cuando el contenido supera el alto disponible. El detalle muestra una vista previa acotada y conserva el acceso al historial completo. Los controles de retorno y actualización tienen áreas táctiles ampliadas y las hojas aplican su tema correspondiente.
- El parche web comprueba los cuatro archivos antes de aplicar cambios, conserva la etiqueta activa en traslados sin finalizar y descarta fechas UTC inválidas, incluso cuando el navegador intenta normalizarlas. Solo modifica el JS de pasajeros, las dos referencias de HTML y la versión del service worker. La validación disponible usa una réplica sintética del contrato. Queda aplicar y validar contra el paquete íntegro del Worker activo, con inventario de recursos y hashes antes y después.
- La comparación con los bocetos requiere los archivos originales. La [captura anterior de Android](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47796311751) y la [ejecución aislada de esta rama](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47858590735) identifican las evidencias de base y de la corrección.

La corrida de cierre sobre `42d85d3` aprobó Android API 35 y Chromium/WebKit con datos sintéticos. El artefacto de Android contiene las capturas de acceso geográfico, política y detalle administrativo, y los resultados de la instrumentación. La comparación con los bocetos queda pendiente de recibir el ZIP visual. [Ejecución](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47860008216) · [Capturas QA](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47860008216/artifacts/16079315070)

`scripts/via-v131-prepare-web.py` recibe una exportación íntegra, su manifiesto SHA-256 y el ID de versión activa confirmado. Verifica el inventario, prepara una copia separada y exige que cambien solo los cuatro archivos del parche. La prueba local rechazó un recurso alterado y confirmó la conservación de los recursos ajenos al cambio. La exportación activa y su manifiesto siguen pendientes.

## Ajuste con el boceto original aprobado

El ZIP de referencias se recibió y revisó. Se reutilizaron solo el recorte de minibús y montañas del boceto y sus cinco banderas. Los conteos, la selección de países y las políticas siguen derivándose de la respuesta del servicio. El resumen prioriza cinco países observados con código conocido y deja el listado completo y las reglas accesibles. El diseño conserva desplazamiento de respaldo para tamaños pequeños y texto ampliado.

El detalle administrativo distribuye el espacio libre entre filas de historial y agrupa las fechas coincidentes. El detalle del conductor usa su propia ruta de navegación y conserva la consulta protegida de historial. Su resumen diferencia la hora programada de la finalización registrada. El diseño administrativo se contrastó con la especificación escrita del ZIP, que carece de un PNG aprobado para esa pantalla.

La [QA del candidato](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47867021717) usa Android API 35 con un perfil emulado de 720 × 1544 a 280 dpi, equivalente al área lógica del S23 Ultra en ambos modos y otro perfil compacto con texto ampliado. Las comparativas toman como punto de partida las capturas de QA anteriores. No se usa una APK de distribución.

La corrida final aprobó los cinco países sin desplazamiento en el perfil normal claro y oscuro, el desplazamiento con texto ampliado en el perfil compacto, y ambas rutas de detalle. CI generó seis comparativas y las capturas individuales del detalle del conductor. [Artefacto](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47867021717/artifacts/16080567443)

El boceto geográfico compartido como imagen en el chat se usó para ajustar la alineación de columnas, las tarjetas, las sugerencias y el panel inferior. La QA de `f8dde59` aprobó nuevamente en claro y oscuro, con cinco países sin desplazamiento en el perfil normal y desplazamiento de respaldo en el compacto. El panel se comprobó con Rusia bloqueada en una respuesta sintética. El artefacto incluye capturas del panel superpuesto al dashboard. [Pruebas](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47869743967) · [Capturas](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47869743967/artifacts/16080524487)
