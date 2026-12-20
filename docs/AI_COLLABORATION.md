# Colaboración ChatGPT + GitHub Copilot Pro

## 1. Alcance y responsabilidades

Esta guía complementa `AGENTS.md` y los contratos vigentes. El repositorio y las evidencias verificadas son el punto de coordinación, aunque una conversación de IA no comparta memoria con la otra. Las instrucciones no son un permiso técnico ni sustituyen las protecciones de GitHub.

| Responsable | Tarea |
| --- | --- |
| Marcelo (fundador) | Prioridades, aprobación de alcance/estética, autorización de cambios sensibles, integración protegida, publicación privada y, por separado, general. |
| ChatGPT | Análisis, diseño con el usuario, especificación/criterios, coordinación, diagnóstico y revisión de resultados; implementación cuando se le asigne explícitamente. |
| Copilot | Investigación del repo, implementación acotada, regresiones y PR revisables, cuando se le asigne. Puede revisar en modo lectura sin interferir con el escritor. |
| GitHub Actions | QA, build, firma, publicación y retención por circuitos aprobados; no decidir cambios ni activar distribución general por sí mismo. |

La asignación es por tarea: una sola IA edita; la otra revisa. No se presupone acceso directo de ChatGPT al chat de Copilot, ni viceversa.

## 2. Fuente de verdad por componente

