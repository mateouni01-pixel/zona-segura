# Integración del rediseño de Zona Segura Android

La rama `Rediseño-final-UI` parte de `ronny/cierre-sprint-3` e incluye el acceso, Ciudadanía y los tableros de Personal de Alcaldía y Administración. El alcance institucional de esta entrega cubre los dos tableros y sus enlaces a las pantallas existentes.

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

- Compilaron `assembleDebug`, `assemblePreview` y `assembleDebugAndroidTest`. El informe de `testDebugUnitTest` registra siete pruebas aprobadas. La prueba instrumentada se compiló, pero quedó pendiente de ejecutar al no haber un teléfono conectado.
- `debug` usa la conexión normal y el identificador `com.example.zonasegura`. Por defecto apunta a `http://127.0.0.1:8080`. Para probarlo por USB con Spring activo, configurar `adb reverse tcp:8080 tcp:8080`. `preview` se instala aparte y permite revisar el recorrido ciudadano con datos de muestra.
- Los cambios locales de certificados, configuración de red Android y demo de sprint quedaron fuera de los commits del rediseño. Los APK se generan desde Gradle y `local.properties` corresponde al equipo que compila.

## Límites conocidos

- El formulario de recuperación ya existía. La documentación del backend registra el restablecimiento como pendiente.
- Mis reportes conserva el selector de fotografías anterior. Spring carece de la ruta de carga documentada en [pendientes del proyecto](PENDIENTES-RONNY.md). El APK de vista local no ofrece esa carga.
- La confirmación de GPS, de votos y de sincronización de extremo a extremo necesita un teléfono y la API. El APK de vista local permite recorrer pantallas con datos de muestra, pero no verifica esos servicios.
