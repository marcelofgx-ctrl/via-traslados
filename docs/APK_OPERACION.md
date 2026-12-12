# Operación de versiones Android de Vía Traslados

Actualizado el 12 de diciembre de 2026. GitHub Actions registra el compilador, la firma y el publicador. El último [control protegido de 4180/4181](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48918894905) comprobó 137.091.769 y 137.075.385 bytes, respectivamente, la general 4178, dos instalaciones en 4178 y cero tickets vigentes. La [primera publicación](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48956714926) se detuvo en la preparación del origen por el tipo de módulo del índice. La [ejecución corregida](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48957478552) utiliza un módulo de texto. Consultar su conclusión antes de anunciar disponibilidad.

## Estado y procedencia

| Pieza | Referencia comprobada |
| --- | --- |
| Distribución general | D1 informó 4178, versión 1.4.5, el 11 de diciembre a las 17:46 en Uruguay. Dos instalaciones informaron 4178. Consultar de nuevo antes de escribir. |
| Candidata | 4180, versión 0.1.4.6. SHA-256 `5432047947b0d6a821703bf450e60808a1f13a0ed5c1a1dacde4029a0a6689f2`. |
| Recuperación | 4181, versión 0.1.4.5-rollback. SHA-256 `3ed16d0d03b30796536de1b4d1d497f799f597f1d91ceb38cdea32fca89d61e6`. |
| Fuente compilada | `0bffe54308b736f83d2ba00a245c3d5d32fe3d1b`. La rama original avanzó después hasta `2163ce099fb15e970e54f3ac175df03cf6a4c46d`. La recuperación compiló `77a1b941b0845ee365867925be26ab0cd91197aa`. |
| Fuente de firma | `via-production-release` en `68ab3d69db44718208cff64feea90526217c00c0`. |
| Paquete cifrado | Artefacto 16524917794, vigente hasta el 18 de diciembre. Copia 16526978233, vigente hasta el 10 de enero de 2027. El ZIP de la copia tiene un digest diferente. Su trabajo de conservación comparó el contenido cifrado. |
| Despliegues observados | API `db8557cd-04a0-45ca-b644-dcfac55d7dd2`, origen APK `4ebb60e8-774a-45bf-9bc6-e8fb8e8dec45`, web `5cea6598-356e-4515-9991-dcd2e88d11e6`. |

[Compilación](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48790506745) · [Firma e instalación sobre API 28, 32, 35 y 36](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48790681901) · [Verificación de la copia cifrada](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48794041889) · [Nueva lectura de D1 y despliegues](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48781848641/attempts/2) · [Verificación en GitHub del contrato y de los registros de firma](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48873331093)

## Desde el teléfono

