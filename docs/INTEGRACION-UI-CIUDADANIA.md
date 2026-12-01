# Integración del rediseño de Zona Segura Android

El rediseño original de `Rediseño-final-UI` parte de `ronny/cierre-sprint-3`. La integración del 30/11/2026 conserva las mejoras de `main` y adapta también Recursos, Unidades, formularios operativos, Patrulla, selector de interfaces, Guías de uso y las bandejas administrativas. Los componentes compartidos de `CivicUi` y los estilos Material mantienen la misma apariencia con los colores propios de cada rol.

Se conservan Otros con texto obligatorio y su borrador, las siete categorías del catálogo, los nombres de los ciudadanos validadores, la revisión administrativa y el acceso a Patrulla. La vista local también incluye las siete categorías. La etiqueta visible Cuadrilla de mantenimiento conserva el código `CUADRILLA` al enviar o editar recursos. No cambia el contenido de la web, las API ni SQL.

El rediseño usa Java, layouts XML y componentes Material. Conserva los contratos de la API y el esquema de SQL Server. El mapa, el selector de roles, las guías y las pantallas accesibles por varios roles requieren revisar los recorridos de cada interfaz cuando se integre.

## Ciudadanía

| Pantalla | Qué hace cada acceso | Comprobación en el teléfono |
| --- | --- | --- |
| Acceso | Ingresar y Crear cuenta cambian de formulario dentro de la misma pantalla. Recuperar contraseña abre su formulario. | Probar campos inválidos, credenciales incorrectas, servidor apagado y acceso correcto al selector. |
| Crear cuenta y recuperación | El fondo blanco indica qué formulario está activo. El registro muestra nombre, correo y contraseña con espacio antes del botón. Al completarse vuelve a Ingresar con el correo listo. Recuperación conserva la solicitud por correo. | Probar correo inválido, contraseña corta, cambio de pestaña y registro contra la API. Comprobar que la vista local informa que el formulario no envía datos. |
| Inicio | El saludo usa el nombre del perfil. Crear reporte, Mis reportes, Mapa de riesgo y Validar abren sus pantallas. Guía ciudadana abre la guía del rol. | Abrir cada destino, usar Atrás y revisar el fundido de entrada y salida de las pantallas. |
| Perfil ciudadano | Muestra el correo de la sesión y una máscara fija de contraseña. Cambiar interfaz vuelve al selector. Cerrar sesión borra la sesión y vuelve al acceso. | Probar una sesión nueva, una sesión anterior sin correo guardado, el cambio con varios roles y el cierre desde el perfil. |
| Nuevo reporte | Obtiene el catálogo, captura GPS, ofrece plantilla y contador, y guarda el reporte mediante la cola existente. | Probar GPS vencido, tipo sin selección, texto inválido y guardado con el servidor apagado después de cargar el catálogo. Desde el historial, guardar debe regresar al historial original. Desde Inicio, debe abrir el historial con la barra inferior. |
| Mis reportes | Todos, En proceso y Cerrados filtran los reportes de la cuenta. Ver estado muestra la descripción completa. Los envíos locales se muestran en un bloque propio. | Probar filtros con resultados vacíos, rotación, reintento de sincronización y aparición del reporte tras recibir confirmación del servidor. |
| Validar | Buscar a 500 metros consulta los reportes cercanos. Confirmar y marcar como falso o spam registran votos distintos. Se muestra el voto ya emitido y se conserva Actualizar. | Probar sin permiso, sin resultados, con pérdida de conexión y con un voto previo. Verificar que el mapa y el historial siguen accesibles desde la barra. |
| Mapa | Conserva filtros, capa, zoom, ubicación, centrado en Santa Cruz y actualización. | Cambiar filtros, ocultar la capa y rotar. Revisar tamaños pequeños, créditos del mapa y uso sin conexión. Abrir también desde Alcaldía para comprobar el tema y el regreso. |

## Personal de Alcaldía y Administración

