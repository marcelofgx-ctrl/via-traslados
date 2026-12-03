# Vía Traslados — web de pasajeros V31.4.14 — base estable
Fecha: 2026-12-03 (Uruguay).
## Identificación
- Producción: https://viatraslados.com/?v=31.4.14
- Worker web: via-traslados-web-prod.
- Versión Cloudflare activada y verificada por CI: cfb991ab-69f2-40ab-acde-b1ee1e8b3ed3.
- Rollback inmediato V31.4.13: c2b2a8b5-d611-42d1-bd19-c7483ed0572b.
- Commit fuente de despliegue: 491a5e58445e078a76703420480374a48df04354.
- Rama de origen: via-web-v31411-location-hint-20261203.
- Ejecución exitosa: https://github.com/marcelofgx-ctrl/via-traslados/actions/runs/47078424626 (job 144155673064).
- Rama estable: via-web-v31414-stable-prod-20261203.
## Alcance validado
Calendario premium; reloj único a la izquierda; fecha/hora completas; pasajeros 1–4 en ambos selectores y validación web; ayuda temporal Mi ubicación sobre brújula; versión visible; caché SW actualizada. CI pasó pruebas de recuperación de sesión y borrador, coordenadas, OTP, controles de fecha, hora, ubicación, y verificación de archivos públicos. Se verificó el candidato inactivo antes de activarlo. El rollback automático no fue necesario.
## Límites y operación
Consolidación documental y rama de referencia: no implica un nuevo despliegue ni modificar API, D1, APK, secretos ni DNS. La fuente del release reconstruye assets a partir del artefacto previo y archivos productivos, por lo que esta rama no constituye por sí sola una copia autónoma de todos los assets publicados. Mantener la versión Cloudflare indicada y no borrar el rollback. Para revertir, verificar primero la versión activa y la compatibilidad con la API vigente; restaurar solo el Worker web a la versión anterior y verificar dominio, assets, reserva y autenticación. No ejecutar un rollback sin incidencia o autorización.
La captura del usuario muestra V31.4.14 en el inicio; no se ha repetido una prueba manual en Android/iOS durante esta consolidación. Próximas mejoras deben partir de esta referencia y preservar el estado actual con pruebas y rollback; no modificar main automáticamente.