1. En Chrome, iniciá sesión en GitHub con tu cuenta propietaria. Abrí [Publicar candidata privada](https://github.com/marcelofgx-ctrl/via-traslados/actions/workflows/apk-private-publish.yml).
2. Tocá **Run workflow**. Elegí **via-production-release**, ingresá el código ordinario aprobado (para 1.4.6, **4180**), dejá **candidate** y tocá **Run workflow**. Un intento nuevo usa la revisión actual de la rama. **Re-run jobs** conserva la revisión anterior.
3. Abrí la ejecución. Buscá el resumen del publicador con los códigos publicados y los UUID efectivamente activos. Si necesitás inspeccionar una firma por separado, el [verificador protegido](https://github.com/marcelofgx-ctrl/via-traslados/actions/workflows/apk-private-verify.yml) usa la misma rama y el mismo código.
4. Cuando una publicación privada quede confirmada, entrá con tu cuenta fundadora en la APK instalada. Tocá **Ajustes → Buscar actualizaciones → Actualizar** y comprobá el número de versión antes de aceptar el instalador. En Solicitudes también está **Buscar actualizaciones** en el menú. **Centro de versiones** sirve para consultar el catálogo. La aprobación general tiene un efecto distinto y requiere una decisión expresa del fundador.

## Desarrollo y compilación

El desarrollo Android y las pruebas de infraestructura están en `via-v146-consolidation-20261211`. El registro de código en `releases/android/ledger.json` identifica los commits completos de candidata y recuperación. La rama predeterminada `main` registra los procedimientos manuales de GitHub. Evitar mezclar toda la antigua aplicación de `main` con el desarrollo de la 1.4.6.

Para una futura candidata, incorporar en la rama de control una reserva nueva con `code`, `version`, `source`, `recoveryCode`, `recoveryVersion`, `recoverySource` y `channel: founder`. Conservar las entradas selladas y el límite histórico. La recuperación utiliza el commit exacto de la candidata previa y un código superior al de la nueva candidata. La primera pareja libre en el registro consultado es 4182/4183. Volver a contrastarla con firma y catálogo al reservarla.

El [compilador parametrizado](https://github.com/marcelofgx-ctrl/via-traslados/actions/workflows/apk-build.yml) acepta el código reservado. Usa dos fuentes por SHA completo, JDK 17, Gradle 8.9 con caché y la matriz de regresión Android 28, 32, 35 y 36. Los productos temporales nuevos tienen siete días de retención. El código 4180 está sellado y el plan bloquea su recompilación. Se probó el plan con parámetros de una generación futura. La compilación e instalación de esa generación quedan pendientes de una versión real.

La firma vigente de 4180 usó el entorno `production-signing`. La [firma parametrizada](https://github.com/marcelofgx-ctrl/via-traslados/actions/workflows/apk-sign.yml) recibe el código reservado en la rama `via-production-release`. Revisar y agregar al registro de esa rama el `buildRun`, `buildCommit` (SHA de la definición de compilación), `buildBranch`, `approvedBuildWorkflowBlob` y los objetos `unsignedCandidate` y `unsignedRecovery`, cada uno con `id`, `archiveSha256` y `apkSha256`. Deben coincidir el origen de cada binario, los siete trabajos y la identidad Android. La firma reserva los dos códigos en un único cambio de D1 antes de utilizar el certificado. Ante un fallo posterior, recuperar el paquete cifrado ya generado si existe. Ante una firma ambigua sin respaldo, retirar esa reserva y usar códigos nuevos. La primera validación completa de este firmante requerirá una candidata nueva autorizada.

Tras la matriz de instalación, incorporar al registro aprobado `signingRun`, `signingCommit`, `signingWorkflow` (`apk-sign.yml`), `buildWorkflow` (`apk-build.yml`), `artifactId`, `artifactDigest`, `artifactName`, ambos hashes y el código y hash de la general probada. La aprobación del registro sigue siendo un cambio de metadatos revisado. El publicador acepta esa entrada sin cambios en los workflows. El verificador manual comprueba el repositorio, ejecución, commit, trabajos de firma, digest del ZIP, contenido firmado, paquete, SDK y linaje. La clave de firma, el secreto de cifrado y los APK en claro pertenecen al runner autorizado.

## Publicación y recuperación

El origen actual sirve APK privadas por el service binding `VIA_PRIVATE_APKS` y el entrypoint `PrivateDownloads`. La API comprueba sesión, rol, autorización fundadora, ticket y hash. El módulo desplegado de la 1.4.5 contiene condiciones fijas. El módulo generalizado en `backend/private-apk.js` verifica un selector `driver_app_founder_offer` ligado a la versión general, al hash y al candidato exacto. Revalida el catálogo fundador y tiene pruebas con SQLite. Su migración al paquete activo comprueba la identidad del archivo de origen mediante `scripts/apk-prepare-gateway.py`.

En la rama de consolidación, `scripts/apk-stage-origin.py` valida identidad, firma, bytes, tamaños y privacidad, y genera los fragmentos en un directorio temporal. La lista explícita `releases/android/legacy-public.json` contiene los hashes de las únicas descargas históricas aceptadas en el origen público. El procedimiento recorre los archivos inventariados y comprueba las descargas parciales. El inventario de entrada debe incluir todo el contenido que se pretende conservar. Desplegar una carpeta que solo contenga la nueva pareja podría retirar las otras descargas.

El registro `scripts/apk-private-catalog.cjs` prepara una única sentencia SQLite para candidata, recuperación y oferta privada. Requiere evidencia de origen de ambos APK y compara la general y el selector previo en la misma sentencia. Una repetición idéntica conserva el catálogo. Un conflicto obliga a releerlo. El flujo de producción debe verificar también las tres filas después de escribir. La opción **recovery** del mismo publicador utiliza el código ordinario de la pareja. Solo seleccionarla para una recuperación deliberada, después de una publicación satisfactoria. Verifica la pareja existente, el origen, el módulo de autorización y la general, y cambia únicamente el selector del fundador. Respeta el aumento de versionCode exigido por Android. La validación física de la recuperación se realiza por separado.

Ante un fallo antes del registro, conservar el catálogo y la versión en servicio. Si se pierde la respuesta al registrar, releer las tres claves y el despliegue antes de reintentar o revertir. Un fallo posterior exige comprobar si un dispositivo recibió ya la oferta y mantener disponible su recuperación. Los trabajos históricos de firma y publicación contienen códigos, SHA y despliegues antiguos. Reejecutarlos podría operar sobre otra versión.

## Retención y almacenamiento

El manifiesto del origen que seguía activo en la lectura del 11 de diciembre comprendía veinte APK públicas y catorce privadas. GitHub enumeró 664 artefactos vigentes, con 20.145.261.733 bytes de tamaños informados. Este total incluye QA y otras versiones. No representa un ahorro ni el cargo de una factura.

La política habitual protege tres generaciones ordinarias, las recuperaciones entre ellas y la recuperación explícita de la general. Además conserva referencias en curso, dependencias operativas y excepciones verificadas. El plan exige datos recientes, historial y respaldo comprobados. Permite dejar de proteger una instalación antigua si existe prueba de actualización directa a la general. El historial de metadatos y Git permanece disponible. El código del plan produce elementos para revisión. La retirada automática de producción queda pendiente.

Para esta migración conservar 4176/4177, 4178/4179 y 4180/4181 mientras se verifican las dependencias. Los respaldos antiguos 16522130500, 16521831433, 16521388842, 16522225353 y 16521222198 todavía dependen de la retirada del publicador acumulativo. El control de telemetría agrega por código y preserva la privacidad de las personas. El grupo de firma admite nueve ramas según su política actual. GitHub informó `protected: false` para `main` y `via-production-release`. La política del entorno y la protección de las ramas requieren verificaciones separadas antes de automatizar escrituras privilegiadas.

## Reanudación técnica

1. Consultar la última ejecución del verificador manual y volver a leer la general y el despliegue inmediatamente antes de operar.
2. Integrar publicación y firma parametrizadas con un origen confiable de código y con el mecanismo de aprobación del propietario. Validar la reutilización de activos estáticos mediante un índice de fragmentos antes de retirar las dependencias antiguas.
3. Verificar en vista previa y después en vivo el rechazo público del APK, rollback y fragmentos, las respuestas de la API y la descarga autenticada por identidad. Comparar el SHA de extremo a extremo. Incorporar la oferta con la general vigente y validar el Centro de versiones. El propietario realiza la prueba física en el S23 Ultra.
4. Ejecutar retención por separado con dependencias, tickets, instalaciones y recuperaciones frescas. Registrar identificadores y bytes retirados solo tras comprobar la retirada. Mantener el Worker central y la web en servicio.
5. Para el ciclo rutinario, usar los controles manuales disponibles en Actions. Una sesión con acceso de lectura puede revisar evidencias. Los cambios de código y workflows requieren escritura autorizada. Esta intervención aún no habilita un botón único de publicación.