| Interfaz | Cambios | Comprobación con la API |
| --- | --- | --- |
| Personal de Alcaldía | Tablero azul. La barra abre Inicio, Mapa, Recursos y Órdenes municipales. Las tarjetas abren Intervenciones y Unidades. Perfil reúne Cambiar interfaz, Guía de uso y Cerrar sesión. | Ingresar con una cuenta municipal, abrir cada destino y regresar. Probar reintento sin conexión, sesión vencida y acceso revocado. |
| Administración | Tablero morado con acceso a Verificar reportes y Moderación. Perfil reúne Cambiar interfaz, Guía de uso y Cerrar sesión. | Probar cuenta autorizada, rol revocado y reintento. Abrir ambas bandejas y usar registros de prueba para verificar motivos, decisiones y confirmaciones. |

La validación vecinal sigue en Ciudadanía. La verificación manual y la moderación se abren desde Administración. Las rutas verificadas y las pruebas específicas del tablero están en la [nota de Administración](INTEGRACION-UI-ADMINISTRACION.md).

## Archivos y dependencias

- Acceso, perfil y sesión. `MainActivity.java`, `SessionStore.java`, `activity_main.xml` y recursos `auth_*`. La recuperación se construye en `CommunityActivity.java`.
- Inicio. `HomeActivity.java`, `activity_home.xml` y recursos `citizen_home*`. Los destinos aprovechan el selector, la guía y la navegación existentes.
- Reportes y validación. `ReportsActivity.java`, `CommunityActivity.java` y `report_history.xml`. `CommunityActivity` también contiene código institucional, por lo que conviene revisar los cambios del diff por pantalla.
- Mapa compartido. `RiskMapActivity.java`, `activity_risk_map.xml`, recursos del mapa y archivos `mapa.js` y `mapa.css`.
- Tablero de Alcaldía. `MunicipalActivity.java`, `activity_municipal.xml` y recursos `municipal_*`. Abre las pantallas existentes de `OperationsActivity` y `RiskMapActivity`.
- Tablero de Administración. `AdminActivity.java`, `activity_admin.xml`, `admin_home.xml` y las rutas administrativas de `CommunityActivity.java`. `interface_themes.xml` forma parte del cambio de los tableros.
- Vista local. El tipo de compilación `preview` usa `app/src/preview/AndroidManifest.xml` y las rutas de muestra en `MainActivity`, `AuthApi`, `CommunityApi` y `ReportsActivity`. La vista local sirve para revisar la presentación sin abrir el servidor y no envía reportes ni votos.

## Verificación previa a la publicación

- La integración compiló `assembleDebug`, `assemblePreview` y `assembleDebugAndroidTest`. `testDebugUnitTest` conserva siete pruebas aprobadas. `lintDebug` terminó con cero errores y 112 advertencias; no se ocultaron errores con un baseline ni se aumentó la versión mínima de Android.
- Se comprobó que la lógica que muestra ciudadanos validadores y revisión administrativa coincide con la de `main`, que Otros conserva su borrador y sus límites, y que la navegación operativa mantiene `PatrolActivity`. La comparación no registra cambios en MVC, Spring, SQL, despliegue ni las guías compartidas.
- La prueba instrumentada solo se compiló. El intento de abrir un emulador aislado no pudo completarse por falta de memoria disponible y se cerró únicamente esa instancia de prueba. Quedan pendientes la comprobación visual en dispositivo y los recorridos reales con GPS y API; no se probaron acciones sobre cuentas reales.
- `debug` usa la conexión normal y el identificador `com.example.zonasegura`. Se conserva la dirección Wi-Fi de `main`: `http://192.168.0.5:8080`. Para USB, compilar con `-PzonaApiUrl=http://127.0.0.1:8080` y configurar `adb reverse tcp:8080 tcp:8080`. `preview` se instala aparte y permite revisar el recorrido ciudadano con datos de muestra.
- Los cambios locales de certificados, configuración de red Android y demo de sprint quedaron fuera de los commits del rediseño. Los APK se generan desde Gradle y `local.properties` corresponde al equipo que compila.

## Límites conocidos

- El formulario de recuperación ya existía. La documentación del backend registra el restablecimiento como pendiente.
- Mis reportes conserva el selector de fotografías anterior. Spring carece de la ruta de carga documentada en [pendientes del proyecto](PENDIENTES-RONNY.md). El APK de vista local no ofrece esa carga.
- La confirmación de GPS, de votos y de sincronización de extremo a extremo necesita un teléfono y la API. El APK de vista local permite recorrer pantallas con datos de muestra, pero no verifica esos servicios.
