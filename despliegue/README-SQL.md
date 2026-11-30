# SQL Server del host

## Base nueva

Crear una base vacía mediante el proveedor, conectarse a ella y ejecutar `01-esquema-base-nueva.sql`. Incluye tablas, relaciones, roles y las siete categorías de incidente. No crea cuentas ni contraseñas de prueba. El archivo no ejecuta `CREATE DATABASE` ni `USE` para que pueda usarse con el nombre de base asignado por el hosting.

Para el primer acceso administrativo en una base nueva, registrar primero una cuenta propia mediante la aplicación, de modo que Spring genere el hash de contraseña. El responsable de la base debe asignar a esa cuenta el rol `ADMINISTRADOR` en `dbo.UsuarioRoles` y su registro de `dbo.Administradores` con `nivel_acceso=GESTION`, comprobando el ID y correo de la cuenta. Después, cerrar sesión e ingresar de nuevo. Desde Administración se pueden crear las demás cuentas y roles; no hay una contraseña de administrador predeterminada.

## Base existente

Crear primero un respaldo privado. Revisar el esquema actual y aplicar únicamente las migraciones pendientes, en este orden:

1. `migraciones/sprint2-reportes.sql`
2. `migraciones/sprint2-verificacion.sql`
3. `migraciones/sprint2-mapa.sql`
4. `migraciones/sprint2-operaciones.sql`
5. `migraciones/sprint3-administracion.sql`
6. `migraciones/sprint3-validacion-administrativa.sql`
7. `migraciones/sprint3-eliminacion-cuentas.sql`
8. `migraciones/sprint3-categorias-reportes.sql`

`migraciones/zona_segura.sql` es el esquema original de referencia del repositorio, con instrucciones para crear la base local; no ejecutarlo sobre una base existente. Los scripts se ejecutan explícitamente en SQL Server y no se publican en la carpeta pública del sitio.

Para conservar los usuarios y reportes actuales, migrar la base mediante un respaldo o exportación privada. El paquete contiene estructura y migraciones, no los datos reales de la PC.
