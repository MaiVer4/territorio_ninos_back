-- V14__integridad_concurrencia_e_indices.sql
-- Sincroniza esquema SQL con entidades JPA (@Version, idempotency_key, sobreaforo, logs QR, índices)
-- para soportar spring.jpa.hibernate.ddl-auto=validate y eliminar índices duplicados.

DO $$
BEGIN
    IF to_regclass('public.turnos_caja') IS NOT NULL THEN
        ALTER TABLE turnos_caja ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
    END IF;

    IF to_regclass('public.sesiones_juego') IS NOT NULL THEN
        ALTER TABLE sesiones_juego ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
    END IF;

    IF to_regclass('public.ventas') IS NOT NULL THEN
        ALTER TABLE ventas ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(100);
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_ventas_idempotency_key') THEN
            ALTER TABLE ventas ADD CONSTRAINT uq_ventas_idempotency_key UNIQUE (idempotency_key);
        END IF;
    END IF;

    IF to_regclass('public.log_escaneo_qr') IS NOT NULL THEN
        ALTER TABLE log_escaneo_qr ALTER COLUMN uuid_leido DROP NOT NULL;
        ALTER TABLE log_escaneo_qr ADD COLUMN IF NOT EXISTS codigo_raw VARCHAR(120);
    END IF;

    IF to_regclass('public.tickets') IS NOT NULL THEN
        IF EXISTS (
            SELECT 1 FROM pg_constraint
            WHERE conrelid = 'public.tickets'::regclass
              AND conname = 'uq_ticket_uuid_codigo'
              AND contype <> 'p'
        ) THEN
            ALTER TABLE tickets DROP CONSTRAINT uq_ticket_uuid_codigo;
        END IF;
        DROP INDEX IF EXISTS idx_ticket_uuid_codigo;
        CREATE INDEX IF NOT EXISTS idx_ticket_estado_fecha ON tickets (estado_ticket, fecha_emision);
    END IF;

    IF to_regclass('public.clientes') IS NOT NULL THEN
        IF NOT EXISTS (
            SELECT 1 FROM pg_constraint
            WHERE conrelid = 'public.clientes'::regclass
              AND conname = 'idx_cliente_documento'
        ) THEN
            DROP INDEX IF EXISTS idx_cliente_documento;
        END IF;
    END IF;

    IF to_regclass('public.password_reset_token') IS NOT NULL THEN
        CREATE INDEX IF NOT EXISTS idx_password_reset_fecha_exp ON password_reset_token (fecha_expiracion);
    END IF;

    IF to_regclass('public.asignaciones_operario') IS NOT NULL THEN
        CREATE INDEX IF NOT EXISTS idx_asignacion_operario_estado ON asignaciones_operario (usuario_id, estado);
        CREATE INDEX IF NOT EXISTS idx_asignacion_atraccion_estado ON asignaciones_operario (atraccion_id, estado);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS autorizaciones_sobreaforo (
    id BIGSERIAL PRIMARY KEY,
    operario_id BIGINT NOT NULL,
    atraccion_id BIGINT NOT NULL,
    supervisor_id BIGINT,
    supervisor_correo VARCHAR(150),
    motivo VARCHAR(500),
    fecha_autorizacion TIMESTAMP NOT NULL DEFAULT NOW(),
    expira_en TIMESTAMP NOT NULL,
    usado BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_sobreaforo_op_atr_estado
    ON autorizaciones_sobreaforo (operario_id, atraccion_id, usado, expira_en);
