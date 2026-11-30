# Panorama territorial en Administración — 30/11/2026

`/Admin/Inicio` comparte con Alcaldía los siete indicadores, filtros, mapa de concentración, cobertura distrital, zonas críticas y listado del área visible. Conserva sus accesos administrativos. Su menú muestra **Inicio, mapa y reportes** y los pendientes enlazan la revisión administrativa.

Las consultas dinámicas utilizan `/Admin/Datos` y `/Admin/Cobertura`; limpiar los filtros vuelve a `/Admin/Inicio`. Los controladores MVC comparten la lógica en `PanoramaController` y la vista en `Views/Shared/_PanoramaTerritorial.cshtml`. Administración consulta la nueva ruta API `/api/admin/panel`; la ruta municipal y las acciones de asignación mantienen su autorización municipal.

## Comprobaciones

- Ambas copias MVC compilan con **0 errores y 0 advertencias**. Sus nueve archivos de implementación coinciden.
- JavaScript del mapa pasa `node --check`; la guía JSON se analiza correctamente.
- Spring: `gradlew.bat test bootJar --offline`, Java 21, correcto. **54 pruebas en total: 51 ejecutadas, 3 omitidas y 0 fallos**. Se comprobó acceso del administrador sin perfil municipal, denegación a otros roles, revocación de permisos, límites inválidos y conservación del acceso municipal. No se habilitaron las pruebas SQL opcionales de Spring.
- API .NET: **313 comprobaciones con HTTP y SQL Server reales**, en una base temporal nueva eliminada al finalizar. Incluye `/api/admin/panel` para las 15 combinaciones de roles, acceso anónimo, otros roles, coherencia de indicadores y límites inválidos.
- La primera ejecución MVC ejercitó correctamente el mapa administrativo, sus siete métricas, filtros, rutas, cobertura, revisión de pendientes, conservación de accesos y manejo de indisponibilidad. Se detuvo en una aserción que esperaba solo una forma de URL municipal; se corrigió para aceptar la ruta convencional y la URL con query string.
- Después de corregir esa aserción y finalizar la extracción de la consulta compartida, Windows bloqueó la ejecución de la suite MVC con **Control de aplicaciones, `0x800711C7`**, tanto al iniciar normalmente como después de regenerar la compilación. La suite MVC final no se completó; no se modificaron políticas de seguridad. Las compilaciones, las pruebas de Spring y la suite HTTP/SQL de .NET sí finalizaron correctamente.

## Activación

Reiniciar Spring para cargar `/api/admin/panel`. Detener la ejecución en Visual Studio con **Mayús.+F5** y volver a iniciar con **F5** para cargar el nuevo inicio administrativo. El reinicio del lanzador Spring puede renovar la clave de desarrollo y requerir iniciar sesión nuevamente. No requiere migraciones ni cambios de roles de las cuentas existentes.

Spring se reinició mediante su lanzador Wi-Fi con `-Actualizar`. El proceso nuevo, PID `27048`, inició correctamente y `GET /api/conexion` confirmó estado `conectado` y base `ZonaSegura`. MVC permanece bajo el control de Visual Studio; debe reiniciarse para cargar la nueva vista.

## Publicación autorizada

Se publicaron únicamente los tres archivos de la API Spring revisados y probados, con autorización explícita del usuario:

- Proyecto principal, `Mateo-Sprint-3`: `cb79dedb94504642c3c3fcfe1a09b5ed8926eb26`.
- API independiente, `main`: `3d36e8f43b00ca9f85c0484457a2cf1dd4fc9945`.

Se conservaron ambos historiales y se verificó que `origin/Mateo-Sprint-3:backend-spring` y el árbol raíz de `api-spring/main` coinciden: `69e92ab75e0f5fc63cb17e84a49e8199880cb86c`. Los cambios de MVC y de la API .NET permanecen locales.
