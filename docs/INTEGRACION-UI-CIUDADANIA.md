# Integración del rediseño Android de Ciudadanía

Los cambios están en la copia de trabajo de `ronny/cierre-sprint-3`. El trabajo de interfaz comparte archivos con ajustes locales previos, entre ellos la variante `preview` y la demostración del sprint. Revisa el diff por fragmentos al integrarlo con la rama de Mateo. El rediseño usa los contratos existentes de la API y no requiere cambios en SQL Server.

## Recorridos para revisar

| Pantalla | Qué hace cada acceso | Comprobación en el teléfono |
| --- | --- | --- |
| Acceso | Iniciar sesión conserva la autenticación. Crear cuenta y Recuperar contraseña abren sus formularios. | Probar campos inválidos, credenciales incorrectas, servidor apagado y acceso correcto al selector. |
| Crear cuenta y recuperación | Los dos formularios comparten la presentación del acceso. Registro conserva el envío de nombre, correo y contraseña. Recuperación conserva la solicitud por correo y muestra el resultado al usuario. | Probar correo inválido, contraseña corta, regreso al acceso y registro contra la API. Comprobar que la vista local informa que el formulario no envía datos. |
| Inicio | Crear reporte, Mis reportes, Mapa de riesgo y Validar abren sus pantallas. Guía ciudadana abre la guía del rol. | Abrir cada destino, usar Atrás y revisar el fundido de entrada y salida de las pantallas. |
| Perfil ciudadano | Muestra el correo de la sesión y una máscara fija de contraseña. Cambiar interfaz vuelve al selector. Cerrar sesión borra la sesión y vuelve al acceso. | Probar una sesión nueva, una sesión anterior sin correo guardado, el cambio con varios roles y el cierre desde el perfil. |
| Nuevo reporte | Obtiene el catálogo, captura GPS, ofrece plantilla y contador, y guarda el reporte mediante la cola existente. | Probar GPS vencido, tipo sin selección, texto inválido y guardado con el servidor apagado después de cargar el catálogo. Desde el historial, guardar debe regresar al historial original. Desde Inicio, debe abrir el historial con la barra inferior. |
| Mis reportes | Todos, En proceso y Cerrados filtran los reportes de la cuenta. Ver estado muestra la descripción completa. Los envíos locales se muestran en un bloque propio. | Probar filtros con resultados vacíos, rotación, reintento de sincronización y aparición del reporte tras recibir confirmación del servidor. |
| Validar | Buscar a 500 metros consulta los reportes cercanos. Confirmar y marcar como falso o spam registran votos distintos. Se muestra el voto ya emitido y se conserva Actualizar. | Probar sin permiso, sin resultados, con pérdida de conexión y con un voto previo. Verificar que el mapa y el historial siguen accesibles desde la barra. |
| Mapa | Conserva filtros, capa, zoom, ubicación, centrado en Santa Cruz y actualización. | Cambiar filtros, ocultar la capa y rotar. Revisar tamaños pequeños, créditos del mapa y uso sin conexión. Abrir también desde Alcaldía para comprobar el tema y el regreso. |

## Archivos y dependencias

- Acceso, perfil y sesión. `MainActivity.java`, `SessionStore.java`, `activity_main.xml` y recursos `auth_*`. Los formularios de registro y recuperación se construyen en `CommunityActivity.java`.
- Inicio. `HomeActivity.java`, `activity_home.xml` y recursos `citizen_home*`. Los destinos aprovechan el selector, la guía y la navegación existentes.
- Reportes y validación. `ReportsActivity.java`, `CommunityActivity.java` y `report_history.xml`. `CommunityActivity` también contiene código institucional, por lo que conviene revisar los cambios del diff por pantalla.
- Mapa compartido. `RiskMapActivity.java`, `activity_risk_map.xml`, recursos del mapa y archivos `mapa.js` y `mapa.css`.
- Vista local. El tipo de compilación `preview` usa `app/src/preview/AndroidManifest.xml` y las rutas de muestra en `MainActivity`, `AuthApi`, `CommunityApi` y `ReportsActivity`. La vista local sirve para revisar la presentación sin abrir el servidor y no envía reportes ni votos.

## Límites conocidos

- El formulario de recuperación ya existía. La documentación del backend registra el restablecimiento como pendiente.
- Mis reportes conserva el selector de fotografías anterior. Spring carece de la ruta de carga documentada en [pendientes del proyecto](PENDIENTES-RONNY.md). El APK de vista local no ofrece esa carga.
- La confirmación de GPS, de votos y de sincronización de extremo a extremo necesita un teléfono y la API. El APK de vista local permite recorrer pantallas con datos de muestra, pero no verifica esos servicios.
