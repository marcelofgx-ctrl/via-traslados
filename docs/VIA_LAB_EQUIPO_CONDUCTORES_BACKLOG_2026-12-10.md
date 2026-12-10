# VÍA Lab — Equipo y conductores: backlog funcional y visual
Fecha: 2026-12-10 (Uruguay). Estado: relevamiento y propuestas, pendientes de validación y aprobación. No es una implementación.
Base inspeccionada: rama via-v139-private-channel-trial-20261209. No se verificó que coincida con la APK instalada ni con el Worker desplegado.

## 1. Inventario que se debe preservar
- [ ] Validar en APK: listado de administradores, directorio limitado para otros administradores, identificación de habilitación como conductor, teléfono enmascarado, contadores y menú individual.
- [ ] Ficha del administrador: identidad, correo verificado, habilitación operativa, modalidad socio sin comisión y vehículo si existe; ausencia de datos debe ser explícita.
- [ ] Conductores sin rol administrativo: listado, pendientes/aprobados/bloqueados/revocados, correo, teléfono, vehículo, matrícula y capacidad de pasajeros/equipaje.
- [ ] Aprobar, bloquear y rehabilitar conductores; verificar correo y revocación de sesiones/tokens y efecto de acceso biométrico.
- [ ] Nombrar administrador o retirar rol administrativo; solo fundador, no modificar su propio rol, cuenta aprobada y correo verificado; revocar sesiones y exigir nuevo inicio de sesión.
- [ ] Revocar/eliminar conductor: exclusivamente fundador, motivo y confirmación explícita; conservar historial/auditoría y restricciones por viajes/cotizaciones activas y liquidaciones pendientes (esta última en eliminación).
- [ ] Editar vehículo/capacidades de conductor sin rol administrativo, con validaciones actuales.
- [ ] Conservar las reglas de acceso reales: aprobación/bloqueo y edición de vehículo son actualmente rutas de administración general; gestión de roles, revocación/eliminación y condiciones comerciales son del fundador. No ampliar ni restringir permisos sin decisión expresa.

## 2. Condiciones comerciales: ya existen, no duplicar
Ruta Android: Administrar > Despacho y tarifas > Comisiones (también Socios, contratados y permisos) > Modelo de conductores > Editar permisos y comisión.
- [ ] Confirmar en APK instalada la navegación y el guardado.
- [ ] Administradores son socios sin comisión y condiciones no editables en este flujo.
- [ ] Conductores sin rol administrativo: socio o contratado, permiso de ver/cotizar solicitudes generales, permiso de liberar solicitudes a contratados reservado a socios autorizados, comisión sobre cotización.
- [ ] Contratado: 25 % predeterminado, rango API 0–50 %; socio: 0 %. UI actual admite porcentajes enteros. Revisar presentación y ejemplo de cálculo, sin cambiar reglas ni tarifa sin aprobación.
- [ ] Liquidaciones ya tienen acceso separado en Despacho y tarifas; revisar vínculo contextual, no crear otro ledger ni duplicar lógica.
- [ ] Decidir si ficha del integrante enlaza a la configuración comercial existente o reutiliza el componente; confidencialidad exclusiva fundador.

## 3. Rediseño propuesto (pendiente de aprobación)
- [ ] Pantalla principal: Centro de gestión del equipo, tarjetas KPI de administradores, habilitados, pendientes y bloqueados; distinguir número de cuentas únicas de roles superpuestos.
- [ ] Identificar fundador, administradores y conductores sin rol administrativo; estado visible por persona; ficha accesible y acciones contextuales.
- [ ] Solicitudes de incorporación y estados; no confundir error de consulta con ausencia de solicitudes.
- [ ] Historial de gestión del equipo, solo con datos y permisos comprobados.
- [ ] Diseño premium luminoso, degradados suaves, tonos vivos controlados, iconos vectoriales, tipografía jerarquizada, reducir bordes/sombras, sin petróleo; compacto sin scroll para el equipo actual en S23 Ultra. Filtros/paginación para equipo creciente; evitar recortar información.
- [ ] Diseñar y aprobar bocetos de pantalla principal y subpantallas antes de integración.

