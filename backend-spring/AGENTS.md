# Sincronización de la API Spring

Por indicación del propietario, los cambios de esta API deben publicarse en ambos repositorios:

- `https://github.com/mateouni01-pixel/zona-segura`, carpeta `backend-spring/`, rama de publicación `main`, según la indicación del propietario del 30/11/2026.
- `https://github.com/mateouni01-pixel/API-de-Zona-Segura-en-Spring`, raíz del repositorio, rama `main`.

Mantener el mismo contenido de la API en ambas ubicaciones. Antes de publicar, consultar las ramas remotas, conservar su historial y verificar las actualizaciones sin forzar el push. En el repositorio principal, limitar la sincronización a `backend-spring/`; otros componentes requieren su propia tarea.

Para publicar la API independiente desde este checkout, crear un commit cuyo árbol raíz sea `HEAD:backend-spring`, usando como padre la cabeza remota actual de la API si existe. No enviar el historial completo del proyecto principal: la primera publicación de la API debe contener únicamente su instantánea revisada. Verificar que ambos árboles de la API coincidan después de publicar.

Ejecutar `gradlew.bat test bootJar` con Java 21 (o `./gradlew test bootJar` en Linux/macOS). Las pruebas con SQL Server son optativas mediante `ZONA_SQLSERVER_CHECKS=true`; informar si no se ejecutan.

No publicar credenciales, claves JWT, certificados privados, configuraciones locales, datos de usuarios ni las carpetas `auth/`, `.gradle/` o `build/`. El JAR del wrapper de Gradle sí forma parte del código distribuido.

`sql/zona_segura.sql` es una copia del esquema inicial compartido del proyecto principal. Si cambia ese esquema para esta API, actualizar también esta copia. No ejecutar el esquema inicial sobre una base existente.
