# Zona Segura - API Spring Boot

API REST del proyecto Zona Segura para autenticación, reportes ciudadanos, validaciones, mapa de riesgo, administración y operaciones de patrulla.

## Gestión de unidades y eliminación administrativa — 30/11/2026

- `GET /api/unidades` devuelve las unidades activas e incluye sus miembros por ID y nombre, también si una cuenta está inactiva.
- `DELETE /api/unidades/{id}/miembros/{usuarioId}` retira solo la asociación. La cuenta y sus roles se conservan. Con órdenes activas debe permanecer otro operativo habilitado; la misma regla se aplica al trasladar un miembro.
- `DELETE /api/unidades/{id}` retira la unidad del listado, desasocia sus miembros y desactiva sus recursos. Se conserva el registro de unidad para las órdenes históricas. Las órdenes activas bloquean esta acción.
- `DELETE /api/admin/reportes/{id}` exige rol Administrador, `motivo` de 10–2000 caracteres y `confirmacionId` igual al ID de la ruta. Registra `REPORTE_ELIMINADO` en la auditoría existente y oculta el reporte de las consultas operativas, ciudadanas, validaciones y mapas; conserva votos, revisiones y órdenes cerradas. No admite eliminación con una orden activa ni reenvío de una solicitud eliminada.

Estas funciones no requieren nuevas tablas ni columnas sobre la base Sprint 3 actualizada. Las mutaciones de unidades, miembros, recursos y asignación comparten bloqueos de unidad dentro de transacciones. No se crean órdenes para unidades sin operativos habilitados. `test bootJar` aprobó 79 pruebas, incluidas las pruebas SQL Server con datos temporales y reversión de toda la transacción.

## Usuarios operativos por ID y nombre — 30/11/2026

`GET /api/unidades/usuarios-operativos` permite a Personal de Alcaldía consultar `id`, `nombre`, `unidadId` y `unidadNombre` de las cuentas activas con rol `UNIDAD_OPERATIVA` y sin sanción vigente. Las cuentas sin unidad devuelven ambos campos de unidad en `null`. No expone correo ni credenciales. La web muestra el listado y permite asociar una cuenta seleccionando su ID y nombre; una cuenta ya asociada conserva visible su unidad actual. No requiere migraciones. Reiniciar Spring para activar la consulta nueva.

## Panorama administrativo — 30/11/2026

`GET /api/admin/panel` permite al administrador consultar los mismos siete indicadores, reportes, zonas de concentración y filtros del panel municipal. Requiere el rol administrativo vigente y no exige un perfil de Personal de Alcaldía. La ruta municipal `GET /api/alcaldia/panel` conserva su permiso municipal. No requiere cambios de base de datos; recompilar y reiniciar la API antes de abrir el inicio administrativo actualizado del panel MVC.

## Repositorios

El mismo código de la API se mantiene en:

