# Comparación de funciones — 30/11/2026

## Android y web

No tienen todas las mismas pantallas. Las funciones nuevas pedidas expresamente para el panel web no se incorporaron automáticamente a Android.

| Función | Web actual | Android actual |
| --- | --- | --- |
| Categorías nuevas de reportes | Sí, catálogo de Spring | Sí, al actualizar el catálogo de Spring |
| Otros con texto obligatorio | Sí | Sí, incluido en el APK generado el 30/11/2026 |
| Administración: siete indicadores, filtros y mapa territorial | Sí | No; el menú administrativo móvil ofrece verificación y moderación |
| Alcaldía: selector de usuario operativo por ID y nombre | Sí | Sí |
| Alcaldía: eliminar unidades y retirar miembros | Sí, implementado con Spring | Sí, con confirmación y guardas de órdenes activas |
| Administración: eliminar reportes | Sí, en Moderación con motivo y confirmación de ID | Sí, en Moderar y eliminar reportes |
| Etiqueta Cuadrilla de mantenimiento | Sí, formulario web | Sí, incorporada al unificar la estética |
| Patrulla: órdenes, avisos y cierre de atención | Sí | Sí |
| Administración de cuentas y auditoría | Sí | No hay pantallas equivalentes en el menú administrativo móvil actual |

Se revisaron `CommunityActivity`, `AdminActivity`, `OperationsActivity`, `ReportsActivity`, la navegación y las vistas MVC. La integración visual de Android conserva las categorías y el campo Otros, los validadores y Patrulla. No se verificó qué APK está instalado en el teléfono. La dirección debug sigue siendo de la red local; después de publicar Spring debe recompilarse Android con la URL HTTPS pública.

## Spring y API .NET alternativa

Comparten el contrato principal de autenticación y roles, creación/consulta de reportes, catálogo, validaciones, mapa, moderación, unidades, recursos, órdenes y avisos. Ambas incluyen las nuevas consultas `/api/admin/panel` y `/api/unidades/usuarios-operativos` en el código local.

No son idénticas: la API .NET conserva además `PUT` y `DELETE /api/reportes/{id}`, que Spring no implementa. Cada backend utiliza su propia base, identidades y credenciales; los catálogos no se sincronizan automáticamente. Las categorías nuevas se cargaron en la base de Spring. La última suite SQL/HTTP de .NET para el directorio operativo quedó bloqueada por Control de aplicaciones de Windows; su compilación fue correcta. Las comprobaciones MVC y Spring sí pasaron.

El despliegue solicitado incluye únicamente Spring, el panel web y los scripts de SQL Server de Spring. La API .NET alternativa queda fuera del paquete.

La nueva gestión de unidades y la eliminación administrativa de reportes se implementaron en Spring. El 01/12 se incorporaron tambien al codigo de la API .NET alternativa, incluyendo miembros, bajas logicas, filtros de mapas e indicadores y protecciones de ordenes activas. La compilacion normal de la API .NET arranco correctamente y aprobo 427 comprobaciones con HTTP real y SQL Server temporal, incluida la concurrencia entre asignacion y baja. La base temporal se elimino al terminar. La API se dejo detenida para permitir el arranque desde Visual Studio sin bloquear su DLL; los bloqueos previos de la compilacion aislada (`0x800711C7`) quedaron como antecedentes. La ultima suite Spring ejecuto 79 pruebas sin fallos ni omisiones, incluidas las pruebas SQL con reversion. Las 248 comprobaciones MVC con API simulada se ejecutaron correctamente el 01/12; no sustituyen las pruebas de persistencia de la API .NET nueva. [Estado de la API .NET](https://github.com/mateouni01-pixel/Zona-Segura-Api/blob/main/Pruebas/VERIFICACION-BAJAS-2026-12-01.md).
