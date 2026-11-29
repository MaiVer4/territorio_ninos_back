-- V18__alquileres_idempotencia_y_version.sql
-- Agrega control de concurrencia optimista (@Version), clave de idempotencia e índice compuesto para reservas_alquiler.

DO $$
BEGIN
    IF to_regclass('public.reservas_alquiler') IS NOT NULL THEN
        ALTER TABLE reservas_alquiler
            ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

        ALTER TABLE reservas_alquiler
            ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(100);

        CREATE UNIQUE INDEX IF NOT EXISTS uq_reservas_alquiler_idempotency_key
            ON reservas_alquiler (idempotency_key)
            WHERE idempotency_key IS NOT NULL;

        CREATE INDEX IF NOT EXISTS idx_reserva_alquiler_estado_fecha
            ON reservas_alquiler (estado, fecha_evento);
    END IF;
END $$;
