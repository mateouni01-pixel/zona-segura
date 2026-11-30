# Integración del tablero Android de Administración

El tablero forma parte de `Rediseño-final-UI`. Sus archivos principales son `AdminActivity.java`, `activity_admin.xml`, `admin_home.xml` y las rutas internas en `CommunityActivity.java`. Para integrar el tema compartido, verificar los APK y revisar el alcance de los otros roles, consulta la [guía general de Android](INTEGRACION-UI-CIUDADANIA.md).

## Destinos revisados en código

| Control | Destino o comportamiento |
| --- | --- |
| Verificar reportes | Abre la bandeja de verificación de `CommunityActivity`, que consulta `GET /api/admin/reportes-verificacion`. |
| Moderación | Abre la bandeja de moderación de `CommunityActivity`, que consulta `GET /api/moderacion/reportes`. |
| Perfil | Abre las opciones Cambiar interfaz, Guía de uso y Cerrar sesión. Cambiar interfaz lleva al selector, Guía de uso abre la guía de Administración y Cerrar sesión borra la sesión y vuelve al ingreso. |
| Reintentar | Repite las comprobaciones de perfil, rol y acceso administrativo tras un error de conexión. |

El saludo usa el nombre del perfil devuelto por la API. Las dos bandejas aparecen tras comprobar el rol y el acceso administrativo. Los contratos y formularios de decisión siguen en el flujo existente, incluidos los motivos y confirmaciones. Este cambio cubre el tablero inicial. El rediseño de listas y detalles queda para las siguientes ventanas.

## Verificación

- El APK debug y el APK de pruebas instrumentadas compilaron. Las siete pruebas unitarias pasaron.
- En teléfono con el servidor, probar una sesión autorizada, una sesión vencida, un rol revocado y un fallo de red seguido de reintento.
- Abrir ambas bandejas y regresar al tablero. Probar con registros de prueba las decisiones permitidas, la validación del motivo y la confirmación antes de enviar.
- Comprobar el selector, la guía y el cierre de sesión, así como el tamaño del texto y la navegación Atrás. Ejecutar `connectedDebugAndroidTest` con un dispositivo conectado.
