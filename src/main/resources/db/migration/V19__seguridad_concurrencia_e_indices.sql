-- V19__seguridad_concurrencia_e_indices.sql
-- Endurece idempotencia con fingerprint SHA-256, snapshots de menor en ventas online pendientes,
-- @Version en asignaciones/configuración, unicidad singleton de configuración e índice por prefijo UUID.

DO $$
BEGIN
    IF to_regclass('public.ventas') IS NOT NULL THEN
        ALTER TABLE ventas
            ADD COLUMN IF NOT EXISTS idempotency_fingerprint VARCHAR(64);
    END IF;

    IF to_regclass('public.reservas_alquiler') IS NOT NULL THEN
        ALTER TABLE reservas_alquiler
            ADD COLUMN IF NOT EXISTS idempotency_fingerprint VARCHAR(64);
    END IF;

    IF to_regclass('public.detalles_venta') IS NOT NULL THEN
        ALTER TABLE detalles_venta
            ADD COLUMN IF NOT EXISTS menor_nombre_snapshot VARCHAR(150);

        ALTER TABLE detalles_venta
            ADD COLUMN IF NOT EXISTS menor_edad_snapshot INTEGER;
    END IF;

    IF to_regclass('public.asignaciones_operario') IS NOT NULL THEN
        ALTER TABLE asignaciones_operario
            ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
    END IF;

    IF to_regclass('public.configuracion_parque') IS NOT NULL THEN
        ALTER TABLE configuracion_parque
            ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

        DELETE FROM configuracion_parque
        WHERE id NOT IN (SELECT MIN(id) FROM configuracion_parque);

        CREATE UNIQUE INDEX IF NOT EXISTS uk_configuracion_parque_singleton
            ON configuracion_parque ((true));
    END IF;

    IF to_regclass('public.tickets') IS NOT NULL THEN
        CREATE INDEX IF NOT EXISTS idx_tickets_uuid_codigo_prefix
            ON tickets (LOWER(CAST(uuid_codigo AS TEXT)) text_pattern_ops);
    END IF;
END $$;
