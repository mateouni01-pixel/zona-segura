# Categorías al crear reportes — 30/11/2026

Android y ambas copias MVC conservan el catálogo anterior y muestran las nuevas categorías suministradas por Spring: Asalto, Confrontamiento, Manifestación, Accidente de tránsito y Otros.

Otros muestra un campo obligatorio de hasta 100 caracteres. El texto se guarda como `Otros: <tipo>`, seguido de la descripción, con un máximo total de 2000 caracteres. En Android se conserva al recrear o actualizar el formulario y se almacena en el payload de la cola SQLite. Al elegir otra categoría, el texto de Otros no se incorpora al reporte.

## Comprobaciones

- `dotnet run --project pruebas/panel-admin/PanelAdmin.Checks.csproj --no-restore --disable-build-servers`: **208 comprobaciones MVC correctas**, con API simulada. Incluye catálogo completo, categoría inactiva, visibilidad inicial y tras un error, Otros vacío o demasiado largo, descripción obligatoria, límite combinado de 2000 caracteres, payload y cambio a categorías habituales.
- La copia de `04_Codigo/ZonaSegura.Panel` compila con **0 errores y 0 advertencias**. Los cuatro archivos del formulario son iguales en ambas copias del panel.
- `gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline`: correcto. APK actualizado en `app/build/outputs/apk/debug/app-debug.apk`. Sin instalación ni prueba en teléfono físico.
- `gradlew.bat test bootJar --offline` en Spring con Java 21: correcto; tareas de pruebas ya actualizadas. No se habilitó `ZONA_SQLSERVER_CHECKS`; las pruebas de integración opcionales de Spring con SQL Server no se ejecutaron.
- JavaScript del formulario validado con `node --check`.
- Esquemas iniciales `zona_segura.sql` y `backend-spring/sql/zona_segura.sql` iguales.

## Actualización local de SQL Server

Se respaldó `MateoMS/ZonaSegura` con `COPY_ONLY, CHECKSUM` y se ejecutó `RESTORE VERIFYONLY`. Respaldo verificado: `C:\Program Files\Microsoft SQL Server\MSSQL17.MSSQLSERVER\MSSQL\Backup\ZonaSegura-categorias-20261130-153728.bak`.

Se ejecutó dos veces `backend-spring/sql/sprint3-categorias-reportes.sql` para comprobar idempotencia. Resultado: siete categorías activas, IDs anteriores intactos y los ocho reportes existentes conservados con su tipo y descripción. No se modificó la base independiente de la API C#.

## Publicación

Con autorización explícita del usuario, el cambio del catálogo de la API quedó publicado en ambos repositorios, sin forzar el push y conservando el historial:

- Proyecto principal, rama `Mateo-Sprint-3`: commit `876aa7d577b39cb06911676100362b0b13901d43`, limitado a los tres archivos de `backend-spring/`.
- API independiente, rama `main`: commit `f18ef4ccce4bb878a4d0d698e535ce56518db3d6`, cuyo padre es la cabeza remota anterior de esa API.

Después de publicar se consultaron ambas ramas y se verificó que `origin/Mateo-Sprint-3:backend-spring` y el árbol raíz de `api-spring/main` coinciden: `a1aa9f966186607c6501f2e81f22da11270af270`. Los cambios locales de Android, MVC y otros trabajos previos no se incluyeron en esta publicación.
