-- Ejecutar sobre ZonaSegura. Conserva las categorías y los reportes existentes.
SET XACT_ABORT ON;
SET TRANSACTION ISOLATION LEVEL SERIALIZABLE;
BEGIN TRANSACTION;

INSERT dbo.TiposIncidente(nombre, activo)
SELECT catalogo.nombre, 1
FROM (VALUES (N'Asalto'), (N'Confrontamiento'), (N'Manifestación'),
             (N'Accidente de tránsito'), (N'Otros')) AS catalogo(nombre)
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.TiposIncidente existente WITH (UPDLOCK, HOLDLOCK)
    WHERE existente.nombre = catalogo.nombre
);

COMMIT TRANSACTION;
GO
