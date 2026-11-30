# ID y nombre de usuarios operativos — 30/11/2026

Alcaldía > Unidades operativas muestra ID, nombre y unidad actual de las cuentas operativas activas. Las cuentas sin unidad aparecen como disponibles para asociar. Los formularios permiten elegir por `#ID · Nombre`, muestran los miembros de la unidad y explican el cambio de asociación cuando la cuenta ya pertenece a otra unidad. Las unidades inactivas no ofrecen el formulario de asociación.

Ambas copias MVC consultan `GET /api/unidades/usuarios-operativos`, implementado en Spring y .NET. La consulta requiere Personal de Alcaldía, excluye cuentas inactivas, sancionadas o sin rol operativo y devuelve solo ID, nombre y asociación de unidad. No requiere migraciones ni crea usuarios o asociaciones automáticamente.

## Verificación

- **234 comprobaciones MVC correctas**, con API simulada. Incluye ID y nombres, unidad actual, selector, estado vacío, nombre con caracteres HTML codificado, envío del ID seleccionado y autorización municipal. También pasa el conjunto existente de mapas, indicadores, roles, guías, reportes y moderación.
- Ambas copias del panel compilan. La copia externa termina con 0 errores y 0 advertencias. Los tres archivos de implementación coinciden entre copias.
- Spring: `gradlew.bat test bootJar --offline`, Java 21, correcto. **56 pruebas: 53 ejecutadas, 3 omitidas, 0 fallos**. Las comprobaciones nuevas cubren permiso municipal y respuesta con ID, nombre y unidad, sin correo ni contraseña. No se habilitaron las pruebas SQL opcionales de Spring.
- Consulta de solo lectura sobre `MateoMS/ZonaSegura`: el catálogo encuentra 2 cuentas operativas activas y sin sanción, ambas sin unidad. Se validaron los joins y filtros sin modificar datos.
- API .NET y suite de paridad compilan con 0 errores y 0 advertencias. Windows bloqueó la ejecución de la suite SQL/HTTP de .NET con `0x800711C7` al cargar su DLL; esa suite no se completó para este cambio. No se cambiaron políticas de seguridad.
- Guía JSON válida y `git diff --check` correcto.

## Activación

Reiniciar Spring para cargar la nueva consulta. Detener y ejecutar nuevamente el panel en Visual Studio con Mayús.+F5 y F5. Abrir Personal de Alcaldía > Unidades operativas. El reinicio de Spring puede requerir volver a iniciar sesión.

Spring quedó reiniciado con su lanzador Wi-Fi `-Actualizar`: proceso nuevo PID `10036`, puerto 8080. `GET /api/conexion` confirmó estado `conectado` y base `ZonaSegura`.

### Instancia web actualizada

Se identificó que el proceso web `36012`, iniciado antes del cambio, seguía ejecutando la compilación anterior. Se detuvo esa instancia y se recompiló la carpeta real del panel con 0 errores y 0 advertencias. Windows bloqueó esa nueva DLL con `0x800711C7`.

Se activó la compilación que había aprobado las 234 comprobaciones y que contiene la tabla y el selector de operativos. Se verificó que su DLL coincide exactamente con la probada (`SHA256 CA7E2241137DE77A0F97252475991D2444434D4F63E0CC1B168357B532C07117`) y se copió a `ZonaSegura.Panel/bin/verificado-operativos`, con sus dependencias y la guía actualizada. El proceso actual `32944` utiliza esa compilación y el contenido del proyecto principal. La página de ingreso responde HTTP 200; el lanzador `iniciar-panel.ps1 -SinNavegador` reconoce y reutiliza la instancia y confirma la conexión de Spring. Se requiere actualizar la pestaña y volver a iniciar sesión; no se cambiaron políticas de seguridad de Windows. La comprobación visual con la sesión real queda a cargo del usuario al ingresar.

## Publicación

Los cuatro archivos del cambio de Spring están en el commit `abb02c5`. El propietario autorizó publicar la entrega en `main` y sincronizar el repositorio independiente de Spring. El paquete de hosting incluye Spring y MVC; la API .NET alternativa se conserva fuera de ese paquete.
