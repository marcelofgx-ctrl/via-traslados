# Operación de APK privadas

La rama de control es `via-production-release`. El propietario incorpora allí los registros revisados mediante el procedimiento protegido de GitHub. El compilador se mantiene en las ramas de desarrollo. El registro de producción conserva el código, SHA, origen y evidencia de cada pareja. Un cambio de workflow se revisa por separado.

## Ciclo habitual desde una conversación o GitHub

[Guía del conector y de los dos registros](https://github.com/marcelofgx-ctrl/via-traslados/blob/main/docs/APK_OPERACION.md). La [base Android verificada de 1.4.16](https://github.com/marcelofgx-ctrl/via-traslados/tree/via-v1416-verified-base-20261213) conserva el código de desarrollo y el registro ya sellado. Para versiones posteriores usar la última base validada y comprobar siempre el registro vigente de esta rama protegida.

El revisor de compilaciones en `main` y el trabajo `review-signed` de esta rama producen `APK_EVIDENCE`. Solo una propuesta `REVIEW_ONLY` de la etapa correspondiente y con la base vigente sirve para preparar una PR. `REPLAY_MATCH` es una comparación histórica. Con `NO_TRANSITION` o trabajos omitidos no se presenta un registro nuevo. Si falla exclusivamente `review-signed`, revisar la causa y la reserva antes de reintentar solo la revisión. No repetir la firma ni relanzar el flujo completo para obtener la propuesta.


1. Reservar códigos nuevos en la rama de desarrollo. El compilador existente se inicia mediante push y valida Android 28, 32, 35 y 36.
2. Incorporar en una PR dirigida a la rama de control únicamente el cambio en `releases/android/ledger.json` que agrega la entrada con los binarios sin firmar aprobados. El merge del propietario genera el push de firma. La revisión sin secretos clasifica el cambio y la firma vuelve a comprobar el origen, los hashes y la reserva de códigos.
3. Cuando terminen la firma y sus cuatro instalaciones, incorporar mediante otra PR de registro la evidencia firmada en esa misma entrada. Conservar todos sus campos aprobados. El merge inicia la publicación para el fundador desde el paquete cifrado. El selector comprueba la ascendencia firmada y la versión realmente probada como origen de instalación.
4. En Android, con la sesión fundadora, abrir **Ajustes → Buscar actualizaciones → Actualizar**. El **Centro de versiones** muestra la oferta. La distribución general requiere una decisión separada del fundador.
5. Revisar el trabajo de retención después de la publicación. Protege las tres generaciones recientes, la general y las dependencias identificadas. Antes de retirar una pareja privada verifica referencia de respaldo, D1, instalaciones, eventos pendientes, tickets y excepciones. Conserva las filas históricas y el despliegue anterior. Los APK públicos históricos requieren evidencia adicional de descargas directas. La deduplicación compara dos copias cifradas y conserva la de vencimiento posterior. El resumen registra solamente los bytes de artefactos retirados y verificados.

En una conversación normal con acceso de escritura al repositorio se pueden preparar las PR de datos. La capacidad de fusionarlas depende de la identidad, las reglas de GitHub y las aprobaciones vigentes. La compilación, la firma, la distribución y la rotación se ejecutan en GitHub Actions después de los cambios aprobados. No se necesita crear un workflow por versión.

## Control de cada PR antes de la firma o publicación

En la ejecución de QA funcional, abrir el trabajo obligatorio `test` y buscar `APK_PR_CHECK`. Si cambia el registro, el control compara el árbol de fusión con la base de la PR, exige que solo cambie `releases/android/ledger.json` y valida una única transición. Compara también el historial, el formato y las pruebas del canal privado. Las sesiones, los tickets y la base SQLite de estas pruebas son sintéticos.

Antes de fusionar, cotejar `stage`, `code`, `base` y `proposedBlob` con la etapa, el código, la base y el `expectedBlob` de la propuesta `APK_EVIDENCE`. Si difieren, detener la integración y revisar la evidencia. La etapa `none` es normal para mantenimiento sin cambios de registro. Usar la cabeza exacta revisada y esperar los controles `test` y `safety`.

Los dos merges siguen a cargo del propietario. Las tareas de lectura carecen de permisos para crear o aprobar PR. Además, un push con el token interno de Actions no activa el flujo siguiente por push. No utilizar credenciales personales en los workflows. Si una conversación no tiene escritura autorizada o una operación es rechazada, conservar la propuesta para la aprobación permitida en GitHub.

## Contingencia desde el teléfono

Desde Chrome, abrir el workflow correspondiente y tocar **Run workflow**. Elegir la rama **via-production-release**. Para publicar, indicar el código ordinario y **candidate**. Para ofrecer su rollback al fundador, usar el mismo código ordinario y elegir **recovery**. Antes de reintentar una firma, comprobar el registro protegido de reserva y el artefacto generado. Un intento ambiguo de firma requiere reconciliar la reserva antes de continuar.

- [Compilación](https://github.com/marcelofgx-ctrl/via-traslados/actions/workflows/apk-build.yml)
- [Firma y verificación de instalación](https://github.com/marcelofgx-ctrl/via-traslados/actions/workflows/apk-sign.yml)
- [Publicación privada y selección de rollback](https://github.com/marcelofgx-ctrl/via-traslados/actions/workflows/apk-private-publish.yml)
- [Retención y conciliación](https://github.com/marcelofgx-ctrl/via-traslados/actions/workflows/apk-retention.yml)
- [Verificación protegida de una pareja](https://github.com/marcelofgx-ctrl/via-traslados/actions/workflows/apk-private-verify.yml)

## Verificación posterior a la publicación

En la ejecución de publicación revisar también los pasos de `retention`. El flujo admite que este trabajo falle sin anular la publicación. El registro `private-offer-proof` comprueba versiones, hashes, tamaños, privacidad y orígenes de actualización. `prior_verified` acredita actividad privada anterior asociada a la versión de origen. `detected` acredita un informe de detección del nuevo código. `verified` refleja la comprobación de descarga por la app. Ninguno sustituye la revisión física del teléfono.

El seguimiento debe consultar la reserva por su commit de desarrollo y la firma y publicación por los dos commits de fusión en la rama protegida. El SHA de la fuente Android por sí solo no identifica esas ejecuciones.

La [publicación de 1.4.16](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/49144999946) usó 4198 → 4200 → 4201, con 4196 general. El [primer control independiente](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/49145470925) leyó el catálogo y el manifiesto privado. Para ofrecer la recuperación de este ejemplo se elige el código ordinario 4200 y la opción `recovery`. Esta acción queda reservada a una decisión expresa.

## Referencias históricas

La publicación de 1.4.7 utilizó la pareja 4182/4183, con 4180 como predecesora privada probada y 4178 como general. La introducción del disparador por push no requiere modificar esta entrada. [Publicación 4182](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48965914515) · [Firma y validación](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48963598073).


La [rotación inicial](https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/48985762724) retiró del origen 4166–4177, con 1.643.875.992 bytes de APK fuera del manifiesto activo. El nuevo origen es `0c2b012c-481f-4081-b633-2d0e2005bfee`. Permanecieron seis binarios privados y veinte públicos históricos. Los bytes retirados del manifiesto no expresan liberación física facturable en Cloudflare. Cuando GitHub demore en reflejar un borrado, consultar el ID original y la copia conservada. El recibo previo a la operación no cuenta como espacio liberado.