## 4. Ficha integral y subpantallas propuestas
- [ ] Perfil: identidad/contacto, privacidad, correo verificado.
- [ ] Vehículo: marca/modelo/matrícula/capacidades, edición según rol.
- [ ] Autorizaciones: roles, permisos y habilitación.
- [ ] Operativa: disponibilidad, próximos viajes, distinguir habilitado/disponible/conectado.
- [ ] Rendimiento: viajes realizados/cancelados; definir indicadores, fuente y periodo, sin inventar datos.
- [ ] Comercial: modalidad, permisos, comisión y liquidaciones (reutilizar módulos).
- [ ] Tecnología: APK instalada/ofrecida, actualización pendiente, último contacto; reutilizar Centro de versiones. Último contacto no equivale a conexión en tiempo real.
- [ ] Seguridad: sesiones, bloqueos y revocaciones; auditar capacidad real antes de añadir controles.
- [ ] Auditoría: historial administrativo por integrante, fechas, actor, acción y motivo cuando disponible; acceso restringido.
- [ ] Confirmar para cada apartado si ya existe UI/API, si solo existe API/dato, o si es desarrollo nuevo.

## 5. Revisiones de consistencia y seguridad
- [ ] Revisar efecto de bloquear a conductor con traslados asignados o cotizaciones vigentes: el bloqueo ordinario actual no muestra el mismo guard que revocación/eliminación. Definir política y no aplicarla unilateralmente.
- [ ] Revisar manejo de errores, datos antiguos, carga, falta de conexión, respuestas parciales y estados vacíos; no convertir fallo en cero ni en no habilitado.
- [ ] Revisar edición de vehículo de administrador-conductor: endpoint actual de edición administrativa exige role=driver. No ampliar sin diseño de permisos y aprobación.
- [ ] Verificar habilitación del roster: approved + correo verificado; no confundir con vehículo/documentación, conexión, disponibilidad o aptitud para un viaje específico.
- [ ] Revisar reactivación de revocados (estado bloqueado y marcador lifecycle) y efecto sobre identidad, sesiones y permisos.
- [ ] Verificar controles del backend independientemente de visibilidad de botones, auditoría, identidad y protección del fundador; probar cuentas no autorizadas, errores y concurrencia.
- [ ] Confirmar alcance de visibilidad de información comercial/tecnológica/auditoría para administrador no fundador.
- [ ] Verificar versión real instalada, rama y API desplegada antes de afirmar funcionamiento en producción.

## 6. Método VÍA Lab (propuesta de arquitectura)
- [ ] APK independiente del módulo Equipo y conductores, applicationId propio, coexistencia con APK oficial, sin acceso de escritura a producción.
- [ ] Módulo Android reutilizable en Java/Gradle, mismo código y componentes visuales en Lab y app oficial; evitar dos implementaciones divergentes.
- [ ] Fixtures con perfiles ficticios: fundador, admin conductor, admin sin habilitación, socio, contratado, pendiente con/sin correo verificado, bloqueado, revocado, eliminado (histórico), vehículos con/sin datos, roles insuficientes, viajes/cotizaciones/liquidaciones activas y fallos de red.
- [ ] Adaptador simulado o backend de QA aislado; sin credenciales ni datos personales reales. No reutilizar tokens productivos ni activar distribución real.
- [ ] Validar UI/UX y flujos en S23 Ultra/Android 16, estados límite, accesibilidad, permisos y regresión. Conservar componentes aprobados de Tráfico y seguridad/Acceso geográfico.
- [ ] Solo después de aprobación explícita: integrar el módulo en rama candidata, pruebas APK completa/API/D1, firma y recuperación conforme al flujo oficial; no activar distribución sin autorización.
- [ ] Mantener infraestructura existente y sin servicios de pago; medir beneficio de compilación incremental sin prometer tiempos.

## 7. Prioridad sugerida
P0: inventario funcional real, permisos, bloqueo/revocación, estados erróneos, vehículo de administrador, preservar funcionalidades.
P1: bocetos y Lab de pantalla principal/fichas, conexión a funciones existentes (comercial y versiones).
P2: operativa, rendimiento, seguridad y auditoría extendida tras confirmar datos y reglas.
La prioridad es una propuesta, no aprobación de implementación.

## Referencias de código
- Android: android-driver/app/src/main/java/uy/viatraslados/conductor/MainActivity.java, líneas 4510–4680, 5080–5207, 5492+, 5558+, 6056+.
- API: backend/staff.js, líneas 135–187 y 230–318.
- Roster: backend/operational-v121.js, líneas 39+.
- Revocación/eliminación: backend/admin-v38.js, líneas 141–174.
