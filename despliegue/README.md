# Preparar la carpeta para el host

El paquete contiene solo la API Spring, el panel web ASP.NET Core y los scripts SQL de Spring. Requiere Java 21, ASP.NET Core Runtime 10 y acceso a SQL Server. El hosting debe permitir ejecutar ambos servicios; un alojamiento que solo acepte archivos estáticos o PHP no puede ejecutarlos.

Desde la raíz del proyecto, en PowerShell:

```powershell
./despliegue/preparar-host.ps1 -Destino 'C:/ruta/Para_Subir_Al_Host'
```

El destino debe ser una carpeta nueva. El script publica el panel en Release, empaqueta el JAR de Spring e incorpora los SQL y esta guía. No copia claves privadas, contraseñas, certificados de desarrollo ni datos de las cuentas. Los binarios se entregan en la carpeta local generada; GitHub conserva el código y el generador del paquete.

## Contenido que se sube

- `01-panel-web/`: subir todo su contenido al servicio que ejecute ASP.NET Core 10. Entrada: `ZonaSegura.Panel.dll`.
- `02-api-spring/`: subir el JAR y sus archivos de arranque al servicio Java 21. Entrada: `zona-segura-api.jar`.
- `03-base-datos/`: ejecutar los SQL en SQL Server, no en la carpeta pública de la página.
- `configuracion/`: ejemplos de variables y configuración, que deben adaptarse al proveedor. Los valores privados se guardan en el panel del hosting, fuera de GitHub.

## Configuración antes de arrancar

En el servicio Spring, definir `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` y `ZONA_JWT_SECRET`. Usar autenticación SQL y el nombre real del servidor alojado. La clave JWT debe ser Base64 de al menos 32 bytes aleatorios, privada y estable entre reinicios. Por ejemplo, `openssl rand -base64 32` genera una clave nueva que se guarda únicamente en la configuración privada del host.

En el panel, definir `ASPNETCORE_ENVIRONMENT=Production`, `DOTNET_ENVIRONMENT=Production`, `Api__BaseUrl=https://api.TU-DOMINIO/` y `AllowedHosts=web.TU-DOMINIO`. El panel requiere HTTPS válido para conectarse a la API en producción. Los ejemplos `.env.example` no se cargan automáticamente: el proveedor debe establecer esas variables para cada proceso.

Los scripts de arranque comprueban que existan las variables requeridas; no crean ni modifican bases de datos. Pueden usarse en un servidor propio. Si el hosting tiene su propio comando de inicio, los comandos son `java -jar zona-segura-api.jar` y `dotnet ZonaSegura.Panel.dll`, ejecutados dentro de la carpeta correspondiente y con las variables ya configuradas.

## HTTPS y servidor web

Publicar dos direcciones HTTPS válidas: una para la API y otra para la web. IIS requiere el Hosting Bundle de .NET 10 y un sitio con el contenido de `01-panel-web/`. En Linux se puede usar Nginx delante de los procesos Java y .NET; hay una plantilla en `configuracion/nginx.conf.example`. Instalar los certificados del dominio en el proxy o usar el TLS administrado del proveedor.

El panel procesa `X-Forwarded-For` y `X-Forwarded-Proto` antes de la redirección HTTPS. Solo confía en proxies de loopback por defecto. La plantilla Nginx usa procesos en la misma máquina. Si el proveedor usa un balanceador remoto, debe añadirse explícitamente su dirección o red confiable a la configuración del middleware. No se habilita confianza indiscriminada en proxies.

Los scripts escuchan en loopback por defecto para usarlos detrás de un proxy local. Un proveedor basado en contenedores puede requerir escuchar en `0.0.0.0` y en el puerto que indique su variable `PORT`; adaptar `SERVER_ADDRESS`, `SERVER_PORT` y `ASPNETCORE_URLS` según ese proveedor.

## SQL Server

Para una base nueva, el proveedor debe crear la base vacía y después ejecutar `03-base-datos/01-esquema-base-nueva.sql` sobre esa base. El paquete adapta el esquema para que no cree una instancia local ni ejecute `USE ZonaSegura`. El esquema incluye las categorías nuevas y no introduce cuentas de prueba.

Para una base existente, realizar un respaldo privado y aplicar solo las migraciones pendientes, en el orden documentado en `03-base-datos/README.md`. No ejecutar el esquema inicial sobre datos existentes. Para conservar usuarios y reportes de la PC, hace falta migrar la base por separado mediante un respaldo/exportación privada; este paquete no contiene esos datos ni credenciales universales de administrador.

## Android después de publicar

La app se instala en el teléfono; el APK no se sube como servicio del host. El código Android actual aún apunta a una IP local. Cuando exista la URL pública definitiva, recompilar desde la raíz del proyecto con `./gradlew.bat :app:assembleRelease -PzonaApiUrl=https://api.TU-DOMINIO` y configurar la firma de distribución propia. Guardar el keystore y su contraseña fuera de GitHub. El paquete de host no contiene el APK ni la API .NET alternativa.

## Verificación de instalación

1. Consultar `https://api.TU-DOMINIO/api/conexion`: debe informar `conectado` y la base esperada.
2. Abrir `https://web.TU-DOMINIO/Cuenta/Ingresar` y comprobar acceso con una cuenta válida de esa base.
3. Comprobar los roles, el mapa y la selección de operativos. Las cuentas nuevas necesitan sus roles y asociaciones reales.
4. Probar Android con la nueva URL y GPS real. No se verificó un despliegue externo porque todavía no se eligió hosting ni dominio.

El panel usa sesión en memoria: este paquete corresponde a una sola instancia web y reiniciar el proceso puede requerir iniciar sesión otra vez. Para varias réplicas debe configurarse almacenamiento de sesiones y claves de protección de datos compartidos.

Documentación: [publicación ASP.NET Core](https://learn.microsoft.com/en-us/aspnet/core/host-and-deploy/?view=aspnetcore-10.0), [Nginx y encabezados de proxy](https://learn.microsoft.com/en-us/aspnet/core/host-and-deploy/linux-nginx?view=aspnetcore-10.0), [ejecución de Spring Boot](https://docs.spring.io/spring-boot/how-to/deployment/installing.html).