| Componente | Verificación al iniciar |
| --- | --- |
| Documentación | `main`: `AGENTS.md`, esta guía y `.github/copilot-instructions.md`. Consultar también instrucciones locales de la rama; no fusionar `main` entero a una rama de producción para traer instrucciones. |
| APK conductores | Leer [ledger protegido](https://github.com/marcelofgx-ctrl/via-traslados/blob/via-production-release/releases/android/ledger.json) y [operación APK](https://github.com/marcelofgx-ctrl/via-traslados/blob/via-production-release/docs/APK_OPERACION.md). Resolver el SHA fuente candidato, rama de desarrollo validada, versión instalada/ofertada y canal. Distinguir el código fuente de los commits de registro/firma. |
| WEB pasajeros | `via-traslados-web-prod` efectivamente activo y artefactos de su publicación; `pages-release` / Pages son independientes. Ver [mapa de despliegue](DEPLOYMENT_MAP.md) y [contrato UI](VIA_UI_SAFETY_CONTRACT_2026-11-23.md). |
| API y D1 | Worker API activo, versión, tráfico, contrato y migraciones aplicadas. `via-production-release` conserva datos de control e implementaciones históricas, no acredita por sí misma todos los despliegues. Consultar historial y pruebas. Nunca modificar una D1 productiva en QA. |

Consulta `PROJECT_STATUS.md` cuando exista en la base, pero contrasta sus fechas y evidencias con la última entrega. No interpretar archivos ausentes de `main` como funcionalidad inexistente.

**Adopción de estas instrucciones:** una vez aprobada la propuesta, Copilot debe usar la versión canónica de `.github/copilot-instructions.md` y esta guía de `main`. Antes de trabajar en ramas antiguas o paralelas, abrir ambos documentos explícitamente y añadirlos al contexto de sesión si no se cargan automáticamente. Si una herramienta no puede leerlos, no encargarse de escrituras hasta tener el contexto. Llevar los documentos a otras ramas requiere una propuesta documental separada, tras verificar triggers. Nunca fusionar ramas funcionales solo para propagar instrucciones. No cambiar `AGENTS.md` sin revisión específica.

## 3. Flujo de cada tarea

1. **Definir:** acordar objetivo y criterios medibles; para visuales, boceto o referencia aprobada, incluido comportamiento. Distinguir análisis de solo lectura, implementación QA y publicación autorizada.
2. **Asignar y reservar alcance:** revisar issues, PR abiertos, ramas y ejecuciones antes de empezar. Usar un issue o PR como registro compartido: un responsable escritor, base ref/SHA, archivos permitidos y fuera de alcance. No iniciar tarea solapada sin acordar un traspaso. Si no hay lectura/escritura del registro, mantener solo análisis o pedir decisión.
3. **Implementar:** crear rama aislada desde la base correcta, comprobando que su nombre/paths no activan procesos no autorizados. Cambios mínimos; preservar versiones y contratos, sin refactor ajeno. No hacer commits sobre la rama de otro.
4. **Entregar:** abrir PR revisable contra la base adecuada (documentación en main; cambios funcionales en la línea verificada, no forzarla a main). Incluir diff, resultados de pruebas, comandos y enlaces, evidencia visual cuando proceda y rollback. No solicitar publicación como parte implícita de un PR.
5. **Revisar:** la otra IA revisa el diff/base de solo lectura y comprueba los casos que podrían perderse. El escritor resuelve observaciones y actualiza evidencia. Si cambió la base, revisar conflictos y repetir solo los controles afectados. No conceder autoaprobaciones a las IA.
6. **Autorizar e integrar:** Marcelo decide el siguiente paso. Comprobar todas las reglas y checks; no activar cambios productivos por un merge documental. Cerrar o transferir explícitamente la reserva de tarea una vez concluida.

### Ficha compartida (usar en issue/PR o copiar al chat si no hay conector)

- Objetivo / criterios de aceptación:
- Modo: lectura / implementación QA / publicación explícitamente autorizada:
- Responsable escritor y revisor:
- Componente / entorno / base ref y SHA:
- Archivos permitidos / excluidos:
- Dependencias, otras tareas abiertas y posibles colisiones:
- Pruebas requeridas y resultados (reales/sintéticos):
- Evidencia: PR, commits, capturas, corrida exacta:
- Estado: pendiente / en curso / revisión / bloqueado / listo / cerrado:
- Riesgos, rollback y siguiente acción autorizada:

## 4. Límites de publicación y regresión

- Los canales son independientes. Una publicación WEB no altera APK, API ni D1; una APK privada no habilita su versión general. No tocar catálogos, flags, migraciones, credenciales, DNS, otros proyectos ni costos sin autorización para ese alcance.
- En APK, seguir el documento protegido `docs/APK_OPERACION.md`: reservar versión y recuperación monotónica solo cuando se autorice; build y revisión sin firma; PR de **solo ledger** con evidencia exacta; merge del propietario después de checks; firma y validación de instalación API 28/32/35/36 (o matriz vigente); segundo registro con evidencia firmada; publicación en canal fundador y verificación de oferta privada. Verificar etapa, código, base, blob esperado, hashes y controles de la PR antes de cada transición. Una entrada antigua pendiente se concilia, no se salta. Nunca simular resultados, modificar el circuito para evitar requisitos ni publicar artefactos privados públicamente.
- Diferenciar artefacto creado, revisado, firmado, publicado, oferta detectada, descarga verificada e instalación física. Confirmar la última con Marcelo. La distribución general y rollback requieren decisión específica; conservar recuperación probada y catálogos vigentes.
- Reusar funcionalidades y pruebas, no reemplazarlas: tarjetas WhatsApp completas (imagen + texto/enlace, registrado e invitado, idiomas, estados), correo/web independientes, autenticación y sesión, geocodificación, roles y reglas de fecha, historial y reservas. No probar productos con datos ni envíos reales sin autorización.
- Cambios UI: comparar con diseño aprobado y comprobar resultado real, no solo captura o DOM, en móviles y con textos largos, estados y diálogos. Proteger límites visual/funcional, recursos y hashes según contrato. No crear nuevos servicios de pago ni infraestructura sin aprobación.
- No eliminar ni debilitar tests para obtener verde. En caso de fallo aislar el primer error relevante y reutilizar evidencia válida; no repetir compilaciones innecesarias. No informar producción sin verificar versión efectivamente activa y las pruebas aplicables.

## 5. Ahorro de tiempo y créditos

Usar primero búsquedas de solo lectura, diffs y pruebas pequeñas. Entregar contexto mediante la ficha, PR y archivos concretos, no mediante una nueva auditoría del repositorio en cada turno. Para una ejecución autorizada, enviar el enlace directo a Marcelo y esperar su aviso de finalización; al retomar verificar estado y logs solo cuando hagan falta. Las pruebas automáticas normales de una PR documental son distintas de una compilación o despliegue de APK. No hacer polling repetitivo durante la ejecución.

## 6. Formato de traspaso y entrega

En español: objetivo, cambios y límites, versión/commit y entorno, estado real, evidencia con conteo de pruebas, procedimiento reproducible, riesgos/recuperación, pendientes y responsable siguiente. Para una entrega solo de código o documentos no dirigir a la web productiva como si hubiera cambios allí. Terminar con **Enlace para probar / verificar** según `AGENTS.md`.

## Referencias revisadas para esta propuesta (20/12/2026)

- `main` en `e1cd333904c164271161cb577f5dd21fcda734e3`: AGENTS.md, contrato de seguridad UI y mapa de despliegue.
- `via-production-release` en `0aa875c407f46f183e8a7c00403f2d765715fe19`: operación APK y ledger (rama de control, no base Android). No se encontró AGENTS.md en su árbol.
- Fuente Android 1.4.35 `38531628efd40261a6c375ad7a3555991498acba` y rama web `via-web-selector-20261219`: AGENTS.md con indicaciones adicionales de checkout aislado; PROJECT_STATUS.md debe contrastarse por fecha.
- Estos SHA son fotografías de referencia, no instrucciones de usar versiones antiguas. La vigencia se verifica en cada nueva tarea.