- [Proyecto principal](https://github.com/mateouni01-pixel/zona-segura/tree/Mateo-Sprint-3/backend-spring), carpeta `backend-spring/` en la rama de trabajo `Mateo-Sprint-3`.
- [API independiente](https://github.com/mateouni01-pixel/API-de-Zona-Segura-en-Spring), raíz del repositorio.

Los cambios de la API deben sincronizarse en ambos. Android y el panel web pertenecen al proyecto completo. Las instrucciones para mantener esta sincronización están en `AGENTS.md`.

## Tecnologías

Java 21, Spring Boot, Spring Security, JDBC, Microsoft SQL Server, JWT y BCrypt. Se incluye el wrapper de Gradle para compilar sin instalar Gradle por separado.

## Base de datos

Para una instalación nueva, ejecutar `sql/zona_segura.sql` en SQL Server. Contiene el esquema y los catálogos iniciales; no incluye cuentas de usuarios ni sus datos. No ejecutar este esquema sobre una base existente.

Para actualizar una instalación existente, respaldar primero la base y revisar las migraciones que correspondan a su versión, respetando este orden de dependencias:

1. `sql/sprint2-reportes.sql`
2. `sql/sprint2-verificacion.sql`
3. `sql/sprint2-mapa.sql`
4. `sql/sprint2-operaciones.sql`
5. `sql/sprint3-administracion.sql`
6. `sql/sprint3-validacion-administrativa.sql`
7. `sql/sprint3-eliminacion-cuentas.sql`
8. `sql/sprint3-categorias-reportes.sql`

No es necesario ejecutar las migraciones de nuevo después de aplicar el esquema inicial actualizado.

El catálogo conserva las categorías anteriores y añade Asalto, Confrontamiento, Manifestación, Accidente de tránsito y Otros. La migración de categorías es idempotente y no modifica los identificadores existentes. Android y la web solicitan un texto de hasta 100 caracteres al elegir Otros y lo guardan al inicio de la descripción (`Otros: ...`); el texto completo conserva el límite de 2000 caracteres y puede sincronizarse desde la cola local de Android sin cambiar el contrato de la API.

## Configuración

Configurar las variables en el entorno del proceso o en la configuración privada del alojamiento:

| Variable | Uso |
| --- | --- |
| `SPRING_DATASOURCE_URL` | Conexión JDBC a SQL Server y a la base `ZonaSegura`. |
| `SPRING_DATASOURCE_USERNAME` | Usuario SQL, cuando se utiliza autenticación SQL. |
| `SPRING_DATASOURCE_PASSWORD` | Contraseña SQL, cuando se utiliza autenticación SQL. |
| `ZONA_JWT_SECRET` | Clave Base64 de al menos 32 bytes aleatorios. Debe mantenerse privada y estable entre reinicios. |
| `SERVER_PORT` | Puerto HTTP; 8080 por defecto. |

La configuración de desarrollo utiliza autenticación integrada de Windows. Para usarla se necesita la DLL correspondiente al controlador Microsoft JDBC en `auth/` y su ruta en `java.library.path`. Esa dependencia local no se distribuye en este repositorio. Para autenticación SQL, sustituir la URL JDBC y configurar usuario y contraseña mediante el entorno.

No guardar claves JWT, contraseñas, certificados privados ni archivos de configuración local en Git. Spring Boot no carga automáticamente archivos `.env`; las variables deben estar disponibles para el proceso Java.

## Compilar y ejecutar

Desde la raíz de este repositorio independiente o desde `backend-spring/` en el proyecto completo, con Java 21 configurado:

```powershell
# Windows
./gradlew.bat test bootJar
./gradlew.bat bootRun
```

```sh
# Linux/macOS
./gradlew test bootJar
./gradlew bootRun
```

El JAR ejecutable se genera en `build/libs/` y puede iniciarse con `java -jar`. Los lanzadores `iniciar-backend.cmd`, `iniciar-backend.ps1` e `iniciar-wifi.cmd` están destinados al entorno de desarrollo Windows con Android Studio; para un servidor usar el JAR o Gradle con la configuración propia del entorno.

`GET /api/conexion` comprueba la conexión a la base. Las demás rutas requieren autenticación según su función, excepto registro e inicio de sesión.

## Funciones principales

- Registro e inicio de sesión de ciudadanos; JWT con roles y contraseñas protegidas con BCrypt.
- Creación, consulta e historial de reportes, con nombres y cantidad de validaciones comunitarias y resultado de revisión administrativa.
- Confirmación comunitaria de reportes cercanos y revisión manual por un administrador.
- Mapa de riesgo por concentración de reportes confirmados, con cobertura territorial.
- Gestión de usuarios, roles, moderación, sanciones y auditoría administrativa.
- Gestión de unidades y recursos, órdenes operativas, avisos y registro de atención para patrulla.

Los roles son `CIUDADANO`, `PERSONAL_ALCALDIA`, `ADMINISTRADOR` y `UNIDAD_OPERATIVA`. Patrulla utiliza `UNIDAD_OPERATIVA` y una cuenta vinculada a una unidad activa. El registro público asigna exclusivamente `CIUDADANO`.

## Pruebas

`test` ejecuta las pruebas automatizadas. Las pruebas de integración con SQL Server son optativas mediante `ZONA_SQLSERVER_CHECKS=true` y requieren una base de pruebas configurada. `ZONA_SQLSERVER_JDBC` permite indicar su conexión. Si no se habilitan, se omiten.

La compilación y las pruebas automatizadas no sustituyen el recorrido funcional desde Android y el panel. Publicar el código en GitHub tampoco inicia un servidor: el alojamiento de la API, SQL Server y HTTPS se configura por separado.
