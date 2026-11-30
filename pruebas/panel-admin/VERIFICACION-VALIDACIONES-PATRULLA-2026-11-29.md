# Validaciones ciudadanas y pantalla de Patrulla

Fecha: 29/11/2026. Implementación local en Android, ambas copias MVC, Spring y API .NET.

Mis reportes muestra confirmaciones positivas, nombres y decisión administrativa con responsable. Un rechazo administrativo se presenta como rechazo, aunque el reporte conserve votos positivos previos. Los datos de validación solo se entregan al autor autenticado. Los contratos de mapas agregados y consulta de cercanos no se amplían con nombres.

La pantalla Patrulla / Unidad Operativa corresponde al actor Unidad operativa / Fuerzas del Orden del diagrama `02_Diagramas/actualizada 2/02 - Diagramas de casos de uso/02 - Use Cases - Zona_Segura_V1 - Zona_Segura_V1 - casos de uso zona segura con registro.drawio`, que incluye consultar órdenes, recibir notificación y registrar resultado. Android abre `PatrolActivity`; web usa `/Operativa`. Conserva el rol `UNIDAD_OPERATIVA` y la asociación a una unidad activa gestionada por Alcaldía. Incluye patrullas y cuadrillas.

## Evidencia funcional

- **188 comprobaciones HTTP compartidas**, Spring y .NET contra bases nuevas y temporales. Incluyen cero votos, avance de una y dos confirmaciones con nombres, tres confirmaciones comunitarias, exclusión de votos negativos, aprobación sin votos positivos, nombre y fecha del administrador, rechazo administrativo y 404 al consultar un reporte ajeno. Las bases se eliminan al finalizar.
- **186 comprobaciones MVC**, usando controladores y vistas reales y una API simulada. Verifican conteo y nombres, codificación HTML, decisión administrativa positiva y negativa, cero confirmaciones, acceso por roles, mapa operativo, filtros, resultados de atención y rechazo de estados inválidos. Conservan pruebas de antifalsificación y bloqueo de órdenes ajenas.
- **291 comprobaciones de regresión .NET**, con HTTP real y SQL Server temporal, aprobadas. Incluyen las 15 combinaciones de roles, creación de orden, lectura del aviso, cierre idempotente, reporte atendido y liberación del recurso.
- Android: pruebas unitarias y compilación del APK debug aprobadas. Spring: pruebas automatizadas y `bootJar` aprobados. Las tres pruebas Spring optativas contra la base habitual no se ejecutaron; la verificación HTTP utilizó bases temporales.

No se modificaron cuentas ni roles de las bases habituales. No se aplicaron migraciones nuevas. No se probó el APK en un teléfono físico ni se validó visualmente en un emulador. Las pruebas MVC son funcionales por HTTP y no certifican el diseño en un navegador.

## Repetir las comprobaciones

Desde el repositorio Android, usando un JDK compatible y los SDK ya instalados:

```powershell
dotnet run --project pruebas/panel-admin/PanelAdmin.Checks.csproj --no-restore --no-launch-profile
.\pruebas\contrato-api\Verificar-ContratoAuth.ps1
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --offline
```

Desde `backend-spring`: `./gradlew.bat test bootJar --offline`.

Para usar la versión nueva: instalar `app/build/outputs/apk/debug/app-debug.apk`, reiniciar Spring con su JAR actualizado y recompilar/reiniciar MVC. Los lanzadores que reutilizan una instancia existente no recargan por sí solos las clases o vistas recompiladas.
